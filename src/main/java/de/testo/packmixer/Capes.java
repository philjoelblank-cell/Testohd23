package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Animated Testohd capes (also used as elytra texture). The 32 frames of a cape are unpacked in the background when
 * somebody near you wears it or a menu shows it, given to the graphics card a few per tick, and let go again when
 * nobody needed them for a while.
 */
public final class Capes {
	private static final class Cape {
		CompletableFuture<Void> job;
		final NativeImage[] frames = new NativeImage[Cosmetics.CAPE_FRAMES];
		/** Frames the background thread has finished; the first one can be shown before the last one is ready. */
		volatile int unpacked;
		int uploaded;
		long used;
	}

	private static final Map<String, Cape> CAPES = new HashMap<>();
	/** Frames uploaded per tick over all capes. */
	private static final int PER_TICK = 8;

	public static void apply(Entity e, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		String id = Cosmetics.of(e.getUUID()).cape();
		if (id == null || id.isEmpty()) return;
		Identifier tex = frame(id, mc.level.getGameTime());
		if (tex == null) return;
		ClientAsset.ResourceTexture asset = new ClientAsset.ResourceTexture(tex, tex);
		PlayerSkin s = state.skin;
		// the cape itself is drawn by Cosmetics.CosmeticLayer; the skin only carries it as elytra texture
		// (cape = null, so the vanilla cape layer doesn't draw a second one)
		state.skin = new PlayerSkin(s.body(), null, asset, s.model(), s.secure());
	}

	/** The picture of this cape at this time, or null while it is still being unpacked (that starts here). */
	static Identifier frame(String id, long time) {
		Cape c = want(id);
		if (c.uploaded == 0) return null;
		return name(id, Math.min(c.uploaded - 1, (int) Math.floorMod(time, Cosmetics.CAPE_FRAMES)));
	}

	private static Identifier name(String id, int frame) {
		return Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "cape/" + id.substring(5) + "_" + frame);
	}

	private static Cape want(String id) {
		Cape c = CAPES.computeIfAbsent(id, k -> {
			Cape n = new Cape();
			n.job = CompletableFuture.runAsync(() -> unpack(k, n), CosModels.LOADER);
			return n;
		});
		c.used = System.nanoTime();
		return c;
	}

	/** The packed picture only holds the used part of the 64x32 cape layout (46x22). */
	private static void unpack(String id, Cape c) {
		NativeImage[] out = c.frames;
		try (Frames p = Frames.load("textures/cape/" + id.substring(5), out.length)) {
			int k = p.width / 46;
			for (int f = 0; f < out.length; f++) {
				out[f] = new NativeImage(64 * k, 32 * k, true);
				for (int y = 0; y < p.height; y++) for (int x = 0; x < p.width; x++) out[f].setPixel(x, y, p.pixel(f, x, y));
				c.unpacked = f + 1;
			}
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Cape {} could not be loaded", id, e);
		}
	}

	/** Once per tick, outside of rendering. */
	static void tick(Minecraft mc) {
		if (mc.level != null && mc.player != null)
			for (var p : mc.level.players()) {
				if (p != mc.player && p.distanceToSqr(mc.player) > CosModels.NEAR * CosModels.NEAR) continue;
				String id = Cosmetics.of(p.getUUID()).cape();
				if (id != null && !id.isEmpty()) want(id);
			}
		long now = System.nanoTime();
		for (Iterator<Map.Entry<String, Cape>> it = CAPES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, Cape> e = it.next();
			Cape c = e.getValue();
			if (now - c.used <= CosModels.KEEP || !c.job.isDone()) continue;
			for (int f = 0; f < c.uploaded; f++) mc.getTextureManager().release(name(e.getKey(), f));
			for (int f = c.uploaded; f < c.unpacked; f++) c.frames[f].close();
			it.remove();
		}
		// first one frame of every cape, so all cards of a menu fill at once, then the rest
		int budget = PER_TICK;
		for (Map.Entry<String, Cape> e : CAPES.entrySet()) if (e.getValue().uploaded == 0 && upload(mc, e.getKey(), e.getValue())) budget--;
		for (Map.Entry<String, Cape> e : CAPES.entrySet()) while (budget > 0 && upload(mc, e.getKey(), e.getValue())) budget--;
	}

	private static boolean upload(Minecraft mc, String cape, Cape c) {
		if (c.uploaded >= c.unpacked) return false;
		Identifier id = name(cape, c.uploaded);
		mc.getTextureManager().register(id, new DynamicTexture(id::toString, c.frames[c.uploaded]));
		c.frames[c.uploaded++] = null; // the texture owns it now
		return true;
	}

	/** Test: capes that are in memory right now. */
	static java.util.Set<String> loaded() {
		return CAPES.keySet();
	}

	private Capes() {
	}
}
