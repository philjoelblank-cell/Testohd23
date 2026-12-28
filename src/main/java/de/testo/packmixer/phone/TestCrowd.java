package de.testo.packmixer.phone;

import de.testo.packmixer.phone.audio.VoiceBackend;
import de.testo.packmixer.phone.net.Relay;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.ui.Photo;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Only for the headless test client: a few more phones in the same game (on the in-memory relay), so groups and
 * group calls can be shown with real screens. They answer calls by themselves and send a picture back.
 */
public final class TestCrowd {
    public final List<FaceTimeService> phones = new ArrayList<>();
    private final FaceTimeService host;
    private int frame;
    private volatile boolean running = true;

    public TestCrowd(FaceTimeService host, Executor main, String... names) throws java.io.IOException {
        if (!Boolean.getBoolean("testohd.autotest") || host.me() == null) throw new IllegalStateException("test only");
        this.host = host;
        FaceTimeService.loopbackOnly = true; // calls stay on this machine
        VoiceBackend quiet = new VoiceBackend() {
            public boolean isAvailable() { return true; }
            public boolean isMicrophoneActive() { return true; }
            public Codec newCodec() { return new Codec() {
                public byte[] encode(short[] value) { return new byte[10]; }
                public short[] decode(byte[] encoded) { return new short[960]; }
                public void close() {}
            }; }
        };
        for (String n : names) {
            var s = new FaceTimeService(main, new Store(Files.createTempDirectory("testo-crowd")), quiet, new Relay.Memory(),
                    q -> CompletableFuture.completedFuture(null));
            s.start(UUID.randomUUID(), n);
            phones.add(s);
        }
        Thread.startVirtualThread(() -> { // they act by themselves, on the game thread like the real phone
            while (running) {
                main.execute(() -> { if (running) tick(); });
                try { Thread.sleep(50); } catch (InterruptedException e) { return; }
            }
        });
    }

    /** Everyone has seen everyone in the directory. */
    public boolean ready() {
        for (var p : phones) {
            if (p.me() == null || host.user(p.me().id) == null || p.user(host.me().id) == null) return false;
            for (var q : phones) if (q != p && p.user(q.me().id) == null) return false;
        }
        return true;
    }

    /** The host adds them all as contacts, they add the host. */
    public void befriend() {
        for (var p : phones) {
            host.addContact(p.me().username, e -> {});
            p.addContactById(host.me().id, e -> {});
        }
        online();
    }

    /** Everyone counts as online (the directory would take a minute). */
    public void online() {
        for (var p : phones) {
            host.user(p.me().id).online = true;
            for (var q : phones) if (q != p) p.user(q.me().id).online = true;
            p.user(host.me().id).online = true;
        }
    }

    public List<Long> ids() {
        List<Long> l = new ArrayList<>();
        for (var p : phones) l.add(p.me().id);
        return l;
    }

    /** About 20 times a second: they pick up group calls and send a picture of the game back (the host's own, as they see it). */
    private void tick() {
        frame++;
        for (int i = 0; i < phones.size(); i++) {
            var p = phones.get(i);
            if (p.callState() == FaceTimeService.CallState.INCOMING && p.callGroup() != null) p.acceptCall();
            if (p.callState() != FaceTimeService.CallState.ACTIVE || frame % 3 != i % 3) continue;
            Photo seen = null;
            for (var e : p.remoteFrames()) if (e.getKey().id == host.me().id && e.getValue() != null) seen = e.getValue();
            int w = 480, h = 270;
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int c;
                    if (seen != null && seen.argb != null) { // the host's picture, mirrored for the second phone
                        int sx = Math.min(seen.width - 1, x * seen.width / w), sy = Math.min(seen.height - 1, y * seen.height / h);
                        if (i % 2 == 1) sx = seen.width - 1 - sx;
                        c = seen.argb[sy * seen.width + sx];
                    } else c = y < h / 2 ? 0xFF000000 | (120 + y / 3) << 16 | (170 + y / 4) << 8 | 255 : 0xFF000000 | 70 << 16 | (140 - (y - h / 2) / 3) << 8 | 50;
                    if (x < 14 || y < 14 || x >= w - 14 || y >= h - 14) c = i % 2 == 0 ? 0xFFE8302A : 0xFF2A6CE8; // red / blue frame: who is who
                    px[y * w + x] = c;
                }
            byte[] jpeg = Photo.encode(px, w, h, w, h, .9f);
            p.publishFrame(p.videoEpoch(), new Photo("crowd" + i + "-" + frame, 32, 18, new int[32 * 18]), jpeg);
        }
    }

    public void stop() {
        running = false;
        for (var p : phones) { p.endCall(); p.stop(); }
        FaceTimeService.loopbackOnly = false;
    }
}
