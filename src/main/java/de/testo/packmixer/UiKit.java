package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.HashMap;
import java.util.Map;

/** The look of the new menus in one place: colours, text, rounded shapes, icons and time-based animations. */
final class UiKit {
	// ------------------------------------------------------------------ colours
	static final int BG = 0xFF0B0B10, SURFACE = 0xFF121219, CARD = 0xFF191922, HOVER = 0xFF242432, LINE = 0xFF2A2A38,
			TEXT = 0xFFF5F5F7, MUTED = 0xFF9898AA, GREEN = 0xFF4ADE80, RED = 0xFFFF6B7A;
	static final int DEFAULT_ACCENT = 0x9855FF;

	static int accent() {
		return 0xFF000000 | PackMixerConfig.settings().uiAccent;
	}

	/** The lighter accent (for text and icons on dark ground). */
	static int accent2() {
		int a = PackMixerConfig.settings().uiAccent;
		return a == DEFAULT_ACCENT ? 0xFFBD8AFF : Ui.mix(0xFF000000 | a, 0xFFFFFFFF, 0.35f);
	}

	/** Dark or light text on the accent, whatever reads better. */
	static int onAccent() {
		int a = accent();
		double l = 0.299 * (a >> 16 & 255) + 0.587 * (a >> 8 & 255) + 0.114 * (a & 255);
		return l > 165 ? 0xFF14141C : 0xFFFFFFFF;
	}

	static int alpha(int color, float a) {
		return Math.round((color >>> 24) * Math.max(0, Math.min(1, a))) << 24 | color & 0xFFFFFF;
	}

	// ------------------------------------------------------------------ time and animation
	private static double now;
	private static float dt;
	private static int scale = 3;

	/** Once at the start of every frame. */
	static void frame() {
		double t = System.nanoTime() / 1e6;
		dt = (float) Math.min(100, t - now);
		now = t;
		int s = (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale());
		if (s != scale) {
			scale = Math.max(1, s);
			TEXTS.clear();
		}
	}

	static double now() {
		return now;
	}

	static boolean still() {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		return !s.uiAnimations || s.uiPerformance;
	}

	/** Lets a value follow a target smoothly, the same at every frame rate. */
	static float follow(float value, float target) {
		if (still() || Math.abs(target - value) < 0.15f) return target;
		return target + (value - target) * (float) Math.exp(-dt * 0.018 * speed());
	}

	private static float speed() {
		return (float) Math.max(0.25, PackMixerConfig.settings().uiAnimSpeed);
	}

	/** One value that eases to its target (EaseOutCubic). */
	static final class Anim {
		private float from, to;
		private double at = -1e9;
		private final float ms;

		Anim(float ms) {
			this.ms = ms;
		}

		void set(float target) {
			if (target == to) return;
			from = get();
			to = target;
			at = now;
		}

		/** Starts again from 0 to 1. */
		void restart() {
			from = 0;
			to = 1;
			at = now;
		}

		float get() {
			if (still()) return to;
			float t = (float) (now - at) * speed() / ms;
			if (t >= 1) return to;
			float u = 1 - Math.max(0, t);
			return from + (to - from) * (1 - u * u * u);
		}
	}

	// ------------------------------------------------------------------ text
	enum F {
		S("s", 7), M("m", 8.5f), B("b", 8.5f), L("l", 12), X("x", 19);

		final String key;
		final float size;

		F(String key, float size) {
			this.key = key;
			this.size = size;
		}
	}

	private record Text(FormattedCharSequence line, int width) {
	}

	private record TextKey(F font, String text) {
	}

	private static final Map<TextKey, Text> TEXTS = new HashMap<>();
	private static final FontDescription[][] FONTS = new FontDescription[F.values().length][7];

	private static Text of(F f, String s) {
		TextKey k = new TextKey(f, s);
		Text t = TEXTS.get(k);
		if (t == null) {
			if (TEXTS.size() > 1500) TEXTS.clear();
			int g = Math.max(2, Math.min(6, scale));
			FontDescription d = FONTS[f.ordinal()][g];
			if (d == null) FONTS[f.ordinal()][g] = d = new FontDescription.Resource(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ui_" + f.key + g));
			FontDescription font = d;
			Component c = Component.literal(s).withStyle(st -> st.withFont(font));
			Font mc = Minecraft.getInstance().font;
			TEXTS.put(k, t = new Text(c.getVisualOrderText(), mc.width(c)));
		}
		return t;
	}

	static int width(F f, String s) {
		return of(f, s).width;
	}

	/** Text with its capital letters centred on cy. */
	static void text(GuiGraphics g, F f, String s, float x, float cy, int color) {
		if ((color >>> 24) < 4 || s.isEmpty()) return;
		float y = snap(cy + 0.36f * f.size - 7);
		g.pose().pushMatrix();
		g.pose().translate(snap(x), y);
		g.drawString(Minecraft.getInstance().font, of(f, s).line, 0, 0, color, false);
		g.pose().popMatrix();
	}

	static void center(GuiGraphics g, F f, String s, float cx, float cy, int color) {
		text(g, f, s, cx - width(f, s) / 2f, cy, color);
	}

	/** Shortens a text that is wider than w. */
	static String fit(F f, String s, int w) {
		if (width(f, s) <= w) return s;
		if (AutoTest.ENABLED) PackMixerClient.LOGGER.warn("autotest: HUB cut text '{}' ({} > {})", s, width(f, s), w);
		String t = s;
		while (t.length() > 1 && width(f, t + "…") > w) t = t.substring(0, t.length() - 1);
		return t.stripTrailing() + "…";
	}

	/** Breaks a text into lines of at most w. */
	static java.util.List<String> wrap(F f, String s, int w) {
		java.util.List<String> out = new java.util.ArrayList<>();
		String line = "";
		for (String word : s.split(" ")) {
			String next = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && width(f, next) > w) {
				out.add(line);
				line = word;
			} else line = next;
		}
		if (!line.isEmpty()) out.add(line);
		return out;
	}

