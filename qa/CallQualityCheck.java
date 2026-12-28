package de.testo.packmixer.phone;

import de.testo.packmixer.phone.net.CallLink;
import de.testo.packmixer.phone.net.VideoPackets;
import de.testo.packmixer.phone.ui.Photo;
import static de.testo.packmixer.phone.PhoneCheck.*;

import javax.imageio.ImageIO;
import java.io.File;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A whole call over the loopback line, like GameVideo does it in the game: frames made on the video threads with
 * the size/quality/rate LiveControl picks, sent over CallLink (optionally with a slower pretend internet line),
 * decoded by the other phone at the size it is shown. Prints frames a second and the picture quality (PSNR) of what
 * the other player sees, compared with drawing the full frame pixel for pixel like before.
 */
public class CallQualityCheck {
    static double psnr(int[] a, int[] b, int n) {
        double sum = 0;
        for (int i = 0; i < n; i++) for (int c = 0; c <= 16; c += 8) {
            int d = ((a[i] >> c) & 255) - ((b[i] >> c) & 255);
            sum += d * d;
        }
        return 10 * Math.log10(65025.0 * n * 3 / Math.max(1, sum));
    }

    public static void main(String[] args) throws Exception {
        var img = ImageIO.read(new File(args[0]));
        int W = img.getWidth(), H = img.getHeight();
        int[] screen = img.getRGB(0, 0, W, H, null, 0, W);
        // what the graphics card hands over: RGBA, bottom row first
        byte[] gpu = new byte[W * H * 4];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int p = screen[y * W + x], i = ((H - 1 - y) * W + x) * 4;
            gpu[i] = (byte) (p >> 16); gpu[i + 1] = (byte) (p >> 8); gpu[i + 2] = (byte) p; gpu[i + 3] = (byte) 255;
        }
        int dispW = 640, dispH = 360; // the HUD tile on a 1080p screen at GUI scale 3 is about this big
        int[] ideal = Photo.scale(screen, W, H, dispW, dispH);
        int seconds = args.length > 1 ? Integer.parseInt(args[1]) : 6;
        double[] lines = {0, 40e6, 20e6, 10e6};

        FaceTimeService.loopbackOnly = true;
        var a = phone("TestA");
        var b = phone("TestB");
        try {
            waitUntil(() -> a.user(b.me().id) != null && b.user(a.me().id) != null, "directory");
            a.addContact("TestB", PhoneCheck::done);
            b.addContact("TestA", PhoneCheck::done);
            for (double line : lines) {
                CallLink.testLineBits = line;
                a.startCall(b.me().id, PhoneCheck::done);
                waitUntil(() -> b.callState() == FaceTimeService.CallState.INCOMING, "ringing");
                b.acceptCall();
                waitUntil(() -> a.videoReady() && b.videoReady(), "ready");
                a.changeCamera(true, false); // gameplay, not the selfie view
                require(a.hd, "hd call");
                var live = a.live;
                AtomicInteger inFlight = new AtomicInteger();
                AtomicLong published = new AtomicLong();
                AtomicInteger made = new AtomicInteger();
                long start = System.nanoTime(), until = start + seconds * 1_000_000_000L, next = 0, serial = 0;
                int received = 0, warm = 0;
                Photo last = null;
                var heights = new TreeMap<Integer, Integer>();
                double quality = 0;
                int scored = 0;
                long shown = 0;
                while (System.nanoTime() < until) {
                    long now = System.nanoTime();
                    if (now - shown > 100_000_000L) { b.noteVideoSize(dispW, dispH); shown = now; }
                    Runnable task = main.poll();
                    if (task != null) { task.run(); continue; }
                    var frame = b.remoteFrame();
                    if (frame != null && frame != last) {
                        last = frame;
                        if (now - start > 2_000_000_000L) { // after the first two seconds (the line found its speed)
                            received++;
                            if (frame.width == dispW && frame.height == dispH && scored < 40) {
                                quality += psnr(frame.argb, ideal, dispW * dispH); scored++;
                            }
                        } else warm++;
                    }
                    if (now < next || inFlight.get() >= live.threads()) { java.util.concurrent.locks.LockSupport.parkNanos(300_000); continue; }
                    live.decide(a.videoRate(), 1080, false, 0, now);
                    long interval = live.interval();
                    next = Math.max(next, now - interval / 2) + interval;
                    int targetH = live.height();
                    float q = live.quality();
                    long ticket = ++serial;
                    int epoch = a.videoEpoch();
                    inFlight.incrementAndGet();
                    live.pool().execute(() -> {
                        long t0 = System.nanoTime();
                        var l = Photo.liveFromGpu("live-l-" + ticket, gpu, W, H, false, targetH, q, VideoPackets.LIMIT);
                        long enc = System.nanoTime() - t0;
                        main.add(() -> {
                            inFlight.decrementAndGet();
                            if (l == null || ticket <= published.get()) return;
                            published.set(ticket);
                            made.incrementAndGet();
                            if (System.nanoTime() - start > 2_000_000_000L) heights.merge(l.height(), 1, Integer::sum);
                            live.sample(l.height(), false, l.quality(), l.jpeg().length, l.prepNanos(), enc);
                            a.publishFrame(epoch, l.preview(), l.jpeg());
                        });
                    });
                }
                double secs = seconds - 2;
                System.out.printf("CALL line=%s threads=%d sent=%.1f fps received=%.1f fps heights=%s last=%s rate=%.1f Mbit/s quality at %dx%d: %.2f dB%n",
                        line == 0 ? "unlimited" : (int) (line / 1e6) + " Mbit/s", live.threads(), made.get() / (double) seconds,
                        received / secs, heights, live.label(), a.videoRate() / 1e6, dispW, dispH, scored == 0 ? 0 : quality / scored);
                require(received > 0, "no frames over " + line);
                a.endCall();
                waitUntil(() -> a.callState() == FaceTimeService.CallState.IDLE && b.callState() == FaceTimeService.CallState.IDLE, "ended");
                Thread.sleep(300);
            }
            CallLink.testLineBits = 0;
            // the same frame drawn the old way: full 720p picture, every screen pixel picks one picture pixel
            int[] old720 = Photo.scale(screen, W, H, 1280, 720);
            byte[] jpg = Photo.encode(old720, 1280, 720, 1280, 720, .88f);
            Photo full = Photo.decode("old", jpg);
            int[] nearest = new int[dispW * dispH];
            for (int y = 0; y < dispH; y++) for (int x = 0; x < dispW; x++) nearest[y * dispW + x] = full.argb[(y * full.height / dispH) * full.width + x * full.width / dispW];
            Photo fit = Photo.decodeFit("new", jpg, 1920, 1920, dispW, dispH);
            System.out.printf("DISPLAY 720p frame shown at %dx%d: pixel-for-pixel %.2f dB -> area filter %.2f dB%n",
                    dispW, dispH, psnr(nearest, ideal, dispW * dispH), psnr(fit.argb, ideal, dispW * dispH));
        } finally {
            a.stop();
            b.stop();
        }
    }
}
