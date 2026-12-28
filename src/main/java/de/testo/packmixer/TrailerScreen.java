package de.testo.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/**
 * The trailer of an update, shown once when the game starts with a new version (then the changelog).
 * Everything is drawn live by the game, so it runs at your screen's resolution and frame rate (1080p, 60 fps and
 * more), with nothing extra to download. It cannot be skipped: every point plays its clip, then "Next" appears at
 * the bottom right and the trailer only goes on when you click it (the last one: "Let's go", then the changelog).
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
	private final Ui.Icon[] icons = {new Ui.Icon(Items.PAINTING), new Ui.Icon(Items.END_CRYSTAL), new Ui.Icon(Items.BARRIER),
			new Ui.Icon(Items.NETHER_STAR), new Ui.Icon(Items.TOTEM_OF_UNDYING), new Ui.Icon(Items.COBWEB)};
	/** The Mods scene shows the newest features. */
	private static final String[] CARDS = {"studio", "crystal_glow", "no_hotbar_drop", "hit_effects", "totem_pop", "cobweb"};
	/** Which new feature (1, 2, 3 ...) a scene is, and how many there are (for the "NEW 1 / 3" badge). */
	private final int[] number;
	private int total;
	private TrailerMusic music;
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
		number = new int[n + 3];
		total = n;
		float t = 0;
		AT[0] = t; kind[0] = "intro"; t += 2.8f;
		AT[1] = t; kind[1] = "logo"; t += 3.2f;
		for (int i = 0; i < n; i++) {
			AT[2 + i] = t;
			text[2 + i] = news.get(i);
			kind[2 + i] = kindFor(news.get(i));
			number[2 + i] = i + 1;
			t += switch (kind[2 + i]) {
				case "skies", "looks" -> 7.2f;
				case "menu12" -> 6.4f;
				case "colorpacks", "v5", "cards" -> 5.2f;
				case "effects", "fx3d" -> 4.8f;
				case "doomsky" -> 4.4f;
				case "phone" -> 4.8f;
				case "studio", "crystal", "invsee", "packs" -> 4.6f;
				case "pets", "mantles", "gear", "doom" -> 4.2f;
				default -> 3.8f;
			};
		}
		AT[n + 2] = t; kind[n + 2] = "outro"; t += 3.4f;
		AT[n + 3] = t;
		LENGTH = t;
	}

	/** Is there a scene of this kind? */
	boolean shows(String k) {
		return java.util.Arrays.asList(kind).contains(k);
	}

	/** The changelog lines ("• ...") of this version and of all versions after {@code since}, newest first, at most 6. */
	static java.util.List<String> news(String version, String since) {
		java.util.List<String> out = new java.util.ArrayList<>();
		int[] top = parse(version);
		if (since != null && cmp(parse(since), top) >= 0) since = null; // from the old 1.x.y series (before the 1.1 restart)
		if (since == null && changelogKey(top) == null) top[2] = 0; // a small version without notes of its own
		int[] from = since == null ? top : parse(since);
		java.util.List<int[]> versions = new java.util.ArrayList<>();
		for (int minor = 40; minor >= 0; minor--)
			for (int patch = 9; patch >= 0; patch--) {
				int[] v = {1, minor, patch};
				if (cmp(v, top) > 0) continue;
				if (since == null ? cmp(v, top) != 0 : cmp(v, from) <= 0) continue;
				if (changelogKey(v) != null) versions.add(v);
			}
		for (int[] v : versions) {
			String all = Component.translatable(changelogKey(v)).getString();
			for (String line : all.split("\n")) {
				line = line.trim();
				if (!line.startsWith("•") || out.size() >= 14) continue;
				line = line.substring(1).trim();
				if (!kindFor(line).equals("listonly")) out.add(line); // nothing to look at: only in the list of news
			}
		}
		return out;
	}

	/** packmixer.changelog.1.2.3 – or packmixer.changelog.1.2 for a version without patch number (1.1). */
	private static String changelogKey(int[] v) {
		String k3 = "packmixer.changelog." + v[0] + "." + v[1] + "." + v[2];
		if (net.minecraft.locale.Language.getInstance().has(k3)) return k3;
		String k2 = "packmixer.changelog." + v[0] + "." + v[1];
		return v[2] == 0 && net.minecraft.locale.Language.getInstance().has(k2) ? k2 : null;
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
		if (l.startsWith("leistung:") || l.startsWith("performance:") || l.startsWith("kleinere datei") || l.startsWith("smaller file") || l.startsWith("crystal glow:") || l.startsWith("farbpalette") || l.startsWith("colour palette") || l.startsWith("weniger partikel") || l.startsWith("fewer particles") || l.startsWith("explosionen aus") || l.startsWith("hide explosions") || l.startsWith("packs gehen") || l.startsWith("packs go in") || l.startsWith("fadenkreuz") || l.startsWith("hit crosshair") || l.startsWith("behoben:") || l.startsWith("fixed:")) return "listonly";
		// 1.2
		if (l.startsWith("neues menü") || l.startsWith("new menu")) return "menu12";
		if (l.contains("lebende himmel") || l.contains("living skies")) return "skies";
		if (l.contains("farb-packs") || l.contains("colour packs")) return "colorpacks";
		if (l.startsWith("v5 packs")) return "v5";
		if (l.startsWith("neue cosmetics") || l.startsWith("new cosmetics")) return "looks";
		if (l.startsWith("emotes")) return "cards";
		if (l.contains("abzeichen") || l.contains("badge")) return "badge";
		if (l.startsWith("trailer")) return "music";
		if (l.contains("handy") || l.startsWith("new: phone") || l.startsWith("phone")) return "phone";
		if (l.contains("doom-kapuze") || l.contains("doom hood")) return "doom";
		if (l.contains("invsee")) return "invsee";
		if (l.startsWith("pets") || l.contains(" pets")) return "pets";
		if (l.contains("v4")) return "packs";
		if (l.contains("mäntel") || l.contains("mantles") || l.contains("mantel")) return "mantles";
		if (l.contains("bein-sachen") || l.contains("leg items") || l.contains("helme") || l.contains("helmets")) return "gear";
		if (l.contains("3d-effekt") || l.contains("3d effect")) return "fx3d";
		if (l.contains("doom-pack") || l.contains("doom pack")) return "doomsky";
		if (l.contains("studio") || l.contains("pixel")) return "studio";
		if (l.contains("crystal glow") || l.contains("kristall") && l.contains("leucht") || l.contains("crystals glow")) return "crystal";
		if (l.contains("hotbar")) return "hotbar";
		if (l.contains("chams")) return "chams";
		if (l.contains("weihnachtstotem") || l.contains("christmas totem")) return "xmastotem";
		if (l.contains("trailer") || l.contains("musik") || l.contains("music")) return "music";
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
		barrier.preload();
		for (Ui.Icon i : invFill) i.preload();
		totem.preload();
		if (music == null && testTime < 0 && wantFrame < 0) { // chill music under the trailer (not in tests)
			music = TrailerMusic.start();
		}
	}

	/** Esc does nothing: the trailer is watched to the end. */
	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	// ------------------------------------------------------------------ step by step
	/** The scene shown now, when it started (real seconds), when its clip was through, when "Next" was clicked. */
	private int cur;
	private float curStart = -1, readyAt = -1, leaveAt = -1, lastSwitch = -10;
	/** How long the outgoing scene takes to leave after the click. */
	private static final float OUT = 0.45f;
	/** Bounds of the "Next" button (x, y, w, h), w = 0 while hidden. */
	private final int[] btn = new int[4];
	/** Like p, but it keeps counting while a scene waits for "Next" (for pictures that repeat). */
	private float pLoop;
	private boolean warned;

	/** Autotest: the clip is through and "Next" can be clicked. */
	boolean testReady() {
		return readyAt >= 0 && leaveAt < 0 && btn[2] > 0;
	}

	/** Autotest: click "Next". */
	void testNext() {
		if (testReady()) leaveAt = time();
	}

	/** Autotest: where "Next" is (x, y, w, h), w = 0 while it is hidden. */
	int[] testButton() {
		return btn.clone();
	}

	int testScene() {
		return cur;
	}

	int testScenes() {
		return kind.length;
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (btn[2] > 0 && leaveAt < 0 && event.x() >= btn[0] && event.x() < btn[0] + btn[2] && event.y() >= btn[1] && event.y() < btn[1] + btn[3]) {
			leaveAt = time();
			this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void drawScene(GuiGraphicsExtractor g, int scene, float t, float p, float f, int W, int H) {
		switch (kind[scene]) {
			case "intro" -> sceneIntro(g, t, p, f, W, H);
			case "logo" -> sceneLogo(g, t, p, f, W, H);
			case "mods" -> sceneMods(g, t, p, f, W, H);
			case "effects" -> sceneEffects(g, t, p, f, W, H);
			case "loot" -> sceneLoot(g, t, p, f, W, H);
			case "sky" -> sceneSky(g, t, p, f, W, H);
			case "mace" -> sceneMace(g, t, p, f, W, H);
			case "lock" -> sceneLock(g, t, p, f, W, H);
			case "studio" -> sceneStudio(g, t, p, f, W, H);
			case "crystal" -> sceneCrystal(g, t, p, f, W, H);
			case "hotbar" -> sceneHotbar(g, t, p, f, W, H);
			case "chams" -> sceneChams(g, t, p, f, W, H);
			case "xmastotem" -> sceneXmasTotem(g, t, p, f, W, H);
			case "music" -> sceneMusic(g, t, p, f, W, H);
			case "generic" -> sceneGeneric(g, t, p, f, W, H);
			case "cosmetics" -> sceneCosmetics(g, t, p, f, W, H, scene);
			case "pets" -> scenePets(g, t, p, f, W, H);
			case "mantles" -> sceneMantles(g, t, p, f, W, H);
			case "gear" -> sceneGear(g, t, p, f, W, H);
			case "packs" -> scenePacks(g, t, p, f, W, H);
			case "invsee" -> sceneInvsee(g, t, p, f, W, H);
			case "doom" -> sceneDoom(g, t, p, f, W, H);
			case "fx3d" -> sceneFx3d(g, t, p, f, W, H);
			case "doomsky" -> sceneDoomSky(g, t, p, f, W, H);
			case "phone" -> scenePhone(g, t, p, f, W, H);
			case "menu12" -> sceneMenu12(g, t, p, f, W, H);
			case "skies" -> sceneCovers(g, t, p, f, W, H, "sky", 8, 0.9f);
			case "looks" -> sceneCovers(g, t, p, f, W, H, "look", 6, 1.2f);
			case "colorpacks" -> sceneColorPacks(g, t, p, f, W, H);
			case "v5" -> sceneV5(g, t, p, f, W, H);
			case "cards" -> sceneCards(g, t, p, f, W, H);
			case "badge" -> sceneBadge(g, t, p, f, W, H);
			default -> sceneOutro(g, t, p, f, W, H);
		}
	}

	/** One scene at a time: it plays its clip (full brightness at the end, it keeps moving), then waits for "Next". */
	private void renderSteps(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		float real = time();
		int W = this.width, H = this.height;
		if (curStart < 0) curStart = real;
		if (leaveAt >= 0 && real - leaveAt >= OUT) { // the next scene
			if (cur >= kind.length - 1) {
				onClose();
				return;
			}
			cur++;
			curStart = real;
			readyAt = -1;
			leaveAt = -1;
			lastSwitch = real;
		}
		float dur = AT[cur + 1] - AT[cur], local = real - curStart, hold = dur - 0.36f;
		if (local >= hold && readyAt < 0) readyAt = real;
		float clip = Math.min(local, hold);
		float tt = AT[cur] + local, p = clip / dur;
		pLoop = local / dur;
		float f = clamp(local / 0.35f), zoom = local < 0.6f ? 0.95f + 0.05f * ease(local / 0.6f) : 1f, leave = 0;
		if (leaveAt >= 0) {
			leave = clamp((real - leaveAt) / OUT);
			f *= 1 - ease(leave);
			zoom = 1 + 0.07f * leave * leave;
		}
		boolean last = cur >= kind.length - 1;
		if (music != null) music.volume(clamp(real / 1.5f) * (last && leaveAt >= 0 ? 1 - leave : 1));
		background(g, real, W, H);
		heading = text[cur];
		sceneStart = AT[cur];
		sceneNumber = number[cur];
		if (!kind[cur].equals("crystal")) CrystalGlow.trailerColor = -1;
		g.nextStratum();
		g.pose().pushMatrix();
		g.pose().translate(W / 2f, H / 2f);
		g.pose().scale(zoom, zoom);
		g.pose().translate(-W / 2f, -H / 2f);
		try {
			drawScene(g, cur, tt, p, f, W, H);
		} catch (Throwable e) { // a picture that cannot be drawn must not hold you here
			if (!warned) PackMixerClient.LOGGER.warn("Trailer scene {} failed", kind[cur], e);
			warned = true;
			if (readyAt < 0) readyAt = real;
		}
		g.pose().popMatrix();
		g.nextStratum();
		// between two scenes: a flash and a band of light sweeping over the screen
		float sw = real - lastSwitch;
		if (sw >= 0 && sw < 0.7f) {
			float a = 1 - sw / 0.7f;
			tex(g, GLOW, W / 2f, H / 2f, W * 1.5f, H * 1.2f, 0xE8DCFF, 0.4f * a * a);
			float bx = -W * 0.3f + W * 1.6f * ease(sw / 0.7f);
			g.pose().pushMatrix();
			g.pose().translate(bx, H / 2f);
			g.pose().rotate(-0.35f);
			tex(g, GLOW, 0, 0, W * 0.16f, H * 2.2f, 0xFFFFFF, 0.5f * a);
			tex(g, GLOW, 0, 0, W * 0.05f, H * 2.2f, 0xFFE8FF, 0.6f * a);
			g.pose().popMatrix();
		}
		if (leaveAt >= 0) tex(g, GLOW, W / 2f, H / 2f, W * 1.4f, H * 1.1f, 0xE8DCFF, 0.3f * leave * leave);
		// cinema bars
		int bar = Math.round(H * 0.075f * ease(real / 0.9f));
		if (bar > 0) {
			g.fill(0, 0, W, bar, 0xFF000000);
			g.fill(0, H - bar, W, H, 0xFF000000);
		}
		// where we are: one dot per point, the shown one long and glowing
		int n = kind.length, dot = 5, gapD = 5;
		int totalW = (n - 1) * (dot + gapD) + 14;
		int dx = W / 2 - totalW / 2, dy = H - Math.max(bar / 2, 8) - 2;
		for (int i = 0; i < n; i++) {
			int w = i == cur ? 14 : dot;
			int c = i < cur ? 0xC0B98CFF : i == cur ? 0xFFFFFFFF : 0x50FFFFFF;
			if (i == cur) {
				float fill = clamp(local / Math.max(0.1f, hold));
				tex(g, GLOW, dx + w / 2f, dy + 2, 30, 14, 0xFF9BEA, 0.6f);
				g.fill(dx, dy, dx + w, dy + 4, 0x50FFFFFF);
				g.fill(dx, dy, dx + Math.round(w * fill), dy + 4, c);
			} else g.fill(dx, dy, dx + w, dy + 4, c);
			dx += w + gapD;
		}
		// "Next": only when the clip is through
		btn[2] = 0;
		if (readyAt >= 0 && leaveAt < 0) nextButton(g, real, W, H, bar, mouseX, mouseY, last);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	private void nextButton(GuiGraphicsExtractor g, float real, int W, int H, int bar, int mx, int my, boolean last) {
		float e = ease((real - readyAt) / 0.5f);
		String label = tr(last ? "packmixer.trailer.done" : "packmixer.trailer.next");
		int bw = UiKit.width(UiKit.F.B, label) + 36, bh = 18;
		int bx = W - bw - 14 + Math.round((1 - e) * 30), by = bar >= bh + 4 ? H - bar / 2 - bh / 2 : H - bh - 10;
		boolean hover = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
		float pulse = 0.5f + 0.5f * (float) Math.sin(real * 4.2f);
		int a = Math.round(e * 255);
		tex(g, GLOW, bx + bw / 2f, by + bh / 2f, bw * 2.0f, bh * 3.4f, 0xB98CFF, (0.3f + 0.3f * pulse + (hover ? 0.25f : 0)) * e);
		UiKit.round(g, bx, by, bw, bh, 7, a << 24 | (hover ? 0xA96CFF : 0x7F3FE6));
		UiKit.ring(g, bx, by, bw, bh, 7, UiKit.alpha(0xFFD9BCFF, e * 0.7f));
		// a shine running over it now and then
		float sp = (real * 0.55f) % 1.6f;
		if (sp < 1) {
			g.enableScissor(bx + 1, by + 1, bx + bw - 1, by + bh - 1);
			tex(g, GLOW, bx + bw * sp, by + bh / 2f, 18, bh * 2.4f, 0xFFFFFF, 0.55f * e);
			g.disableScissor();
		}
		UiKit.text(g, UiKit.F.B, label, bx + 11, by + bh / 2f, a << 24 | 0xFFFFFF);
		// arrow (a check mark style on the last one), nudging to the right
		int ax = bx + bw - 17 + Math.round((float) Math.sin(real * 5) * 1.5f), ay = by + 5;
		for (int i = 0; i < 4; i++) {
			g.fill(ax + i, ay + i, ax + i + 2, ay + i + 1, a << 24 | 0xFFFFFF);
			g.fill(ax + i, ay + 8 - i, ax + i + 2, ay + 9 - i, a << 24 | 0xFFFFFF);
		}
		g.fill(ax + 4, ay + 4, ax + 6, ay + 5, a << 24 | 0xFFFFFF);
		if (e > 0.6f) {
			btn[0] = bx;
			btn[1] = by;
			btn[2] = bw;
			btn[3] = bh;
		}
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
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		UiKit.frame();
		if (testTime < 0 && wantFrame < 0) {
			renderSteps(g, mouseX, mouseY, delta);
			return;
		}
		// tests and the recorded video: the whole trailer as one timeline
		float t = time();
		if (t >= LENGTH && testTime < 0) {
			onClose();
			return;
		}
		int W = this.width, H = this.height;
		if (music != null) music.volume(clamp(Math.min(t / 1.5f, (LENGTH - t) / 2.2f)));
		background(g, t, W, H);
		int scene = 0;
		while (scene < AT.length - 2 && t >= AT[scene + 1]) scene++;
		float f = fade(t, scene), p = in(t, scene);
		heading = text[scene];
		sceneStart = AT[scene];
		sceneNumber = number[scene];
		if (!kind[scene].equals("crystal")) CrystalGlow.trailerColor = -1;
		pLoop = p;
		g.nextStratum();
		drawScene(g, scene, t, p, f, W, H);
		g.nextStratum();
		// a soft flash of light between two scenes
		for (int i = 1; i < AT.length - 1; i++) {
			float d = Math.abs(t - AT[i]);
			if (d < 0.25f) {
				float a = (1 - d / 0.25f);
				tex(g, GLOW, W / 2f, H / 2f, W * 1.4f, H * 1.1f, 0xE8DCFF, 0.35f * a * a);
			}
		}
		// cinema bars that slide in at the start and out at the end
		int bar = Math.round(H * 0.075f * ease(Math.min(t / 0.9f, (LENGTH - t) / 0.9f)));
		if (bar > 0) {
			g.fill(0, 0, W, bar, 0xFF000000);
			g.fill(0, H - bar, W, H, 0xFF000000);
		}
		// progress line at the bottom
		int pw = (int) (W * clamp(t / LENGTH));
		g.fill(0, H - 2, pw, H, 0xC0B9A8FF);
		tex(g, GLOW, pw, H - 1, 18, 10, 0xE8DCFF, 0.8f);
		if (wantFrame < 0) super.extractRenderState(g, mouseX, mouseY, delta); // no skip button in the recorded video
		renderedFrame = wantFrame;
	}

	// ------------------------------------------------------------------ pieces

	static final net.minecraft.resources.Identifier GLOW = fx("glow"), RAYS = fx("rays"), TWINKLE = fx("twinkle"), RING = fx("ring_glow");

	private static net.minecraft.resources.Identifier fx(String name) {
		return net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/item/fx/" + name + ".png");
	}

	/** A soft picture (glow, rays, twinkle), stretched to w x h around cx / cy, tinted. */
	static void tex(GuiGraphicsExtractor g, net.minecraft.resources.Identifier tex, float cx, float cy, float w, float h, int rgb, float alpha) {
		int a = (int) (clamp(alpha) * 255);
		int iw = Math.round(w), ih = Math.round(h);
		if (a < 2 || iw < 1 || ih < 1) return;
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex, Math.round(cx - iw / 2f), Math.round(cy - ih / 2f), 0f, 0f, iw, ih, 1, 1, 1, 1,
				a << 24 | (rgb & 0xFFFFFF));
	}

	/** A deep night sky: slowly moving aurora light, soft light dots floating up, twinkling stars, light rays. */
	private void background(GuiGraphicsExtractor g, float t, int W, int H) {
		g.fillGradient(0, 0, W, H, 0xFF05041A, 0xFF120A2A);
		int[] aurora = {0x6A3CFF, 0x2FA8FF, 0xFF4FBF, 0x8A5CFF, 0x22D8C0};
		for (int i = 0; i < aurora.length; i++) {
			float cx = W * (0.5f + 0.4f * (float) Math.sin(t * 0.11 + i * 1.7));
			float cy = H * (0.38f + 0.22f * (float) Math.sin(t * 0.08 + i * 2.3));
			tex(g, GLOW, cx, cy, W * (0.8f + 0.25f * (float) Math.sin(t * 0.17 + i)), H * 0.75f, aurora[i], 0.2f);
		}
		// light rays from above, turning very slowly
		g.pose().pushMatrix();
		g.pose().translate(W / 2f, -H * 0.15f);
		g.pose().rotate(t * 0.04f);
		tex(g, RAYS, 0, 0, H * 2.2f, H * 2.2f, 0xB9A8FF, 0.07f);
		g.pose().popMatrix();
		float u = H / 270f;
		// soft light dots (near ones bigger, faster, brighter)
		for (int i = 0; i < 38; i++) {
			float depth = 0.3f + (i * 37 % 70) / 100f;
			float size = (5 + i * 13 % 16) * depth * u * 1.6f;
			float speed = (5 + 16 * depth) * u;
			float y = H + 20 - ((t * speed + i * 53.7f * u) % (H + 40));
			float x = ((i * 0.6180339f) % 1f) * W + (float) Math.sin(t * 0.35 + i) * 18 * depth * u;
			int c = i % 3 == 0 ? 0xFFB0F0 : i % 3 == 1 ? 0x9AD8FF : 0xC9B6FF;
			tex(g, GLOW, x, y, size, size, c, 0.55f * depth);
		}
		// twinkling stars
		for (int i = 0; i < 26; i++) {
			float x = ((i * 0.7548776f + 0.13f) % 1f) * W, y = ((i * 0.5698403f + 0.07f) % 1f) * H * 0.85f;
			float s = (float) Math.sin(t * 1.7 + i * 1.31);
			if (s > 0.2f) tex(g, TWINKLE, x, y, 10 * u * s, 10 * u * s, 0xFFFFFF, 0.8f * s);
		}
		// darker edges
		g.fillGradient(0, 0, W, H / 4, 0x80000000, 0x00000000);
		g.fillGradient(0, H * 3 / 4, W, H, 0x00000000, 0xA0000000);
	}

	/** The letters of the menu, as large as text of Minecraft's font at this size (y = top). */
	private static final float BIG = 0.36f;

	private static float width(String text, float scale) {
		return UiKit.width(UiKit.F.H, text) * BIG * scale;
	}

	private static void letters(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color) {
		if ((color >>> 24) < 4) return;
		g.pose().pushMatrix();
		g.pose().translate(x, y + 3.5f * scale);
		g.pose().scale(scale * BIG, scale * BIG);
		UiKit.text(g, UiKit.F.H, text, 0, 0, color);
		g.pose().popMatrix();
	}

	private void bigText(GuiGraphicsExtractor g, String text, float cx, float y, float scale, int color, float alpha, boolean brand) {
		if (alpha <= 0.02f) return;
		int a = (int) (alpha * 255);
		float x = cx - width(text, scale) / 2f;
		letters(g, text, x + scale * 0.4f, y + scale * 0.6f, scale, (int) (alpha * 110) << 24);
		if (brand) {
			String first = "Testo", rest = text.substring(Math.min(text.length(), 5));
			letters(g, first, x, y, scale, a << 24 | 0xB98CFF);
			letters(g, rest.stripLeading(), x + width(text, scale) - width(rest.stripLeading(), scale), y, scale, a << 24 | (color & 0xFFFFFF));
		} else letters(g, text, x, y, scale, a << 24 | (color & 0xFFFFFF));
	}

	/** The changelog line of this scene, and when the scene started. */
	private String heading = "";
	private float sceneStart;

	/** The free space under the title (set by title()). */
	private int top, bottom;

	/** Which new feature this scene is (1, 2 ...), 0 = none. */
	private int sceneNumber;

	/** Scene title at the top: a "NEW 1 / 3" badge, the new feature (up to 2 lines) and a glowing line under it. */
	private void title(GuiGraphicsExtractor g, String text, float p, float f, int W, int H) {
		if (text == null) text = "";
		float e = ease(p * 4);
		float y = H * 0.1f - (1 - e) * 10;
		if (sceneNumber > 0) {
			String badge = tr("packmixer.trailer.new") + "  " + sceneNumber + " / " + total;
			int bw = UiKit.width(UiKit.F.B, badge) + 18;
			int bx = W / 2 - bw / 2, by = (int) y;
			tex(g, GLOW, W / 2f, by + 7, bw * 2.2f, 34, 0x9855FF, 0.5f * f * e);
			UiKit.round(g, bx, by, bw, 15, 7, UiKit.alpha(0xFF2A1550, f * e));
			UiKit.ring(g, bx, by, bw, 15, 7, UiKit.alpha(0xFFB98CFF, f * e));
			UiKit.text(g, UiKit.F.B, badge, bx + 9, by + 7.5f, UiKit.alpha(0xFFFFFFFF, f * e));
			y += 21;
		}
		// shorter: the part before ":" is the name of the feature (big), the rest goes small under it
		String name = text, rest = "";
		int colon = text.indexOf(':');
		if (colon > 0 && colon < 34) {
			name = text.substring(0, colon).trim();
			rest = text.substring(colon + 1).trim();
			if (!rest.isEmpty()) rest = Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
		}
		float scale = width(name, 2.6f) < W * 0.9f ? 2.6f : 1.7f;
		java.util.List<String> lines = UiKit.wrap(UiKit.F.H, name, (int) (W * 0.88f / scale / BIG));
		float widest = 0;
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			String line = lines.get(i);
			float lw = width(line, scale);
			widest = Math.max(widest, lw);
			letters(g, line, W / 2f - lw / 2f + 1, y + i * 10 * scale + 1.5f, scale, (int) (f * 120) << 24);
			letters(g, line, W / 2f - lw / 2f, y + i * 10 * scale, scale, (int) (f * 255) << 24 | 0xFFFFFF);
		}
		float ly = y + Math.min(2, lines.size()) * 10 * scale + 3;
		top = (int) ly + 8;
		bottom = (int) (H - H * 0.075f - 12);
		tex(g, GLOW, W / 2f, ly, widest * 1.3f * e, 7, 0xB98CFF, f);
		g.fill((int) (W / 2f - widest / 2 * e), (int) ly, (int) (W / 2f + widest / 2 * e), (int) ly + 1, (int) (f * 0xE0) << 24 | 0xE8DCFF);
		if (!rest.isEmpty()) {
			float e2 = ease((p - 0.08f) * 4);
			java.util.List<String> sub = UiKit.wrap(UiKit.F.M, rest, (int) (W * 0.74f));
			int n = Math.min(3, sub.size());
			top = (int) ly + 12 + n * 12;
			for (int i = 0; i < n; i++) {
				String line = sub.get(i);
				float lx = W / 2f - UiKit.width(UiKit.F.M, line) / 2f, cy = ly + 12 + i * 12 + (1 - e2) * 6;
				UiKit.text(g, UiKit.F.M, line, lx + 0.7f, cy + 0.7f, (int) (f * e2 * 170) << 24);
				UiKit.text(g, UiKit.F.M, line, lx, cy, (int) (f * e2 * 255) << 24 | 0xE4DFF2);
			}
		}
	}

	// ------------------------------------------------------------------ pictures for new features

	private final Ui.Icon mace = new Ui.Icon(Items.MACE), star = new Ui.Icon(Items.NETHER_STAR);
	private final Ui.Icon[] bar = {new Ui.Icon(Items.NETHERITE_SWORD), new Ui.Icon(Items.TOTEM_OF_UNDYING), new Ui.Icon(Items.GOLDEN_APPLE),
			new Ui.Icon(Items.ELYTRA), new Ui.Icon(Items.COBBLESTONE), new Ui.Icon(Items.BREAD), new Ui.Icon(Items.ENDER_PEARL),
			new Ui.Icon(Items.MACE), new Ui.Icon(Items.TORCH)};

	/** A mace falls onto the figure, then the mace effect. */
	private void sceneMace(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int bh = Math.min(bottom - top, 240), bw = (int) Math.min(W * 0.55f, bh * 1.8f);
		int x = W / 2 - bw / 2, y = top;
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
		float hit = 0.28f, pm = pLoop % 1f; // while waiting for "Next" the mace comes down again and again
		float local = Math.max(0, (pm - hit) * 3.6f);
		SettingsPreviews.effect(g, x, y, bw, bh, fx, pm < hit ? 1.5f : local * 0.9f);
		if (pm < hit + 0.06f) { // the mace coming down
			float q = ease(pm / hit);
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
	private void sceneLock(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int slot = (int) Math.min(34, W * 0.06f), n = bar.length;
		int x0 = W / 2 - slot * n / 2, y0 = (top + bottom) / 2 - slot / 2 + 4;
		Ice.card(g, x0 - 4, y0 - 4, x0 + slot * n + 4, y0 + slot + 4, 0.3f, 13);
		int sel = (int) (pLoop * 4) % n; // the selected slot moves along (on and on while waiting)
		boolean[] locked = {true, true, true, true, false, false, false, true, false};
		for (int i = 0; i < n; i++) {
			int sx = x0 + i * slot, sy = y0;
			g.fill(sx + 1, sy + 1, sx + slot - 1, sy + slot - 1, i == sel ? 0x60FFFFFF : 0x30000000);
			if (i == sel) Ice.frame(g, sx, sy, sx + slot, sy + slot, 0xFFFFFFFF, 1);
		}
		float inSel = (pLoop * 4) % 1; // Q is pressed in the middle of each step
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
			g.text(this.font, key, kx + 4, ky + 2, 0xFFFFFFFF, true);
			String msg = locked[sel] ? tr("packmixer.trailer.kept") : tr("packmixer.trailer.dropped");
			bigText(g, msg, W / 2f, y0 + slot + 14, 1.3f, locked[sel] ? 0xFFD25A : 0xC9D4E6, f, false);
		}
	}

	private static void lock(GuiGraphicsExtractor g, int lx, int ly) {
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
	private static void fxPic(GuiGraphicsExtractor g, String name, float cx, float cy, float size, int rgb, float alpha) {
		int a = (int) (clamp(alpha) * 255);
		if (a < 3 || size < 1) return;
		int s = Math.round(size);
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
				net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/item/fx/" + name + ".png"),
				Math.round(cx - s / 2f), Math.round(cy - s / 2f), 0f, 0f, s, s, 1, 1, 1, 1, a << 24 | (rgb & 0xFFFFFF));
	}

	/** New cosmetics: the glowing effects around a star (flames, frost, galaxy or hearts, changing per line). */
	private void sceneCosmetics(GuiGraphicsExtractor g, float t, float p, float f, int W, int H, int scene) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int style = scene % 4;
		float R = Math.min(W * 0.2f, (bottom - top) * 0.32f), cx = W / 2f, cy = (top + bottom) / 2f + R * 0.15f;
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

	private void piece(GuiGraphicsExtractor g, int style, float[] q, float lt, float R, float f) {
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
	private void sceneGeneric(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		float e = ease(p * 2.5f);
		int size = (int) (Math.min(W * 0.28f, (bottom - top) * 0.75f) * e);
		float cx = W / 2f, cy = (top + bottom) / 2f;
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

	/** "Introducing..." typed in, with a light that grows behind it. */
	private void sceneIntro(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		String s = tr("packmixer.trailer.intro");
		int shown = Math.min(s.length(), (int) (s.length() * clamp(p * 1.6f)));
		float e = ease(p * 1.5f);
		tex(g, GLOW, W / 2f, H / 2f, W * 0.9f * e, H * 0.35f, 0x8A5CFF, 0.55f * f);
		tex(g, GLOW, W / 2f, H / 2f, W * 0.4f * e, H * 0.12f, 0xFF9BEA, 0.4f * f);
		float sc = 2.6f + 0.4f * p;
		bigText(g, s.substring(0, shown), W / 2f, H / 2f - 4.5f * sc, sc, 0xFFFFFF, f, false);
		if (shown < s.length() && (int) (t * 3) % 2 == 0) { // the typing line
			float x = W / 2f + width(s.substring(0, shown), sc) / 2f + 2;
			g.fill((int) x, (int) (H / 2f - 4.5f * sc), (int) x + 2, (int) (H / 2f + 4.5f * sc), (int) (f * 255) << 24 | 0xFFFFFF);
		}
	}

	/** The logo: grows out of a flash of light, a shine runs over it, rays turn behind it. */
	private void sceneLogo(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		float e = ease(p * 2.2f);
		float sc = 3.0f + 1.6f * e;
		float y = H / 2f - 30;
		g.pose().pushMatrix();
		g.pose().translate(W / 2f, y + 14);
		g.pose().rotate(t * 0.25f);
		tex(g, RAYS, 0, 0, H * 1.3f * e, H * 1.3f * e, 0xC9A8FF, 0.22f * f);
		g.pose().popMatrix();
		tex(g, GLOW, W / 2f, y + 14, W * 0.95f * e, H * 0.5f, 0x8A5CFF, 0.6f * f);
		tex(g, GLOW, W / 2f, y + 14, W * 0.5f * e, H * 0.22f, 0xFF7BD8, 0.45f * f);
		bigText(g, "Testo Styles", W / 2f, y, sc, 0xFFFFFF, f, true);
		// shine running over the logo
		float tw = width("Testo Styles", sc);
		float sp = clamp((p - 0.25f) / 0.45f);
		if (sp > 0 && sp < 1) {
			int bx = (int) (W / 2f - tw / 2 - 20 + (tw + 40) * sp);
			g.enableScissor(bx, (int) y - 4, bx + (int) (12 * sc / 3), (int) (y + 9 * sc + 4));
			bigText(g, "Testo Styles", W / 2f, y, sc, 0xFFFFFF, f * 0.85f, false);
			g.disableScissor();
		}
		tex(g, TWINKLE, W / 2f + tw / 2 - 4, y + 2, 26 * e, 26 * e, 0xFFFFFF, f * (0.6f + 0.4f * (float) Math.sin(t * 5)));
		float e2 = ease((p - 0.35f) * 3);
		String upd = Component.translatable("packmixer.trailer.update", version).getString();
		bigText(g, upd, W / 2f, y + 9 * sc + 14 - (1 - e2) * 8, 1.6f, 0xE8DCFF, f * e2, false);
		UiKit.emblem(g, W / 2, (int) (y - 34 + (1 - e) * 14), Math.max(2, (int) (46 * e)));
	}

	// ------------------------------------------------------------------ the newest features

	private final Ui.Icon barrier = new Ui.Icon(Items.BARRIER);
	private static int[] totemPx;

	/** The totem picture (16 x 16) to paint in the Studio scene. */
	private static int[] totem() {
		if (totemPx != null) return totemPx;
		int[] px = new int[256];
		try (com.mojang.blaze3d.platform.NativeImage img = BuiltinPacks.vanilla("item/totem_of_undying.png")) {
			if (img != null) for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) px[y * 16 + x] = img.getPixel(x * img.getWidth() / 16, y * img.getHeight() / 16);
		} catch (Exception ignored) {
		}
		totemPx = px;
		return px;
	}

	/** Studio: a totem gets painted pixel by pixel on the canvas, then it pops out as the finished item. */
	private void sceneStudio(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int[] px = totem();
		int stage = bottom - top;
		int cs = Math.max(2, Math.min(12, (stage - 8) / 16));
		int cw = cs * 16;
		int gap = Math.max(16, W / 16);
		int pal = cs * 2 + 4;
		int total = cw + gap + pal + gap + cw;
		int x0 = W / 2 - total / 2, y0 = top + (stage - cw) / 2;
		float in = ease(p * 4);
		y0 += (int) ((1 - in) * 14);
		// canvas: window, checkerboard, painted pixels
		Ice.card(g, x0 - 5, y0 - 5, x0 + cw + 5, y0 + cw + 5, 0.4f, 17);
		for (int y = 0; y < 16; y++)
			for (int x = 0; x < 16; x++)
				g.fill(x0 + x * cs, y0 + y * cs, x0 + (x + 1) * cs, y0 + (y + 1) * cs, ((x + y) & 1) == 0 ? 0xFF3A3846 : 0xFF2A2834);
		java.util.List<Integer> order = new java.util.ArrayList<>();
		for (int i = 0; i < 256; i++) if ((px[i] >>> 24) > 0) order.add(i);
		order.sort(java.util.Comparator.comparingInt(i -> (i / 16) * 3 + (i % 16) + ((px[i] >> 20) & 7) * 6)); // like an artist: top to bottom, colour by colour
		float paint = clamp((p - 0.1f) / 0.6f);
		int done = Math.round(order.size() * paint);
		int last = -1;
		for (int k = 0; k < done; k++) {
			int i = order.get(k);
			int x = i % 16, y = i / 16;
			g.fill(x0 + x * cs, y0 + y * cs, x0 + (x + 1) * cs, y0 + (y + 1) * cs, px[i] | 0xFF000000);
			last = i;
		}
		for (int x = 0; x <= 16; x++) g.fill(x0 + x * cs, y0, x0 + x * cs + 1, y0 + cw, 0x18FFFFFF);
		for (int y = 0; y <= 16; y++) g.fill(x0, y0 + y * cs, x0 + cw, y0 + y * cs + 1, 0x18FFFFFF);
		int brush = last >= 0 ? px[last] | 0xFF000000 : 0xFFFFD25A;
		if (last >= 0 && paint < 1) { // the brush on the last pixel
			int bx = x0 + (last % 16) * cs, by = y0 + (last / 16) * cs;
			tex(g, GLOW, bx + cs / 2f, by + cs / 2f, cs * 5, cs * 5, brush, 0.7f * f);
			Ice.frame(g, bx - 1, by - 1, bx + cs + 1, by + cs + 1, 0xFFFFFFFF, 1);
			g.pose().pushMatrix(); // a little pen
			g.pose().translate(bx + cs, by);
			g.pose().rotate((float) Math.toRadians(-45));
			g.fill(0, -2, cs * 3, 2, 0xFFE8E8F0);
			g.fill(cs * 3, -2, cs * 3 + 3, 2, 0xFFFF6FA8);
			g.fill(-3, -1, 0, 1, brush);
			g.pose().popMatrix();
		}
		// palette: the colours of the picture, the one in use is big
		int px1 = x0 + cw + gap;
		int[] colours = {0xFFFFF4A0, 0xFFFFD25A, 0xFFE0A000, 0xFF8A5A00, 0xFF4CB82C, 0xFF2E6A10, 0xFFFF3B3B, 0xFF5A3418};
		for (int i = 0; i < colours.length; i++) {
			int sy = y0 + i * (cw / colours.length);
			int sz = cw / colours.length - 3;
			g.fill(px1 + (pal - sz) / 2, sy, px1 + (pal + sz) / 2, sy + sz, colours[i]);
		}
		g.fill(px1 - 2, y0 + cw + 6, px1 + pal + 2, y0 + cw + 6 + pal / 2, brush);
		// the finished item: pops out with light when the picture is done
		float pop = ease((p - 0.72f) * 5);
		int rx = px1 + pal + gap, ry = y0;
		if (pop > 0) {
			float rcx = rx + cw / 2f, rcy = ry + cw / 2f;
			g.pose().pushMatrix();
			g.pose().translate(rcx, rcy);
			g.pose().rotate(t * 0.5f);
			tex(g, RAYS, 0, 0, cw * 2.2f * pop, cw * 2.2f * pop, 0xFFE08A, 0.35f * f);
			g.pose().popMatrix();
			tex(g, GLOW, rcx, rcy, cw * 1.8f * pop, cw * 1.8f * pop, 0xFFD25A, 0.55f * f);
			float bob = (float) Math.sin(t * 3) * cs * 0.4f;
			int big = Math.round(cw * (0.85f + 0.15f * pop) / 16f);
			int ox = Math.round(rcx - big * 8), oy = Math.round(rcy - big * 8 + bob);
			for (int i = 0; i < 256; i++)
				if ((px[i] >>> 24) > 0) g.fill(ox + (i % 16) * big, oy + (i / 16) * big, ox + (i % 16 + 1) * big, oy + (i / 16 + 1) * big, px[i] | 0xFF000000);
			bigText(g, tr("packmixer.trailer.studio_live"), rcx, ry + cw + 8, 1.2f, 0xFFE08A, f * pop, false);
		} else { // still empty: a dotted frame where the result will be
			for (int i = 0; i < cw; i += 6) {
				g.fill(rx + i, ry, rx + i + 3, ry + 1, 0x50FFFFFF);
				g.fill(rx + i, ry + cw - 1, rx + i + 3, ry + cw, 0x50FFFFFF);
				g.fill(rx, ry + i, rx + 1, ry + i + 3, 0x50FFFFFF);
				g.fill(rx + cw - 1, ry + i, rx + cw, ry + i + 3, 0x50FFFFFF);
			}
		}
	}

	private static final int[] TRAILER_COLOURS = {0xFF5AE0, 0x4FD8FF, 0x5CFF8A, 0xFFE05A, 0xFF4A4A, 0xC86BFF};
	private static final String[] TRAILER_COLOUR_NAMES = {"pink", "cyan", "green", "yellow", "red", "purple"};

	/** Crystal Glow: the real end crystal (Minecraft's own renderer) with its core glowing, the colour changing. */
	private void sceneCrystal(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		float lt = t - sceneStart;
		int k = (int) (lt / 0.85f) % TRAILER_COLOURS.length;
		int rgb = TRAILER_COLOURS[k];
		CrystalGlow.trailerColor = rgb;
		if (f < 0.05f) return;
		int stage = bottom - top;
		int bw = Math.min(W / 2, (int) (stage * 1.2f)), bh = stage - 14;
		int x = W / 2 - bw / 2, y = top;
		float cx = W / 2f, cy = y + bh * 0.48f;
		float switchFlash = clamp(1 - (lt % 0.85f) / 0.25f);
		tex(g, GLOW, cx, cy, bh * 1.6f, bh * 1.3f, rgb, (0.5f + 0.25f * switchFlash) * f);
		tex(g, GLOW, cx, y + bh * 0.92f, bh * 1.4f, bh * 0.22f, rgb, 0.6f * f); // light on the floor
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate(-t * 0.3f);
		tex(g, RAYS, 0, 0, bh * 1.5f, bh * 1.5f, rgb, 0.18f * f);
		g.pose().popMatrix();
		if (!SettingsPreviews.crystal3d(g, x, y, bw, bh, 1.55f)) {
			tex(g, GLOW, cx, cy, bh * 0.4f, bh * 0.4f, rgb, f);
		}
		String name = tr("packmixer.crystal_glow.color." + TRAILER_COLOUR_NAMES[k]);
		bigText(g, name, cx, y + bh + 2, 1.3f, rgb, f, false);
		// the colours as little dots, the one shown is bigger
		int n = TRAILER_COLOURS.length, dx = 12;
		for (int i = 0; i < n; i++) {
			float ddx = cx - (n - 1) * dx / 2f + i * dx;
			float sz = i == k ? 9 : 5;
			if (i == k) tex(g, GLOW, ddx, y + bh + 20, 22, 22, TRAILER_COLOURS[i], 0.7f * f);
			g.fill(Math.round(ddx - sz / 2), Math.round(y + bh + 20 - sz / 2), Math.round(ddx + sz / 2), Math.round(y + bh + 20 + sz / 2),
					(int) (f * 255) << 24 | TRAILER_COLOURS[i]);
		}
	}

	static final net.minecraft.resources.Identifier NOTE = fx("note");

	/** The trailer itself: a record turning, an equalizer to the music, notes floating up. */
	private void sceneMusic(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		float e = ease(p * 3);
		int stage = bottom - top;
		float r = Math.min(stage * 0.42f, W * 0.14f) * e;
		float cx = W / 2f - r * 1.3f, cy = top + stage / 2f;
		// the record
		tex(g, GLOW, cx, cy, r * 3.2f, r * 3.2f, 0x8A5CFF, 0.5f * f);
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate(t * 2.2f);
		int ri = Math.round(r);
		for (int y = -ri; y <= ri; y++) { // a round black disc with grooves
			int half = (int) Math.sqrt(Math.max(0, r * r - y * y));
			g.fill(-half, y, half, y + 1, (int) (f * 255) << 24 | (Math.abs(y) % 4 == 0 ? 0x24202E : 0x14121C));
		}
		int lab = Math.max(2, ri / 3);
		for (int y = -lab; y <= lab; y++) {
			int half = (int) Math.sqrt(Math.max(0, lab * lab - y * y));
			g.fill(-half, y, half, y + 1, (int) (f * 255) << 24 | (y < 0 ? 0xFF6FD8 : 0xB98CFF));
		}
		g.fill(-1, -1, 1, 1, 0xFF000000);
		g.fill(-ri / 2, -ri / 8, -ri / 2 + 2, ri / 8, 0x40FFFFFF); // light on the record
		g.pose().popMatrix();
		// equalizer
		int bars = 14, bw = Math.max(3, (int) (r * 0.18f)), gap = Math.max(2, bw / 2);
		float ex = W / 2f + r * 0.2f, base = cy + r * 0.8f;
		for (int i = 0; i < bars; i++) {
			float v = 0.25f + 0.75f * Math.abs((float) (Math.sin(t * 5.3 + i * 0.7) * 0.6 + Math.sin(t * 8.1 + i * 1.9) * 0.4));
			int h = Math.round(r * 1.6f * v * e);
			int x = Math.round(ex + i * (bw + gap));
			int c = Ui.mix(0xFF6FD8FF, 0xFFB98CFF, i / (float) bars);
			tex(g, GLOW, x + bw / 2f, base - h / 2f, bw * 3, h + 10, c & 0xFFFFFF, 0.35f * f);
			g.fill(x, Math.round(base) - h, x + bw, Math.round(base), (int) (f * 255) << 24 | (c & 0xFFFFFF));
		}
		// notes floating up
		for (int i = 0; i < 10; i++) {
			float ph = (i * 0.173f + (t - sceneStart) * 0.35f) % 1f;
			float nx = cx + ((i * 37 % 100) / 100f - 0.3f) * r * 4.5f + (float) Math.sin(t * 2 + i) * 6;
			float ny = base - ph * stage * 0.9f;
			tex(g, NOTE, nx, ny, r * 0.3f, r * 0.3f, i % 2 == 0 ? 0xFFB0F0 : 0x9AD8FF, f * (float) Math.sin(ph * Math.PI));
		}
	}

	/** Pop Chams: the neon outline of a player appears (the pop) and slowly fades, in its colours. */
	private final Ui.Icon totem = new Ui.Icon(Items.TOTEM_OF_UNDYING);

	/** Pop Chams: a player pops a totem, a neon outline flashes round him and slowly fades, the colour changes. */
	private void sceneChams(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int stage = bottom - top;
		float lt = t - sceneStart;
		int k = (int) (lt / 1.8f) % PopChams.COLORS.length;
		float q = (lt % 1.8f) / 1.8f;
		float glow = q < 0.06f ? q / 0.06f : (float) Math.pow(1 - (q - 0.06f) / 0.94f, 1.6);
		int col = PopChams.COLORS[k] & 0xFFFFFF;
		float u = (stage - 10) / 32f;
		float cx = W / 2f, y0 = top + 6;
		tex(g, GLOW, cx, y0 + 16 * u, 26 * u, 40 * u, col, 0.55f * f * glow);
		// head, body, arms, legs (like a skin): dark, a neon line round each
		float[][] parts = {{-4, 0, 8, 8}, {-4, 8, 8, 12}, {-8, 8, 4, 12}, {4, 8, 4, 12}, {-4, 20, 4, 12}, {0, 20, 4, 12}};
		int lw = Math.max(1, Math.round(u * 0.6f)), a = (int) (glow * f * 255);
		for (float[] b : parts) {
			int x0 = Math.round(cx + b[0] * u), y = Math.round(y0 + b[1] * u), x1 = Math.round(cx + (b[0] + b[2]) * u), y1 = Math.round(y0 + (b[1] + b[3]) * u);
			g.fill(x0, y, x1, y1, (int) (f * 255) << 24 | 0x1A1824);
			g.fill(x0, y, x1, y + Math.max(1, Math.round(u * 0.5f)), (int) (f * 255) << 24 | 0x2A2836);
			if (a > 2) {
				g.fill(x0 - lw, y - lw, x1 + lw, y, a << 24 | col);
				g.fill(x0 - lw, y1, x1 + lw, y1 + lw, a << 24 | col);
				g.fill(x0 - lw, y, x0, y1, a << 24 | col);
				g.fill(x1, y, x1 + lw, y1, a << 24 | col);
			}
		}
		// eyes
		g.fill(Math.round(cx - 3 * u), Math.round(y0 + 4 * u), Math.round(cx - 1 * u), Math.round(y0 + 5 * u), (int) (f * 255) << 24 | 0xEDEDF5);
		g.fill(Math.round(cx + 1 * u), Math.round(y0 + 4 * u), Math.round(cx + 3 * u), Math.round(y0 + 5 * u), (int) (f * 255) << 24 | 0xEDEDF5);
		// the totem pops up in front of him, sparks fly off
		if (q < 0.45f) {
			float e = q / 0.45f;
			int s = Math.round(u * (10 + 16 * ease(e)));
			g.nextStratum();
			g.pose().pushMatrix();
			g.pose().translate(cx, y0 + (14 - 6 * ease(e)) * u);
			Ui.item(g, totem, -s / 2, -s / 2, s);
			g.pose().popMatrix();
			for (int i = 0; i < 14; i++) {
				double ang = i * 2.4 + k;
				float d = ease(e) * u * (10 + i % 4 * 3);
				tex(g, TWINKLE, cx + (float) Math.cos(ang) * d, y0 + 14 * u + (float) Math.sin(ang) * d * 0.8f, u * 2.2f, u * 2.2f, i % 2 == 0 ? 0xFFE05A : 0x7CFF6A, (1 - e) * f);
			}
		}
		// the colours to choose from
		int n = PopChams.COLORS.length, dot = Math.max(6, Math.round(u * 1.6f));
		int dx = Math.round(cx + 13 * u);
		for (int i = 0; i < n; i++) {
			int yy = Math.round(y0 + 6 * u + i * (dot + 6));
			g.fill(dx, yy, dx + dot, yy + dot, (int) (f * 255) << 24 | (PopChams.COLORS[i] & 0xFFFFFF));
			if (i == k) {
				g.fill(dx - 2, yy - 2, dx + dot + 2, yy - 1, (int) (f * 255) << 24 | 0xFFFFFF);
				g.fill(dx - 2, yy + dot + 1, dx + dot + 2, yy + dot + 2, (int) (f * 255) << 24 | 0xFFFFFF);
				g.fill(dx - 2, yy - 2, dx - 1, yy + dot + 2, (int) (f * 255) << 24 | 0xFFFFFF);
				g.fill(dx + dot + 1, yy - 2, dx + dot + 2, yy + dot + 2, (int) (f * 255) << 24 | 0xFFFFFF);
			}
		}
	}

	private static final String[] FX_SHOTS = {"dragon_aura", "domain", "thunder_aura", "flame_pillars", "void_aura", "sakura", "demon", "waves"};

	/** The 3D effects: real pictures from the game sliding past, the one in the middle big with its name. */
	private void sceneFx3d(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int stage = bottom - top;
		int ch = stage - 18, cw = ch * 4 / 3;
		if (cw > W * 0.42f) {
			cw = (int) (W * 0.42f);
			ch = cw * 3 / 4;
		}
		float lt = t - sceneStart, pos = lt / 1.2f, e = ease(p * 3);
		int n = FX_SHOTS.length;
		java.util.List<float[]> order = new java.util.ArrayList<>();
		for (int i = 0; i < n; i++) {
			float d = ((i - pos) % n + n + n / 2f) % n - n / 2f;
			if (Math.abs(d) < 2.6f) order.add(new float[]{d, i});
		}
		order.sort((a, b) -> Float.compare(Math.abs(b[0]), Math.abs(a[0])));
		float cy = top + ch / 2f + 2;
		tex(g, GLOW, W / 2f, cy, cw * 1.6f, ch * 1.4f, 0xB98CFF, 0.35f * f);
		for (float[] o : order) {
			float d = o[0], ad = Math.min(Math.abs(d), 2f);
			float s = (1 - 0.3f * ad) * e;
			float x = W / 2f + d * cw * 0.74f;
			int w = Math.round(cw * s), h = Math.round(ch * s);
			if (w < 2) continue;
			int x0 = Math.round(x - w / 2f), y0 = Math.round(cy - h / 2f);
			int b = Math.round(255 * (1 - 0.5f * Math.min(1, ad)));
			g.nextStratum();
			g.fill(x0 - 3, y0 - 3, x0 + w + 3, y0 + h + 3, (int) (f * 255) << 24 | (ad < 0.5f ? 0xD9A8FF : 0x3A2A5A));
			g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, shot("fx_" + FX_SHOTS[(int) o[1]]),
					x0, y0, 0f, 0f, w, h, 256, 192, 256, 192, (int) (f * 255) << 24 | b << 16 | b << 8 | b);
		}
		int cur = Math.round(pos) % n;
		g.nextStratum();
		bigText(g, tr("packmixer.hat.fx_" + FX_SHOTS[cur]), W / 2f, cy + ch / 2f + 6, 1.3f, 0xFFE8A0, f * e, false);
	}

	/** The phone: the real phone screen rises in the middle, messages and a call pop up next to it. */
	private void scenePhone(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		var pc = de.testo.packmixer.phone.mc.PhoneClient.get();
		int stage = bottom - top, lh = 360, lw = 180;
		float sc = stage / (float) lh, e = ease(p * 3), lt = t - sceneStart;
		float cx = W / 2f, y0 = top + (1 - e) * stage * 0.35f + (float) Math.sin(lt * 1.6f) * 2;
		tex(g, GLOW, cx, top + stage / 2f, lw * sc * 2.6f, stage * 1.3f, 0x5AC8FF, 0.45f * f);
		tex(g, GLOW, cx, top + stage * 0.9f, lw * sc * 1.6f, stage * 0.3f, 0x30D158, 0.35f * f);
		if (pc != null) {
			pc.ui().home();
			g.nextStratum();
			g.pose().pushMatrix();
			g.pose().translate(cx - lw * sc / 2f, y0);
			g.pose().scale(sc, sc);
			pc.ui().render(new de.testo.packmixer.phone.mc.McGfx(g, this.font), lw, lh, -10_000, -10_000, System.currentTimeMillis());
			g.pose().popMatrix();
		}
		// what happens on it, popping up left and right, one after the other (and again while waiting)
		String[][] pops = {{tr("packmixer.trailer.phone_sms"), "L", "0A84FF"}, {tr("packmixer.trailer.phone_photo"), "R", "30D158"},
				{tr("packmixer.trailer.phone_call"), "L", "30D158"}, {tr("packmixer.trailer.phone_crypt"), "R", "FF9F0A"}};
		for (int i = 0; i < pops.length; i++) {
			float q = ((lt * 0.42f) - i * 0.28f) % 1.4f;
			if (q < 0 || q > 1) continue;
			float a = Math.min(1, Math.min(q * 6, (1 - q) * 4)) * f;
			String s = pops[i][0];
			boolean left = pops[i][1].equals("L");
			int col = Integer.parseInt(pops[i][2], 16);
			int bw = UiKit.width(UiKit.F.B, s) + 20, bh = 17;
			float bx = left ? cx - lw * sc / 2f - 16 - bw + (1 - ease(q * 5)) * 20 : cx + lw * sc / 2f + 16 - (1 - ease(q * 5)) * 20;
			float by = top + stage * (0.22f + 0.17f * i);
			int al = (int) (a * 255);
			g.nextStratum();
			tex(g, GLOW, bx + bw / 2f, by + bh / 2f, bw * 1.6f, bh * 3, col, 0.35f * a);
			UiKit.round(g, Math.round(bx), Math.round(by), bw, bh, 5, al << 24 | 0x1C1C1E);
			UiKit.round(g, Math.round(bx) + 4, Math.round(by) + 4, 3, bh - 8, 1, al << 24 | col);
			UiKit.text(g, UiKit.F.B, s, Math.round(bx + 12), by + bh / 2f, al << 24 | 0xFFFFFF);
		}
	}

	/** The Doom pack's sky: a green storm, the vortex turning above, the eclipsed moon, lightning now and then. */
	private void sceneDoomSky(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		int x0 = (int) (W * 0.12f), x1 = W - x0, y0 = top, y1 = bottom;
		if (f < 0.05f) return;
		float lt = t - sceneStart;
		int hy = y0 + (y1 - y0) * 3 / 4;
		g.fillGradient(x0, y0, x1, (y0 + hy) / 2, 0xFF030A06, 0xFF0A2A14);
		g.fillGradient(x0, (y0 + hy) / 2, x1, hy, 0xFF0A2A14, 0xFF1C5A2C);
		g.enableScissor(x0, y0, x1, y1);
		float vx = (x0 + x1) / 2f, vy = y0 + (hy - y0) * 0.32f, vr = (y1 - y0) * 0.9f;
		g.pose().pushMatrix();
		g.pose().translate(vx, vy);
		g.pose().rotate(lt * 0.5f);
		tex(g, RAYS, 0, 0, vr * 2.2f, vr * 1.2f, 0x3CFF7A, 0.32f * f);
		g.pose().rotate(-lt * 1.2f);
		tex(g, RAYS, 0, 0, vr * 1.4f, vr * 0.8f, 0x9BFFB8, 0.22f * f);
		g.pose().popMatrix();
		tex(g, GLOW, vx, vy, vr * 0.7f, vr * 0.45f, 0x2CFF6A, 0.5f * f);
		// eclipsed moon: a black disc with a green ring of light
		float mx = x0 + (x1 - x0) * 0.78f, my = y0 + (hy - y0) * 0.3f, mr = (y1 - y0) * 0.1f;
		tex(g, GLOW, mx, my, mr * 5, mr * 5, 0x4CFF8A, 0.6f * f);
		for (int yy = -Math.round(mr); yy <= Math.round(mr); yy++) {
			int half = (int) Math.round(Math.sqrt(Math.max(0, mr * mr - yy * yy)));
			g.fill(Math.round(mx) - half, Math.round(my) + yy, Math.round(mx) + half, Math.round(my) + yy + 1, (int) (f * 255) << 24 | 0x020403);
		}
		// rain
		for (int i = 0; i < 70; i++) {
			float rx = x0 + ((i * 7919 + lt * 260 * (1 + i % 3 * 0.2f)) % (x1 - x0)), ry = y0 + ((i * 104729 + lt * 420) % (y1 - y0));
			g.fill(Math.round(rx), Math.round(ry), Math.round(rx) + 1, Math.round(ry) + 5, (int) (0x50 * f) << 24 | 0x9BE8B0);
		}
		// lightning now and then
		float lq = (lt % 2.3f);
		if (lq < 0.18f) {
			float a = 1 - lq / 0.18f;
			g.fill(x0, y0, x1, y1, (int) (a * 0x50 * f) << 24 | 0xC8FFD8);
			float lx = x0 + (x1 - x0) * (0.25f + 0.5f * (((int) (lt / 2.3f)) * 0.618f % 1f)), ly = y0;
			java.util.Random r = new java.util.Random((long) (lt / 2.3f) * 31 + 7);
			while (ly < hy) {
				float nx = lx + (r.nextFloat() - 0.5f) * 14, ny = ly + 6 + r.nextFloat() * 6;
				for (int k = 0; k < 6; k++) {
					int px = Math.round(lx + (nx - lx) * k / 6f), py = Math.round(ly + (ny - ly) * k / 6f);
					g.fill(px - 1, py, px + 1, py + 2, (int) (a * f * 255) << 24 | 0xE8FFF0);
				}
				lx = nx;
				ly = ny;
			}
		}
		g.disableScissor();
		for (int x = x0; x < x1; x++) {
			double m = Math.sin(x * 0.021) * 10 + Math.sin(x * 0.057 + 1) * 6 + Math.sin(x * 0.11) * 3;
			g.fill(x, (int) (hy - 14 - m), x + 1, y1, 0xFF020604);
		}
		Ice.frame(g, x0 - 2, y0 - 2, x1 + 2, y1 + 2, Ice.FRAME, 2);
		if (f < 1) g.fill(x0, y0, x1, y1, (int) ((1 - f) * 255) << 24 | 0x0B0816);
	}

	private final java.util.List<net.minecraft.resources.Identifier> xmasTex = new java.util.ArrayList<>();

	/** The christmas totem: all 8 eye colours in a row, bobbing, with a soft light behind them. */
	private void sceneXmasTotem(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		if (xmasTex.isEmpty()) {
			for (int i = 0; i < BuiltinPacks.XMAS_TOTEM_NAMES.length; i++) {
				net.minecraft.resources.Identifier id = null;
				try (java.io.InputStream in = java.nio.file.Files.newInputStream(PackMixerConfig.packsDir()
						.resolve(BuiltinPacks.XMAS_TOTEM + BuiltinPacks.XMAS_TOTEM_NAMES[i] + "/pack.png"))) {
					var img = com.mojang.blaze3d.platform.NativeImage.read(in);
					id = net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "trailer/xmas" + i);
					net.minecraft.client.Minecraft.getInstance().getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(() -> "xmas", img));
				} catch (Exception ignored) {
				}
				xmasTex.add(id);
			}
		}
		int n = xmasTex.size(), stage = bottom - top;
		int size = Math.min((int) (W * 0.8f / n), stage - 24);
		int x0 = W / 2 - n * size / 2;
		for (int i = 0; i < n; i++) {
			float e = ease((p - 0.05f * i) * 5);
			if (e <= 0 || xmasTex.get(i) == null) continue;
			float bob = (float) Math.sin(t * 2.2 + i * 0.7) * size * 0.05f;
			int cx = x0 + i * size + size / 2, cy = (int) (top + stage / 2f - 8 + bob + (1 - e) * 20);
			tex(g, GLOW, cx, cy, size * 1.6f, size * 1.6f, BuiltinPacks.XMAS_TOTEM_EYES[i], 0.45f * f * e);
			int s2 = Math.round(size * 0.86f);
			g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, xmasTex.get(i), cx - s2 / 2, cy - s2 / 2, 0f, 0f, s2, s2, 16, 16, 16, 16,
					(int) (f * e * 255) << 24 | 0xFFFFFF);
			String nm = BuiltinPacks.XMAS_TOTEM_NAMES[i];
			UiKit.center(g, UiKit.F.B, nm, cx, cy + s2 / 2 + 4 + 4, (int) (f * e * 255) << 24 | 0xE8DCFF);
		}
	}

	/** No Hotbar Dropping: Q is pressed on every slot, nothing leaves the hotbar. */
	private void sceneHotbar(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int n = bar.length;
		int slot = (int) Math.min(40, Math.min(W * 0.07f, (bottom - top) * 0.32f));
		int x0 = W / 2 - slot * n / 2, y0 = (top + bottom) / 2 - slot / 2;
		tex(g, GLOW, W / 2f, y0 + slot / 2f, slot * n * 1.4f, slot * 3, 0x8A5CFF, 0.5f * f);
		Ice.card(g, x0 - 4, y0 - 4, x0 + slot * n + 4, y0 + slot + 4, 0.3f, 13);
		float steps = pLoop * 5;
		int sel = Math.min(n - 1, (int) steps * 2 % n);
		float inSel = steps % 1;
		for (int i = 0; i < n; i++) {
			int sx = x0 + i * slot;
			g.fill(sx + 1, y0 + 1, sx + slot - 1, y0 + slot - 1, i == sel ? 0x60FFFFFF : 0x30000000);
			if (i == sel) Ice.frame(g, sx, y0, sx + slot, y0 + slot, 0xFFFFFFFF, 1);
		}
		for (int i = 0; i < n; i++) {
			int sx = x0 + i * slot;
			float shake = 0, lift = 0;
			if (i == sel && inSel > 0.4f) { // tries to fly out, then snaps back
				float q = clamp((inSel - 0.4f) * 3);
				lift = (float) Math.sin(q * Math.PI) * slot * 0.35f;
				shake = (float) Math.sin(t * 70) * 1.5f * (1 - q);
			}
			g.pose().pushMatrix();
			g.pose().translate(sx + 4 + shake, y0 + 4 - lift);
			Ui.item(g, bar[i], 0, 0, slot - 8);
			g.pose().popMatrix();
		}
		if (inSel > 0.4f) {
			g.nextStratum();
			int kx = x0 + sel * slot + slot / 2 - 7, ky = y0 - 24;
			Ice.pill(g, kx, ky, kx + 14, ky + 14, 1, true, 3);
			g.text(this.font, "Q", kx + 5, ky + 3, 0xFFFFFFFF, true);
			float q = clamp((inSel - 0.4f) * 4);
			int bs = (int) (slot * 0.5f);
			Ui.item(g, barrier, x0 + sel * slot + slot - bs + 2, y0 + slot - bs + 2, bs);
			tex(g, GLOW, x0 + sel * slot + slot / 2f, y0 + slot / 2f, slot * 2, slot * 2, 0xFF4A4A, 0.45f * q * f);
			bigText(g, tr("packmixer.trailer.hotbar_kept"), W / 2f, y0 + slot + 14, 1.3f, 0xFFD25A, f, false);
		}
	}

	private void sceneMods(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		float e = ease(p * 3);
		if (f < 0.05f) return;
		int ph = Math.min(bottom - top, 250), pw = (int) Math.min(W * 0.62f, ph * 2.1f);
		int x0 = W / 2 - pw / 2, y0 = (int) (top + (1 - e) * 20);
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
			UiKit.center(g, UiKit.F.B, name, cx + cw / 2, cy + ch - 10, (int) (ci * 255) << 24 | 0xFFFFFF);
		}
	}

	private void sceneEffects(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		String[] types = {"SHOCKWAVE", "PORTAL", "LIGHTNING", "SHATTER", "GALAXY", "SUPERNOVA"};
		int k = (int) (pLoop * types.length) % types.length;
		fx.type = types[k];
		fx.rainbow = k == types.length - 1;
		fx.color = new int[]{0xB48CFF, 0xFF6FD8, 0x6FE3F2, 0x8FE3FF, 0xC77DFF, 0xFFD86B}[k];
		if (f < 0.05f) return;
		int bh = Math.min(bottom - top - 20, 250), bw = (int) Math.min(W * 0.55f, bh * 1.8f);
		int x = W / 2 - bw / 2, y = top;
		Ice.card(g, x - 3, y - 3, x + bw + 3, y + bh + 3, 0.6f, 9);
		float local = (pLoop * types.length % 1f) * 1.25f; // each shape plays once (then the next, round and round)
		g.enableScissor(x, y, x + bw, y + bh);
		SettingsPreviews.effect(g, x, y, bw, bh, fx, local * 1.1f);
		g.disableScissor();
		String name = tr("packmixer.fx.type." + types[k].toLowerCase(java.util.Locale.ROOT));
		bigText(g, name, W / 2f, y + bh + 10, 1.5f, 0xFFFFFF, f, false);
	}

	private void sceneLoot(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int bh = Math.min(bottom - top - 22, 210), bw = (int) Math.min(W * 0.36f, bh * 1.45f);
		int gap = 16, x = W / 2 - bw - gap / 2, y = top;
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
	private void sceneSky(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		int x0 = (int) (W * 0.12f), x1 = W - x0, y0 = top, y1 = bottom;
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
		// darken while fading
		if (f < 1) g.fill(x0, y0, x1, y1, (int) ((1 - f) * 255) << 24 | 0x0B0816);
	}

	// ------------------------------------------------------------------ 1.16.8

	/** Pets: all six turning, popping in one after the other, a name over each, a soft light under them. */
	private void scenePets(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		java.util.List<String> ids = Pets.IDS;
		int n = ids.size(), stage = bottom - top;
		int size = Math.min((int) (W * 0.84f / n), stage - 30);
		int x0 = W / 2 - n * size / 2;
		int[] col = {0xFFC870, 0xB878FF, 0xFF8A3A, 0x8FE8FF, 0xC86BFF, 0xFFC0D8, 0xE99442};
		for (int i = 0; i < n; i++) {
			float e = ease((p - 0.06f * i) * 4.5f);
			if (e <= 0) continue;
			float bob = (float) Math.sin(t * 2.4 + i * 0.9) * size * 0.04f;
			int cx = x0 + i * size + size / 2, cy = (int) (top + 14 + (stage - 14) / 2f + bob + (1 - e) * 26);
			tex(g, GLOW, cx, cy + size * 0.32f, size * 1.4f, size * 0.5f, col[i], 0.55f * f * e);
			tex(g, GLOW, cx, cy, size * 1.3f, size * 1.3f, col[i], 0.22f * f * e);
			int s2 = Math.round(size * 0.92f * (0.85f + 0.15f * e));
			Ui.cosmetic(g, null, ids.get(i), cx - s2 / 2, cy - s2 / 2, s2);
			String nm = tr("packmixer.hat." + ids.get(i));
			UiKit.center(g, UiKit.F.B, nm, cx, cy - s2 / 2 - 6 + 4, (int) (f * e * 255) << 24 | 0xFFFFFF);
		}
	}

	/** Mantles: a carousel turning in the light, the one in front big with its name. */
	private void sceneMantles(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		java.util.List<String> ids = Cosmetics.Slot.MANTLE.items.subList(1, Math.min(8, Cosmetics.Slot.MANTLE.items.size()));
		int n = ids.size(), stage = bottom - top;
		float R = Math.min(W * 0.36f, stage * 1.1f), cx = W / 2f, cy = top + stage * 0.5f;
		float e = ease(p * 2.5f), turn = (t - sceneStart) * 0.55f;
		java.util.List<float[]> order = new java.util.ArrayList<>();
		for (int i = 0; i < n; i++) {
			double a = turn + i * Math.PI * 2 / n;
			order.add(new float[]{(float) Math.sin(a), (float) Math.cos(a), i});
		}
		order.sort((a, b) -> Float.compare(a[1], b[1])); // far ones first
		int front = (int) order.get(order.size() - 1)[2];
		tex(g, GLOW, cx, cy + stage * 0.28f, R * 1.6f, stage * 0.25f, 0x8A5CFF, 0.5f * f);
		for (float[] o : order) {
			float depth = (o[1] + 1) / 2;
			float sz = stage * (0.3f + 0.5f * depth * depth) * e;
			float x = cx + o[0] * R * e, y = cy - sz / 2 + (1 - depth) * -stage * 0.06f;
			if (depth > 0.85f) tex(g, GLOW, x, y + sz / 2, sz * 1.4f, sz * 1.4f, 0xFF9BEA, 0.35f * f * (depth - 0.85f) / 0.15f);
			g.nextStratum();
			Ui.cosmetic(g, null, ids.get((int) o[2]), Math.round(x - sz / 2), Math.round(y), Math.max(1, Math.round(sz)));
			if (depth < 0.6f) g.fill(Math.round(x - sz / 2), Math.round(y), Math.round(x + sz / 2), Math.round(y + sz), (int) ((0.6f - depth) * 0.9f * 255) << 24 | 0x0A0818);
		}
		g.nextStratum();
		bigText(g, tr("packmixer.hat." + ids.get(front)), cx, bottom - 10, 1.4f, 0xFFE8A0, f * e, false);
	}

	/** Doom hood and mantle: big, turning, in a green storm that swirls behind them. */
	private void sceneDoom(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int stage = bottom - top;
		float cx = W / 2f, cy = top + stage / 2f, lt = t - sceneStart;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate(lt * 0.6f);
		tex(g, RAYS, 0, 0, stage * 2.2f, stage * 2.2f, 0x3CFF7A, 0.22f * f);
		g.pose().rotate(-lt * 1.3f);
		tex(g, RAYS, 0, 0, stage * 1.5f, stage * 1.5f, 0x9BFFB8, 0.16f * f);
		g.pose().popMatrix();
		tex(g, GLOW, cx, cy, stage * 1.8f, stage * 1.3f, 0x1FD45A, 0.35f * f);
		String[] ids = {"hd_hood", "doom_mantle"};
		for (int i = 0; i < 2; i++) {
			float e = ease((p - 0.12f * i) * 3.5f);
			if (e <= 0) continue;
			int s = Math.round(stage * 0.86f * (0.7f + 0.3f * e));
			float x = cx + (i == 0 ? -1 : 1) * stage * 0.52f, bob = (float) Math.sin(lt * 1.8f + i * 1.7f) * 3;
			tex(g, GLOW, x, cy + s * 0.36f, s * 1.1f, s * 0.3f, 0x3CFF7A, 0.5f * f * e);
			g.nextStratum();
			Ui.cosmetic(g, null, ids[i], Math.round(x - s / 2f), Math.round(cy - s / 2f + bob + (1 - e) * 24), s);
		}
		// green sparks rising
		for (int i = 0; i < 18; i++) {
			float ph = (lt * 0.35f + i * 0.137f) % 1f;
			float sx = cx + (float) Math.sin(i * 2.3f) * stage * 1.1f, sy = bottom - ph * stage;
			tex(g, TWINKLE, sx, sy, 8, 8, 0x7CFF9A, f * (1 - ph) * 0.9f);
		}
	}

	/** Helmets, masks, eyes and leg items popping in as a wall of turning pictures, a light running over them. */
	private void sceneGear(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		java.util.List<String> ids = new java.util.ArrayList<>();
		for (String s : Cosmetics.Slot.HEAD.items) if (ids.size() < 6) ids.add(s);
		for (String s : Cosmetics.Slot.FACE.items) if ((s.startsWith("face_") || s.startsWith("eyes_")) && ids.size() < 12) ids.add(s);
		for (String s : Cosmetics.Slot.LEG.items) if (ids.size() < 18) ids.add(s);
		int cols = 6, rows = (ids.size() + cols - 1) / cols, stage = bottom - top;
		int cell = Math.min((int) (W * 0.72f / cols), (stage - 6) / rows);
		int x0 = W / 2 - cols * cell / 2, y0 = top + (stage - rows * cell) / 2;
		float sweep = ((t - sceneStart) * 0.45f) % 1.4f;
		for (int i = 0; i < ids.size(); i++) {
			int r = i / cols, c = i % cols;
			float e = ease((p - 0.03f * i) * 5);
			if (e <= 0) continue;
			int x = x0 + c * cell, y = y0 + r * cell + Math.round((1 - e) * 12);
			float lit = clamp(1 - Math.abs(sweep - (c + r * 0.5f) / cols) * 4);
			Ice.card(g, x + 2, y + 2, x + cell - 2, y + cell - 2, lit, i * 17 + 5);
			if (lit > 0) tex(g, GLOW, x + cell / 2f, y + cell / 2f, cell * 1.5f, cell * 1.5f, 0xFF9BEA, 0.35f * lit * f);
			g.nextStratum();
			int s = Math.round((cell - 8) * (0.8f + 0.2f * e));
			Ui.cosmetic(g, null, ids.get(i), x + (cell - s) / 2, y + (cell - s) / 2, s);
		}
	}

	private final java.util.Map<String, net.minecraft.resources.Identifier> packTex = new java.util.HashMap<>();

	/** The picture of a built-in pack (its pack.png), or null if it is not made yet. */
	private net.minecraft.resources.Identifier packPicture(String name) {
		if (packTex.containsKey(name)) return packTex.get(name);
		net.minecraft.resources.Identifier id = null;
		java.nio.file.Path png = PackMixerConfig.packsDir().resolve(name).resolve("pack.png");
		if (java.nio.file.Files.isRegularFile(png)) try (java.io.InputStream in = java.nio.file.Files.newInputStream(png)) {
			var img = com.mojang.blaze3d.platform.NativeImage.read(in);
			id = net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "trailer/pack" + packTex.size());
			net.minecraft.client.Minecraft.getInstance().getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(() -> "pack", img));
		} catch (Exception ignored) {
			id = null;
		}
		packTex.put(name, id);
		return id;
	}

	/** The V4 and Christmas V4 packs: their pictures flip in, in two rows, each with its colour as light. */
	private void scenePacks(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		java.util.List<V1Packs.V1> packs = new java.util.ArrayList<>();
		for (V1Packs.V1 v : V1Packs.PACKS) if (v.name().contains(" V4 ")) packs.add(v);
		if (packs.isEmpty()) return;
		int cols = (packs.size() + 1) / 2, stage = bottom - top;
		int cell = Math.min((int) (W * 0.8f / cols), (stage - 4) / 2);
		int x0 = W / 2 - cols * cell / 2, y0 = top + (stage - cell * 2) / 2;
		for (int i = 0; i < packs.size(); i++) {
			V1Packs.V1 v = packs.get(i);
			int r = i / cols, c = i % cols;
			float e = ease((p - 0.05f * i) * 4);
			if (e <= 0) continue;
			int cx = x0 + c * cell + cell / 2, cy = y0 + r * cell + cell / 2 - 4;
			float bob = (float) Math.sin(t * 2 + i) * 1.5f;
			int s = Math.round((cell - 18) * e);
			tex(g, GLOW, cx, cy, cell * 1.3f, cell * 1.3f, v.eye(), 0.4f * f * e);
			g.pose().pushMatrix();
			g.pose().translate(cx, cy + bob);
			g.pose().scale(Math.max(0.05f, (float) Math.cos((1 - e) * Math.PI / 2)), 1); // flips in
			net.minecraft.resources.Identifier pic = packPicture(v.name());
			if (pic != null) g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, pic, -s / 2, -s / 2, 0f, 0f, s, s, 16, 16, 16, 16, (int) (f * 255) << 24 | 0xFFFFFF);
			else {
				g.fill(-s / 2, -s / 2, s / 2, s / 2, (int) (f * 255) << 24 | (v.v2().b() & 0xFFFFFF));
				g.fill(-s / 2, -s / 2, s / 2, 0, (int) (f * 255) << 24 | (v.v2().a() & 0xFFFFFF));
			}
			g.pose().popMatrix();
			String nm = v.name().replace("Testo ", "").replace("Weihnachten ", "").replace("V4 ", "");
			UiKit.center(g, UiKit.F.B, nm, cx, cy + s / 2 + 2 + 4, (int) (f * e * 255) << 24 | 0xE8DCFF);
		}
	}

	private final Ui.Icon[] invFill = {new Ui.Icon(Items.TOTEM_OF_UNDYING), new Ui.Icon(Items.END_CRYSTAL), new Ui.Icon(Items.ENCHANTED_GOLDEN_APPLE),
			new Ui.Icon(Items.NETHERITE_SWORD), new Ui.Icon(Items.OBSIDIAN), new Ui.Icon(Items.ENDER_PEARL), new Ui.Icon(Items.COBWEB), new Ui.Icon(Items.EXPERIENCE_BOTTLE)};

	/** InvSee: an inventory window fills up, the list on the left counts the totems, crystals and apples. */
	private void sceneInvsee(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int stage = bottom - top;
		int s = Math.max(10, Math.min(20, (stage - 10) / 5));
		int gw = 9 * s, gh = 4 * s + 4;
		int listW = 110;
		for (String k : new String[]{"totems", "crystals", "apples"}) listW = Math.max(listW, this.font.width(tr("packmixer.trailer.invsee_" + k)) + 58);
		int total = listW + 14 + gw;
		int lx = W / 2 - total / 2, gx = lx + listW + 14, gy = top + (stage - gh) / 2;
		float e = ease(p * 3);
		// the window
		g.fill(gx - 4, gy - 4, gx + gw + 4, gy + gh + 4, (int) (f * 0xE0) << 24 | 0xC6C6C6);
		int filled = Math.round(36 * clamp((p - 0.1f) / 0.5f));
		int[] counts = new int[3];
		for (int i = 0; i < 36; i++) {
			int x = gx + (i % 9) * s, y = gy + (i / 9) * s + (i >= 27 ? 4 : 0);
			g.fill(x + 1, y + 1, x + s - 1, y + s - 1, (int) (f * 255) << 24 | 0x8B8B8B);
			if (i < filled) {
				int k = (i * 7 + i / 3) % invFill.length; // 0..2: totem, crystal, apple (counted in the list)
				if (k < 3) counts[k] += k == 0 ? 1 : k == 1 ? 3 : 2;
				g.nextStratum();
				Ui.item(g, invFill[k], x + 1, y + 1, s - 2);
			}
		}
		// the list
		String who = "Testohd23"; // a sample player
		String[] names = {tr("packmixer.trailer.invsee_totems"), tr("packmixer.trailer.invsee_crystals"), tr("packmixer.trailer.invsee_apples")};
		int lh = 22 + 3 * 17 + 4, ly = gy;
		int lxo = lx + Math.round((1 - e) * -20);
		g.nextStratum();
		g.fill(lxo, ly, lxo + listW, ly + lh, (int) (f * 0xD0) << 24 | 0x141414);
		g.fill(lxo, ly, lxo + listW, ly + 1, (int) (f * 255) << 24 | 0x3A3A3A);
		g.fill(lxo, ly + lh - 1, lxo + listW, ly + lh, (int) (f * 255) << 24 | 0x3A3A3A);
		g.text(this.font, who, lxo + 8, ly + 7, (int) (f * 255) << 24 | 0xFFFFFF, true);
		g.fill(lxo + 1, ly + 18, lxo + listW - 1, ly + 19, (int) (f * 255) << 24 | 0xE8B83A);
		for (int k = 0; k < 3; k++) {
			int y = ly + 23 + k * 17;
			Ui.item(g, invFill[k], lxo + 6, y - 1, 16);
			g.text(this.font, names[k], lxo + 26, y + 3, (int) (f * 255) << 24 | 0x7CFF6A, true);
			String c = "x" + counts[k];
			g.text(this.font, c, lxo + listW - 8 - this.font.width(c), y + 3, (int) (f * 255) << 24 | 0xFFC832, true);
		}
	}

	private void sceneOutro(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		float e = ease(p * 2.5f);
		float y = H / 2f - 40;
		g.pose().pushMatrix();
		g.pose().translate(W / 2f, y + 18);
		g.pose().rotate(-t * 0.2f);
		tex(g, RAYS, 0, 0, H * 1.4f * e, H * 1.4f * e, 0xFF9BEA, 0.18f * f);
		g.pose().popMatrix();
		tex(g, GLOW, W / 2f, y + 18, W * 0.9f * e, H * 0.45f, 0x8A5CFF, 0.55f * f);
		// sparkles flying out
		for (int i = 0; i < 18; i++) {
			double a = i * Math.PI * 2 / 18 + i;
			float ph = ((t - sceneStart) * 0.41f + i * 0.37f) % 1f;
			float d = (0.2f + 0.8f * ph) * W * 0.35f;
			float sx = W / 2f + (float) Math.cos(a) * d, sy = y + 18 + (float) Math.sin(a) * d * 0.5f;
			tex(g, TWINKLE, sx, sy, 12, 12, i % 2 == 0 ? 0xFFFFFF : 0xFFB0F0, f * (1 - ph));
		}
		bigText(g, "Testo Styles", W / 2f, y, 4f + 0.4f * e, 0xFFFFFF, f, true);
		bigText(g, PackMixerClient.CREDIT, W / 2f, H / 2f + 4, 1.6f, 0xE8EEF8, f * e, false);
		bigText(g, tr("packmixer.trailer.outro"), W / 2f, H / 2f + 28, 1.3f, 0xC9D4E6, f * ease((p - 0.3f) * 3), false);
		UiKit.emblem(g, W / 2, (int) (y - 30 + (1 - e) * 14), Math.max(2, (int) (42 * e)));
	}

	// ------------------------------------------------------------------ 1.2: real pictures of the game

	private static net.minecraft.resources.Identifier shot(String name) {
		return JpgTexture.of("trailer/" + name);
	}

	/** A 16:9 picture that fills the screen; zoom 1 = just filled, dx / dy move it inside (-1..1). */
	private static void cover(GuiGraphicsExtractor g, net.minecraft.resources.Identifier id, int W, int H, float zoom, float dx, float dy, float alpha) {
		if (alpha < 0.01f) return;
		float s = Math.max(W / 16f, H / 9f) * zoom, w = 16 * s, h = 9 * s;
		float x = (W - w) / 2f * (1 + dx), y = (H - h) / 2f * (1 + dy);
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(w / 1600f, h / 900f);
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, 1600, 900, 1600, 900, Math.min(255, (int) (alpha * 255)) << 24 | 0xFFFFFF);
		g.pose().popMatrix();
	}

	/** One picture after the other over the whole screen, slowly moving, the next one fades in over it. */
	private void sceneCovers(GuiGraphicsExtractor g, float t, float p, float f, int W, int H, String name, int n, float each) {
		float pos = Math.max(0, t - sceneStart) / each;
		int i = (int) pos;
		float in = pos - i, mix = clamp(in / 0.28f);
		for (int k = i == 0 ? 0 : -1; k <= 0; k++) {
			int at = i + k;
			float life = (in - k) / 1.28f, side = at % 2 == 0 ? 1 : -1;
			cover(g, shot(name + at % n), W, H, 1.06f + 0.10f * life, side * (life - 0.5f) * 1.2f, -0.4f + 0.5f * life, f * (k == 0 && i > 0 ? mix : 1));
		}
		if (i > 0 && in < 0.3f) tex(g, GLOW, W / 2f, H / 2f, W * 1.5f, H * 1.2f, 0xFFFFFF, 0.25f * f * (1 - in / 0.3f));
		g.fillGradient(0, 0, W, (int) (H * 0.66f), (int) (f * 0xE4) << 24 | 0x08040F, 0x00080410);
		g.fillGradient(0, (int) (H * 0.8f), W, H, 0x00080410, (int) (f * 0x90) << 24 | 0x08040F);
		title(g, heading, p, f, W, H);
	}

	/** Framed pictures one behind the other, the middle one in front; they move on by themselves. */
	private void carousel(GuiGraphicsExtractor g, String name, int n, float t, float p, float f, int W, float each) {
		int stage = bottom - top - 4, ch = stage, cw = ch * 16 / 9;
		if (cw > W * 0.62f) {
			cw = (int) (W * 0.62f);
			ch = cw * 9 / 16;
		}
		float lt = Math.max(0, t - sceneStart), step = lt / each, in = step - (int) step;
		float pos = (int) step + ease((in - 0.55f) / 0.45f), e = ease(p * 4), cy = top + stage / 2f;
		java.util.List<float[]> order = new java.util.ArrayList<>();
		for (int i = 0; i < n; i++) {
			float d = ((i - pos) % n + n + n / 2f) % n - n / 2f;
			if (Math.abs(d) < 1.9f) order.add(new float[]{d, i});
		}
		order.sort((a, b) -> Float.compare(Math.abs(b[0]), Math.abs(a[0])));
		tex(g, GLOW, W / 2f, cy, cw * 1.7f, ch * 1.5f, 0x9855FF, 0.45f * f);
		for (float[] o : order) {
			float ad = Math.min(Math.abs(o[0]), 1.9f), sc = (1 - 0.26f * ad) * (0.7f + 0.3f * e);
			int w = Math.round(cw * sc), h = Math.round(ch * sc);
			int x = Math.round(W / 2f + o[0] * cw * 0.58f - w / 2f), y = Math.round(cy - h / 2f + (1 - e) * 30);
			int b = Math.round(255 * (1 - 0.6f * Math.min(1, ad)));
			float a = f * clamp((1.9f - ad) * 2);
			g.nextStratum();
			UiKit.shadow(g, x, y, w, h, 0.8f * a);
			g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, shot(name + (int) o[1]), x, y, 0f, 0f, w, h, w, h, w, h, (int) (a * 255) << 24 | b << 16 | b << 8 | b);
			UiKit.ring(g, x - 1, y - 1, w + 2, h + 2, 3, UiKit.alpha(0xFFB98CFF, a * (ad < 0.5f ? 0.9f : 0.3f)));
		}
		g.nextStratum();
	}

	private void sceneMenu12(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f > 0.05f) carousel(g, "menu", 6, t, p, f, W, 1.05f);
	}

	private void sceneCards(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f > 0.05f) carousel(g, "cards", 3, t, p, f, W, 1.6f);
	}

	/** Two rows of worlds in the colours of the new packs, moving in opposite directions. */
	private void sceneColorPacks(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		int h = Math.min((bottom - top - 8) / 2, (int) (W * 0.2f)), w = h * 16 / 9, y0 = top + (bottom - top - 2 * h - 6) / 2;
		float e = ease(p * 4), move = Math.max(0, t - sceneStart) * 34;
		for (int r = 0; r < 2; r++) {
			int step = w + 6, len = step * 6;
			for (int i = 0; i < 6; i++) for (int copy = 0; copy < 3; copy++) {
				float x = (r == 0 ? -move : move) % len + i * step + (copy - 1) * len + (1 - e) * (r == 0 ? 120 : -120);
				if (x > W || x + w < 0) continue;
				int y = y0 + r * (h + 6);
				g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, shot("pack" + (r * 6 + i)), Math.round(x), y, 0f, 0f, w, h, w, h, w, h, (int) (f * e * 255) << 24 | 0xFFFFFF);
				UiKit.ring(g, Math.round(x), y, w, h, 3, UiKit.alpha(0x60FFFFFF, f * e));
			}
		}
	}

	/** The six V5 skies as tall slices next to each other, each with its name. */
	private void sceneV5(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		String[] names = {"Nebula", "Magma", "Polar", "Hanami", "Abyss", "Singularität"};
		int n = names.length;
		for (int i = 0; i < n; i++) {
			float e = ease((p - 0.05f * i) * 4);
			int x0 = W * i / n, x1 = W * (i + 1) / n, off = Math.round((1 - e) * H * (i % 2 == 0 ? -1 : 1));
			g.enableScissor(x0, 0, x1, H);
			g.pose().pushMatrix();
			g.pose().translate((x0 + x1) / 2f - W / 2f + (float) Math.sin(t * 0.5 + i) * 8, off);
			cover(g, shot("v5_" + i), W, H, 1.08f, 0, 0, f * e);
			g.pose().popMatrix();
			g.disableScissor();
			g.fill(x1 - 1, 0, x1, H, (int) (f * e * 0x50) << 24 | 0xFFFFFF);
		}
		g.nextStratum();
		g.fillGradient(0, 0, W, (int) (H * 0.62f), (int) (f * 0xE4) << 24 | 0x08040F, 0x00080410);
		title(g, heading, p, f, W, H);
		for (int i = 0; i < n; i++) bigText(g, names[i], W * (i + 0.5f) / n, H * 0.8f, 1.5f, 0xFFFFFF, f * ease((p - 0.1f - 0.05f * i) * 4), false);
	}

	/** The new badge, large. */
	private void sceneBadge(GuiGraphicsExtractor g, float t, float p, float f, int W, int H) {
		title(g, heading, p, f, W, H);
		if (f < 0.05f) return;
		float e = ease(p * 3), cy = (top + bottom) / 2f - 6;
		int size = (int) (Math.min(bottom - top, 150) * 0.72f * e);
		g.pose().pushMatrix();
		g.pose().translate(W / 2f, cy);
		g.pose().rotate(t * 0.3f);
		tex(g, RAYS, 0, 0, size * 3.4f, size * 3.4f, 0xB98CFF, 0.35f * f);
		g.pose().popMatrix();
		if (size > 4) UiKit.emblem(g, W / 2, Math.round(cy + (float) Math.sin(t * 2) * 3), size);
		for (int i = 0; i < 10; i++) {
			double a = i * Math.PI / 5 + t * 0.5;
			tex(g, TWINKLE, W / 2f + (float) Math.cos(a) * size, cy + (float) Math.sin(a) * size * 0.6f, 12, 12, 0xFFFFFF, f * e * (0.5f + 0.5f * (float) Math.sin(t * 4 + i * 2)));
		}
	}

	@Override
	public void removed() {
		CrystalGlow.trailerColor = -1;
		if (music != null) music.end();
		music = null;
	}

	@Override
	public void onClose() {
		CrystalGlow.trailerColor = -1;
		if (music != null) music.end();
		music = null;
		testTime = -1;
		wantFrame = -1;
		this.minecraft.gui.setScreen(next);
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}
}
