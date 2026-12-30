package de.testo.packmixer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Texture styles menu (layout as in the reference video). */
public class PackMixerScreen extends Screen implements Backdrop.Still {
	private static final int ICON = 18;
	private static final int GAP = 4;

	private static int lastCategory = 0;

	private final Screen parent;
	private List<Category> categories;
	private PackLibrary library;
	private final Map<String, String> selection;
	private final PreviewCache previews = new PreviewCache();
	private final long openedAt = System.currentTimeMillis();
	private boolean dirty;

	private int category = lastCategory;
	private int barRows = 1, barIcon = ICON;
	private int rowOffset;
	private final Ui.Glide glide = new Ui.Glide();
	private int rowPitch = 40;
	private int maxRowOffset;
	private boolean favoritesOnly;
	private boolean menuOpen;
	private String query = "";
	private boolean searchFocused;
	private EditBox search;
	private boolean hideSubtitle;

	// layout
	private int x0, y0, x1, y1, barY, sectionY, gridY, gridY1, footerY;
	private int optionCount;
	private boolean rescanOnReturn;
	private String status;
	/** "Reset textures" needs a second click within 3 s (no accidental reset). */
	private long resetArmedUntil;
	private Ui.GlassButton resetBtn;
	private int resetX;
	private long statusUntil;
	private final List<Ui.Card> cards = new ArrayList<>();
	private final List<MenuItem> menu = new ArrayList<>();

	private record MenuItem(Component label, Runnable action) {
	}

	/** The main menu's window and sidebar around the textures. */
	private final HubScreen shell = new HubScreen(null);

	public PackMixerScreen(Screen parent) {
		super(Component.translatable("packmixer.title"));
		this.parent = parent;
		this.categories = PackMixerConfig.loadCategories();
		this.library = PackLibrary.scan();
		this.selection = new LinkedHashMap<>(PackMixerConfig.loadSelection());
		this.selection.keySet().removeIf(id -> library.get(selection.get(id)) == null);
		if (category >= categories.size()) category = 0;
	}

	/** A saved mix was chosen in "Meine Packs": take it over (applied with "Done" like any other choice). */
	void useSelection(Map<String, String> mix) {
		selection.clear();
		for (Map.Entry<String, String> e : mix.entrySet()) if (library.get(e.getValue()) != null) selection.put(e.getKey(), e.getValue());
		dirty = true;
	}

