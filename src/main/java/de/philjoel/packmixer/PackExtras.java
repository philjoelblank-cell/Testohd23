package de.philjoel.packmixer;

import com.mojang.blaze3d.platform.NativeImage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static de.philjoel.packmixer.BuiltinPacks.*;

/**
 * The parts of a built-in pack that are not plain items: things you see placed / worn / thrown
 * (end crystal, shield, armor on the body, elytra wings, trident, wind charge, chests), fire, hotbar,
 * hunger bar, sun and a custom sky box (OptiFine format, drawn by {@link SkyboxRenderer}).
 */
final class PackExtras {
	private PackExtras() {
	}

	static void generate(BuiltinPacks.Theme th, Path a, Path root) {
		// ---- end crystal when placed
		safe(() -> recolorTo(th, "entity/end_crystal/end_crystal.png", a, brighter(th.ramp())));
		// ---- shield (entity texture = what you hold and see on screen)
		for (String p : new String[]{"entity/shield_base_nopattern.png", "entity/shield_base.png", "entity/shield/base.png", "entity/shield/base_nopattern.png"}) {
			safe(() -> shield(th, p, a));
		}
		// ---- armor on the body + armor items
		for (String mat : new String[]{"diamond", "netherite", "iron", "gold", "chainmail", "copper"}) {
			safe(() -> recolorTo(th, "entity/equipment/humanoid/" + mat + ".png", a, th.ramp()));
			safe(() -> recolorTo(th, "entity/equipment/humanoid_leggings/" + mat + ".png", a, th.ramp()));
			String item = mat.equals("gold") ? "golden" : mat;
			for (String piece : new String[]{"helmet", "chestplate", "leggings", "boots"}) {
				safe(() -> recolorTo(th, "item/" + item + "_" + piece + ".png", a, th.ramp()));
			}
		}
		// ---- elytra wings + item
		safe(() -> recolorTo(th, "entity/equipment/wings/elytra.png", a, th.ramp()));
		safe(() -> recolorTo(th, "item/elytra.png", a, th.ramp()));
		safe(() -> recolorTo(th, "item/broken_elytra.png", a, th.ramp()));
		// ---- trident (thrown + item), wind charge projectile, crossbow
		safe(() -> recolorTo(th, "entity/trident.png", a, th.ramp()));
		safe(() -> toolTo(th, "item/trident.png", a));
		safe(() -> recolorTo(th, "entity/projectiles/wind_charge.png", a, brighter(th.ramp())));
		for (String c : new String[]{"crossbow_standby", "crossbow_pulling_0", "crossbow_pulling_1", "crossbow_pulling_2",
				"crossbow_arrow", "crossbow_firework"}) {
			safe(() -> toolTo(th, "item/" + c + ".png", a));
		}
		// ---- spears (inventory + in hand)
		for (String mat : new String[]{"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"}) {
			safe(() -> toolTo(th, "item/" + mat + "_spear.png", a));
			safe(() -> toolTo(th, "item/" + mat + "_spear_in_hand.png", a));
		}
		// ---- animated mace + spears for the energy packs
		if (BuiltinPacks.ENERGY.containsKey(th.name())) safe(() -> energy(th, a));
		// ---- chests
		for (String c : new String[]{"normal", "normal_left", "normal_right"}) {
			safe(() -> recolorTo(th, "entity/chest/" + c + ".png", a, th.ramp()));
		}
		// ---- fire (animated)
		for (String f : new String[]{"fire_0", "fire_1"}) {
			safe(() -> lowFire(th, "block/" + f + ".png", a));
		}
		// ---- hotbar
		safe(() -> recolorTo(th, "gui/sprites/hud/hotbar.png", a, th.ramp()));
		safe(() -> recolorTo(th, "gui/sprites/hud/hotbar_selection.png", a, brighter(th.ramp())));
		// ---- hunger bar
		for (String f : new String[]{"food_full", "food_half"}) {
			safe(() -> recolorTo(th, "gui/sprites/hud/" + f + ".png", a, th.heartRamp()));
		}
		// ---- sun + sky box
		safe(() -> sun(th, a));
		safe(() -> sky(th, root));
	}

