package de.testo.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Small animated previews in the settings: dropped items, the totem pop and the hit effects. */
final class SettingsPreviews {
	// made on first use: item stacks can't be created before the game has finished loading its data
	private static ItemStack SWORD, TOTEM, PEARL;

	private static boolean items() {
		if (SWORD != null) return true;
		try {
			TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);
			PEARL = new ItemStack(Items.ENDER_PEARL);
			SWORD = new ItemStack(Items.NETHERITE_SWORD);
			return true;
		} catch (RuntimeException e) { // not ready yet: try again next frame
			return false;
		}
	}

	private SettingsPreviews() {
	}

	// ------------------------------------------------------------------ shared drawing

	/** Soft background: a dark sky that gets lighter towards the horizon, a vignette at the edges. */
	private static void backdrop(GuiGraphicsExtractor g, int x, int y, int w, int h, int top, int bottom) {
		g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, top, bottom);
		for (int i = 0; i < 4; i++) { // vignette
			int a = 0x18 - i * 5;
			g.fill(x + 1 + i, y + 1 + i, x + w - 1 - i, y + 2 + i, a << 24);
			g.fill(x + 1 + i, y + h - 2 - i, x + w - 1 - i, y + h - 1 - i, a << 24);
			g.fill(x + 1 + i, y + 1 + i, x + 2 + i, y + h - 1 - i, a << 24);
			g.fill(x + w - 2 - i, y + 1 + i, x + w - 1 - i, y + h - 1 - i, a << 24);
		}
	}

	/** Filled ellipse (rows of pixels), used for shadows and glows. */
	private static void ellipse(GuiGraphicsExtractor g, float cx, float cy, float rx, float ry, int argb) {
		if (rx < 0.5f || ry < 0.5f) return;
		int r = (int) Math.ceil(ry);
		for (int dy = -r; dy <= r; dy++) {
			float k = 1 - (dy * dy) / (ry * ry);
			if (k <= 0) continue;
			int half = Math.round(rx * (float) Math.sqrt(k));
			g.fill(Math.round(cx) - half, Math.round(cy) + dy, Math.round(cx) + half, Math.round(cy) + dy + 1, argb);
		}
	}

	/** A soft round light: several ellipses from big and faint to small and bright. */
	private static void softLight(GuiGraphicsExtractor g, float cx, float cy, float radius, int rgb, float strength) {
		if (strength <= 0.01f || radius < 1) return;
		for (int i = 4; i >= 1; i--) {
			float r = radius * i / 4f;
			int a = (int) (strength * (0x20 + (4 - i) * 0x10));
			ellipse(g, cx, cy, r, r * 0.8f, Math.min(255, a) << 24 | rgb);
		}
	}

	/** One glowing particle: faint halo, coloured body, light core. */
	private static void glowDot(GuiGraphicsExtractor g, float x, float y, int rgb, float alpha, float size) {
		if (alpha <= 0.02f) return;
		int ix = Math.round(x), iy = Math.round(y);
		int s = Math.max(1, Math.round(size));
		int halo = (int) (alpha * 0x30);
		g.fill(ix - s - 1, iy - s - 1, ix + s + 1, iy + s + 1, halo << 24 | rgb);
		g.fill(ix - s, iy - s, ix + s, iy + s, (int) (alpha * 0xC0) << 24 | rgb);
		g.fill(ix - Math.max(1, s / 2), iy - Math.max(1, s / 2), ix + Math.max(1, s / 2), iy + Math.max(1, s / 2),
				(int) (alpha * 0xF0) << 24 | HitEffects.light(rgb, 0.65));
	}

	/** A short streak from one point to another (motion blur), brighter at the head. */
	private static void streak(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int rgb, float alpha) {
		float len = (float) Math.hypot(x1 - x0, y1 - y0);
		int steps = Math.max(1, Math.round(len));
		for (int i = 0; i <= steps; i++) {
			float k = i / (float) steps;
			int px = Math.round(x0 + (x1 - x0) * k), py = Math.round(y0 + (y1 - y0) * k);
			int a = (int) (alpha * (0x30 + 0xC0 * k));
			g.fill(px, py, px + 1, py + 1, Math.min(255, a) << 24 | (k > 0.8f ? HitEffects.light(rgb, 0.5) : rgb));
		}
	}

	// ------------------------------------------------------------------ dropped items

	/** Dropped items over a strip of ground, moving like the chosen mode. */
	static void loot(GuiGraphicsExtractor g, int x, int y, int w, int h, String mode, float scale, float t) {
		boolean ready = items();
		int ground = y + h - 14;
		backdrop(g, x, y, w, ground - y + 1, 0xFF2A2440, 0xFF6C5F95);
		// grass: top edge with little pixel blades, dirt below
		g.fill(x + 1, ground, x + w - 1, y + h - 1, 0xFF6B4A2E);
		g.fill(x + 1, ground, x + w - 1, ground + 4, 0xFF5FA545);
		for (int px = x + 1; px < x + w - 1; px += 2) {
			int n = (px * 7 + 3) % 5;
			if (n < 2) g.fill(px, ground - 1, px + 1, ground, 0xFF6DBB51);
			if (n == 3) g.fill(px, ground + 2, px + 2, ground + 3, 0xFF4E8F39);
			if (n == 1) g.fill(px, ground + 6 + (px % 3), px + 1, ground + 7 + (px % 3), 0xFF5A3D25);
		}
		g.fill(x + 1, ground + 4, x + w - 1, ground + 5, 0x40000000);
		if (!ready) return;
		g.nextStratum(); // items of a layer end up under its plain shapes: new layer, so they show over the background
		ItemStack[] items = {SWORD, TOTEM, PEARL};
		for (int i = 0; i < items.length; i++) {
			float cx = x + w * (i + 1) / 4f;
			float size = Math.min(22, h / 3f) * scale;
			float bob = 0, turn = 1, squash = 1;
			switch (mode) {
				case "STILL" -> { }
				case "FACE" -> bob = (float) Math.sin(t * 2 + i) * 2.5f;
				case "FACE_2D" -> bob = -2;
				case "FLAT" -> squash = 0.32f;
				default -> { // vanilla: bobs and turns
					bob = (float) Math.sin(t * 2 + i) * 2.5f;
					turn = (float) Math.cos(t * 1.6 + i * 1.3);
					if (Math.abs(turn) < 0.12f) turn = Math.copySign(0.12f, turn);
				}
			}
			float cy = ground - size * squash / 2 - (squash < 1 ? 0 : 3) + bob;
			// soft shadow that gets smaller when the item is higher up
			float lift = Math.max(0, -bob) / 6f;
			float sw = (size * 0.42f * Math.max(0.35f, Math.abs(turn)) + 3) * (1 - lift * 0.3f);
			ellipse(g, cx, ground + 1, sw, 2.2f, 0x38000000);
			ellipse(g, cx, ground + 1, sw * 0.6f, 1.3f, 0x30000000);
			g.pose().pushMatrix();
			g.pose().translate(cx, cy);
			g.pose().scale(size / 16f * Math.abs(turn), size / 16f * squash); // never mirrored: a flipped item is not drawn
			g.item(items[i], -8, -8);
			g.pose().popMatrix();
		}
	}

	// ------------------------------------------------------------------ low shield

	private static ItemStack SHIELD;

	/** First person view: an opponent in front of you and your shield at the bottom left, lower when it is lowered. */
	/** Cobweb outline: a cobweb block in front of you, as a frame of the chosen width and colour (0 = off: the normal web). */
	/**
	 * Crystal Glow: the crystal from the side (glass, inner glass and core turning), the glow around the core in its
	 * colour and strength, the glass as see-through as set, the shine running over it.
	 */
	static void crystalGlow(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, int rgb, int strength, int glass, boolean glint, float t) {
		backdrop(g, x, y, w, h, 0xFF100A22, 0xFF2A1A44);
		if (crystal3d(g, x, y, w, h)) return;
		float cx = x + w / 2f, cy = y + h / 2f - 4 + (float) Math.sin(t * 1.6) * 4;
		int s = Math.max(10, Math.min(w, h) * 3 / 10);
		g.fill(x + w / 2 - s * 3 / 4, y + h - 14, x + w / 2 + s * 3 / 4, y + h - 8, 0xFF3A3A44); // the bedrock base
		float k = on ? strength / 100f : 0f;
		int col = rgb & 0xFFFFFF;
		int glassA = on ? Math.round(255 * glass / 100f) : 255;
		cube(g, cx, cy, s, t * 1.2f, glassA, 0xC8D2F0, 0xFFFFFF);          // outer glass
		cube(g, cx, cy, s * 0.82f, -t * 1.5f + 0.5f, glassA, 0xB4BEE6, 0xFFFFFF); // inner glass
		int core = on ? mixRgb(0xD24BC8, col, Math.min(1f, 0.4f + k)) : 0xD24BC8;
		cube(g, cx, cy, s * 0.55f, t * 2.1f, 255, core, on ? 0xFFFFFF : 0xF0A0F0);
		if (on && glint) { // shine running over the crystal
			float ph = (t * 0.6f) % 1f;
			int sx = Math.round(cx - s + ph * s * 2.4f);
			for (int i = 0; i < 6; i++)
				g.fill(sx + i - s / 2, Math.round(cy - s + i * 3), sx + i - s / 2 + 3, Math.round(cy + s - i * 3), 0x30B090FF);
		}
	}

	private static boolean crystal3dFailed;

	/**
	 * The real end crystal, drawn by Minecraft's own crystal renderer (with Crystal Glow on it, exactly like in the
	 * game): it turns and floats over its bedrock base. False if it can't be drawn (then the flat drawing is used).
	 */
	static boolean crystal3d(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		return crystal3d(g, x, y, w, h, 1f);
	}

	/** @param zoom 1 = as in the settings preview, bigger = the crystal fills more of the box */
	static boolean crystal3d(GuiGraphicsExtractor g, int x, int y, int w, int h, float zoom) {
		if (crystal3dFailed) return false;
		try {
			var st = new net.minecraft.client.renderer.entity.state.EndCrystalRenderState();
			st.entityType = net.minecraft.world.entity.EntityTypes.END_CRYSTAL;
			st.ageInTicks = Ui.time() * 20f;
			st.lightCoords = 15728880;
			st.outlineColor = 0;
			st.showsBottom = true;
			st.beamOffset = null;
			st.boundingBoxWidth = 2f;
			st.boundingBoxHeight = 2f;
			float size = Math.min(w * 0.27f, h * 0.24f) * zoom;
			org.joml.Quaternionf rot = new org.joml.Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-14));
			org.joml.Vector3f translate = new org.joml.Vector3f(0, zoom > 1 ? 1.1f : 1.35f, 0); // bigger: a bit higher, so the base stays in the box
			g.entity(st, size, translate, rot, null, x, y, x + w, y + h);
			return true;
		} catch (Throwable e) {
			crystal3dFailed = true;
			PackMixerClient.LOGGER.warn("Crystal preview could not be drawn in 3D", e);
			return false;
		}
	}

	/** A turning square with a light rim (one cube of the crystal, seen from the side). */
	private static void cube(GuiGraphicsExtractor g, float cx, float cy, float size, float ang, int alpha, int fill, int rim) {
		if (alpha <= 2) return;
		float r = size / 2f;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate((float) (Math.PI / 4) + (float) Math.sin(ang) * 0.6f);
		int a = Math.max(0, Math.min(255, alpha));
		int ri = Math.round(r);
		g.fill(-ri, -ri, ri, ri, (a * 3 / 5) << 24 | fill);
		g.fill(-ri, -ri, ri, -ri + 1, a << 24 | rim);
		g.fill(-ri, ri - 1, ri, ri, a << 24 | rim);
		g.fill(-ri, -ri, -ri + 1, ri, a << 24 | rim);
		g.fill(ri - 1, -ri, ri, ri, a << 24 | rim);
		g.pose().popMatrix();
	}

	private static int mixRgb(int a, int b, float t) {
		int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int gg = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bb = Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | gg << 8 | bb;
	}

	private static ItemStack COBWEB;

	/** Straight front view: the real cobweb, the frame around the block edge in the chosen width and colour. */
	static void cobweb(GuiGraphicsExtractor g, int x, int y, int w, int h, int widthPx, int rgb, boolean web, float t) {
		backdrop(g, x, y, w, h, 0xFF6C8FD0, 0xFFB8CCEE);
		int horizon = y + h * 3 / 5;
		g.fillGradient(x + 1, horizon, x + w - 1, y + h - 1, 0xFF5FA545, 0xFF3B6B2A);
		if (COBWEB == null) COBWEB = new ItemStack(Items.COBWEB);
		int s = Math.min(w, h) * 13 / 20;
		int bx = x + (w - s) / 2, by = y + (h - s) / 2;
		boolean frame = widthPx > 0;
		if (web || !frame) {
			g.pose().pushMatrix();
			g.pose().translate(bx + s / 2f, by + s / 2f);
			g.pose().scale(s / 16f, s / 16f);
			g.item(COBWEB, -8, -8);
			g.pose().popMatrix();
		}
		if (!frame) return;
		// the block edge, as thick as it is in the world (at least 1 pixel, so it is always easy to see)
		int k = Math.max(1, Math.round(widthPx * 0.4f * s / 16f));
		int col = 0xFF000000 | rgb;
		g.fill(bx, by, bx + s, by + k, col);
		g.fill(bx, by + s - k, bx + s, by + s, col);
		g.fill(bx, by, bx + k, by + s, col);
		g.fill(bx + s - k, by, bx + s, by + s, col);
	}

	/** A small cobweb: threads from the middle and a few rings. */
	private static void cobwebX(GuiGraphicsExtractor g, int x0, int y0, int s) {
		int c = 0xD8F2F2F2, mx = x0 + s / 2, my = y0 + s / 2;
		int[][] ends = {{x0, y0}, {x0 + s, y0}, {x0, y0 + s}, {x0 + s, y0 + s}, {mx, y0}, {mx, y0 + s}, {x0, my}, {x0 + s, my}};
		for (int[] e : ends) line(g, mx, my, e[0], e[1], 1, c);
		for (int r = s / 6; r < s / 2; r += s / 6) {
			int[][] ring = {{mx, my - r}, {mx + r, my}, {mx, my + r}, {mx - r, my}};
			for (int i = 0; i < 4; i++) line(g, ring[i][0], ring[i][1], ring[(i + 1) % 4][0], ring[(i + 1) % 4][1], 1, c);
		}
	}

	/** Fewer particles: totem pop and wind charge in turn, each with as many particles as are left. */
	static void lowParticles(GuiGraphicsExtractor g, int x, int y, int w, int h, PackMixerConfig.Settings s, float t) {
		backdrop(g, x, y, w, h, 0xFF100A22, 0xFF2A1A44);
		boolean wind = (int) (t / 2.4f) % 2 == 1;
		float p = t % 2.4f / 2.4f, cx = x + w / 2f, cy = y + h / 2f, S = Math.min(w, h) * 0.5f;
		int share = s.lowParticles ? wind ? s.lowWindParticles : s.lowTotemParticles : 100;
		ItemStack item = new ItemStack(wind ? Items.WIND_CHARGE : Items.TOTEM_OF_UNDYING);
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		float k = S / 16f * 0.8f;
		g.pose().scale(k, k);
		g.item(item, -8, -8);
		g.pose().popMatrix();
		int all = wind ? 14 : 90;
		float turn = 0;
		for (int i = 0; i < all; i++) {
			turn += share / 100f;
			if (turn < 0.9999f) continue;
			turn = Math.max(0, turn - 1);
			double a = i * 2.399, far = 0.35 + 0.65 * ((i * 37) % 100) / 100.0, e = 1 - (1 - p) * (1 - p);
			float px = cx + (float) (Math.cos(a) * far * e) * S * 1.05f, py = cy + (float) (Math.sin(a) * far * e) * S * 0.95f + (wind ? 0 : p * p * S * 0.45f);
			if (wind) softLight(g, px, py, S * (0.16f + 0.2f * p), 0xDCEBFF, (1 - p) * 0.9f);
			else {
				int c = i % 4 == 0 ? 0x9BE03A : i % 3 == 0 ? 0xE8F27A : 0xD9C62E, q = Math.max(1, Math.round(S / 26f));
				g.fill(Math.round(px) - q, Math.round(py) - q, Math.round(px) + q, Math.round(py) + q, (int) (255 * Math.min(1, (1 - p) * 2.5f)) << 24 | c);
			}
		}
	}

	/** No explosion particles: a crystal that explodes again and again, with its clouds or without anything. */
	static void explosion(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hidden, float t) {
		float p = t % 2.6f;
		if (p < 1.1f) {
			backdrop(g, x, y, w, h, 0xFF100A22, 0xFF2A1A44);
			crystal3d(g, x, y, w, h);
			return;
		}
		backdrop(g, x, y, w, h, 0xFF100A22, 0xFF2A1A44);
		float e = (p - 1.1f) / 1.1f;
		if (hidden || e >= 1) return;
		float cx = x + w / 2f, cy = y + h / 2f, S = Math.min(w, h) * 0.5f;
		for (int i = 0; i < 22; i++) {
			double a = i * 2.399, d = S * Math.sqrt((i + 1) / 22.0) * (0.35 + 0.65 * Math.sqrt(e));
			float grey = 0.55f + 0.45f * ((i * 7) % 10) / 10f;
			int c = Math.round(255 * grey);
			softLight(g, cx + (float) (Math.cos(a) * d), cy + (float) (Math.sin(a) * d), S * (0.3f + 0.35f * e), c << 16 | c << 8 | c, (1 - e) * 0.9f);
		}
	}

	/** Pop Chams: a neon outline of a player that appears (the pop) and slowly fades, again and again. */
	static void popChams(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, int rgb, int seconds, float t) {
		backdrop(g, x, y, w, h, 0xFF0C0718, 0xFF231140);
		// a floor grid going into the distance
		int horizon = y + h * 3 / 4;
		for (int i = 0; i < 6; i++) {
			int gy = horizon + (y + h - horizon) * i * i / 25;
			g.fill(x + 1, gy, x + w - 1, gy + 1, 0x40B026FF);
		}
		float cycle = Math.max(1, seconds) + 0.8f;
		float age = (t % cycle);
		float a = age < 0.15f ? age / 0.15f : Math.max(0, 1 - sq((age - 0.15f) / Math.max(0.5f, seconds - 0.15f)));
		if (!on) a = 0.35f;
		float turn = t * 0.6f;
		float S = Math.min(w, h) * 0.3f;
		int cx = x + w / 2, foot = horizon + 2;
		float[][] boxes = {{-0.25f, 1.5f, -0.25f, 0.25f, 2f, 0.25f}, {-0.25f, 0.75f, -0.125f, 0.25f, 1.5f, 0.125f},
				{-0.5f, 0.75f, -0.125f, -0.25f, 1.5f, 0.125f}, {0.25f, 0.75f, -0.125f, 0.5f, 1.5f, 0.125f},
				{-0.25f, 0f, -0.125f, 0f, 0.75f, 0.125f}, {0f, 0f, -0.125f, 0.25f, 0.75f, 0.125f}};
		int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
		float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn);
		int glow = (int) (a * 0x50) << 24 | (rgb & 0xFFFFFF);
		int core = (int) (a * 255) << 24 | (PopChams.mix(rgb, 0xFFFFFF, 0.35f) & 0xFFFFFF);
		for (int pass = 0; pass < 2; pass++)
			for (float[] b : boxes)
				for (int[] e : edges) {
					int[] p0 = project(b, e[0], cos, sin, S, cx, foot), p1 = project(b, e[1], cos, sin, S, cx, foot);
					if (pass == 0) line(g, p0[0], p0[1], p1[0], p1[1], 3, glow);
					else line(g, p0[0], p0[1], p1[0], p1[1], 1, core);
				}
	}

	private static int[] project(float[] b, int i, float cos, float sin, float S, int cx, int foot) {
		float px = (i & 1) == 0 ? b[0] : b[3], py = (i & 2) == 0 ? b[1] : b[4], pz = (i & 4) == 0 ? b[2] : b[5];
		float rx = px * cos - pz * sin, rz = px * sin + pz * cos;
		return new int[]{Math.round(cx + rx * S), Math.round(foot - py * S + rz * S * 0.3f)};
	}

	private static float sq(float v) {
		return v * v;
	}

	private static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int k, int col) {
		int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
		for (int i = 0; i <= steps; i++) {
			int px = x0 + (x1 - x0) * i / Math.max(1, steps), py = y0 + (y1 - y0) * i / Math.max(1, steps);
			g.fill(px - k / 2, py - k / 2, px - k / 2 + k, py - k / 2 + k, col);
		}
	}

	/** An opponent who comes closer and goes away again; within reach the crosshair is red. */
	static void crosshair(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, float t) {
		backdrop(g, x, y, w, h, 0xFF6C8FD0, 0xFFB8CCEE);
		int horizon = y + h * 3 / 5;
		g.fillGradient(x + 1, horizon, x + w - 1, y + h - 1, 0xFF5FA545, 0xFF3B6B2A);
		float near = Math.clamp(0.5f + 0.9f * (float) Math.sin(t * 1.5f), 0f, 1f);
		float u = Math.min(w / 14f, h / 34f) * (0.35f + 0.65f * near); // one pixel of the figure
		int cx = x + w / 2, cy = y + h / 2;
		int top = Math.round(cy - 12 * u);
		int[][] parts = {{-4, 0, 4, 8, 0xFFC9A27E}, {-4, 0, 4, 2, 0xFF4A3222}, {-4, 8, 4, 20, 0xFF3FA7A2}, {-4, 20, 4, 32, 0xFF3E5B8C},
				{-8, 8, -4, 20, 0xFFB8936F}, {4, 8, 8, 20, 0xFFB8936F}};
		for (int[] p : parts) g.fill(Math.round(cx + p[0] * u), Math.round(top + p[1] * u), Math.round(cx + p[2] * u), Math.round(top + p[3] * u), p[4]);
		int col = on && near > 0.75f ? HitCrosshair.RED : 0xFFFFFFFF;
		g.fill(cx - 4, cy, cx + 5, cy + 1, col);
		g.fill(cx, cy - 4, cx + 1, cy, col);
		g.fill(cx, cy + 1, cx + 1, cy + 5, col);
	}

	static void shield(GuiGraphicsExtractor g, int x, int y, int w, int h, float offset, float t) {
		boolean ready = items();
		backdrop(g, x, y, w, h, 0xFF6C8FD0, 0xFFB8CCEE);
		int horizon = y + h * 3 / 5;
		g.fillGradient(x + 1, horizon, x + w - 1, y + h - 1, 0xFF5FA545, 0xFF3B6B2A);
		// the opponent
		int ox = x + w / 2, oy = horizon + 2;
		g.fill(ox - 3, oy - 22, ox + 3, oy - 16, 0xFFC9A27E);
		g.fill(ox - 3, oy - 16, ox + 3, oy - 7, 0xFF3FA7A2);
		g.fill(ox - 3, oy - 7, ox + 3, oy, 0xFF3E5B8C);
		g.fill(ox - 5, oy - 16, ox - 3, oy - 9, 0xFFB8936F);
		g.fill(ox + 3, oy - 16, ox + 5, oy - 9, 0xFFB8936F);
		// crosshair
		g.fill(x + w / 2 - 3, y + h / 2, x + w / 2 + 4, y + h / 2 + 1, 0xC0FFFFFF);
		g.fill(x + w / 2, y + h / 2 - 3, x + w / 2 + 1, y + h / 2 + 4, 0xC0FFFFFF);
		if (!ready) return;
		if (SHIELD == null) SHIELD = new ItemStack(Items.SHIELD);
		float size = Math.min(w * 0.55f, h * 0.9f);
		float bob = (float) Math.sin(t * 2) * 1.5f;
		// where the shield sits normally (dotted frame) and where it is now
		int nx = (int) (x + w * 0.04f), ny = (int) (y + h - size * 0.82f);
		int drop = (int) (offset / 0.5f * size * 0.55f);
		if (drop > 2) for (int i = 0; i < (int) size; i += 4) {
			g.fill(nx + i, ny, nx + i + 2, ny + 1, 0x90FFFFFF);
			g.fill(nx, ny + i, nx + 1, ny + i + 2, 0x90FFFFFF);
		}
		g.nextStratum(); // the shield over the picture
		g.pose().pushMatrix();
		g.pose().translate(nx, ny + drop + bob);
		g.pose().scale(size / 16f, size / 16f);
		g.item(SHIELD, 0, 0);
		g.pose().popMatrix();
	}

	// ------------------------------------------------------------------ totem pop

	/** The totem flying in front of a little "screen", at the chosen size, with the green and yellow pop particles. */
	static void totem(GuiGraphicsExtractor g, int x, int y, int w, int h, float scale, float t) {
		boolean ready = items();
		backdrop(g, x, y, w, h, 0xFF1F1A30, 0xFF3A2F55);
		float cycle = t % 2.2f;
		float p = cycle / 2.0f;
		float cx = x + w / 2f, cy = y + h / 2f;
		// particles: burst out at the start, slowly falling and fading
		if (p <= 1) {
			for (int i = 0; i < 46; i++) {
				double a = i * 2.399963, sp = 0.4 + 0.6 * ((i * 37) % 11) / 10.0;
				float d = (float) (sp * Math.min(1, p * 2.2) * Math.min(w, h) * 0.55);
				float px = cx + (float) Math.cos(a) * d * 1.3f, py = cy + (float) Math.sin(a) * d * 0.8f + p * p * 14;
				int rgb = i % 3 == 0 ? 0xF2E15C : i % 3 == 1 ? 0x7BD33F : 0xC8F26B;
				glowDot(g, px, py, rgb, Math.max(0, 1 - p * 1.1f), 1);
			}
		}
		if (p > 1 || !ready) return; // short pause between two pops
		// roughly Minecraft's curve: comes close fast, turns, flies back
		float k = 10.25f * p * p * p * p * p - 24.95f * p * p * p * p + 25.5f * p * p * p - 13.8f * p * p + 4.0f * p;
		float near = (float) Math.sin(k * Math.PI);
		float size = Math.max(2, (h * 0.75f) * near * scale * 0.8f);
		softLight(g, cx, cy, size * 0.75f, 0xF2E15C, 0.5f * near);
		g.nextStratum(); // the totem must be drawn over the background and its light
		float spin = (float) Math.cos(Math.abs(Math.sin(k * Math.PI)) * 15.7);
		if (Math.abs(spin) < 0.15f) spin = Math.copySign(0.15f, spin);
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(size / 16f * Math.abs(spin), size / 16f); // never mirrored: a flipped item is not drawn
		g.item(TOTEM, -8, -8);
		g.pose().popMatrix();
	}

	// ------------------------------------------------------------------ hit effects

	private static float cx, gy, unit;

	private static float sx(double X, double Z) {
		return cx + (float) X * unit;
	}

	private static float sy(double Y, double Z) {
		return gy - (float) Y * unit + (float) Z * unit * 0.35f;
	}

	/** Particle at (X, Y, Z) in blocks around the feet; further back = darker. */
	private static void p3(GuiGraphicsExtractor g, double X, double Y, double Z, int rgb, float alpha, float size) {
		glowDot(g, sx(X, Z), sy(Y, Z), Z < 0 ? HitEffects.dark(rgb, 0.3) : rgb, Z < 0 ? alpha * 0.75f : alpha, size);
	}

	/** Streak along a ray: head at k (0..1) of the way from A to B, tail a bit behind. */
	private static void ray(GuiGraphicsExtractor g, double ax, double ay, double az, double bx, double by, double bz, float k, int rgb, float alpha) {
		float tail = Math.max(0, k - 0.22f);
		float x0 = sx(ax + (bx - ax) * tail, az + (bz - az) * tail), y0 = sy(ay + (by - ay) * tail, az + (bz - az) * tail);
		float x1 = sx(ax + (bx - ax) * k, az + (bz - az) * k), y1 = sy(ay + (by - ay) * k, az + (bz - az) * k);
		streak(g, x0, y0, x1, y1, az + (bz - az) * k < 0 ? HitEffects.dark(rgb, 0.3) : rgb, alpha);
		glowDot(g, x1, y1, rgb, alpha * 0.9f, 1);
	}

	private static float ease(float p) {
		p = Math.max(0, Math.min(1, p));
		return 1 - (1 - p) * (1 - p) * (1 - p);
	}

	/** The effect seen from a little above, looping. */
	static void effect(GuiGraphicsExtractor g, int x, int y, int w, int h, PackMixerConfig.HitFx fx, float t) {
		backdrop(g, x, y, w, h, 0xFF15121F, 0xFF2B2440);
		cx = x + w / 2f;
		gy = y + h - 12;
		// fits the whole effect into the box (the tallest ones, like Lightning, reach ~4.5 blocks up)
		unit = Math.min(w / 8.5f * (float) Math.max(0.5, Math.min(1.4, fx.size)), (h - 16) / 4.8f);
		float speed = (float) fx.speed;
		float p = (t * speed % 1.3f); // 0..1 effect, then a short pause
		int n = (int) Math.round(30 * fx.density);
		int base = HitEffects.color(fx, 0);
		// floor: soft disc with a light grid feel
		ellipse(g, cx, gy, unit * 3.6f, unit * 1.25f, 0x22FFFFFF);
		ellipse(g, cx, gy, unit * 2.2f, unit * 0.78f, 0x14FFFFFF);
		// the "player"
		ellipse(g, cx, gy + 1, 6, 2, 0x50000000);
		g.fill((int) cx - 2, (int) gy - 8, (int) cx, (int) gy, 0xFF3E5B8C);
		g.fill((int) cx, (int) gy - 8, (int) cx + 2, (int) gy, 0xFF34507D);
		g.fill((int) cx - 3, (int) gy - 15, (int) cx + 3, (int) gy - 8, 0xFF3FA7A2);
		g.fill((int) cx - 5, (int) gy - 15, (int) cx - 3, (int) gy - 9, 0xFFC9A27E);
		g.fill((int) cx + 3, (int) gy - 15, (int) cx + 5, (int) gy - 9, 0xFFB8936F);
		g.fill((int) cx - 3, (int) gy - 21, (int) cx + 3, (int) gy - 15, 0xFFC9A27E);
		g.fill((int) cx - 3, (int) gy - 21, (int) cx + 3, (int) gy - 19, 0xFF4A3426);
		if (p > 1) return;
		float fade = Math.min(1, (1 - p) * 2.8f);
		// flash at the very start
		if (p < 0.18f && !"PILLAR".equals(fx.type) && !"VORTEX".equals(fx.type) && !"HALO".equals(fx.type)) {
			float f = 1 - p / 0.18f;
			softLight(g, cx, sy("SHOCKWAVE".equals(fx.type) || "NOVA".equals(fx.type) ? 0.4 : 1.0, 0), unit * (0.8f + 1.2f * (1 - f)),
					HitEffects.light(base, 0.6), f);
		}
		switch (fx.type) {
			case "BURST" -> {
				float e = ease(p * 1.3f);
				for (int i = 0; i < n * 2; i++) {
					double u = i / (double) (n * 2), yy = 1 - 2 * u, r = Math.sqrt(1 - yy * yy), a = i * 2.399963;
					double len = 1.6 + 0.8 * ((i * 37) % 11) / 10.0;
					int c = HitEffects.color(fx, u);
					ray(g, 0, 1, 0, Math.cos(a) * r * len, 1 + yy * len, Math.sin(a) * r * len, e, i % 4 == 0 ? HitEffects.light(c, 0.5) : c, fade);
				}
				if (p > 0.35f) for (int i = 0; i < n / 2; i++) { // embers drifting up
					double a = i * 2.399963, r = 1.3 * Math.sqrt(((i * 53) % 17) / 16.0);
					p3(g, Math.cos(a) * r, 1 + (p - 0.35f) * 1.2 + Math.sin(i) * 0.6, Math.sin(a) * r, 0xFFFFFF, fade * 0.8f, 1);
				}
			}
			case "PILLAR" -> {
				float e = ease(p * 1.25f);
				groundRing(g, fx, 1.3, n, fade * 0.7f);
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2, hh = 2.6 + 1.6 * ((i * 37) % 11) / 10.0;
					int c = HitEffects.color(fx, u);
					ray(g, Math.cos(a) * 0.7, 0.05, Math.sin(a) * 0.7, Math.cos(a + 0.6) * 0.38, hh, Math.sin(a + 0.6) * 0.38, e,
							(i & 1) == 0 ? c : HitEffects.light(c, 0.45), fade);
				}
				for (int i = 0; i < 8; i++) { // beam
					float k = (p * 1.6f + i / 8f) % 1f;
					p3(g, 0, k * 3.6, 0, 0xFFFFFF, fade * (1 - k), 1);
				}
				if (p > 0.55f) crown(g, fx, 3.4, 0.9, n / 2, (p - 0.55f) / 0.45f, fade);
			}
			case "NOVA" -> {
				float e = ease(p * 1.3f);
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					int c = HitEffects.color(fx, u);
					ray(g, Math.cos(a) * 0.4, 0.2, Math.sin(a) * 0.4, Math.cos(a) * 2.3, 2.1, Math.sin(a) * 2.3, e, c, fade);
					if ((i & 1) == 0)
						ray(g, Math.cos(a) * 0.4, 0.2, Math.sin(a) * 0.4, Math.cos(a + 0.2) * 1.4, 2.7, Math.sin(a + 0.2) * 1.4, ease(p * 1.1f), HitEffects.light(c, 0.55), fade);
				}
				if (p > 0.15f) groundWave(g, fx, 2.2 * ease((p - 0.15f) * 1.4f), n, fade);
			}
			case "VORTEX" -> {
				groundRing(g, fx, 1.6, n, fade * 0.7f);
				float built = Math.min(1, p * 1.5f);
				int pts = 42;
				for (int s = 0; s < 3; s++) {
					for (int k = 0; k < pts; k++) {
						double hgt = k / (double) pts;
						if (hgt > built) break;
						double a = hgt * Math.PI * 4 + s * Math.PI * 2 / 3 + p * 2.5;
						double r = 1.1 - 0.6 * hgt;
						int c = HitEffects.color(fx, (hgt + s / 3.0) % 1);
						float head = (float) Math.max(0, 1 - (built - hgt) * 3);
						p3(g, Math.cos(a) * r, 0.1 + hgt * 3.0, Math.sin(a) * r, head > 0.6f ? HitEffects.light(c, 0.6) : c, fade * (0.45f + 0.55f * head), 1);
					}
				}
				if (p > 0.66f) crown(g, fx, 3.1, 0.6, n / 2, (p - 0.66f) / 0.34f, fade);
			}
			case "HALO" -> {
				float e = ease(p * 2.0f);
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					int c = HitEffects.color(fx, u);
					if (p < 0.55f)
						ray(g, Math.cos(a) * 1.8, 0.1, Math.sin(a) * 1.8, Math.cos(a) * 0.7, 2.4, Math.sin(a) * 0.7, e, c, 1);
				}
				if (p > 0.45f) {
					float q = (p - 0.45f) / 0.55f;
					softLight(g, cx, sy(2.4, 0), unit * 1.1f, HitEffects.light(base, 0.5), (1 - q) * 0.8f);
					for (int i = 0; i < n * 2; i++) {
						double u = i / (double) (n * 2), a = u * Math.PI * 2;
						double r = 0.7 + 0.15 * ease(q);
						p3(g, Math.cos(a) * r, 2.4, Math.sin(a) * r, i % 3 == 0 ? HitEffects.light(HitEffects.color(fx, u), 0.6) : HitEffects.color(fx, u), fade, 1);
					}
					for (int i = 0; i < n / 2; i++) { // sparks falling
						double a = i * 2.399963, r = 0.3 + 0.6 * ((i * 37) % 11) / 10.0;
						p3(g, Math.cos(a) * r, 2.4 - q * 2.2 * (0.6 + 0.4 * ((i * 13) % 7) / 6.0), Math.sin(a) * r, 0xFFFFFF, fade, 1);
					}
					groundWave(g, fx, 2.0 * ease(q * 1.3f), n, fade);
				}
			}
			case "PORTAL" -> { // turning magic circle on the ground, light rising
				float e = ease(p * 1.6f), rot = p * 5f;
				glowRing(g, fx, 1.6 * e, fade);
				glowRing(g, fx, 1.35 * e, fade * 0.8f);
				for (int k = 0; k < 2; k++) // two triangles = a star
					for (int i = 0; i < 3; i++) {
						double a0 = rot + k * Math.PI / 3 + i * Math.PI * 2 / 3, a1 = a0 + Math.PI * 2 / 3;
						for (int j = 0; j <= 14; j++) {
							double q = j / 14.0, ax = Math.cos(a0) * (1 - q) + Math.cos(a1) * q, az = Math.sin(a0) * (1 - q) + Math.sin(a1) * q;
							p3(g, ax * 1.25 * e, 0.06, az * 1.25 * e, HitEffects.light(base, 0.4), fade * 0.8f, 1);
						}
					}
				if (p > 0.3f) for (int i = 0; i < n / 2; i++) {
					double a = i * 2.399963, r = 1.3 * Math.sqrt(((i * 53) % 17) / 16.0);
					p3(g, Math.cos(a) * r, (p - 0.3f) * 3.5 * (0.6 + 0.4 * ((i * 13) % 7) / 6.0), Math.sin(a) * r, 0xFFFFFF, fade, 1);
				}
			}
			case "LIGHTNING" -> { // a bolt strikes down
				boolean on = ((int) (p * 30)) % 3 != 1;
				if (p < 0.35f && on) {
					java.util.Random r = new java.util.Random(7);
					double bx = 0, by = 4.2;
					while (by > 0.1) {
						double nx = bx + (r.nextDouble() - 0.5) * 0.5, ny = by - 0.25;
						ray(g, bx, by, 0, nx, ny, 0, 1f, HitEffects.light(base, 0.7), 1);
						bx = nx;
						by = ny;
					}
					softLight(g, cx, sy(1.0, 0), unit * 1.6f, HitEffects.light(base, 0.8), (0.35f - p) * 2.5f);
				}
				glowRing(g, fx, 2.0 * ease(p * 1.4f), fade);
				if (p > 0.1f) for (int i = 0; i < n / 2; i++) {
					double a = i * 2.399963, q = (p - 0.1f) * 1.4;
					p3(g, Math.cos(a) * q * 1.8, 0.2 + q * (1.6 - q * 1.6), Math.sin(a) * q * 1.8, 0xFFFFFF, fade, 1);
				}
			}
			case "SOULS" -> { // ghost lights spiral upwards
				for (int i = 0; i < Math.max(5, n / 4); i++) {
					float q = Math.max(0, p * 1.2f - ((i * 37) % 10) / 30f);
					double a = i * 2.399963 + q * 4, r = 0.35 + q * 0.4;
					double hx = Math.cos(a) * r, hz = Math.sin(a) * r, hy = 0.6 + q * 3.0;
					ray(g, Math.cos(a - 0.6) * r, hy - 0.5, Math.sin(a - 0.6) * r, hx, hy, hz, 1f, i % 3 == 0 ? HitEffects.light(base, 0.5) : HitEffects.color(fx, i / 8.0), fade);
					softLight(g, sx(hx, hz), sy(hy, hz), unit * 0.3f, HitEffects.light(base, 0.6), fade * 0.6f);
				}
			}
			case "SHATTER" -> { // crystal shards fly out and fall
				if (p < 0.25f) softLight(g, cx, sy(1.0, 0), unit * 1.2f, HitEffects.light(base, 0.7), (0.25f - p) * 4);
				for (int i = 0; i < n / 2; i++) {
					double u = (i + 0.5) / (n / 2.0), yy = 0.2 + 0.8 * (1 - u), r = Math.sqrt(1 - yy * yy), a = i * 2.399963;
					double v = 2.0 + ((i * 37) % 11) / 10.0, q = p;
					double X = Math.cos(a) * r * v * q, Z = Math.sin(a) * r * v * q, Y = 1.0 + yy * v * q - 3.5 * q * q;
					if (Y < 0.05) Y = 0.05;
					double tx = X + Math.cos(a + p * 9) * 0.12, ty = Y + Math.sin(a + p * 9) * 0.12;
					ray(g, X, Y, Z, tx, ty, Z, 1f, i % 3 == 0 ? HitEffects.light(base, 0.5) : HitEffects.color(fx, u), fade);
				}
			}
			case "GALAXY" -> { // spinning spiral on the ground
				float e = ease(p * 1.5f), rot = p * 7f;
				softLight(g, cx, gy, unit * 0.7f * e, HitEffects.light(base, 0.6), fade * 0.7f);
				for (int arm = 0; arm < 2; arm++)
					for (int i = 0; i < 40; i++) {
						double q = i / 40.0, r = (0.1 + q * 2.2) * e, a = rot + arm * Math.PI + q * 4.5;
						p3(g, Math.cos(a) * r, 0.06, Math.sin(a) * r, q < 0.3 ? HitEffects.light(base, 0.6) : HitEffects.color(fx, q), fade * (float) (1 - q * 0.6), 1);
					}
			}
			case "SUPERNOVA" -> { // a star bursts: rays, flash, rings
				float e = ease(p * 1.4f);
				if (p < 0.3f) softLight(g, cx, sy(1.0, 0), unit * (1 + 2 * p), HitEffects.light(base, 0.85), (0.3f - p) * 3.3f);
				for (int i = 0; i < 16; i++) {
					double a = i * Math.PI / 8 + p * 0.8, len = (1.2 + ((i * 37) % 11) / 12.0) * e;
					float x0 = sx(0, 0), y0 = sy(1.0, 0);
					streak(g, x0, y0, x0 + (float) (Math.cos(a) * len * unit), y0 + (float) (Math.sin(a) * len * unit), i % 2 == 0 ? HitEffects.light(base, 0.6) : base, fade);
				}
				if (p > 0.12f) glowRing(g, fx, 2.6 * ease((p - 0.12f) * 1.5f), fade);
			}
			default -> { // SHOCKWAVE: two glowing rings on the ground, like in game
				float a1 = 1 - p * p;
				if (p < 0.4f) softLight(g, cx, gy, unit * (0.8f + 1.2f * p), HitEffects.light(base, 0.55), (0.4f - p) * 1.4f);
				glowRing(g, fx, (1.25 + 0.5 * ease(p)) * 0.82, a1);
				if (p > 0.1f) {
					float q = (p - 0.1f) / 0.9f;
					glowRing(g, fx, (0.55 + 0.9 * ease(q)) * 0.82, 1 - q * q);
				}
			}
		}
	}

	/** A smooth glowing ring lying on the ground: soft wide light, then a thin bright line. */
	private static void glowRing(GuiGraphicsExtractor g, PackMixerConfig.HitFx fx, double r, float alpha) {
		if (alpha <= 0.02f || r < 0.05) return;
		int m = Math.max(40, (int) (r * unit * 7));
		for (int pass = 0; pass < 2; pass++)
			for (int i = 0; i < m; i++) {
				double u = i / (double) m, a = u * Math.PI * 2;
				int c = HitEffects.color(fx, u);
				float px = sx(Math.cos(a) * r, Math.sin(a) * r), py = sy(0.05, Math.sin(a) * r);
				float depth = Math.sin(a) < 0 ? 0.75f : 1f;
				int ix = Math.round(px), iy = Math.round(py);
				if (pass == 0) { // glow
					int ga = (int) (alpha * depth * 0x22);
					g.fill(ix - 2, iy - 2, ix + 2, iy + 2, ga << 24 | c);
				} else { // bright line
					g.fill(ix, iy, ix + 1, iy + 1, (int) (alpha * depth * 0xF0) << 24 | (fx.rainbow ? HitEffects.light(c, 0.55) : HitEffects.second(fx)));
				}
			}
	}

	/** A ring on the ground at radius r, with a bright edge. */
	private static void groundWave(GuiGraphicsExtractor g, PackMixerConfig.HitFx fx, double r, int n, float alpha) {
		if (r < 0.05) return;
		int m = Math.max(12, (int) (n * Math.max(0.6, r / 2.5)));
		for (int i = 0; i < m; i++) {
			double u = i / (double) m, a = u * Math.PI * 2;
			int c = HitEffects.color(fx, u);
			p3(g, Math.cos(a) * r, 0.08, Math.sin(a) * r, i % 3 == 0 ? HitEffects.light(c, 0.55) : c, alpha, 1);
			// faint inner trail
			p3(g, Math.cos(a) * r * 0.82, 0.08, Math.sin(a) * r * 0.82, c, alpha * 0.35f, 1);
		}
	}

	private static void groundRing(GuiGraphicsExtractor g, PackMixerConfig.HitFx fx, double r, int n, float alpha) {
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2;
			p3(g, Math.cos(a) * r, 0.08, Math.sin(a) * r, HitEffects.dark(HitEffects.color(fx, u), 0.2), alpha, 1);
		}
	}

	private static void crown(GuiGraphicsExtractor g, PackMixerConfig.HitFx fx, double y, double r, int n, float q, float alpha) {
		float e = ease(q * 1.4f);
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2, up = 0.3 + 0.5 * ((i * 37) % 11) / 10.0;
			int c = HitEffects.color(fx, u);
			ray(g, 0, y, 0, Math.cos(a) * r * 1.6, y + up * r, Math.sin(a) * r * 1.6, e, (i & 1) == 0 ? HitEffects.light(c, 0.5) : c, alpha);
		}
	}
}
