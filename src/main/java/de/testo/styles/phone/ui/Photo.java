package de.testo.styles.phone.ui;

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
    /** Photos are taken and sent in HD; on the phone screen a smaller copy is shown (small textures). */
    public static final int MAX_W = 3840, MAX_H = 2160, SHOW_W = 960, SHOW_H = 540, THUMB_W = 320, THUMB_H = 180;
    /** Live gameplay in a FaceTime call: as sharp as a direct connection carries smoothly. */
    public static final int VIDEO_W = 640, VIDEO_H = 360;

    public final String key;
    public final int width, height;
    public final int[] argb;

    public Photo(String key, int width, int height, int[] argb) {
        this.key = key; this.width = width; this.height = height; this.argb = argb;
    }

    /** For the phone screen: at most {@link #SHOW_W} x {@link #SHOW_H}. */
    public static Photo decode(String key, byte[] jpeg) {
        return decode(key, jpeg, SHOW_W, SHOW_H);
    }

    /** @param maxW maxH 0 = keep the size */
    public static Photo decode(String key, byte[] jpeg, int maxW, int maxH) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return null;
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            if (maxW > 0 && maxH > 0 && (w > maxW || h > maxH)) {
                float sc = Math.min(maxW / (float) w, maxH / (float) h);
                int nw = Math.max(1, Math.round(w * sc)), nh = Math.max(1, Math.round(h * sc));
                px = box(px, w, h, nw, nh);
                w = nw;
                h = nh;
            }
            for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
            return new Photo(key, w, h, px);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Box filter: average all source pixels that fall into each target pixel. */
    static int[] box(int[] argb, int srcW, int srcH, int w, int h) {
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            int sy0 = y * srcH / h, sy1 = Math.max(sy0 + 1, (y + 1) * srcH / h);
            for (int x = 0; x < w; x++) {
                int sx0 = x * srcW / w, sx1 = Math.max(sx0 + 1, (x + 1) * srcW / w);
                long r = 0, g = 0, b = 0, n = 0;
                for (int yy = sy0; yy < sy1; yy++) for (int xx = sx0; xx < sx1; xx++) {
                    int p = argb[yy * srcW + xx];
                    r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
                }
                out[y * w + x] = 0xFF000000 | (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
            }
        }
        return out;
    }

    /** Live gameplay frame (already small): JPEG, quick. */
    public static byte[] encodeVideo(int[] argb, int w, int h) {
        return encode(argb, w, h, VIDEO_W, VIDEO_H, 0.8f);
    }

    /**
     * A photo: the captured frame (ARGB, row-major) in full screen resolution (up to 4K), JPEG in the best quality.
     */
    public static byte[] encodeScaled(int[] argb, int srcW, int srcH) {
        return encode(argb, srcW, srcH, MAX_W, MAX_H, 0.97f);
    }

    static byte[] encode(int[] argb, int srcW, int srcH, int maxW, int maxH, float quality) {
        float s = Math.min(1f, Math.min(maxW / (float) srcW, maxH / (float) srcH));
        int w = Math.max(1, Math.round(srcW * s)), h = Math.max(1, Math.round(srcH * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        out.setRGB(0, 0, w, h, w == srcW && h == srcH ? argb : box(argb, srcW, srcH, w, h), 0, w);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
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
