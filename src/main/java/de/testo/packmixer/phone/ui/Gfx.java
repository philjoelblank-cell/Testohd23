package de.testo.packmixer.phone.ui;

/**
 * The few drawing operations the phone needs. Each Minecraft version implements this once
 * (a thin adapter around its GUI renderer); everything else of the phone is shared code.
 * Coordinates are in phone-screen space, colours are ARGB.
 */
public interface Gfx {
    void fill(int x1, int y1, int x2, int y2, int argb);

    /** Draws text with its top-left corner at x,y. */
    void text(String s, float x, float y, int argb, float scale);

    /** Width at scale 1. */
    int textWidth(String s);

    /** Line height at scale 1 (Minecraft: 9). */
    int fontHeight();

    /** Restricts drawing to a rectangle; calls nest. */
    void pushClip(int x1, int y1, int x2, int y2);

    void popClip();

    /** A filled rounded rectangle. Renderers whose real pixels are finer than the layout draw smooth corners. */
    default void roundRect(int x, int y, int w, int h, int r, int argb) { Draw.blockyRoundRect(this, x, y, w, h, r, argb); }

    /** Paints the outside of rounded corners (rounds off what is square underneath). */
    default void cornerMask(int x, int y, int w, int h, int r, int argb) { Draw.blockyCornerMask(this, x, y, w, h, r, argb); }

    /** A soft round light: the colour in the middle, fading to nothing at radius r. */
    default void glow(int cx, int cy, int r, int argb) { roundRect(cx - r / 2, cy - r / 2, r, r, r / 2, Draw.alpha(argb, .5f)); }

    /** A rounded rectangle with a vertical gradient (top colour to bottom colour). */
    default void roundGradient(int x, int y, int w, int h, int r, int top, int bottom) { roundRect(x, y, w, h, r, Draw.lerp(top, bottom, .5f)); }

    /** Draws a photo stretched to the rectangle. The renderer caches it by {@link Photo#key}. */
    default void image(Photo photo, int x, int y, int w, int h) { fill(x, y, x + w, y + h, 0xFF3A3A3C); }

    /** A player's face (from their skin when the game knows it), else a coloured circle with the first letter. */
    /** Profile picture: the player's skin head, else the first letter. */
    default void head(java.util.UUID id, String name, int cx, int cy, int r) {
        Photo p = SkinHeads.get(id);
        if (p != null) headImage(p, cx, cy, r);
        else Draw.avatar(this, name, cx, cy, r);
    }

    /** The whole player from the front (FaceTime video), feet at (cx, bottom). False if not loaded yet. */
    default boolean body(java.util.UUID id, int cx, int bottom, int h) {
        Photo p = SkinHeads.body(id);
        if (p == null) return false;
        int u = Math.max(1, h / 32), bw = u * 16, bh = u * 32;
        image(p, cx - bw / 2, bottom - bh, bw, bh);
        return true;
    }

    default void headImage(Photo p, int cx, int cy, int r) {
        int s = r * 2, x = cx - r, y = cy - r;
        fill(x - 1, y - 1, x + s + 1, y + s + 1, 0x40000000);
        image(p, x, y, s, s);
    }
}
