package de.testo.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

/**
 * Look of the menus: window with cut corners over a purple night/mountain background,
 * dark header bar, translucent cards, light "Done"/"Settings" buttons, white pill switches.
 */
public final class Ui {
	// ---- palette
	public static final int TEXT = 0xFFF2F0F7;
	public static final int DIM = 0xFFA9A3BC;
	public static final int FAINT = 0x99A9A3BC;
	public static final int ACCENT = 0xFFFFFFFF;
	public static final int GOLD = 0xFFFFD25A;
	public static final int GOOD = 0xFF8FF0B0;
	public static final int CARD = 0x48000000;
	public static final int CARD_HOVER = 0x30FFFFFF;
	public static final int SEPARATOR = 0x33FFFFFF;
	public static final int LINE = 0x33FFFFFF;
	public static final int CHAMFER = 8;

	/** Menu background pictures (settings -> background). */
	public static final java.util.List<String> BACKGROUNDS = java.util.List.of("purple", "sunset", "sakura", "void", "night", "aurora",
			"ocean", "frost", "forest", "inferno");

	public static Identifier background(String id) {
		return Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID,
				id == null || id.equals("purple") || !BACKGROUNDS.contains(id) ? "textures/gui/background.png" : "textures/gui/background_" + id + ".png");
	}
	private static final int BG_W = 512, BG_H = 288;

	public static float time() {
		return (System.currentTimeMillis() % 3_600_000L) / 1000f;
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	// ======================================================================= window

	/** Left/right inset of a row inside the cut-corner window (top-left and bottom-right corners are cut). */
	private static int insetLeft(int row, int h) {
		return row < CHAMFER ? CHAMFER - row : 0;
	}

	private static int insetRight(int row, int h) {
		return row >= h - CHAMFER ? CHAMFER - (h - 1 - row) : 0;
	}

	/** Window with background picture, dark tint, cut corners and corner brackets. */
	public static void window(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		UiKit.window(g, x0, y0, x1, y1);
		if (PackMixerConfig.settings().menuSnow) snow(g, x0, y0, x1, y1);
	}

	/** Kept for older call sites. */
	public static void panel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		window(g, x0, y0, x1, y1);
	}

	/** Dark header band at the top of a window (height 18) + separator. */
	public static void headerBar(GuiGraphicsExtractor g, int x0, int y0, int x1) {
		g.fill(x0 + 8, y0 + 19, x1 - 8, y0 + 20, 0x24FFFFFF);
	}

	/** Brand name in the headers. */
	public static final String BRAND = "TESTO STYLES";

	/** "TESTO STYLES | SUBTITLE" brand text in the header. */
	public static void brand(GuiGraphicsExtractor g, int x, int y, String subtitle) {
		UiKit.text(g, UiKit.F.B, "Testo Styles", x, y + 3.5f, UiKit.TEXT);
		if (subtitle.isEmpty()) return;
		UiKit.text(g, UiKit.F.B, subtitle, x + UiKit.width(UiKit.F.B, "Testo Styles") + 6, y + 3.5f, UiKit.accent2());
	}

	/** Credit top-left of the screen. */
	public static void header(GuiGraphicsExtractor g, int screenWidth, String subtitle) {
		UiKit.str(g, PackMixerClient.CREDIT, 6, 6, 0xFFD9C8FF, true);
	}

	public static void hLine(GuiGraphicsExtractor g, int x0, int x1, int y) {
		g.fill(x0, y, x1, y + 1, LINE);
	}

	/** Small text cut to a width (with "..."), at most {@code lines} lines, broken at spaces. */
	public static void smallWrapped(GuiGraphicsExtractor g, String text, int x, int y, int width, int lines, int color) {
		String rest = text;
		for (int l = 0; l < lines && !rest.isEmpty(); l++) {
			String line = rest;
			if (smallWidth(line) > width) {
				int cut = line.length();
				while (cut > 1 && smallWidth(line.substring(0, cut) + (l == lines - 1 ? "..." : "")) > width) cut--;
				int space = line.lastIndexOf(' ', cut);
				if (l < lines - 1 && space > 0) cut = space;
				line = line.substring(0, cut).trim() + (l == lines - 1 && cut < rest.length() ? "..." : "");
				rest = rest.substring(Math.min(rest.length(), cut)).trim();
			} else rest = "";
			small(g, line, x, y + l * 8, color);
		}
	}

	/** Small text (75 %). */
	public static void small(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		UiKit.text(g, UiKit.F.S, text, x, y + 3, color);
	}

	public static int smallWidth(String text) {
		return UiKit.width(UiKit.F.S, text);
	}

	/** "| TITLE  12 Styles" section label. */
	public static void section(GuiGraphicsExtractor g, String title, String count, int x, int y) {
		UiKit.text(g, UiKit.F.L, title, x, y + 4, UiKit.TEXT);
		if (count != null && !count.isEmpty()) small(g, count, x + UiKit.width(UiKit.F.L, title) + 6, y + 2, 0xFF9898AA);
	}

	/** Gradient text, used for the "Testohd" brand inside pack names. */
	public static int gradientText(GuiGraphicsExtractor g, String text, int x, int y) {
		int cx = x;
		for (int i = 0; i < text.length(); i++) {
			float t = text.length() <= 1 ? 0 : i / (float) (text.length() - 1);
			int c = lerp(0xFFFFFFFF, UiKit.accent2(), t);
			String ch = String.valueOf(text.charAt(i));
			UiKit.str(g, ch, cx, y, c, false);
			cx += UiKit.w(ch);
		}
		return cx - x;
	}

	/**
	 * Item for an icon. Newer Minecraft versions can't create items before a world was loaded
	 * (main menu) - then the icon is simply left empty instead of crashing.
	 */
	public static net.minecraft.world.item.ItemStack stack(net.minecraft.world.level.ItemLike item) {
		try {
			return new net.minecraft.world.item.ItemStack(item);
		} catch (Throwable e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** Item icon that also works in the main menu of newer versions: then the item texture is drawn directly. */
	public static final class Icon {
		private final net.minecraft.world.item.Item item;
		private net.minecraft.world.item.ItemStack stack;

		public Icon(net.minecraft.world.level.ItemLike item) {
			this.item = item.asItem();
		}

		private PreviewCache.Preview fallback;
		private boolean resolved;

		private String[] candidates;

		/** Call in screen init: finds the item, or starts loading its texture (newer versions draw no items in the main menu). */
		public void preload() {
			if (stack == null || stack.isEmpty()) stack = stack(item);
			if (!stack.isEmpty() || resolved) return;
			resolved = true;
			String name = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
			candidates = new String[]{"textures/item/" + name + ".png", "textures/block/" + name + ".png",
					"textures/block/" + name + "_side.png", "textures/block/" + name + "_front.png"};
			for (String p : candidates) ICONS.texture(null, p); // loads in the background
		}

		void draw(GuiGraphicsExtractor g, int x, int y, int size) {
			if (stack != null && !stack.isEmpty()) {
				item(g, stack, x, y, size);
				return;
			}
			if (fallback == null && candidates != null) {
				for (String p : candidates) {
					PreviewCache.Preview pv = ICONS.texture(null, p);
					if (pv != null) { fallback = pv; break; }
					if (ICONS.pending) break; // the better candidate isn't ready yet
				}
			}
			if (fallback != null) drawIcon(g, fallback, x, y, size, 0xFFFFFFFF);
		}
	}

	private static final PreviewCache ICONS = new PreviewCache();
	/** The turning pictures of the 3D cosmetics: loaded when shown, gone again half a minute later. */
	private static final PreviewCache TURNING = new PreviewCache(CosModels.KEEP);

	private static final java.util.Map<String, PreviewCache.Preview> PRELOADED = new java.util.HashMap<>();

	/** Loads the menu textures of the cosmetics (call in screen init, not while drawing). */
	public static void preloadCosmetics() {
		for (Cosmetics.Slot slot : Cosmetics.Slot.values())
			for (String id : slot.items) {
				String tex = cosmeticTexture(id);
				if (tex != null) ICONS.modTexture(tex); // loads in the background
			}
	}

	/** Picture of a cosmetic for menus without items: wing / V1 hat texture, or a pre-rendered icon. */
	private static String cosmeticTexture(String id) {
		if (Cosmetics.WINGS.contains(id)) return "textures/item/wing_" + id.replace("_wings", "") + ".png";
		if (Cosmetics.TEXTURED.contains(id)) return "textures/item/hat_" + id + ".png";
		if (id.startsWith("fx_") || id.startsWith("cape_") || CosModels.has(id)) return null; // drawn another way
		return "textures/gui/cosmetic/" + id + ".png";
	}

	public static Icon icon(net.minecraft.world.level.ItemLike item) {
		return new Icon(item);
	}

	/** A cosmetic's item; in the main menu of newer versions its texture instead (wings / V1 hats). */
	public static void cosmetic(GuiGraphicsExtractor g, net.minecraft.world.item.ItemStack stack, String id, int x, int y, int size) {
		if (id.startsWith("cape_")) { // capes: the outside of the animated cape itself
			int h = size, w = size * 10 / 16;
			net.minecraft.resources.Identifier cape = Capes.frame(id, (long) (time() * 20));
			if (cape != null) g.blit(RenderPipelines.GUI_TEXTURED, cape, x + (size - w) / 2, y, 1f, 1f, w, h, 10, 16, 64, 32, 0xFFFFFFFF);
			return;
		}
		if (CosModels.has(id)) { // the 3D cosmetics: a picture of the model turning around
			int frames = 24, f = (int) (time() * 9) % frames;
			PreviewCache.Preview pic = TURNING.modFrames("textures/cosmetic/icon/" + id, frames);
			if (pic != null) g.blit(RenderPipelines.GUI_TEXTURED, pic.id(),
					x, y, 0f, (float) (f * 128), size, size, 128, 128, 128, 128 * frames, 0xFFFFFFFF);
			return;
		}
		if (stack != null && !stack.isEmpty()) {
			item(g, stack, x, y, size);
			return;
		}
		String tex = cosmeticTexture(id);
		PreviewCache.Preview pv = tex == null ? null : ICONS.modTexture(tex);
		if (pv == null) return;
		if (Cosmetics.WINGS.contains(id)) { // both wings side by side
			int fw = pv.width(), fh = fw * 4 / 3, frames = Math.max(1, pv.height() / fh);
			int f = (int) (time() * 10) % frames;
			int w = size / 2, h = w * 4 / 3, yy = y + (size - h) / 2;
			g.blit(RenderPipelines.GUI_TEXTURED, pv.id(), x, yy, 0f, (float) (f * fh), w, h, fw, fh, fw, pv.height(), 0xFFFFFFFF);
			g.blit(RenderPipelines.GUI_TEXTURED, pv.id(), x + w, yy, (float) fw, (float) (f * fh), w, h, -fw, fh, fw, pv.height(), 0xFFFFFFFF);
			return;
		}
		int fw = pv.width(), fh = Cosmetics.TEXTURED.contains(id) && id.endsWith("_crown") ? fw / 2 : fw, frames = Math.max(1, pv.height() / fh);
		int f = (int) (time() * 10) % frames;
		int h = size * fh / fw;
		g.blit(RenderPipelines.GUI_TEXTURED, pv.id(), x, y + (size - h) / 2, 0f, (float) (f * fh), size, h, fw, fh, fw, pv.height(), 0xFFFFFFFF);
	}

	/**
	 * Smooth scrolling for lists that move by whole rows: instead of jumping, the content glides to its new place
	 * (a short ease-out). kick() with how far the content has to travel, now() is the offset to draw it at.
	 */
	public static final class Glide {
		private float from;
		private long at;

		public void kick(float px) {
			float start = Math.max(-200F, Math.min(200F, now() + px));
			this.from = start;
			this.at = System.currentTimeMillis();
		}

		public float now() {
			float t = (System.currentTimeMillis() - at) / 180F;
			if (t >= 1F) return 0F;
			float e = 1F - (1F - t) * (1F - t) * (1F - t);
			return from * (1F - e);
		}
	}

	/** Draws list widgets moved down by dy and clipped to the list area (the rest of the screen is drawn normally). */
	public static void drawShifted(GuiGraphicsExtractor g, java.util.List<? extends net.minecraft.client.gui.components.AbstractWidget> ws, int dy,
			int x0, int y0, int x1, int y1, int mx, int my, float delta) {
		g.enableScissor(x0, y0, x1, y1);
		for (net.minecraft.client.gui.components.AbstractWidget w : ws) {
			int y = w.getY();
			w.visible = true;
			w.setY(y + dy);
			w.extractRenderState(g, mx, my, delta);
			w.setY(y);
		}
		g.disableScissor();
	}

	/** Hides list widgets for the normal widget pass (they are drawn by drawShifted afterwards). */
	public static void hide(java.util.List<? extends net.minecraft.client.gui.components.AbstractWidget> ws) {
		for (net.minecraft.client.gui.components.AbstractWidget w : ws) w.visible = false;
	}

	public static void item(GuiGraphicsExtractor g, Icon icon, int x, int y, int size) {
		if (icon != null) icon.draw(g, x, y, size);
	}

	/** Display name of a pack: built-in packs are translated ("packmixer.pack.<folder name>"). */
	public static String packDisplay(String name) {
		if (name == null) return "";
		String key = "packmixer.pack." + name.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
		String shown = net.minecraft.locale.Language.getInstance().has(key) ? net.minecraft.client.resources.language.I18n.get(key) : name;
		// the brand is just "Testo" now (the folders keep their old names, so saved choices stay)
		return shown.replace("Testohd23 ", "Testo ").replace("Testohd ", "Testo ");
	}

	/** Pack name: built-in packs are drawn in the brand gradient. */
	public static void packName(GuiGraphicsExtractor g, String name, int centerX, int y, int maxW, boolean bright) {
		String shown = packDisplay(name);
		if (BuiltinPacks.isBuiltin(name)) // the "TS" badge already says it: "V1 Purple", "V2 Sand", "Christmas V1 Turquoise"
			shown = shown.replace("Testo ", "");
		// long names get a little smaller before they are shortened
		UiKit.F f = UiKit.width(UiKit.F.B, shown) <= maxW ? UiKit.F.B : UiKit.F.S;
		if (UiKit.width(f, shown) > maxW) {
			while (shown.length() > 1 && UiKit.width(f, shown + "…") > maxW) shown = shown.substring(0, shown.length() - 1);
			shown = shown.stripTrailing() + "…";
		}
		UiKit.center(g, f, shown, centerX, y + 3.5f, bright ? 0xFFFFFFFF : 0xFFC9C9D8);
	}

	/** Tiny tag like "TS" in the bottom-left of a card. */
	public static void badge(GuiGraphicsExtractor g, String text, int x, int y) {
		int w = smallWidth(text) + 6;
		UiKit.round(g, x, y - 1, w, 9, 3, UiKit.alpha(UiKit.accent(), 0.75f));
		small(g, text, x + 3, y + 1, UiKit.onAccent());
	}

	public static void selectedFrame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		UiKit.ring(g, x, y, w, h, 8, UiKit.accent2());
		UiKit.round(g, x + 4, y + 4, 11, 11, 5, UiKit.accent());
		UiKit.icon(g, "check", x + 9, y + 9, 8, UiKit.onAccent());
	}

	/** Short message above the hotbar. */
	public static void actionBar(Component text) {
		var p = Minecraft.getInstance().player;
		if (p != null) p.sendOverlayMessage(text);
	}

	/** Placeholder while a preview is loading: a soft square that breathes. */
	static void loading(GuiGraphicsExtractor g, int x, int y, int size) {
		int m = size / 5, s = size - 2 * m;
		g.fill(x + m, y + m, x + size - m, y + size - m, 0x12FFFFFF);
		// a soft light band that moves across (shimmer)
		float p = (time() * 0.9f + (x * 7 + y * 3) % 100 / 100f) % 1.4f - 0.2f;
		int band = Math.max(2, s / 3);
		int bx = x + m + Math.round(p * s) - band / 2;
		for (int i = 0; i < band; i++) {
			int px = bx + i;
			if (px < x + m || px >= x + size - m) continue;
			float k = 1 - Math.abs(i - band / 2f) / (band / 2f);
			g.fill(px, y + m, px + 1, y + size - m, (int) (k * 0x22) << 24 | 0xFFFFFF);
		}
	}

	/** Smooth 0..1 values that follow a target (hover, switches, ...), kept across widget rebuilds by a key. */
	private static final java.util.HashMap<String, long[]> ANIMS = new java.util.HashMap<>();

	/** Moves towards on/off at {@code perSecond} (full way in 1/perSecond s), eased. Value stored as 0..10000. */
	public static float anim(String key, boolean on, float perSecond) {
		long now = System.nanoTime();
		long[] a = ANIMS.get(key);
		if (a == null) {
			if (ANIMS.size() > 600) ANIMS.entrySet().removeIf(e -> now - e.getValue()[1] > 5_000_000_000L);
			a = new long[]{on ? 10000 : 0, now};
			ANIMS.put(key, a);
		}
		float dt = Math.min(0.1f, (now - a[1]) / 1e9f);
		a[1] = now;
		long step = Math.round(dt * Math.min(perSecond, 6f) * 10000); // calm: about 170 ms
		a[0] = on ? Math.min(10000, a[0] + step) : Math.max(0, a[0] - step);
		float v = a[0] / 10000f;
		return v * v * (3 - 2 * v); // smoothstep
	}

	/** Colour between two ARGB colours (alpha too). */
	public static int mix(int c1, int c2, float t) {
		int a = (int) (((c1 >>> 24) & 255) + (((c2 >>> 24) & 255) - ((c1 >>> 24) & 255)) * t);
		int r = (int) (((c1 >> 16) & 255) + (((c2 >> 16) & 255) - ((c1 >> 16) & 255)) * t);
		int gg = (int) (((c1 >> 8) & 255) + (((c2 >> 8) & 255) - ((c1 >> 8) & 255)) * t);
		int b = (int) ((c1 & 255) + ((c2 & 255) - (c1 & 255)) * t);
		return a << 24 | r << 16 | gg << 8 | b;
	}

	/** A soft light that fades out to the sides (used under hovered / selected things). */
	public static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h, int rgb, float strength) {
		if (strength <= 0.01f) return;
		for (int i = 3; i >= 1; i--) {
			int a = (int) (strength * (0x16 - i * 4));
			if (a > 0) g.fill(x - i, y - i, x + w + i, y + h + i, a << 24 | (rgb & 0xFFFFFF));
		}
	}

	/** Small explanation next to the mouse. */
	public record Tip(Component text) {
		public static Tip create(Component text) {
			return new Tip(text);
		}
	}

	private static final java.util.Map<net.minecraft.client.gui.components.AbstractWidget, Tip> TIPS = new java.util.WeakHashMap<>();
	private static Object tipOf;
	private static long tipSince;

	public static void setTip(net.minecraft.client.gui.components.AbstractWidget w, Tip tip) {
		TIPS.put(w, tip);
	}

	/** Last thing a screen draws: the explanation of what is under the mouse, after a short moment. */
	public static void drawTips(GuiGraphicsExtractor g, net.minecraft.client.gui.screens.Screen screen, int mouseX, int mouseY) {
		for (var c : screen.children()) {
			if (!(c instanceof net.minecraft.client.gui.components.AbstractWidget w) || !w.visible || !TIPS.containsKey(w) || !w.isMouseOver(mouseX, mouseY)) continue;
			long now = System.currentTimeMillis();
			Object key = w.getMessage().getString() + w.getX();
			if (!key.equals(tipOf)) {
				tipOf = key;
				tipSince = now;
			}
			if (now - tipSince < 350) return;
			Component styled = UiKit.styled(TIPS.get(w).text());
			var lines = font().split(styled, 190);
			int tw = 0;
			for (var l : lines) tw = Math.max(tw, font().width(l));
			int W = tw + 14, H = lines.size() * 11 + 8, x = Math.min(mouseX + 10, screen.width - W - 4), y = mouseY + 14 + H > screen.height ? mouseY - H - 6 : mouseY + 14;
			g.nextStratum();
			UiKit.shadow(g, x, y, W, H, 0.6f);
			UiKit.glass(g, x, y, W, H, 7, 0xFA1C1C2A);
			for (int i = 0; i < lines.size(); i++) UiKit.str(g, lines.get(i), x + 7, y + 6 + i * 11, TEXT);
			return;
		}
		tipOf = null;
	}

	/** Intro: 0 -> 1 in 150 ms. */
	public static float intro(long openedAt) {
		float p = Math.min(1f, (System.currentTimeMillis() - openedAt) / 150f);
		return 1f - (1f - p) * (1f - p);
	}

	public static int lerp(int c1, int c2, float t) {
		t = Math.max(0, Math.min(1, t));
		int a = (int) (((c1 >>> 24) & 0xFF) * (1 - t) + ((c2 >>> 24) & 0xFF) * t);
		int r = (int) (((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
		int gg = (int) (((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
		int b = (int) ((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}

	private static int hash(int x, int y) {
		int h = x * 374761393 + y * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		return h ^ (h >>> 16);
	}

	private static void snow(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		float t = time();
		int w = x1 - x0, h = y1 - y0;
		for (int i = 0; i < 30; i++) {
			float speed = 6 + Math.floorMod(hash(i, 3), 8);
			float fy = (t * speed + Math.floorMod(hash(i, 4), h)) % h;
			float fx = Math.floorMod(hash(i, 5), w) + (float) Math.sin(t * 0.6 + i) * 3;
			int px = x0 + (int) Math.max(2, Math.min(w - 3, fx));
			g.fill(px, y0 + (int) fy, px + 1, y0 + (int) fy + 1, 0x90FFFFFF);
		}
	}

	/** Item icon at any size. */
	public static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y, int size) {
		if (stack == null || stack.isEmpty()) return;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size / 16f, size / 16f);
		g.item(stack, 0, 0);
		g.pose().popMatrix();
	}

	/** White pill switch (as in the reference). */
	public static void drawSwitch(GuiGraphicsExtractor g, int x, int y, boolean on) {
		float t = anim("switch" + x + "," + y, on, 7f);
		UiKit.round(g, x, y - 1, 17, 10, 5, mix(0xFF3A3A4C, UiKit.accent(), t));
		g.pose().pushMatrix();
		g.pose().translate(UiKit.snap(7 * t), 0);
		UiKit.round(g, x + 2, y + 1, 6, 6, 3, mix(0xFFC4C4D0, UiKit.onAccent(), t));
		g.pose().popMatrix();
	}

	/** Slider icon (three lines with knobs) used on the Settings button. */
	public static void slidersIcon(GuiGraphicsExtractor g, int x, int y, int color) {
		for (int i = 0; i < 3; i++) {
			g.fill(x, y + i * 3, x + 9, y + i * 3 + 1, color);
			int k = x + (i == 1 ? 6 : i == 0 ? 2 : 4);
			g.fill(k, y + i * 3 - 1, k + 2, y + i * 3 + 2, color);
		}
	}

	// ======================================================================= previews

	public static void drawPreview(GuiGraphicsExtractor g, PreviewCache cache, Category cat, SourcePack pack, int x, int y, int size) {
		drawPreview(g, cache, cat, pack, x, y, size, 0f, false, false);
	}

	/**
	 * Animated preview: blocks turn slowly as real 3D cubes (fast spin on hover),
	 * items float and sway a little – like the reference video.
	 * @param phase per-card offset so the cards don't move in sync
	 */
	public static void drawPreview(GuiGraphicsExtractor g, PreviewCache cache, Category cat, SourcePack pack, int x, int y, int size,
			float phase, boolean hover, boolean animate) {
		drawPreview(g, cache, cat, pack, x, y, size, phase, hover, animate, null);
	}

	/** @param own picture to show instead of the normal one of the category (null = the normal one) */
	static void drawPreview(GuiGraphicsExtractor g, PreviewCache cache, Category cat, SourcePack pack, int x, int y, int size,
			float phase, boolean hover, boolean animate, java.util.function.Supplier<PreviewCache.Preview> own) {
		float t = time();
		float bob = animate ? (float) Math.sin(t * 2.0 + phase) * size * 0.04f : 0f;
		if (cat.isCube()) {
			PreviewCache.Preview top = cache.texture(pack, cat.cube.get(0));
			boolean waiting = cache.pending;
			PreviewCache.Preview side = cache.texture(pack, cat.cube.get(1));
			waiting |= cache.pending;
			if (waiting) {
				loading(g, x, y, size);
				return;
			}
			if (top != null && side != null) {
				float yaw;
				if (!animate) yaw = 45f;
				else if (hover) yaw = 45f + (t * 90f + phase * 30f) % 360f;     // spin while hovered
				else yaw = 45f + (float) Math.sin(t * 0.9 + phase) * 18f;        // gentle sway
				drawCube(g, top, side, cat.topTintArgb(), x, y + bob, size, yaw);
				return;
			}
		}
		if (cat.id.equals("end_crystal") || cat.id.equals(DefaultCategories.FULL_PACK)) {
			PreviewCache.Preview c = cache.crystal3d(pack);
			if (cache.pending) {
				loading(g, x, y, size);
				return;
			}
			if (c != null) { // placed crystal in 3D: floats and turns like in the world (faster on hover)
				int n = PreviewCache.CRYSTAL_FRAMES, fw = c.width();
				int f = animate ? Math.floorMod((int) (t * (hover ? 24 : 14) + phase * 9), n) : 6;
				g.blit(RenderPipelines.GUI_TEXTURED, c.id(), x, y, 0f, (float) (f * fw), size, size, fw, fw, fw, c.height(), 0xFFFFFFFF);
				return;
			}
		}
		if (cat.id.equals("sky") && pack != null) { // Testo skies: their moving sky, night and day in turns
			net.minecraft.resources.Identifier sky = LiveSky.picture(pack.name);
			if (sky != null) {
				g.blit(RenderPipelines.GUI_TEXTURED, sky, x, y, 0f, 0f, size, size, 128, 128, 256, 128, 0xFFFFFFFF);
				double turn = animate ? Math.sin(time() * 0.7 + phase) * 2.2 + 0.5 : 0;
				int a = (int) (Math.max(0, Math.min(1, turn)) * 255);
				if (a > 4) g.blit(RenderPipelines.GUI_TEXTURED, sky, x, y, 128f, 0f, size, size, 128, 128, 256, 128, a << 24 | 0xFFFFFF);
				return;
			}
		}
		PreviewCache.Preview p = own != null ? own.get() : cache.icon(cat, pack);
		if (p == null) { // still loading: soft placeholder; nothing to show: leave the card empty instead of a "?"
			if (cache.pending) loading(g, x, y, size);
			return;
		}
		if (!animate) {
			drawIcon(g, p, x, y, size, 0xFFFFFFFF);
			return;
		}
		boolean flat = p.path() != null && (p.path().contains("/gui/") || p.path().contains("/sky/")
				|| p.path().contains("/environment/") || p.path().contains("/misc/"));
		if (flat) { // GUI parts and skies: no wobbling, just a soft pulse
			float pulse = 1f + (float) Math.sin(t * 2 + phase) * (hover ? 0.035f : 0.015f);
			g.pose().pushMatrix();
			g.pose().translate(x + size / 2f, y + size / 2f);
			g.pose().scale(pulse, pulse);
			g.pose().translate(-size / 2f, -size / 2f);
			drawIcon(g, p, 0, 0, size, 0xFFFFFFFF);
			g.pose().popMatrix();
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(x + size / 2f, y + size / 2f + bob);
		if (hover) {
			// hovered: the item turns around like a dropped item, with a bit of thickness
			double turn = (t - hoverStart(phase)) * 3.2;
			float sx = (float) Math.cos(turn);
			float scale = 1.12f;
			if (Math.abs(sx) < 0.12f) sx = Math.copySign(0.12f, sx);
			g.pose().scale(scale, scale);
			for (int i = 3; i >= 1; i--) { // edge / depth
				g.pose().pushMatrix();
				g.pose().translate((float) Math.sin(turn) * i * 0.45f, 0);
				g.pose().scale(sx, 1f);
				g.pose().translate(-size / 2f, -size / 2f);
				drawIcon(g, p, 0, 0, size, 0xFF000000 | (0x50 + i * 0x10) * 0x010101);
				g.pose().popMatrix();
			}
			g.pose().scale(sx, 1f);
		} else {
			// idle: floats, sways and breathes a little
			float sway = (float) Math.sin(t * 1.4 + phase) * 0.07f;
			float breathe = 1f + (float) Math.sin(t * 2.6 + phase) * 0.02f;
			g.pose().rotate(sway);
			g.pose().scale(breathe, breathe);
		}
		g.pose().translate(-size / 2f, -size / 2f);
		drawIcon(g, p, 0, 0, size, 0xFFFFFFFF);
		g.pose().popMatrix();
	}

	private static final java.util.Map<Float, Float> HOVER_START = new java.util.HashMap<>();
	private static long lastHoverFrame;

	/** Lets the spin start facing forward when the mouse enters a card. */
	private static float hoverStart(float phase) {
		long now = System.currentTimeMillis();
		if (now - lastHoverFrame > 120) HOVER_START.clear();
		lastHoverFrame = now;
		return HOVER_START.computeIfAbsent(phase, k -> time());
	}

	/** Small twinkling stars around a selected card's preview. */
	public static void sparkles(GuiGraphicsExtractor g, int cx, int cy, int radius, float phase) {
		float t = time();
		for (int i = 0; i < 4; i++) {
			double a = t * 1.3 + i * Math.PI / 2 + phase;
			int px = cx + (int) Math.round(Math.cos(a) * radius), py = cy + (int) Math.round(Math.sin(a) * radius * 0.8);
			float tw = (float) (Math.sin(t * 5 + i * 1.7) * 0.5 + 0.5);
			int alpha = (int) (90 + tw * 165);
			int c = (alpha << 24) | 0xFFFFFF;
			g.fill(px, py - 1, px + 1, py + 2, c);
			g.fill(px - 1, py, px + 2, py + 1, c);
		}
	}

	// ---- smart icons: entity/GUI atlases are cut into a readable picture, strips animate, everything keeps its aspect

	private record Part(int u, int v, int w, int h, int dx, int dy, boolean flipX, boolean flipY) {
		Part(int u, int v, int w, int h, int dx, int dy) {
			this(u, v, w, h, dx, dy, false, false);
		}
	}

	private record Layout(int base, int lw, int lh, Part... parts) {
	}

	private static Layout layoutFor(String path) {
		if (path == null) return null;
		String p = path.toLowerCase(java.util.Locale.ROOT);
		if (!p.contains("entity/") && !p.contains("models/armor") && !p.contains("gui/container/inventory")) return null;
		if (p.contains("gui/container/inventory")) return new Layout(256, 176, 166, new Part(0, 0, 176, 166, 0, 0));
		if (p.contains("shield")) return new Layout(64, 12, 22, new Part(1, 1, 12, 22, 0, 0));
		if (p.contains("entity/chest/") && !p.contains("_left") && !p.contains("_right")) return new Layout(64, 14, 15,
				new Part(42, 14, 14, 5, 0, 0, false, true),
				new Part(42, 33, 14, 10, 0, 5, false, true),
				new Part(4, 1, 2, 4, 6, 3, false, true));
		if (p.contains("humanoid_leggings") || p.contains("layer_2")) return new Layout(64, 8, 12,
				new Part(4, 20, 4, 12, 0, 0), new Part(4, 20, 4, 12, 4, 0, true, false));
		if (p.contains("equipment/humanoid") || p.contains("layer_1") || p.contains("models/armor")) return new Layout(64, 16, 20,
				new Part(8, 8, 8, 8, 4, 0), new Part(20, 20, 8, 12, 4, 8),
				new Part(44, 20, 4, 12, 0, 8), new Part(44, 20, 4, 12, 12, 8, true, false));
		if (p.contains("elytra")) return new Layout(64, 20, 20,
				new Part(24, 2, 10, 20, 0, 0, true, false), new Part(24, 2, 10, 20, 10, 0));
		if (p.contains("end_crystal")) return new Layout(64, 8, 8, new Part(40, 8, 8, 8, 0, 0), new Part(8, 8, 8, 8, 0, 0));
		return null;
	}

	/** Draws a preview texture nicely into a size x size box. */
	public static void drawIcon(GuiGraphicsExtractor g, PreviewCache.Preview p, int x, int y, int size, int color) {
		int tw = p.width(), th = p.height();
		if (tw <= 0 || th <= 0) return;
		Layout l = layoutFor(p.path());
		if (l != null && tw >= l.base() / 2) {
			float s = tw / (float) l.base();
			float fit = size / (float) Math.max(l.lw(), l.lh());
			g.pose().pushMatrix();
			g.pose().translate(x + (size - l.lw() * fit) / 2f, y + (size - l.lh() * fit) / 2f);
			g.pose().scale(fit, fit);
			for (Part q : l.parts()) {
				// mirrored parts are flipped through the texture coordinates (a mirrored quad would be culled)
				int uw = Math.max(1, Math.round(q.w() * s)), vh = Math.max(1, Math.round(q.h() * s));
				float u = q.u() * s, v = q.v() * s;
				if (q.flipX()) {
					u += uw;
					uw = -uw;
				}
				if (q.flipY()) {
					v += vh;
					vh = -vh;
				}
				g.blit(RenderPipelines.GUI_TEXTURED, p.id(), q.dx(), q.dy(), u, v, q.w(), q.h(), uw, vh, tw, th, color);
			}
			g.pose().popMatrix();
			return;
		}
		if (p.path() != null && p.path().contains("/sky/") && tw * 2 == th * 3) {
			// sky box (3x2 faces): slowly look around along the horizon (bottom row)
			int face = tw / 3;
			float pan = (float) ((Math.sin(time() * 0.35) * 0.5 + 0.5) * face * 2);
			g.blit(RenderPipelines.GUI_TEXTURED, p.id(), x, y, pan, (float) face, size, size, face, face, tw, th, color);
			return;
		}
		if (th > tw && th % tw == 0) { // animated strip (fire, clocks, ...): play the frames
			int frames = th / tw;
			int f = (int) (time() * (p.path() != null && p.path().endsWith(PreviewCache.GLINT) ? PreviewCache.GLINT_FPS : 8)) % frames;
			g.blit(RenderPipelines.GUI_TEXTURED, p.id(), x, y, 0f, (float) (f * tw), size, size, tw, tw, tw, th, color);
			return;
		}
		float fit = size / (float) Math.max(tw, th);
		int dw = Math.max(1, Math.round(tw * fit)), dh = Math.max(1, Math.round(th * fit));
		g.blit(RenderPipelines.GUI_TEXTURED, p.id(), x + (size - dw) / 2, y + (size - dh) / 2, 0f, 0f, dw, dh, tw, th, tw, th, color);
	}

	public static void drawFlat(GuiGraphicsExtractor g, PreviewCache.Preview p, int x, int y, int size, int color) {
		int frameH = Math.min(p.width(), p.height());
		int frames = Math.max(1, p.height() / Math.max(1, frameH));
		int f = frames > 1 ? (int) (time() * 10) % frames : 0; // animated block textures play in the 3D preview too
		g.blit(RenderPipelines.GUI_TEXTURED, p.id(), x, y, 0f, (float) (f * frameH), size, size, p.width(), frameH, p.width(), p.height(), color);
	}

	/** Static isometric cube (kept for older callers). */
	public static void drawCube(GuiGraphicsExtractor g, PreviewCache.Preview top, PreviewCache.Preview side, int topTint, int x, int y, int size) {
		drawCube(g, top, side, topTint, x, y, size, 45f);
	}

	/**
	 * Real 3D cube turned around the vertical axis by {@code yawDeg}, seen slightly from above.
	 * Every visible face is a parallelogram on screen, so it can be drawn with one affine transform.
	 */
	public static void drawCube(GuiGraphicsExtractor g, PreviewCache.Preview top, PreviewCache.Preview side, int topTint,
			float x, float y, int size, float yawDeg) {
		double a = Math.toRadians(yawDeg);
		double ca = Math.cos(a), sa = Math.sin(a);
		double pitchCos = 0.82, pitchSin = 0.5;
		double k = size * 0.42;                      // half edge length on screen
		double cx = x + size / 2.0, cy = y + size / 2.0 + size * 0.04;

		// side faces: normal (nx, nz); right vector r = (nz, -nx)
		int[][] normals = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
		for (int[] n : normals) {
			double nzr = n[0] * sa + n[1] * ca;      // z of the rotated normal (towards the viewer)
			if (nzr <= 0.001) continue;
			double rx = n[1], rz = -n[0];
			double[] tl = {n[0] * 0.5 - rx * 0.5, 0.5, n[1] * 0.5 - rz * 0.5};
			double[] tr = {tl[0] + rx, 0.5, tl[2] + rz};
			double[] bl = {tl[0], -0.5, tl[2]};
			float shade = (float) (0.55 + 0.35 * nzr);
			faceQuad(g, side, project(tl, ca, sa, pitchCos, pitchSin, k, cx, cy), project(tr, ca, sa, pitchCos, pitchSin, k, cx, cy),
					project(bl, ca, sa, pitchCos, pitchSin, k, cx, cy), shade(0xFFFFFFFF, shade));
		}
		// top face
		double[] ttl = {-0.5, 0.5, -0.5}, ttr = {0.5, 0.5, -0.5}, tbl = {-0.5, 0.5, 0.5};
		faceQuad(g, top, project(ttl, ca, sa, pitchCos, pitchSin, k, cx, cy), project(ttr, ca, sa, pitchCos, pitchSin, k, cx, cy),
				project(tbl, ca, sa, pitchCos, pitchSin, k, cx, cy), topTint);
	}

	private static float[] project(double[] p, double ca, double sa, double pc, double ps, double k, double cx, double cy) {
		double xr = p[0] * ca - p[2] * sa;
		double zr = p[0] * sa + p[2] * ca;
		double sx = xr;
		double sy = -p[1] * pc + zr * ps;
		return new float[]{(float) (cx + sx * k), (float) (cy + sy * k)};
	}

	/** Draws a 16x16 texture onto the parallelogram tl / tr / bl. */
	private static void faceQuad(GuiGraphicsExtractor g, PreviewCache.Preview p, float[] tl, float[] tr, float[] bl, int color) {
		int t = 16;
		Matrix3x2f m = new Matrix3x2f((tr[0] - tl[0]) / t, (tr[1] - tl[1]) / t, (bl[0] - tl[0]) / t, (bl[1] - tl[1]) / t, tl[0], tl[1]);
		face(g, p, m, t, color);
	}

	private static void face(GuiGraphicsExtractor g, PreviewCache.Preview p, Matrix3x2f m, int t, int color) {
		g.pose().pushMatrix();
		g.pose().mul(m);
		drawFlat(g, p, 0, 0, t, color);
		g.pose().popMatrix();
	}

	public static int shade(int argb, float f) {
		int a = argb >>> 24;
		int r = (int) (((argb >> 16) & 0xFF) * f), gr = (int) (((argb >> 8) & 0xFF) * f), b = (int) ((argb & 0xFF) * f);
		return (a << 24) | (r << 16) | (gr << 8) | b;
	}

	// ======================================================================= widgets

	public abstract static class FlatButton extends AbstractButton {
		private final Runnable action;

		protected FlatButton(int x, int y, int w, int h, Component message, Runnable action) {
			super(x, y, w, h, message);
			this.action = action;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			action.run();
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}

	/** Category icon in the bar (white dot top-right, grey square when selected). */
	public static class IconButton extends FlatButton {
		private final PreviewCache cache;
		private final Category category;
		private final boolean selected;
		private final boolean changed;

		public IconButton(int x, int y, int size, PreviewCache cache, Category category, boolean selected, boolean changed, Runnable action) {
			super(x, y, size, size, Component.literal(category.displayName()), action);
			this.cache = cache;
			this.category = category;
			this.selected = selected;
			this.changed = changed;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), s = getWidth();
			float hv = anim("icon" + category.id, isHoveredOrFocused() || selected, 9f);
			if (selected) {
				UiKit.halo(g, x, y, s, s, UiKit.alpha(UiKit.accent(), 0.7f));
				UiKit.round(g, x, y, s, s, 6, UiKit.alpha(UiKit.accent(), 0.85f));
				UiKit.plate(g, x, y, s, s, 6, UiKit.RIM, 0x70FFFFFF);
			} else UiKit.glass(g, x, y, s, s, 6, mix(0xA8262633, 0xF03A3A52, hv));
			drawPreview(g, cache, category, null, x + 2, y + 2, s - 4, category.id.hashCode() % 7, isHoveredOrFocused(), isHoveredOrFocused() || selected);
			if (changed) UiKit.round(g, x + s - 5, y + 1, 4, 4, 2, GOLD);
		}
	}

	/** Pack card. */
	public static class Card extends FlatButton {
		private final PreviewCache cache;
		private final Category category;
		private final SourcePack pack;
		private final String label;
		private final boolean selected;
		private final boolean favorite;

		public Card(int x, int y, int w, int h, PreviewCache cache, Category category, SourcePack pack, String label,
				boolean selected, Runnable action) {
			this(x, y, w, h, cache, category, pack, label, selected, false, action);
		}

		public Card(int x, int y, int w, int h, PreviewCache cache, Category category, SourcePack pack, String label,
				boolean selected, boolean favorite, Runnable action) {
			super(x, y, w, h, Component.literal(label), action);
			this.cache = cache;
			this.category = category;
			this.pack = pack;
			this.label = label;
			this.selected = selected;
			this.favorite = favorite;
		}

		public SourcePack pack() {
			return pack;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			// hover: the card zooms in a little, smoothly (drawn around its middle)
			float z = anim("zoom" + getX() + "," + getY() + label, isHoveredOrFocused(), 10f);
			if (z < 0.005f) {
				drawCard(g);
				return;
			}
			float sc = 1f + 0.03f * z, cx = getX() + getWidth() / 2f, cy = getY() + getHeight() / 2f;
			g.pose().pushMatrix();
			g.pose().translate(cx, cy);
			g.pose().scale(sc, sc);
			g.pose().translate(-cx, -cy);
			drawCard(g);
			g.pose().popMatrix();
		}

		private void drawCard(GuiGraphicsExtractor g) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			boolean hover = isHoveredOrFocused();
			float hv = anim("card" + x + "," + y + label, hover, 8f);
			UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), selected ? 0.8f : 0.5f * hv));
			UiKit.round(g, x, y, w, h, 8, 0xD8161620);
			UiKit.plate(g, x, y, w, h, 8, UiKit.UP, UiKit.alpha(UiKit.accent(), selected ? 0.55f : 0.22f + 0.28f * hv));
			if (hv > 0.01f && !selected) UiKit.ring(g, x, y, w, h, 8, UiKit.alpha(UiKit.accent2(), hv));
			UiKit.plate(g, x, y, w, h, 8, UiKit.RIM, 0x3CFFFFFF);
			int size = Math.min(w - 14, h - 20);
			float phase = (pack == null ? 0 : pack.name.hashCode() % 1000) * 0.0123f;
			g.enableScissor(x, y, x + w, y + h);
			drawPreview(g, cache, category, pack, x + (w - size) / 2, y + 5, size, phase, hover, true);
			if (selected) sparkles(g, x + w / 2, y + 5 + size / 2, size / 2 + 2, phase);
			g.disableScissor();
			if (pack != null) badge(g, BuiltinPacks.isBuiltin(pack.name) ? "TS" : "PACK", x + 3, y + h - 20);
			if (favorite) UiKit.str(g, "★", x + w - 9, y + 3, GOLD, false);
			else if (pack != null && hover) UiKit.str(g, "☆", x + w - 9, y + 3, 0xA0FFFFFF, false);
			packName(g, label, x + w / 2, y + h - 10, w - 6, selected || hover);
			if (selected) selectedFrame(g, x, y, w, h);
		}
	}

	/** Tab / list entry / small header button. */
	public static class TextButton extends FlatButton {
		private final boolean highlighted;
		private final int color;

		public TextButton(int x, int y, int w, int h, Component text, boolean highlighted, int color, Runnable action) {
			super(x, y, w, h, text, action);
			this.highlighted = highlighted;
			this.color = color;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			float hv = anim("text" + x + "," + y + "," + w, isHoveredOrFocused() && active, 10f);
			float sel = anim("textsel" + x + "," + y + "," + w, highlighted, 9f);
			if (Ice.on) {
				Ice.pill(g, x, y, x + w, y + h, Math.max(hv, sel), active, x * 17 + y);
				if (sel > 0.01f) Ice.frame(g, x, y, x + w, y + h, (int) (sel * 255) << 24 | 0xFFFFFF, 1);
				UiKit.str(g, getMessage(), x + (w - UiKit.w(getMessage())) / 2, y + (h - 8) / 2,
						mix(0xFFB8C4D8, 0xFFFFFFFF, Math.max(hv, sel)), true);
				return;
			}
			if (h >= 9) {
				UiKit.round(g, x, y, w, h, 5, mix(mix(0x90262633, 0xE03A3A52, hv), UiKit.alpha(UiKit.accent(), 0.6f), sel));
				UiKit.plate(g, x, y, w, h, 5, UiKit.RIM, 0x34FFFFFF);
			}
			int base = !active ? 0xFF6A6478 : color == TEXT ? DIM : color;
			int c = !active ? base : mix(base, TEXT, Math.max(hv, sel));
			String text = getMessage().getString();
			String icon = text.startsWith("☰") ? "mods" : text.startsWith("◉") ? "eye" : text.startsWith("★") ? "starfull" : null;
			if (icon != null) { // the clean icons instead of letter symbols
				String label = text.substring(1).strip();
				int tw = label.isEmpty() ? 0 : UiKit.width(UiKit.F.B, label) + 4, ix = x + (w - 10 - tw) / 2;
				UiKit.icon(g, icon, ix + 5, y + h / 2, 10, icon.equals("starfull") ? 0xFFFFC94A : c);
				if (tw > 0) UiKit.text(g, UiKit.F.B, label, ix + 14, y + h / 2f, c);
				return;
			}
			UiKit.str(g, getMessage(), w < 20 ? x + (w - UiKit.w(getMessage())) / 2 : x + 5, y + (h - 8) / 2, c, false);
		}
	}

	// ---- light / dark buttons (API kept from the earlier versions)

	public interface Press {
		void press(GlassButton button);
	}

	public static GlassBuilder glass(Component text, Press press) {
		return new GlassBuilder(text, press);
	}

	public static final class GlassBuilder {
		private final Component text;
		private final Press press;
		private int x, y, w = 150, h = 20;
		private boolean light;
		private Tip tooltip;

		GlassBuilder(Component text, Press press) {
			this.text = text;
			this.press = press;
		}

		public GlassBuilder bounds(int x, int y, int w, int h) {
			this.x = x; this.y = y; this.w = w; this.h = h;
			return this;
		}

		public GlassBuilder tooltip(Tip t) {
			this.tooltip = t;
			return this;
		}

		/** GOLD / ACCENT -> light primary button (like "Done"), otherwise dark button. */
		public GlassBuilder accent(int argb) {
			this.light = argb == GOLD || argb == ACCENT;
			return this;
		}

		public GlassBuilder light() {
			this.light = true;
			return this;
		}

		public GlassButton build() {
			GlassButton b = new GlassButton(x, y, w, h, text, light, null);
			b.press = press;
			if (tooltip != null) setTip(b, tooltip);
			return b;
		}
	}

	/** Light button (Done / Save / Settings) or dark translucent button. */
	public static class GlassButton extends FlatButton {
		private final boolean light;
		private Press press;
		/** Icy look: an option with a switch on the right instead of "Label: ON". */
		public java.util.function.BooleanSupplier switchState;
		public Component plainLabel;

		public GlassButton(int x, int y, int w, int h, Component text, boolean light, Runnable action) {
			super(x, y, w, h, text, action == null ? () -> { } : action);
			this.light = light;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			if (press != null) press.press(this);
			else super.onPress(input);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			boolean hover = isHoveredOrFocused() && active;
			float hv = anim("glass" + x + "," + y + "," + w, hover, 9f);
			if (Ice.on) {
				Ice.pill(g, x, y, x + w, y + h, hv, active, x * 31 + y);
				int tc = active ? 0xFFF4F8FF : 0xFF7A8296;
				if (switchState != null && plainLabel != null) {
					UiKit.str(g, plainLabel, x + 6, y + (h - 8) / 2, tc, true);
					Ice.toggle(g, x + w - 17, y + (h - 8) / 2, switchState.getAsBoolean(), x + "," + y);
				} else {
					UiKit.str(g, getMessage(), x + (w - UiKit.w(getMessage())) / 2, y + (h - 8) / 2, tc, true);
				}
				return;
			}
			int textColor;
			if (light && active) {
				UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.45f + 0.35f * hv));
				UiKit.round(g, x, y, w, h, 6, mix(UiKit.accent(), UiKit.accent2(), hv * 0.5f));
				UiKit.plate(g, x, y, w, h, 6, UiKit.SIDE, UiKit.alpha(UiKit.accent2(), 0.55f));
				UiKit.plate(g, x, y, w, h, 6, UiKit.RIM, 0x60FFFFFF);
				textColor = UiKit.onAccent();
			} else {
				UiKit.glass(g, x, y, w, h, 6, mix(0xB8262633, 0xF03A3A52, hv));
				textColor = active ? TEXT : 0xFF6A6478;
			}
			UiKit.str(g, getMessage(), x + (w - UiKit.w(getMessage())) / 2, y + (h - 8) / 2, textColor, false);
		}
	}

	/** Big light "Settings" button with the slider icon (top-right of the bar). */
	public static class SettingsButton extends FlatButton {
		public SettingsButton(int x, int y, int w, int h, Component text, Runnable action) {
			super(x, y, w, h, text, action);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			float hv = anim("settingsbtn", isHoveredOrFocused(), 9f);
			UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.45f + 0.35f * hv));
			UiKit.round(g, x, y, w, h, 7, mix(UiKit.accent(), UiKit.accent2(), hv * 0.5f));
			UiKit.plate(g, x, y, w, h, 7, UiKit.SIDE, UiKit.alpha(UiKit.accent2(), 0.55f));
			UiKit.plate(g, x, y, w, h, 7, UiKit.RIM, 0x60FFFFFF);
			UiKit.icon(g, "mods", x + 11, y + h / 2, 10, UiKit.onAccent());
			UiKit.str(g, getMessage(), x + 20, y + (h - 8) / 2, UiKit.onAccent(), false);
		}
	}

	private Ui() {
	}
}
