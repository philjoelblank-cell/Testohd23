package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biome;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Random;

/**
 * Weather to the Testo sky that is on: rain and snow in its colours (fine, smooth drops and soft flakes instead of the
 * pixel streaks), and the sky itself in the mood of the weather - calmer and darker in its own colours when it rains,
 * a bright haze when it snows, a short flash with every lightning. Other skies keep the normal weather.
 */
final class SkyWeather {
	static final Identifier RAIN = Identifier.withDefaultNamespace("textures/environment/rain.png");
	static final Identifier SNOW = Identifier.withDefaultNamespace("textures/environment/snow.png");
	/** The Doom pack paints its own storm (not a live sky): green weather to it. */
	private static final int[] DOOM = {0x06140A, 0x2BD94A, 0xA6FFB0};
	/** The size of the drops and flakes: 128 pixels per block (the game's own are 64). */
	static final int W = 128, H = 512;

	private static int[] applied;
	private static boolean dirty = true, broken;
	private static float snowMix, flash;
	private static long last;

	static void markDirty() {
		dirty = true;
	}

	/** Colours of the weather (deep, main, light), or null: the normal rain and snow. */
	static int[] colors() {
		if (!PackMixerConfig.settings().skyWeather) return null;
		String pack = LiveSky.selectedPack();
		if (pack == null) return null;
		if (pack.equals("Testo Doom") || pack.equals("Doom")) return DOOM;
		LiveSky.Spec s = LiveSky.of(pack);
		return s == null ? null : s.colors();
	}

	private static boolean christmas(String pack) {
		if (pack == null) return false;
		String p = pack.toLowerCase(java.util.Locale.ROOT);
		for (String k : new String[]{"christmas", "weihnacht", "frostbite", "north pole", "holy night", "gingerbread", "glacier", "polar"})
			if (p.contains(k)) return true;
		return false;
	}

	/** Tests: are our own drops in right now? */
	static boolean ours() {
		return applied != null;
	}

	/** Every client tick, after the skies were (re)loaded: puts our rain and snow in, or gives the normal ones back. */
	static void tick(Minecraft mc) {
		if (broken) return;
		try {
			if (mc.gui.overlay() != null) { // resources are being reloaded: put them in again afterwards
				dirty = true;
				return;
			}
			int[] want = colors();
			if (!dirty && Arrays.equals(want, applied)) return;
			dirty = false;
			TextureManager tm = mc.getTextureManager();
			if (want == null) {
				if (applied != null) {
					tm.release(RAIN);
					tm.release(SNOW);
				}
				applied = null;
				return;
			}
			tm.register(RAIN, new Smooth("Testo rain", rain(want)));
			tm.register(SNOW, new Smooth("Testo snow", snow(want, christmas(LiveSky.selectedPack()))));
			applied = want.clone();
			PackMixerClient.LOGGER.info("Testo weather: rain and snow in the colours of {}", LiveSky.selectedPack());
		} catch (Throwable e) {
			broken = true;
			PackMixerClient.LOGGER.warn("Testo weather turned off, normal rain and snow: {}", e.toString());
			try {
				mc.getTextureManager().release(RAIN);
				mc.getTextureManager().release(SNOW);
			} catch (Throwable ignored) {
				// the normal ones load again by themselves
			}
			applied = null;
		}
	}

	/** Linear and repeating: the fine drops stay smooth, and the rain can run down the column. */
	private static final class Smooth extends DynamicTexture {
		Smooth(String label, NativeImage img) {
			super(() -> label, img);
			this.sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
		}
	}

	// ======================================================================= the mood of the sky

	/**
	 * How the sky looks in this weather: x = rain (calmer, darker, in its own colours), y = snow (bright haze),
	 * z = lightning flash. All 0 without weather or without one of our skies.
	 */
	static Vector3f mood(Minecraft mc, float rainBrightness) {
		if (testMood != null) return new Vector3f(testMood);
		long now = System.nanoTime();
		float dt = last == 0 ? 0.05f : Math.min(0.25f, (now - last) / 1e9f);
		last = now;
		if (mc.level == null || colors() == null) return new Vector3f();
		float rain = Math.max(0f, Math.min(1f, 1f - rainBrightness));
		boolean snowing = false;
		if (mc.player != null) {
			BlockPos pos = mc.player.blockPosition();
			snowing = mc.level.getBiome(pos).value().getPrecipitationAt(pos, mc.level.getSeaLevel()) == Biome.Precipitation.SNOW;
		}
		// over a biome border the sky changes slowly, not from one frame to the next
		snowMix += ((snowing ? 1f : 0f) - snowMix) * Math.min(1f, dt * 1.2f);
		int flashTime = 0;
		if (!mc.options.hideLightningFlash().get() && mc.level instanceof de.testo.packmixer.mixin.ClientLevelAccessor a) flashTime = a.testo$skyFlashTime();
		flash = Math.max(flash * (float) Math.exp(-dt * 7.0), flashTime > 0 ? 1f : 0f);
		if (rain < 0.001f) return new Vector3f(0f, 0f, 0f);
		float thunder = rain > 0.01f ? Math.min(1f, mc.level.getThunderLevel(1f) / rain) : 0f;
		return new Vector3f(rain * (0.8f + 0.2f * thunder) * (1f - snowMix), rain * snowMix, flash * rain);
	}

	/** Tests: fixed weather for the sky (or null). */
	static Vector3f testMood;

	// ======================================================================= the pictures

	private static int mix(int a, int b, double t) {
		int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return (r << 16) | (g << 8) | bl;
	}

