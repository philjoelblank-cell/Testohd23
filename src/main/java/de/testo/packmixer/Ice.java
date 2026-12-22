package de.testo.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The frosty "Mods" look: see-through blue-grey glass, a light blue frame with round corners and white icicles
 * hanging from the top edge of the window, the cards and the buttons.
 */
final class Ice {
	/** True while the Mods screen draws: the shared buttons then use the icy look. */
	static boolean on;

	static final int FRAME = 0xFFA9D2F2;
	static final int FRAME_DIM = 0xFF6F98BE;
	static final int SNOW = 0xFFF4F8FF;

	/** Only the trailers of older versions still show the icy look they were made with. */
	private static boolean classic() {
		return net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof TrailerScreen;
	}

	private Ice() {
	}

	private static int hash(int i, int seed) {
		int h = i * 374761393 + seed * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		return h ^ (h >>> 16);
	}

	/**
	 * Icicles along a top edge: a snow line, then drips of different lengths in little groups (pixel look),
	 * white at the top fading into the glass. Drawn from a ready-made picture (one draw instead of hundreds of
	 * little rectangles, so menus with many cards stay fast).
	 */
	static void icicles(GuiGraphicsExtractor g, int x0, int x1, int y, int maxLen, int seed, float alpha) {
		if (x1 - x0 < 4 || alpha <= 0.01f) return;
		int len = Math.max(1, Math.min(24, maxLen)), h = len + 3;
		net.minecraft.resources.Identifier tex = icicleTexture(len);
		int col = Math.min(255, (int) (alpha * 255)) << 24 | 0xFFFFFF;
		for (int x = x0; x < x1; x += ICICLE_W) { // very wide windows: in pieces
			int w = Math.min(ICICLE_W, x1 - x);
			int u = Math.floorMod(seed * 97 + x * 13, ICICLE_W - w + 1) & ~1; // even, so the groups stay intact
			g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex, x, y, (float) u, 0f, w, h, w, h, ICICLE_W, h, col);
		}
	}

	private static final int ICICLE_W = 512;
	private static final java.util.Map<Integer, net.minecraft.resources.Identifier> ICICLE_TEX = new java.util.HashMap<>();

	/** The icicle picture for one maximum length (made once). */
	private static net.minecraft.resources.Identifier icicleTexture(int maxLen) {
		return ICICLE_TEX.computeIfAbsent(maxLen, len -> {
			int h = len + 3;
			com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(ICICLE_W, h, true);
			for (int yy = 0; yy < h; yy++) for (int xx = 0; xx < ICICLE_W; xx++) img.setPixel(xx, yy, 0);
			for (int xx = 0; xx < ICICLE_W; xx++) {
				img.setPixel(xx, 0, 0xE8F4F8FF);
				img.setPixel(xx, 1, 0xE8F4F8FF);
				img.setPixel(xx, 2, 0x70DCE8FA);
			}
			int step = 2, seed = 11;
			for (int x = 0; x < ICICLE_W; x += step) {
				int i = x / step;
				int hh = Math.floorMod(hash(i / 3, seed), 100); // groups of 3 columns share a base length
				int k = Math.floorMod(hash(i, seed + 7), 100);
				int l;
				if (hh < 30) l = 1 + k % 2;
				else if (hh < 70) l = 2 + (len * (k % 50)) / 120;
				else l = Math.max(2, len * (50 + k % 50) / 100);
				if (i % 3 != 1) l = Math.max(1, l * 2 / 3); // pointed tips: the middle column of a group is the longest
				l = Math.min(l, len);
				for (int d = 0; d < l; d++) {
					float f = 1 - d / (float) Math.max(1, l);
					int a = Math.min(255, (int) (0x40 + 0xA8 * f));
					int c = d < 2 ? 0xF4F8FF : 0xD6E6F8;
					for (int sx = 0; sx < step && x + sx < ICICLE_W; sx++) img.setPixel(x + sx, 3 + d, a << 24 | c);
				}
			}
			net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ice/icicles_" + len);
			net.minecraft.client.Minecraft.getInstance().getTextureManager().register(id,
					new net.minecraft.client.renderer.texture.DynamicTexture(() -> "testo icicles " + len, img));
			return id;
		});
	}

	/** Frame with round (cut) corners. */
	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color, int thick) {
		if (!classic()) {
			UiKit.ring(g, x0, y0, x1 - x0, y1 - y0, 5, color);
			return;
		}
		for (int t = 0; t < thick; t++) {
			int a = x0 + t, b = y0 + t, c = x1 - t, d = y1 - t;
			g.fill(a + 2, b, c - 2, b + 1, color);
			g.fill(a + 2, d - 1, c - 2, d, color);
			g.fill(a, b + 2, a + 1, d - 2, color);
			g.fill(c - 1, b + 2, c, d - 2, color);
			g.fill(a + 1, b + 1, a + 2, b + 2, color);
			g.fill(c - 2, b + 1, c - 1, b + 2, color);
			g.fill(a + 1, d - 2, a + 2, d - 1, color);
			g.fill(c - 2, d - 2, c - 1, d - 1, color);
		}
	}

	/** Rounded filled area (corners left out). */
	static void body(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int top, int bottom) {
		g.fillGradient(x0 + 2, y0, x1 - 2, y1, top, bottom);
		g.fillGradient(x0, y0 + 2, x0 + 2, y1 - 2, top, bottom);
		g.fillGradient(x1 - 2, y0 + 2, x1, y1 - 2, top, bottom);
	}

	/** The big window: frosted glass, double frame, big icicles. */
	static void window(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		window(g, x0, y0, x1, y1, 16);
	}

	static void window(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int icicleLen) {
		if (!classic()) {
			UiKit.window(g, x0, y0, x1, y1);
			return;
		}
		body(g, x0, y0, x1, y1, 0xA0303A58, 0xB0232A42);
		// a soft light from the top
		g.fillGradient(x0 + 2, y0 + 2, x1 - 2, y0 + 40, 0x30C8DCFF, 0x00C8DCFF);
		icicles(g, x0 + 3, x1 - 3, y0 + 2, icicleLen, 11, 0.95f);
		frame(g, x0, y0, x1, y1, FRAME, 2);
		frame(g, x0 + 2, y0 + 2, x1 - 2, y1 - 2, 0x40FFFFFF, 1);
	}

	/** A card / box inside the window. */
	static void card(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float hover, int seed) {
		if (!classic()) {
			int w = x1 - x0, h = y1 - y0;
			UiKit.halo(g, x0, y0, w, h, UiKit.alpha(UiKit.accent(), 0.5f * hover));
			UiKit.round(g, x0, y0, w, h, 8, 0xC8161620);
			UiKit.plate(g, x0, y0, w, h, 8, UiKit.UP, UiKit.alpha(UiKit.accent(), 0.22f + 0.25f * hover));
			if (hover > 0) UiKit.ring(g, x0, y0, w, h, 8, UiKit.alpha(UiKit.accent2(), hover * 0.8f));
			UiKit.plate(g, x0, y0, w, h, 8, UiKit.RIM, 0x3CFFFFFF);
			return;
		}
		Ui.glow(g, x0, y0, x1 - x0, y1 - y0, 0xA9D2F2, hover);
		body(g, x0, y0, x1, y1, Ui.mix(0x7A141A2C, 0x8A1E2740, hover), Ui.mix(0x8A0E121F, 0x9A151B2E, hover));
		icicles(g, x0 + 2, x1 - 2, y0 + 1, Math.min(10, Math.max(4, (y1 - y0) / 6)), seed, 0.85f);
		frame(g, x0, y0, x1, y1, Ui.mix(FRAME_DIM, FRAME, 0.55f + 0.45f * hover), 1);
	}

	/** Dark pill button with small icicles (the Back / Reset / option buttons). */
	static void pill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float hover, boolean active, int seed) {
		if (!classic()) {
			int w = x1 - x0, h = y1 - y0;
			UiKit.round(g, x0, y0, w, h, 5, active ? Ui.mix(0xC0262633, 0xF03A3A52, hover) : 0x80202029);
			if (hover > 0) UiKit.ring(g, x0, y0, w, h, 5, UiKit.alpha(UiKit.accent2(), hover * 0.7f));
			else UiKit.plate(g, x0, y0, w, h, 5, UiKit.RIM, 0x34FFFFFF);
			return;
		}
		Ui.glow(g, x0, y0, x1 - x0, y1 - y0, 0xA9D2F2, hover * 0.8f);
		body(g, x0, y0, x1, y1, Ui.mix(0x9A10141F, 0xB01C2436, hover), Ui.mix(0xA80B0E18, 0xB8141A28, hover));
		if (y1 - y0 >= 9) icicles(g, x0 + 2, x1 - 2, y0 + 1, 2, seed, active ? 0.55f : 0.3f);
		frame(g, x0, y0, x1, y1, active ? Ui.mix(FRAME_DIM, FRAME, 0.4f + 0.6f * hover) : 0xFF4A5468, 1);
	}

	/** Small switch at the right end of an option pill. */
	static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, String key) {
		if (!classic()) {
			float k = Ui.anim("ice" + key, on, 8f);
			UiKit.round(g, x - 2, y - 1, 16, 9, 4, Ui.mix(0xFF3A3A4C, UiKit.accent(), k));
			g.pose().pushMatrix();
			g.pose().translate(UiKit.snap(7 * k), 0);
			UiKit.round(g, x, y + 1, 5, 5, 2, Ui.mix(0xFFC4C4D0, UiKit.onAccent(), k));
			g.pose().popMatrix();
			return;
		}
		// green = on, red = off (easy to see at a glance)
		float t = Ui.anim("ice" + key, on, 8f);
		int track = Ui.mix(0xFFD8434A, 0xFF35C15A, t);
		g.fill(x, y, x + 12, y + 8, track);
		frame(g, x, y, x + 12, y + 8, Ui.mix(0xFFFF9AA0, 0xFFA8F5B8, t), 1);
		int k = x + 1 + Math.round(5 * t);
		g.fill(k, y + 1, k + 6, y + 7, 0xFFF4F8FF);
	}

}
