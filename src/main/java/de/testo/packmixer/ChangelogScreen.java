package de.testo.packmixer;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Shown once after an (auto-)update: what is new in this version ("packmixer.changelog.<version>" in the lang files). */
public final class ChangelogScreen extends Screen implements Backdrop.Still {
	private final Screen parent;
	private final String version;
	private final List<String> raw = new ArrayList<>();
	private final List<Line> lines = new ArrayList<>();
	private final long openedAt = System.currentTimeMillis();
	private int px0, py0, px1, py1;

	ChangelogScreen(Screen parent, String version) {
		super(Component.translatable("packmixer.changelog.title", version));
		this.parent = parent;
		this.version = version;
		String key = "packmixer.changelog." + version;
		// a small version without notes of its own (1.2.1) shows those of its series (1.2)
		if (!net.minecraft.locale.Language.getInstance().has(key) && version.indexOf('.') != version.lastIndexOf('.')) key = key.substring(0, key.lastIndexOf('.'));
		if (net.minecraft.locale.Language.getInstance().has(key)) for (String l : I18n.get(key).split("\n")) raw.add(l);
	}

	static String modVersion() {
		return FabricLoader.getInstance().getModContainer(PackMixerClient.MOD_ID)
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	private static boolean checked;

	/** Called when the title screen opens: shows the changelog once per new version. */
	static void maybeShow(Screen screen) {
		if (checked || !(screen instanceof TitleScreen) || AutoTest.ENABLED) return;
		checked = true;
		String v = modVersion();
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		// Early test builds of 1.1.1 recorded the version before the notes existed.
		int revision = v.equals("1.1.1") ? 2 : 0;
		if (v.isEmpty() || (v.equals(s.lastChangelog) && s.lastChangelogRevision >= revision)) return;
		String since = s.lastChangelog == null || s.lastChangelog.isEmpty() ? null : s.lastChangelog; // the trailer shows everything since then
		s.lastChangelog = v;
		s.lastChangelogRevision = revision;
		PackMixerConfig.saveSettings();
		if (TrailerScreen.news(v, since).isEmpty()) return; // nothing that this player has not seen yet
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new TrailerScreen(new ChangelogScreen(screen, v), v, since)));
	}

	/** One line on the screen: the name of a news item is bold, the rest normal. */
	private record Line(String bold, String text, int indent, int color, int gap) {
	}

	private double scroll;
	private int textH;

	@Override
	protected void init() {
		UiKit.frame();
		int w = Math.min(420, this.width - 20), maxW = w - 48;
		lines.clear();
		textH = 0;
		for (String l : raw) {
			if (l.isBlank()) continue;
			boolean item = l.startsWith("•");
			String s = item ? l.substring(1).trim() : l.trim();
			if (!item) {
				for (String t : UiKit.wrap(UiKit.F.B, s, maxW)) add(new Line(t, "", 0, 0xFFC9A6FF, 0));
				continue;
			}
			int colon = s.indexOf(':');
			String name = colon > 0 && colon < 34 ? s.substring(0, colon + 1) : "", rest = s.substring(name.length()).trim();
			// the first line has less room, because the name stands in front of it
			int lead = name.isEmpty() ? 0 : UiKit.width(UiKit.F.B, name + " ");
			String first = "";
			String[] words = rest.split(" ");
			int i = 0;
			while (i < words.length && UiKit.width(UiKit.F.M, first + " " + words[i]) + lead <= maxW - 9) first = (first + " " + words[i++]).trim();
			add(new Line(name, first, 9, 0xFFE2DEEC, 4));
			for (String t : UiKit.wrap(UiKit.F.M, String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length)), maxW - 9)) add(new Line("", t, 9, 0xFFE2DEEC, 0));
		}
		int h = Math.min(30 + textH + 42, this.height - 16);
		px0 = (this.width - w) / 2;
		px1 = px0 + w;
		py0 = (this.height - h) / 2;
		py1 = py0 + h;
		scroll = Math.min(scroll, maxScroll());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.changelog.ok"), b -> onClose())
				.bounds((this.width - 80) / 2, py1 - 25, 80, 18).light().build());
	}

	private void add(Line l) {
		lines.add(l);
		textH += 12 + l.gap;
	}

	private int maxScroll() {
		return Math.max(0, textH - (py1 - 32 - (py0 + 28)));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
		scroll = Math.max(0, Math.min(maxScroll(), scroll - dy * 24));
		return true;
	}

	/** Autotest: all the way down. */
	void testScroll() {
		scroll = maxScroll();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		float in = Ui.intro(openedAt);
		g.pose().pushMatrix();
		g.pose().translate(0, (1 - in) * 6);
		Ui.window(g, px0, py0, px1, py1);
		Ui.headerBar(g, px0, py0, px1);
		Ui.brand(g, px0 + 10, py0 + 6, Component.translatable("packmixer.changelog.title", version).getString());
		int y0 = py0 + 25, y1 = py1 - 31;
		g.enableScissor(px0, y0, px1, y1);
		float y = y0 + 9 - (float) scroll;
		for (Line l : lines) {
			y += l.gap;
			if (y > y0 - 10 && y < y1 + 10) {
				int x = px0 + 18 + l.indent;
				if (l.gap > 0) UiKit.round(g, px0 + 18, Math.round(y) - 1, 3, 3, 1, UiKit.accent());
				if (!l.bold.isEmpty()) UiKit.text(g, UiKit.F.B, l.bold, x, y, l.indent == 0 ? l.color : 0xFFFFFFFF);
				UiKit.text(g, UiKit.F.M, l.text, l.bold.isEmpty() ? x : x + UiKit.width(UiKit.F.B, l.bold + " "), y, l.color);
			}
			y += 12;
		}
		g.disableScissor();
		int max = maxScroll();
		if (max > 0) { // more below: the bar on the right shows where you are
			int h = y1 - y0 - 6, bar = Math.max(14, h * h / (h + max));
			UiKit.round(g, px1 - 9, y0 + 3, 3, h, 1, 0x22FFFFFF);
			UiKit.round(g, px1 - 9, y0 + 3 + (int) Math.round((h - bar) * scroll / max), 3, bar, 1, UiKit.accent());
		}
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.pose().popMatrix();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
	}
}
