package de.philjoel.packmixer.phone.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/** Plays the call partner's voice: 48 kHz, 16 bit, mono, with a small jitter buffer. */
public final class PcmPlayer {
    private static final AudioFormat FORMAT = new AudioFormat(48_000f, 16, 1, true, false);
    private static final int PREBUFFER_FRAMES = 3;   // 60 ms
    private static final int MAX_QUEUED_FRAMES = 12;  // 240 ms, older frames are dropped

    private final ArrayBlockingQueue<short[]> queue = new ArrayBlockingQueue<>(MAX_QUEUED_FRAMES + 4);
    private final IntSupplier volumePercent;
    private volatile boolean running;
    private Thread thread;

    public PcmPlayer(IntSupplier volumePercent) { this.volumePercent = volumePercent; }

    public synchronized void start() {
        if (running) return;
        running = true;
        queue.clear();
        thread = new Thread(this::run, "FaceTime-Audio");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        if (thread != null) thread.interrupt();
        thread = null;
        queue.clear();
    }

    /** Called from the network thread. */
    public void push(short[] pcm) {
        if (!running || pcm == null || pcm.length == 0) return;
        while (queue.size() >= MAX_QUEUED_FRAMES) queue.poll();
        queue.offer(pcm);
    }

    private void run() {
        SourceDataLine line = null;
        try {
            line = AudioSystem.getSourceDataLine(FORMAT);
            line.open(FORMAT, 48_000 / 10 * 2); // 100 ms device buffer
            line.start();
            byte[] out = new byte[960 * 2];
            boolean primed = false;
            while (running) {
                if (!primed) {
                    if (queue.size() < PREBUFFER_FRAMES) { Thread.sleep(5); continue; }
                    primed = true;
                }
                short[] pcm = queue.poll(200, TimeUnit.MILLISECONDS);
                if (pcm == null) { primed = false; continue; } // partner stopped talking
                float gain = volumePercent.getAsInt() / 100f;
                if (out.length < pcm.length * 2) out = new byte[pcm.length * 2];
                for (int i = 0; i < pcm.length; i++) {
                    int s = Math.round(pcm[i] * gain);
                    s = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, s));
                    out[i * 2] = (byte) s;
                    out[i * 2 + 1] = (byte) (s >> 8);
                }
                line.write(out, 0, pcm.length * 2);
            }
        } catch (InterruptedException ignored) {
            // stopped
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            running = false;
        } finally {
            if (line != null) {
                line.stop();
                line.close();
            }
        }
    }
}
