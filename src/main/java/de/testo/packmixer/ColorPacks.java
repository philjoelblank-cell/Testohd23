package de.testo.packmixer;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The 30 colour packs: every texture keeps the exact vanilla drawing, only its colours change. A texture is split
 * into its materials (blade, guard, handle, gem ...) and every material gets its own colour ramp of the pack, so the
 * vanilla shading stays. Pure pixel code without Minecraft classes, so it can be checked outside of the game too.
 */
final class ColorPacks {
	/** One pack. Ramps: A main, M netherite, C guard / metal, G handle, E glow, D dark blocks, H bright main, F light frame, I inventory, S earth. */
	record Spec(String key, String name, String sky, int[] skyColors, Map<Character, int[]> ramps) {
	}

	static final Map<String, Spec> ALL = load("colors.txt");
	/** The V packs (not Doom): since 1.2.13 also only the vanilla drawings, in clean colours of their sky, nothing animated. */
	static final Map<String, Spec> CLEAN = load("vcolors.txt");

	/** Colours of a V pack, null for every other pack. */
	static Spec clean(String name) {
		return name == null ? null : CLEAN.get(name);
	}

	/**
	 * Extra packs (since 1.2.13) built like clean PvP packs, outside of the V packs: "eis" light like an ice pack (white
	 * crystal glass, pastel colours), "nacht" deep and saturated (dark crystal glass, strong colours).
	 */
	static final Map<String, Spec> STYLED = load("styles.txt");

	/** Colours of one of the extra style packs, null for every other pack. */
	static Spec styled(String name) {
		if (name == null) return null;
		Spec s = STYLED.get(name);
		return s != null ? s : CustomPacks.spec(name); // your own packs are made the same way
	}

	/** Colour of the totem's eyes of a style pack. */
	static int eye(Spec s) {
		int[] x = s.ramps().get('X');
		return x == null ? at(s.ramps().get('E'), 0.8) : x[0];
	}

	/** Items that keep their Minecraft look in a style pack: like the V packs; the ice packs colour the mace but leave trident and elytra. */
	static boolean vanillaInStyle(Spec s, String path) {
		String n = path.substring(path.lastIndexOf('/') + 1);
		if (s.sky().equals("eis")) {
			if (n.startsWith("mace")) return false;
			if (n.startsWith("trident") || path.contains("entity/trident") || n.contains("elytra") || path.contains("/wings/")) return true;
		}
		return vanillaInV(path);
	}

