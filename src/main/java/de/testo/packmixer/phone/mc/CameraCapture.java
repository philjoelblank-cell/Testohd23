package de.testo.packmixer.phone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.testo.packmixer.phone.ui.Photo;
import de.testo.packmixer.phone.ui.PhoneUI;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Free-look camera. No menu or OS screenshot, only the completed world pass. */
public final class CameraCapture implements PhoneUI.CameraHost {
    private final Runnable reopenPhone;
    private boolean active, shutter, pending;
    private int generation, ticks;
    private boolean savedHideGui;
    private CameraType savedCamera;
    private Consumer<byte[]> onJpeg;
    private Consumer<String> onError;

    public CameraCapture(Runnable reopenPhone) { this.reopenPhone = reopenPhone; }
    public boolean isCapturing() { return active; }

    @Override public void capture(boolean selfie, Consumer<byte[]> done, Consumer<String> fail) {
        Minecraft mc = Minecraft.getInstance();
        if (active || mc.level == null || mc.player == null) { fail.accept("Kamera nur in einer Welt verfügbar"); return; }
        generation++;
        active = true;
        ticks = 0;
        pending = shutter = false;
        onJpeg = done;
        onError = fail;
        savedHideGui = HudHide.hidden(mc);
        savedCamera = mc.options.getCameraType();
        mc.gui.setScreen(null);
        HudHide.set(mc, true);
        mc.options.setCameraType(selfie ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
    }

    public void shutter() { if (active && !pending) { shutter = true; ticks = 0; } }
    public void cancel(Minecraft mc, boolean reopen) {
        if (active) finish(mc, null, "", reopen);
    }
    public void tick(Minecraft mc) {
        if (!active) return;
        if (mc.level == null || mc.player == null || mc.gui.screen() != null || !mc.player.isAlive() || !mc.isWindowActive())
            cancel(mc, false);
        else if (shutter && ++ticks > 120) finish(mc, null, "Zeitüberschreitung", true);
    }
    public void rendered(Minecraft mc) {
        if (!active || !shutter || pending || mc.gui.screen() != null || mc.gui.overlay() != null) return;
        pending = true;
        int id = generation;
        try {
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image ->
                CompletableFuture.supplyAsync(() -> encode(image))
                    .whenComplete((data, error) -> mc.execute(() -> {
                        if (id == generation && active) finish(mc, data, "Foto fehlgeschlagen", true);
                    })));
        } catch (RuntimeException e) { finish(mc, null, "Foto fehlgeschlagen", true); }
    }

    private static byte[] encode(NativeImage image) {
        try (image) {
            int w = image.getWidth(), h = image.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) argb[y * w + x] = image.getPixel(x, y);
            return Photo.encodeScaled(argb, w, h);
        }
    }

    private void finish(Minecraft mc, byte[] jpeg, String error, boolean reopen) {
        active = false;
        generation++;
        HudHide.set(mc, savedHideGui);
        mc.options.setCameraType(savedCamera);
        if (reopen && mc.gui.screen() == null && mc.player != null && mc.level != null) reopenPhone.run();
        if (jpeg == null) onError.accept(error); else onJpeg.accept(jpeg);
    }
}