	@Override
	protected void init() {
		GuiFit.fit(this);
		if (rescanOnReturn || CustomPackScreen.pending()) { // (an own pack saved: chosen here, also without the flag)
			rescanOnReturn = false;
			rescan();
			ownPacks();
		}
		cards.clear();
		shell.embed(HubScreen.Page.TEXTURES);
		x0 = shell.cx0 + 2;
		x1 = shell.cx1 - 2;
		y0 = shell.cy0 + 4;
		y1 = shell.cy1 - 2;

		// ---------------------------------------------------------------- header bar
		addRenderableWidget(new Ui.TextButton(x0 + 10, y0 + 3, 16, 16, Component.literal("+"), menuOpen, Ui.TEXT, () -> {
			menuOpen = !menuOpen;
			rebuildWidgets();
		}));
		int searchW = 84;
		if (search == null) {
			search = new UiKit.Box(this.font, 0, 0, searchW, 12, Component.translatable("packmixer.search"));
			search.setMaxLength(40);
			search.setBordered(false);
			search.setHint(Component.literal("⌕ ").append(Component.translatable("packmixer.search")).withStyle(ChatFormatting.DARK_GRAY));
			search.setResponder(v -> {
				query = v.toLowerCase(Locale.ROOT);
				searchFocused = true;
				rowOffset = 0;
				rebuildWidgets();
			});
		}
		search.setX(x1 - 8 - searchW);
		search.setY(y0 + 6);
		addRenderableWidget(search);
		if (searchFocused) {
			this.setFocused(search);
			search.setFocused(true);
		}
		// narrow window / big GUI scale: buttons only show their symbol, so nothing runs into the title
		String favT = Component.translatable("packmixer.favorites").getString(),
				prevT = Component.translatable("packmixer.preview").getString(), myT = Component.translatable("packmixer.mypacks").getString();
		int brandEnd = x0 + 32 + UiKit.width(UiKit.F.L, HubScreen.Page.TEXTURES.title());
		int full = UiKit.width(UiKit.F.B, favT) + UiKit.width(UiKit.F.B, prevT) + UiKit.width(UiKit.F.B, myT) + 3 * 26 + 12;
		boolean compact = x1 - 8 - searchW - 6 - full < brandEnd;
		hideSubtitle = compact && x1 - 8 - searchW - 6 - (UiKit.w("★♟◉☰") + 52) < brandEnd;
		if (compact) favT = prevT = myT = "";
		int favW = favT.isEmpty() ? 16 : UiKit.width(UiKit.F.B, favT) + 26;
		int favX = x1 - 8 - searchW - 10 - favW;
		addRenderableWidget(new Ui.TextButton(favX, y0 + 3, favW, 16,
				Component.literal("★ ").withStyle(ChatFormatting.GOLD).append(Component.literal(favT).withStyle(ChatFormatting.WHITE)),
				favoritesOnly, Ui.TEXT, () -> {
					favoritesOnly = !favoritesOnly;
					rowOffset = 0;
					rebuildWidgets();
				}));
		int prevW = prevT.isEmpty() ? 16 : UiKit.width(UiKit.F.B, prevT) + 26;
		int prevX = favX - 4 - prevW;
		addRenderableWidget(new Ui.TextButton(prevX, y0 + 3, prevW, 16,
				Component.literal("◉ " + prevT), false, Ui.TEXT,
				() -> this.minecraft.gui.setScreen(new PackPreviewScreen(this, selection, library, previews))));
		int myW = myT.isEmpty() ? 16 : UiKit.width(UiKit.F.B, myT) + 26;
		addRenderableWidget(new Ui.TextButton(prevX - 4 - myW, y0 + 3, myW, 16,
				Component.literal("☰ " + myT), false, Ui.TEXT,
				() -> this.minecraft.gui.setScreen(new MyPacksScreen(this, selection, library))));

		// ---------------------------------------------------------------- icon bar + Settings button
		barY = y0 + 25;
		int barX0 = x0 + 10;
		int barX1 = x1 - 8;
		// every category always visible, no scrolling: the icons get smaller, and if needed there are two rows
		int n = Math.max(1, categories.size());
		int barW = barX1 - barX0;
		barRows = 1;
		barIcon = Math.min(ICON, (barW + 3) / n - 3);
		if (barIcon < 14) {
			barRows = 2;
			barIcon = Math.min(ICON, (barW + 3) / ((n + 1) / 2) - 3);
		}
		barIcon = Math.max(10, barIcon);
		int perRow = (n + barRows - 1) / barRows;
		for (int index = 0; index < categories.size(); index++) {
			Category c = categories.get(index);
			int count = library.packsFor(c).size();
			String chosen = selection.get(c.id);
			final int idx = index;
			int col = index % perRow, row = index / perRow;
			Ui.IconButton b = new Ui.IconButton(barX0 + col * (barIcon + 3), barY + row * (barIcon + 3), barIcon, previews, c, index == category, chosen != null,
					() -> selectCategory(idx));
			Ui.setTip(b, Ui.Tip.create(Component.literal(c.displayName() + " (" + count + ")  -  ")
					.append(chosen == null ? Component.translatable("packmixer.default") : Component.literal(Ui.packDisplay(chosen)))));
			addRenderableWidget(b);
		}

		// ---------------------------------------------------------------- section row (<  >)
		sectionY = barY + barRows * (barIcon + 3) - 3 + 9;
		addRenderableWidget(new Ui.TextButton(x1 - 30, sectionY - 2, 10, 11, Component.literal("<"), false, Ui.TEXT,
				() -> selectCategory(Math.floorMod(category - 1, Math.max(1, categories.size())))));
		addRenderableWidget(new Ui.TextButton(x1 - 18, sectionY - 2, 10, 11, Component.literal(">"), false, Ui.TEXT,
				() -> selectCategory(Math.floorMod(category + 1, Math.max(1, categories.size())))));

		// ---------------------------------------------------------------- cards
		gridY = sectionY + 13;
		footerY = y1 - 18;
		gridY1 = footerY - 4;
		int gx0 = x0 + 10;
		int gw = x1 - 14 - gx0;
		int cols = Math.max(3, Math.min(9, (gw + GAP) / (46 + GAP)));
		int cardW = (gw - (cols - 1) * GAP) / cols;
		int cardH = cardW + 8;
		int rows = Math.max(1, (gridY1 - gridY + GAP) / (cardH + GAP));
		// use the free space: cards grow a little instead of leaving an empty band at the bottom
		int fill = (gridY1 - gridY - (rows - 1) * GAP) / rows;
		if (fill > cardH) cardH = Math.min(fill, cardW + 22);
		rowPitch = cardH + GAP;

		Category cat = categories.isEmpty() ? null : categories.get(category);
		List<SourcePack> options = new ArrayList<>();
		if (!favoritesOnly && query.isEmpty()) options.add(null); // "Default"
		if (cat != null) {
			for (SourcePack p : library.packsFor(cat)) {
				if (favoritesOnly && !isFavorite(p)) continue;
				if (!query.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(query)) continue;
				options.add(p);
			}
		}
		optionCount = options.size();
		int totalRows = (options.size() + cols - 1) / cols;
		maxRowOffset = Math.max(0, totalRows - rows);
		rowOffset = Math.max(0, Math.min(rowOffset, maxRowOffset));

		if (cat != null && !menuOpen) {
			String current = selection.get(cat.id);
			for (int i = 0; i < rows * cols; i++) {
				int idx = rowOffset * cols + i;
				if (idx >= options.size()) break;
				SourcePack pack = options.get(idx);
				int x = gx0 + (i % cols) * (cardW + GAP);
				int y = gridY + (i / cols) * (cardH + GAP);
				boolean sel = pack == null ? current == null : pack.name.equals(current);
				String label = pack == null ? Component.translatable("packmixer.default").getString() : pack.name;
				Ui.Card card = new Ui.Card(x, y, cardW, cardH, previews, cat, pack, label, sel, pack != null && isFavorite(pack), () -> {
					if (pack == null && cat.id.equals(DefaultCategories.FULL_PACK)) selection.clear(); // whole pack "Default": everything back to default
					else if (pack == null) selection.remove(cat.id);
					else selection.put(cat.id, pack.name);
					if (pack != null && cat.id.equals(DefaultCategories.FULL_PACK)) { // whole pack: every category
						// (the Testohd packs get every category, even if the menu was opened while they were still being created)
						for (Category c : categories) if (BuiltinPacks.isComplete(pack.name) || pack.contains(c)) selection.put(c.id, pack.name);
					}
					dirty = true;
					rebuildWidgets();
				});
				int files = pack == null ? 0 : pack.matching(cat).size();
				Ui.setTip(card, Ui.Tip.create(pack == null
						? Component.translatable(cat.id.equals(DefaultCategories.FULL_PACK) ? "packmixer.default.full_tooltip" : "packmixer.default.tooltip")
						: Component.literal(Ui.packDisplay(pack.name) + "\n")
						.append(Component.translatable("packmixer.files", files).withStyle(ChatFormatting.GRAY))
						.append(Component.literal("\n")).append(Component.translatable("packmixer.fav_hint").withStyle(ChatFormatting.DARK_GRAY))));
				addRenderableWidget(card);
				cards.add(card);
			}
		}

		// ---------------------------------------------------------------- footer: Done
		int doneW = 58;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.apply"), b -> onClose())
				.bounds(x1 - 12 - doneW, footerY - 1, doneW, 13).light().build());
		// reset every texture to the Minecraft default (second click confirms)
		int resetW = Math.max(UiKit.w(Component.translatable("packmixer.reset_textures")),
				UiKit.w(Component.translatable("packmixer.reset_textures.confirm"))) + 14;
		resetX = x1 - 12 - doneW - 6 - resetW;
		resetBtn = addRenderableWidget(Ui.glass(resetLabel(), b -> resetTextures())
				.bounds(resetX, footerY - 1, resetW, 13)
				.tooltip(Ui.Tip.create(Component.translatable("packmixer.reset_textures.desc"))).build());

