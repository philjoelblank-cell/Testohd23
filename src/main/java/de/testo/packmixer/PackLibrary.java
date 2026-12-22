package de.testo.packmixer;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Finds all packs in packmixer/packs and in the normal resourcepacks folder. */
public final class PackLibrary {
	private final Map<String, SourcePack> packs = new LinkedHashMap<>();

	private static PackLibrary cached;
	private static String cachedSignature;

	/**
	 * The packs in the Testohd folder (and the resourcepacks folder). Reading every pack takes a while, so the last
	 * result is used again as long as nothing in the folders changed (names, sizes and change times are compared).
	 */
	public static synchronized PackLibrary scan() {
		PackMixerConfig.ensureDirs();
		String sig = signature();
		if (cached != null && sig.equals(cachedSignature)) return cached;
		PackLibrary lib = new PackLibrary();
		lib.reuse = cached == null ? Map.of() : cached.opened;
		lib.scanDir(PackMixerConfig.packsDir());
		if (PackMixerConfig.settings().includeResourcePacksFolder) {
			lib.scanDir(FabricLoader.getInstance().getGameDir().resolve("resourcepacks"));
		}
		cached = lib;
		cachedSignature = sig;
		return lib;
	}

	/** Reads the packs in the background (game start, after new packs were made), so opening the menu is instant. */
	public static void warmUp() {
		Thread t = new Thread(() -> {
			try {
				PackLibrary lib = scan();
				for (Category c : PackMixerConfig.loadCategories()) lib.packsFor(c);
			} catch (Throwable e) {
				PackMixerClient.LOGGER.debug("Pack warm-up failed", e);
			}
		}, "Testohd pack scan");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	private static String signature() {
		StringBuilder sb = new StringBuilder();
		sig(sb, PackMixerConfig.packsDir());
		if (PackMixerConfig.settings().includeResourcePacksFolder) sig(sb.append('|'), FabricLoader.getInstance().getGameDir().resolve("resourcepacks"));
		return sb.toString();
	}

	private static void sig(StringBuilder sb, Path dir) {
		if (!Files.isDirectory(dir)) return;
		try (Stream<Path> s = Files.list(dir)) {
			s.sorted().filter(p -> !p.getFileName().toString().equals(PackMixerConfig.OUTPUT_PACK_NAME)).forEach(p -> { // our own output changes all the time
				try {
					var a = Files.readAttributes(p, java.nio.file.attribute.BasicFileAttributes.class);
					sb.append(p.getFileName()).append(':').append(a.size()).append(':').append(a.lastModifiedTime().toMillis()).append(';');
				} catch (Exception e) {
					sb.append(p.getFileName()).append(";");
				}
			});
		} catch (Exception e) {
			sb.append("?");
		}
	}

	/** Opened packs by "path|size|time": a pack that did not change is not read again on the next scan. */
	private final Map<String, SourcePack> opened = new java.util.HashMap<>();
	private Map<String, SourcePack> reuse = Map.of();

	private final Map<String, List<SourcePack>> byCategory = new java.util.concurrent.ConcurrentHashMap<>();

	private void scanDir(Path dir) {
		if (!Files.isDirectory(dir)) return;
		List<Path> entries = new ArrayList<>();
		try (Stream<Path> s = Files.list(dir)) {
			s.forEach(entries::add);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Could not list {}", dir, e);
			return;
		}
		entries.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()));
		for (Path p : entries) {
			if (p.getFileName().toString().equals(PackMixerConfig.OUTPUT_PACK_NAME)) continue;
			if (p.getFileName().toString().endsWith(BuiltinPacks.TMP)) continue; // a Testohd pack that is still being written
			String key;
			try {
				var a = Files.readAttributes(p, java.nio.file.attribute.BasicFileAttributes.class);
				key = p.toAbsolutePath() + "|" + a.size() + "|" + a.lastModifiedTime().toMillis();
			} catch (Exception e) {
				key = p.toAbsolutePath().toString();
			}
			SourcePack pack = reuse.get(key);
			if (pack == null) pack = SourcePack.open(p);
			if (pack != null) opened.put(key, pack);
			if (pack != null && !packs.containsKey(pack.name)) {
				packs.put(pack.name, pack);
			}
		}
	}

	public SourcePack get(String name) {
		return packs.get(name);
	}

	public int size() {
		return packs.size();
	}

	/** All packs that contain at least one file of the category. */
	public List<SourcePack> packsFor(Category category) {
		List<SourcePack> known = byCategory.get(category.id);
		if (known != null) return known; // every pack is checked once per category, not on every frame / rebuild
		List<SourcePack> list = new ArrayList<>();
		boolean full = category.id.equals(DefaultCategories.FULL_PACK);
		for (SourcePack p : packs.values()) {
			if (full ? BuiltinPacks.isComplete(p.name) : p.contains(category)) list.add(p);
		}
		// the Testohd V1 packs always come first (in their own order), everything else stays alphabetical
		list.sort(java.util.Comparator.comparingInt(p -> {
			int i = V1Packs.place(p.name);
			return i < 0 ? Integer.MAX_VALUE : i;
		}));
		List<SourcePack> result = java.util.Collections.unmodifiableList(list);
		byCategory.put(category.id, result);
		return result;
	}
}
