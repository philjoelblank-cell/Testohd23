package de.testo.packmixer;

import de.testo.packmixer.mixin.LoadingOverlayAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;

/**
 * Minecraft's loading screen always takes one second to appear and two to go away, however fast the textures were
 * loaded. When this mod puts packs in, it only stays as long as there is really something to load.
 */
final class QuickReload {
	/** Test: switched off = Minecraft's own times. */
	static boolean enabled = true;
	private static boolean ours, in, out;
	private static long started;

	/** Called right before this mod reloads the textures. */
	static void start() {
		ours = true;
		in = out = false;
		started = System.nanoTime();
	}

	static void tick(Minecraft mc) {
		if (!ours) return;
		if (!(mc.gui.overlay() instanceof LoadingOverlay o)) {
			if (System.nanoTime() - started > 500_000_000L || in) {
				ours = false;
				if (in) PackMixerClient.LOGGER.info("Testo Styles: textures reloaded in {} ms", (System.nanoTime() - started) / 1_000_000);
			}
			return;
		}
		LoadingOverlayAccessor a = (LoadingOverlayAccessor) o;
		if (!in && a.testohd$fadeInStart() > -1) {
			in = true;
			if (enabled) a.testohd$fadeInStart(a.testohd$fadeInStart() - 900);
		}
		if (!out && a.testohd$fadeOutStart() > -1) {
			out = true;
			if (enabled) a.testohd$fadeOutStart(a.testohd$fadeOutStart() - 1700);
		}
	}

	private QuickReload() {
	}
}
