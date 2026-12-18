package de.testo.packmixer.phone.ui;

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
    public static final int MAX_W = 1920, MAX_H = 1080;

    public final String key;
    public final int width, height;
    public final int[] argb;

    public Photo(String key, int width, int height, int[] argb) {
        this.key = key; this.width = width; this.height = height; this.argb = argb;
    }

    public static Photo decode(String key, byte[] jpeg) {
        return decode(key, jpeg, 2048, 2048, 1);
    }

    public static Photo decode(String key, byte[] jpeg, int maxW, int maxH, int sub) {
        if (jpeg == null || jpeg.length > 4_000_000) return null;
        try (var in = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
            var reader = ImageIO.getImageReadersByFormatName("jpeg").next();
            BufferedImage img;
            try {
                reader.setInput(in, true, true);
                if (reader.getWidth(0) > maxW || reader.getHeight(0) > maxH) return null;
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(sub, sub, 0, 0);
                img = reader.read(0, params);
            } finally { reader.dispose(); }
            int w = img.getWidth(), h = img.getHeight();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
            return new Photo(key, w, h, px);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Downscales a captured frame (ARGB, row-major) to at most 1920x1080 and encodes it as JPEG.
     */
    public static byte[] encodeScaled(int[] argb, int srcW, int srcH) {
        return encode(argb, srcW, srcH, MAX_W, MAX_H, .94f);
    }

    public static byte[] encodeHD(int[] pixels,int w,int h){
        for(int height:new int[]{1080,720,540,360}){
            byte[] data=encode(pixels,w,h,height*16/9,height,height==1080?.72f:.76f);
            if(data!=null&&data.length<=de.testo.packmixer.phone.net.VideoPackets.LIMIT)return data;
        }
        return null;
    }

    public static byte[] encodeVideo(int[] pixels, int width, int height) {
        for (float q : new float[]{.87f, .74f, .56f}) {
            byte[] data = encode(pixels, width, height, 405, 720, q);
            if (data != null && data.length <= de.testo.packmixer.phone.net.VideoPackets.LEGACY_LIMIT) return data;
        }
        return encode(pixels, width, height, 270, 480, .65f);
    }

    public static byte[] encode(int[] argb, int srcW, int srcH, int maxW, int maxH, float quality) {
        float s = Math.min(1f, Math.min(maxW / (float) srcW, maxH / (float) srcH));
        int w = Math.max(1, Math.round(srcW * s)), h = Math.max(1, Math.round(srcH * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        // box filter: average all source pixels that fall into each target pixel
        if (w == srcW && h == srcH) System.arraycopy(argb,0,((java.awt.image.DataBufferInt)out.getRaster().getDataBuffer()).getData(),0,w*h);
        else for (int y = 0; y < h; y++) {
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
            param.setCompressionQuality(quality);
            try (ImageOutputStream ios = new javax.imageio.stream.MemoryCacheImageOutputStream(bos)) {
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
