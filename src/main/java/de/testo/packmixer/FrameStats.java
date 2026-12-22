package de.testo.packmixer;

import java.util.ArrayList;
import java.util.List;

/** Frame time measurement for the menu performance test (off unless the test records). */
final class FrameStats {
	private static String phase;
	private static long last;
	private static final List<Double> frames = new ArrayList<>();

	private FrameStats() {
	}

	/** Called at the start of every menu frame. */
	static void frame() {
		if (phase == null) return;
		long now = System.nanoTime();
		if (last != 0) frames.add((now - last) / 1e6);
		last = now;
	}

	static void start(String name) {
		phase = name;
		last = 0;
		frames.clear();
	}

	static void stop() {
		if (phase == null) return;
		List<Double> f = new ArrayList<>(frames);
		f.sort(Double::compare);
		int n = f.size();
		double sum = 0;
		int hitches = 0;
		for (double d : f) {
			sum += d;
			if (d > 100) hitches++;
		}
		PackMixerClient.LOGGER.info("autotest: PERF {} frames={} avg={}ms ({} fps) p95={}ms max={}ms hitches>100ms={}", phase, n,
				n == 0 ? 0 : Math.round(sum / n * 10) / 10.0, n == 0 ? 0 : Math.round(10000 * n / sum) / 10.0, n == 0 ? 0 : Math.round(f.get((int) (n * 0.95))), n == 0 ? 0 : Math.round(f.get(n - 1)), hitches);
		phase = null;
	}
}