	static String t(String key, Object... args) {
		return I18n.get("packmixer.hub." + key, args);
	}

	// ------------------------------------------------------------------ shapes
	/** To the next real pixel, so edges stay sharp at every GUI scale. */
	static float snap(float v) {
		return Math.round(v * scale) / (float) scale;
	}

	private static final Map<Integer, Identifier> SHAPES = new HashMap<>();

	/** Rounded corner picture made for exactly the pixels it gets on the screen. */
	private static Identifier shape(int r, boolean ring) {
		int px = r * scale;
		return SHAPES.computeIfAbsent(px * 2 + (ring ? 1 : 0), k -> {
			int n = px * 2 + 2;
			float line = Math.max(1, scale / 2);
			NativeImage img = new NativeImage(n, n, false);
			for (int y = 0; y < n; y++)
				for (int x = 0; x < n; x++) {
					float dx = Math.max(0, Math.abs(x + 0.5f - n / 2f) - 1), dy = Math.max(0, Math.abs(y + 0.5f - n / 2f) - 1);
					float d = (float) Math.sqrt(dx * dx + dy * dy) - px;
					float a = Math.max(0, Math.min(1, 0.5f - d));
					if (ring) a *= Math.max(0, Math.min(1, d + line + 0.5f));
					img.setPixel(x, y, Math.round(a * 255) << 24 | 0xFFFFFF);
				}
			Identifier id = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ui_shape/" + k);
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "testo ui shape", img));
			return id;
		});
	}

	private static void nine(GuiGraphics g, Identifier id, int x, int y, int w, int h, int r, int color, boolean middle) {
		int p = r * scale, n = p * 2 + 2;
		int mw = w - 2 * r, mh = h - 2 * r;
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, r, r, p, p, n, n, color);
		g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y, p + 2, 0, r, r, p, p, n, n, color);
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + h - r, 0, p + 2, r, r, p, p, n, n, color);
		g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y + h - r, p + 2, p + 2, r, r, p, p, n, n, color);
		if (mw > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + r, y, p, 0, mw, r, 2, p, n, n, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + r, y + h - r, p, p + 2, mw, r, 2, p, n, n, color);
		}
		if (mh > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + r, 0, p, r, mh, p, 2, n, n, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y + r, p + 2, p, r, mh, p, 2, n, n, color);
		}
		if (middle && mw > 0 && mh > 0) g.fill(x + r, y + r, x + w - r, y + h - r, color);
	}

	static void round(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
		if ((color >>> 24) == 0 || w <= 0 || h <= 0) return;
		r = Math.max(1, Math.min(r, Math.min(w, h) / 2));
		nine(g, shape(r, false), x, y, w, h, r, color, true);
	}

	static void ring(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
		if ((color >>> 24) == 0 || w <= 0 || h <= 0) return;
		r = Math.max(1, Math.min(r, Math.min(w, h) / 2));
		nine(g, shape(r, true), x, y, w, h, r, color, false);
	}

	private static Identifier tex(String name) {
		return Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/gui/ui/" + name + ".png");
	}

	private static final Identifier GLOW = tex("glow"), SHADOW = tex("shadow");
	private static final Map<String, Identifier> ICONS = new HashMap<>();

	/** Soft light, w x h around its centre. */
	static void glow(GuiGraphics g, int cx, int cy, int w, int h, int color) {
		if ((color >>> 24) == 0 || PackMixerConfig.settings().uiPerformance) return;
		g.blit(RenderPipelines.GUI_TEXTURED, GLOW, cx - w / 2, cy - h / 2, 0, 0, w, h, 128, 128, 128, 128, color);
	}

	/** Shadow around a window. */
	static void shadow(GuiGraphics g, int x, int y, int w, int h, float strength) {
		if (PackMixerConfig.settings().uiPerformance) return;
		int o = 20, c = 34, color = alpha(0xFF000000, strength), X = x - o, Y = y - o, W = w + 2 * o, H = h + 2 * o;
		int[] px = {X, X + c, X + W - c}, py = {Y, Y + c, Y + H - c}, pw = {c, W - 2 * c, c}, ph = {c, H - 2 * c, c}, u = {0, 88, 104}, uw = {88, 16, 88};
		for (int i = 0; i < 3; i++)
			for (int j = 0; j < 3; j++)
				if (i != 1 || j != 1) g.blit(RenderPipelines.GUI_TEXTURED, SHADOW, px[i], py[j], u[i], u[j], pw[i], ph[j], uw[i], uw[j], 192, 192, color);
	}

	static void icon(GuiGraphics g, String name, int cx, int cy, int size, int color) {
		Identifier id = ICONS.computeIfAbsent(name, n -> tex("i_" + n));
		g.pose().pushMatrix();
		g.pose().translate(snap(cx - size / 2f), snap(cy - size / 2f));
		g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, size, size, 48, 48, 48, 48, color);
		g.pose().popMatrix();
	}

	private UiKit() {
	}
}
