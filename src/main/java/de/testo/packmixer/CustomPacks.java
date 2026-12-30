package de.testo.packmixer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Your own packs: made in the game from one or two colours, in one of three styles (light like ice, clear like the V
 * packs, deep like the night packs), each with its own live sky that can be changed in the sky editor. They are
 * kept in custom_packs.json and written like the built-in style packs (BuiltinPacks.buildCustom).
 */
final class CustomPacks {
	private CustomPacks() {
	}

	/** One own pack. name: as shown, without "Testo " in front. */
	static final class Pack {
		String name = "Mein Pack";
		String style = "nacht";
		int main = 0x6A1DA4, accent = 0xB05CFF;
		/** The three colours of its sky: deep, main, light. */
		int[] sky;
		/** 16 numbers each, like in skies/live.json (clouds, sun or moon, planet, lightning). */
		float[] day, night;

		Pack copy() {
			Pack p = new Pack();
			p.name = name;
			p.style = style;
			p.main = main;
			p.accent = accent;
			p.sky = sky == null ? null : sky.clone();
			p.day = day == null ? null : day.clone();
			p.night = night == null ? null : night.clone();
			return p;
		}
	}

	static final String[] STYLES = {"eis", "v", "nacht"};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final List<Pack> PACKS = new ArrayList<>();
	/** Colours of every own pack by its full name (read by the pack generator threads too). */
	private static final Map<String, ColorPacks.Spec> SPECS = new ConcurrentHashMap<>();

	static String full(Pack p) {
		return "Testo " + p.name;
	}

	private static Path file() {
		return PackMixerConfig.rootDir().resolve("custom_packs.json");
	}

	static synchronized List<Pack> all() {
		return List.copyOf(PACKS);
	}

	/** An own pack by its full name ("Testo …"), or null. */
	static synchronized Pack get(String fullName) {
		if (fullName == null) return null;
		for (Pack p : PACKS) if (full(p).equals(fullName)) return p;
		return null;
	}

	/** Colours of an own pack by its full name, or null. */
	static ColorPacks.Spec spec(String fullName) {
		return fullName == null ? null : SPECS.get(fullName);
	}

	/** Place among the own packs (for the order in the menu), -1 for every other pack. */
	static synchronized int place(String fullName) {
		for (int i = 0; i < PACKS.size(); i++) if (full(PACKS.get(i)).equals(fullName)) return i;
		return -1;
	}

