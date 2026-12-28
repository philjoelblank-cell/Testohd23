package de.testo.packmixer.phone.ui;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Photos are drawn pixel for pixel: a big photo squeezed into a small spot on the screen looks jagged and flickers.
 * So a photo is shown from a copy that is (almost exactly) as big as the spot – made with the area filter, once,
 * in the background. Sizes go in steps of about 19 %, so a moving phone needs only a few copies.
 */
public final class PhotoLevels {
    /** 2^(1/4): each step is about 19 % smaller. */
    private static final double STEP = Math.pow(2, .25);
    private static final int MAX = 40;
    private static final Map<String, Photo> READY = new ConcurrentHashMap<>();
    private static final Set<String> MAKING = ConcurrentHashMap.newKeySet();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Testo-Phone-Photo-Sizes");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** The copy of {@code p} for a spot of {@code shownW} x {@code shownH} real screen pixels (or p itself). */
    public static Photo forDisplay(Photo p, int shownW, int shownH) {
        if (p == null || shownW <= 0 || shownH <= 0) return p;
        if (p.width <= shownW * 1.2 && p.height <= shownH * 1.2) return p; // about as big already
        int level = (int) Math.floor(Math.log(Math.min(p.width / (double) shownW, p.height / (double) shownH)) / Math.log(STEP));
        if (level <= 0) return p;
        String key = p.key + "@" + level;
        Photo done = READY.get(key);
        if (done != null) return done;
        if (MAKING.add(key)) {
            WORKER.execute(() -> {
                try {
                    double f = Math.pow(STEP, level);
                    int w = Math.max(1, (int) Math.round(p.width / f)), h = Math.max(1, (int) Math.round(p.height / f));
                    if (READY.size() >= MAX) {
                        Iterator<String> it = READY.keySet().iterator();
                        if (it.hasNext()) { it.next(); it.remove(); }
                    }
                    READY.put(key, new Photo(key, w, h, Photo.scale(p.argb, p.width, p.height, w, h)));
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // drawn from the full photo meanwhile
                } finally {
                    MAKING.remove(key);
                }
            });
        }
        // meanwhile: the nearest finished bigger copy, else the photo itself
        for (int l = level - 1; l > 0; l--) {
            Photo near = READY.get(p.key + "@" + l);
            if (near != null) return near;
        }
        return p;
    }

    private PhotoLevels() {
    }
}
