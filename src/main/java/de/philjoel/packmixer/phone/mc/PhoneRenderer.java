package de.philjoel.packmixer.phone.mc;

import de.philjoel.packmixer.phone.ui.PhoneUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Draws the phone in the left hand, both on the HUD (while playing) and in {@link PhoneScreen}. */
public final class PhoneRenderer {
    /** Below this logical height the phone is scaled down instead of squeezing the layout. */
    private static final int MIN_LOGICAL_H = 340;
    private static final int HOTBAR_HALF = 91;

    /** Layout of the last frame, in GUI coordinates (used for mouse hit testing). */
    public float phoneX, phoneY, scale = 1f;
    public int logicalW, logicalH;

    private void layout(int width, int height) {
        int available = (int) (height * 0.80f);
        logicalH = Math.max(MIN_LOGICAL_H, available);
        scale = Math.min(1f, available / (float) logicalH);
        logicalH = Math.min(logicalH, 520);
        logicalW = Math.round(logicalH * 0.5f);
        float pw = logicalW * scale, ph = logicalH * scale;
        // Left hand: left third of the view, kept clear of the hotbar.
        float x = width * 0.24f - pw / 2f;
        x = Math.min(x, width / 2f - HOTBAR_HALF - pw - 8);
        phoneX = Math.max(8, x);
        phoneY = height - ph - Math.max(6, height * 0.04f);
    }

    public boolean contains(double mx, double my) {
        return mx >= phoneX && my >= phoneY && mx < phoneX + logicalW * scale && my < phoneY + logicalH * scale;
    }

    public int localX(double x) { return (int) Math.round((x - phoneX) / scale); }
    public int localY(double y) { return (int) Math.round((y - phoneY) / scale); }

    /**
     * @param interactive true while the cursor is free (PhoneScreen), so hover effects show
     */
    public void extractRenderState(GuiGraphicsExtractor g, PhoneUI ui, PhoneHolder holder, int width, int height,
                       int mouseX, int mouseY, boolean interactive) {
        long now = System.currentTimeMillis();
        float t = holder.progress(now);
        if (t <= 0f) return;
        layout(width, height);
        float e = 1f - (1f - t) * (1f - t) * (1f - t);           // ease-out
        float f = holder.focus(now);
        f = f * f * (3 - 2 * f);                                   // smoothstep
        float pw = logicalW * scale, ph = logicalH * scale;
        float slide = (1f - e) * (ph + height * 0.1f);
        float lift = -f * Math.min(14f, height * 0.03f);           // raised a bit while in use
        float tilt = (1f - e) * -0.35f + (1f - f) * -0.03f;        // rests slightly tilted in hand
        phoneY += lift;

        g.pose().pushMatrix();
        g.pose().translate(phoneX + pw / 2f, phoneY + slide + ph / 2f);
        g.pose().rotate(tilt);
        g.pose().translate(-pw / 2f, -ph / 2f);

        drawArm(g, pw, ph, height);

        g.pose().pushMatrix();
        g.pose().scale(scale, scale);
        boolean hover = interactive && t >= 1f && !holder.isPuttingAway();
        int lx = hover ? localX(mouseX) : -10_000;
        int ly = hover ? localY(mouseY) : -10_000;
        ui.render(new McGfx(g, Minecraft.getInstance().font), logicalW, logicalH, lx, ly, now);
        g.pose().popMatrix();

        drawFingers(g, pw, ph);
        g.pose().popMatrix();
    }

    // ------------------------------------------------------------------ hand (player's own skin)
    private static Identifier skin() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        return mc.player.getSkin().body().texturePath();
    }

    /** Forearm coming from the bottom of the screen up behind the phone. */
    private void drawArm(GuiGraphicsExtractor g, float pw, float ph, int height) {
        Identifier tex = skin();
        if (tex == null) return;
        int armW = Math.round(pw * 0.34f);
        int armX = Math.round(pw * 0.30f);
        int armY = Math.round(ph * 0.58f);
        int armH = Math.round(height - phoneY + ph * 0.2f);
        // Left arm, front face (3 px wide so it fits classic and slim skins): u=36, v=52, 3x12
        g.blit(RenderPipelines.GUI_TEXTURED, tex, armX, armY, 36, 52, armW, armH, 3, 12, 64, 64);
        // sleeve layer
        g.blit(RenderPipelines.GUI_TEXTURED, tex, armX, armY, 52, 52, armW, armH, 3, 12, 64, 64);
    }

    /** Thumb on the left edge, fingers wrapping around the right edge. */
    private void drawFingers(GuiGraphicsExtractor g, float pw, float ph) {
        Identifier tex = skin();
        if (tex == null) return;
        int f = Math.max(5, Math.round(pw * 0.07f));
        int[] ys = {Math.round(ph * 0.60f), Math.round(ph * 0.67f), Math.round(ph * 0.74f)};
        for (int y : ys) {
            g.blit(RenderPipelines.GUI_TEXTURED, tex, Math.round(pw) - f / 2, y, 36, 60, f, f, 3, 3, 64, 64);
        }
        g.blit(RenderPipelines.GUI_TEXTURED, tex, -f / 2, Math.round(ph * 0.68f), 36, 56, f, Math.round(f * 1.6f), 3, 4, 64, 64);
    }
}
