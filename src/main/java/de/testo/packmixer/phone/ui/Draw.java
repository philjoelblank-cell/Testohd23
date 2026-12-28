package de.testo.packmixer.phone.ui;

import java.util.ArrayList;
import java.util.List;

/** Shapes and text helpers built from plain fills, so they look identical on every version. */
public final class Draw {
    private Draw() {}

    // dark, with violet (the look of Testo Styles); BLUE is the accent colour
    public static final int BLUE = 0xFF8B6CFF, GREEN = 0xFF30D158, RED = 0xFFFF453A, ORANGE = 0xFFFF9F0A;
    public static final int BG = 0xFF0D0A14, CARD = 0xFF17131F, TEXT = 0xFFF4F1FF, TEXT2 = 0xFF9C95B3;
    public static final int SEPARATOR = 0xFF2A2438, BUBBLE_THEM = 0xFF262033, HOVER = 0x1AFFFFFF;
    /** Input fields and plain buttons, bars on top/bottom, things that cannot be used right now. */
    public static final int FIELD = 0xFF221D2E, FIELD_HOVER = 0xFF2E2840, BAR = 0xF2120E1A, DISABLED = 0xFF4A4458;
    /** My chat bubbles: a violet gradient. */
    public static final int MINE_TOP = 0xFF9D7FFF, MINE_BOTTOM = 0xFF6A47F5;

    public static void roundRect(Gfx g, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        g.roundRect(x, y, w, h, Math.max(0, Math.min(r, Math.min(w, h) / 2)), color);
    }

