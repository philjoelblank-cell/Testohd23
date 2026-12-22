package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The moving patterns of the V5 crystals (whirl, nebula, northern lights, glowing cracks, petals, light nets):
 * textures/crystalfx/&lt;key&gt;.png, {@link #FRAMES} rows with six 16x16 pictures each (one per side of the cube).
 */
final class V5Fx {
	static final int FRAMES = 64;
	private static final Map<String, int[]> CACHE = new ConcurrentHashMap<>();

	static boolean is(String key) {
		return key.startsWith("c5_");
	}

	/** Colour at (u,v) in 0..16 on one side at frame f. */
	static int color(String key, int f, int side, double u, double v) {
		int[] px = CACHE.computeIfAbsent(key, V5Fx::load);
		int x = Math.max(0, Math.min(15, (int) u)) + side * 16, y = Math.max(0, Math.min(15, (int) v)) + Math.floorMod(f, FRAMES) * 16;
		return px[y * 96 + x] & 0xFFFFFF;
	}

	private static int[] load(String key) {
		int[] px = new int[96 * 16 * FRAMES];
		try (InputStream in = V5Fx.class.getResourceAsStream("/assets/" + PackMixerClient.MOD_ID + "/textures/crystalfx/" + key + ".png");
				NativeImage img = NativeImage.read(in)) {
			for (int y = 0; y < 16 * FRAMES; y++) for (int x = 0; x < 96; x++) px[y * 96 + x] = img.getPixel(x, y);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Crystal effect {} missing: {}", key, e.toString());
		}
		return px;
	}

	private V5Fx() {
	}
}
