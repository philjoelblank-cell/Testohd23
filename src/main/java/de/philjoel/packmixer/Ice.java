package de.philjoel.packmixer;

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

	private Ice() {
	}

	private static int hash(int i, int seed) {
		int h = i * 374761393 + seed * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		return h ^ (h >>> 16);
	}

	/**
	 * Icicles along a top edge: a snow line, then drips of different lengths in little groups (pixel look),
	 * white at the top fading into the glass.
	 */
	static void icicles(GuiGraphicsExtractor g, int x0, int x1, int y, int maxLen, int seed, float alpha) {
		if (x1 - x0 < 4) return;
		int capA = (int) (alpha * 0xE8);
		g.fill(x0, y, x1, y + 2, capA << 24 | 0xF4F8FF);
		g.fill(x0, y + 2, x1, y + 3, (int) (alpha * 0x70) << 24 | 0xDCE8FA);
		int step = 2;
		for (int x = x0; x < x1; x += step) {
			int i = (x - x0) / step;
			int h = Math.floorMod(hash(i / 3, seed), 100); // groups of 3 columns share a base length
			int k = Math.floorMod(hash(i, seed + 7), 100);
			int len;
			if (h < 30) len = 1 + k % 2;
			else if (h < 70) len = 2 + (maxLen * (k % 50)) / 120;
			else len = Math.max(2, maxLen * (50 + k % 50) / 100);
			// pointed tips: the middle column of a group is the longest
			if (i % 3 != 1) len = Math.max(1, len * 2 / 3);
			// one gradient per icicle instead of one rectangle per pixel row (much less to draw, same look)
			int top = Math.min(255, (int) (alpha * 0xE8)) << 24 | 0xF4F8FF;
			int tip = Math.min(255, (int) (alpha * (0x40 + 0xA8 / (float) Math.max(1, len)))) << 24 | 0xD6E6F8;
			if (len == 1) g.fill(x, y + 3, Math.min(x1, x + step), y + 4, top);
			else g.fillGradient(x, y + 3, Math.min(x1, x + step), y + 3 + len, top, tip);
		}
	}

	/** Frame with round (cut) corners. */
	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color, int thick) {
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
		body(g, x0, y0, x1, y1, 0xA0303A58, 0xB0232A42);
		// a soft light from the top
		g.fillGradient(x0 + 2, y0 + 2, x1 - 2, y0 + 40, 0x30C8DCFF, 0x00C8DCFF);
		icicles(g, x0 + 3, x1 - 3, y0 + 2, icicleLen, 11, 0.95f);
		frame(g, x0, y0, x1, y1, FRAME, 2);
		frame(g, x0 + 2, y0 + 2, x1 - 2, y1 - 2, 0x40FFFFFF, 1);
	}

	/** A card / box inside the window. */
	static void card(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float hover, int seed) {
		Ui.glow(g, x0, y0, x1 - x0, y1 - y0, 0xA9D2F2, hover);
		body(g, x0, y0, x1, y1, Ui.mix(0x7A141A2C, 0x8A1E2740, hover), Ui.mix(0x8A0E121F, 0x9A151B2E, hover));
		icicles(g, x0 + 2, x1 - 2, y0 + 1, Math.min(10, Math.max(4, (y1 - y0) / 6)), seed, 0.85f);
		frame(g, x0, y0, x1, y1, Ui.mix(FRAME_DIM, FRAME, 0.55f + 0.45f * hover), 1);
	}

	/** Dark pill button with small icicles (the Back / Reset / option buttons). */
	static void pill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float hover, boolean active, int seed) {
		Ui.glow(g, x0, y0, x1 - x0, y1 - y0, 0xA9D2F2, hover * 0.8f);
		body(g, x0, y0, x1, y1, Ui.mix(0x9A10141F, 0xB01C2436, hover), Ui.mix(0xA80B0E18, 0xB8141A28, hover));
		if (y1 - y0 >= 9) icicles(g, x0 + 2, x1 - 2, y0 + 1, 2, seed, active ? 0.55f : 0.3f);
		frame(g, x0, y0, x1, y1, active ? Ui.mix(FRAME_DIM, FRAME, 0.4f + 0.6f * hover) : 0xFF4A5468, 1);
	}

	/** Small switch at the right end of an option pill. */
	static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, String key) {
		// green = on, red = off (easy to see at a glance)
		float t = Ui.anim("ice" + key, on, 8f);
		int track = Ui.mix(0xFFD8434A, 0xFF35C15A, t);
		g.fill(x, y, x + 12, y + 8, track);
		frame(g, x, y, x + 12, y + 8, Ui.mix(0xFFFF9AA0, 0xFFA8F5B8, t), 1);
		int k = x + 1 + Math.round(5 * t);
		g.fill(k, y + 1, k + 6, y + 7, 0xFFF4F8FF);
	}

}
