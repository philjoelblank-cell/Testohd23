package de.philjoel.packmixer.phone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.philjoel.packmixer.phone.ui.Draw;
import de.philjoel.packmixer.phone.ui.Photo;
import de.philjoel.packmixer.phone.ui.PhoneUI;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.Consumer;

/**
 * Takes a photo with the game camera for SMS and the gallery. First a viewfinder: the phone goes down and you look
 * around with the mouse (selfie: the camera looks at you from the front). Left click (or the phone key) takes the
 * photo, right click (or the put-away key / Esc) cancels. For the picture itself the HUD is hidden for a moment.
 */
public final class CameraCapture implements PhoneUI.CameraHost {
    private static final int SETTLE_TICKS = 3; // let a few frames render with the new view first

    private enum State { IDLE, AIMING, SHOOTING }

    private final Runnable reopenPhone;
    private State state = State.IDLE;
    private boolean selfie;
    private int ticks;
    private boolean savedHideGui;
    private CameraType savedCamera;
    private Consumer<byte[]> onJpeg;
    private Consumer<String> onError;
    /** Tests: shoot by itself after this many ticks of aiming (-1 = wait for the player). */
    public int autoShoot = -1;

    public CameraCapture(Runnable reopenPhone) { this.reopenPhone = reopenPhone; }

    /** While true the phone is not drawn on the HUD. */
    public boolean isCapturing() { return state != State.IDLE; }

    /** The viewfinder is open: the mouse turns the view. */
    public boolean isAiming() { return state == State.AIMING; }

    @Override
    public void capture(boolean selfie, Consumer<byte[]> onJpeg, Consumer<String> onError) {
        Minecraft mc = Minecraft.getInstance();
        if (state != State.IDLE || mc.player == null || mc.level == null) { onError.accept("Kamera nur in einer Welt verfügbar"); return; }
        this.state = State.AIMING;
        this.selfie = selfie;
        this.ticks = 0;
        this.onJpeg = onJpeg;
        this.onError = onError;
        savedHideGui = HudHide.hidden(mc);
        savedCamera = mc.options.getCameraType();
        mc.gui.setScreen(null);
        if (selfie) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
    }

    /** Takes the photo now (from the viewfinder). */
    public void shoot() {
        if (state != State.AIMING) return;
        Minecraft mc = Minecraft.getInstance();
        state = State.SHOOTING;
        ticks = 0;
        HudHide.set(mc, true);
    }

    /** Leaves the viewfinder without a photo. */
    public void cancel() {
        if (state != State.AIMING) return;
        Minecraft mc = Minecraft.getInstance();
        restore(mc);
        onError.accept("");
    }

    /** Start of every client tick, before the game uses the clicks: in the viewfinder they are for the camera. */
    public void preTick(Minecraft mc) {
        if (state != State.AIMING) return;
        if (mc.player == null || mc.level == null) { cancel(); return; }
        if (mc.gui.screen() != null) { // Esc, chat, inventory …: leave the viewfinder
            cancel();
            return;
        }
        boolean shot = false, back = false;
        while (mc.options.keyAttack.consumeClick()) shot = true;
        while (mc.options.keyUse.consumeClick()) back = true;
        mc.options.keyAttack.setDown(false); // no hitting or breaking while you take a photo
        mc.options.keyUse.setDown(false);
        if (autoShoot >= 0 && ticks++ >= autoShoot) shot = true;
        if (back) cancel();
        else if (shot) shoot();
    }