	/** Sun as a glowing star with light rays (drawn additively: black = invisible). */
	private static void sun(BuiltinPacks.Theme th, Path a) throws Exception {
		int n = 256;
		NativeImage img = new NativeImage(n, n, true);
		int tint = mix(skyColors(th)[2], 0xFFF4D0, 0.55);
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				double dx = (x - n / 2 + 0.5) / (n / 2.0), dy = (y - n / 2 + 0.5) / (n / 2.0);
				double r = Math.sqrt(dx * dx + dy * dy);
				double core = Math.exp(-r * r * 90);
				double halo = Math.exp(-r * 6) * 0.55;
				double rays = (Math.exp(-Math.abs(dx - dy) * 60) + Math.exp(-Math.abs(dx + dy) * 60)) * Math.max(0, 1 - r) * 0.45
						+ (Math.exp(-Math.abs(dy) * 90) * 0.25) * Math.max(0, 1 - r * 1.1);
				double v = Math.min(1, core * 1.4 + halo + rays);
				int col = mix(0x000000, mix(tint, 0xFFFFFF, core), v);
				img.setPixel(x, y, 0xFF000000 | col);
			}
		BuiltinPacks.ctx().current = null;
		save(img, a.resolve("environment/celestial/sun.png"));
	}

	/**
	 * Energy packs (black / turquoise): mace and spears get a glowing band of light that runs over them
	 * (animated texture, 16 frames), like the big PvP packs.
	 */
	private static void energy(BuiltinPacks.Theme th, Path a) throws Exception {
		int glow = BuiltinPacks.ENERGY.get(th.name());
		java.util.List<String> paths = new java.util.ArrayList<>(java.util.List.of("item/mace.png"));
		for (String mat : new String[]{"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"}) {
			paths.add("item/" + mat + "_spear.png");
			paths.add("item/" + mat + "_spear_in_hand.png");
		}
		for (String path : paths) {
			Path file = a.resolve(path);
			if (!Files.exists(file)) continue;
			NativeImage base;
			try (java.io.InputStream in = Files.newInputStream(file)) {
				base = NativeImage.read(in);
			}
			int w = base.getWidth(), h = Math.min(base.getHeight(), w), frames = 16;
			NativeImage strip = new NativeImage(w, h * frames, true);
			// distance of every empty pixel to the weapon (for the dark smoke around it)
			int reach = Math.max(2, w / 6);
			int[] dist = new int[w * h];
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) {
					int best = 99;
					for (int dy = -reach; dy <= reach; dy++)
						for (int dx = -reach; dx <= reach; dx++) {
							int nx = x + dx, ny = y + dy;
							if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
							if ((base.getPixel(nx, ny) >>> 24) >= 10) best = Math.min(best, Math.max(Math.abs(dx), Math.abs(dy)));
						}
					dist[y * w + x] = best;
				}
			double cell = w / 16.0;
			for (int f = 0; f < frames; f++) {
				double pos = f / (double) frames * 2.4 - 0.7;              // band from the handle to the tip
				double pulse = 0.5 + 0.5 * Math.sin(f / (double) frames * Math.PI * 2);
				for (int y = 0; y < h; y++)
					for (int x = 0; x < w; x++) {
						int p = base.getPixel(x, y);
						// dark smoke clouds that drift upwards around the weapon (loops: noise sampled on a circle)
						double th2 = f / (double) frames * Math.PI * 2;
						double smoke = fbm(x / cell * 0.45 + Math.sin(th2) * 1.2, (y / cell) * 0.45 + f / (double) frames * 3.0, Math.cos(th2) * 1.2, 77);
						if ((p >>> 24) < 10) {
							int dd = dist[y * w + x];
							double sa = dd > reach ? 0 : Math.max(0, Math.min(1, (smoke - 0.36) * 3.6)) * (1.35 - dd / (double) (reach + 1));
							sa = Math.round(Math.max(0, Math.min(1, sa)) * 4) / 4.0;     // blocky puffs
							strip.setPixel(x, f * h + y, sa <= 0 ? 0 : ((int) (sa * 235) << 24) | 0x07070C);
							continue;
						}
						double d = (x + (h - 1 - y)) / (double) (w + h - 2);  // 0 handle .. 1 tip
						double band = Math.exp(-Math.pow((d - pos) * 7, 2));
						double l = lum(p) / 255.0;
						double edge = l > 0.55 ? (l - 0.55) * 0.9 * (0.6 + 0.4 * pulse) : 0; // bright parts breathe
						int c = mix(p & 0xFFFFFF, glow, Math.min(1, band * 0.85 + edge));
						if (band > 0.75) c = mix(c, 0xFFFFFF, (band - 0.75) * 1.6);
						double over = Math.max(0, Math.min(1, (smoke - 0.5) * 2.5)) * 0.35;   // a little smoke over it too
						c = mix(c, 0x07070C, Math.round(over * 4) / 4.0);
						strip.setPixel(x, f * h + y, (p & 0xFF000000) | c);
					}
			}
			base.close();
			BuiltinPacks.Theme keep = BuiltinPacks.ctx().current;
			BuiltinPacks.ctx().current = null; // already coloured
			save(strip, file);
			BuiltinPacks.ctx().current = keep;
			Files.writeString(file.resolveSibling(file.getFileName() + ".mcmeta"),
					"{\"animation\": {\"frametime\": 2, \"interpolate\": true}}\n", StandardCharsets.UTF_8);
		}
	}

	/** Low fire: the flames are moved down, so burning doesn't cover half of the screen any more. */
	private static void lowFire(BuiltinPacks.Theme th, String path, Path a) throws Exception {
		NativeImage img = vanilla(path);
		if (img == null) return;
		recolor(img, brighter(th.ramp()), 0);
		int w = img.getWidth(), h = img.getHeight(), fh = Math.min(w, h);
		int shift = fh * 7 / 16;
		for (int f = 0; f < h / fh; f++)
			for (int x = 0; x < w; x++)
				for (int y = fh - 1; y >= 0; y--) {
					int src = y - shift;
					img.setPixel(x, f * fh + y, src >= 0 ? img.getPixel(x, f * fh + src) : 0);
				}
		save(img, a.resolve(path));
		copyMeta(path, a);
	}

	private static void recolorTo(BuiltinPacks.Theme th, String path, Path a, int[] ramp) throws Exception {
		NativeImage img = vanilla(path);
		if (img == null) return;
		recolor(img, ramp, 0);
		save(img, a.resolve(path));
	}

	private static void toolTo(BuiltinPacks.Theme th, String path, Path a) throws Exception {
		NativeImage img = vanilla(path);
		if (img == null) return;
		recolorTool(img, th, true, 0);
		save(img, a.resolve(path));
	}

	// ======================================================================= shield

	/**
	 * Shield: front in the theme colours with a bright rim, an inner frame and a big emblem; the back and edges
	 * keep the wood / iron look in theme colours. Shields live in a texture atlas, so they can be animated:
	 * a shine runs over the front and the emblem glows (V1 packs get their element wave on top instead).
	 */
	private static void shield(BuiltinPacks.Theme th, String path, Path a) throws Exception {
		NativeImage img = vanilla(path);
		if (img == null) return;
		int w = img.getWidth(), h = img.getHeight(), s = Math.max(1, w / 64);
		int[] rim = brighter(brighter(th.ramp()));
		int[] stops = BuiltinPacks.GRADIENTS.get(th.name());
		int light = th.style().christmas() ? 0xFFE8A0 : stops != null ? stops[stops.length - 1] : ramp(rim, 0.95);
		int deep = stops != null ? BuiltinPacks.darken(stops[0], 0.55) : ramp(th.ramp(), 0.12);
		int mid = stops != null ? stops[0] : ramp(th.ramp(), 0.55);
		boolean emblem = !path.endsWith("shield_base.png") && !path.endsWith("shield/base.png");
		String[] art = th.style().christmas() ? new String[]{
				"...#...",
				"..###..",
				"#######",
				".#####.",
				"..###..",
				".##.##.",
				"##...##"} : new String[]{
				"...#...",
				"..#+#..",
				".#+++#.",
				"#++#++#",
				".#+++#.",
				"..#+#..",
				"...#..."};
		int[] base = new int[w * h];
		boolean[] front = new boolean[w * h], mark = new boolean[w * h];
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				int p = img.getPixel(x, y);
				int al = p >>> 24;
				if (al < 10) {
					base[y * w + x] = p;
					continue;
				}
				int gx = x / s, gy = y / s;
				double t = lum(p) / 255.0;
				int c;
				if (gx >= 1 && gx < 13 && gy >= 1 && gy < 23) { // front face
					front[y * w + x] = true;
					boolean outer = gx == 1 || gx == 12 || gy == 1 || gy == 22;
					boolean inner = gx == 2 || gx == 11 || gy == 2 || gy == 21;
					if (outer) c = BuiltinPacks.gradientAt(new int[]{BuiltinPacks.darken(light, 0.7), light}, 0.4 + t * 0.6);
					else if (inner) c = deep;
					else c = BuiltinPacks.gradientAt(new int[]{deep, mid, BuiltinPacks.gradientAt(new int[]{mid, light}, 0.45)},
							0.25 + (1 - (gy - 3) / 18.0) * 0.55 + (t - 0.5) * 0.25);
					int ex = gx - 3, ey = gy - 8;
					if (emblem && ex >= 0 && ey >= 0 && ey < art.length && ex < art[ey].length() && art[ey].charAt(ex) != '.') {
						c = art[ey].charAt(ex) == '#' ? light : BuiltinPacks.darken(light, 0.55);
						mark[y * w + x] = true;
					}
				} else {
					int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
					int sat = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
					c = sat < 28 ? ramp(rim, 0.2 + t * 0.8) : ramp(th.ramp(), 0.15 + t * 0.85);
				}
				base[y * w + x] = (al << 24) | c;
			}
		img.close();
		boolean animate = path.contains("entity/shield/") && BuiltinPacks.ctx().element == null;
		int frames = animate ? 16 : 1;
		NativeImage out = new NativeImage(w, h * frames, true);
		for (int f = 0; f < frames; f++) {
			double pos = f / 16.0 * 1.7 - 0.35, glow = 0.5 + 0.5 * Math.sin(f / 16.0 * Math.PI * 2);
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) {
					int p = base[y * w + x];
					if (animate && front[y * w + x]) {
						int gx = x / s, gy = y / s;
						double d = ((gx - 1) + (gy - 1) * 0.55) / (11 + 21 * 0.55);
						double band = Math.exp(-Math.pow((d - pos) * 9, 2));
						int c = p & 0xFFFFFF;
						if (mark[y * w + x]) c = BuiltinPacks.gradientAt(new int[]{c, 0xFFFFFF}, 0.15 + glow * 0.35);
						c = BuiltinPacks.gradientAt(new int[]{c, 0xFFFFFF}, band * 0.55);
						if (BuiltinPacks.hash(gx * 7 + f * 31, gy * 13) % 97 == 0) c = BuiltinPacks.gradientAt(new int[]{c, 0xFFFFFF}, 0.8);
						p = (p & 0xFF000000) | c;
					}
					out.setPixel(x, f * h + y, p);
				}
		}
		save(out, a.resolve(path));
		if (animate) Files.writeString(a.resolve(path + ".mcmeta"), "{\"animation\": {\"frametime\": 2}}\n", StandardCharsets.UTF_8);
	}

	// ======================================================================= sky box

	static final int FACE = 512;

	/** Rotation of every cell of the OptiFine 3x2 sky box image (same order as OptiFine draws them). */
	static double[] faceToBox(int side, double x, double y, double z) {
		double[] v = {x, y, z};
		switch (side) {
			case 1 -> v = rotX(v, 90);
			case 0 -> v = rotX(v, -90);
			case 5 -> v = rotZ(v, 90);
			case 2 -> v = rotZ(v, 180);
			case 3 -> v = rotZ(v, 270);
			default -> {
			}
		}
		v = rotZ(v, -90);
		v = rotX(v, 90);
		return v;
	}

	static double[] rotX(double[] v, double deg) {
		double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
		return new double[]{v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c};
	}

	static double[] rotZ(double[] v, double deg) {
		double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
		return new double[]{v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]};
	}

	interface SkyColor {
		/** @return ARGB for a direction (normalised) */
		int at(double x, double y, double z);
	}

	interface SkyColorIdx {
		int at(int i, double x, double y, double z);
	}

	interface Field {
		double at(double x, double y, double z);
	}

	/** Noise fields are the same for every pack (only the colours differ): computed once, then reused. */
	private static final java.util.Map<String, float[]> FIELDS = new java.util.concurrent.ConcurrentHashMap<>();

	static synchronized float[] field(String key, Field f) {
		float[] cached = FIELDS.get(key);
		if (cached != null) return cached;
		float[] v = new float[6 * FACE * FACE];
		forEachDir((i, x, y, z) -> {
			v[i] = (float) f.at(x, y, z);
			return 0;
		});
		FIELDS.put(key, v);
		return v;
	}

	/** Frees the cached noise after all packs were generated. */
	static synchronized void clearFields() {
		FIELDS.clear();
	}

	private static void forEachDir(SkyColorIdx fn) {
		java.util.stream.IntStream.range(0, 6 * FACE).parallel().forEach(row -> {
			int side = row / FACE, py = row % FACE;
			for (int px = 0; px < FACE; px++) {
				double lx = -1 + 2 * (px + 0.5) / FACE, lz = -1 + 2 * (py + 0.5) / FACE;
				double[] d = faceToBox(side, lx, -1, lz);
				double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
				fn.at(row * FACE + px, d[0] / len, d[1] / len, d[2] / len);
			}
		});
	}

	static NativeImage skyImageIdx(SkyColorIdx color) {
		NativeImage img = new NativeImage(FACE * 3, FACE * 2, true);
		int[] out = new int[6 * FACE * FACE];
		forEachDir((i, x, y, z) -> {
			out[i] = color.at(i, x, y, z);
			return 0;
		});
		for (int i = 0; i < out.length; i++) {
			int row = i / FACE, side = row / FACE, py = row % FACE, px = i % FACE;
			img.setPixel((side % 3) * FACE + px, (side / 3) * FACE + py, out[i]);
		}
		return img;
	}

	static NativeImage skyImage(SkyColor color) {
		NativeImage img = new NativeImage(FACE * 3, FACE * 2, true);
		for (int side = 0; side < 6; side++) {
			int cx = (side % 3) * FACE, cy = (side / 3) * FACE;
			for (int py = 0; py < FACE; py++)
				for (int px = 0; px < FACE; px++) {
					double lx = -1 + 2 * (px + 0.5) / FACE, lz = -1 + 2 * (py + 0.5) / FACE;
					double[] d = faceToBox(side, lx, -1, lz);
					double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
					img.setPixel(cx + px, cy + py, color.at(d[0] / len, d[1] / len, d[2] / len));
				}
		}
		return img;
	}

	/** Paints a small dot into the sky box for a direction (used for stars). */
	static void dot(NativeImage img, double x, double y, double z, int argb, int size) {
		for (int side = 0; side < 6; side++) {
			// inverse of faceToBox: try each face, the one where the direction hits the y = -1 plane
			double[] ax = faceToBox(side, 1, 0, 0), ay = faceToBox(side, 0, 1, 0), az = faceToBox(side, 0, 0, 1);
			double lx = x * ax[0] + y * ax[1] + z * ax[2];
			double ly = x * ay[0] + y * ay[1] + z * ay[2];
			double lz = x * az[0] + y * az[1] + z * az[2];
			if (ly >= -1e-6) continue;
			double u = lx / -ly, v = lz / -ly;
			if (Math.abs(u) > 1 || Math.abs(v) > 1) continue;
			int px = (int) ((u + 1) / 2 * FACE), py = (int) ((v + 1) / 2 * FACE);
			int cx = (side % 3) * FACE, cy = (side / 3) * FACE;
			for (int dx = 0; dx < size; dx++)
				for (int dy = 0; dy < size; dy++) {
					int qx = Math.min(FACE - 1, px + dx), qy = Math.min(FACE - 1, py + dy);
					img.setPixel(cx + qx, cy + qy, argb);
				}
			return;
		}
	}

	/** Like {@link #dot} but mixed over what is already there (soft halos around bright stars). */
	static void glowDot(NativeImage img, double x, double y, double z, int rgb, double alpha, int size) {
		for (int side = 0; side < 6; side++) {
			double[] ax = faceToBox(side, 1, 0, 0), ay = faceToBox(side, 0, 1, 0), az = faceToBox(side, 0, 0, 1);
			double lx = x * ax[0] + y * ax[1] + z * ax[2];
			double ly = x * ay[0] + y * ay[1] + z * ay[2];
			double lz = x * az[0] + y * az[1] + z * az[2];
			if (ly >= -1e-6) continue;
			double u = lx / -ly, v = lz / -ly;
			if (Math.abs(u) > 1 || Math.abs(v) > 1) continue;
			int px = (int) ((u + 1) / 2 * FACE), py = (int) ((v + 1) / 2 * FACE);
			int cx = (side % 3) * FACE, cy = (side / 3) * FACE;
			double r = size / 2.0;
			for (int dx = -size; dx <= size; dx++)
				for (int dy = -size; dy <= size; dy++) {
					double d = Math.sqrt(dx * dx + dy * dy) / Math.max(0.5, r);
					double k = alpha * Math.exp(-d * d * 1.2);
					if (k < 0.02) continue;
					int qx = Math.max(0, Math.min(FACE - 1, px + dx)), qy = Math.max(0, Math.min(FACE - 1, py + dy));
					int old = img.getPixel(cx + qx, cy + qy);
					img.setPixel(cx + qx, cy + qy, 0xFF000000 | mix(old & 0xFFFFFF, rgb, Math.min(1, k)));
				}
			return;
		}
	}

	private static double noise(double x, double y, double z) {
		int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
		double fx = x - ix, fy = y - iy, fz = z - iz;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		fz = fz * fz * (3 - 2 * fz);
		double v = 0;
		for (int dz = 0; dz <= 1; dz++)
			for (int dy = 0; dy <= 1; dy++)
				for (int dx = 0; dx <= 1; dx++) {
					double h = (Math.floorMod(hash(hash(ix + dx, iy + dy), iz + dz), 10000)) / 10000.0;
					v += h * (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
				}
		return v;
	}

	static double fbm(double x, double y, double z, int seed) {
		return fbm(x, y, z, seed, 4);
	}

	static double fbm(double x, double y, double z, int seed, int octaves) {
		double sum = 0, amp = 0.5, f = 1;
		for (int i = 0; i < octaves; i++) {
			sum += amp * noise(x * f + seed * 17.3, y * f - seed * 7.1, z * f + seed * 3.7);
			f *= 2.1;
			amp *= 0.5;
		}
		return sum;
	}

	static int mix(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return (r << 16) | (g << 8) | bl;
	}

	/** Colours of a theme for the sky: [deep, mid, light]. */
	static int[] skyColors(BuiltinPacks.Theme th) {
		int[] g = BuiltinPacks.GRADIENTS.get(th.name());
		if (g != null) return new int[]{g[0], g[g.length / 2], g[g.length - 1]};
		if (th.style() == BuiltinPacks.Style.RAINBOW) return new int[]{0x3A1C71, 0xD76D77, 0xFFAF7B};
		int[] r = th.ramp();
		return new int[]{r[1], r[2], r[3]};
	}

	/**
	 * Two layers: a coloured day sky with soft clouds (fades in at sunrise) and a night sky with stars and a nebula
	 * in the theme colours that turns with the stars.
	 */
	static void sky(BuiltinPacks.Theme th, Path root) throws Exception {
		Path dir = root.resolve("assets/minecraft/optifine/sky/world0");
		Files.createDirectories(dir);
		if (th.name().equals("Testo Doom")) { // its own painted sky (work/doomsky/gen.py), shipped in the mod
			doomSky(dir, root);
			return;
		}
		int[] c = skyColors(th);
		int seed = Math.floorMod(th.name().hashCode(), 997);
		boolean xmas = th.style().christmas();
		boolean galaxy = th.style() == BuiltinPacks.Style.GALAXY;

		if (galaxy) { // galaxy: space sky all day, nebula + stars
			java.util.Random rg = new java.util.Random(seed);
			NativeImage space = skyImageIdx((i, x, y, z) -> {
				double n = fbm(x * 2.0, y * 2.0, z * 2.0, seed + 3);
				double band = Math.exp(-Math.pow((x * 0.5 + y * 0.85) * 2.0, 2));
				double t = Math.max(0, Math.min(1, (n - 0.3) * 1.6 + band * 0.25));
				int col = BuiltinPacks.gradientAt(BuiltinPacks.GALAXY, t * 0.85);
				col = mix(0x050418, col, Math.min(1, 0.35 + t));
				return 0xFF000000 | col;
			});
			for (int i = 0; i < 1600; i++) {
				double x = rg.nextGaussian(), y = rg.nextGaussian(), z = rg.nextGaussian();
				double len = Math.sqrt(x * x + y * y + z * z);
				dot(space, x / len, y / len, z / len, rg.nextInt(5) == 0 ? 0xFFCFF6FF : 0xFFFFFFFF, 1 + (rg.nextInt(3) == 0 ? 1 : 0) + (rg.nextInt(25) == 0 ? 1 : 0));
			}
			BuiltinPacks.ctx().current = null;
			save(space, dir.resolve("sky1.png"));
		smoothTexture(dir.resolve("sky1.png"));
			Files.writeString(dir.resolve("sky1.properties"), """
					# Made by Testo – galaxy sky (day and night)
					source=./sky1.png
					blend=alpha
					rotate=true
					speed=0.5
					""", StandardCharsets.UTF_8);
			Files.deleteIfExists(dir.resolve("sky2.png"));
			Files.deleteIfExists(dir.resolve("sky2.properties"));
			for (String old : new String[]{"sky3", "sky4"}) {
				Files.deleteIfExists(dir.resolve(old + ".png"));
				Files.deleteIfExists(dir.resolve(old + ".png.mcmeta"));
				Files.deleteIfExists(dir.resolve(old + ".properties"));
			}
			return;
		}

		// ---- day: deep saturated sky, bright horizon, big soft clouds lit from above (like the big PvP sky packs)
		int zenith = mix(c[0], c[1], 0.45), mid = c[1], horizon = mix(c[2], 0xFFFFFF, 0.55);
		int v = seed % 2, sv = 100 + v;
		float[] dayD = field("day" + v, (x, y, z) -> cloud(x, y, z, sv));
		float[] dayUp = field("dayUp" + v, (x, y, z) -> cloud(x, y - 0.05, z, sv));
		float[] cirrus = field("cirrus" + v, (x, y, z) -> fbm(x * 1.2 + 3, y * 1.2, z * 7.0, sv + 21, 5));
		NativeImage day = skyImageIdx((i, x, y, z) -> {
			double e = y;
			int sky = e >= 0 ? (e < 0.25 ? mix(horizon, mid, e / 0.25) : mix(mid, zenith, Math.min(1, (e - 0.25) / 0.75)))
					: mix(horizon, mix(c[0], 0x000000, 0.3), Math.min(1, -e * 3));
			if (e > -0.08) {
				double d = dayD[i];
				double band = Math.max(0, 1 - Math.abs(e - 0.18) * 1.8); // most clouds a bit above the horizon
				double cover = smooth(0.5 - band * 0.1, 0.66 - band * 0.08, d) * Math.min(1, (e + 0.08) * 8);
				if (cover > 0) {
					double lit = Math.max(0, Math.min(1, 0.6 + (d - dayUp[i]) * 7)); // light from above
					int shadow = mix(mix(mid, 0x8090A0, 0.4), 0xFFFFFF, 0.25);
					int cl = mix(shadow, 0xFFFFFF, lit);
					cl = mix(cl, horizon, Math.max(0, 0.25 - e)); // haze near the horizon
					double rim = cover * (1 - cover) * 4; // bright silver edges
					cl = mix(cl, 0xFFFFFF, rim * 0.35 * lit);
					sky = mix(sky, cl, Math.min(1, cover));
				}
			}
			if (e > 0.25) { // thin high streaks (cirrus)
				double ci = smooth(0.55, 0.75, cirrus[i]) * Math.min(1, (e - 0.25) * 3) * 0.35;
				sky = mix(sky, 0xFFFFFF, ci);
			}
			// soft brightening towards the horizon all around (air glow)
			if (e > -0.05 && e < 0.3) sky = mix(sky, 0xFFFFFF, (0.3 - Math.abs(e - 0.02)) * 0.25);
			return 0xFF000000 | sky;
		});
		BuiltinPacks.ctx().current = null; // no item post effects on the sky
		save(day, dir.resolve("sky1.png"));
		smoothTexture(dir.resolve("sky1.png"));
		Files.writeString(dir.resolve("sky1.properties"), """
				# Made by Testo – day sky
				source=./sky1.png
				startFadeIn=5:20
				endFadeIn=6:40
				startFadeOut=17:20
				endFadeOut=18:45
				blend=replace
				rotate=false
				""", StandardCharsets.UTF_8);

		// ---- night: dark dramatic clouds with a coloured glow behind them, stars and mountains on the horizon
		int glow = mix(c[2], c[1], 0.35);
		java.util.Random rnd = new java.util.Random(seed);
		float[] nightD = field("night" + v, (x, y, z) -> cloud(x * 0.9, y * 1.2, z * 0.9, sv + 5));
		float[] mount = field("mount" + v, (x, y, z) -> {
			double az = Math.atan2(z, x);
			return 0.04 + 0.16 * fbm(Math.cos(az) * 3, Math.sin(az) * 3, 0.3, sv + 9) + 0.05 * fbm(Math.cos(az) * 9, Math.sin(az) * 9, 0.7, sv + 2);
		});
		float[] aurora = field("aurora" + v, (x, y, z) -> fbm(x * 2, 0, z * 2, sv));
		float[] milky = field("milky" + v, (x, y, z) -> fbm(x * 5, y * 5, z * 5, sv + 31, 6));
		// the milky way: a tilted band across the sky
		double mnx = 0.42, mny = 0.32, mnz = 0.85, ml = Math.sqrt(mnx * mnx + mny * mny + mnz * mnz);
		final double bx = mnx / ml, by = mny / ml, bz = mnz / ml;
		int auroraCol = xmas ? 0x2EFF8A : mix(mix(c[2], c[1], 0.3), 0x7AFFD8, 0.35);
		NativeImage night = skyImageIdx((i, x, y, z) -> {
			double e = y;
			int sky = e >= 0 ? mix(mix(glow, 0x000000, 0.15), mix(c[0], 0x000000, 0.85), Math.min(1, Math.pow(e / 0.6, 0.7)))
					: mix(glow, 0x000000, Math.min(1, -e * 4));
			double d = nightD[i];
			double cover = smooth(0.46, 0.6, d) * Math.min(1, Math.max(0, (e + 0.05) * 6));
			if (cover > 0) {
				double rim = 1 - smooth(0.46, 0.6, d); // bright edges, dark inside
				int dark = mix(0x050208, c[0], 0.2);
				int cl = mix(dark, mix(glow, 0xFFFFFF, 0.35), Math.min(1, rim * 0.95 * (0.45 + Math.max(0, 0.45 - e) * 1.5)));
				sky = mix(sky, cl, Math.min(1, cover * 1.2));
			}
			if (e > 0) { // milky way: soft glow with dark dust lanes
				double band = Math.exp(-Math.pow((x * bx + y * by + z * bz) / 0.16, 2));
				double mw = band * (0.35 + 0.9 * milky[i]) * Math.min(1, e * 4);
				double lane = smooth(0.55, 0.7, milky[i]) * band;
				sky = mix(sky, mix(c[2], 0xFFFFFF, 0.55), Math.min(0.42, mw * 0.32));
				sky = mix(sky, 0x000000, lane * 0.25);
			}
			{ // aurora curtains (stronger at christmas)
				double curtain = Math.pow(Math.max(0, Math.sin(x * 9 + aurora[i] * 6)), 2);
				double au = curtain * Math.max(0, e - 0.15) * Math.max(0, 1 - (e - 0.15) * 1.4) * 2.2;
				sky = mix(sky, auroraCol, Math.min(xmas ? 0.5 : 0.28, au * (xmas ? 0.6 : 0.35)));
			}
			// mountains
			double m = mount[i];
			if (e < m - 0.06) sky = mix(0x020104, c[0], 0.1 + Math.max(0, (e - m + 0.12)) * 1.2);
			return 0xFF000000 | sky;
		});
		for (int i = 0; i < 3200; i++) {
			double x = rnd.nextGaussian(), y = Math.abs(rnd.nextGaussian()) + 0.15, z = rnd.nextGaussian();
			double len = Math.sqrt(x * x + y * y + z * z);
			int b = 120 + rnd.nextInt(136);
			int tint = rnd.nextInt(4) == 0 ? mix(0xFFFFFF, c[2], 0.5) : 0xFFFFFF;
			int col = 0xFF000000 | mix(0x000000, tint, b / 255.0);
			double nx = x / len, ny = y / len, nz = z / len;
			if (cloud(nx * 0.9, ny * 1.2, nz * 0.9, sv + 5) < 0.47) {
				boolean bright = rnd.nextInt(30) == 0;
				if (bright) glowDot(night, nx, ny, nz, mix(tint, c[2], 0.3), 0.45, 3);
				dot(night, nx, ny, nz, col, 1 + (rnd.nextInt(3) == 0 ? 1 : 0) + (bright ? 1 : 0));
			}
		}
		for (int i = 0; i < 2600; i++) { // many small, faint stars inside the milky way
			double x = rnd.nextGaussian(), y = rnd.nextGaussian(), z = rnd.nextGaussian();
			double len = Math.sqrt(x * x + y * y + z * z);
			double nx = x / len, ny = y / len, nz = z / len;
			double d = nx * bx + ny * by + nz * bz;
			nx -= bx * d * 0.85; ny -= by * d * 0.85; nz -= bz * d * 0.85; // pull towards the band
			len = Math.sqrt(nx * nx + ny * ny + nz * nz);
			nx /= len; ny /= len; nz /= len;
			if (ny < 0.05 || cloud(nx * 0.9, ny * 1.2, nz * 0.9, sv + 5) > 0.47) continue;
			dot(night, nx, ny, nz, 0xFF000000 | mix(0x000000, mix(0xFFFFFF, c[2], 0.25), 0.35 + rnd.nextDouble() * 0.4), 1);
		}
		save(night, dir.resolve("sky2.png"));
		smoothTexture(dir.resolve("sky2.png"));
		Files.writeString(dir.resolve("sky2.properties"), """
				# Made by Testo – night sky
				source=./sky2.png
				startFadeIn=18:40
				endFadeIn=19:35
				startFadeOut=4:20
				endFadeOut=5:20
				blend=replace
				rotate=false
				""", StandardCharsets.UTF_8);
		// ---- golden hour: a warm sky with the glow on the side of the sun and lit cloud edges
		float[] eveD = field("eve" + v, (x, y, z) -> cloud(x * 1.1, y * 1.6, z * 1.1, sv + 40));
		for (int k = 0; k < 2; k++) {
			double sunSide = k == 0 ? -1 : 1; // 0 = sunset (west), 1 = sunrise (east)
			final boolean morning = k == 1;
			NativeImage gold = skyImageIdx((i, x, y, z) -> golden(c, x * sunSide, y, z, eveD[i], morning));
			String name = k == 0 ? "sky3" : "sky4";
			save(gold, dir.resolve(name + ".png"));
			smoothTexture(dir.resolve(name + ".png"));
			Files.writeString(dir.resolve(name + ".properties"), k == 0 ? """
					# Made by Testo – sunset
					source=./sky3.png
					startFadeIn=16:50
					endFadeIn=17:55
					startFadeOut=18:35
					endFadeOut=19:30
					blend=replace
					rotate=false
					""" : """
					# Made by Testo – sunrise
					source=./sky4.png
					startFadeIn=4:10
					endFadeIn=5:00
					startFadeOut=6:05
					endFadeOut=7:10
					blend=replace
					rotate=false
					""", StandardCharsets.UTF_8);
		}
		// the sky box has its own clouds: switch the blocky vanilla clouds off
		NativeImage none = new NativeImage(1, 1, true);
		none.setPixel(0, 0, 0);
		save(none, root.resolve("assets/minecraft/textures/environment/clouds.png"));
	}

	/**
	 * Golden-hour sky for one direction: the sun is low on the +x side. Warm glow around the sun, the theme colour
	 * higher up, a pink band on the far side, clouds dark against the light with glowing edges.
	 */
	private static int golden(int[] c, double x, double y, double z, double d, boolean morning) {
		double e = y;
		int warm = morning ? 0xFFB070 : 0xFF8A3D, hot = morning ? 0xFFE6B0 : 0xFFD08A, pink = morning ? 0xF2A8C8 : 0xE07AA8;
		int top = mix(mix(c[0], 0x140C2E, 0.55), c[1], 0.25);
		int horizon = mix(warm, c[2], 0.25);
		double toSun = Math.max(0, x); // 1 = straight at the sun
		int sky;
		if (e >= 0) {
			double h = Math.pow(Math.min(1, e / 0.75), 0.55);
			sky = mix(mix(horizon, pink, 0.35), top, h);
			// glow around the sun: wide and soft, plus a tight bright core
			double wide = Math.pow(toSun, 3) * Math.exp(-e * 3.2);
			double core = Math.pow(toSun, 40) * Math.exp(-e * 9);
			sky = mix(sky, warm, Math.min(1, wide * 0.85));
			sky = mix(sky, hot, Math.min(1, core * 1.1));
			// belt of Venus: pink band low on the side away from the sun
			double belt = Math.max(0, -x) * Math.exp(-Math.pow((e - 0.12) / 0.09, 2));
			sky = mix(sky, pink, belt * 0.45);
		} else {
			sky = mix(mix(horizon, 0x1A0F24, 0.3), 0x07040C, Math.min(1, -e * 3.5));
		}
		// clouds: a layer a bit above the horizon, dark undersides, edges lit by the sun
		if (e > -0.06) {
			double band = Math.max(0, 1 - Math.abs(e - 0.14) * 2.6);
			double cover = smooth(0.52 - band * 0.08, 0.66 - band * 0.06, d) * Math.min(1, (e + 0.06) * 9);
			if (cover > 0) {
				int body = mix(mix(c[0], 0x2A1636, 0.5), pink, 0.25 + 0.35 * Math.pow(toSun, 2));
				double rim = Math.min(1, cover * (1 - cover) * 4.2);
				int edge = mix(warm, hot, Math.pow(toSun, 4));
				int cl = mix(body, edge, Math.min(1, rim * (0.45 + 0.9 * Math.pow(toSun, 2))));
				cl = mix(cl, horizon, Math.max(0, 0.2 - e) * 1.6); // haze low down
				sky = mix(sky, cl, Math.min(1, cover * 1.1));
			}
		}
		return 0xFF000000 | sky;
	}

	/**
	 * Doom sky: a green storm by day with the eye of the storm over you, at night an eclipsed green moon with
	 * aurora and lightning, and a green vortex around the zenith that slowly turns (additive layer).
	 */
	static void doomSky(Path dir, Path root) throws Exception {
		for (String n : new String[]{"sky1", "sky2", "sky3", "sky4", "sky5"}) {
			try (java.io.InputStream in = PackExtras.class.getResourceAsStream("/assets/testohd_styles/skies/doom/" + n + ".png")) {
				if (in == null) throw new java.io.IOException("doom sky " + n + " missing in the mod");
				Files.copy(in, dir.resolve(n + ".png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			smoothTexture(dir.resolve(n + ".png"));
		}
		Files.writeString(dir.resolve("sky1.properties"), """
				# Made by Testo – Doom: green storm by day
				source=./sky1.png
				startFadeIn=4:30
				endFadeIn=5:40
				startFadeOut=18:20
				endFadeOut=19:30
				blend=replace
				rotate=false
				""", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("sky2.properties"), """
				# Made by Testo – Doom: eclipsed green moon by night
				source=./sky2.png
				startFadeIn=18:20
				endFadeIn=19:30
				startFadeOut=4:30
				endFadeOut=5:40
				blend=replace
				rotate=false
				""", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("sky3.properties"), """
				# Made by Testo – Doom: green vortex over you, always turning
				source=./sky3.png
				blend=alpha
				rotate=true
				speed=6
				axis=0.0 1.0 0.0
				""", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("sky4.properties"), """
				# Made by Testo – Doom: green lightning, strikes at a new spot in the sky every few seconds
				source=./sky4.png
				blend=add
				rotate=false
				testo_flash=17
				""", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("sky5.properties"), """
				# Made by Testo – Doom: a second storm cell with its own lightning
				source=./sky5.png
				blend=add
				rotate=false
				testo_flash=29
				""", StandardCharsets.UTF_8);
		for (String old : new String[]{"sky6"}) {
			Files.deleteIfExists(dir.resolve(old + ".png"));
			Files.deleteIfExists(dir.resolve(old + ".png.mcmeta"));
			Files.deleteIfExists(dir.resolve(old + ".properties"));
		}
		NativeImage none = new NativeImage(1, 1, true);
		none.setPixel(0, 0, 0);
		save(none, root.resolve("assets/minecraft/textures/environment/clouds.png"));
		// no vanilla sun and moon in front of the vortex and the eclipsed moon (old and new texture paths)
		java.util.List<String> celestial = new java.util.ArrayList<>(java.util.List.of("textures/environment/sun.png",
				"textures/environment/moon_phases.png", "textures/environment/celestial/sun.png"));
		for (String ph : new String[]{"full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon",
				"waxing_crescent", "first_quarter", "waxing_gibbous"})
			celestial.add("textures/environment/celestial/moon/" + ph + ".png");
		for (String c : celestial) {
			NativeImage clear = new NativeImage(32, 32, true);
			clear.fillRect(0, 0, 32, 32, 0);
			Path f = root.resolve("assets/minecraft/" + c);
			Files.createDirectories(f.getParent());
			save(clear, f);
		}
	}

	/** Smooth (linear) filtering for the sky boxes instead of hard pixels. */
	private static void smoothTexture(Path png) throws java.io.IOException {
		Files.writeString(png.resolveSibling(png.getFileName() + ".mcmeta"), "{\"texture\": {\"blur\": true, \"clamp\": true}}\n", StandardCharsets.UTF_8);
	}

	/** Billowy cloud density (domain-warped noise). */
	static double cloud(double x, double y, double z, int seed) {
		double wx = fbm(x * 1.3 + 4.1, y * 1.3, z * 1.3, seed + 11) - 0.5;
		double wz = fbm(x * 1.3, y * 1.3 + 2.7, z * 1.3, seed + 12) - 0.5;
		return fbm(x * 1.5 + wx * 1.3, y * 2.6, z * 1.5 + wz * 1.3, seed, 7) * 1.03;
	}

	static double smooth(double a, double b, double v) {
		double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}
}
