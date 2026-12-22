package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
			OLD.clear();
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

		/** Jumps there without moving. */
		void jump(float v) {
			from = to = v;
			at = -1e9;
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
		S("s", 7), M("m", 8.5f), B("b", 8.5f), L("l", 12), X("x", 19), H("h", 30), T("t", 7);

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

	/** The characters that are in the menu's font files. */
	static boolean hasLetter(int c) {
		if (c < 0x100) return c >= 0x20 && c <= 0x7E || c >= 0xA0;
		return "\u0102\u0131\u0152\u0153\u02C6\u02DA\u02DC\u2013\u2014\u2018\u2019\u201A\u201C\u201D\u201E\u2022\u2026\u2039\u203A\u2044\u20AC\u2122\u2191\u2193\u2212\u2215".indexOf(c) >= 0;
	}

	/**
	 * The text in the menu's letters; characters that they do not have stay in Minecraft's font. (The fonts must not refer to
	 * Minecraft's font themselves: it would be worked through again for each of them, and servers add hundreds of pictures to it.)
	 */
	static Component letters(Component text, FontDescription font) {
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		StringBuilder run = new StringBuilder();
		net.minecraft.network.chat.Style[] now = {null};
		Runnable end = () -> {
			if (run.length() > 0) out.append(Component.literal(run.toString()).setStyle(now[0]));
			run.setLength(0);
		};
		net.minecraft.util.StringDecomposer.iterateFormatted(text, net.minecraft.network.chat.Style.EMPTY, (at, style, c) -> {
			net.minecraft.network.chat.Style st = hasLetter(c) && FontDescription.DEFAULT.equals(style.getFont()) ? style.withFont(font) : style;
			if (!st.equals(now[0])) {
				end.run();
				now[0] = st;
			}
			run.appendCodePoint(c);
			return true;
		});
		end.run();
		return out;
	}

	private static Text of(F f, String s) {
		TextKey k = new TextKey(f, s);
		Text t = TEXTS.get(k);
		if (t == null) {
			if (TEXTS.size() > 1500) TEXTS.clear();
			int g = Math.max(2, Math.min(6, scale));
			FontDescription d = FONTS[f.ordinal()][g];
			if (d == null) FONTS[f.ordinal()][g] = d = new FontDescription.Resource(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ui_" + f.key + g));
			FontDescription font = d;
			Component c = letters(Component.literal(s), font);
			Font mc = Minecraft.getInstance().font;
			TEXTS.put(k, t = new Text(c.getVisualOrderText(), mc.width(c)));
		}
		return t;
	}

	static int width(F f, String s) {
		return of(f, s).width;
	}

	/** Text with its capital letters centred on cy. */
	static void text(GuiGraphicsExtractor g, F f, String s, float x, float cy, int color) {
		if ((color >>> 24) < 4 || s.isEmpty()) return;
		float y = snap(cy + 0.36f * f.size - 7);
		g.pose().pushMatrix();
		g.pose().translate(snap(x), y);
		g.text(Minecraft.getInstance().font, of(f, s).line, 0, 0, color, false);
		g.pose().popMatrix();
	}

	// ---- the same letters for the screens that were laid out for Minecraft's font (y = top of a line)
	private static final Map<Object, Text> OLD = new HashMap<>();

	private static Text old(Object text) {
		if (text instanceof FormattedCharSequence q) return new Text(q, Minecraft.getInstance().font.width(q));
		if (text instanceof String s) return of(F.M, s);
		Text t = OLD.get(text);
		if (t == null) {
			if (OLD.size() > 600) OLD.clear();
			int g = Math.max(2, Math.min(6, scale));
			FontDescription font = new FontDescription.Resource(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ui_m" + g));
			Component c = letters((Component) text, font);
			OLD.put(((Component) text).copy(), t = new Text(c.getVisualOrderText(), Minecraft.getInstance().font.width(c)));
		}
		return t;
	}

	/** The component in the menu's letters (for Minecraft's own line breaking). */
	static Component styled(Component c) {
		checkScale();
		FontDescription font = new FontDescription.Resource(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ui_m" + Math.max(2, Math.min(6, scale))));
		return letters(c, font);
	}

	private static void checkScale() {
		int s = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()));
		if (s == scale) return;
		scale = s;
		TEXTS.clear();
		OLD.clear();
	}

	static int w(Object text) {
		checkScale();
		return old(text).width;
	}

	static void str(GuiGraphicsExtractor g, Object text, int x, int y, int color) {
		str(g, text, x, y, color, false);
	}

	static void str(GuiGraphicsExtractor g, Object text, int x, int y, int color, boolean shadow) {
		if ((color >>> 24) < 4) return;
		checkScale();
		g.text(Minecraft.getInstance().font, old(text).line, x, y, color, false);
	}

	/** Window of the other screens: the same night sky and glass as the main menu. */
	static void window(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		frame();
		int w = x1 - x0, h = y1 - y0;
		shadow(g, x0, y0, w, h, 0.85f);
		halo(g, x0, y0, w, h, alpha(accent(), 0.40f));
		round(g, x0, y0, w, h, 11, alpha(0xFF08080D, (float) PackMixerConfig.settings().uiOpacity));
		sky(g, x0, y0, w, h, 11, 0.6f, 0);
		round(g, x0, y0, w, h, 11, 0xB20B0B13);
		ring(g, x0, y0, w, h, 11, alpha(accent2(), 0.30f));
		plate(g, x0, y0, w, h, 11, RIM, 0x55FFFFFF);
	}

	static void center(GuiGraphicsExtractor g, F f, String s, float cx, float cy, int color) {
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

	private static void nine(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int r, int color, boolean middle) {
		int p = r * scale, n = p * 2 + 2;
		int mw = w - 2 * r, mh = h - 2 * r;
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, r, r, p, p, n, n, color);
		g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y, p + 2, 0, r, r, p, p, n, n, color);
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + h - r, 0, p + 2, r, r, p, p, n, n, color);
		g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y + h - r, p + 2, p + 2, r, r, p, p, n, n, color);
		if (middle) { // a filled shape is solid between its corners: three pieces, all from the same picture (one draw call)
			if (mw > 0) g.blit(RenderPipelines.GUI_TEXTURED, id, x + r, y, p, p, mw, h, 2, 2, n, n, color);
			if (mh > 0) {
				g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + r, p, p, r, mh, 2, 2, n, n, color);
				g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y + r, p, p, r, mh, 2, 2, n, n, color);
			}
			return;
		}
		if (mw > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + r, y, p, 0, mw, r, 2, p, n, n, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + r, y + h - r, p, p + 2, mw, r, 2, p, n, n, color);
		}
		if (mh > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + r, 0, p, r, mh, p, 2, n, n, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - r, y + r, p + 2, p, r, mh, p, 2, n, n, color);
		}
	}

	static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		if ((color >>> 24) == 0 || w <= 0 || h <= 0) return;
		r = Math.max(1, Math.min(r, Math.min(w, h) / 2));
		nine(g, shape(r, false), x, y, w, h, r, color, true);
	}

	static void ring(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		if ((color >>> 24) == 0 || w <= 0 || h <= 0) return;
		r = Math.max(1, Math.min(r, Math.min(w, h) / 2));
		nine(g, shape(r, true), x, y, w, h, r, color, false);
	}

	/** Colour runs inside a rounded shape: from the bottom up, from the left to the right, and a rim that is brightest on top. */
	static final int UP = 0, SIDE = 1, RIM = 2;
	
	private static final class Plate {
		final Identifier id;
		double used;

		Plate(Identifier id) {
			this.id = id;
		}
	}

	private static final Map<Long, Plate> PLATES = new HashMap<>();
	private static final int MAX_PLATES = 120;

	static void plate(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int kind, int color) {
		if ((color >>> 24) == 0 || w <= 1 || h <= 1) return;
		int W = w * scale, H = h * scale, R = Math.min(r, Math.min(w, h) / 2) * scale;
		long key = ((long) W << 40) | ((long) H << 20) | (R << 4) | kind;
		Plate plate = PLATES.get(key);
		if (plate == null) {
			if (PLATES.size() >= MAX_PLATES) dropOldPlates();
			NativeImage img = paint(W, H, R, kind);
			Identifier id = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "ui_plate/" + key);
			Minecraft.getInstance().getTextureManager().register(id, uploaded("testo ui plate", img));
			PLATES.put(key, plate = new Plate(id));
		}
		plate.used = now;
		Identifier id = plate.id;
		if (kind == RIM && w * h > 6000) { // only the border has something in it: leave the big empty middle out
			int c = Math.min(r, Math.min(w, h) / 2), e = Math.min(c, 2), mh = h - 2 * c;
			g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, w, c, W, c * scale, W, H, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + h - c, 0, H - c * scale, w, c, W, c * scale, W, H, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x, y + c, 0, c * scale, e, mh, e * scale, mh * scale, W, H, color);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x + w - e, y + c, W - e * scale, c * scale, e, mh, e * scale, mh * scale, W, H, color);
			return;
		}
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, w, h, W, H, W, H, color);
	}

	/** Lets go of the shapes that were not shown for a while (never of one that is on the screen right now). */
	private static void dropOldPlates() {
		var tm = Minecraft.getInstance().getTextureManager();
		PLATES.values().removeIf(p -> {
			if (now - p.used < 2000) return false;
			tm.release(p.id);
			return true;
		});
	}

	/** A texture that lives on the graphics card only (big ones would take several MB of memory a second time). */
	private static DynamicTexture uploaded(String name, NativeImage img) {
		DynamicTexture t = new DynamicTexture(() -> name, img);
		img.close(); // it is uploaded; the texture itself may still be asked for it, so it is closed but not gone
		return t;
	}

	private static NativeImage paint(int W, int H, int R, int kind) {
		NativeImage img = new NativeImage(W, H, true);
		float line = Math.max(1, scale / 2);
		java.util.stream.IntStream rows = java.util.stream.IntStream.range(0, H);
		(W * H > 40000 ? rows.parallel() : rows).forEach(py -> {
			boolean straight = py >= R && py < H - R; // between the corners: solid from edge to edge
			for (int px = 0; px < W; px++) {
				if (straight && kind == RIM && px == R && W > 2 * R) px = W - R; // nothing inside a rim
				float d = -1;
				if (!straight || kind == RIM) {
					float dx = Math.abs(px + 0.5f - W / 2f) - W / 2f + R, dy = Math.abs(py + 0.5f - H / 2f) - H / 2f + R;
					float ox = Math.max(0, dx), oy = Math.max(0, dy);
					d = (float) Math.sqrt(ox * ox + oy * oy) + Math.min(0, Math.max(dx, dy)) - R;
				}
				float a = Math.max(0, Math.min(1, 0.5f - d)), t;
				if (kind == UP) {
					t = py / (float) (H - 1);
					a *= t * t;
				} else if (kind == SIDE) {
					t = 1 - px / (float) (W - 1);
					a *= t * t * (3 - 2 * t);
				} else a *= Math.max(0, Math.min(1, d + line + 0.5f)) * (1 - 0.8f * py / (H - 1));
				float noise = 0;
				if (a > 0 && kind != RIM) { // no visible steps in the run
					double q = 0.06711056 * px + 0.00583715 * py, r2 = 52.9829189 * (q - Math.floor(q));
					noise = (float) (r2 - Math.floor(r2)) - 0.5f;
				}
				img.setPixel(px, py, Math.max(0, Math.min(255, Math.round(a * 255 + noise))) << 24 | 0xFFFFFF);
			}
		});
		return img;
	}

	/** Dark glass with a bright upper rim. */
	static void glass(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		round(g, x, y, w, h, r, color);
		plate(g, x, y, w, h, r, RIM, 0x30FFFFFF);
	}

	private static final Identifier HERO_A = tex("hero_a"), HERO_B = tex("hero_b"), BEAM = tex("beam"), FLOOR = tex("floor");

	/** The night sky behind the menu, in the accent colour, slowly drifting; cut to a rounded window. */
	static void sky(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, float strength, float shift) {
		int R = r * scale, W = w * scale, H = h * scale;
		double s = Math.max(W / 1440.0, H / 810.0) * 1.07;
		int tw = (int) Math.ceil(1440 * s), th = (int) Math.ceil(810 * s);
		float drift = still() ? 0 : (float) Math.sin(now / 9000) * 0.35f;
		float u = (tw - W) * Math.max(0, Math.min(1, 0.5f + drift + shift)), v = (th - H) * 0.5f;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(1f / scale, 1f / scale);
		String own = PackMixerConfig.settings().menuBackground;
		boolean picture = own != null && !own.equals("purple") && Ui.BACKGROUNDS.contains(own); // the picture chosen in the settings
		for (int layer = 0; layer < (picture ? 1 : 2); layer++) {
			Identifier id = picture ? Ui.background(own) : layer == 0 ? HERO_A : HERO_B;
			int c = picture ? alpha(0xFFFFFFFF, strength) : layer == 0 ? alpha(accent(), strength) : alpha(Ui.mix(accent2(), 0xFFFFFFFF, 0.45f), strength);
			g.blit(RenderPipelines.GUI_TEXTURED, id, 0, R, u, v + R, W, H - 2 * R, W, H - 2 * R, tw, th, c);
			for (int i = 0; i < R; ) { // the rounded ends, rows of the same width in one piece
				int in = inset(R, i), n = 1;
				while (i + n < R && inset(R, i + n) == in) n++;
				g.blit(RenderPipelines.GUI_TEXTURED, id, in, i, u + in, v + i, W - 2 * in, n, W - 2 * in, n, tw, th, c);
				g.blit(RenderPipelines.GUI_TEXTURED, id, in, H - i - n, u + in, v + H - i - n, W - 2 * in, n, W - 2 * in, n, tw, th, c);
				i += n;
			}
		}
		g.pose().popMatrix();
	}

	private static int inset(int R, int row) {
		double k = R - row - 0.5;
		return (int) Math.round(R - Math.sqrt(Math.max(0, R * R - k * k)));
	}

	/** Spotlights and the turning ring the figure stands on. Feet at (cx, feet), ring w wide. */
	static void stage(GuiGraphicsExtractor g, int cx, int feet, int top, int w) {
		float t = still() ? 0 : (float) (now / 1000);
		int a = accent(), b = accent2(), h = feet - top + w / 8;
		if (!PackMixerConfig.settings().uiPerformance) {
			for (int i = -1; i <= 1; i++) {
				g.pose().pushMatrix();
				g.pose().translate(cx + i * w * 0.22f, top);
				g.pose().rotate((float) Math.toRadians(-i * 13 + Math.sin(t * 0.6 + i * 2) * 3));
				int bw = w * (i == 0 ? 11 : 8) / 10;
				g.blit(RenderPipelines.GUI_TEXTURED, BEAM, -bw / 2, 0, 0, 0, bw, h, 256, 256, 256, 256, alpha(i == 0 ? b : a, i == 0 ? 0.26f : 0.30f));
				g.pose().popMatrix();
			}
		}
		glow(g, cx, feet, w * 13 / 10, w * 5 / 10, alpha(a, 0.75f));
		for (int i = 0; i < 2; i++) {
			int s = i == 0 ? w : w * 66 / 100;
			g.pose().pushMatrix();
			g.pose().translate(cx, feet);
			g.pose().scale(1f, 0.27f);
			g.pose().rotate((i == 0 ? 0.35f : -0.6f) * t);
			g.blit(RenderPipelines.GUI_TEXTURED, FLOOR, -s / 2, -s / 2, 0, 0, s, s, 256, 256, 256, 256, alpha(i == 0 ? b : a, i == 0 ? 0.95f : 0.7f));
			g.pose().popMatrix();
		}
		glow(g, cx, feet, w * 6 / 10, w * 2 / 10, 0xA0000000);
	}

	/** Small lights rising through an area. */
	static void dust(GuiGraphicsExtractor g, int x, int y, int w, int h, int n, int color) {
		if (still()) return;
		float t = (float) (now / 1000);
		for (int i = 0; i < n; i++) {
			float r1 = (i * 0.618034f) % 1, r2 = (i * 0.754877f + 0.3f) % 1, p = (t * (0.035f + 0.05f * r2) + r2) % 1;
			float px = x + (r1 + 0.03f * (float) Math.sin(t * (0.5 + r1) + i)) * w, py = y + (1 - p) * h;
			int s = 3 + (int) (r2 * 4);
			g.pose().pushMatrix();
			g.pose().translate(px, py);
			glow(g, 0, 0, s, s, alpha(color, (float) Math.sin(p * Math.PI) * (0.35f + 0.55f * r1)));
			g.pose().popMatrix();
		}
	}

	/** Light around something chosen. */
	static void halo(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		around(g, HALO, x, y, w, h, color, Math.min(w, h) < 26 ? 6 : 12);
	}

	/** The Testo emblem in the accent colour. */
	static void emblem(GuiGraphicsExtractor g, int cx, int cy, int size) {
		glow(g, cx, cy, size * 2, size * 2, alpha(accent(), 0.55f));
		int[] c = {accent(), alpha(accent2(), 0.95f), 0xFFFFFFFF};
		for (int i = 0; i < 3; i++) g.blit(RenderPipelines.GUI_TEXTURED, EMBLEM[i], cx - size / 2, cy - size / 2, 0, 0, size, size, 128, 128, 128, 128, c[i]);
	}

	/** Text field with the menu's own letters and look. */
	static final class Box extends net.minecraft.client.gui.components.EditBox {
		private boolean framed = true;
		private Component hintText = Component.empty();
		private final Anim hover = new Anim(180);

		Box(Font font, int x, int y, int w, int h, Component name) {
			super(font, x, y, w, h, name);
		}

		@Override
		public void setBordered(boolean b) {
			super.setBordered(b);
			framed = b;
		}

		@Override
		public void setHint(Component c) {
			super.setHint(c);
			hintText = c;
		}

		private int textX() {
			return getX() + (framed ? 6 : 2);
		}

		private int offset() {
			if (!isFocused()) return 0;
			return Math.max(0, w(getValue().substring(0, Math.min(getCursorPosition(), getValue().length()))) - (getWidth() - 14));
		}

		@Override
		public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			hover.set(isHovered() || isFocused() ? 1 : 0);
			int x = getX() - (framed ? 0 : 5), y = getY() - (framed ? 0 : 3), w = getWidth() + (framed ? 0 : 8), h = getHeight() + (framed ? 0 : 4);
			glass(g, x, y, w, h, 6, Ui.mix(0xB8262633, 0xF03A3A52, hover.get()));
			if (isFocused()) ring(g, x, y, w, h, 6, accent2());
			int ty = y + (h - 8) / 2, off = offset();
			g.enableScissor(x + 3, y, x + w - 3, y + h);
			if (getValue().isEmpty()) str(g, hintText.getString().replace("⌕ ", ""), textX(), ty, MUTED);
			str(g, getValue(), textX() - off, ty, TEXT);
			if (isFocused() && (System.currentTimeMillis() / 500) % 2 == 0) {
				int cx = textX() - off + w(getValue().substring(0, Math.min(getCursorPosition(), getValue().length())));
				g.fill(cx, ty - 1, cx + 1, ty + 9, accent2());
			}
			g.disableScissor();
		}

		private static int w(String t) {
			return UiKit.w(t);
		}

		@Override
		public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean twice) {
			double at = event.x() - textX() + offset();
			int i = 0;
			while (i < getValue().length() && w(getValue().substring(0, i + 1)) - 2 < at) i++;
			moveCursorTo(i, false);
		}
	}

	private static Identifier tex(String name) {
		return Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/gui/ui/" + name + ".png");
	}

	private static final Identifier GLOW = tex("glow"), SHADOW = tex("shadow"), HALO = tex("halo");
	private static final Identifier[] EMBLEM = {tex("emblem_a"), tex("emblem_b"), tex("emblem_t")};
	private static final Map<String, Identifier> ICONS = new HashMap<>();

	/** Soft light, w x h around its centre. */
	static void glow(GuiGraphicsExtractor g, int cx, int cy, int w, int h, int color) {
		if ((color >>> 24) == 0 || PackMixerConfig.settings().uiPerformance) return;
		g.blit(RenderPipelines.GUI_TEXTURED, GLOW, cx - w / 2, cy - h / 2, 0, 0, w, h, 128, 128, 128, 128, color);
	}

	/** Shadow around a window. */
	static void shadow(GuiGraphicsExtractor g, int x, int y, int w, int h, float strength) {
		around(g, SHADOW, x, y, w, h, alpha(0xFF000000, strength), 24);
	}

	/** Border light or shadow, o units wide (6, 12 or 24). */
	private static void around(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int color, int o) {
		if ((color >>> 24) == 0 || PackMixerConfig.settings().uiPerformance) return;
		int k = 48 / o, W = w + 2 * o, H = h + 2 * o, c = Math.min(88 / k, Math.min(W, H) / 2), X = x - o, Y = y - o;
		int[] px = {X, X + c, X + W - c}, py = {Y, Y + c, Y + H - c}, pw = {c, W - 2 * c, c}, ph = {c, H - 2 * c, c}, u = {0, 94, 192 - c * k}, uw = {c * k, 4, c * k};
		for (int i = 0; i < 3; i++)
			for (int j = 0; j < 3; j++)
				if ((i != 1 || j != 1) && pw[i] > 0 && ph[j] > 0) g.blit(RenderPipelines.GUI_TEXTURED, id, px[i], py[j], u[i], u[j], pw[i], ph[j], uw[i], uw[j], 192, 192, color);
	}

	static void icon(GuiGraphicsExtractor g, String name, int cx, int cy, int size, int color) {
		Identifier id = ICONS.computeIfAbsent(name, n -> tex("i_" + n));
		g.pose().pushMatrix();
		g.pose().translate(snap(cx - size / 2f), snap(cy - size / 2f));
		g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, size, size, 48, 48, 48, 48, color);
		g.pose().popMatrix();
	}

	private UiKit() {
	}
}