    /** Rounded rectangle from whole layout pixels (the renderer's fallback). */
    public static void blockyRoundRect(Gfx g, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        if (r == 0) { g.fill(x, y, x + w, y + h, color); return; }
        for (int i = 0; i < r; i++) {
            int inset = inset(r, i);
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, color);
        }
        g.fill(x, y + r, x + w, y + h - r, color);
    }

    /** Paints the area outside a rounded rectangle's corners (used to round the phone screen). */
    public static void cornerMask(Gfx g, int x, int y, int w, int h, int r, int color) {
        g.cornerMask(x, y, w, h, r, color);
    }

    public static void blockyCornerMask(Gfx g, int x, int y, int w, int h, int r, int color) {
        for (int i = 0; i < r; i++) {
            int inset = inset(r, i);
            if (inset <= 0) continue;
            g.fill(x, y + i, x + inset, y + i + 1, color);
            g.fill(x + w - inset, y + i, x + w, y + i + 1, color);
            g.fill(x, y + h - i - 1, x + inset, y + h - i, color);
            g.fill(x + w - inset, y + h - i - 1, x + w, y + h - i, color);
        }
    }

    private static int inset(int r, int row) {
        double dy = r - row - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    public static void circle(Gfx g, int cx, int cy, int r, int color) {
        roundRect(g, cx - r, cy - r, r * 2, r * 2, r, color);
    }

    public static void vGradient(Gfx g, int x, int y, int w, int h, int top, int bottom) {
        int bands = Math.max(1, h / 3);
        for (int i = 0; i < bands; i++) {
            int y1 = y + h * i / bands, y2 = y + h * (i + 1) / bands;
            g.fill(x, y1, x + w, y2, lerp(top, bottom, i / (float) Math.max(1, bands - 1)));
        }
    }

    public static int lerp(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int ra = (a >>> 24) & 255, rb = (b >>> 24) & 255;
        int r1 = (a >> 16) & 255, r2 = (b >> 16) & 255;
        int g1 = (a >> 8) & 255, g2 = (b >> 8) & 255;
        int b1 = a & 255, b2 = b & 255;
        return (Math.round(ra + (rb - ra) * t) << 24) | (Math.round(r1 + (r2 - r1) * t) << 16)
                | (Math.round(g1 + (g2 - g1) * t) << 8) | Math.round(b1 + (b2 - b1) * t);
    }

    public static int alpha(int color, float a) {
        int al = Math.round(((color >>> 24) & 255) * Math.max(0, Math.min(1, a)));
        return (al << 24) | (color & 0xFFFFFF);
    }

    public static void text(Gfx g, String s, int x, int y, int color) { g.text(s, x, y, color, 1f); }

    public static void textCentered(Gfx g, String s, int cx, int y, int color, float scale) {
        g.text(s, cx - g.textWidth(s) * scale / 2f, y, color, scale);
    }

    public static void textRight(Gfx g, String s, int right, int y, int color) {
        g.text(s, right - g.textWidth(s), y, color, 1f);
    }

    /** Shortens text with "…" to fit maxWidth. */
    public static String ellipsize(Gfx g, String s, int maxWidth) {
        if (s == null) return "";
        s = s.replace('\n', ' ');
        if (g.textWidth(s) <= maxWidth) return s;
        String dots = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (g.textWidth(s.substring(0, mid) + dots) <= maxWidth) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo) + dots;
    }

    /** Word wrap; very long words are split. */
    public static List<String> wrap(Gfx g, String text, int maxWidth) {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ", -1)) {
                String candidate = line.length() == 0 ? word : line + " " + word;
                if (g.textWidth(candidate) <= maxWidth) { line.setLength(0); line.append(candidate); continue; }
                if (line.length() > 0) { out.add(line.toString()); line.setLength(0); }
                String w = word;
                while (g.textWidth(w) > maxWidth && w.length() > 1) {
                    int n = w.length();
                    while (n > 1 && g.textWidth(w.substring(0, n)) > maxWidth) n--;
                    out.add(w.substring(0, n));
                    w = w.substring(n);
                }
                line.append(w);
            }
            out.add(line.toString());
        }
        return out;
    }

    /** Stable colour per username for avatars. */
    public static int avatarColor(String name) {
        int[] colors = {0xFF5E5CE6, 0xFF0A84FF, 0xFF30B0C7, 0xFF34C759, 0xFFFF9F0A, 0xFFFF375F, 0xFFBF5AF2, 0xFFAC8E68};
        return colors[Math.floorMod(name == null ? 0 : name.toLowerCase().hashCode(), colors.length)];
    }

    public static void avatar(Gfx g, String name, int cx, int cy, int r) {
        int c = avatarColor(name);
        circle(g, cx, cy, r, c);
        String initial = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
        float scale = Math.max(1f, r / 7f);
        g.text(initial, cx - g.textWidth(initial) * scale / 2f + 0.5f * scale, cy - g.fontHeight() * scale / 2f + scale, 0xFFFFFFFF, scale);
    }

    // ------------------------------------------------------------------ icons (white, centered)
    public static void iconPerson(Gfx g, int cx, int cy, int s, int color) {
        circle(g, cx, cy - s / 4, Math.max(2, s / 5), color);
        roundRect(g, cx - s / 3, cy + s / 12, s * 2 / 3, s / 3, s / 6, color);
    }

    public static void iconBubble(Gfx g, int cx, int cy, int s, int color) {
        roundRect(g, cx - s / 2 + 1, cy - s / 3, s - 2, s * 3 / 5, s / 4, color);
        g.fill(cx - s / 3, cy + s / 4 - 1, cx - s / 3 + Math.max(2, s / 6), cy + s / 4 + Math.max(2, s / 8), color);
    }

    public static void iconCamera(Gfx g, int cx, int cy, int s, int color) {
        int bw = s * 3 / 5, bh = s * 2 / 5;
        roundRect(g, cx - s / 2, cy - bh / 2, bw, bh, Math.max(1, s / 10), color);
        int tx = cx - s / 2 + bw + 1;
        for (int i = 0; i < s / 3; i++) {
            int half = Math.max(1, (bh / 2) * i / Math.max(1, s / 3));
            g.fill(tx + i, cy - half, tx + i + 1, cy + half, color);
        }
    }

    /** A photo camera: body, the bump on top, the lens. */
    public static void iconPhotoCam(Gfx g, int cx, int cy, int s, int color, int bg) {
        int w = s, h = s * 2 / 3, top = cy - h / 2 + s / 10;
        roundRect(g, cx - w / 5, top - s / 7, w * 2 / 5, s / 5, 1, color);
        roundRect(g, cx - w / 2, top, w, h, Math.max(1, s / 6), color);
        circle(g, cx, top + h / 2, Math.max(2, s / 4), bg);
        circle(g, cx, top + h / 2, Math.max(1, s / 7), color);
    }

    /** A picture: frame, two mountains, the sun. */
    public static void iconGallery(Gfx g, int cx, int cy, int s, int color, int bg) {
        int w = s, h = s * 3 / 4, x0 = cx - w / 2, y0 = cy - h / 2;
        roundRect(g, x0, y0, w, h, Math.max(1, s / 8), color);
        int base = y0 + h - 2, m1 = h * 11 / 20, m2 = h * 7 / 20;
        for (int i = 0; i < m1; i++) {
            int half = i * 3 / 4;
            int mx = x0 + w * 3 / 8;
            g.fill(Math.max(x0 + 2, mx - half), base - m1 + i, Math.min(x0 + w - 2, mx + half + 1), base - m1 + i + 1, bg);
        }
        for (int i = 0; i < m2; i++) {
            int half = i;
            int mx = x0 + w * 3 / 4;
            g.fill(Math.max(x0 + 2, mx - half), base - m2 + i, Math.min(x0 + w - 2, mx + half + 1), base - m2 + i + 1, bg);
        }
        circle(g, x0 + w * 3 / 4, y0 + h / 3, Math.max(1, s / 9), bg);
    }

    public static void iconGear(Gfx g, int cx, int cy, int s, int color, int bg) {
        int r = s * 2 / 5;
        for (int a = 0; a < 8; a++) {
            double ang = Math.PI / 4 * a;
            int tx = cx + (int) Math.round(Math.cos(ang) * r), ty = cy + (int) Math.round(Math.sin(ang) * r);
            circle(g, tx, ty, Math.max(1, s / 9), color);
        }
        circle(g, cx, cy, r - 1, color);
        circle(g, cx, cy, Math.max(1, s / 7), bg);
    }

    public static void iconHandset(Gfx g, int cx, int cy, int s, int color) {
        // Stylised receiver: two ear/mouth pieces joined by an arc
        int r = s / 2;
        for (int i = -r; i <= r; i++) {
            int yy = cy + (int) Math.round(Math.sqrt(Math.max(0, r * r - i * i)) * -0.45) + r / 4;
            g.fill(cx + i - 1, yy - 1, cx + i + 1, yy + 1, color);
        }
        roundRect(g, cx - r - 1, cy - 1 + r / 4, Math.max(3, s / 3), Math.max(3, s / 4), 1, color);
        roundRect(g, cx + r + 1 - Math.max(3, s / 3), cy - 1 + r / 4, Math.max(3, s / 3), Math.max(3, s / 4), 1, color);
    }

    public static void iconPlus(Gfx g, int cx, int cy, int s, int color) {
        int t = Math.max(1, s / 6);
        g.fill(cx - s / 2, cy - t / 2 - (t % 2 == 0 ? 0 : 0), cx + s / 2, cy - t / 2 + t, color);
        g.fill(cx - t / 2, cy - s / 2, cx - t / 2 + t, cy + s / 2, color);
    }

    public static void iconChevronLeft(Gfx g, int x, int cy, int s, int color) {
        for (int i = 0; i < s / 2 + 1; i++) {
            g.fill(x + i, cy - i - 1, x + i + 2, cy - i + 1, color);
            g.fill(x + i, cy + i - 1, x + i + 2, cy + i + 1, color);
        }
    }

    public static void iconChevronRight(Gfx g, int x, int cy, int s, int color) {
        for (int i = 0; i < s / 2 + 1; i++) {
            g.fill(x + s / 2 - i, cy - i - 1, x + s / 2 - i + 2, cy - i + 1, color);
            g.fill(x + s / 2 - i, cy + i - 1, x + s / 2 - i + 2, cy + i + 1, color);
        }
    }

    public static void iconArrowUp(Gfx g, int cx, int cy, int s, int color) {
        int t = Math.max(1, s / 6);
        g.fill(cx - t / 2, cy - s / 2 + 1, cx - t / 2 + t, cy + s / 2, color);
        for (int i = 0; i < s / 2; i++) {
            g.fill(cx - i - 1, cy - s / 2 + i + 1, cx - i + 1, cy - s / 2 + i + 3, color);
            g.fill(cx + i - 1, cy - s / 2 + i + 1, cx + i + 1, cy - s / 2 + i + 3, color);
        }
    }
}
