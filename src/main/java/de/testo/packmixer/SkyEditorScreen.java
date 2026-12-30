package de.testo.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The sky editor of your own packs: clouds, wind, sun or moon, planet, lightning and the three colours of the sky,
 * for day and night. The panel is on the left; the real sky of the world stays visible next to it and changes at
 * once (LiveSky.preview), the view is turned to the sun or the moon while the editor is open.
 */
public class SkyEditorScreen extends Screen {
	/** Mouse button for "left" on this Minecraft version. */
	private static final int LEFT = 0;

	/** One number of a sky. kind 0 = slider, 1 = whole number with names, 2 = on / off. invert: more to the right = smaller number. */
	private record Knob(String key, int index, float min, float max, int kind, boolean invert) {
	}

	private static final float PI = (float) Math.PI;
	private static final Knob[] LEFT_KNOBS = {
			new Knob("clouds", 3, 0.40f, 0.62f, 0, true), new Knob("size", 1, 0.6f, 2.3f, 0, true),
			new Knob("stretch", 2, 0.9f, 3.2f, 0, false), new Knob("thick", 4, 0.4f, 1.3f, 0, false),
			new Knob("wind", 5, -2.2f, 2.2f, 0, false), new Knob("sun_dir", 6, -PI, PI, 0, false),
			new Knob("sun_height", 7, 0.08f, 0.8f, 0, false), new Knob("sun_size", 8, 0f, 0.16f, 0, false)};
	private static final Knob[] RIGHT_KNOBS = {
			new Knob("planet", 9, 0, 6, 1, false), new Knob("planet_dir", 10, -PI, PI, 0, false),
			new Knob("planet_height", 11, 0f, 0.65f, 0, false), new Knob("planet_size", 12, 0f, 0.7f, 0, false),
			new Knob("surface", 13, 0, 3, 1, false), new Knob("lightning", 14, 0, 1, 2, false),
			new Knob("phase", 15, -2.1f, 2.1f, 0, false)};

	private final Screen parent;
	private final CustomPacks.Pack pack;
	private final Runnable changed;
	private final float[] dayStart, nightStart;
	private final int[] skyStart;
	private boolean night;
	private int colorIndex = 1; // which sky colour the picker changes: 0 deep, 1 main, 2 light
	private float hue, sat, val;
	private Knob dragging;
	private boolean draggingColor;
	private boolean turned;
	private float oldYaw, oldPitch;
	private int x0, y0, x1, y1, rowH = 18, colW, leftX, rightX, rowsY, colorsY, svX, svY, svS, hueY;

	public SkyEditorScreen(Screen parent, CustomPacks.Pack pack, Runnable changed) {
		super(Component.translatable("packmixer.skyedit"));
		this.parent = parent;
		this.pack = pack;
		this.changed = changed;
		dayStart = pack.day.clone();
		nightStart = pack.night.clone();
		skyStart = pack.sky.clone();
		pickFromColor();
	}

	private float[] values() {
		return night ? pack.night : pack.day;
	}

	private void showPreview() {
		// the arrays of the pack itself: every change is drawn in the next frame
		LiveSky.preview = new LiveSky.Spec(-1, pack.name, pack.sky, pack.night, pack.day);
		LiveSky.previewDay = night ? 0f : 1f;
	}

