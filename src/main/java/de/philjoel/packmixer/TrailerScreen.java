package de.philjoel.packmixer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/**
 * The trailer of an update, shown once when the game starts with a new version (then the changelog).
 * Everything is drawn live by the game, so it runs at your screen's resolution and frame rate (1080p, 60 fps and
 * more), with nothing extra to download. Skip with Esc or the button.
 */
public final class TrailerScreen extends Screen {
	/** Scene starts in seconds; the last value is the end. */
	private static final float[] AT = {0f, 2.6f, 5.4f, 9.2f, 15.8f, 18.6f, 21.4f, 24.2f};
	static final float LENGTH = AT[AT.length - 1];
	/** Tests: draw this moment instead of the clock. */
	static float testTime = -1;
	/** Tests: the frame number that should be drawn now, and the one that was drawn last. */
	static int wantFrame = -1, renderedFrame = -2;

	private final Screen next;
	private final String version;
	private long start = -1;
	private final Ui.Icon[] icons = {new Ui.Icon(Items.NETHER_STAR), new Ui.Icon(Items.TOTEM_OF_UNDYING), new Ui.Icon(Items.DIAMOND),
			new Ui.Icon(Items.TRIPWIRE_HOOK), new Ui.Icon(Items.SHIELD), new Ui.Icon(Items.DIAMOND_PICKAXE)};
	private static final String[] CARDS = {"hit_effects", "totem_pop", "dropped_loot", "drop_protection", "low_shield", "durability"};
	private final PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();

	TrailerScreen(Screen next, String version) {
		super(Component.literal("Testo Styles"));
		this.next = next;
		this.version = version;
	}

