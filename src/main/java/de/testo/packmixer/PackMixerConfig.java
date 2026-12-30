package de.testo.packmixer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All files PackMixer keeps in {@code .minecraft/packmixer/}. */
public final class PackMixerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public static final String OUTPUT_PACK_NAME = "Testo Styles Output";
	/** Name of the output pack before 1.13 (removed when found). */
	public static final String OLD_OUTPUT_PACK_NAME = "Testohd Styles" + " Output";

	/** Pack names from before 1.13 ("Testohd23 V1 Purple", "Testohd Christmas …") to the new "Testo …" names. */
	public static String newName(String name) {
		if (name == null) return null;
		if (name.startsWith("Testohd23 ")) name = "Testo " + name.substring(10);
		else if (name.startsWith("Testohd ")) name = "Testo " + name.substring(8);
		String now = ColorPacks.replacement(name); // built-in packs that were replaced by the new ones
		if (now == null || now.equals(name)) return name;
		return BuiltinPacks.isImported(name) ? name : now; // an imported pack with this name stays
	}
	public static final String OUTPUT_PACK_ID = "file/" + OUTPUT_PACK_NAME;

	public static Path rootDir() {
		return FabricLoader.getInstance().getGameDir().resolve("testohd-styles");
	}

	/** Folder where the user drops texture packs (zip or folder). */
	public static Path packsDir() {
		return rootDir().resolve("packs");
	}

	public static Path categoriesFile() {
		return rootDir().resolve("categories.json");
	}

	public static Path selectionFile() {
		return rootDir().resolve("selection.json");
	}

	public static void ensureDirs() {
		try {
			Files.createDirectories(packsDir());
			Path readme = packsDir().resolve("README_TEXTURE_PACKS.txt");
			if (!Files.exists(readme)) {
				Files.writeString(readme, """
						EN: Put your texture packs here (.zip or unzipped folder).
						    Then press K in game, pick a category and click the pack you want for it.
						    Packs from the normal 'resourcepacks' folder are found as well.
						    You can add your own categories in ../categories.json.

						DE: Lege hier deine Texture Packs rein (.zip oder entpackter Ordner).
						    Danach im Spiel K druecken, Kategorie waehlen und auf das Pack klicken.
						    Packs aus dem normalen 'resourcepacks'-Ordner werden ebenfalls erkannt.
						    Eigene Kategorien kannst du in ../categories.json hinzufuegen.
						""", StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			PackMixerClient.LOGGER.error("Could not create PackMixer folders", e);
		}
	}

	// ---------------------------------------------------------------- categories

	public static List<Category> loadCategories() {
		ensureDirs();
		Path file = categoriesFile();
		if (Files.exists(file)) {
			List<Category> result = null;
			try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				List<Category> list = GSON.fromJson(r, new TypeToken<List<Category>>() {}.getType());
				if (list != null && !list.isEmpty()) {
					list.removeIf(c -> c == null || c.id == null || c.files == null || c.files.isEmpty());
					for (Category c : list) {
						if (c.name == null) c.name = c.id;
						if (c.icons == null) c.icons = new ArrayList<>();
					}
					// built-in categories always come from the mod (so fixes arrive), your own ones are kept
					List<Category> defaults = DefaultCategories.create();
					java.util.Set<String> ids = new java.util.HashSet<>();
					for (Category d : defaults) ids.add(d.id);
					List<Category> merged = new ArrayList<>(defaults);
					for (Category c : list) if (!ids.contains(c.id)) merged.add(c);
					result = merged;
				}
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("categories.json is broken, using defaults", e);
				return DefaultCategories.create();
			}
			if (result != null) {
				write(file, result); // after the file was closed (Windows can't replace an open file)
				return result;
			}
		}
		List<Category> defaults = DefaultCategories.create();
		write(file, defaults);
		return defaults;
	}

	// ---------------------------------------------------------------- selection

	/** category id -> pack name. Missing entry = vanilla / untouched. */
	public static Map<String, String> loadSelection() {
		Path file = restoreIfNeeded(selectionFile());
		if (Files.exists(file)) {
			try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Map<String, String> map = GSON.fromJson(r, new TypeToken<LinkedHashMap<String, String>>() {}.getType());
				if (map != null) {
					// 1.8.4: OP gaps got their own category – keep what you had (same pack as the normal gaps)
					Settings st = settings();
					if (!st.opGapSplit) {
						st.opGapSplit = true;
						saveSettings();
						if (map.containsKey("golden_apple") && !map.containsKey(DefaultCategories.ENCHANTED_APPLE)) {
							map.put(DefaultCategories.ENCHANTED_APPLE, map.get("golden_apple"));
							r.close();
							saveSelection(map);
						}
					}
					map.replaceAll((k, v) -> newName(v));
					return map;
				}
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("selection.json is broken, starting empty", e);
			}
		}
		return new LinkedHashMap<>();
	}

	public static void saveSelection(Map<String, String> selection) {
		write(selectionFile(), selection);
	}

	// ---------------------------------------------------------------- settings

	/** One effect (kill / mace / totem pop). */
	public static final class HitFx {
		public boolean enabled = true;
		public String type = "SHOCKWAVE";                // SHOCKWAVE, BURST, PILLAR, NOVA
		public double size = 1.0, density = 1.0, speed = 1.0; // 0.25 .. 2
		public int color = 0xB48CFF;
		/** Second colour (bright lines, inner ring); -1 = a light version of the first colour. */
		public int color2 = -1;
		public boolean rainbow = false;

		public HitFx() {
		}

		HitFx(String type, int color) {
			this.type = type;
			this.color = color;
		}
	}

	public static final class Settings {
		/** Way of mixing the saved choices were last built with (see {@link PackBuilder#MIX_VERSION}). */
		public int mixVersion = 0;
		/** Also list packs from the normal resourcepacks folder. */
		public boolean includeResourcePacksFolder = true;
		/** Show a message in chat after the textures were applied. */
		public boolean chatMessageOnApply = true;

		// Item position (first person)
		public boolean itemPositionEnabled = false;
		public double itemX = 0, itemY = 0, itemZ = 0; // -1 .. 1
		public double itemScale = 1.0;                 // 0.3 .. 1.5

		// Zoom
		public boolean zoomEnabled = true;
		public double zoomFactor = 4.0;                // 1.5 .. 10

		// Fullbright
		public boolean fullbright = false;

		// Weather
		public boolean clearWeather = false;

		// Low fire
		public boolean lowFire = false;
		/** Fewer particles: how many per cent of each kind are left. */
		public boolean lowParticles = false;
		public int lowTotemParticles = 15;
		public int lowWindParticles = 20;
		public int lowCritParticles = 100;
		public int lowPotionParticles = 100;
		/** No explosion particles (crystals, TNT, anchors ...). */
		public boolean noExplosions = false;
		/** Crosshair in red while an enemy is in reach; only for players or for monsters too. */
		public boolean hitCrosshair = false;
		public boolean hitCrosshairPlayers = false;
		public double fireOffset = 0.3;                // 0 .. 0.5
		// Cobweb outline: cobwebs shown as a clean frame around the block (width in pixels of 16, colour, web inside or not)
		public boolean cobwebOutline = false;
		public int cobwebWidth = 2;                    // 1 .. 8
		public int cobwebColor = 0xFFFFFF;
		public boolean cobwebShowWeb = true;           // the normal web inside the frame
		// Low shield
		public boolean lowShield = false;
		public double shieldOffset = 0.25;             // 0 .. 0.5
		// durability protection (like the "Durability" mod)
		public boolean durabilityActive = true;
		public String durabilityLimitType = "PERCENTAGE"; // PERCENTAGE, DURABILITY or BOTH
		public int durabilityMinPercent = 10;
		public int durabilityMinDurability = 30;
		public boolean durabilityIgnoreUnenchanted = false;
		public boolean durabilityWhitelist = false;
		public java.util.List<String> durabilityIgnoredItems = new java.util.ArrayList<>();
		// drop protection: valuable items need a second press of the drop key (or can't be dropped at all)
		public boolean dropProtection = true;
		public String dropMode = "CONFIRM";              // CONFIRM or BLOCK
		public boolean dropProtectEnchanted = true;
		public boolean dropProtectValuable = true;       // netherite / diamond gear, totems, mace, elytra, shulker boxes ...
		public java.util.List<String> dropProtectedItems = new java.util.ArrayList<>();
		/** Small lock on protected items in the hotbar and inventories. */
		public boolean dropLockIcon = true;
		public boolean dropInventory = true;
		public boolean noHotbarDrop = false;
		public boolean liveSky = true;                 // Testo skies drawn live (moving) instead of a turning picture
		public int liveSkyQuality = 60;                // 25..100 % of the screen size (smaller = more FPS)
		public boolean skyWeather = true;              // rain and snow in the colours of the Testo sky, the sky in the mood of the weather
		public boolean crystalGlow = false;            // Crystal Glow: glowing core, soft glow, see-through glass, shine
		public int crystalGlowColor = 0xFF5AE0;
		public String crystalGlowMode = "SOLID";       // SOLID, BLEND (between two colours, there and back), RAINBOW
		public int crystalGlowColor2 = 0x4FD8FF;       // the second colour of BLEND
		public int crystalBloomColor = -1;             // the light around the core, -1 = like the core
		public int crystalGlassColor = -1;             // tint of the glass, -1 = like Minecraft
		public int crystalColorSpeed = 40;             // 0..100: how fast the colours change
		public int crystalBloomStrength = 100;         // 0..200 %
		public int crystalPulse = 0;                   // 0..100 %: how much the glow swells and fades
		public int crystalPulseSpeed = 40;             // 0..100
		public int crystalCoreSize = 100;              // 60..130 %
		public int crystalGlowStrength = 70;           // 0..100 %
		public int crystalGlowSpread = 45;             // 0..100: how far the light of the core shines out
		public boolean popChams = false;               // neon outline of a player who pops a totem
		public int popChamsColor = 0xB026FF;
		public int popChamsSeconds = 3;                // how long it takes to fade out
		public int crystalGlassOpacity = 100;          // 0..100 % (100 = like Minecraft)
		public boolean crystalGlint = false;           // Q never drops from the hotbar (inventory still works)           // also no throwing out of the inventory (Q over a slot, click outside, close with it on the cursor)
		/** Dropped Items: only these items get the chosen look (empty = all). */
		public java.util.List<String> lootItems = new java.util.ArrayList<>();
		/** Dropped Items: these items are drawn bigger (e.g. an elytra), by lootBigScale. */
		public java.util.List<String> lootBigItems = new java.util.ArrayList<>();
		public double lootBigScale = 1.8;
		// dropped items on the ground
		public String lootMode = "VANILLA";              // VANILLA, STILL, FACE, FACE_2D, FLAT
		public double lootScale = 1.0;                   // 0.25 .. 3
		// totem pop animation on the screen
		public double totemPopScale = 1.0;               // 0.2 .. 2.5
		// effects when you kill, hit with a mace (smash) or someone pops a totem
		public HitFx killFx = new HitFx("SHOCKWAVE", 0xB48CFF);
		public HitFx maceFx = new HitFx("PILLAR", 0x7AD9FF);
		public HitFx totemFx = new HitFx("BURST", 0xFFC94A);
		public boolean killFxPlayers = true;
		public boolean killFxMobs = false;

		// Cosmetics
		public String hat = "";                        // "" = none
		public String face = "";
		public String back = "";
		public boolean cosmeticsEnabled = true;
		public String effect = "";                     // particle aura
		public String leg = "";                        // leg accessory (right thigh)
		public String pet = "";                        // pet that follows you
		public java.util.Map<String, String> petNames = new java.util.HashMap<>(); // a name for each pet (shown above it, also to others)
		public String mantle = "";                     // 3D mantle (own slot)
		public String cape = "";                       // animated cape
		public boolean effectsFirstPerson = false;     // also show auras in first person

		// TT (Totem-Tracker) + ancient debris highlight
		public boolean totemTracker = true;
		public boolean ancientDebris = false;
		/** Coloured explosion (particles + extra burst) for the V1 / animated crystals; off = normal explosion. */
		public boolean crystalFx = false;

		// Favourite packs (by name), toggled with right-click
		public java.util.List<String> favorites = new java.util.ArrayList<>();
		/** Studio: your own items in the table (ids, newest last). */
		public java.util.List<String> studioItems = new java.util.ArrayList<>();

		// New menus: look
		public int uiAccent = UiKit.DEFAULT_ACCENT;
		public boolean uiBlur = true;
		public double uiOpacity = 0.96;            // 0.5 .. 1, the window
		public double uiAnimSpeed = 1.0;           // 0.5 .. 2
		public boolean uiAnimations = true;
		public boolean uiFreeze = true;            // the world behind the menus is a still picture (much more fps)
		public boolean uiPerformance = false;      // no blur, no glow, no movement in the menus
		/** Favourite cosmetics (ids) and saved outfits. */
		public java.util.List<String> cosmeticFavorites = new java.util.ArrayList<>();
		public java.util.List<Outfit> outfits = new java.util.ArrayList<>();

		// Built-in packs
		public int builtinPacksVersion = 0;

		// Design
		public boolean menuSnow = false;

		// Cosmetics of other players
		public boolean shareCosmetics = true;      // let other mod users see yours
		public boolean phone = true;               // the Testo phone (contacts, SMS, calls) in the left hand
		public boolean invseeOwn = false;
		public double invseeScale = 1.0;
		public double invseeX = -1, invseeY = -1;
		public boolean invseeOverlay = true;       // list next to the server's /invsee window: how many of these items
		public java.util.List<String> invseeItems = new java.util.ArrayList<>(java.util.List.of("minecraft:totem_of_undying", "minecraft:end_crystal", "minecraft:enchanted_golden_apple"));
		public boolean showBadges = true;          // "T" next to the names of mod users
		public boolean badgeLeft = false;          // T in front of the name instead of behind it
		public boolean emoteCamera = true;         // third person while your emote plays
		public boolean showOthersCosmetics = true; // see theirs

		// Enchantment glint only on tools / weapons / armor
		public boolean glintOnlyGear = true;

		// End crystal explosions without sound
		public boolean crystalSilent = false;
		/** Last pack that brought crystal explosion sounds (kept when an animated crystal pack is chosen). */
		public String crystalSoundPack = "";

		// Updates from GitHub
		public boolean autoUpdate = true;
		/** Version whose changelog was shown last. */
		public String lastChangelog = "";
		public int lastChangelogRevision = 0;
		/** Old selections were moved to separate OP gaps already. */
		public boolean opGapSplit = false;
		/** Picture behind the menus (see Ui.BACKGROUNDS). */
		public String menuBackground = "purple";
		/** Size of all particles, 0.2 .. 1 (small particles for PvP). */
		public double particleSize = 1.0;
	}

	/** A saved combination of cosmetics. */
	public static class Outfit {
		public String name = "";
		public Map<String, String> parts = new LinkedHashMap<>();
	}

	private static Settings settings;

	public static Settings settings() {
		if (settings == null) {
			Path file = restoreIfNeeded(rootDir().resolve("settings.json"));
			if (Files.exists(file)) {
				try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
					settings = GSON.fromJson(r, Settings.class);
				} catch (Exception e) {
					PackMixerClient.LOGGER.error("settings.json is broken, using defaults", e);
				}
			}
			if (settings == null) settings = new Settings();
		}
		return settings;
	}

	public static void saveSettings() {
		write(rootDir().resolve("settings.json"), settings());
		Backdrop.refresh();
	}

	private static void write(Path file, Object value) {
		try {
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(value, w);
			}
		} catch (IOException e) {
			PackMixerClient.LOGGER.error("Could not write {}", file, e);
		}
	}

	/** If a file is missing or empty/broken but a backup exists, the backup is put back. */
	private static Path restoreIfNeeded(Path file) {
		try {
			Path backup = rootDir().resolve("backup").resolve(file.getFileName().toString());
			boolean bad = !Files.exists(file) || Files.size(file) < 2;
			if (!bad) {
				try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
					bad = GSON.fromJson(r, Object.class) == null;
				} catch (Exception e) {
					bad = true;
				}
			}
			if (bad && Files.exists(backup) && Files.size(backup) > 1) {
				Files.createDirectories(file.getParent());
				Files.copy(backup, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				PackMixerClient.LOGGER.info("Restored {} from backup", file.getFileName());
			}
		} catch (IOException e) {
			PackMixerClient.LOGGER.warn("Backup check failed for {}", file, e);
		}
		return file;
	}

	private PackMixerConfig() {
	}
}
