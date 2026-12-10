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
	/** Scene starts in seconds (the last value is the end), what each scene shows, and its text. */
	private final float[] AT;
	private final String[] kind, text;
	final float LENGTH;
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
		this(next, version, null);
	}

	/** @param since the version you played last (everything newer is shown), or null for only this version */
	TrailerScreen(Screen next, String version, String since) {
		super(Component.literal("Testo Styles"));
		this.next = next;
		this.version = version;
		// Always what is NEW: one scene per changelog line of the versions since your last start, newest first.
		java.util.List<String> news = news(version, since);
		int n = news.size();
		AT = new float[n + 4];
		kind = new String[n + 3];
		text = new String[n + 3];
		float t = 0;
		AT[0] = t; kind[0] = "intro"; t += 2.6f;
		AT[1] = t; kind[1] = "logo"; t += 2.8f;
		for (int i = 0; i < n; i++) {
			AT[2 + i] = t;
			text[2 + i] = news.get(i);
			kind[2 + i] = kindFor(news.get(i));
			t += kind[2 + i].equals("effects") ? 4.8f : 3.6f;
		}
		AT[n + 2] = t; kind[n + 2] = "outro"; t += 2.8f;
		AT[n + 3] = t;
		LENGTH = t;
	}

	/** The changelog lines ("• ...") of this version and of all versions after {@code since}, newest first, at most 6. */
	static java.util.List<String> news(String version, String since) {
		java.util.List<String> out = new java.util.ArrayList<>();
		int[] top = parse(version), from = since == null ? top : parse(since);
		java.util.List<int[]> versions = new java.util.ArrayList<>();
		for (int minor = 40; minor >= 0; minor--)
			for (int patch = 9; patch >= 0; patch--) {
				int[] v = {1, minor, patch};
				if (cmp(v, top) > 0) continue;
				if (since == null ? cmp(v, top) != 0 : cmp(v, from) <= 0) continue;
				if (net.minecraft.client.resources.language.I18n.exists("packmixer.changelog." + v[0] + "." + v[1] + "." + v[2])) versions.add(v);
			}
		for (int[] v : versions) {
			String all = Component.translatable("packmixer.changelog." + v[0] + "." + v[1] + "." + v[2]).getString();
			for (String line : all.split("\n")) {
				line = line.trim();
				if (line.startsWith("•") && out.size() < 6) out.add(line.substring(1).trim());
			}
		}
		return out;
	}

	private static int[] parse(String v) {
		int[] r = {0, 0, 0};
		if (v == null) return r;
		String[] parts = v.split("[^0-9]+");
		for (int i = 0, j = 0; i < parts.length && j < 3; i++) if (!parts[i].isEmpty()) r[j++] = Integer.parseInt(parts[i]);
		return r;
	}

	private static int cmp(int[] a, int[] b) {
		for (int i = 0; i < 3; i++) if (a[i] != b[i]) return Integer.compare(a[i], b[i]);
		return 0;
	}

	/** Which picture fits a changelog line (German and English words). */
	static String kindFor(String line) {
		String l = line.toLowerCase(java.util.Locale.ROOT);
		if (l.contains("cosmetic")) return "cosmetics";
		if (l.contains("mace")) return "mace";
		if (l.contains("drop") || l.contains("schloss") || l.contains("lock") || l.contains("werfen") || l.contains("thrown")) return "lock";
		if (l.contains("himmel") || l.contains("sky") || l.contains("skies")) return "sky";
		if (l.contains("totem")) return "loot";
		if ((l.contains("item") && (l.contains("boden") || l.contains("dropped") || l.contains("größer") || l.contains("bigger"))) || l.contains("gedroppt"))
			return "loot";
		if (l.contains("effekt") || l.contains("effect") || l.contains("kill") || l.contains("farb") || l.contains("colour") || l.contains("color"))
			return "effects";
		if (l.contains("menü") || l.contains("menu") || l.contains("mods")) return "mods";
		return "generic";
	}

	@Override
	protected void init() {
		for (Ui.Icon i : icons) i.preload();
		for (Ui.Icon i : bar) i.preload();
		mace.preload();
		star.preload();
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
	private float in(float t, int i) {
		return (t - AT[i]) / (AT[i + 1] - AT[i]);
	}

	/** Fade of a scene: in over the first 0.35 s, out over the last 0.35 s. */
	private float fade(float t, int i) {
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
		heading = text[scene];
		sceneStart = AT[scene];
		switch (kind[scene]) {
			case "intro" -> sceneIntro(g, p, f, W, H);
			case "logo" -> sceneLogo(g, t, p, f, W, H);
			case "mods" -> sceneMods(g, t, p, f, W, H);
			case "effects" -> sceneEffects(g, t, p, f, W, H);
			case "loot" -> sceneLoot(g, t, p, f, W, H);
			case "sky" -> sceneSky(g, t, p, f, W, H);
			case "mace" -> sceneMace(g, t, p, f, W, H);
			case "lock" -> sceneLock(g, t, p, f, W, H);
			case "generic" -> sceneGeneric(g, t, p, f, W, H);
			case "cosmetics" -> sceneCosmetics(g, t, p, f, W, H, scene);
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

	/** The changelog line of this scene, and when the scene started. */
	private String heading = "";
	private float sceneStart;

	/** Scene title at the top (the new feature, up to 2 lines) with a line that grows under it. */
	private void title(GuiGraphics g, String text, float p, float f, int W, int H) {
		if (text == null) text = "";
		float e = ease(p * 4);
		float scale = 1.6f;
		java.util.List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(Component.literal(text), (int) (W * 0.86f / scale));
		if (lines.size() > 2) {
			scale = 1.2f;
			lines = this.font.split(Component.literal(text), (int) (W * 0.9f / scale));
		}
		float y = H * 0.05f - (1 - e) * 10;
		int widest = 0;
		for (int i = 0; i < Math.min(3, lines.size()); i++) {
			var line = lines.get(i);
			int lw = this.font.width(line);
			widest = Math.max(widest, lw);
			g.pose().pushMatrix();
			g.pose().translate(W / 2f - lw * scale / 2f, y + i * 10 * scale);
			g.pose().scale(scale, scale);
			g.drawString(this.font, line, 0, 0, (int) (f * 255) << 24 | 0xFFFFFF, true);
			g.pose().popMatrix();
		}
		int ly = (int) (y + Math.min(3, lines.size()) * 10 * scale + 2);
		int half = (int) (widest * scale / 2 * e);
		g.fill(W / 2 - half, ly, W / 2 + half, ly + 1, (int) (f * 0xC0) << 24 | 0xA9D2F2);
	}

	// ------------------------------------------------------------------ pictures for new features

	private final Ui.Icon mace = new Ui.Icon(Items.MACE), star = new Ui.Icon(Items.NETHER_STAR);
	private final Ui.Icon[] bar = {new Ui.Icon(Items.NETHERITE_SWORD), new Ui.Icon(Items.TOTEM_OF_UNDYING), new Ui.Icon(Items.GOLDEN_APPLE),
			new Ui.Icon(Items.ELYTRA), new Ui.Icon(Items.COBBLESTONE), new Ui.Icon(Items.BREAD), new Ui.Icon(Items.ENDER_PEARL),
			new Ui.Icon(Items.MACE), new Ui.Icon(Items.TORCH)};

	/** A mace falls onto the figure, then the mace effect. */
	private void sceneMace(GuiGraphics g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int bw = (int) Math.min(W * 0.55f, 440), bh = (int) Math.min(H * 0.58f, 240);
		int x = W / 2 - bw / 2, y = (int) (H * 0.27f);
		Ice.card(g, x - 3, y - 3, x + bw + 3, y + bh + 3, 0.6f, 21);
		PackMixerConfig.HitFx m = PackMixerConfig.settings().maceFx;
		fx.type = m.type;
		fx.color = m.color;
		fx.color2 = m.color2;
		fx.rainbow = m.rainbow;
		fx.size = 1.2;
		fx.density = 1.2;
		fx.speed = 1;
		g.enableScissor(x, y, x + bw, y + bh);
		float hit = 0.28f;
		float local = Math.max(0, (p - hit) * (AT[1] - AT[0] > 0 ? 3.6f : 3.6f));
		SettingsPreviews.effect(g, x, y, bw, bh, fx, p < hit ? 1.5f : local * 0.9f);
		if (p < hit + 0.06f) { // the mace coming down
			float q = ease(p / hit);
			int size = (int) Math.min(48, bh * 0.25f);
			g.nextStratum();
			g.pose().pushMatrix();
			g.pose().translate(x + bw / 2f + 6, y - size + (bh * 0.62f) * q);
			g.pose().rotate((float) Math.toRadians(-135));
			Ui.item(g, mace, -size / 2, -size / 2, size);
			g.pose().popMatrix();
		}
		g.disableScissor();
	}

	/** A hotbar: protected items show a lock and stay when you press Q; others fly out. */
	private void sceneLock(GuiGraphics g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int slot = (int) Math.min(34, W * 0.06f), n = bar.length;
		int x0 = W / 2 - slot * n / 2, y0 = (int) (H * 0.55f);
		Ice.card(g, x0 - 4, y0 - 4, x0 + slot * n + 4, y0 + slot + 4, 0.3f, 13);
		int sel = Math.min(n - 1, (int) (p * 4)); // the selected slot moves along
		boolean[] locked = {true, true, true, true, false, false, false, true, false};
		for (int i = 0; i < n; i++) {
			int sx = x0 + i * slot, sy = y0;
			g.fill(sx + 1, sy + 1, sx + slot - 1, sy + slot - 1, i == sel ? 0x60FFFFFF : 0x30000000);
			if (i == sel) Ice.frame(g, sx, sy, sx + slot, sy + slot, 0xFFFFFFFF, 1);
		}
		float inSel = (p * 4) % 1; // Q is pressed in the middle of each step
		for (int i = 0; i < n; i++) {
			int sx = x0 + i * slot, sy = y0;
			int isz = slot - 8;
			float shake = 0, fly = 0;
			if (i == sel && inSel > 0.45f) {
				if (locked[i]) shake = (float) Math.sin(t * 60) * 2 * (1 - clamp((inSel - 0.45f) * 3));
				else fly = (inSel - 0.45f) * 2;
			}
			if (fly > 0.9f) continue;
			g.pose().pushMatrix();
			g.pose().translate(sx + 4 + shake, sy + 4 - fly * slot * 2.2f);
			Ui.item(g, bar[i], 0, 0, isz);
			g.pose().popMatrix();
		}
		g.nextStratum();
		for (int i = 0; i < n; i++) if (locked[i]) lock(g, x0 + i * slot + slot - 11, y0 + slot - 12);
		// the key and what happened
		if (inSel > 0.4f) {
			String key = "Q";
			int kx = x0 + sel * slot + slot / 2 - 6, ky = y0 - 22;
			Ice.pill(g, kx, ky, kx + 12, ky + 12, 1, true, 3);
			g.drawString(this.font, key, kx + 4, ky + 2, 0xFFFFFFFF, true);
			String msg = locked[sel] ? tr("packmixer.trailer.kept") : tr("packmixer.trailer.dropped");
			bigText(g, msg, W / 2f, y0 + slot + 14, 1.3f, locked[sel] ? 0xFFD25A : 0xC9D4E6, f, false);
		}
	}

	private static void lock(GuiGraphics g, int lx, int ly) {
		g.fill(lx + 1, ly, lx + 5, ly + 1, 0xFF2A2638);
		g.fill(lx, ly + 1, lx + 1, ly + 3, 0xFF2A2638);
		g.fill(lx + 5, ly + 1, lx + 6, ly + 3, 0xFF2A2638);
		g.fill(lx + 1, ly + 1, lx + 2, ly + 3, 0xFFE8E8F0);
		g.fill(lx + 4, ly + 1, lx + 5, ly + 3, 0xFFE8E8F0);
		g.fill(lx + 2, ly + 1, lx + 4, ly + 2, 0xFFE8E8F0);
		g.fill(lx - 1, ly + 3, lx + 7, ly + 8, 0xFF2A2638);
		g.fill(lx, ly + 4, lx + 6, ly + 7, 0xFFFFD25A);
		g.fill(lx, ly + 4, lx + 6, ly + 5, 0xFFFFE89A);
		g.fill(lx + 2, ly + 5, lx + 4, ly + 7, 0xFF6B4A10);
	}

	/** One of the mod's own effect pictures (textures/item/fx), tinted, centred on cx / cy. */
	private static void fxPic(GuiGraphics g, String name, float cx, float cy, float size, int rgb, float alpha) {
		int a = (int) (clamp(alpha) * 255);
		if (a < 3 || size < 1) return;
		int s = Math.round(size);
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
				net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/item/fx/" + name + ".png"),
				Math.round(cx - s / 2f), Math.round(cy - s / 2f), 0f, 0f, s, s, 1, 1, 1, 1, a << 24 | (rgb & 0xFFFFFF));
	}

	/** New cosmetics: the glowing effects around a star (flames, frost, galaxy or hearts, changing per line). */
	private void sceneCosmetics(GuiGraphics g, float t, float p, float f, int W, int H, int scene) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int style = scene % 4;
		float cx = W / 2f, cy = H * 0.6f, R = Math.min(W, H) * 0.2f;
		float lt = (t - sceneStart);
		// floor glow + star in the middle
		fxPic(g, "glow", cx, cy + R * 0.55f, R * 2.6f, style == 0 ? 0xFF6A20 : style == 1 ? 0x7FD8FF : style == 2 ? 0x8A6CFF : 0xFF4F86, 0.35f * f);
		java.util.List<float[]> back = new java.util.ArrayList<>(), front = new java.util.ArrayList<>();
		// pieces on a tilted circle: z < 0 behind the star, z > 0 in front
		int n = style == 2 ? 2 : 10;
		for (int i = 0; i < n; i++) {
			double a = lt * (style == 2 ? 1.6 : 0.9) + i * Math.PI * 2 / n;
			float x = cx + (float) Math.cos(a) * R * 1.25f, z = (float) Math.sin(a);
			float y = (style == 0 ? cy + R * 0.55f : style == 3 ? cy + R * 0.2f : cy) + z * R * 0.28f;
			(z < 0 ? back : front).add(new float[]{x, y, z, i});
		}
		g.nextStratum();
		for (float[] q : back) piece(g, style, q, lt, R, f);
		int size = (int) (R * 0.9f * ease(p * 2.5f));
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate((float) Math.sin(t * 2) * 0.15f);
		Ui.item(g, star, -size / 2, -size / 2, Math.max(1, size));
		g.pose().popMatrix();
		g.nextStratum();
		for (float[] q : front) piece(g, style, q, lt, R, f);
		// falling / rising pieces all over the stage
		for (int i = 0; i < 16; i++) {
			float sp = 0.25f + (i * 37 % 11) / 30f, ph = (i * 0.137f + lt * sp) % 1f;
			float x = cx + ((i * 61 % 100) / 100f - 0.5f) * R * 4.2f;
			float fade = (float) Math.sin(ph * Math.PI) * f;
			switch (style) {
				case 0 -> fxPic(g, "ember", x, cy + R - ph * R * 2.6f, R * 0.12f, 0xFFB040, fade);
				case 1 -> fxPic(g, "snowflake", x, cy - R * 1.4f + ph * R * 2.8f, R * 0.16f, 0xEAF6FF, fade);
				case 2 -> fxPic(g, "twinkle", x, cy - R * 1.2f + ((i * 29 % 100) / 100f) * R * 2.4f, R * 0.22f * (float) Math.sin(ph * Math.PI), i % 2 == 0 ? 0xFFFFFF : 0xB9A8FF, f);
				default -> fxPic(g, "heart", x, cy + R - ph * R * 2.6f, R * 0.16f, i % 2 == 0 ? 0xFF4F86 : 0xFF9FC0, fade);
			}
		}
	}

	private void piece(GuiGraphics g, int style, float[] q, float lt, float R, float f) {
		float depth = 0.75f + 0.25f * q[2];
		switch (style) {
			case 0 -> { // ring of flames
				float fl = 1 + 0.15f * (float) Math.sin(lt * 14 + q[3] * 2.3f);
				fxPic(g, "flame", q[0], q[1] - R * 0.2f * fl, R * 0.5f * fl * depth, 0xFF7A1E, f);
				fxPic(g, "flame", q[0], q[1] - R * 0.12f * fl, R * 0.28f * fl * depth, 0xFFE08A, f);
			}
			case 1 -> { // ring of ice crystals
				fxPic(g, "shard", q[0], q[1] - R * 0.1f, R * 0.38f * depth, 0xC8F4FF, f);
				fxPic(g, "glow", q[0], q[1], R * 0.4f * depth, 0x52C8FF, 0.5f * f);
			}
			case 2 -> { // two planets with a glowing tail
				for (int k = 6; k >= 0; k--) fxPic(g, "glow", q[0], q[1], R * (0.3f - k * 0.03f) * depth, q[3] == 0 ? 0x8A6CFF : 0x5CF0FF, f * (1 - k / 7f));
				fxPic(g, "orb", q[0], q[1], R * 0.42f * depth, q[3] == 0 ? 0x8A6CFF : 0x5CF0FF, f);
			}
			default -> fxPic(g, "glow", q[0], q[1], R * 0.3f * depth, 0xFF6FA8, f);
		}
	}

	/** Anything else that is new: a glowing star with the text. */
	private void sceneGeneric(GuiGraphics g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		float e = ease(p * 2.5f);
		int size = (int) (Math.min(W, H) * 0.28f * e);
		float cx = W / 2f, cy = H * 0.58f;
		for (int i = 5; i >= 1; i--) {
			int r = (int) (size * 0.45f * i);
			g.fill((int) cx - r, (int) cy - r / 2, (int) cx + r, (int) cy + r / 2, (int) (f * (0x0E - i * 2)) << 24 | 0xC77DFF);
		}
		g.nextStratum();
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate((float) Math.sin(t * 2) * 0.2f);
		Ui.item(g, star, -size / 2, -size / 2, Math.max(1, size));
		g.pose().popMatrix();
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
		title(g, heading, p, f, W, H);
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
		title(g, heading, p, f, W, H);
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
		title(g, heading, p, f, W, H);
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
		SettingsPreviews.totem(g, x2, y - dy, bw, bh, 1.4f, (t - sceneStart) * 1.2f);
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
		title(g, heading, p, f, W, H);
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
