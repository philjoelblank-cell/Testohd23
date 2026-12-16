package de.philjoel.packmixer;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Pop Chams (our own): when someone pops a totem, a neon outline of their body (head, body, arms, legs as glowing
 * edges) stays where they stood and slowly fades out. The edges are rows of small glowing dots that overlap into lines.
 */
final class PopChams {
	static final int[] COLORS = {0xB026FF, 0xFF2FD0, 0x2AA8FF, 0xFF2A3A, 0x3CFF50};
	static final String[] NAMES = {"purple", "pink", "blue", "red", "green"};

	/** The boxes of a standing player (blocks, feet = 0, looking along +z): x0, y0, z0, x1, y1, z1. */
	private static final float[][] BOXES = {
			{-0.25f, 1.5f, -0.25f, 0.25f, 2.0f, 0.25f},     // head
			{-0.25f, 0.75f, -0.125f, 0.25f, 1.5f, 0.125f},  // body
			{-0.5f, 0.75f, -0.125f, -0.25f, 1.5f, 0.125f},  // arms
			{0.25f, 0.75f, -0.125f, 0.5f, 1.5f, 0.125f},
			{-0.25f, 0f, -0.125f, 0f, 0.75f, 0.125f},       // legs
			{0f, 0f, -0.125f, 0.25f, 0.75f, 0.125f},
	};
	/** The 12 edges of a box as corner numbers (bit 0 = x, bit 1 = y, bit 2 = z). */
	private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

	private PopChams() {
	}

	static int color() {
		int c = PackMixerConfig.settings().popChamsColor & 0xFFFFFF;
		for (int k : COLORS) if (k == c) return c;
		return COLORS[0];
	}

	/** Someone popped a totem. */
	static void pop(Entity e) {
		if (!PackMixerConfig.settings().popChams || !(e instanceof LivingEntity le)) return;
		float scale = le.getBbHeight() / 1.8f; // babies / small mobs a bit smaller
		spawn(le.getX(), le.getY(), le.getZ(), le.yBodyRot, scale, color(), Math.max(1, Math.min(8, PackMixerConfig.settings().popChamsSeconds)));
	}

	/** How many pieces the last outline had (tests). */
	static int lastCount;

	/**
	 * The outline at x / y / z, turned like the body (yaw in degrees): every edge is a sharp neon line with a soft glow,
	 * made of short straight pieces that always face you.
	 */
	static int spawn(double x, double y, double z, float yaw, float scale, int rgb, int seconds) {
		int life = seconds * 20;
		double rad = Math.toRadians(-yaw);
		float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
		int core = mix(rgb, 0xFFFFFF, 0.45f); // the middle of a neon line is lighter
		int n = 0;
		for (float[] b : BOXES) {
			for (int[] edge : EDGES) {
				float[] a = corner(b, edge[0]), c = corner(b, edge[1]);
				float dx = (c[0] - a[0]) * scale, dy = (c[1] - a[1]) * scale, dz = (c[2] - a[2]) * scale;
				float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (len < 1e-4f) continue;
				// turned like the body
				org.joml.Vector3f dir = new org.joml.Vector3f(dx * cos - dz * sin, dy, dx * sin + dz * cos);
				int pieces = Math.max(1, (int) Math.ceil(len / 0.25f));
				float half = len / pieces / 2f;
				for (int i = 0; i < pieces; i++) {
					float t = (i + 0.5f) / pieces;
					float lx = (a[0] * scale + dx * t), ly = (a[1] * scale + dy * t), lz = (a[2] * scale + dz * t);
					double wx = x + lx * cos - lz * sin, wz = z + lx * sin + lz * cos, wy = y + ly;
					if (FxParticle.line("chams_glow", wx, wy, wz, dir, rgb, half, 0.75f, life, 2) != null) n++;
					if (FxParticle.line("chams_core", wx, wy, wz, dir, core, half, 1f, life, 2) != null) n++;
				}
			}
		}
		lastCount = n;
		return n;
	}

	private static float[] corner(float[] b, int i) {
		return new float[]{(i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]};
	}

	static int mix(int a, int b, float t) {
		int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | bl;
	}
}
