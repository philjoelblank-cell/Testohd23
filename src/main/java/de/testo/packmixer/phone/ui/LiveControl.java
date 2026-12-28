package de.testo.packmixer.phone.ui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Picks size, JPEG quality and frame rate of the shared gameplay for what the internet line and the PC can carry
 * right now: smooth first (up to 60 frames a second), then as sharp as the rest allows (up to 1080p).
 * <p>
 * It learns from every frame: how many bytes a picture of this game needs per pixel and how long the PC takes for
 * one. The line's speed comes from the call (frames the other phone confirmed, see CallLink).
 */
public final class LiveControl {
    public static final int MAX_FPS = 60;
    /** Goals in turn: this many frames a second at this height at least (see {@link #decide}). */
    private static final double[] GOAL_FPS = {60, 48, 40, 30, 24};
    private static final int[] GOAL_HEIGHT = {720, 720, 630, 540, 450};
    private static final int[] HEIGHTS = {1080, 900, 810, 720, 630, 540, 450, 360};
    private static final float[] QUALITY = {.92f, .88f, .84f, .80f};
    /** Bytes of a frame at each quality, compared to .88 (measured on game frames). */
    private static final double[] SIZE = {1.24, 1.0, .86, .76};

    private final int threads;
    private final ExecutorService pool;
    private double bytesPerPixel = .11;  // at quality .88; a busy forest frame needs about this
    private double nanosPerPixel = 30;   // per output pixel: JPEG (one thread)
    private double prepNanos = 12e6;     // reading and shrinking the screen picture: about the same for every size
    private boolean measured;
    private int height = 720, fps = 30, upVotes;
    private float quality = .88f;
    private long decidedAt;
    /** When the last frames went out (frames a second for the call screen). */
    private final java.util.ArrayDeque<Long> sent = new java.util.ArrayDeque<>();

    public LiveControl() {
        int cores = Runtime.getRuntime().availableProcessors();
        threads = Math.max(1, Math.min(3, (cores - 2) / 2));
        AtomicInteger n = new AtomicInteger();
        pool = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "Testo-Phone-Video-" + n.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
        ((ThreadPoolExecutor) pool).allowCoreThreadTimeOut(true);
    }

    /** Frames that may be encoded at the same time (one per encoder thread). */
    public int threads() { return threads; }
    public ExecutorService pool() { return pool; }
    public synchronized int height() { return height; }
    public synchronized float quality() { return quality; }
    public synchronized int fps() { return fps; }
    public synchronized long interval() { return 1_000_000_000L / Math.max(1, fps); }

    public synchronized void reset() {
        height = 720; fps = 30; quality = .88f; upVotes = 0; decidedAt = 0;
    }

    private static double rel(float q) {
        for (int i = 0; i < QUALITY.length; i++) if (Math.abs(QUALITY[i] - q) < .005f) return SIZE[i];
        return q >= .9f ? 1.2 : q >= .86f ? 1.0 : q >= .82f ? .86 : .7;
    }

    /** After every encoded frame: its height, quality, size and the time it took. */
    /** {@code prepTime}: reading + shrinking, {@code totalTime}: the whole frame (both on one video thread). */
    public synchronized void sample(int h, boolean portrait, float q, int bytes, long prepTime, long totalTime) {
        double px = (double) h * (portrait ? h * 9 / 16 : h * 16 / 9);
        if (px < 1 || bytes <= 0) return;
        long now = System.nanoTime();
        sent.addLast(now);
        while (!sent.isEmpty() && now - sent.peekFirst() > 1_000_000_000L) sent.pollFirst();
        double bpp = bytes / px / rel(q), npp = Math.max(1, totalTime - prepTime) / px;
        if (!measured) {
            bytesPerPixel = bpp; nanosPerPixel = npp; prepNanos = prepTime; measured = true;
            return;
        }
        bytesPerPixel += (bpp - bytesPerPixel) * .2;
        nanosPerPixel += (npp - nanosPerPixel) * .15;
        prepNanos += (prepTime - prepNanos) * .15;
    }

