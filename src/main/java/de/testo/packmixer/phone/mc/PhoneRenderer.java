package de.testo.packmixer.phone.mc;

import de.testo.packmixer.phone.ui.PhoneUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Draws the phone in the left hand, both on the HUD (while playing) and in {@link PhoneScreen}.
 * <p>
 * Held like in a real FaceTime video: upright in the lower left of the view, a bit below the edge of the screen,
 * left of the hotbar, so you can play and fight with it in the hand. While you use it (cursor free) it comes up,
 * bigger and fully visible.
 */
public final class PhoneRenderer {
    /** Below this logical height the phone is scaled down instead of squeezing the layout. */
    private static final int MIN_LOGICAL_H = 340;
    private static final int HOTBAR_HALF = 91;
    /** The off-hand slot left of the hotbar (29 wide) and a little gap. */
    private static final int OFFHAND_SLOT = 31;
    /** In the hand while playing: this much of the full size, and this part of it below the screen edge. */
    private static final float REST_SIZE = 0.65f, REST_BELOW = 0f; // the whole screen stays visible
    /** Held slightly turned, like a hand holds it (radians, clockwise). */
    private static final float REST_TILT = 0f; // a turned phone gets its screen cut (the GUI clip cannot rotate)

    /** Layout of the last frame, in GUI coordinates (used for mouse hit testing). */
    public float phoneX, phoneY, scale = 1f;
    public int logicalW, logicalH;

    private float fullScale;

    private void layout(int width, int height) {
        int available = (int) (height * 0.80f);
        logicalH = Math.max(MIN_LOGICAL_H, available);
        fullScale = Math.min(1f, available / (float) logicalH);
        logicalH = Math.min(logicalH, 520);
        logicalW = Math.round(logicalH * 0.5f);
    }

    public boolean contains(double mx, double my) {
        return mx >= phoneX && my >= phoneY && mx < phoneX + logicalW * scale && my < phoneY + logicalH * scale;
    }

    public int localX(double x) { return (int) Math.round((x - phoneX) / scale); }
    public int localY(double y) { return (int) Math.round((y - phoneY) / scale); }

    /**
     * @param interactive true while the cursor is free (PhoneScreen), so hover effects show
     */
    public void render(GuiGraphicsExtractor g, PhoneUI ui, PhoneHolder holder, int width, int height,
                       int mouseX, int mouseY, boolean interactive) {
        long now = System.currentTimeMillis();
        float t = holder.progress(now);
        if (t <= 0f) return;
        layout(width, height);
        float e = 1f - (1f - t) * (1f - t) * (1f - t);           // ease-out
        float f = holder.focus(now);
        f = f * f * (3 - 2 * f);                                   // smoothstep

        // in the hand (rest) and in use (up), mixed by f
        float restS = fullScale * REST_SIZE;
        float s = restS + (fullScale - restS) * f;
        float pw = logicalW * s, ph = logicalH * s;
        float restX = Math.min(width * 0.185f, width * 0.46f - logicalW * restS);
        // stays on the left, also in a call, and clear of the hotbar and the off-hand slot next to it
        float right = width / 2f - HOTBAR_HALF - 8 - (PhoneClient.offhandSlotLeft() ? OFFHAND_SLOT : 0);
        float useX = Math.min(width * 0.17f, right - logicalW * fullScale);
        float x = Math.max(6, restX + (useX - restX) * f);
        float restY = height - logicalH * restS * (1 - REST_BELOW) - Math.max(26, height * .093f);
        float useY = height - logicalH * fullScale - Math.max(6, height * 0.04f);
        float y = restY + (useY - restY) * f;
        float slide = (1f - e) * (ph * 0.9f + height * 0.05f);    // comes up from below when taken out
        float tilt = REST_TILT * (1f - f);                         // upright: nothing of the screen gets cut
        phoneX = x;
        phoneY = y;
        scale = s;

        g.pose().pushMatrix();
        g.pose().translate(x + pw / 2f, y + slide + ph / 2f);
        g.pose().rotate(tilt);
        g.pose().translate(-pw / 2f, -ph / 2f);
        g.pose().scale(s, s);
        boolean hover = interactive && t >= 1f && f > 0.99f && !holder.isPuttingAway();
        int lx = hover ? localX(mouseX) : -10_000;
        int ly = hover ? localY(mouseY) : -10_000;
        ui.render(new McGfx(g, Minecraft.getInstance().font), logicalW, logicalH, lx, ly, now);
        g.pose().popMatrix();
    }
}
