package de.testo.packmixer;

/** Logical panel coordinates and the corresponding on-screen hit box. */
record InvSeeLayout(int x, int y, int width, int height, int shown, float scale, boolean compact) {
	static final double MIN = 0.5, MAX = 2.0;
	static final int EDGE = 4, GAP = 6;

	static double limit(double scale) {
		return Double.isFinite(scale) ? Math.clamp(scale, MIN, MAX) : 1;
	}

	int pixelsWide() { return (int)Math.ceil(width * scale); }
	int pixelsHigh() { return (int)Math.ceil(height * scale); }

	boolean header(double mx, double my) {
		return mx >= x && mx < x + pixelsWide() && my >= y && my < y + 19 * scale;
	}

	static double relative(int pixel, int screen, int length) {
		return Math.clamp((pixel - EDGE) / (double)Math.max(1, screen - 2 * EDGE - length), 0, 1);
	}

	static InvSeeLayout fit(int sw, int sh, int left, int top, int right, int bottom, int fullWidth,
			int countWidth, int titleWidth, int rows, double requested, double posX, double posY) {
		int before = left - GAP - EDGE, after = sw - right - GAP - EDGE;
		int available = Math.max(before, after);
		if (sh < 40 || rows < 1) return null;
		// With the recipe book open there may only be a few pixels on either side.
		// Use a horizontal strip above or below the book instead of obscuring it.
		if (available < 36) {
			int above = top - GAP - EDGE, below = sh - bottom - GAP - EDGE;
			int space = Math.max(above, below);
			if (space < 20) return null;
			float factor = (float)Math.min(limit(requested), Math.min(space / 43.0, (sw - 8.0) / fullWidth));
			if (43 * factor > space || fullWidth * factor > sw - 8) factor = Math.nextDown(factor);
			int shown = Math.min(rows, Math.max(1, (int)((space / (double)factor - 26) / 17)));
			int height = 26 + 17 * shown;
			int span = sw - 8 - (int)Math.ceil(fullWidth * factor);
			int x = EDGE + (int)Math.round(span * (posX < 0 ? 0.5 : Math.clamp(posX, 0, 1)));
			int y = above >= below && (posY < 0.5 || below < height * factor) ? EDGE : sh - EDGE - (int)Math.ceil(height * factor);
			return new InvSeeLayout(x, y, fullWidth, height, shown, factor, false);
		}
		// Prefer a complete label, then abbreviate, then use an icon with its count.
		// Fit the requested scale locally. Never overwrite the user's preference on a smaller screen.
		int minWidth = Math.max(Math.max(50, countWidth + 34), titleWidth + 16);
		float scale = (float)Math.min(limit(requested), Math.min(available / (double)minWidth, (sh - 8) / 43.0));
		if (Math.ceil(minWidth * scale) > available || Math.ceil(43 * scale) > sh - 8) scale = Math.nextDown(scale);
		int budget = Math.max(minWidth, (int)Math.floor(available / (double)scale));
		boolean compact = budget < fullWidth && budget < minWidth + 65;
		int width = Math.min(budget, compact ? minWidth : fullWidth);
		int shown = Math.min(rows, Math.max(1, (int)(((sh - 8) / (double)scale - 26) / 17)));
		int height = 26 + 17 * shown;
		int w = (int)Math.ceil(width * scale), h = (int)Math.ceil(height * scale);
		int maxX = sw - w - EDGE, maxY = sh - h - EDGE;
		int x = posX < 0 ? left - GAP - w : EDGE + (int)Math.round((maxX - EDGE) * posX);
		int y = posY < 0 ? top : EDGE + (int)Math.round((maxY - EDGE) * posY);
		x = Math.clamp(x, EDGE, maxX);
		y = Math.clamp(y, EDGE, maxY);
		// Keep slots usable after changing GUI scale, switching menus or opening the recipe book.
		if (y < bottom + GAP && y + h > top - GAP && x < right + GAP && x + w > left - GAP) {
			boolean useLeft = before >= w && (after < w || x + w / 2 <= (left + right) / 2);
			x = useLeft ? left - GAP - w : right + GAP;
		}
		return new InvSeeLayout(x, y, width, height, shown, scale, compact);
	}
}
