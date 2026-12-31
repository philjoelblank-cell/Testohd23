package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads preview textures from packs (or vanilla) into GPU textures.
 * <p>
 * Everything slow (reading a zip, decoding a PNG, drawing a glint strip or the 3D crystal) happens on a background
 * thread; the render thread only uploads finished pictures, a few milliseconds' worth per tick. While a picture is not
 * ready the accessors return null and {@link #pending} is set, so menus never stop to wait for a file.
 * Newest requests are loaded first, so the cards you are looking at come before the ones you scrolled past.
 */
public final class PreviewCache {
	public record Preview(Identifier id, int width, int height, String path) {
	}

	private static final Preview MISSING = new Preview(null, 0, 0, null);
	private static final Preview PENDING = new Preview(null, 0, 0, "<pending>");

	/** A picture made on the worker thread, waiting to be uploaded. */
	private record Done(PreviewCache owner, int epoch, String key, NativeImage image, String path) {
	}

	private interface Builder {
		/** @return the picture and the texture path it shows (path may be null), or null if there is none */
		Object[] build() throws Exception;
	}

	private static final java.util.concurrent.LinkedBlockingDeque<Runnable> JOBS = new java.util.concurrent.LinkedBlockingDeque<>();
	private static final java.util.concurrent.ConcurrentLinkedQueue<Done> READY = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private static final java.util.Set<PreviewCache> LIVE = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

	static {
		Thread t = new Thread(() -> {
			while (true) {
				try {
					JOBS.takeLast().run(); // newest first
				} catch (InterruptedException e) {
					return;
				} catch (Throwable e) {
					PackMixerClient.LOGGER.debug("Preview job failed", e);
				}
			}
		}, "Testohd preview loader");
		t.setDaemon(true);
		t.setPriority(Thread.NORM_PRIORITY - 1);
		t.start();
	}

	/**
	 * Uploads finished pictures (render thread, outside of drawing: call it from the client tick).
	 * @param budgetNanos stop after this much time, the rest comes next tick
	 */
	public static void pump(long budgetNanos) {
		while (!OLD.isEmpty() && System.nanoTime() - OLD.peek().since > 1_000_000_000L) Minecraft.getInstance().getTextureManager().release(OLD.poll().id);
		long end = System.nanoTime() + budgetNanos;
		Done d;
		while ((d = READY.poll()) != null) {
			d.owner.finish(d);
			if (System.nanoTime() > end) break;
		}
		synchronized (LIVE) {
			for (PreviewCache c : LIVE) c.evict();
		}
	}

	/** For the memory test: preview textures on the graphics card, over all caches. */
	static int liveTextures;
	static long liveBytes;

	/** True if the last lookup is still loading (not missing). */
	public boolean pending;

	private final Map<String, Preview> cache = new HashMap<>();
	private final Map<String, Long> lastUsed = new HashMap<>();
	private final List<Identifier> registered = new ArrayList<>();
	private final Map<Identifier, Long> bytes = new HashMap<>();
	private long totalBytes;
	private int epoch;

	/** Pictures not shown for this long are let go even if there is room (0 = only when it gets full). */
	private final long keep;

	public PreviewCache() {
		this(0);
	}

	PreviewCache(long keep) {
		this.keep = keep;
		synchronized (LIVE) {
			LIVE.add(this);
		}
	}

	/** Pictures kept on the graphics card per cache before the least recently shown ones are let go. */
	private static final long BUDGET = 48L << 20;

	/** Cached entry, or starts loading it. */
	private Preview get(String key, Builder builder) {
		lastUsed.put(key, System.nanoTime());
		Preview cached = cache.get(key);
		if (cached == PENDING) {
			pending = true;
			return null;
		}
		if (cached != null) {
			pending = false;
			return cached == MISSING ? null : cached;
		}
		cache.put(key, PENDING);
		pending = true;
		int ep = epoch;
		JOBS.addLast(() -> {
			Object[] r = null;
			try {
				r = builder.build();
			} catch (Exception e) {
				PackMixerClient.LOGGER.debug("No preview for {}: {}", key, e.toString());
			}
			NativeImage img = r == null ? null : (NativeImage) r[0];
			READY.add(new Done(this, ep, key, img == null ? null : shrink(img), r == null ? null : (String) r[1]));
		});
		return null;
	}

	private void finish(Done d) {
		if (d.epoch != epoch || cache.get(d.key) != PENDING) { // cleared meanwhile
			if (d.image != null) d.image.close();
			return;
		}
		cache.put(d.key, d.image == null ? MISSING : register(d.image, d.path));
	}

	/** Lets go of the pictures that were not shown for a while once the budget is used up. */
	private void evict() {
		if (keep > 0) {
			long gone = System.nanoTime() - keep;
			for (String key : new ArrayList<>(lastUsed.keySet())) if (lastUsed.get(key) < gone) drop(key);
		}
		if (totalBytes <= BUDGET) return;
		long old = System.nanoTime() - 2_000_000_000L;
		List<Map.Entry<String, Long>> byAge = new ArrayList<>(lastUsed.entrySet());
		byAge.sort(Map.Entry.comparingByValue());
		for (Map.Entry<String, Long> e : byAge) {
			if (totalBytes <= BUDGET * 3 / 4 || e.getValue() > old) break;
			drop(e.getKey());
		}
	}

	private void drop(String key) {
		Preview p = cache.get(key);
		if (p == null || p == PENDING || p == MISSING || p.id() == null) return;
		later(p.id());
		registered.remove(p.id());
		Long b = bytes.remove(p.id());
		if (b != null) { totalBytes -= b; liveBytes -= b; liveTextures--; }
		cache.remove(key);
		lastUsed.remove(key);
	}

	/** Test: pictures of this cache on the graphics card. */
	int size() {
		return registered.size();
	}

	private static int counter; // shared by all caches, so two caches never use the same texture id

	/** Flat icon of a category. @param pack null = vanilla */
	public Preview icon(Category category, SourcePack pack) {
		return get(name(pack) + "|icon|" + category.id, () -> {
			if (category.id.equals("enchant_glint") || category.id.equals(DefaultCategories.ENCHANTED_APPLE))
				return category.id.equals("enchant_glint") ? glint(pack, null, false) : glint(null, pack, true);
			if (category.id.equals("potions")) {
				Object[] r = potion(pack);
				if (r != null) return r;
			}
			byte[] png = null;
			String path = null;
			if (pack != null) {
				for (String icon : category.icons) {
					if (pack.has(icon)) { png = pack.read(icon); path = icon; break; }
				}
				if (png == null) {
					// prefer single textures over double-chest halves, pattern overlays etc.
					List<String> pngs = new ArrayList<>(pack.matching(category).stream().filter(p -> p.endsWith(".png")).toList());
					pngs.sort(java.util.Comparator.comparingInt(PreviewCache::badness));
					for (String p : pngs) {
						png = pack.read(p);
						if (png != null) { path = p; break; }
					}
				}
			}
			if (png == null) {
				// pack only changes models (e.g. "Low Shield") or has nothing usable -> show the normal texture
				for (String icon : category.icons) {
					png = readVanilla(icon);
					if (png != null) { path = icon; break; }
				}
			}
			if (png == null) return null;
			NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
			if (pack != null && invisible(img)) { // the pack turns it off (invisible explosions): the normal one, faint
				byte[] normal = readVanilla(path);
				if (normal != null) {
					img.close();
					img = NativeImage.read(new ByteArrayInputStream(normal));
					for (int y = 0; y < img.getHeight(); y++)
						for (int x = 0; x < img.getWidth(); x++) {
							int c = img.getPixel(x, y);
							img.setPixel(x, y, (((c >>> 24) * 30 / 100) << 24) | (c & 0xFFFFFF));
						}
				}
			}
			return new Object[]{img, path};
		});
	}

	/** Frames of an item with the glint running over it, and how many are shown per second. */
	static final int GLINT_FRAMES = 96, GLINT_FPS = 14;
	static final String GLINT = "#glint";

	/**
	 * A tool or weapon with the chosen enchantment glint running over it: same pattern size and brightness as in game.
	 * @param glintPack pack of the glint, null = vanilla
	 */
	public Preview glintIcon(Category category, SourcePack pack, SourcePack glintPack) {
		int strength = (int) Math.round(Minecraft.getInstance().options.glintStrength().get() * 20);
		if (strength <= 0) return icon(category, pack);
		return get(name(pack) + "|glint|" + category.id + "|" + name(glintPack) + "|" + strength, () -> {
			String path = null;
			SourcePack from = null;
			for (String icon : category.icons) if (path == null && pack != null && icon.endsWith(".png") && pack.has(icon)) { path = icon; from = pack; }
			for (String icon : category.icons) if (path == null && icon.endsWith(".png") && readVanilla(icon) != null) path = icon;
			if (path == null) return null;
			NativeImage item = readImage(from, path), glint = readImage(glintPack, "textures/misc/enchanted_glint_item.png");
			if (item == null || glint == null) {
				if (item != null) item.close();
				if (glint != null) glint.close();
				return null;
			}
			int iw = item.getWidth(), n = Math.max(1, item.getHeight() / iw), w = Math.max(48, Math.min(64, iw));
			int gw = glint.getWidth(), gh = glint.getHeight();
			NativeImage strip = new NativeImage(w, w * GLINT_FRAMES, true);
			double s = strength / 20.0;
			for (int f = 0; f < GLINT_FRAMES; f++) {
				int row = f * 8 / GLINT_FPS % n * iw; // animated items keep playing
				double run = f / (double) GLINT_FRAMES;
				for (int y = 0; y < w; y++)
					for (int x = 0; x < w; x++) {
						int p = item.getPixel(x * iw / w, Math.min(item.getHeight() - 1, row + y * iw / w));
						if ((p >>> 24) < 10) continue;
						// an item shows an eighth of the pattern sideways and a quarter of it up and down
						int gx = Math.floorMod((int) ((x / (double) w * 0.125 + y / (double) w * 0.03) * gw), gw);
						int gy = Math.floorMod((int) ((y / (double) w * 0.25 + run) * gh), gh);
						int q = glint.getPixel(gx, gy);
						strip.setPixel(x, f * w + y, (p & 0xFF000000) | shine(p >> 16, q >> 16, s) << 16 | shine(p >> 8, q >> 8, s) << 8 | shine(p, q, s));
					}
			}
			item.close();
			glint.close();
			return new Object[]{strip, path + GLINT};
		});
	}

	/** Drawn like in game: added on top, squared. */
	private static int shine(int item, int glint, double strength) {
		double v = (glint & 0xFF) / 255.0 * strength;
		return Math.min(255, (item & 0xFF) + (int) (v * v * 255));
	}

	private static boolean invisible(NativeImage img) {
		for (int y = 0; y < img.getHeight(); y++)
			for (int x = 0; x < img.getWidth(); x++) if ((img.getPixel(x, y) >>> 24) != 0) return false;
		return true;
	}

	/** A single texture; falls back to vanilla if the pack doesn't have it. */
	public Preview texture(SourcePack pack, String path) {
		return get(name(pack) + "|tex|" + path, () -> {
			byte[] png = pack != null && pack.has(path) ? pack.read(path) : null;
			if (png == null) png = readVanilla(path);
			return png == null ? null : new Object[]{NativeImage.read(new ByteArrayInputStream(png)), path};
		});
	}

	/** Loads a texture shipped inside this mod (assets/packmixer/...). */
	public Preview modTexture(String path) {
		return get("<mod>|" + path, () -> {
			try (InputStream in = PreviewCache.class.getResourceAsStream("/assets/testohd_styles/" + path)) {
				return in == null ? null : new Object[]{NativeImage.read(new ByteArrayInputStream(in.readAllBytes())), path};
			}
		});
	}

	/** An animation shipped inside this mod (see {@link Frames}), its frames below each other. */
	Preview modFrames(String base, int count) {
		return get("<mod>|" + base, () -> new Object[]{Frames.load(base, count).strip(), base});
	}

	private static NativeImage readImage(SourcePack pack, String path) throws Exception {
		byte[] png = pack != null && pack.has(path) ? pack.read(path) : null;
		if (png == null) png = readVanilla(path);
		return png == null ? null : NativeImage.read(new ByteArrayInputStream(png));
	}

	/** Frames of the turning 3D end crystal preview. */
	public static final int CRYSTAL_FRAMES = 48;

	/**
	 * End crystal like when it is placed in the world: the two glass cubes and the core float up and down and turn
	 * once around themselves (software 3D, one strip with {@link #CRYSTAL_FRAMES} frames).
	 */
	public Preview crystal3d(SourcePack pack) {
		return get(name(pack) + "|crystal3d", () -> {
			NativeImage tex = readImage(pack, "textures/entity/end_crystal/end_crystal.png");
			NativeImage anim = pack != null && pack.has("textures/entity/end_crystal/" + CrystalPacks.STRIP_NAME)
					? readImage(pack, "textures/entity/end_crystal/" + CrystalPacks.STRIP_NAME) : null;
			if (tex == null) {
				if (anim != null) anim.close();
				return null;
			}
			NativeImage strip = Crystal3D.render(tex, anim, CRYSTAL_FRAMES, 96);
			tex.close();
			if (anim != null) anim.close();
			return new Object[]{strip, "crystal3d"};
		});
	}

	/**
	 * Enchant glint preview (16 frame strip): a diamond sword with the pack's glint running over it, or – for OP gaps –
	 * the apple of {@code applePack} with the normal glint.
	 */
	private static Object[] glint(SourcePack pack, SourcePack applePack, boolean apple) throws Exception {
		NativeImage glint = readImage(pack, "textures/misc/enchanted_glint_item.png");
		NativeImage sword;
		if (!apple) sword = readImage(null, "textures/item/diamond_sword.png");
		else {
			NativeImage img = applePack != null && applePack.has("textures/item/enchanted_golden_apple.png")
					? readImage(applePack, "textures/item/enchanted_golden_apple.png") : readImage(applePack, "textures/item/golden_apple.png");
			sword = img;
			if (img != null && img.getHeight() != img.getWidth()) { // animated strip: first frame
				sword = new NativeImage(img.getWidth(), img.getWidth(), true);
				for (int y = 0; y < img.getWidth(); y++)
					for (int x = 0; x < img.getWidth(); x++) sword.setPixel(x, y, img.getPixel(x, y));
				img.close();
			}
		}
		if (glint == null || sword == null) {
			if (glint != null) glint.close();
			if (sword != null) sword.close();
			return null;
		}
		int w = sword.getWidth(), frames = 16;
		NativeImage strip = new NativeImage(w, w * frames, true);
		int gw = glint.getWidth(), gh = glint.getHeight();
		for (int f = 0; f < frames; f++)
			for (int y = 0; y < w; y++)
				for (int x = 0; x < w; x++) {
					int p = sword.getPixel(x, y);
					if ((p >>> 24) < 10) {
						strip.setPixel(x, f * w + y, 0);
						continue;
					}
					// the glint scrolls diagonally, like on a real item
					int gx = Math.floorMod((x * gw / w) / 2 + f * gw / frames, gw);
					int gy = Math.floorMod((y * gh / w) / 2 + f * gh / (frames * 2), gh);
					int q = glint.getPixel(gx, gy);
					int r = Math.min(255, ((p >> 16) & 0xFF) + (int) (((q >> 16) & 0xFF) * 0.9));
					int g = Math.min(255, ((p >> 8) & 0xFF) + (int) (((q >> 8) & 0xFF) * 0.9));
					int b = Math.min(255, (p & 0xFF) + (int) ((q & 0xFF) * 0.9));
					strip.setPixel(x, f * w + y, (p & 0xFF000000) | (r << 16) | (g << 8) | b);
				}
		glint.close();
		sword.close();
		return new Object[]{strip, "glint"};
	}

	/**
	 * Potion preview: bottle + coloured liquid (in game the liquid is tinted, the file itself is grey). Animated
	 * bottles or liquids are strips of frames below each other: every frame is put together on its own. Before, a
	 * strip was squeezed into one picture and the menu showed a tall red bar over the bottle.
	 */
	private static Object[] potion(SourcePack pack) throws Exception {
		NativeImage bottle = readImage(pack, "textures/item/splash_potion.png");
		if (bottle == null) bottle = readImage(pack, "textures/item/potion.png");
		NativeImage overlay = readImage(pack, "textures/item/potion_overlay.png");
		if (bottle == null || overlay == null) {
			if (bottle != null) bottle.close();
			if (overlay != null) overlay.close();
			return null;
		}
		int w = bottle.getWidth(), bf = frames(bottle), bh = bf > 1 ? w : bottle.getHeight();
		int ow = overlay.getWidth(), of = frames(overlay), oh = of > 1 ? ow : overlay.getHeight();
		int n = Math.min(64, Math.max(bf, of));
		NativeImage out = new NativeImage(w, bh * n, true);
		int tint = 0xF82423; // healing red
		for (int f = 0; f < n; f++) {
			int b0 = (f % bf) * bh, o0 = (f % of) * oh;
			for (int y = 0; y < bh; y++)
				for (int x = 0; x < w; x++) {
					int o = overlay.getPixel(x * ow / w, o0 + y * oh / bh);
					int c = bottle.getPixel(x, b0 + y);
					if ((o >>> 24) > 10) {
						int r = ((o >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255, g = ((o >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255,
								b = (o & 0xFF) * (tint & 0xFF) / 255;
						int under = (o & 0xFF000000) | (r << 16) | (g << 8) | b;
						c = (c >>> 24) > 10 ? over(under, c) : under;
					}
					out.setPixel(x, f * bh + y, c);
				}
		}
		bottle.close();
		overlay.close();
		return new Object[]{out, "potion"};
	}

	/** Frames of a texture: an animation strip holds square frames below each other. */
	private static int frames(NativeImage img) {
		int w = img.getWidth(), h = img.getHeight();
		return w > 0 && h > w && h % w == 0 ? h / w : 1;
	}

	private static int over(int dst, int src) {
		int sa = src >>> 24;
		if (sa >= 250) return src;
		double a = sa / 255.0;
		int r = (int) (((src >> 16) & 0xFF) * a + ((dst >> 16) & 0xFF) * (1 - a));
		int g = (int) (((src >> 8) & 0xFF) * a + ((dst >> 8) & 0xFF) * (1 - a));
		int b = (int) ((src & 0xFF) * a + (dst & 0xFF) * (1 - a));
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	private Preview register(NativeImage image, String path) {
		Identifier id = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "preview/" + (counter++));
		DynamicTexture texture = new DynamicTexture(() -> "packmixer preview " + id, image);
		Minecraft.getInstance().getTextureManager().register(id, texture);
		registered.add(id);
		long b = (long) image.getWidth() * image.getHeight() * 4;
		bytes.put(id, b);
		totalBytes += b;
		liveTextures++;
		liveBytes += b;
		return new Preview(id, image.getWidth(), image.getHeight(), path);
	}

	private static int badness(String p) {
		int b = 0;
		if (p.contains("_left") || p.contains("_right")) b += 2;
		if (p.contains("shield") && !p.contains("nopattern")) b += p.contains("/shield/") && !p.endsWith("base.png") ? 4 : 2;
		if (p.contains("pulling") || p.contains("_overlay") || p.contains("_open")) b += 1;
		return b;
	}

	private static String name(SourcePack pack) {
		return pack == null ? "<vanilla>" : pack.name;
	}

	static byte[] readVanilla(String path) throws Exception {
		var vanilla = Minecraft.getInstance().getVanillaPackResources();
		IoSupplier<InputStream> res = vanilla.getResource(PackType.CLIENT_RESOURCES,
				Identifier.fromNamespaceAndPath("minecraft", path));
		if (res == null) return null;
		try (InputStream in = res.get()) {
			return in.readAllBytes();
		}
	}

	/** Previews are drawn small: nothing wider than this is kept in memory (a sky is 1536 px wide = 6 MB each). */
	private static final int MAX_WIDTH = 128;

	/** Smaller copy of a big texture (whole-number factor, so animation strips keep their frame layout). */
	private static NativeImage shrink(NativeImage image) {
		int w = image.getWidth(), h = image.getHeight();
		int f = w / MAX_WIDTH;
		while (f >= 2 && (w % f != 0 || h % f != 0)) f--;
		if (f < 2) return image;
		int nw = w / f, nh = h / f;
		NativeImage small = new NativeImage(nw, nh, true);
		for (int y = 0; y < nh; y++)
			for (int x = 0; x < nw; x++) small.setPixel(x, y, image.getPixel(x * f + f / 2, y * f + f / 2));
		image.close();
		return small;
	}

	private record Old(Identifier id, long since) {
	}

	private static final java.util.ArrayDeque<Old> OLD = new java.util.ArrayDeque<>();

	/** The picture may still be part of the menu that is being drawn right now: it is deleted a second later. */
	private static void later(Identifier id) {
		OLD.add(new Old(id, System.nanoTime()));
	}

	/** Lets go of every picture; pictures still being made are thrown away when they arrive. */
	public void clear() {
		for (Identifier id : registered) later(id);
		registered.clear();
		liveTextures -= bytes.size();
		for (long b : bytes.values()) liveBytes -= b;
		bytes.clear();
		totalBytes = 0;
		cache.clear();
		lastUsed.clear();
		epoch++;
	}
}