	/** Turns the view to the sun (day) or the moon (night). */
	private void aim() {
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.player == null) return;
		if (!turned) {
			oldYaw = mc.player.getYRot();
			oldPitch = mc.player.getXRot();
			turned = true;
		}
		float[] v = values();
		// the sun or moon in the middle of the part of the screen that the panel leaves free
		double half = this.width / 2.0, free = (x1 + this.width) / 2.0;
		double tanH = Math.tan(Math.toRadians(mc.options.fov().get() / 2.0)) * mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
		float shift = this.width > 0 && x1 > 0 ? (float) Math.toDegrees(Math.atan((free - half) / half * tanH)) : 0f;
		mc.player.setYRot((float) Math.toDegrees(v[6]) - shift);
		mc.player.setXRot(-Math.max(5f, (float) Math.toDegrees(v[7]) - 14f));
	}

	private void pickFromColor() {
		int c = pack.sky[colorIndex];
		float[] hsb = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
		hue = hsb[0];
		sat = hsb[1];
		val = hsb[2];
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		showPreview();
		x0 = 6;
		y0 = 6;
		colW = 118;
		x1 = x0 + 16 + 2 * colW + 10;
		y1 = this.height - 6;
		leftX = x0 + 8;
		rightX = leftX + colW + 10;
		rowsY = y0 + 44;
		rowH = Math.max(15, Math.min(18, (y1 - rowsY - 104) / LEFT_KNOBS.length));
		colorsY = rowsY + LEFT_KNOBS.length * rowH + 6;
		svX = leftX + 3 * 34 + 8;
		svY = colorsY + 10;
		svS = Math.max(24, Math.min(64, y1 - 30 - svY - 12));
		hueY = svY + svS + 3;
		// day / night
		addRenderableWidget(new Ui.TextButton(leftX, y0 + 24, 56, 14, Component.translatable("packmixer.skyedit.day"), !night, Ui.TEXT, () -> tab(false)));
		addRenderableWidget(new Ui.TextButton(leftX + 58, y0 + 24, 56, 14, Component.translatable("packmixer.skyedit.night"), night, Ui.TEXT, () -> tab(true)));
		// the three colours of the sky
		for (int i = 0; i < 3; i++) {
			final int k = i;
			addRenderableWidget(new Ui.TextButton(leftX + i * 34, colorsY + 10 + 22, 32, 12,
					Component.translatable("packmixer.skyedit.c." + (i == 0 ? "deep" : i == 1 ? "main" : "light")), colorIndex == i, Ui.TEXT, () -> {
				colorIndex = k;
				pickFromColor();
				rebuildWidgets();
			}));
		}
		int by = y1 - 22, bw = (x1 - x0 - 16 - 8) / 3;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.skyedit.random"), b -> {
			values()[0] = 1 + new java.util.Random().nextInt(250) + new java.util.Random().nextFloat();
			edited();
		}).bounds(leftX, by, bw, 14).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.skyedit.reset"), b -> {
			System.arraycopy(dayStart, 0, pack.day, 0, 16);
			System.arraycopy(nightStart, 0, pack.night, 0, 16);
			System.arraycopy(skyStart, 0, pack.sky, 0, 3);
			pickFromColor();
			aim();
			edited();
		}).bounds(leftX + bw + 4, by, bw, 14).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.skyedit.done"), b -> onClose()).bounds(leftX + 2 * (bw + 4), by, bw, 14).light().build());
		aim();
	}

	private void tab(boolean n) {
		if (night == n) return;
		night = n;
		showPreview();
		aim();
		rebuildWidgets();
	}

	private void edited() {
		if (changed != null) changed.run();
	}

	// ------------------------------------------------------------------ input

	private float fraction(Knob k, float v) {
		float f = (v - k.min()) / (k.max() - k.min());
		f = Math.max(0, Math.min(1, f));
		return k.invert() ? 1 - f : f;
	}

	private float valueAt(Knob k, double f) {
		f = Math.max(0, Math.min(1, f));
		if (k.invert()) f = 1 - f;
		float v = (float) (k.min() + f * (k.max() - k.min()));
		return k.kind() == 0 ? v : Math.round(v);
	}

	/** Where the bar of a knob is: x, y, width. Night only knobs are left out by day. */
	private int[] bar(Knob k) {
		for (int i = 0; i < LEFT_KNOBS.length; i++) if (LEFT_KNOBS[i] == k) return new int[]{leftX, rowsY + i * rowH + 9, colW};
		int row = 0;
		for (Knob r : RIGHT_KNOBS) {
			if (r.key().equals("phase") && !night) continue;
			if (r == k) return new int[]{rightX, rowsY + row * rowH + 9, colW};
			row++;
		}
		return null;
	}

	private Knob knobAt(double mx, double my) {
		for (Knob[] list : new Knob[][]{LEFT_KNOBS, RIGHT_KNOBS})
			for (Knob k : list) {
				int[] b = bar(k);
				if (b != null && mx >= b[0] - 2 && mx < b[0] + b[2] + 2 && my >= b[1] - 9 && my < b[1] + 6) return k;
			}
		return null;
	}

	private void set(Knob k, double mx) {
		int[] b = bar(k);
		if (b == null) return;
		float[] v = values();
		if (k.kind() == 2) v[k.index()] = v[k.index()] > 0.5f ? 0f : 1f; // on / off: a click switches
		else v[k.index()] = valueAt(k, (mx - b[0]) / (double) b[2]);
		if (k.key().startsWith("sun_")) aim();
		edited();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == LEFT) {
			Knob k = knobAt(event.x(), event.y());
			if (k != null) {
				dragging = k.kind() == 2 ? null : k;
				set(k, event.x());
				return true;
			}
			if (pickColor(event.x(), event.y())) {
				draggingColor = true;
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (event.button() == LEFT && dragging != null) {
			set(dragging, event.x());
			return true;
		}
		if (event.button() == LEFT && draggingColor && pickColor(event.x(), event.y())) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = null;
		draggingColor = false;
		return super.mouseReleased(event);
	}

	private boolean pickColor(double mx, double my) {
		boolean inSquare = mx >= svX && mx < svX + svS && my >= svY && my < svY + svS, inHue = mx >= svX && mx < svX + svS && my >= hueY && my < hueY + 7;
		if (!inSquare && !inHue && !draggingColor) return false;
		if (inSquare || draggingColor && my < hueY) {
			sat = (float) Math.max(0, Math.min(1, (mx - svX) / (svS - 1)));
			val = 1f - (float) Math.max(0, Math.min(1, (my - svY) / (svS - 1)));
		} else hue = (float) Math.max(0, Math.min(0.999, (mx - svX) / (svS - 1)));
		pack.sky[colorIndex] = java.awt.Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF;
		edited();
		return true;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// the world (and its sky) stays to be seen: no blur, no darkening; outside of a world the usual background
		if (this.minecraft.level == null) super.extractBackground(g, mouseX, mouseY, delta);
	}

	private String valueText(Knob k, float v) {
		return switch (k.kind()) {
			case 1 -> Component.translatable("packmixer.skyedit." + k.key() + "." + Math.round(v)).getString();
			case 2 -> Component.translatable(v > 0.5f ? "packmixer.skyedit.on" : "packmixer.skyedit.off").getString();
			default -> k.key().endsWith("_dir") || k.key().endsWith("_height")
					? Math.round(Math.toDegrees(v)) + "°" : Math.round(fraction(k, v) * 100) + " %";
		};
	}

	private String label(Knob k) {
		String key = k.key();
		if (night && key.startsWith("sun_")) key = "moon_" + key.substring(4);
		return Component.translatable("packmixer.skyedit.k." + key).getString();
	}

	private void drawKnob(GuiGraphicsExtractor g, Knob k, int mouseX, int mouseY) {
		int[] b = bar(k);
		if (b == null) return;
		float v = values()[k.index()];
		boolean hover = k == dragging || knobAt(mouseX, mouseY) == k;
		Ui.small(g, label(k), b[0], b[1] - 9, hover ? 0xFFFFFFFF : 0xFFC9D4E6);
		String vt = valueText(k, v);
		Ui.small(g, vt, b[0] + b[2] - UiKit.w(vt), b[1] - 9, Ui.FAINT);
		if (k.kind() == 2) { // on / off as a little switch
			boolean on = v > 0.5f;
			g.fill(b[0], b[1], b[0] + 18, b[1] + 5, on ? 0xFF8FF0B0 : 0xFF3A3846);
			g.fill(on ? b[0] + 12 : b[0], b[1] - 1, on ? b[0] + 18 : b[0] + 6, b[1] + 6, 0xFFFFFFFF);
			return;
		}
		float f = k.kind() == 1 ? (v - k.min()) / (k.max() - k.min()) : fraction(k, v);
		g.fill(b[0], b[1] + 1, b[0] + b[2], b[1] + 4, 0x50FFFFFF);
		g.fill(b[0], b[1] + 1, b[0] + Math.round(f * b[2]), b[1] + 4, 0xFFB48CFF);
		int hx = b[0] + Math.round(f * b[2]);
		g.fill(hx - 2, b[1] - 1, hx + 2, b[1] + 6, hover ? 0xFFFFFFFF : 0xFFE6E0F5);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ice.on = true;
		try {
			Ice.window(g, x0, y0, x1, y1);
			Component title = Component.translatable("packmixer.skyedit");
			UiKit.str(g, title, x0 + 12, y0 + 9, 0xFFFFFFFF, true);
			Ui.small(g, pack.name, x0 + 18 + UiKit.w(title), y0 + 10, 0xFFC9D4E6);
			for (Knob k : LEFT_KNOBS) drawKnob(g, k, mouseX, mouseY);
			for (Knob k : RIGHT_KNOBS) drawKnob(g, k, mouseX, mouseY);
			// colours: the three swatches, the square and the rainbow bar of the chosen one
			Ui.small(g, Component.translatable("packmixer.skyedit.colors").getString(), leftX, colorsY, Ui.FAINT);
			for (int i = 0; i < 3; i++) {
				int sx = leftX + i * 34, sy = colorsY + 10;
				g.fill(sx, sy, sx + 32, sy + 18, 0xFF000000 | pack.sky[i]);
				int fc = colorIndex == i ? 0xFFFFFFFF : 0x40FFFFFF;
				g.fill(sx - 1, sy - 1, sx + 33, sy, fc);
				g.fill(sx - 1, sy + 18, sx + 33, sy + 19, fc);
			}
			int steps = Math.max(2, svS / 3);
			for (int i = 0; i < steps; i++) {
				int xA = svX + i * svS / steps, xB = svX + (i + 1) * svS / steps;
				g.fillGradient(xA, svY, xB, svY + svS, 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, i / (float) (steps - 1), 1f) & 0xFFFFFF), 0xFF000000);
			}
			int px = svX + Math.round(sat * (svS - 1)), py = svY + Math.round((1 - val) * (svS - 1));
			g.fill(px - 2, py - 2, px + 3, py - 1, 0xFFFFFFFF);
			g.fill(px - 2, py + 2, px + 3, py + 3, 0xFFFFFFFF);
			for (int i = 0; i < svS; i += 2)
				g.fill(svX + i, hueY, svX + i + 2, hueY + 7, 0xFF000000 | (java.awt.Color.HSBtoRGB(i / (float) svS, 1f, 1f) & 0xFFFFFF));
			int hx = svX + Math.round(hue * (svS - 1));
			g.fill(hx - 1, hueY - 2, hx + 2, hueY + 9, 0xFFFFFFFF);
			String hint = this.minecraft.level == null ? Component.translatable("packmixer.skyedit.noworld").getString()
					: !PackMixerConfig.settings().liveSky ? Component.translatable("packmixer.skyedit.liveoff").getString() : null;
			if (hint != null) Ui.smallWrapped(g, hint, svX + svS + 6, svY, x1 - 8 - (svX + svS + 6), 4, 0xFFFFD25A);
			super.extractRenderState(g, mouseX, mouseY, delta);
		} finally {
			Ice.on = false;
		}
	}

	// ------------------------------------------------------------------ closing

	private void restore() {
		LiveSky.preview = null;
		LiveSky.previewDay = -1;
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (turned && mc.player != null) {
			mc.player.setYRot(oldYaw);
			mc.player.setXRot(oldPitch);
		}
		turned = false;
	}

	@Override
	public void removed() {
		restore();
	}

	@Override
	public void onClose() {
		restore();
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ autotest

	void testSet(String key, float fractionOrValue) {
		for (Knob[] list : new Knob[][]{LEFT_KNOBS, RIGHT_KNOBS})
			for (Knob k : list)
				if (k.key().equals(key)) {
					values()[k.index()] = k.kind() == 0 ? valueAt(k, fractionOrValue) : fractionOrValue;
					if (key.startsWith("sun_")) aim();
					edited();
				}
	}

	void testColor(int index, int rgb) {
		pack.sky[index] = rgb & 0xFFFFFF;
		colorIndex = index;
		pickFromColor();
		edited();
	}

	void testNight(boolean n) {
		tab(n);
	}
}
