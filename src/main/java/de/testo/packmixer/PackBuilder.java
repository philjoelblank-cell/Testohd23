package de.testo.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Writes the chosen textures into resourcepacks/PackMixer Output/ and puts that pack
 * on top of the resource pack list, then reloads resources.
 */
public final class PackBuilder {
	/** Resource pack format of Minecraft 1.21.11. */
	/** Resource pack format of this Minecraft version (1.21.11: 75, 26.2: 88, 26.3: 97); any other number marks our packs as incompatible. */
	static final int PACK_FORMAT = 97;

	/** Goes up when mixing itself was fixed: then the saved choices are built once again after the update. */
	static final int MIX_VERSION = 2; // 2: diamond-only armor packs also dress netherite armor

	static void rebuildAfterUpdate() {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (s.mixVersion >= MIX_VERSION) return;
		s.mixVersion = MIX_VERSION;
		PackMixerConfig.saveSettings();
		if (!PackMixerConfig.loadSelection().isEmpty()) rebuildAndApply();
	}

	/** What the running build has written; everything else in the output pack is old and goes away at the end. */
	private static final Set<Path> written = new HashSet<>();
	private static final Set<Path> folders = new HashSet<>();

	/** Writes a file of the output pack, but only if it isn't already there like this (that is much faster). */
	private static void save(Path target, byte[] data) throws IOException {
		target = target.normalize();
		written.add(target);
		if (Files.isRegularFile(target) && Files.size(target) == data.length && java.util.Arrays.equals(Files.readAllBytes(target), data)) return;
		if (folders.add(target.getParent())) Files.createDirectories(target.getParent());
		Files.write(target, data);
	}

	private static void save(Path target, String text) throws IOException {
		save(target, text.getBytes(StandardCharsets.UTF_8));
	}

	private static void save(Path target, com.mojang.blaze3d.platform.NativeImage img) throws IOException {
		Files.createDirectories(target.getParent());
		img.writeToFile(target);
		written.add(target.normalize());
	}