		// ---------------------------------------------------------------- "+" menu (drawn on top in render)
		menu.clear();
		if (menuOpen) {
			menu.add(new MenuItem(Component.translatable("packmixer.menu.custom"), this::openOwn));
			menu.add(new MenuItem(Component.translatable("packmixer.menu.add"), () -> {
				List<Path> chosen = PackImporter.chooseZipFiles(Component.translatable("packmixer.add.dialog").getString());
				if (!chosen.isEmpty()) importAndRefresh(chosen);
			}));
			menu.add(new MenuItem(Component.translatable("packmixer.menu.online"), () -> {
				rescanOnReturn = true;
				this.minecraft.gui.setScreen(new OnlinePacksScreen(this));
			}));
			menu.add(new MenuItem(Component.translatable("packmixer.menu.folder"), () -> net.minecraft.util.Util.getPlatform().openPath(PackMixerConfig.packsDir())));
			menu.add(new MenuItem(Component.translatable("packmixer.menu.reload"), () -> {
				rescan();
				setStatus(Component.translatable("packmixer.pack_count", library.size()).getString());
			}));
			menu.add(new MenuItem(Component.translatable("packmixer.menu.reset"), () -> {
				if (!selection.isEmpty()) {
					selection.clear();
					dirty = true;
				}
			}));
		}
	}

	private boolean resetArmed() {
		return System.currentTimeMillis() < resetArmedUntil;
	}

	private Component resetLabel() {
		return resetArmed() ? Component.translatable("packmixer.reset_textures.confirm").withStyle(ChatFormatting.RED)
				: Component.translatable("packmixer.reset_textures");
	}

	/** First click: asks "Sure?"; second click: every category back to default (applied with "Done"). */
	private void resetTextures() {
		if (!resetArmed()) {
			resetArmedUntil = System.currentTimeMillis() + 3000;
			if (resetBtn != null) resetBtn.setMessage(resetLabel());
			return;
		}
		resetArmedUntil = 0;
		// everything back to default, but stay here: choose the new textures first, they load with "Done"
		if (!selection.isEmpty()) {
			selection.clear();
			dirty = true;
		}
		rebuildWidgets();
		setStatus(Component.translatable("packmixer.reset_textures.done").getString());
	}

	/** Autotest: how many categories are chosen right now (not saved yet). */
	int testSelected() {
		return selection.size();
	}

	/** Autotest: press "Reset textures" like a player. */
	void testReset() {
		resetTextures();
	}

	/** Used by the automatic screenshot test. */
	/** Autotest: click a card like a player would (button 0 = left, 1 = right); returns what is chosen afterwards. */
	String testClick(int card, int button) {
		if (card >= cards.size()) return "no card " + card;
		Ui.Card c = cards.get(card);
		double x = c.getX() + c.getWidth() / 2.0, y = c.getY() + c.getHeight() / 2.0;
		var ev = new MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button == 0 ? com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT : com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT, 0));
		boolean handled = mouseClicked(ev, false);
		mouseReleased(ev);
		String cat = categories.get(category).id;
		return "handled=" + handled + " selected=" + selection.get(cat) + " card=" + (c.pack() == null ? "default" : c.pack().name)
				+ " favorites=" + PackMixerConfig.settings().favorites;
	}

	/** Autotest: middle of a pack card (GUI coordinates), or null. */
	int[] testCardCenter(int i) {
		if (i >= cards.size()) return null;
		Ui.Card c = cards.get(i);
		return new int[]{c.getX() + c.getWidth() / 2, c.getY() + c.getHeight() / 2};
	}

	/** Autotest: apply like the "Done" button. */
	void testApply() {
		dirty = true;
		onClose();
	}

	void testSelect(int index) {
		selectCategory(index);
	}

	/** For the test: chooses the category with this id. */
	void testSelect(String id) {
		for (int i = 0; i < categories.size(); i++) if (id.equals(categories.get(i).id)) {
			selectCategory(i);
			return;
		}
	}

	/** "Own pack" of the "+" menu. */
	private void openOwn() {
		menuOpen = false;
		rescanOnReturn = true;
		this.minecraft.gui.setScreen(new CustomPackScreen(this));
	}

	/** For the test: "Own pack" like from the "+" menu. */
	void testOwn() {
		openOwn();
	}

	/** For the test: the whole pack chosen right now, and whether "Done" would apply something. */
	String testFull() {
		return selection.get(DefaultCategories.FULL_PACK);
	}

	boolean testDirty() {
		return dirty;
	}

	int categoryCount() {
		return categories.size();
	}

	private void selectCategory(int index) {
		// the pictures of other categories stay loaded (up to a budget), so switching back is instant
		category = index;
		lastCategory = index;
		rowOffset = 0;
		rebuildWidgets();
	}

	private boolean isFavorite(SourcePack p) {
		return PackMixerConfig.settings().favorites.contains(p.name);
	}

	private void rescan() {
		rescan(true);
	}

	/** @param clearPreviews false while new packs are only being added (nothing that is shown changes) */
	private void rescan(boolean clearPreviews) {
		if (clearPreviews) previews.clear();
		categories = PackMixerConfig.loadCategories();
		library = PackLibrary.scan();
		if (category >= categories.size()) category = 0;
	}

	private void setStatus(String text) {
		status = text;
		statusUntil = System.currentTimeMillis() + 5000;
	}

	private void importAndRefresh(List<Path> paths) {
		if (paths.isEmpty()) return;
		setStatus(Component.translatable("packmixer.add.busy").getString());
		Thread t = new Thread(() -> { // big packs take a moment: the menu stays usable meanwhile
			PackImporter.Result r = PackImporter.importPacks(paths);
			PackLibrary lib = PackLibrary.scan();
			for (Category c : PackMixerConfig.loadCategories()) lib.packsFor(c);
			this.minecraft.execute(() -> {
				if (this.minecraft.gui.screen() == this) imported(r);
			});
		}, "Testo pack import");
		t.setDaemon(true);
		t.start();
	}

	private void imported(PackImporter.Result r) {
		rescan();
		String msg = Component.translatable("packmixer.add.done", r.added()).getString();
		if (r.skipped() > 0) msg += " " + Component.translatable("packmixer.add.skipped", r.skipped()).getString();
		setStatus(msg);
		rebuildWidgets();
	}

	@Override
	public void onFilesDrop(List<Path> paths) {
		importAndRefresh(paths);
	}

	private int menuX() { return x0 + 10; }
	private int menuY() { return y0 + 18; }
	private int menuW() {
		int w = 0;
		for (MenuItem m : menu) w = Math.max(w, UiKit.w(m.label()));
		return w + 14;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (menuOpen && !menu.isEmpty()) {
			int mx = menuX(), my = menuY(), mw = menuW();
			for (int i = 0; i < menu.size(); i++) {
				int iy = my + 3 + i * 12;
				if (event.x() >= mx && event.x() < mx + mw && event.y() >= iy && event.y() < iy + 12) {
					menuOpen = false;
					menu.get(i).action().run();
					if (this.minecraft.gui.screen() == this) rebuildWidgets();
					return true;
				}
			}
			boolean onPlus = event.x() >= x0 + 10 && event.x() < x0 + 26 && event.y() >= y0 + 3 && event.y() < y0 + 19;
			if (!onPlus) {
				menuOpen = false;
				rebuildWidgets();
				return true;
			}
		}
		// Cards are handled here for every mouse button, because some clients (e.g. Lunar) report the buttons
		// differently: the star in the corner / shift-click = favourite, a normal click = choose the pack.
		for (Ui.Card c : cards) {
			if (event.x() < c.getX() || event.x() >= c.getX() + c.getWidth() || event.y() < c.getY() || event.y() >= c.getY() + c.getHeight())
				continue;
			boolean onStar = event.x() >= c.getX() + c.getWidth() - 12 && event.y() < c.getY() + 12;
			boolean shift = (event.modifiers() & 0x1) != 0;
			if (c.pack() != null && (onStar || shift)) {
				List<String> favs = PackMixerConfig.settings().favorites;
				if (!favs.remove(c.pack().name)) favs.add(c.pack().name);
				PackMixerConfig.saveSettings();
			} else {
				c.onPress(event);
			}
			this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
			rebuildWidgets();
			return true;
		}
		searchFocused = false;
		if (shell.clickShell(this, event.x(), event.y())) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int dir = scrollY > 0 ? -1 : (scrollY < 0 ? 1 : 0);
		if (dir == 0) return false;
		int before = rowOffset;
		rowOffset = Math.max(0, Math.min(rowOffset + dir, maxRowOffset));
		if (rowOffset != before) glide.kick(dir * rowPitch); // glide to the new rows instead of jumping
		rebuildWidgets();
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		FrameStats.frame();
		float in = Ui.intro(openedAt);
		g.pose().pushMatrix();
		g.pose().translate(0, (1 - in) * 6);
		renderContent(g, mouseX, mouseY, delta);
		g.pose().popMatrix();
	}

	private boolean waitedForPacks;
	private int seenPacks;
	/** An own pack is still being written: it is chosen once it is ready. */
	private boolean ownPending;

	/**
	 * Back from "own pack": renamed or deleted own packs are changed in the choices of this menu too, the pack that
	 * was saved last becomes the whole pack (applied with "Done" like any other choice).
	 */
	private void ownPacks() {
		if (BuiltinPacks.buildingCustom) { // still being written: once it is ready
			ownPending = true;
			return;
		}
		ownPending = false;
		Map<String, String> moved = CustomPacks.takeMoved();
		for (Map.Entry<String, String> e : new ArrayList<>(selection.entrySet())) {
			if (!moved.containsKey(e.getValue())) continue;
			String to = moved.get(e.getValue());
			if (to == null || library.get(to) == null) selection.remove(e.getKey());
			else selection.put(e.getKey(), to);
			dirty = true;
		}
		String chosen = CustomPackScreen.takeChosen();
		SourcePack pack = chosen == null ? null : library.get(chosen);
		if (pack == null) return;
		selection.put(DefaultCategories.FULL_PACK, pack.name);
		for (Category c : categories) if (BuiltinPacks.isComplete(pack.name) || pack.contains(c)) selection.put(c.id, pack.name);
		for (int i = 0; i < categories.size(); i++) if (categories.get(i).id.equals(DefaultCategories.FULL_PACK)) category = i;
		dirty = true;
		setStatus(Component.translatable("packmixer.custom.chosen", Ui.packDisplay(pack.name)).getString());
	}

	private void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// the Testohd packs are still being created (first start after an update): show it, reload them when done
		if (BuiltinPacks.generating) {
			waitedForPacks = true;
			int done = BuiltinPacks.genDone;
			setStatus(Component.translatable("packmixer.generating").getString() + " " + done + "/" + BuiltinPacks.genTotal);
			if (done != seenPacks) { // every finished pack shows up right away
				seenPacks = done;
				rescan(false);
				rebuildWidgets();
			}
		} else if (waitedForPacks) {
			waitedForPacks = false;
			rescan();
			setStatus(Component.translatable("packmixer.generated").getString());
			rebuildWidgets();
		}
		if (ownPending && !BuiltinPacks.buildingCustom) {
			rescan();
			ownPacks();
			rebuildWidgets();
		}
		shell.drawShell(g, mouseX, mouseY);
		UiKit.text(g, UiKit.F.L, HubScreen.Page.TEXTURES.title(), x0 + 32, y0 + 11, UiKit.TEXT);

		int glideY = Math.round(glide.now());
		if (glideY != 0) Ui.hide(cards);
		super.extractRenderState(g, mouseX, mouseY, delta);
		if (glideY != 0) Ui.drawShifted(g, cards, glideY, x0 + 3, gridY - 1, x1 - 3, gridY1 + 1, mouseX, mouseY, delta);

		Category cat = categories.isEmpty() ? null : categories.get(category);
		if (cat != null) {
			int styles = optionCount - (favoritesOnly || !query.isEmpty() ? 0 : 1);
			Ui.section(g, cat.displayName(), Component.translatable("packmixer.styles", styles).getString(), x0 + 10, sectionY);
			String current = selection.get(cat.id);
			String active = Component.translatable("packmixer.active").getString() + " "
					+ (current == null ? Component.translatable("packmixer.default").getString() : Ui.packDisplay(current));
			Ui.small(g, active, x1 - 36 - Ui.smallWidth(active), sectionY + 1, Ui.FAINT);
			if (styles == 0 && !menuOpen) {
				UiKit.str(g, Component.translatable(favoritesOnly ? "packmixer.no_favorites" : "packmixer.empty_hint"),
						x0 + 10, cards.isEmpty() ? gridY + 4 : gridY1 - 12, Ui.DIM, false);
			}
		}

		if (maxRowOffset > 0) {
			int x = x1 - 7;
			int h = gridY1 - gridY;
			int thumb = Math.max(14, h / (maxRowOffset + 1));
			int ty = gridY + (h - thumb) * rowOffset / maxRowOffset;
			UiKit.round(g, x - 1, ty, 3, thumb, 1, 0xFF4A4A60);
		}

		if (resetBtn != null && !resetArmed() && !resetBtn.getMessage().getString().equals(resetLabel().getString()))
			resetBtn.setMessage(resetLabel()); // "Sure?" ran out
		boolean showStatus = status != null && System.currentTimeMillis() < statusUntil;
		String foot = showStatus ? status : Component.translatable("packmixer.footer").getString();
		Ui.smallWrapped(g, foot, x0 + 10, footerY + 3, resetX - 8 - (x0 + 10), 1, showStatus ? Ui.GOOD : Ui.FAINT);

		if (!menuOpen) Ui.drawTips(g, this, mouseX, mouseY);
		if (menuOpen && !menu.isEmpty()) {
			int mx = menuX(), my = menuY(), mw = menuW(), mh = menu.size() * 12 + 6;
			UiKit.shadow(g, mx, my, mw, mh, 0.7f);
			UiKit.glass(g, mx, my, mw, mh, 6, 0xF8181824);
			for (int i = 0; i < menu.size(); i++) {
				int iy = my + 3 + i * 12;
				boolean hover = mouseX >= mx && mouseX < mx + mw && mouseY >= iy && mouseY < iy + 12;
				if (hover) g.fill(mx + 1, iy, mx + mw - 1, iy + 12, 0x30FFFFFF);
				UiKit.str(g, menu.get(i).label(), mx + 7, iy + 2, hover ? Ui.TEXT : Ui.DIM, false);
			}
		}
	}

	/** Autotest: the preview of the chosen mix. */
	void testPreview() {
		this.minecraft.gui.setScreen(new PackPreviewScreen(this, selection, library, previews));
	}

	@Override
	public void onClose() {
		if (dirty) {
			PackMixerConfig.saveSelection(selection);
			this.minecraft.gui.setScreen(parent);
			PackBuilder.buildAndApply(categories, selection, library);
			dirty = false;
			if (PackMixerConfig.settings().chatMessageOnApply && this.minecraft.player != null) {
				this.minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal("[Testo Styles] ").withStyle(ChatFormatting.LIGHT_PURPLE)
						.append(Component.translatable("packmixer.applied", selection.size()).withStyle(ChatFormatting.WHITE)));
			}
		} else {
			this.minecraft.gui.setScreen(parent);
		}
	}

	@Override
	public void removed() {
		GuiFit.restore();
		previews.clear();
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
