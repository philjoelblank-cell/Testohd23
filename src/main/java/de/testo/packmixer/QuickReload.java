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

	/** True only while the reload of this mod is being started and its pack has none of them (now and before). */
	private static boolean keepFonts, hadFonts = true, keepShaders, hadShaders = true;

	public static boolean keepFonts() {
		return keepFonts;
	}

	public static boolean keepShaders() {
		return keepShaders;
	}

	private static final java.util.Map<Object, Runnable> FORGET = new java.util.WeakHashMap<>();

	/** Parts of the fonts that remember pictures of the atlas. */
	public static void onFontsKept(Object owner, Runnable forget) {
		java.lang.ref.WeakReference<Object> ref = new java.lang.ref.WeakReference<>(owner);
		FORGET.put(owner, () -> {
			if (ref.get() != null) forget.run();
		});
	}

	/** The atlas is new, the fonts are the old ones: they have to look up their pictures again. */
	public static void fontsKept() {
		forgetSoon = true;
	}

	private static boolean forgetSoon;

	private static boolean has(java.nio.file.Path pack, String... folders) {
		for (String f : folders) if (java.nio.file.Files.exists(pack.resolve("assets/minecraft").resolve(f))) return true;
		return false;
	}

	/** Starts the reload; everything asks {@link #keepFonts()} while it is being set up. */
	static void run(java.nio.file.Path pack, Runnable reload) {
		boolean fonts = has(pack, "font", "textures/font"), shaders = has(pack, "shaders", "post_effect");
		keepFonts = enabled && !fonts && !hadFonts;
		keepShaders = enabled && !shaders && !hadShaders;
		hadFonts = fonts;
		hadShaders = shaders;
		start();
		try {
			reload.run();
		} finally {
			keepFonts = keepShaders = false;
		}
	}

	/** At the start of the game: what the pack it started with has. */
	static void started(java.nio.file.Path pack) {
		hadFonts = has(pack, "font", "textures/font");
		hadShaders = has(pack, "shaders", "post_effect");
	}

	static void tick(Minecraft mc) {
		if (forgetSoon) { // while the loading screen is still up, and once more when it is gone
			for (Runnable r : FORGET.values()) r.run();
			if (mc.gui.overlay() == null) forgetSoon = false;
		}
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