	/** Colour put over what is already there (premultiplied, so soft edges stay clean). */
	private static void over(float[] px, int x, int y, int rgb, double alpha) {
		if (alpha <= 0.002) return;
		int i = (Math.floorMod(y, H) * W + Math.floorMod(x, W)) * 4;
		float a = (float) Math.min(1, alpha), keep = 1 - a;
		px[i] = ((rgb >> 16) & 255) / 255f * a + px[i] * keep;
		px[i + 1] = ((rgb >> 8) & 255) / 255f * a + px[i + 1] * keep;
		px[i + 2] = (rgb & 255) / 255f * a + px[i + 2] * keep;
		px[i + 3] = a + px[i + 3] * keep;
	}

	private static NativeImage image(float[] px) {
		NativeImage img = new NativeImage(W, H, true);
		for (int y = 0; y < H; y++)
			for (int x = 0; x < W; x++) {
				int i = (y * W + x) * 4;
				float a = px[i + 3];
				if (a < 1f / 255) {
					img.setPixel(x, y, 0);
					continue;
				}
				int r = Math.min(255, Math.round(px[i] / a * 255)), g = Math.min(255, Math.round(px[i + 1] / a * 255)),
						b = Math.min(255, Math.round(px[i + 2] / a * 255)), al = Math.min(255, Math.round(a * 255));
				img.setPixel(x, y, (al << 24) | (r << 16) | (g << 8) | b);
			}
		return img;
	}

	private static double smooth(double a, double b, double v) {
		double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	/** Fine falling drops: a bright head at the bottom, a tail that fades upwards, in the light colours of the sky. */
	static float[] rainPixels(int[] c) {
		float[] px = new float[W * H * 4];
		Random rnd = new Random(7_919L + c[1] * 31L + c[2]);
		int light = mix(0xFFFFFF, c[2], 0.45), main = mix(0xFFFFFF, c[1], 0.55), head = mix(0xFFFFFF, c[2], 0.2);
		for (int i = 0; i < 36; i++) {
			double x = rnd.nextDouble() * W, top = rnd.nextDouble() * H;
			double len = 30 + rnd.nextDouble() * 54, w = 0.5 + rnd.nextDouble() * 0.45, peak = 0.38 + rnd.nextDouble() * 0.42;
			int col = rnd.nextInt(10) < 7 ? light : main;
			for (int dy = 0; dy <= len + 3; dy++) {
				double t = dy / len; // 0 = end of the tail (top), 1 = the drop (bottom)
				double along = Math.pow(Math.min(1, t), 1.8) * (1 - smooth(1.0, 1.06, t));
				double drop = Math.exp(-Math.pow((t - 0.985) / 0.035, 2));
				for (int dx = -3; dx <= 3; dx++) {
					int xx = (int) Math.floor(x) + dx;
					double d = xx + 0.5 - x, k = Math.exp(-d * d / (2 * w * w));
					over(px, xx, (int) top + dy, col, peak * along * k);
					if (drop > 0.01) over(px, xx, (int) top + dy, head, peak * 0.55 * drop * Math.exp(-d * d / (2 * (w * 1.3) * (w * 1.3))));
				}
			}
		}
		return px;
	}

	static NativeImage rain(int[] c) {
		return image(rainPixels(c));
	}

	/** Soft round flakes in a hint of the sky's light colour, some of them glittering; little stars at Christmas. */
	static float[] snowPixels(int[] c, boolean stars) {
		float[] px = new float[W * H * 4];
		Random rnd = new Random(104_729L + c[2] * 17L + c[0]);
		int flake = mix(0xFFFFFF, c[2], 0.2), glow = mix(0xFFFFFF, c[2], 0.65);
		for (int i = 0; i < 66; i++) {
			double x = rnd.nextDouble() * W, y = rnd.nextDouble() * H;
			double u = rnd.nextDouble(), r = 1.5 + u * u * 2.6, peak = 0.72 + rnd.nextDouble() * 0.28;
			boolean sparkle = rnd.nextInt(7) == 0, star = stars && r > 2.4 && rnd.nextInt(3) == 0;
			double turn = rnd.nextDouble() * Math.PI / 3;
			int reach = (int) Math.ceil(r * (sparkle ? 2.6 : star ? 2.0 : 1.3)) + 1;
			for (int dy = -reach; dy <= reach; dy++)
				for (int dx = -reach; dx <= reach; dx++) {
					int xx = (int) Math.floor(x) + dx, yy = (int) Math.floor(y) + dy;
					double ox = xx + 0.5 - x, oy = yy + 0.5 - y, d = Math.sqrt(ox * ox + oy * oy);
					if (sparkle) over(px, xx, yy, glow, 0.26 * Math.exp(-Math.pow(d / (r * 1.9), 2)));
					double a;
					if (star) { // six thin arms and a small middle
						double ang = Math.atan2(oy, ox) - turn, arm = Math.abs(Math.sin(3 * ang)) * d;
						a = Math.max(smooth(r * 0.55 + 0.6, r * 0.55 - 0.6, d), Math.exp(-arm * arm / 0.45) * smooth(r * 1.9, r * 1.2, d));
					} else a = smooth(r + 0.6, r - 0.9, d);
					over(px, xx, yy, sparkle ? glow : flake, peak * a);
				}
		}
		return px;
	}

	static NativeImage snow(int[] c, boolean stars) {
		return image(snowPixels(c, stars));
	}

	private SkyWeather() {
	}
}