    /** Called every client tick. */
    public void tick(Minecraft mc) {
        if (state != State.SHOOTING || ticks++ < SETTLE_TICKS) return;
        if (ticks > SETTLE_TICKS + 1) return; // screenshot already requested, waiting for callback
        try {
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> mc.execute(() -> finish(mc, image)));
        } catch (RuntimeException e) {
            restore(mc);
            onError.accept("Foto fehlgeschlagen");
        }
    }

    /** The viewfinder on the screen, like a phone camera: black bars, frame corners, shutter button. */
    public void renderViewfinder(GuiGraphicsExtractor g, int w, int h) {
        if (state != State.AIMING) return;
        McGfx gfx = new McGfx(g, Minecraft.getInstance().font);
        int top = Math.max(16, h * 8 / 100), bottom = Math.max(46, h * 20 / 100);
        g.fill(0, 0, w, top, 0xE6000000);
        g.fill(0, h - bottom, w, h, 0xE6000000);
        Draw.textCentered(gfx, selfie ? "SELFIE" : "FOTO", w / 2, top / 2 - 4, 0xFFFFD60A, 1f);
        // frame corners
        int m = 10, len = Math.max(10, Math.min(w, h) / 14), y0 = top + m, y1 = h - bottom - m, x0 = m, x1 = w - m;
        int c = 0xCCFFFFFF;
        g.fill(x0, y0, x0 + len, y0 + 1, c); g.fill(x0, y0, x0 + 1, y0 + len, c);
        g.fill(x1 - len, y0, x1, y0 + 1, c); g.fill(x1 - 1, y0, x1, y0 + len, c);
        g.fill(x0, y1 - 1, x0 + len, y1, c); g.fill(x0, y1 - len, x0 + 1, y1, c);
        g.fill(x1 - len, y1 - 1, x1, y1, c); g.fill(x1 - 1, y1 - len, x1, y1, c);
        // focus square in the middle
        int fs = Math.max(14, Math.min(w, h) / 10), fx = w / 2, fy = (top + h - bottom) / 2;
        int fc = 0xCCFFD60A;
        g.fill(fx - fs, fy - fs, fx - fs + 6, fy - fs + 1, fc); g.fill(fx - fs, fy - fs, fx - fs + 1, fy - fs + 6, fc);
        g.fill(fx + fs - 6, fy - fs, fx + fs, fy - fs + 1, fc); g.fill(fx + fs - 1, fy - fs, fx + fs, fy - fs + 6, fc);
        g.fill(fx - fs, fy + fs - 1, fx - fs + 6, fy + fs, fc); g.fill(fx - fs, fy + fs - 6, fx - fs + 1, fy + fs, fc);
        g.fill(fx + fs - 6, fy + fs - 1, fx + fs, fy + fs, fc); g.fill(fx + fs - 1, fy + fs - 6, fx + fs, fy + fs, fc);
        // shutter button
        int r = Math.min(16, bottom / 3), cy = h - bottom / 2 - 4;
        Draw.circle(gfx, w / 2, cy, r + 3, 0xFFFFFFFF);
        Draw.circle(gfx, w / 2, cy, r + 1, 0xFF000000);
        Draw.circle(gfx, w / 2, cy, r, 0xFFFFFFFF);
        Draw.textCentered(gfx, "Linksklick: Foto", w / 2, cy + r + 6, 0xFFFFFFFF, 1f);
        Draw.textCentered(gfx, "Rechtsklick: Abbrechen", w / 2 + (w / 2) / 2 + 20, cy - 4, 0xB0FFFFFF, 1f);
        Draw.textCentered(gfx, "Maus: umsehen", w / 4 - 20, cy - 4, 0xB0FFFFFF, 1f);
    }

    private void finish(Minecraft mc, NativeImage image) {
        byte[] jpeg = null;
        try (image) {
            int w = image.getWidth(), h = image.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) argb[y * w + x] = image.getPixel(x, y);
            jpeg = Photo.encodeScaled(argb, w, h);
        } catch (RuntimeException ignored) {
            // handled below
        }
        restore(mc);
        if (jpeg == null) onError.accept("Foto fehlgeschlagen"); else onJpeg.accept(jpeg);
    }

    private void restore(Minecraft mc) {
        HudHide.set(mc, savedHideGui);
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        state = State.IDLE;
        autoShoot = -1;
        reopenPhone.run();
    }
}
