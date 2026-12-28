package de.testo.packmixer.phone.mc;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/**
 * Version-specific (1.21.11): copies a part of the screen picture from the graphics card for the video call.
 * <p>
 * Minecraft's own screenshot goes through every pixel on the game's thread (several milliseconds per picture –
 * at 60 pictures a second that costs a lot of FPS). Here the graphics card copies only the part that is sent, the
 * game thread copies the bytes in one go, and all pixel work happens on the phone's video threads.
 */
final class ScreenGrab {
    /** RGBA bytes as the graphics card keeps them (bottom row first). */
    record Raw(byte[] rgba, int width, int height) {}

    private static final ArrayDeque<GpuBuffer> FREE = new ArrayDeque<>();
    private static long freeSize;
    private static final ArrayDeque<byte[]> BYTES = new ArrayDeque<>();
    /** Why the copy did not work (for the test log), or null. */
    static volatile String lastError;

    /**
     * Copies the rows {@code y} to {@code y + h} (whole rows: some versions only accept copies of whole rows).
     * False when this cannot be done here (then the caller takes Minecraft's screenshot). Game thread only.
     */
    static boolean grab(RenderTarget target, int y, int h, Consumer<Raw> done) {
        int x = 0, w = target.width;
        GpuTexture tex = target.getColorTexture();
        if (tex == null || tex.getFormat().pixelSize() != 4 || w <= 0 || h <= 0
                || x < 0 || y < 0 || x + w > target.width || y + h > target.height) return false;
        long size = (long) w * h * 4;
        GpuDevice device = RenderSystem.getDevice();
        GpuBuffer buffer = take(device, size);
        var encoder = device.createCommandEncoder();
        encoder.copyTextureToBuffer(tex, buffer, 0L, () -> {
            byte[] bytes = bytes((int) size);
            boolean ok = false;
            try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
                view.data().get(0, bytes, 0, (int) size);
                ok = true;
            } catch (RuntimeException e) {
                ok = false;
                lastError = "map: " + e;
            } finally {
                give(buffer, size);
            }
            done.accept(ok ? new Raw(bytes, w, h) : null);
        }, 0, x, y, w, h);
        return true;
    }

    private static GpuBuffer take(GpuDevice device, long size) {
        if (size != freeSize) {
            for (GpuBuffer b : FREE) b.close();
            FREE.clear();
            freeSize = size;
        }
        GpuBuffer b = FREE.poll();
        return b != null && !b.isClosed() ? b
                : device.createBuffer(() -> "Testo phone video", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
    }

    private static void give(GpuBuffer b, long size) {
        if (size == freeSize && FREE.size() < 4 && !b.isClosed()) FREE.push(b);
        else b.close();
    }

    /** Byte arrays are reused (a picture is several megabytes). Any thread. */
    static byte[] bytes(int size) {
        synchronized (BYTES) {
            for (var it = BYTES.iterator(); it.hasNext(); ) {
                byte[] b = it.next();
                if (b.length == size) { it.remove(); return b; }
            }
        }
        return new byte[size];
    }

    static void recycle(byte[] b) {
        synchronized (BYTES) {
            if (BYTES.size() >= 4) BYTES.pollLast();
            BYTES.push(b);
        }
    }

    private ScreenGrab() {
    }
}
