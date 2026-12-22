package de.testo.packmixer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * The world behind the mod's menus is drawn (and blurred) once and then shown as a still picture, so all of the
 * graphics card belongs to the menu. The game itself goes on. A new picture is taken when a setting changes, the
 * window gets another size or textures were reloaded; while you are being hit the world is shown live.
 */
public final class Backdrop {
	/** A menu whose background may stand still. */
	public interface Still {
	}

	private static GpuTexture picture;
	private static volatile boolean stale;
	private static boolean shown;         // this frame uses the picture instead of the world
	private static boolean armed, blur;   // this frame's background is about to be drawn: keep it, blurred or not
	private static long liveUntil;
	private static boolean hooked;       // paint() is really called by the game
	/** For the test: frames with the still picture / with the world. */
	static long testStill, testLive;

	private static boolean wanted(Minecraft mc) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		return (s.uiFreeze || s.uiPerformance) && mc.gui.screen() instanceof Still && mc.level != null && mc.player != null;
	}

	private static boolean inCall() {
		var phone = de.testo.packmixer.phone.mc.PhoneClient.get().service();
		return phone != null && phone.callState() != de.testo.packmixer.phone.FaceTimeService.CallState.IDLE;
	}

	/** Something that can be seen in the world has changed. */
	static void refresh() {
		stale = true;
	}

	/** Start of a frame, before anything is collected for it. @return false if the world does not have to be drawn */
	public static boolean world(boolean draw) {
		shown = armed = false;
		if (!draw) return false;
		Minecraft mc = Minecraft.getInstance();
		if (!wanted(mc)) {
			release();
			return true;
		}
		long now = System.nanoTime();
		if (mc.gui.overlay() != null) liveUntil = now + 3_000_000_000L; // the chunks are built again after a reload
		else if (inCall()) liveUntil = now + 100_000_000L;
		else if (mc.player.hurtTime > 0) liveUntil = Math.max(liveUntil, now + 500_000_000L);
		int w = mc.getWindow().getWidth(), h = mc.getWindow().getHeight();
		if (!hooked || picture == null || stale || now < liveUntil || picture.getWidth(0) != w || picture.getHeight(0) != h) {
			testLive++;
			return true;
		}
		shown = true;
		testStill++;
		return false;
	}

	public static boolean isShown() {
		return shown;
	}

	/** The screen has just been cleared: the picture takes the place of the world. */
	public static void paint() {
		hooked = true;
		if (!shown || picture == null) return;
		RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		if (main.getColorTexture() == null || picture.getWidth(0) != main.width || picture.getHeight(0) != main.height) return;
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(picture, main.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
	}

	/** The screen draws its background: everything up to here belongs to the picture. @return true if handled */
	public static boolean background(Screen screen, GuiGraphicsExtractor g, boolean blurred) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() != screen || !wanted(mc)) return false;
		if (shown) return true; // the picture is already there, blurred
		armed = true;
		blur = blurred;
		g.blurBeforeThisStratum();
		return true;
	}

	/** @return true if the blur has to be left out */
	public static boolean skipBlur() {
		return armed && !blur;
	}

	/** World, HUD and blur are drawn, the menu is not: this is the picture. */
	public static void capture() {
		if (!armed) return;
		armed = false;
		RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		if (main.getColorTexture() == null) return;
		if (picture == null || picture.getWidth(0) != main.width || picture.getHeight(0) != main.height) {
			release();
			picture = RenderSystem.getDevice().createTexture(() -> "testo menu background", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING,
					main.getColorTexture().getFormat(), main.width, main.height, 1, 1);
		}
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), picture, 0, 0, 0, 0, 0, main.width, main.height);
		stale = false;
	}

	private static void release() {
		if (picture == null) return;
		picture.close();
		picture = null;
	}

	private Backdrop() {
	}
}
