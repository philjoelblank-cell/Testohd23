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
		List<ColorPacks.Spec> all = new ArrayList<>(ColorPacks.ALL.values());
		all.addAll(ColorPacks.CLEAN.values());
		all.addAll(ColorPacks.STYLED.values());
		for (ColorPacks.Spec s : all) {
			if (s.name().equals(ColorPacks.DOOM)) continue;
			boolean clean = ColorPacks.clean(s.name()) != null, styled = ColorPacks.styled(s.name()) != null;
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
						// the V packs move nothing: only what Minecraft itself animates (anchor top, fire) may have frames
						if (clean && anim && !vanillaAnimated(v) && !keepsAnimation(v)) problems.add(s.name() + ": animated " + v);
						if (styled && anim && !vanillaAnimated(v)) problems.add(s.name() + ": animated " + v); // the style packs move nothing at all
						if (v.startsWith("textures/block/") && opaque(v) && !opaque(img)) problems.add(s.name() + ": see-through block " + v);
					} catch (Exception e) {
						problems.add(s.name() + ": broken picture " + v);
					}
				}
			}
		}
		for (ColorPacks.Spec s : ColorPacks.CLEAN.values()) { // nothing that moves: no crystal or totem strips
			Path t = PackMixerConfig.packsDir().resolve(s.name()).resolve("assets/minecraft/textures");
			if (!BuiltinPacks.isV5(s.name())) // ... but maces and spears move like before
				for (String w : new String[]{"item/mace.png", "item/diamond_spear.png", "item/netherite_spear.png"})
					if (BuiltinPacks.vanillaText("textures/" + w) == null && !Files.isRegularFile(t.resolve(w))) continue;
					else if (!Files.isRegularFile(t.resolve(w + ".mcmeta"))) problems.add(s.name() + ": " + w + " not animated");
			if (Files.isRegularFile(t.resolve("entity/end_crystal/" + CrystalPacks.STRIP_NAME))) problems.add(s.name() + ": animated crystal");
			try (var walk = Files.walk(t)) {
				for (Path m : walk.filter(x -> x.toString().endsWith(".png.mcmeta")).toList()) {
					String v = "textures/" + t.relativize(m).toString().replace('\\', '/');
					v = v.substring(0, v.length() - 7);
					if (!vanillaAnimated(v) && !keepsAnimation(v)) problems.add(s.name() + ": animated " + v);
				}
			} catch (Exception e) {
				problems.add(s.name() + ": " + e);
			}
		}
		for (ColorPacks.Spec s : ColorPacks.STYLED.values()) { // nothing moves, and every one has its own live sky
			if (LiveSky.of(s.name()) == null) problems.add(s.name() + ": no live sky");
			Path t = PackMixerConfig.packsDir().resolve(s.name()).resolve("assets/minecraft/textures");
			try (var walk = Files.walk(t)) {
				for (Path m : walk.filter(x -> x.toString().endsWith(".png.mcmeta")).toList()) {
					String v = "textures/" + t.relativize(m).toString().replace('\\', '/');
					v = v.substring(0, v.length() - 7);
					if (!vanillaAnimated(v)) problems.add(s.name() + ": animated " + v);
				}
			} catch (Exception e) {
				problems.add(s.name() + ": " + e);
			}
			if (Files.isRegularFile(t.resolve("entity/end_crystal/" + CrystalPacks.STRIP_NAME))) problems.add(s.name() + ": animated crystal");
		}
		PackMixerClient.LOGGER.info("Pack check: {} files in {} packs, {} problems", checked, all.size() - 1, problems.size());
		return problems;
	}

	/** Maces and spears of the V packs move like before. */
	private static boolean keepsAnimation(String path) {
		return path.startsWith("textures/item/mace") || path.matches("textures/item/[a-z]+_spear(_in_hand)?\\.png");
	}

	/** Minecraft itself has an animation (or other .mcmeta) for this texture. */
	private static boolean vanillaAnimated(String path) {
		return BuiltinPacks.vanillaText(path + ".mcmeta") != null;
	}

	/** The texture of Minecraft has no see-through pixel. */
	private static boolean opaque(String path) {
		try (java.io.InputStream in = BuiltinPacks.openVanilla(path)) {
			if (in == null) return false;
			try (com.mojang.blaze3d.platform.NativeImage img = com.mojang.blaze3d.platform.NativeImage.read(in)) {
				return opaque(img);
			}
		} catch (Exception e) {
			return false;
		}
	}

	private static boolean opaque(com.mojang.blaze3d.platform.NativeImage img) {
		for (int y = 0; y < img.getHeight(); y++)
			for (int x = 0; x < img.getWidth(); x++) if ((img.getPixel(x, y) >>> 24) != 0xFF) return false;
		return true;
	}

	private PackCheck() {
	}
}