	private static Map<String, Spec> load(String file) {
		Map<String, Spec> all = new LinkedHashMap<>();
		try (InputStream in = ColorPacks.class.getResourceAsStream("/assets/testohd_styles/packs/" + file);
			 BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				if (line.isBlank() || line.startsWith("#")) continue;
				String[] f = line.split("\\|");
				Map<Character, int[]> ramps = new HashMap<>();
				for (int i = 3; i < f.length; i++) ramps.put(f[i].charAt(0), colors(f[i].substring(2)));
				String[] sky = f[2].split(":");
				all.put(f[1], new Spec(f[0], f[1], sky[0], colors(sky[1]), ramps));
			}
		} catch (Exception e) {
			throw new IllegalStateException("packs/" + file, e);
		}
		return all;
	}

	private static int[] colors(String s) {
		String[] p = s.split(",");
		int[] c = new int[p.length];
		for (int i = 0; i < c.length; i++) c[i] = Integer.parseInt(p[i], 16);
		return c;
	}

	/** Packs of earlier versions that were replaced: folder name before -> pack that takes its place in saved choices. */
	private static final Map<String, String> REPLACED = new HashMap<>();

	static {
		String[] m = {"Neon Lila", "Amethyst", "Blutrot", "Blood", "Ozean", "Ocean", "Weihnachten Zuckerstange", "Christmas", "Weihnachten Tannenbaum", "Christmas",
				"Sonnengold", "Golden Party", "Orange Glut", "Sunset", "Limette", "Toxic", "Smaragd", "Emerald", "Mint", "Mint", "Himmelblau", "Glacier", "Saphir", "Royal",
				"Indigo", "Indigo", "Magenta", "Cherry", "Pink", "Sakura", "Pastell", "Sweet Cake", "Schneeweiss", "Pearl", "Stahlgrau", "Titanium", "Void", "Void",
				"Lava", "Sunset", "Toxic", "Toxic", "Regenbogen", "Birthday", "Galaxie", "Midnight", "Weihnachten Lebkuchen", "Gingerbread", "Weihnachten Gold", "Holy Night",
				"Verlauf Signature", "Midnight Party", "Verlauf Sonnenuntergang", "Sunset", "Verlauf Ozean", "Ocean", "Verlauf Aurora", "North Pole", "Verlauf Feuer", "Sunset",
				"Verlauf Candy", "Sweet Cake", "Verlauf Vaporwave", "Midnight Party", "Verlauf Eis", "Frostbite", "Verlauf Gift", "Toxic", "Verlauf Kirsche", "Cherry",
				"Verlauf Mitternacht", "Midnight", "Verlauf Pfirsich", "Sakura", "Verlauf Lila Gold", "Royal", "Verlauf Smaragd Gold", "Emerald", "Verlauf Weihnachten", "Christmas",
				"Energie Schwarz", "Onyx", "Energie Tuerkis", "North Pole", "Duo Lila Pink", "Amethyst", "Duo Blau Cyan", "Ocean", "Duo Rot Orange", "Blood", "Duo Gruen Gelb", "Toxic",
				"Duo Schwarz Gold", "Golden Party", "Duo Weiss Blau", "Glacier", "Duo Tuerkis Mint", "Mint", "Duo Pink Pfirsich", "Sakura"};
		for (int i = 0; i < m.length; i += 2) REPLACED.put(m[i], "Testo " + m[i + 1]);
	}

	/** The pack that replaced an old built-in one (null: it was not replaced). */
	static String replacement(String folder) {
		return folder == null ? null : REPLACED.get(folder.startsWith("Testo ") ? folder.substring(6) : folder);
	}

	/** Colours of Testo Doom: not one of the 30 packs, only used to polish it. */
	static final String DOOM = "Testo Doom";

	/** Position in the list of the new packs, -1 for everything else. */
	static int index(String name) {
		int i = 0;
		for (String n : ALL.keySet()) {
			if (n.equals(DOOM)) continue;
			if (n.equals(name)) return i;
			i++;
		}
		return -1;
	}

	static Spec of(String name) {
		return name == null ? null : ALL.get(name);
	}

	// ======================================================================= files

	static final String[] TIERS = {"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"};

	/** Every texture a pack brings (below textures/). Files the running version doesn't know are skipped. */
	static java.util.List<String> files() {
		java.util.List<String> l = new java.util.ArrayList<>();
		for (String t : TIERS) {
			for (String k : new String[]{"sword", "axe", "pickaxe", "shovel", "spear", "spear_in_hand"}) l.add("item/" + t + "_" + k + ".png");
		}
		for (String t : new String[]{"chainmail", "copper", "iron", "golden", "diamond", "netherite"}) {
			for (String k : new String[]{"helmet", "chestplate", "leggings", "boots"}) l.add("item/" + t + "_" + k + ".png");
			String e = t.equals("golden") ? "gold" : t;
			l.add("entity/equipment/humanoid/" + e + ".png");
			l.add("entity/equipment/humanoid_leggings/" + e + ".png");
			l.add("entity/equipment/humanoid_baby/" + e + ".png");
		}
		for (String k : new String[]{"mace", "trident", "bow", "bow_pulling_0", "bow_pulling_1", "bow_pulling_2", "crossbow_standby",
				"crossbow_pulling_0", "crossbow_pulling_1", "crossbow_pulling_2", "crossbow_arrow", "crossbow_firework", "totem_of_undying",
				"ender_pearl", "golden_apple", "potion", "splash_potion", "lingering_potion", "potion_overlay", "experience_bottle", "snowball", "wind_charge",
				"elytra", "elytra_broken", "broken_elytra"}) l.add("item/" + k + ".png");
		for (String k : new String[]{"obsidian", "glowstone", "cobweb", "respawn_anchor_top", "respawn_anchor_top_off", "respawn_anchor_bottom",
				"respawn_anchor_side0", "respawn_anchor_side1", "respawn_anchor_side2", "respawn_anchor_side3", "respawn_anchor_side4",
				"grass_block_side", "grass_block_top", "grass_block_side_overlay", "grass_block_snow", "dirt", "fire_0", "fire_1"}) l.add("block/" + k + ".png");
		for (String k : new String[]{"trident", "trident/trident", "trident_riptide", "trident/trident_riptide", "end_crystal/end_crystal_beam", "projectiles/wind_charge", "shield_base", "shield_base_nopattern", "shield/base",
				"shield/base_nopattern", "shield/shield_base", "shield/shield_base_nopattern", "equipment/wings/elytra"}) l.add("entity/" + k + ".png");
		for (String k : new String[]{"normal", "trapped", "ender", "christmas"}) {
			l.add("entity/chest/" + k + ".png");
			if (!k.equals("ender")) {
				l.add("entity/chest/" + k + "_left.png");
				l.add("entity/chest/" + k + "_right.png");
			}
		}
		l.add("gui/container/inventory.png");
		for (String k : new String[]{"hotbar", "hotbar_selection", "hotbar_offhand_left", "hotbar_offhand_right", "hotbar_attack_indicator_background",
				"hotbar_attack_indicator_progress", "crosshair", "crosshair_attack_indicator_background", "crosshair_attack_indicator_full",
				"crosshair_attack_indicator_progress", "food_full", "food_half", "food_empty", "food_full_hunger", "food_half_hunger", "food_empty_hunger"})
			l.add("gui/sprites/hud/" + k + ".png");
		for (String a : new String[]{"", "absorbing_", "frozen_", "poisoned_", "withered_"})
			for (String b : new String[]{"", "hardcore_"})
				for (String c : new String[]{"full", "half"})
					for (String d : new String[]{"", "_blinking"}) l.add("gui/sprites/hud/heart/" + a + b + c + d + ".png");
		for (String c : new String[]{"container", "container_blinking", "container_hardcore", "container_hardcore_blinking", "vehicle_container", "vehicle_full", "vehicle_half"})
			l.add("gui/sprites/hud/heart/" + c + ".png");
		for (int i = 0; i < 16; i++) l.add("particle/explosion_" + i + ".png");
		l.add("misc/enchanted_glint_item.png");
		l.add("misc/enchanted_glint_armor.png");
		return l;
	}

	/** Which vanilla texture is the drawing for this file (the christmas chest uses the normal one, the OP gap the golden apple). */
	static String source(String path) {
		if (path.startsWith("entity/chest/christmas")) return path.replace("christmas", "normal");
		return path;
	}

	/** The same tool in diamond: there handle and head are easy to tell apart, and all materials share one drawing. */
	static String reference(String path) {
		if (!path.startsWith("item/")) return null;
		String n = path.substring(5);
		int u = n.indexOf('_');
		if (u < 0 || !tier(n.substring(0, u))) return null;
		String k = n.substring(u + 1);
		return k.startsWith("sword") || k.startsWith("axe") || k.startsWith("pickaxe") || k.startsWith("shovel") || k.startsWith("spear") ? "item/diamond_" + k : null;
	}

	private static boolean tier(String t) {
		for (String s : TIERS) if (s.equals(t)) return true;
		return false;
	}

	// ======================================================================= colours

	private static final int KEEP = '-';

	private static int lum(int p) {
		return ((p >> 16 & 255) * 299 + (p >> 8 & 255) * 587 + (p & 255) * 114) / 1000;
	}

	static int mix(int a, int b, double t) {
		int r = 0;
		for (int s = 0; s < 24; s += 8) {
			int x = a >> s & 255, y = b >> s & 255;
			r |= Math.max(0, Math.min(255, (int) Math.round(x + (y - x) * t))) << s;
		}
		return r;
	}

	static int at(int[] ramp, double t) {
		t = Math.max(0, Math.min(1, t)) * (ramp.length - 1);
		int i = Math.min(ramp.length - 2, (int) t);
		return mix(ramp[i], ramp[i + 1], t - i);
	}

	/** Colours one texture. {@code px} is ARGB; {@code ref} is the diamond version for tools (or null). A new array is returned. */
	static int[] recolor(Spec s, String path, int w, int h, int[] px, int[] ref) {
		int[] out = px.clone();
		if (path.startsWith("gui/sprites/hud/crosshair") || path.equals("item/potion_overlay.png") || path.contains("/heart/absorbing") || path.contains("/heart/frozen")
				|| path.contains("/heart/poisoned") || path.contains("/heart/withered") || path.contains("/heart/vehicle_") || path.contains("_hunger")
				|| path.equals("block/grass_block_top.png") || path.equals("block/grass_block_side_overlay.png")) return out; // tinted by the game or a warning colour
		int fh = path.contains("respawn_anchor_top") || path.contains("/fire_") ? w : h;
		char[] zone = new char[px.length];
		int[] lo = new int[128], hi = new int[128];
		java.util.Arrays.fill(lo, 255);
		for (int i = 0; i < px.length; i++) {
			int p = px[i];
			zone[i] = KEEP;
			if ((p >>> 24) < 3) continue;
			char z = zone(path, i % w, i / w % fh, w, fh, p, ref == null ? 0 : ref[Math.min(i, ref.length - 1)]);
			zone[i] = z;
			int l = lum(p);
			lo[z] = Math.min(lo[z], l);
			hi[z] = Math.max(hi[z], l);
		}
		for (int i = 0; i < px.length; i++) {
			char z = zone[i];
			if (z == KEEP) continue;
			int p = px[i], l = lum(p);
			double t = hi[z] > lo[z] ? (l - lo[z]) / (double) (hi[z] - lo[z]) : 0.6;
			out[i] = (alpha(path, z, p) << 24) | color(s, path, z, t, p);
		}
		return out;
	}

	private static int alpha(String path, char z, int p) {
		int a = p >>> 24;
		if (z == 'I') return a * 236 / 255;                          // the inventory lets a little of the world through
		if (z == 'q') return a * 205 / 255;                          // hotbar slots
		return a;
	}

	private static boolean brown(int p) {
		int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
		return r > g && g >= b && r - b > 18;
	}

	private static int sat(int p) {
		int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
		return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
	}

	/** The material of a pixel. Upper case letters are the ramps of the pack, lower case ones are special (see {@link #color}). */
	private static char zone(String path, int x, int y, int w, int h, int p, int ref) {
		int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255, sat = sat(p), l = lum(p);
		String n = path.substring(path.lastIndexOf('/') + 1, path.length() - 4);
		if (path.startsWith("item/")) {
			if (reference(path) != null) {
				if (brown(ref) || (ref >>> 24) < 3 && brown(p)) return (ref >> 16 & 255) > 2.2 * (ref >> 8 & 255) ? 'C' : 'G'; // (the red band of the spears)
				int t = (x + h - 1 - y) * 16 / w;
				if (n.endsWith("_sword") && t <= 12) return 'C';
				return head(n);
			}
			if (n.endsWith("_helmet") || n.endsWith("_chestplate") || n.endsWith("_leggings") || n.endsWith("_boots")) return head(n);
			switch (n) {
				case "mace":
					return b - r > 25 || (x + h - 1 - y) * 16 / w < 13 ? 'C' : 'A';
				case "trident":
					return sat < 12 ? 'A' : 'C';
				case "totem_of_undying":
					return g > r + 50 ? 'e' : 'A';
				case "ender_pearl":
					return l > 150 ? 'e' : 'A';
				case "golden_apple":
					return y * 16 / h < 4 ? 'G' : 'A';
				case "enchanted_golden_apple":
					return y * 16 / h < 4 ? 'C' : 'H';
				case "potion", "splash_potion", "lingering_potion":
					return r > b ? 'A' : 'F';
				case "experience_bottle":
					return l < 75 && r > g ? 'D' : r < 140 && g > r ? 'E' : 'A';
				case "snowball", "wind_charge":
					return 'l';
				case "end_crystal":
					return r > 150 && g < 60 ? 'e' : sat < 60 && g > r - 6 ? 'b' : 'A';
				case "elytra", "elytra_broken", "broken_elytra":
					return b - r > 8 ? 'A' : 'k';
				default:
			}
			if (n.startsWith("bow") || n.startsWith("crossbow")) return sat < 14 ? 'C' : r > 150 && g < 80 || b > r ? KEEP : 'A';
			return 'A';
		}
		if (path.startsWith("block/")) {
			if (n.equals("glowstone")) return 'E';
			if (n.equals("cobweb")) return 'l';
			if (n.startsWith("fire")) return 'f';
			if (n.equals("obsidian")) return 'o';
			if (n.startsWith("respawn_anchor")) return r > 190 ? 'e' : n.equals("respawn_anchor_top") && inside(x, y, w) ? 'E' : b > 110 && sat > 90 ? 'v' : 'o';
			if (n.equals("dirt") || n.startsWith("grass_block")) return brown(p) ? 'S' : KEEP;
			return 'A';
		}
		if (path.startsWith("entity/chest/")) {
			if (l < 3) return KEEP;
			int u = Math.max(1, w / 64);
			if (n.equals("ender")) return g > r + 40 && l > 60 ? 'e' : 'D';
			if (x < 6 * u && y < 5 * u) return 'C';
			if (r > 130 && g < 70) return 'e';
			return sat < 32 || l < 58 ? 'k' : 'w';
		}
		if (path.startsWith("entity/end_crystal/")) {
			if (n.endsWith("_beam")) return 'E';
			if (y >= h / 2) return 'k';
			return x < w / 2 ? 'b' : r > 200 && g < 100 || l < 95 ? 'e' : 'p';
		}
		if (path.startsWith("entity/shield")) return l < 3 ? KEEP : brown(p) ? 'w' : l > 225 && !n.contains("nopattern") ? KEEP : 'C';
		if (n.equals("trident_riptide")) return 'l';
		if (path.startsWith("entity/trident")) return y < 9 * h / 32 && l > 150 ? 'A' : 'C';
		if (path.startsWith("entity/projectiles/")) return 'l';
		if (path.startsWith("entity/equipment/wings/")) return 'y';
		if (path.startsWith("entity/equipment/")) return head(n);
		if (n.equals("inventory")) return l < 3 ? KEEP : 'I';
		if (n.equals("hotbar_selection")) return 'F';
		if (n.startsWith("hotbar_offhand") || n.equals("hotbar")) return sat > 12 ? 'q' : l < 12 ? KEEP : 'c';
		if (n.startsWith("hotbar_attack")) return 'H';
		if (path.contains("/heart/")) return n.startsWith("container") ? 'k' : 'h';
		if (n.startsWith("food")) return n.equals("food_empty") ? 'k' : r > 160 && g < 80 ? 'e' : l > 185 ? 'F' : 'A';
		if (n.startsWith("explosion")) return 'x';
		if (n.startsWith("enchanted_glint")) return 'g';
		return 'A';
	}

	private static boolean inside(int x, int y, int w) {
		int a = 2 * w / 16, b = 14 * w / 16;
		return x >= a && x < b && y >= a && y < b;
	}

	/** Diamond carries the main colour, netherite the dark one; the other materials stay what they are, with a hint of the pack. */
	private static char head(String n) {
		if (n.startsWith("diamond")) return 'A';
		if (n.startsWith("netherite")) return 'M';
		return 't';
	}

	private static int color(Spec s, String path, char z, double t, int p) {
		Map<Character, int[]> m = s.ramps;
		return switch (z) {
			case 't' -> mix(p & 0xFFFFFF, at(m.get('A'), t), 0.16);
			case 'e' -> at(m.get('E'), 0.40 + 0.60 * t);
			case 'h' -> at(m.get('H'), 0.40 + 0.56 * t);
			case 'l' -> at(m.get('H'), 0.34 + 0.66 * t);
			case 'o' -> t < 0.55 ? at(m.get('D'), t * 0.75) : at(m.get('A'), 0.02 + (t - 0.55) * 0.75);
			case 'v' -> at(m.get('A'), 0.22 + 0.55 * t);
			case 'k' -> at(m.get('D'), 0.04 + 0.62 * t);
			case 'c' -> at(m.get('C'), 0.10 + 0.80 * t);
			case 'q' -> at(m.get('D'), 0.18 + 0.12 * t);
			case 'f' -> t < 0.45 ? at(m.get('A'), 0.28 + t * 1.2) : at(m.get('E'), 0.30 + (t - 0.45) * 1.27);
			case 'g' -> {
				int l = BuiltinPacks.glintLight(lum(p)), c = BuiltinPacks.glintColor(at(m.get('E'), 0.5));
				yield mix(0, c, l / 255.0);
			}
			case 'x' -> {
				int age = Integer.parseInt(path.substring(path.lastIndexOf('_') + 1, path.length() - 4));
				double a = age / 15.0;
				yield mix(at(m.get('H'), 0.98 - a * 0.55), at(m.get('A'), 0.45), a * 0.75);
			}
			case 'E' -> at(m.get('E'), path.contains("anchor") ? 0.02 + 0.80 * t : 0.06 + 0.94 * t);
			case 'F' -> at(m.get('F'), 0.15 + 0.85 * t);
			case 'I' -> at(m.get('I'), 0.06 + 0.92 * t);
			case 'S' -> mix(p & 0xFFFFFF, at(m.get('S'), 0.15 + 0.7 * t), 0.85);
			case 'D' -> at(m.get('D'), 0.05 + 0.9 * t);
			case 'M' -> at(m.get('M'), 0.02 + 0.80 * t);
			case 'w' -> at(m.get('A'), 0.26 + 0.42 * t);                 // planks: calm, like vanilla
			case 'b' -> at(m.get('H'), 0.42 + 0.56 * t);                 // frame of the crystal
			case 'y' -> at(m.get('A'), 0.08 + 0.66 * t);                 // wings
			case 'p' -> at(m.get('A'), 0.44 + 0.42 * t);
			default -> at(m.get(z), 0.01 + 0.99 * t);
		};
	}

	// ======================================================================= crystal

	static final int CRYSTAL_FRAMES = 32;

	/** One frame of the crystal: the vanilla drawing, a soft light wanders over it and the runes breathe. Loops. */
	static int[] crystal(Spec s, String path, int w, int h, int[] px, int f) {
		int[] base = recolor(s, path, w, h, px, null), out = base.clone();
		boolean item = path.startsWith("item/");
		double a = f * Math.PI * 2 / CRYSTAL_FRAMES;
		int face = item ? w : Math.max(1, w / 8);
		int[] glow = s.ramps.get('E');
		for (int i = 0; i < px.length; i++) {
			int x = i % w, y = i / w;
			if ((px[i] >>> 24) < 3 || !item && y >= h / 2) continue;
			char z = zone(path, x, y, w, h, px[i], 0);
			double u = (x % face) / (double) face, v = (y % face) / (double) face;
			double wave = 0.5 + 0.5 * Math.sin((u + v) * Math.PI - a);
			int c = base[i] & 0xFFFFFF;
			if (z == 'e') c = mix(c, at(glow, 1), 0.5 - 0.5 * Math.cos(a * 2));
			else c = mix(mix(0, c, 0.86 + 0.14 * wave), at(glow, 0.75), z == 'A' || z == 'p' ? wave * wave * 0.34 : wave * wave * 0.16);
			out[i] = (base[i] & 0xFF000000) | c;
		}
		return out;
	}

	// ======================================================================= V packs

	/** Weapons, tools, armour, shield, bow, potions, apple and bottle keep their normal Minecraft look in the V packs (like the clean PvP packs). */
	static boolean vanillaInV(String path) {
		String n = path.substring(path.lastIndexOf('/') + 1);
		return n.matches(".*_(sword|axe|pickaxe|shovel|hoe|helmet|chestplate|leggings|boots|spear|spear_in_hand)\\.png")
				|| path.startsWith("entity/equipment/humanoid") || path.contains("shield")
				|| n.startsWith("mace") || n.startsWith("bow") || n.startsWith("crossbow") || n.contains("potion")
				|| n.equals("golden_apple.png") || n.equals("experience_bottle.png") || n.equals("snowball.png");
	}

	/**
	 * The end crystal of the V packs, built like the clean PvP crystals: the glass only its thin frame in a light main
	 * colour, the core in the main colour with dark runes, the stand stays as it is. The item: a light frame around the
	 * core in the main colour with a dark middle.
	 */
	static int[] vCrystal(Spec s, String path, int w, int h, int[] px) {
		return crystalLike(s, path, w, h, px, "v");
	}

	/**
	 * The crystal built like the clean PvP packs. kind "v": the V packs; "eis": white glass frame and a light core with
	 * dark runes; "nacht": a dark glass frame and a strong core with almost black runes.
	 */
	static int[] crystalLike(Spec s, String path, int w, int h, int[] px, String kind) {
		int[] a = s.ramps.get('A'), f = s.ramps.get('F');
		boolean eis = kind.equals("eis"), nacht = kind.equals("nacht");
		int[] out = px.clone();
		boolean item = path.startsWith("item/");
		for (int i = 0; i < px.length; i++) {
			int p = px[i], al = p >>> 24;
			if (al < 3) continue;
			int x = i % w, y = i / w, r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
			double l = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
			int c;
			double ul = Math.max(0, (l - 0.75) / 0.25), cl = Math.max(0, (l - 0.45) / 0.3);
			if (item) {
				if (g >= r) c = mix(at(f, 0.85), 0xFFFFFF, eis ? 0.75 + 0.25 * Math.min(1, ul) : Math.max(0, Math.min(1, (l - 0.55) / 0.4))); // the frame: almost white
				else if (r > 2 * b) c = nacht ? mix(at(a, 0.05), 0, 0.55) : at(a, 0.04 + 0.12 * l); // the red middle: dark
				else c = eis ? at(a, 0.34 + 0.5 * l) : at(a, 0.16 + 0.58 * l); // the core
			} else {
				if (y >= h / 2) continue; // the stand stays
				if (x < w / 2) // glass: only its frame has pixels
					c = eis ? mix(at(f, 0.95), 0xFFFFFF, 0.85) : nacht ? at(a, 0.30 + 0.12 * ul) : at(a, 0.56 + 0.22 * ul);
				else if (b < r * 0.9) c = nacht ? mix(at(a, 0.04 + 0.06 * l), 0, 0.6) : at(a, 0.04 + 0.10 * l); // runes
				else c = eis ? at(a, 0.50 + 0.30 * cl) : nacht ? at(a, 0.40 + 0.18 * cl) : at(a, 0.34 + 0.30 * cl); // the core
			}
			out[i] = (al << 24) | (c & 0xFFFFFF);
		}
		return out;
	}

	/** The OP gap of the V packs: the normal golden apple with a one pixel outline in the given colour around it. */
	static int[] outlined(int w, int h, int[] px, int color) {
		int[] out = px.clone();
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				if ((px[y * w + x] >>> 24) >= 3) continue;
				boolean edge = false;
				for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int nx = x + d[0], ny = y + d[1];
					if (nx >= 0 && ny >= 0 && nx < w && ny < h && (px[ny * w + nx] >>> 24) >= 128) edge = true;
				}
				if (edge) out[y * w + x] = 0xFF000000 | (color & 0xFFFFFF);
			}
		return out;
	}

	/** Low fire: the flames sit lower so they don't cover the view. */
	static int[] lower(int w, int h, int[] px) {
		int[] out = new int[px.length];
		int shift = w * 7 / 16;
		for (int y = 0; y < h; y++) {
			int in = y % w;
			if (in >= shift) System.arraycopy(px, (y - shift) * w, out, y * w, w);
		}
		return out;
	}

	/** Totem and pearl: the glowing pixels breathe softly between two tones (k = 0..1). */
	static int[] breathe(Spec s, String path, int w, int h, int[] px, double k) {
		int[] out = recolor(s, path, w, h, px, null);
		for (int i = 0; i < px.length; i++)
			if ((px[i] >>> 24) >= 3 && zone(path, i % w, i / w, w, h, px[i], 0) == 'e')
				out[i] = (out[i] & 0xFF000000) | mix(mix(0, out[i] & 0xFFFFFF, 0.72), mix(out[i] & 0xFFFFFF, 0xFFFFFF, 0.30), k);
		return out;
	}

	/** 128 px picture of the pack: its colours with sword, totem and crystal. */
	static int[] icon(Spec s, int[] sword, int[] totem, int[] crystal) {
		int n = 128;
		int[] out = new int[n * n], a = s.ramps.get('A'), d = s.ramps.get('D');
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				double dx = (x - 64) / 64.0, dy = (y - 60) / 64.0, r = Math.sqrt(dx * dx + dy * dy);
				int c = mix(at(d, 0.10 + 0.20 * y / n), at(a, 0.42), 0.62 * Math.exp(-r * r * 2.2));
				boolean edge = x < 3 || y < 3 || x >= n - 3 || y >= n - 3;
				out[y * n + x] = 0xFF000000 | (edge ? at(s.ramps.get('C'), 0.62 - 0.30 * y / n) : c);
			}
		stamp(out, n, sword, 5, 22, 12);
		stamp(out, n, totem, 3, 8, 74);
		stamp(out, n, crystal, 3, 72, 74);
		return out;
	}

	private static void stamp(int[] out, int n, int[] px, int k, int ox, int oy) {
		for (int pass = 0; pass < 2; pass++) // first a soft shadow, then the picture
			for (int y = 0; y < 16 * k; y++)
				for (int x = 0; x < 16 * k; x++) {
					int p = px[y / k * 16 + x / k], tx = ox + x + (pass == 0 ? 2 : 0), ty = oy + y + (pass == 0 ? 3 : 0);
					if ((p >>> 24) < 10 || tx < 0 || ty < 0 || tx >= n || ty >= n) continue;
					int i = ty * n + tx;
					out[i] = 0xFF000000 | (pass == 0 ? mix(out[i] & 0xFFFFFF, 0, 0.45) : p & 0xFFFFFF);
				}
	}

	private ColorPacks() {
	}
}
