package de.testo.packmixer.phone.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;
import java.util.function.Consumer;

/**
 * Default phone microphone, 48 kHz mono, 20 ms frames. Snap uses a separate instance only during an explicitly started private recording.
 */
public final class MicCapture {
    private static final AudioFormat FORMAT = new AudioFormat(48_000f, 16, 1, true, false);
    private static final int FRAME = 960;

    private volatile boolean running;
    private Thread thread;
    private volatile TargetDataLine line;

    /** Starts the microphone. False if there is none or it is in use. */
    public synchronized boolean start(Consumer<short[]> onFrame) {
        if (running) return true;
        try {
            line = AudioSystem.getTargetDataLine(FORMAT);
            line.open(FORMAT, FRAME * 2 * 4);
            line.start();
        } catch (Exception | LinkageError e) {
            if (line != null) try { line.close(); } catch (RuntimeException ignored) {}
            line = null;
            return false;
        }
        running = true;
        TargetDataLine l = line;
        thread = new Thread(() -> {
            byte[] buf = new byte[FRAME * 2];
            try { while (running && line==l) {
                int n = 0;
                while (running && line==l && n < buf.length) {
                    int r = l.read(buf, n, buf.length - n);
                    if (r <= 0) break;
                    n += r;
                }
                if (n < buf.length || !running || line!=l) break;
                short[] pcm = new short[FRAME];
                for (int i = 0; i < FRAME; i++) pcm[i] = (short) ((buf[2 * i] & 0xFF) | (buf[2 * i + 1] << 8));
                try {
                    onFrame.accept(pcm);
                } catch (RuntimeException ignored) {
                }
            }
            } catch (RuntimeException lost) { /* device disconnected */ }
            finally { synchronized (this) { if(line==l)stop(); } }
        }, "Testo-Phone-Mic");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public synchronized void stop() {
        running = false;
        if (line != null) {
            try {
                try { line.stop(); } finally { line.close(); }
            } catch (RuntimeException ignored) {
            }
        }
        line = null;
        thread = null;
    }

    public boolean isRunning() {
        return running;
    }
}
