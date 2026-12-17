package de.philjoel.packmixer.phone.ui;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** A decoded photo (ARGB pixels). {@link #key} is unique and used by renderers to cache textures. */
public final class Photo {
    public static final int MAX_W = 320, MAX_H = 240;

    public final String key;
    public final int width, height;
    public final int[] argb;

    public Photo(String key, int width, int height, int[] argb) {
        this.key = key; this.width = width; this.height = height; this.argb = argb;
    }

    public static Photo decode(String key, byte[] jpeg) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            if (w <= 0 || h <= 0 || w > 2048 || h > 2048) return null;
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
            return new Photo(key, w, h, px);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Downscales a captured frame (ARGB, row-major) to at most 320x240 and encodes it as JPEG.
     */
    public static byte[] encodeScaled(int[] argb, int srcW, int srcH) {
        float s = Math.min(1f, Math.min(MAX_W / (float) srcW, MAX_H / (float) srcH));
        int w = Math.max(1, Math.round(srcW * s)), h = Math.max(1, Math.round(srcH * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        // box filter: average all source pixels that fall into each target pixel
        for (int y = 0; y < h; y++) {
            int sy0 = y * srcH / h, sy1 = Math.max(sy0 + 1, (y + 1) * srcH / h);
            for (int x = 0; x < w; x++) {
                int sx0 = x * srcW / w, sx1 = Math.max(sx0 + 1, (x + 1) * srcW / w);
                long r = 0, g = 0, b = 0, n = 0;
                for (int yy = sy0; yy < sy1; yy++) for (int xx = sx0; xx < sx1; xx++) {
                    int p = argb[yy * srcW + xx];
                    r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
                }
                out.setRGB(x, y, (int) ((r / n) << 16 | (g / n) << 8 | (b / n)));
            }
        }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.82f);
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(out, null, null), param);
            } finally {
                writer.dispose();
            }
            return bos.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
