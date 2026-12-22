package de.testo.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Checks every colour pack against every category: does it bring each texture that this Minecraft version has there? */
final class PackCheck {
	/** Leather is dyed by the player and turtle shells have no material tier: these stay vanilla on purpose. */
	private static boolean vanillaOnPurpose(String path) {
		return path.contains("leather") || path.contains("turtle") || path.contains("/chest/copper")
				|| path.contains("/shield/") && !path.contains("shield/base") && !path.contains("shield_base"); // banner patterns get the colour of the banner
	}

	/** Problems, one line each (empty = everything is there). */
	static List<String> run() {
		List<String> problems = new ArrayList<>();
		TreeSet<String> vanilla = new TreeSet<>();
		Minecraft.getInstance().getVanillaPackResources().listResources(PackType.CLIENT_RESOURCES, "minecraft", "textures", (id, in) -> {
			if (id.getPath().endsWith(".png")) vanilla.add(id.getPath());
		});
		int checked = 0;
		for (ColorPacks.Spec s : ColorPacks.ALL.values()) {
			if (s.name().equals(ColorPacks.DOOM)) continue;
			Path root = PackMixerConfig.packsDir().resolve(s.name()), mc = root.resolve("assets/minecraft");
			if (!Files.isRegularFile(root.resolve("pack.png")) || !Files.isRegularFile(root.resolve("pack.mcmeta"))) problems.add(s.name() + ": pack.png / pack.mcmeta");
			SourcePack pack = SourcePack.open(root);
			for (Category c : DefaultCategories.create()) {
				if (pack == null || !pack.contains(c)) problems.add(s.name() + ": nothing for " + c.id);
				if (c.id.equals("sky")) continue; // drawn live, with its own box pictures instead of the vanilla files
				for (String v : vanilla) {
					if (!c.matches(v) || vanillaOnPurpose(v)) continue;
					checked++;
					Path f = mc.resolve(v);
					if (!Files.isRegularFile(f)) {
						problems.add(s.name() + ": " + c.id + " misses " + v);
						continue;
					}
					try (com.mojang.blaze3d.platform.NativeImage img = com.mojang.blaze3d.platform.NativeImage.read(Files.newInputStream(f))) {
						int w = img.getWidth(), h = img.getHeight();
						boolean anim = Files.isRegularFile(f.resolveSibling(f.getFileName() + ".mcmeta"));
						if (h > w && h % w == 0 && h / w > 1 && !anim && !v.contains("/entity/")) problems.add(s.name() + ": animation without .mcmeta " + v);
					} catch (Exception e) {
						problems.add(s.name() + ": broken picture " + v);
					}
				}
			}
		}
		PackMixerClient.LOGGER.info("Pack check: {} files in {} packs, {} problems", checked, ColorPacks.ALL.size() - 1, problems.size());
		return problems;
	}

	private PackCheck() {
	}
}