    /**
     * Decides again (at most twice a second). {@code lineBits} is what the line carries per second for video,
     * {@code maxHeight} the height of the screen picture.
     */
    public synchronized void decide(double lineBits, int maxHeight, boolean portrait, long now) {
        decide(lineBits, maxHeight, portrait, 0, now);
    }

    /** {@code fixed} > 0: always this height ("Auto-Qualität" off), only quality and frame rate adapt. */
    public synchronized void decide(double lineBits, int maxHeight, boolean portrait, int fixed, long now) {
        if (now - decidedAt < 500_000_000L) return;
        decidedAt = now;
        double budget = lineBits / 8 * .85; // bytes a second, some room for sound and retries
        int[] heights = fixed > 0 ? new int[]{fixed} : HEIGHTS;
        double[][] rates = new double[heights.length][QUALITY.length];
        double most = 0;
        for (int k = 0; k < heights.length; k++) {
            int hh = heights[k];
            if (fixed <= 0 && hh > Math.max(360, maxHeight)) continue;
            double px = (double) hh * (portrait ? hh * 9 / 16 : hh * 16 / 9);
            double cpu = threads * 1e9 / (prepNanos + nanosPerPixel * px);
            for (int i = 0; i < QUALITY.length; i++) {
                rates[k][i] = Math.min(MAX_FPS, Math.min(budget / (bytesPerPixel * SIZE[i] * px), cpu));
                most = Math.max(most, rates[k][i]);
            }
        }
        // Smooth and sharp together: the sharpest choice that reaches the first goal it can –
        // 60 fps at 720p+, 48 fps at 720p+, 40 at 630p+, 30 at 540p+, 24 at 450p+, else the fastest.
        int h = heights[heights.length - 1]; float q = QUALITY[QUALITY.length - 1]; double f = Math.max(10, most);
        boolean found = false;
        search:
        for (int t = 0; t < GOAL_FPS.length; t++)
            for (int k = 0; k < heights.length; k++) {
                if (fixed <= 0 && heights[k] < GOAL_HEIGHT[t]) break;
                for (int i = 0; i < QUALITY.length; i++)
                    if (rates[k][i] > 0 && rates[k][i] >= GOAL_FPS[t] - .01) {
                        h = heights[k]; q = QUALITY[i]; f = rates[k][i]; found = true;
                        break search;
                    }
            }
        if (!found) {
            for (int k = heights.length - 1; k >= 0; k--)
                for (int i = QUALITY.length - 1; i >= 0; i--)
                    if (rates[k][i] >= most * .95) { h = heights[k]; q = QUALITY[i]; f = rates[k][i]; }
        }
        if (fixed > 0) upVotes = 0;
        else if (h > height) {
            // sharper only when it held for a second, and one step at a time (no flickering between sizes)
            if (++upVotes < 2) { h = height; q = quality; f = rateOf(heights, rates, h, q, f); }
            else { upVotes = 0; h = nextUp(height, h); f = rateOf(heights, rates, h, q, f); }
        } else upVotes = 0;
        height = h;
        quality = q;
        fps = (int) Math.max(10, Math.min(MAX_FPS, Math.floor(f)));
    }

    private static double rateOf(int[] heights, double[][] rates, int h, float q, double fallback) {
        for (int k = 0; k < heights.length; k++) if (heights[k] == h)
            for (int i = 0; i < QUALITY.length; i++) if (QUALITY[i] == q && rates[k][i] > 0) return rates[k][i];
        return fallback;
    }

    private static int nextUp(int from, int to) {
        for (int i = HEIGHTS.length - 1; i >= 0; i--) if (HEIGHTS[i] > from) return Math.min(HEIGHTS[i], to);
        return to;
    }

    /** For the call screen: "720p · 60 fps". */
    public synchronized String label() {
        long now = System.nanoTime();
        while (!sent.isEmpty() && now - sent.peekFirst() > 1_000_000_000L) sent.pollFirst();
        return height + "p · " + sent.size() + " fps";
    }
}
