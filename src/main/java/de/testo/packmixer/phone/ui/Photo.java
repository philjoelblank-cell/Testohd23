package de.testo.packmixer.phone.ui;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.PixelInterleavedSampleModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** A decoded photo (ARGB pixels). {@link #key} is unique and used by renderers to cache textures. */
public final class Photo {
    /** Live video and older stills: at most Full HD. */
    public static final int MAX_W = 1920, MAX_H = 1080;
    /** Camera photos keep the sharpness of the screen, up to 2560x1440. */
    public static final int PHOTO_W = 2560, PHOTO_H = 1440;
    /** The largest photo older versions of the phone can still show (they refuse anything wider). */
    public static final int SEND_MAX = 2048;
    /** Largest photo a chat sends (bytes): with encryption and text coding it stays below the relay's 2 MB. */
    public static final int SEND_BYTES = 1_000_000;
    /** Largest JPEG this phone decodes (photos up to 4K). */
    public static final int DECODE_MAX = 4096;

    public final String key;
    public final int width, height;
    public final int[] argb;

    public Photo(String key, int width, int height, int[] argb) {
        this.key = key; this.width = width; this.height = height; this.argb = argb;
    }

    // ------------------------------------------------------------------ decoding
    public static Photo decode(String key, byte[] jpeg) {
        return decode(key, jpeg, DECODE_MAX, DECODE_MAX, 1);
    }

    public static Photo decode(String key, byte[] jpeg, int maxW, int maxH, int sub) {
        BufferedImage img = read(jpeg, maxW, maxH, sub);
        if (img == null) return null;
        return new Photo(key, img.getWidth(), img.getHeight(), argb(img));
    }

    /**
     * Decodes and shrinks the photo to fit into {@code fitW} x {@code fitH} with an area filter (every source pixel
     * counts, so edges stay smooth instead of flickering). Smaller photos are returned as they are.
     */
    /**
     * Live pictures of one stream share a texture on screen: "live-r-&lt;id&gt;-&lt;n&gt;" (a person in a group call) ->
     * "live-r-&lt;id&gt;", "live-r-&lt;n&gt;" / "live-l-&lt;n&gt;" -> "live-r" / "live-l". Each person needs a stream of their own,
     * or all pictures land in the same texture and every tile shows the last one.
     */
    public static String streamSlot(String key) {
        int i = key.lastIndexOf('-');
        return i > 6 ? key.substring(0, i) : key.substring(0, Math.min(6, key.length()));
    }

    public static Photo decodeFit(String key, byte[] jpeg, int maxW, int maxH, int fitW, int fitH) {
        BufferedImage img = read(jpeg, maxW, maxH, 1);
        if (img == null) return null;
        int w = img.getWidth(), h = img.getHeight();
        int[] px = argb(img);
        float s = Math.min(1f, Math.min(fitW / (float) w, fitH / (float) h));
        if (s >= .995f) return new Photo(key, w, h, px);
        int tw = Math.max(1, Math.round(w * s)), th = Math.max(1, Math.round(h * s));
        return new Photo(key, tw, th, scale(px, w, h, tw, th));
    }

    private static BufferedImage read(byte[] jpeg, int maxW, int maxH, int sub) {
        if (jpeg == null || jpeg.length > 4_000_000) return null;
        try (var in = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
            ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
            try {
                reader.setInput(in, true, true);
                if (reader.getWidth(0) > maxW || reader.getHeight(0) > maxH) return null;
                var params = reader.getDefaultReadParam();
                if (sub > 1) params.setSourceSubsampling(sub, sub, 0, 0);
                return reader.read(0, params);
            } finally { reader.dispose(); }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** ARGB pixels of a decoded image. Reads the raw bytes directly – much faster than getRGB(). */
    static int[] argb(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] px = new int[w * h];
        var raster = img.getRaster();
        if (img.getType() == BufferedImage.TYPE_3BYTE_BGR && raster.getDataBuffer() instanceof DataBufferByte db
                && raster.getSampleModel() instanceof PixelInterleavedSampleModel sm && sm.getPixelStride() == 3
                && raster.getSampleModelTranslateX() == 0 && raster.getSampleModelTranslateY() == 0) {
            byte[] b = db.getData();
            int[] off = sm.getBandOffsets(); // 2,1,0 for BGR
            int stride = sm.getScanlineStride();
            for (int y = 0; y < h; y++) {
                int i = y * stride, o = y * w;
                for (int x = 0; x < w; x++, i += 3)
                    px[o + x] = 0xFF000000 | (b[i + off[0]] & 255) << 16 | (b[i + off[1]] & 255) << 8 | (b[i + off[2]] & 255);
            }
            return px;
        }
        if (img.getType() == BufferedImage.TYPE_BYTE_GRAY && raster.getDataBuffer() instanceof DataBufferByte db
                && raster.getSampleModel() instanceof PixelInterleavedSampleModel sm && sm.getPixelStride() == 1
                && raster.getSampleModelTranslateX() == 0 && raster.getSampleModelTranslateY() == 0) {
            byte[] b = db.getData();
            int stride = sm.getScanlineStride();
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int v = b[y * stride + x] & 255;
                px[y * w + x] = 0xFF000000 | v << 16 | v << 8 | v;
            }
            return px;
        }
        img.getRGB(0, 0, w, h, px, 0, w);
        for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
        return px;
    }

    // ------------------------------------------------------------------ scaling
    /**
     * Area filter: each target pixel is the exact average of the source pixels it covers (parts of pixels at the
     * edges count by how much they cover). Clean at any ratio – no jagged edges or shimmering when shrinking.
     */
    public static int[] scale(int[] src, int sw, int sh, int tw, int th) {
        if (tw == sw && th == sh) return src;
        if (tw > sw || th > sh) return nearest(src, sw, sh, tw, th);
        Weights wx = Weights.of(sw, tw), wy = Weights.of(sh, th);
        int[][] rows = ROWS.get();
        if (rows == null || rows[0].length < sw) ROWS.set(rows = new int[][]{new int[sw], new int[sw], new int[sw]});
        int[] r = rows[0], g = rows[1], b = rows[2];
        int[] dst = new int[tw * th];
        for (int y = 0; y < th; y++) {
            // first down: the source rows of this target row, weighted (weights add up to 65536)
            java.util.Arrays.fill(r, 0, sw, 0);
            java.util.Arrays.fill(g, 0, sw, 0);
            java.util.Arrays.fill(b, 0, sw, 0);
            int from = wy.start[y], n = wy.count[y], wo = wy.offset[y];
            for (int k = 0; k < n; k++) {
                int row = (from + k) * sw, w = wy.weight[wo + k];
                for (int x = 0; x < sw; x++) {
                    int p = src[row + x];
                    r[x] += ((p >> 16) & 255) * w;
                    g[x] += ((p >> 8) & 255) * w;
                    b[x] += (p & 255) * w;
                }
            }
            for (int x = 0; x < sw; x++) {
                r[x] = (r[x] + 32768) >>> 16;
                g[x] = (g[x] + 32768) >>> 16;
                b[x] = (b[x] + 32768) >>> 16;
            }
            // then across
            int out = y * tw;
            for (int x = 0; x < tw; x++) {
                int rr = 0, gg = 0, bb = 0;
                int f = wx.start[x], m = wx.count[x], o = wx.offset[x];
                for (int k = 0; k < m; k++) {
                    int w = wx.weight[o + k], i = f + k;
                    rr += r[i] * w; gg += g[i] * w; bb += b[i] * w;
                }
                dst[out + x] = 0xFF000000 | ((rr + 32768) >>> 16) << 16 | ((gg + 32768) >>> 16) << 8 | ((bb + 32768) >>> 16);
            }
        }
        return dst;
    }

    private static final ThreadLocal<int[][]> ROWS = new ThreadLocal<>();

    /**
     * {@link #scale} straight from the graphics card's bytes (RGBA, bottom row first): no copy into pixels first.
     */
    public static int[] scaleGpu(byte[] rgba, int sw, int sh, int tw, int th) {
        return scaleGpu(rgba, sw, 0, sw, sh, tw, th);
    }

    /** Like {@link #scaleGpu(byte[], int, int, int, int)} for a part of whole rows: {@code stride} pixels a row, from {@code x0}. */
    public static int[] scaleGpu(byte[] rgba, int stride, int x0, int sw, int sh, int tw, int th) {
        if (tw >= sw || th >= sh) return scale(fromGpu(rgba, stride, x0, sw, sh, null), sw, sh, Math.min(tw, sw), Math.min(th, sh));
        Weights wx = Weights.of(sw, tw), wy = Weights.of(sh, th);
        int[][] rows = ROWS.get();
        if (rows == null || rows[0].length < sw) ROWS.set(rows = new int[][]{new int[sw], new int[sw], new int[sw]});
        int[] r = rows[0], g = rows[1], b = rows[2];
        int[] dst = new int[tw * th];
        for (int y = 0; y < th; y++) {
            java.util.Arrays.fill(r, 0, sw, 0);
            java.util.Arrays.fill(g, 0, sw, 0);
            java.util.Arrays.fill(b, 0, sw, 0);
            int from = wy.start[y], n = wy.count[y], wo = wy.offset[y];
            for (int k = 0; k < n; k++) {
                int row = ((sh - 1 - (from + k)) * stride + x0) * 4, w = wy.weight[wo + k];
                for (int x = 0, i = row; x < sw; x++, i += 4) {
                    r[x] += (rgba[i] & 255) * w;
                    g[x] += (rgba[i + 1] & 255) * w;
                    b[x] += (rgba[i + 2] & 255) * w;
                }
            }
            for (int x = 0; x < sw; x++) {
                r[x] = (r[x] + 32768) >>> 16;
                g[x] = (g[x] + 32768) >>> 16;
                b[x] = (b[x] + 32768) >>> 16;
            }
            int out = y * tw;
            for (int x = 0; x < tw; x++) {
                int rr = 0, gg = 0, bb = 0;
                int f = wx.start[x], m = wx.count[x], o = wx.offset[x];
                for (int k = 0; k < m; k++) {
                    int w = wx.weight[o + k], i = f + k;
                    rr += r[i] * w; gg += g[i] * w; bb += b[i] * w;
                }
                dst[out + x] = 0xFF000000 | ((rr + 32768) >>> 16) << 16 | ((gg + 32768) >>> 16) << 8 | ((bb + 32768) >>> 16);
            }
        }
        return dst;
    }

    private static int[] nearest(int[] src, int sw, int sh, int tw, int th) {
        int[] dst = new int[tw * th];
        for (int y = 0; y < th; y++) {
            int sy = Math.min(sh - 1, y * sh / th);
            for (int x = 0; x < tw; x++) dst[y * tw + x] = src[sy * sw + Math.min(sw - 1, x * sw / tw)];
        }
        return dst;
    }

    /** Which source pixels (and how much of each, out of 65536) make one target pixel. Cached per size pair. */
    private record Weights(int[] start, int[] count, int[] offset, int[] weight) {
        private static final java.util.Map<Long, Weights> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

        static Weights of(int src, int dst) {
            long key = (long) src << 32 | dst;
            Weights w = CACHE.get(key);
            if (w == null) {
                if (CACHE.size() > 64) CACHE.clear();
                CACHE.put(key, w = make(src, dst));
            }
            return w;
        }

        private static Weights make(int src, int dst) {
            double ratio = src / (double) dst;
            int[] start = new int[dst], count = new int[dst], offset = new int[dst];
            int[] weight = new int[dst * ((int) Math.ceil(ratio) + 2)];
            int used = 0;
            for (int i = 0; i < dst; i++) {
                double left = i * ratio, right = Math.min(src, (i + 1) * ratio);
                int a = (int) Math.floor(left), b = Math.min(src - 1, (int) Math.ceil(right) - 1);
                start[i] = a;
                count[i] = b - a + 1;
                offset[i] = used;
                double total = right - left;
                int sum = 0, big = used;
                for (int k = a; k <= b; k++) {
                    double cover = Math.max(0, Math.min(k + 1, right) - Math.max(k, left));
                    int wt = (int) Math.round(cover / total * 65536);
                    if (wt > weight[big]) big = used;
                    weight[used++] = wt;
                    sum += wt;
                }
                weight[big] += 65536 - sum; // exactly 65536 in total
            }
            return new Weights(start, count, offset, weight);
        }
    }

    // ------------------------------------------------------------------ photos
    /** A camera photo: as sharp as the screen (up to 2560x1440), best JPEG quality. */
    public static byte[] encodeScaled(int[] argb, int srcW, int srcH) {
        return still(argb, srcW, srcH, PHOTO_W, PHOTO_H);
    }

    /** Keep fine coloured edges on stills without exceeding the existing transfer cap. */
    public static byte[] still(int[] argb, int w, int h, int maxW, int maxH) {
        byte[] data = encode(argb, w, h, maxW, maxH, .99f);
        if (data != null && data.length <= 2_500_000) return data;
        data = encode(argb, w, h, maxW, maxH, .95f);
        if (data != null && data.length <= 2_500_000) return data;
        data = encode(argb, w, h, maxW, maxH, .92f);
        return data != null && data.length <= 2_500_000 ? data : encode(argb, w, h, maxW, maxH, .85f);
    }

    /**
     * For a chat: older phones refuse photos wider or taller than 2048, so larger ones are sent as a 1920x1080
     * (best quality) copy. Smaller photos are sent unchanged.
     */
    public static byte[] forSending(byte[] jpeg) {
        if (jpeg == null) return null;
        try (var in = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
            ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
            try {
                reader.setInput(in, true, true);
                if (reader.getWidth(0) <= SEND_MAX && reader.getHeight(0) <= SEND_MAX && jpeg.length <= SEND_BYTES) return jpeg;
            } finally { reader.dispose(); }
        } catch (IOException | RuntimeException e) {
            return jpeg;
        }
        Photo p = decode("send", jpeg);
        if (p == null) return jpeg;
        // the relay takes at most 2 MB per file and a sent photo grows by 4/3 twice on the way: keep it under SEND_BYTES,
        // as sharp as that allows (first less JPEG loss, then fewer pixels)
        int[][] sizes = {{MAX_W, MAX_H, 99}, {MAX_W, MAX_H, 95}, {MAX_W, MAX_H, 92}, {MAX_W, MAX_H, 88}, {1600, 900, 90}, {1280, 720, 88}, {960, 540, 85}, {640, 360, 80}};
        byte[] best = null;
        for (int[] s : sizes) {
            byte[] d = encode(p.argb, p.width, p.height, s[0], s[1], s[2] / 100f);
            if (d == null) continue;
            best = d;
            if (d.length <= SEND_BYTES) return d;
        }
        return best != null ? best : jpeg;
    }

    // ------------------------------------------------------------------ live video
    @FunctionalInterface public interface Pixels { int read(int x, int y); }
    /** A finished video frame; height, quality and the time to read the screen are for {@link LiveControl}. */
    public record Live(Photo preview, byte[] jpeg, int height, float quality, long readNanos, long prepNanos) {}

    /** The largest outgoing preview: the own picture is only ever shown small. */
    private static final int PREVIEW_MAX = 320;
    private static final ThreadLocal<int[]> CROP = new ThreadLocal<>();

    /**
     * One video frame: the middle of the screen (16:9, or 9:16 for the selfie view), shrunk with the area filter to
     * {@code targetH} and encoded at {@code quality}. Never larger than {@code limit} bytes (quality, then size,
     * goes down if a very busy picture does not fit).
     */
    public static Live live(String key, Pixels source, int width, int height, boolean portrait, int targetH, float quality, int limit) {
        int a = portrait ? 9 : 16, b = portrait ? 16 : 9;
        int cropH = Math.min(height, width * b / a), cropW = cropH * a / b;
        if (cropW < 1 || cropH < 1) return null;
        int x0 = (width - cropW) / 2, y0 = (height - cropH) / 2;
        long readStart = System.nanoTime();
        int[] crop = CROP.get();
        if (crop == null || crop.length < cropW * cropH) CROP.set(crop = new int[cropW * cropH]);
        for (int y = 0; y < cropH; y++) {
            int o = y * cropW, row = y0 + y;
            for (int x = 0; x < cropW; x++) crop[o + x] = source.read(x0 + x, row);
        }
        return liveFrom(key, crop, cropW, cropH, portrait, targetH, quality, limit, System.nanoTime() - readStart);
    }

    /**
     * The screen bytes the graphics card handed over (RGBA, bottom row first, as it keeps them) as ARGB pixels with
     * the top row first. Reuses {@code into} when it is big enough.
     */
    public static int[] fromGpu(byte[] rgba, int w, int h, int[] into) {
        return fromGpu(rgba, w, 0, w, h, into);
    }

    public static int[] fromGpu(byte[] rgba, int stride, int x0, int w, int h, int[] into) {
        int[] px = into != null && into.length >= w * h ? into : new int[w * h];
        for (int y = 0; y < h; y++) {
            int i = ((h - 1 - y) * stride + x0) * 4, o = y * w;
            for (int x = 0; x < w; x++, i += 4)
                px[o + x] = 0xFF000000 | (rgba[i] & 255) << 16 | (rgba[i + 1] & 255) << 8 | (rgba[i + 2] & 255);
        }
        return px;
    }

    /** The frame from the graphics card's bytes of the cut-out ({@code cropW} x {@code cropH}, 16:9 or 9:16). */
    public static Live liveFromGpu(String key, byte[] rgba, int cropW, int cropH, boolean portrait, int targetH, float quality, int limit) {
        return liveFromGpu(key, rgba, cropW, 0, cropW, cropH, portrait, targetH, quality, limit);
    }

    /** The cut-out is {@code cropW} pixels of rows that are {@code stride} pixels wide, from {@code x0}. */
    public static Live liveFromGpu(String key, byte[] rgba, int stride, int x0, int cropW, int cropH, boolean portrait, int targetH, float quality, int limit) {
        int a = portrait ? 9 : 16, b = portrait ? 16 : 9;
        int h = Math.max(1, Math.min(targetH, cropH)), w = Math.max(1, h * a / b);
        long t0 = System.nanoTime();
        int[] pixels = w == cropW && h == cropH ? fromGpu(rgba, stride, x0, cropW, cropH, null) : scaleGpu(rgba, stride, x0, cropW, cropH, w, h);
        return finish(key, pixels, w, h, portrait, quality, limit, 0, System.nanoTime() - t0);
    }

    /** The frame from an already cut-out picture ({@code cropW} x {@code cropH}, 16:9 or 9:16). */
    public static Live liveFrom(String key, int[] crop, int cropW, int cropH, boolean portrait, int targetH, float quality, int limit, long readNanos) {
        int a = portrait ? 9 : 16, b = portrait ? 16 : 9;
        int h = Math.max(1, Math.min(targetH, cropH)), w = Math.max(1, h * a / b);
        long scaleStart = System.nanoTime();
        int[] pixels = w == cropW && h == cropH ? java.util.Arrays.copyOf(crop, cropW * cropH) : scale(crop, cropW, cropH, w, h);
        return finish(key, pixels, w, h, portrait, quality, limit, readNanos, readNanos + System.nanoTime() - scaleStart);
    }

    /** JPEG and preview of the finished pixels. {@code prepNanos}: reading + shrinking (about the same for every size). */
    private static Live finish(String key, int[] pixels, int w, int h, boolean portrait, float quality, int limit, long readNanos, long prepNanos) {
        int a = portrait ? 9 : 16, b = portrait ? 16 : 9;
        float used = quality;
        byte[] bytes = encode(pixels, w, h, w, h, quality);
        if (bytes != null && bytes.length > limit) bytes = encode(pixels, w, h, w, h, used = Math.min(quality, .78f));
        for (int tries = 0; bytes != null && bytes.length > limit && tries < 4; tries++) {
            int nh = Math.max(180, (int) (h * Math.sqrt(limit / (double) bytes.length) * .92)), nw = Math.max(1, nh * a / b);
            int[] smaller = scale(pixels, w, h, nw, nh);
            bytes = encode(smaller, nw, nh, nw, nh, used = .78f);
            pixels = smaller; w = nw; h = nh;
            if (nh <= 180) break;
        }
        if (bytes == null || bytes.length > limit) return null;
        int ph = Math.min(h, PREVIEW_MAX * b / Math.max(a, b)), pw = Math.max(1, ph * a / b);
        int[] thumb = scale(pixels, w, h, pw, ph);
        return new Live(new Photo(key, pw, ph, thumb), bytes, h, used, readNanos, prepNanos);
    }

    /** Older entry point (tests): Full HD at the former quality. */
    public static Live live(String key, Pixels source, int width, int height, boolean portrait, int cap) {
        return live(key, source, width, height, portrait, cap, .88f, de.testo.packmixer.phone.net.VideoPackets.LIMIT);
    }

    /** Hysteresis prevents a quality change on each frame. Kept for the older call path and tests. */
    public static final class LiveRate {
        private int height = 1080, slow, fast;
        public int height() { return height; }
        public void reset() { height = 1080; slow = fast = 0; }
        public void sample(long elapsed, int bytes) {
            long cost = Math.max(elapsed, bytes * 250L);
            slow = cost > 44_000_000L ? slow + 1 : 0;
            fast = cost < 25_000_000L ? fast + 1 : 0;
            if (slow >= 5) { height = height == 1080 ? 900 : height == 900 ? 720 : 540; slow = 0; }
            if (fast >= 45) { height = height == 540 ? 720 : height == 720 ? 900 : 1080; fast = 0; }
        }
    }

    public static byte[] encodeHD(int[] pixels, int w, int h) {
        int limit = de.testo.packmixer.phone.net.VideoPackets.LIMIT;
        byte[] data = encode(pixels, w, h, w, h, .88f);
        if (data == null || data.length <= limit) return data;
        if (data.length <= limit * 1.18) {
            data = encode(pixels, w, h, w, h, .86f);
            if (data != null && data.length <= limit) return data;
        }
        int target = data.length < limit * 1.35 ? h : Math.min(h, (int) (h * Math.sqrt((double) limit / data.length)));
        data = encode(pixels, w, h, w, Math.max(1, target), .76f);
        if (data != null && data.length <= limit) return data;
        if (target > 540) {
            data = encode(pixels, w, h, w, Math.min(720, target * 4 / 5), .72f);
            if (data != null && data.length <= limit) return data;
        }
        data = encode(pixels, w, h, w, Math.min(h, 360), .65f);
        return data != null && data.length <= limit ? data : null;
    }

    public static byte[] encodeVideo(int[] pixels, int width, int height) {
        for (float q : new float[]{.87f, .74f, .56f}) {
            byte[] data = encode(pixels, width, height, 405, 720, q);
            if (data != null && data.length <= de.testo.packmixer.phone.net.VideoPackets.LEGACY_LIMIT) return data;
        }
        return encode(pixels, width, height, 270, 480, .65f);
    }

    // ------------------------------------------------------------------ JPEG
    /** One JPEG writer per thread (looking one up for every frame costs time). */
    private static final ThreadLocal<ImageWriter> WRITER = ThreadLocal.withInitial(() -> ImageIO.getImageWritersByFormatName("jpeg").next());

    public static byte[] encode(int[] argb, int srcW, int srcH, int maxW, int maxH, float quality) {
        float s = Math.min(1f, Math.min(maxW / (float) srcW, maxH / (float) srcH));
        int w = Math.max(1, Math.round(srcW * s)), h = Math.max(1, Math.round(srcH * s));
        int[] px = w == srcW && h == srcH ? argb : scale(argb, srcW, srcH, w, h);
        // BGR bytes: the JPEG writer takes these straight away (about twice as fast as int pixels)
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
        byte[] bgr = ((DataBufferByte) out.getRaster().getDataBuffer()).getData();
        for (int i = 0, j = 0, n = w * h; i < n; i++, j += 3) {
            int p = px[i];
            bgr[j] = (byte) p; bgr[j + 1] = (byte) (p >> 8); bgr[j + 2] = (byte) (p >> 16);
        }
        ImageWriter writer = WRITER.get();
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(4096, w * h / 4));
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            try (ImageOutputStream ios = new javax.imageio.stream.MemoryCacheImageOutputStream(bos)) {
                writer.setOutput(ios);
                javax.imageio.metadata.IIOMetadata meta = null;
                if (quality >= .97f) {
                    // no colour subsampling: sharp coloured edges (text, ores, particles)
                    meta = writer.getDefaultImageMetadata(javax.imageio.ImageTypeSpecifier.createFromRenderedImage(out), param);
                    String format = meta.getNativeMetadataFormatName();
                    var root = (javax.imageio.metadata.IIOMetadataNode) meta.getAsTree(format);
                    var components = root.getElementsByTagName("componentSpec");
                    for (int i = 0; i < components.getLength(); i++) {
                        var c = (javax.imageio.metadata.IIOMetadataNode) components.item(i);
                        c.setAttribute("HsamplingFactor", "1");
                        c.setAttribute("VsamplingFactor", "1");
                    }
                    meta.setFromTree(format, root);
                }
                writer.write(null, new IIOImage(out, null, meta), param);
            } finally {
                writer.reset();
            }
            return bos.toByteArray();
        } catch (IOException | RuntimeException e) {
            WRITER.remove();
            return null;
        }
    }
}
