package de.testo.packmixer.phone.ui;

/**
 * Smooth shapes as small pictures, made at the size of the real screen pixels: the renderer puts them on the
 * corners of rounded rectangles, circles and lights, so edges look smooth instead of like stairs. Each pixel is
 * covered as much as the shape covers it (16 samples per pixel).
 */
public final class ShapeArt {
    private static final int SAMPLES = 4;

    /** A disc of radius r (picture 2r x 2r). */
    public static Photo disc(String key, int r, int argb) {
        int s = r * 2;
        int[] px = new int[s * s];
        int a = argb >>> 24, rgb = argb & 0xFFFFFF;
        for (int y = 0; y < s; y++)
            for (int x = 0; x < s; x++) {
                float cov = cover(x, y, r);
                px[y * s + x] = (Math.round(a * cov) << 24) | rgb;
            }
        return new Photo(key, s, s, px);
    }

    /** The outside of a disc of radius r (corner pieces that round off what lies underneath). */
    public static Photo mask(String key, int r, int argb) {
        int s = r * 2;
        int[] px = new int[s * s];
        int a = argb >>> 24, rgb = argb & 0xFFFFFF;
        for (int y = 0; y < s; y++)
            for (int x = 0; x < s; x++) {
                float cov = 1 - cover(x, y, r);
                px[y * s + x] = (Math.round(a * cov) << 24) | rgb;
            }
        return new Photo(key, s, s, px);
    }

    /** A soft light: full colour in the middle, gently fading to nothing at radius r. */
    public static Photo glow(String key, int r, int argb) {
        int s = r * 2;
        int[] px = new int[s * s];
        int a = argb >>> 24, rgb = argb & 0xFFFFFF;
        for (int y = 0; y < s; y++)
            for (int x = 0; x < s; x++) {
                double dx = x + .5 - r, dy = y + .5 - r;
                double t = Math.min(1, Math.sqrt(dx * dx + dy * dy) / r);
                double f = (1 - t) * (1 - t) * (1 + 2 * t); // smooth fall-off, flat in the middle
                f = f * f;
                px[y * s + x] = ((int) Math.round(a * f) << 24) | rgb;
            }
        return new Photo(key, s, s, px);
    }

    /** A rounded rectangle (w x h, corner radius r) with a vertical gradient and a fine light edge on top. */
    public static Photo roundGradient(String key, int w, int h, int r, int top, int bottom) {
        int[] px = new int[w * h];
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        for (int y = 0; y < h; y++) {
            int c = Draw.lerp(top, bottom, h <= 1 ? 0 : y / (float) (h - 1));
            int a = c >>> 24, rgb = c & 0xFFFFFF;
            for (int x = 0; x < w; x++) {
                float cov = 1;
                boolean left = x < r, right = !left && x >= w - r, up = y < r, down = !up && y >= h - r;
                if ((left || right) && (up || down)) {
                    // inside a corner square: coverage of the corner's circle
                    cov = cover(left ? x : x - (w - 2 * r), up ? y : y - (h - 2 * r), r);
                }
                px[y * w + x] = (Math.round(a * cov) << 24) | rgb;
            }
        }
        return new Photo(key, w, h, px);
    }

    /** How much of pixel (x, y) lies in the circle of radius r around (r, r). */
    private static float cover(int x, int y, int r) {
        int in = 0;
        double rr = (double) r * r;
        for (int sy = 0; sy < SAMPLES; sy++)
            for (int sx = 0; sx < SAMPLES; sx++) {
                double px = x + (sx + .5) / SAMPLES - r, py = y + (sy + .5) / SAMPLES - r;
                if (px * px + py * py <= rr) in++;
            }
        return in / (float) (SAMPLES * SAMPLES);
    }

    private ShapeArt() {
    }
}