	private static void removeOld(Path out) throws IOException {
		try (Stream<Path> walk = Files.walk(out)) {
			for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
				if (Files.isDirectory(p)) {
					if (p.equals(out)) continue;
					try (Stream<Path> inside = Files.list(p)) {
						if (inside.findAny().isPresent()) continue;
					}
					Files.deleteIfExists(p);
				} else if (!written.contains(p.normalize())) Files.deleteIfExists(p);
			}
		}
	}

	private static final java.util.concurrent.atomic.AtomicInteger newest = new java.util.concurrent.atomic.AtomicInteger();
	private static final java.util.concurrent.ExecutorService WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Testo pack builder");
		t.setDaemon(true);
		return t;
	});

	/** True while a pack is being put together in the background. */
	static boolean busy() {
		return running.get() > 0;
	}

	private static final java.util.concurrent.atomic.AtomicInteger running = new java.util.concurrent.atomic.AtomicInteger();

	/** Puts the chosen textures together in the background (the game goes on) and then reloads them. */
	static void buildAndApply(List<Category> categories, Map<String, String> selection, PackLibrary library) {
		Map<String, String> sel = new LinkedHashMap<>(selection);
		int mine = newest.incrementAndGet();
		running.incrementAndGet();
		WORKER.execute(() -> {
			boolean apply = mine == newest.get(); // something newer was chosen in the meantime: only that one counts
			if (apply) try {
				long t = System.nanoTime();
				int files = build(categories, sel, library != null ? library : PackLibrary.scan());
				PackMixerClient.LOGGER.info("Testo Styles: {} files put together in {} ms", files, (System.nanoTime() - t) / 1_000_000);
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("Testo Styles: building the pack failed", e);
			}
			Minecraft.getInstance().execute(() -> {
				try {
					if (apply && mine == newest.get()) applyInGame(!sel.isEmpty());
				} finally {
					running.decrementAndGet();
				}
			});
		});
	}

	public static synchronized int build(List<Category> categories, Map<String, String> selection, PackLibrary library) throws IOException {
		Path out = Minecraft.getInstance().getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME);
		Path oldOut = Minecraft.getInstance().getResourcePackDirectory().resolve(PackMixerConfig.OLD_OUTPUT_PACK_NAME);
		if (Files.isDirectory(oldOut)) { // the pack was renamed: the old folder goes away
			try (var walk = Files.walk(oldOut)) {
				for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
			} catch (Exception ignored) {
			}
		}
		written.clear();
		folders.clear();
		Path assets = out.resolve("assets").resolve("minecraft");
		Files.createDirectories(assets);

		int copied = 0;
		Map<String, java.io.Closeable> open = new java.util.HashMap<>();
		try {
			for (String name : new HashSet<>(selection.values())) {
				SourcePack p = name == null ? null : library.get(name);
				if (p != null) open.put(name, p.keepOpen());
			}
			copied = write(out, assets, categories, selection, library);
		} finally {
			for (java.io.Closeable c : open.values()) c.close();
		}
		removeOld(out);
		return copied;
	}

	private static int write(Path out, Path assets, List<Category> categories, Map<String, String> selection, PackLibrary library) throws IOException {
		int copied = 0;
		// Later categories overwrite earlier ones if patterns overlap.
		CrystalPacks.selectionChanged(selection);
		CrystalAnim.markDirty();
		Map<Path, byte[]> result = new LinkedHashMap<>();
		for (Category category : categories) {
			String packName = selection.get(category.id);
			// nothing chosen for explosions: they come with the animated crystal pack
			if (packName == null && category.id.equals("explosion") && PackMixerConfig.settings().crystalFx
					&& CrystalPacks.isCrystalPack(selection.get("end_crystal")))
				packName = selection.get("end_crystal");
			if (packName == null || category.id.equals(DefaultCategories.ENCHANTED_APPLE)) continue; // OP gaps: see below
			SourcePack pack = library.get(packName);
			if (pack == null) {
				PackMixerClient.LOGGER.warn("Pack '{}' for category '{}' not found anymore", packName, category.id);
				continue;
			}
			List<String> files = pack.matching(category);
			Map<String, byte[]> parts = ownParts(category.id, files, withDependencies(pack, files));
			if (category.id.equals("armor")) parts = DefaultCategories.netheriteFromDiamond(parts); // diamond-only packs: netherite too
			for (Map.Entry<String, byte[]> e : parts.entrySet()) {
				Path target = assets.resolve(e.getKey()).normalize();
				if (!target.startsWith(assets)) continue; // never write outside the pack
				result.put(target, e.getValue()); // a later category may still replace it
				copied++;
			}
		}

		solidBlocks(result, assets);
		for (Map.Entry<Path, byte[]> e : result.entrySet()) save(e.getKey(), e.getValue());

		studioExtras = studioExtras(assets, categories, library);
		copied += studioExtras;
		copied += enchantedApple(assets, selection, library);
		copied += crystalSound(out, selection, library);

		if (PackMixerConfig.settings().ancientDebris) {
			copied += highlightAncientDebris(assets.resolve("textures/block"));
		}
		if (PackMixerConfig.settings().cobwebOutline) {
			copied += cobwebOutline(assets);
		}

		save(out.resolve("pack.mcmeta"), """
				{
				  "pack": {
				    "description": {"translate": "packmixer.pack.desc.output", "fallback": "Testo Styles"},
				    "min_format": %d,
				    "max_format": %d
				  }
				}
				""".formatted(PACK_FORMAT, PACK_FORMAT));
		return copied;
	}

	/**
	 * Explosion sounds of the pack chosen for end crystals go to our own sound event, so only crystals
	 * sound like that pack (TNT keeps its sound). Also finds sounds in renamed folders like "random1".
	 */
	private static int crystalSound(Path out, Map<String, String> selection, PackLibrary library) throws IOException {
		CrystalSound.packHasSound = false;
		CrystalSound.markChecked();
		// sound: explosion pack, then crystal pack, then the last pack that had one
		SourcePack pack = null;
		List<String> found = new ArrayList<>();
		PackMixerConfig.Settings settings = PackMixerConfig.settings();
		for (String name : new String[]{selection.get("explosion"), selection.get("end_crystal"), settings.crystalSoundPack}) {
			SourcePack p = name == null || name.isEmpty() ? null : library.get(name);
			if (p == null) continue;
			found = explodeSounds(p);
			if (!found.isEmpty()) {
				pack = p;
				break;
			}
		}
		if (pack == null) return 0;
		if (!pack.name.equals(settings.crystalSoundPack)) {
			settings.crystalSoundPack = pack.name;
			PackMixerConfig.saveSettings();
		}
		found.sort(Comparator.naturalOrder());
		Path dir = out.resolve("assets").resolve(PackMixerClient.MOD_ID).resolve("sounds/crystal");
		Files.createDirectories(dir);
		StringBuilder list = new StringBuilder();
		for (int i = 0; i < found.size(); i++) {
			save(dir.resolve("explode" + (i + 1) + ".ogg"), pack.read(found.get(i)));
			if (i > 0) list.append(", ");
			list.append("\"").append(PackMixerClient.MOD_ID).append(":crystal/explode").append(i + 1).append("\"");
		}
		save(out.resolve("assets").resolve(PackMixerClient.MOD_ID).resolve("sounds.json"),
				"{\n  \"crystal_explode\": {\"sounds\": [" + list + "]}\n}\n");
		CrystalSound.packHasSound = true;
		return found.size();
	}

	private static List<String> explodeSounds(SourcePack pack) {
		List<String> found = new ArrayList<>();
		for (String p : pack.allPaths()) {
			String l = p.toLowerCase(java.util.Locale.ROOT);
			if (l.startsWith("sounds/") && l.contains("explode") && l.endsWith(".ogg")) found.add(p);
		}
		return found;
	}

	/** Enables the output pack on top of all other packs and reloads the textures. */
	/** Writes the pack format of this Minecraft version into a pack.mcmeta of ours (min_format and max_format). */
	static void fixFormat(Path mcmeta) {
		try {
			if (!Files.isRegularFile(mcmeta)) return;
			String json = Files.readString(mcmeta);
			String fixed = json.replaceAll("(\"min_format\"\\s*:\\s*)\\d+", "$1" + PACK_FORMAT).replaceAll("(\"max_format\"\\s*:\\s*)\\d+", "$1" + PACK_FORMAT);
			if (!fixed.equals(json)) Files.writeString(mcmeta, fixed);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Could not update pack format: {}", e.toString());
		}
	}

	/** Vanilla block textures without any see-through pixel (looked up once). */
	private static final Map<String, Boolean> SOLID = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * Blocks that are solid in Minecraft stay solid (see {@link SolidTextures}): an anchor, obsidian or glowstone with
	 * holes in its texture would let you look through it at the caves below since 26.1 (x-ray).
	 */
	private static int solidBlocks(Map<Path, byte[]> result, Path assets) {
		Path textures = assets.resolve("textures");
		int fixed = 0;
		for (Map.Entry<Path, byte[]> e : result.entrySet()) {
			Path p = e.getKey();
			if (!p.startsWith(textures.resolve("block")) || !p.getFileName().toString().endsWith(".png")) continue;
			String rel = textures.relativize(p).toString().replace('\\', '/');
			String own = rel.replaceFirst("^block/testo_[a-z0-9_]+/", "block/"); // a part that got a name of its own (see ownParts)
			boolean solid = SOLID.computeIfAbsent(own, k -> {
				try (java.io.InputStream in = BuiltinPacks.openVanilla("textures/" + k)) {
					return in != null && SolidTextures.opaque(in.readAllBytes());
				} catch (Exception x) {
					return false;
				}
			});
			if (!solid) continue;
			byte[] png = SolidTextures.solid(e.getValue());
			if (png == null) continue;
			e.setValue(png);
			fixed++;
			PackMixerClient.LOGGER.info("Block {} had see-through pixels: made solid (no looking through it)", rel);
		}
		return fixed;
	}

	/** Ancient debris with a bright orange frame so it is easy to spot (texture only, no x-ray). */
	private static int highlightAncientDebris(Path blockDir) throws IOException {
		int n = 0;
		for (String name : new String[]{"ancient_debris_side", "ancient_debris_top"}) {
			Path target = blockDir.resolve(name + ".png");
			com.mojang.blaze3d.platform.NativeImage img = null;
			if (written.contains(target.normalize())) { // a selected pack already provides it -> highlight that one
				try (java.io.InputStream in = Files.newInputStream(target)) {
					img = com.mojang.blaze3d.platform.NativeImage.read(in);
				}
			}
			if (img == null) img = BuiltinPacks.vanilla("block/" + name + ".png");
			if (img == null) continue;
			int w = img.getWidth(), h = img.getHeight();
			int t = Math.max(1, w / 16);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					boolean edge = x < t || y < t || x >= w - t || y >= h - t;
					if (edge) {
						img.setPixel(x, y, 0xFFFF9A1F);
					} else {
						int p = img.getPixel(x, y);
						int r = Math.min(255, (int) (((p >> 16) & 0xFF) * 1.35) + 20);
						int g = Math.min(255, (int) (((p >> 8) & 0xFF) * 1.15) + 8);
						int b = (int) ((p & 0xFF) * 0.9);
						img.setPixel(x, y, (p & 0xFF000000) | (r << 16) | (g << 8) | b);
					}
				}
			}
			Files.createDirectories(blockDir);
			save(target, img);
			img.close();
			n++;
		}
		return n;
	}

	/**
	 * Cobweb outline: a thin frame along the 12 edges of the block (chosen width and colour), the normal web stays
	 * inside (can be switched off). So you see exactly where the cobweb is. The item keeps its picture.
	 */
	static String cobwebModel(int widthPx, boolean web) {
		com.google.gson.JsonObject root = new com.google.gson.JsonObject();
		root.addProperty("ambientocclusion", false);
		com.google.gson.JsonObject tx = new com.google.gson.JsonObject();
		tx.addProperty("particle", "minecraft:block/cobweb");
		tx.addProperty("cross", "minecraft:block/cobweb");
		tx.addProperty("edge", "minecraft:block/cobweb_outline");
		root.add("textures", tx);
		com.google.gson.JsonArray els = new com.google.gson.JsonArray();
		if (web) for (com.google.gson.JsonElement e : crossElements()) els.add(e);
		// edge thickness in model pixels (1 px on the slider = 0.4 of a block pixel, so 1-2 is a thin line);
		// a hair inside the block so it never flickers against the ground or a wall
		float t = Math.max(1, Math.min(8, widthPx)) * 0.4f, a = 0.05f, d = 16 - a;
		float[][] side = {{a, a + t}, {d - t, d}};
		for (float[] p : side)
			for (float[] q : side) {
				els.add(edgeBox(a, p[0], q[0], d, p[1], q[1])); // along x
				els.add(edgeBox(p[0], a, q[0], p[1], d, q[1])); // along y
				els.add(edgeBox(p[0], q[0], a, p[1], q[1], d)); // along z
			}
		root.add("elements", els);
		return new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(root);
	}

	private static com.google.gson.JsonObject edgeBox(float x0, float y0, float z0, float x1, float y1, float z1) {
		com.google.gson.JsonObject el = new com.google.gson.JsonObject();
		el.add("from", vec(x0, y0, z0));
		el.add("to", vec(x1, y1, z1));
		el.addProperty("shade", false);
		com.google.gson.JsonObject faces = new com.google.gson.JsonObject();
		for (String f : new String[]{"north", "south", "east", "west", "up", "down"}) {
			com.google.gson.JsonObject face = new com.google.gson.JsonObject();
			com.google.gson.JsonArray uv = new com.google.gson.JsonArray();
			uv.add(4); uv.add(4); uv.add(12); uv.add(12);
			face.add("uv", uv);
			face.addProperty("texture", "#edge");
			faces.add(f, face);
		}
		el.add("faces", faces);
		return el;
	}

	private static com.google.gson.JsonArray vec(float x, float y, float z) {
		com.google.gson.JsonArray v = new com.google.gson.JsonArray();
		v.add(Math.round(x * 1000) / 1000f); v.add(Math.round(y * 1000) / 1000f); v.add(Math.round(z * 1000) / 1000f);
		return v;
	}

	/** The two crossed planes of the normal cobweb (taken from Minecraft's own cross model, so it fits every version). */
	private static com.google.gson.JsonArray crossElements() {
		try {
			String json = BuiltinPacks.vanillaText("models/block/cross.json");
			if (json != null) {
				com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
				if (o.has("elements") && o.getAsJsonArray("elements").size() > 0) return o.getAsJsonArray("elements").deepCopy();
			}
		} catch (Exception ignored) {
		}
		return com.google.gson.JsonParser.parseString("""
				[{"from":[0.8,0,8],"to":[15.2,16,8],"rotation":{"origin":[8,8,8],"axis":"y","angle":45,"rescale":true},"shade":false,
				  "faces":{"north":{"uv":[0,0,16,16],"texture":"#cross"},"south":{"uv":[0,0,16,16],"texture":"#cross"}}},
				 {"from":[8,0,0.8],"to":[8,16,15.2],"rotation":{"origin":[8,8,8],"axis":"y","angle":45,"rescale":true},"shade":false,
				  "faces":{"west":{"uv":[0,0,16,16],"texture":"#cross"},"east":{"uv":[0,0,16,16],"texture":"#cross"}}}]
				""").getAsJsonArray();
	}

	private static int cobwebOutline(Path assets) throws IOException {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		Path tex = assets.resolve("textures/block/cobweb_outline.png");
		Files.createDirectories(tex.getParent());
		com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(16, 16, true);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) img.setPixel(x, y, 0xFF000000 | s.cobwebColor);
		save(tex, img);
		img.close();
		Path model = assets.resolve("models/block/cobweb.json");
		Files.createDirectories(model.getParent());
		save(model, cobwebModel(s.cobwebWidth, s.cobwebShowWeb));
		return 2;
	}

	/** How many Studio files without a category went into the pack last time (then the pack is needed). */
	static int studioExtras;

	/**
	 * Studio works for items that belong to no category (like a blaze rod) are always used. Works for items that
	 * have a category (totem, swords ...) are only used when the Studio pack is chosen there (see the loop above).
	 */
	private static int studioExtras(Path assets, List<Category> categories, PackLibrary library) throws IOException {
		SourcePack pack = library.get(StudioScreen.PACK);
		if (pack == null) return 0;
		int n = 0;
		for (String path : pack.allPaths()) {
			if (!path.startsWith("textures/")) continue;
			boolean inCategory = false;
			for (Category c : categories) {
				if (c.id.equals(DefaultCategories.FULL_PACK)) continue;
				if (c.matches(path)) {
					inCategory = true;
					break;
				}
			}
			if (inCategory) continue;
			Path target = assets.resolve(path).normalize();
			if (!target.startsWith(assets)) continue;
			Files.createDirectories(target.getParent());
			save(target, pack.read(path));
			n++;
		}
		return n;
	}

	/** Rebuilds the output pack from the saved selection and reloads (used by settings toggles). */
	public static void rebuildAndApply() {
		buildAndApply(PackMixerConfig.loadCategories(), PackMixerConfig.loadSelection(), null);
	}

	public static void applyInGame(boolean enabled) {
		// features that live in the output pack need it even when no textures are chosen
		enabled = enabled || PackMixerConfig.settings().ancientDebris || PackMixerConfig.settings().cobwebOutline || studioExtras > 0;
		Minecraft mc = Minecraft.getInstance();
		PackRepository repo = mc.getResourcePackRepository();
		repo.reload();

		List<String> before = new ArrayList<>(mc.options.resourcePacks);
		String id = PackMixerConfig.OUTPUT_PACK_ID;
		repo.removePack(id);
		repo.removePack("file/" + PackMixerConfig.OLD_OUTPUT_PACK_NAME); // renamed in 1.13
		if (enabled && repo.isAvailable(id)) {
			repo.addPack(id); // added last = highest priority
		}
		SkyboxRenderer.markDirty();
		QuickReload.run(mc.getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME), () -> {
			mc.options.updateResourcePacks(repo); // saves options.txt and reloads if the list changed
			if (before.equals(mc.options.resourcePacks)) {
				mc.reloadResourcePacks(); // list unchanged, but the files inside changed
			}
		});
	}

	private static final String OP_TEXTURE = "textures/item/enchanted_golden_apple.png";
	private static final Pattern LAYER0 = Pattern.compile("\"layer0\"\\s*:\\s*\"(?:minecraft:)?([a-z0-9_./-]+)\"");

	/**
	 * In vanilla the OP gap uses the normal golden apple texture. So both can come from different packs, the OP gap
	 * gets its own texture ("item/enchanted_golden_apple") and model: from the pack chosen for OP gaps, or the
	 * vanilla apple when only normal gaps were changed. A purple glint shine is drawn into that texture, so OP gaps
	 * are always easy to tell apart (even with a very weak glint from a pack) – normal gaps stay without.
	 */
	private static String appleOf, appleMeta;
	private static byte[] applePng;

	private static int enchantedApple(Path assets, Map<String, String> selection, PackLibrary library) throws IOException {
		String opName = selection.get(DefaultCategories.ENCHANTED_APPLE);
		SourcePack op = opName == null ? null : library.get(opName);
		if (op == null && selection.get("golden_apple") == null) return 0; // both vanilla: nothing to do
		byte[] png = null, meta = null;
		if (op != null) {
			String src = null;
			// the pack's own OP gap texture (from its model, or under the vanilla-like name)
			if (op.has("models/item/enchanted_golden_apple.json")) {
				Matcher m = LAYER0.matcher(new String(op.read("models/item/enchanted_golden_apple.json"), StandardCharsets.UTF_8));
				if (m.find() && !m.group(1).equals("item/golden_apple") && op.has("textures/" + m.group(1) + ".png"))
					src = "textures/" + m.group(1) + ".png";
			}
			if (src == null && op.has(OP_TEXTURE)) src = OP_TEXTURE;
			if (src == null && op.has("textures/item/golden_apple.png")) src = "textures/item/golden_apple.png";
			if (src != null) {
				png = op.read(src);
				if (op.has(src + ".mcmeta")) meta = op.read(src + ".mcmeta");
			}
		}
		if (png == null) {
			try {
				png = PreviewCache.readVanilla("textures/item/golden_apple.png");
			} catch (Exception e) {
				PackMixerClient.LOGGER.warn("No vanilla golden apple texture", e);
			}
			if (png == null) return 0;
		}
		Path texture = assets.resolve(OP_TEXTURE);
		Files.createDirectories(texture.getParent());
		int frametime = 1;
		if (meta != null) {
			Matcher ft = Pattern.compile("\"frametime\"\\s*:\\s*(\\d+)").matcher(new String(meta, StandardCharsets.UTF_8));
			if (ft.find()) frametime = Math.max(1, Integer.parseInt(ft.group(1)));
		}
		String same = java.util.Arrays.hashCode(png) + "|" + png.length + "|" + java.util.Arrays.hashCode(meta);
		if (same.equals(appleOf)) { // the same apple as last time: its shine doesn't have to be drawn again
			save(texture, applePng);
			save(assets.resolve(OP_TEXTURE + ".mcmeta"), appleMeta);
		} else try (com.mojang.blaze3d.platform.NativeImage img = com.mojang.blaze3d.platform.NativeImage.read(new java.io.ByteArrayInputStream(png))) {
			int w = img.getWidth();
			int srcFrames = meta != null && img.getHeight() >= 2 * w && img.getHeight() % w == 0 ? img.getHeight() / w : 1;
			int h = srcFrames > 1 ? w : img.getHeight();
			// one shine sweep about every 1.6 s; long enough to also play the pack's own animation once
			int ticks = Math.max(32, srcFrames > 1 ? srcFrames * frametime : 32);
			if (w > 128) ticks = Math.min(ticks, 16);
			int sweeps = Math.max(1, Math.round(ticks / 32f));
			try (com.mojang.blaze3d.platform.NativeImage strip = new com.mojang.blaze3d.platform.NativeImage(w, h * ticks, true)) {
				for (int f = 0; f < ticks; f++) {
					int sf = srcFrames > 1 ? (f / frametime) % srcFrames : 0;
					float phase = (f * (float) sweeps / ticks) % 1f;
					for (int y = 0; y < h; y++)
						for (int x = 0; x < w; x++) {
							int p = img.getPixel(x, sf * h + y);
							if ((p >>> 24) < 8) {
								strip.setPixel(x, f * h + y, 0);
								continue;
							}
							float pos = (x + y) / (float) (w + h); // diagonal 0..1
							float band = 0;
							for (float off : new float[]{0f, 0.5f}) {
								float d = pos - (phase + off) * 1.4f + 0.2f;
								d -= Math.round(d / 1.4f) * 1.4f;
								band = Math.max(band, (1 - Math.abs(d) / 0.16f) * (off == 0 ? 1f : 0.55f));
							}
							float k = 0.22f + 0.8f * Math.max(0, band);
							int r = Math.min(255, ((p >> 16) & 0xFF) + (int) (170 * k));
							int g = Math.min(255, ((p >> 8) & 0xFF) + (int) (95 * k));
							int b = Math.min(255, (p & 0xFF) + (int) (255 * k));
							strip.setPixel(x, f * h + y, (p & 0xFF000000) | (r << 16) | (g << 8) | b);
						}
				}
				save(texture, strip);
			}
			save(assets.resolve(OP_TEXTURE + ".mcmeta"), ticks > 1
					? "{\"animation\": {\"frametime\": 1, \"width\": " + w + ", \"height\": " + h + "}}\n" : "{}\n");
			applePng = Files.readAllBytes(texture);
			appleMeta = Files.readString(assets.resolve(OP_TEXTURE + ".mcmeta"));
			appleOf = same;
		} catch (IOException e) {
			PackMixerClient.LOGGER.warn("OP gap texture failed, using it without shine", e);
			save(texture, png);
			if (meta != null) save(assets.resolve(OP_TEXTURE + ".mcmeta"), meta);
		}
		Map<String, byte[]> files = new LinkedHashMap<>();
		files.put("models/item/enchanted_golden_apple.json", """
				{"parent": "minecraft:item/generated", "textures": {"layer0": "minecraft:item/enchanted_golden_apple"}}
				""".getBytes(StandardCharsets.UTF_8));
		files.put("items/enchanted_golden_apple.json", """
				{"model": {"type": "minecraft:model", "model": "minecraft:item/enchanted_golden_apple"}}
				""".getBytes(StandardCharsets.UTF_8));
		return write(assets, files) + 2;
	}

	private static int write(Path assets, Map<String, byte[]> files) throws IOException {
		int n = 0;
		for (Map.Entry<String, byte[]> e : files.entrySet()) {
			Path target = assets.resolve(e.getKey()).normalize();
			if (!target.startsWith(assets)) continue;
			save(target, e.getValue());
			n++;
		}
		return n;
	}

	private static final Pattern REFERENCE = Pattern.compile("\"(?:minecraft:)?((?:item|block|entity|custom|models?|textures?)/[a-z0-9_./-]+)\"");

	/**
	 * Reads the files and follows references inside model JSONs (e.g. a 3D sword model that
	 * uses extra textures or a parent model), so custom models arrive complete.
	 */
	static Map<String, byte[]> withDependencies(SourcePack pack, List<String> files) throws IOException {
		Map<String, byte[]> result = new LinkedHashMap<>();
		Deque<String> todo = new ArrayDeque<>(files);
		Set<String> seen = new HashSet<>(files);
		while (!todo.isEmpty()) {
			List<String> batch = new ArrayList<>(todo);
			todo.clear();
			for (Map.Entry<String, byte[]> e : pack.readAll(batch).entrySet()) {
				result.put(e.getKey(), e.getValue());
				if (e.getKey().endsWith(".properties")) { // OptiFine sky: source=./sky1.png etc.
					String key = e.getKey();
					String folder = key.substring(0, key.lastIndexOf('/') + 1);
					for (String line : new String(e.getValue(), StandardCharsets.UTF_8).split("\\R")) {
						line = line.trim();
						if (!line.startsWith("source")) continue;
						int eq = line.indexOf('=');
						if (eq < 0) continue;
						String src = line.substring(eq + 1).trim();
						String ref = src.startsWith("./") ? folder + src.substring(2)
								: src.startsWith("~/") ? "optifine/" + src.substring(2)
								: src.startsWith("assets/minecraft/") ? src.substring(17)
								: src.contains(":") ? src.substring(src.indexOf(':') + 1) : src;
						if (pack.has(ref) && seen.add(ref)) todo.add(ref);
					}
					continue;
				}
				if (!e.getKey().endsWith(".json")) continue;
				Matcher m = REFERENCE.matcher(new String(e.getValue(), StandardCharsets.UTF_8));
				while (m.find()) {
					String ref = m.group(1);
					for (String candidate : List.of("models/" + ref + ".json", "textures/" + ref + ".png",
							"textures/" + ref + ".png.mcmeta", ref, ref + ".png", ref + ".json")) {
						if (pack.has(candidate) && seen.add(candidate)) todo.add(candidate);
					}
				}
			}
		}
		return result;
	}

	/**
	 * Many items share the same parts of Minecraft, above all the base model item/generated. If a pack changed such a
	 * part (a low totem often comes with a smaller item/generated), only the chosen category may get it: the part is
	 * stored under a name of its own and the models of this category point there. Otherwise every other item would
	 * change with it.
	 */
	static Map<String, byte[]> ownParts(String categoryId, List<String> chosen, Map<String, byte[]> files) {
		String own = "testo_" + categoryId.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
		Set<String> direct = new HashSet<>(chosen);
		Map<String, String> moved = new java.util.HashMap<>(); // old path -> new path
		for (String path : files.keySet()) {
			String file = path.endsWith(".mcmeta") ? path.substring(0, path.length() - 7) : path;
			if (direct.contains(file) || !isShared(file)) continue;
			int a = file.indexOf('/', file.indexOf('/') + 1); // textures/item/ | models/block/ stay in front (texture atlas)
			moved.put(path, path.substring(0, a + 1) + own + path.substring(a));
		}
		if (moved.isEmpty()) return files;
		Map<String, byte[]> result = new LinkedHashMap<>();
		for (Map.Entry<String, byte[]> e : files.entrySet()) {
			byte[] data = e.getValue();
			if (e.getKey().endsWith(".json")) {
				try {
					com.google.gson.JsonElement json = com.google.gson.JsonParser.parseString(new String(data, StandardCharsets.UTF_8));
					if (repoint(json, false, moved)) data = json.toString().getBytes(StandardCharsets.UTF_8);
				} catch (RuntimeException broken) { // the game can't read it either
					PackMixerClient.LOGGER.warn("Model {} is not valid", e.getKey());
				}
			}
			result.put(moved.getOrDefault(e.getKey(), e.getKey()), data);
		}
		return result;
	}

	/** A model or an item/block texture that Minecraft itself has too. */
	private static boolean isShared(String path) {
		if (!path.startsWith("models/item/") && !path.startsWith("models/block/") && !path.startsWith("textures/item/") && !path.startsWith("textures/block/")) return false;
		return BuiltinPacks.vanillaText(path) != null;
	}

	/** Lets every reference to a moved file point to its new place; true if something changed. */
	private static boolean repoint(com.google.gson.JsonElement el, boolean textures, Map<String, String> moved) {
		boolean changed = false;
		if (el.isJsonArray()) {
			for (com.google.gson.JsonElement x : el.getAsJsonArray()) changed |= repoint(x, textures, moved);
		} else if (el.isJsonObject()) {
			for (Map.Entry<String, com.google.gson.JsonElement> e : el.getAsJsonObject().entrySet()) {
				com.google.gson.JsonElement v = e.getValue();
				boolean tex = textures || e.getKey().equals("textures");
				if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) {
					changed |= repoint(v, tex, moved);
					continue;
				}
				String ref = v.getAsString();
				if (ref.startsWith("minecraft:")) ref = ref.substring(10);
				String to = tex ? moved.get("textures/" + ref + ".png") : moved.get("models/" + ref + ".json");
				if (to == null) continue;
				e.setValue(new com.google.gson.JsonPrimitive("minecraft:" + to.substring(to.indexOf('/') + 1, to.lastIndexOf('.'))));
				changed = true;
			}
		}
		return changed;
	}


	private PackBuilder() {
	}
}
