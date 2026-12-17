package de.philjoel.packmixer.phone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.philjoel.packmixer.phone.ui.Photo;
import de.philjoel.packmixer.phone.ui.PhoneUI;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.util.function.Consumer;

/**
 * Takes a photo with the game camera for SMS. The phone is put down for a moment and the HUD is
 * hidden, so the picture shows only the world (photo) or the own player from the front (selfie).
 */
public final class CameraCapture implements PhoneUI.CameraHost {
    private static final int SETTLE_TICKS = 3; // let a few frames render with the new view first

    private final Runnable reopenPhone;
    private boolean active;
    private boolean selfie;
    private int ticks;
    private boolean savedHideGui;
    private CameraType savedCamera;
    private Consumer<byte[]> onJpeg;
    private Consumer<String> onError;

    public CameraCapture(Runnable reopenPhone) { this.reopenPhone = reopenPhone; }

    /** While true the phone is not drawn on the HUD. */
    public boolean isCapturing() { return active; }

    @Override
    public void capture(boolean selfie, Consumer<byte[]> onJpeg, Consumer<String> onError) {
        Minecraft mc = Minecraft.getInstance();
        if (active || mc.player == null || mc.level == null) { onError.accept("Kamera nur in einer Welt verfügbar"); return; }
        this.active = true;
        this.selfie = selfie;
        this.ticks = 0;
        this.onJpeg = onJpeg;
        this.onError = onError;
        savedHideGui = mc.options.hideGui;
        savedCamera = mc.options.getCameraType();
        mc.gui.setScreen(null);
        mc.options.hideGui = true;
        if (selfie) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
    }

    /** Called every client tick. */
    public void tick(Minecraft mc) {
        if (!active || ticks++ < SETTLE_TICKS) return;
        if (ticks > SETTLE_TICKS + 1) return; // screenshot already requested, waiting for callback
        try {
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> mc.execute(() -> finish(mc, image)));
        } catch (RuntimeException e) {
            restore(mc);
            onError.accept("Foto fehlgeschlagen");
        }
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
        mc.options.hideGui = savedHideGui;
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        active = false;
        reopenPhone.run();
    }
}
