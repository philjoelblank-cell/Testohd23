package de.testo.packmixer;

import de.testo.packmixer.mixin.LoadingOverlayAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;

/**
 * Minecraft's loading screen always takes one second to appear and two to go away, however fast the textures were
 * loaded. When this mod puts packs in, it only stays as long as there is really something to load.
 */
public final class QuickReload {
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

	/** True only while the reload of this mod is being started and no pack of it has fonts (now or before). */
	private static boolean keepFonts, hadFonts = true;

	public static boolean keepFonts() {
		return keepFonts;
	}

	/** Starts the reload; everything asks {@link #keepFonts()} while it is being set up. */
	static void run(java.nio.file.Path pack, Runnable reload) {
		boolean fonts = java.nio.file.Files.exists(pack.resolve("assets/minecraft/font")) || java.nio.file.Files.exists(pack.resolve("assets/minecraft/textures/font"));
		// the first time it is not known what the game started with, so the fonts are only kept if there are none on both sides
		keepFonts = enabled && !fonts && !hadFonts;
		hadFonts = fonts;
		start();
		try {
			reload.run();
		} finally {
			keepFonts = false;
		}
	}

	/** At the start of the game: whether the pack it started with has fonts. */
	static void started(java.nio.file.Path pack) {
		hadFonts = java.nio.file.Files.exists(pack.resolve("assets/minecraft/font")) || java.nio.file.Files.exists(pack.resolve("assets/minecraft/textures/font"));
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