	/** Reads the own packs (at the start of the game) and makes their colours and skies known. */
	static synchronized void load() {
		PACKS.clear();
		Path f = file();
		if (Files.isRegularFile(f)) {
			try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
				List<Pack> list = GSON.fromJson(r, new TypeToken<List<Pack>>() {}.getType());
				if (list != null) for (Pack p : list) if (valid(p)) PACKS.add(p);
			} catch (Exception e) {
				PackMixerClient.LOGGER.warn("custom_packs.json could not be read: {}", e.toString());
			}
		}
		for (Pack p : PACKS) register(p);
	}

	private static boolean valid(Pack p) {
		if (p == null || p.name == null) return false;
		p.name = p.name.trim();
		if (p.name.isEmpty() || p.name.length() > 20 || !p.name.matches("[\\p{L}0-9 _\\-]+")) return false;
		for (Pack q : PACKS) if (q.name.equalsIgnoreCase(p.name)) return false; // twice in the file: the first one counts
		if (p.style == null || !List.of(STYLES).contains(p.style)) p.style = "nacht";
		if (p.sky == null || p.sky.length != 3) p.sky = ColorRamps.skyColors(p.style, p.main, p.accent);
		Pack t = template(p.style);
		if (p.day == null || p.day.length != 16) p.day = t.day.clone();
		if (p.night == null || p.night.length != 16) p.night = t.night.clone();
		return true;
	}

	private static synchronized void write() {
		try {
			Files.createDirectories(file().getParent());
			Path tmp = file().resolveSibling("custom_packs.json.tmp");
			try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
				GSON.toJson(PACKS, w);
			}
			Files.move(tmp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("custom_packs.json could not be written: {}", e.toString());
		}
	}

	/** Colours and sky of a pack become known to the generator, the live sky and the menu. */
	private static void register(Pack p) {
		ColorPacks.Spec s = colors(p);
		SPECS.put(full(p), s);
		BuiltinPacks.GRADIENTS.put(full(p), p.sky.clone());
		LiveSky.putCustom(live(p));
	}

	private static void unregister(Pack p) {
		SPECS.remove(full(p));
		BuiltinPacks.GRADIENTS.remove(full(p));
		LiveSky.removeCustom(p.name);
	}

	/**
	 * The colour ramps of a pack (like a style pack). They come from its main and accent colour, not from the sky
	 * colours of the sky editor: those only change the sky.
	 */
	static ColorPacks.Spec colors(Pack p) {
		int[] sky = p.sky, base = ColorRamps.skyColors(p.style, p.main, p.accent);
		java.util.Map<Character, int[]> ramps = ColorRamps.ramps(p.style, base[0], base[1], base[2], p.accent);
		String key = "custom_" + p.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
		return new ColorPacks.Spec(key, full(p), p.style, sky.clone(), ramps);
	}

	/** The live sky of a pack (index below 0: no picture in the mod, the menu shows the pack's own sky picture). */
	static LiveSky.Spec live(Pack p) {
		int i = place(full(p));
		return new LiveSky.Spec(-2 - Math.max(0, i), p.name, p.sky.clone(), p.night.clone(), p.day.clone());
	}

	/** A sky of the built-in packs to start from: the same style. */
	private static Pack template(String style) {
		String name = switch (style) {
			case "eis" -> "Eis Blau";
			case "v" -> "V4 Meer";
			default -> "Nacht Lila";
		};
		LiveSky.Spec s = LiveSky.of(name);
		Pack t = new Pack();
		t.day = s != null ? s.day().clone() : new float[16];
		t.night = s != null ? s.night().clone() : new float[16];
		return t;
	}

	/** A new pack in these colours, with a sky of its style and its own cloud pattern. */
	static Pack create(String name, String style, int main, int accent) {
		Pack p = new Pack();
		p.name = name;
		p.style = style;
		p.main = main & 0xFFFFFF;
		p.accent = accent & 0xFFFFFF;
		p.sky = ColorRamps.skyColors(style, p.main, p.accent);
		Pack t = template(style);
		p.day = t.day;
		p.night = t.night;
		java.util.Random r = new java.util.Random();
		p.day[0] = 1 + r.nextInt(250) + r.nextFloat();
		p.night[0] = 1 + r.nextInt(250) + r.nextFloat();
		return p;
	}

	/** New colours or style: the sky colours follow, the rest of the sky stays. */
	static void recolor(Pack p, String style, int main, int accent) {
		boolean styleChanged = !style.equals(p.style);
		p.style = style;
		p.main = main & 0xFFFFFF;
		p.accent = accent & 0xFFFFFF;
		p.sky = ColorRamps.skyColors(style, p.main, p.accent);
		if (styleChanged) { // a new style: its kind of sky, the cloud pattern stays
			Pack t = template(style);
			float dSeed = p.day[0], nSeed = p.night[0];
			p.day = t.day;
			p.night = t.night;
			p.day[0] = dSeed;
			p.night[0] = nSeed;
		}
	}

	/**
	 * Why a name can't be used (a translation key), or null. editing: the pack that is changed (it may keep its name).
	 */
	static synchronized String check(String name, Pack editing) {
		String n = name == null ? "" : name.trim();
		if (n.isEmpty()) return "packmixer.custom.err.empty";
		if (n.length() > 20) return "packmixer.custom.err.long";
		if (!n.matches("[\\p{L}0-9 _\\-]+")) return "packmixer.custom.err.chars";
		String fullName = "Testo " + n;
		for (Pack p : PACKS) if (p != editing && full(p).equalsIgnoreCase(fullName)) return "packmixer.custom.err.taken";
		for (BuiltinPacks.Theme t : BuiltinPacks.THEMES) if (t.name().equalsIgnoreCase(fullName) || BuiltinPacks.folder(t).equalsIgnoreCase(n)) return "packmixer.custom.err.taken";
		// also the names of earlier packs: their old folders are cleaned up at the start
		for (BuiltinPacks.Theme t : BuiltinPacks.ALL_THEMES)
			if (t.name().equalsIgnoreCase(fullName) || BuiltinPacks.folder(t).equalsIgnoreCase(fullName) || BuiltinPacks.folder(t).equalsIgnoreCase(n)) return "packmixer.custom.err.taken";
		if (n.toLowerCase(Locale.ROOT).startsWith("testohd")) return "packmixer.custom.err.taken";
		if (ColorPacks.of(fullName) != null || ColorPacks.clean(fullName) != null || ColorPacks.STYLED.containsKey(fullName)) return "packmixer.custom.err.taken";
		if (LiveSky.of(n) != null && (editing == null || !editing.name.equalsIgnoreCase(n))) return "packmixer.custom.err.taken";
		Path dir = PackMixerConfig.packsDir().resolve(fullName);
		if (Files.exists(dir) && (editing == null || !full(editing).equalsIgnoreCase(fullName)) && !BuiltinPacks.isOurs(dir)) return "packmixer.custom.err.taken";
		return null;
	}

	/**
	 * Saves a pack (new or changed; old: the version it replaces, or null) and writes its folder in the background.
	 * whenDone runs on the game thread when the pack is ready.
	 */
	static void put(Pack p, Pack old, Runnable whenDone) {
		synchronized (CustomPacks.class) {
			if (old != null) {
				int i = PACKS.indexOf(old);
				unregister(old);
				if (!old.name.equals(p.name)) BuiltinPacks.deleteCustom(full(old));
				if (i >= 0) PACKS.set(i, p);
				else PACKS.add(p);
			} else PACKS.add(p);
			register(p);
			write();
		}
		if (old != null && !old.name.equals(p.name)) {
			rename(full(old), full(p));
			if (full(old).equals(LiveSky.selectedPack())) LiveSky.select(full(p)); // its sky is in the world right now: under the new name
		}
		BuiltinPacks.buildCustom(full(p), whenDone);
	}

	/** Only the sky changed: saved and known at once, the pack's sky pictures are written again in the background. */
	static void putSky(Pack p, Runnable whenDone) {
		synchronized (CustomPacks.class) {
			register(p);
			write();
		}
		BuiltinPacks.buildCustom(full(p), whenDone);
	}

	/** Takes a pack away: its folder, its sky, your choices of it. */
	static void delete(Pack p) {
		synchronized (CustomPacks.class) {
			PACKS.remove(p);
			unregister(p);
			write();
		}
		BuiltinPacks.deleteCustom(full(p));
		rename(full(p), null);
	}

	/** Packs that got a new name (null: deleted) since the mixer looked last; the mixer changes its choices too. */
	private static final Map<String, String> MOVED = new java.util.LinkedHashMap<>();

	static synchronized boolean hasMoved() {
		return !MOVED.isEmpty();
	}

	static synchronized Map<String, String> takeMoved() {
		Map<String, String> m = new java.util.LinkedHashMap<>(MOVED);
		MOVED.clear();
		return m;
	}

	/** Your choices and favourites of a pack go to its new name (null: they are taken away). */
	private static void rename(String from, String to) {
		synchronized (CustomPacks.class) {
			MOVED.replaceAll((k, v) -> from.equals(v) ? to : v); // renamed twice: to the newest name
			MOVED.put(from, to);
			if (to != null) MOVED.remove(to);
		}
		Map<String, String> sel = new java.util.LinkedHashMap<>(PackMixerConfig.loadSelection());
		boolean changed = false;
		for (Map.Entry<String, String> e : new ArrayList<>(sel.entrySet())) {
			if (!from.equals(e.getValue())) continue;
			if (to == null) sel.remove(e.getKey());
			else sel.put(e.getKey(), to);
			changed = true;
		}
		if (changed) PackMixerConfig.saveSelection(sel);
		List<String> favs = PackMixerConfig.settings().favorites;
		if (favs.contains(from)) {
			favs.replaceAll(f -> from.equals(f) ? to : f);
			favs.removeIf(java.util.Objects::isNull);
			PackMixerConfig.saveSettings();
		}
	}
}