	@Override
	protected void init() {
		for (Ui.Icon i : icons) i.preload();
		int w = this.font.width(tr("packmixer.trailer.skip")) + 22;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.trailer.skip"), b -> onClose())
				.bounds(this.width - w - 10, this.height - 24, w, 15).build());
	}

	private static String tr(String key) {
		return Component.translatable(key).getString();
	}

	private float time() {
		if (testTime >= 0) return testTime;
		long now = System.nanoTime();
		if (start < 0) start = now;
		return (now - start) / 1e9f;
	}

	private static float clamp(float v) {
		return Math.max(0, Math.min(1, v));
	}

	private static float ease(float p) {
		p = clamp(p);
		return 1 - (1 - p) * (1 - p) * (1 - p);
	}

	/** 0..1 how far into scene i we are (can be below 0 / above 1). */
	private static float in(float t, int i) {
		return (t - AT[i]) / (AT[i + 1] - AT[i]);
	}

	/** Fade of a scene: in over the first 0.35 s, out over the last 0.35 s. */
	private static float fade(float t, int i) {
		float a = (t - AT[i]) / 0.35f, b = (AT[i + 1] - t) / 0.35f;
		return clamp(Math.min(a, b));
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		float t = time();
		if (t >= LENGTH && testTime < 0) {
			onClose();
			return;
		}
		int W = this.width, H = this.height;
		background(g, t, W, H);
		int scene = 0;
		while (scene < AT.length - 2 && t >= AT[scene + 1]) scene++;
		float f = fade(t, scene), p = in(t, scene);
		switch (scene) {
			case 0 -> sceneIntro(g, p, f, W, H);
			case 1 -> sceneLogo(g, t, p, f, W, H);
			case 2 -> sceneMods(g, t, p, f, W, H);
			case 3 -> sceneEffects(g, t, p, f, W, H);
			case 4 -> sceneLoot(g, t, p, f, W, H);
			case 5 -> sceneSky(g, t, p, f, W, H);
			default -> sceneOutro(g, t, p, f, W, H);
		}
		// progress line at the bottom
		g.fill(0, H - 2, (int) (W * clamp(t / LENGTH)), H, 0x90A9D2F2);
		if (wantFrame < 0) super.render(g, mouseX, mouseY, delta); // no skip button in the recorded video
		renderedFrame = wantFrame;
	}

	// ------------------------------------------------------------------ pieces

	/** Dark night with a soft purple light that moves, and snow falling. */
	private void background(GuiGraphics g, float t, int W, int H) {
		g.fillGradient(0, 0, W, H, 0xFF0B0816, 0xFF1B1030);
		float lx = W * (0.5f + 0.25f * (float) Math.sin(t * 0.35)), ly = H * 0.45f;
		for (int i = 6; i >= 1; i--) {
			float r = Math.max(W, H) * 0.09f * i;
			g.fill((int) (lx - r), (int) (ly - r * 0.6f), (int) (lx + r), (int) (ly + r * 0.6f), (0x0A - i) << 24 | 0x7A4CC0);
		}
		for (int i = 0; i < 70; i++) { // snow
			float sp = 14 + (i * 37 % 23);
			float x = ((i * 97.3f) % W + (float) Math.sin(t * 0.8 + i) * 8) % W;
			float y = ((i * 53.1f) + t * sp) % (H + 10) - 5;
			int a = 0x50 + (i * 13 % 0x80);
			int s = i % 5 == 0 ? 2 : 1;
			g.fill((int) x, (int) y, (int) x + s, (int) y + s, a << 24 | 0xF4F8FF);
		}
		// vignette
		for (int i = 0; i < 24; i++) {
			int a = (24 - i) * 3;
			g.fill(0, i, W, i + 1, a << 24);
			g.fill(0, H - 1 - i, W, H - i, a << 24);
		}
	}

	private void bigText(GuiGraphics g, String text, float cx, float y, float scale, int color, float alpha, boolean brand) {
		if (alpha <= 0.02f) return;
		int a = (int) (alpha * 255);
		g.pose().pushMatrix();
		g.pose().translate(cx - this.font.width(text) * scale / 2f, y);
		g.pose().scale(scale, scale);
		if (brand) {
			String first = "Testo", rest = text.substring(Math.min(text.length(), 5));
			if (alpha > 0.6f) Ui.gradientText(g, first, 0, 0);
			else g.drawString(this.font, first, 0, 0, a << 24 | 0xFF9BEA, true);
			g.drawString(this.font, rest, this.font.width(first), 0, a << 24 | (color & 0xFFFFFF), true);
		} else {
			g.drawString(this.font, text, 0, 0, a << 24 | (color & 0xFFFFFF), true);
		}
		g.pose().popMatrix();
	}

	/** Scene title at the top with a line that grows under it. */
	private void title(GuiGraphics g, String text, float p, float f, int W, int H) {
		float e = ease(p * 4);
		bigText(g, text, W / 2f, H * 0.09f - (1 - e) * 10, 2f, 0xFFFFFF, f, false);
		int half = (int) (this.font.width(text) * e);
		g.fill(W / 2 - half, (int) (H * 0.09f) + 21, W / 2 + half, (int) (H * 0.09f) + 22, (int) (f * 0xC0) << 24 | 0xA9D2F2);
	}

	private void sceneIntro(GuiGraphics g, float p, float f, int W, int H) {
		String s = tr("packmixer.trailer.intro");
		int shown = Math.min(s.length(), (int) (s.length() * clamp(p * 1.8f)));
		bigText(g, s.substring(0, shown), W / 2f, H / 2f - 12, 3f, 0xFFFFFF, f, false);
	}

	private void sceneLogo(GuiGraphics g, float t, float p, float f, int W, int H) {
		float e = ease(p * 2.2f);
		float sc = 3.2f + 1.6f * e;
		float pulse = 1 + 0.03f * (float) Math.sin(t * 6);
		float y = H / 2f - 30;
		// glow behind the logo
		for (int i = 5; i >= 1; i--) {
			int r = (int) (W * 0.05f * i * e);
			g.fill(W / 2 - r, (int) y - r / 4, W / 2 + r, (int) y + 40 + r / 4, (int) (f * (0x10 - i * 2)) << 24 | 0xC77DFF);
		}
		bigText(g, "Testo Styles", W / 2f, y, sc * pulse, 0xFFFFFF, f, true);
		float e2 = ease((p - 0.35f) * 3);
		bigText(g, Component.translatable("packmixer.trailer.update", version).getString(), W / 2f, y + 9 * sc + 14 - (1 - e2) * 8, 1.6f, 0xC9D4E6, f * e2, false);
		Ice.icicles(g, (int) (W / 2f - W * 0.3f * e), (int) (W / 2f + W * 0.3f * e), (int) (y - 26), 12, 7, f);
	}

	private void sceneMods(GuiGraphics g, float t, float p, float f, int W, int H) {
		title(g, tr("packmixer.trailer.mods"), p, f, W, H);
		float e = ease(p * 3);
		int pw = (int) Math.min(W * 0.62f, 520), ph = (int) Math.min(H * 0.6f, 250);
		int x0 = W / 2 - pw / 2, y0 = (int) (H * 0.24f + (1 - e) * 20);
		if (f < 0.05f) return;
		Ice.window(g, x0, y0, x0 + pw, y0 + ph);
		bigText(g, "Testo Mods", W / 2f, y0 + 10, 2f, 0xFFFFFF, f, true);
		int cols = 3, gap = 8, cw = (pw - 24 - gap * 2) / cols, ch = (ph - 44 - gap) / 2;
		for (int i = 0; i < CARDS.length; i++) {
			float ci = ease((p - 0.12f - i * 0.07f) * 5); // cards pop in one after the other
			if (ci <= 0) continue;
			int r = i / cols, c = i % cols;
			int cx = x0 + 12 + c * (cw + gap), cy = y0 + 36 + r * (ch + gap) + (int) ((1 - ci) * 14);
			boolean hot = i == (int) (t * 1.6f) % CARDS.length;
			Ice.card(g, cx, cy, cx + cw, cy + ch, hot ? 1 : 0, i * 31 + 3);
			int icon = Math.max(12, Math.min(30, ch - 30));
			Ui.item(g, icons[i], cx + cw / 2 - icon / 2, cy + 8, icon);
			String name = tr("packmixer.feature." + CARDS[i]);
			if (this.font.width(name) > cw - 6) name = this.font.plainSubstrByWidth(name, cw - 12) + "...";
			g.drawString(this.font, name, cx + cw / 2 - this.font.width(name) / 2, cy + ch - 14, (int) (ci * 255) << 24 | 0xFFFFFF, true);
		}
	}

	private void sceneEffects(GuiGraphics g, float t, float p, float f, int W, int H) {
		title(g, tr("packmixer.trailer.effects"), p, f, W, H);
		String[] types = {"SHOCKWAVE", "PORTAL", "LIGHTNING", "SHATTER", "GALAXY", "SUPERNOVA"};
		int k = Math.min(types.length - 1, (int) (p * types.length));
		fx.type = types[k];
		fx.rainbow = k == types.length - 1;
		fx.color = new int[]{0xB48CFF, 0xFF6FD8, 0x6FE3F2, 0x8FE3FF, 0xC77DFF, 0xFFD86B}[k];
		int bw = (int) Math.min(W * 0.55f, 440), bh = (int) Math.min(H * 0.6f, 250);
		int x = W / 2 - bw / 2, y = (int) (H * 0.24f);
		if (f < 0.05f) return;
		Ice.card(g, x - 3, y - 3, x + bw + 3, y + bh + 3, 0.6f, 9);
		float local = (p * types.length - k) * 1.25f; // each shape plays once
		g.enableScissor(x, y, x + bw, y + bh);
		SettingsPreviews.effect(g, x, y, bw, bh, fx, local * 1.1f);
		g.disableScissor();
		String name = tr("packmixer.fx.type." + types[k].toLowerCase(java.util.Locale.ROOT));
		bigText(g, name, W / 2f, y + bh + 10, 1.5f, 0xFFFFFF, f, false);
	}

	private void sceneLoot(GuiGraphics g, float t, float p, float f, int W, int H) {
		title(g, tr("packmixer.trailer.loot"), p, f, W, H);
		if (f < 0.05f) return;
		int bw = (int) Math.min(W * 0.36f, 300), bh = (int) Math.min(H * 0.52f, 210);
		int gap = 16, x = W / 2 - bw - gap / 2, y = (int) (H * 0.26f);
		float e = ease(p * 3);
		int dy = (int) ((1 - e) * 16);
		Ice.card(g, x - 3, y - 3 + dy, x + bw + 3, y + bh + 3 + dy, 0.3f, 4);
		g.enableScissor(x, y + dy, x + bw, y + bh + dy);
		SettingsPreviews.loot(g, x, y + dy, bw, bh, p < 0.5f ? "FACE" : "FLAT", 1.3f, t);
		g.disableScissor();
		int x2 = W / 2 + gap / 2;
		Ice.card(g, x2 - 3, y - 3 - dy, x2 + bw + 3, y + bh + 3 - dy, 0.3f, 6);
		g.enableScissor(x2, y - dy, x2 + bw, y + bh - dy);
		SettingsPreviews.totem(g, x2, y - dy, bw, bh, 1.4f, (t - AT[4]) * 1.2f);
		g.disableScissor();
		bigText(g, tr("packmixer.feature.dropped_loot"), x + bw / 2f, y + bh + 10, 1.3f, 0xFFFFFF, f, false);
		bigText(g, tr("packmixer.feature.totem_pop"), x2 + bw / 2f, y + bh + 10, 1.3f, 0xFFFFFF, f, false);
	}

	/** A sky that runs from sunset into a starry night. */
	private void sceneSky(GuiGraphics g, float t, float p, float f, int W, int H) {
		int x0 = (int) (W * 0.12f), x1 = W - x0, y0 = (int) (H * 0.2f), y1 = (int) (H * 0.82f);
		if (f < 0.05f) return;
		float night = ease(p * 1.3f);
		int top = Ui.mix(0xFF4A2A86, 0xFF07051A, night), mid = Ui.mix(0xFFE07AA8, 0xFF1B1150, night), low = Ui.mix(0xFFFF9A4A, 0xFF3B2A6A, night);
		int hy = y0 + (y1 - y0) * 3 / 4;
		g.fillGradient(x0, y0, x1, (y0 + hy) / 2, top, mid);
		g.fillGradient(x0, (y0 + hy) / 2, x1, hy, mid, low);
		// sun going down
		float sx = x0 + (x1 - x0) * 0.68f, sy = hy - 10 + night * 40;
		for (int i = 6; i >= 1; i--) {
			int r = 6 * i;
			int a = (int) ((1 - night) * (0x30 - i * 4));
			if (a > 0) g.fill((int) sx - r, (int) sy - r / 2, (int) sx + r, (int) sy + r / 2, a << 24 | 0xFFD08A);
		}
		// stars and milky way coming out
		for (int i = 0; i < 160; i++) {
			int px = x0 + (i * 7919 % (x1 - x0)), py = y0 + (i * 104729 % (hy - y0));
			int a = (int) (night * (0x60 + (i * 37 % 0x9F)) * (0.7f + 0.3f * (float) Math.sin(t * 3 + i)));
			g.fill(px, py, px + (i % 9 == 0 ? 2 : 1), py + (i % 9 == 0 ? 2 : 1), Math.max(0, Math.min(255, a)) << 24 | 0xFFFFFF);
		}
		// mountains
		for (int x = x0; x < x1; x++) {
			double m = Math.sin(x * 0.021) * 10 + Math.sin(x * 0.057 + 1) * 6 + Math.sin(x * 0.11) * 3;
			g.fill(x, (int) (hy - 14 - m), x + 1, y1, Ui.mix(0xFF2A1636, 0xFF07040C, night));
		}
		Ice.frame(g, x0 - 2, y0 - 2, x1 + 2, y1 + 2, Ice.FRAME, 2);
		Ice.icicles(g, x0, x1, y0, 10, 5, 0.9f);
		title(g, tr("packmixer.trailer.sky"), p, f, W, H);
		// darken while fading
		if (f < 1) g.fill(x0, y0, x1, y1, (int) ((1 - f) * 255) << 24 | 0x0B0816);
	}

	private void sceneOutro(GuiGraphics g, float t, float p, float f, int W, int H) {
		float e = ease(p * 2.5f);
		bigText(g, "Testo Styles", W / 2f, H / 2f - 40, 4f + 0.4f * e, 0xFFFFFF, f, true);
		bigText(g, PackMixerClient.CREDIT, W / 2f, H / 2f + 4, 1.6f, 0xE8EEF8, f * e, false);
		bigText(g, tr("packmixer.trailer.outro"), W / 2f, H / 2f + 28, 1.3f, 0xC9D4E6, f * ease((p - 0.3f) * 3), false);
		Ice.icicles(g, W / 2 - (int) (W * 0.28f * e), W / 2 + (int) (W * 0.28f * e), (int) (H / 2f - 66), 12, 9, f);
	}

	@Override
	public void onClose() {
		testTime = -1;
		wantFrame = -1;
		this.minecraft.setScreen(next);
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}
}
