package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Studio: pixel your own textures (totem, crystals, gapples, swords ...) like in a little paint program.
 * Saved works go into the pack "Testo Studio" and are chosen right away for their category.
 */
public class StudioScreen extends Screen implements Backdrop.Still {
	/** What can be painted: its name, the category it belongs to, the texture file, an icon. */
	record Target(String key, String cat, String path, Item icon) {
	}

	static final List<Target> TARGETS = List.of(
			new Target("totem", "totem", "textures/item/totem_of_undying.png", Items.TOTEM_OF_UNDYING),
			new Target("crystal_item", "end_crystal", "textures/item/end_crystal.png", Items.END_CRYSTAL),
			new Target("crystal_placed", "end_crystal", "textures/entity/end_crystal/end_crystal.png", Items.END_CRYSTAL),
			new Target("gapple", "golden_apple", "textures/item/golden_apple.png", Items.GOLDEN_APPLE),
			new Target("op_gapple", "enchanted_golden_apple", "textures/item/enchanted_golden_apple.png", Items.ENCHANTED_GOLDEN_APPLE),
			new Target("pearl", "ender_pearl", "textures/item/ender_pearl.png", Items.ENDER_PEARL),
			new Target("netherite_sword", "swords", "textures/item/netherite_sword.png", Items.NETHERITE_SWORD),
			new Target("diamond_sword", "swords", "textures/item/diamond_sword.png", Items.DIAMOND_SWORD),
			new Target("mace", "mace", "textures/item/mace.png", Items.MACE),
			new Target("obsidian", "obsidian", "textures/block/obsidian.png", Items.OBSIDIAN),
			new Target("cobweb", "cobweb", "textures/block/cobweb.png", Items.COBWEB),
			new Target("wind_charge", "wind_charge", "textures/item/wind_charge.png", Items.WIND_CHARGE),
			new Target("splash", "potions", "textures/item/splash_potion.png", Items.SPLASH_POTION));

	/** The pack the works are saved in. */
	static final String PACK = "Testo Studio";
	/** Mouse buttons (0 = left, 1 = right on this Minecraft version). */
	private static final int LEFT = 0, RIGHT = 1;
	private static final int MAX_SIZE = 64;
	private static final int[] PALETTE = {
			0xFF000000, 0xFF3A3A44, 0xFF6E6E7A, 0xFFA8A8B4, 0xFFDADAE4, 0xFFFFFFFF,
			0xFF5A1010, 0xFFB01E1E, 0xFFFF3B3B, 0xFFFF8A8A, 0xFFFF6A00, 0xFFFFA040,
			0xFF8A5A00, 0xFFE0A000, 0xFFFFE040, 0xFFFFF4A0, 0xFF2E6A10, 0xFF4CB82C,
			0xFF8CFF5A, 0xFF0E5A4A, 0xFF18B4A0, 0xFF60FFE6, 0xFF124A9A, 0xFF2A7CFF,
			0xFF7CC0FF, 0xFF3A1A8A, 0xFF7A3AFF, 0xFFB48CFF, 0xFF8A1A7A, 0xFFE03ACB,
			0xFFFF8AE6, 0xFF5A3418, 0xFF96603A, 0xFFD6A070, 0xFF2A2A10, 0x00000000};

	enum Tool { PEN, ERASER, FILL, PICKER }

	private static String lastKey = "totem";
	/** What is in the table: the quick picks and the items you added (newest last). */
	private final java.util.List<Target> targets = new java.util.ArrayList<>();
	private Target hoveredTarget;
	private static final java.util.regex.Pattern MODEL = java.util.regex.Pattern.compile("\"model\"\\s*:\\s*\"(?:minecraft:)?([a-z0-9_./-]+)\"");
	private static final java.util.regex.Pattern LAYER0 = java.util.regex.Pattern.compile("\"layer0\"\\s*:\\s*\"(?:minecraft:)?([a-z0-9_./-]+)\"");
	private static final java.util.regex.Pattern ANY_TEXTURE = java.util.regex.Pattern.compile(
			"\"(?:all|side|texture|top|front|end|cross|particle)\"\\s*:\\s*\"(?:minecraft:)?([a-z0-9_./-]+)\"");
	private static int color = 0xFFE03ACB;
	private static Tool tool = Tool.PEN;
	private static boolean mirror, grid = true;
	/** Hue / saturation / brightness of the colour picker. */
	private static float hue = 0.85f, sat = 0.75f, val = 0.9f;

	private final Screen parent;
	private int target;
	private int w = 16, h = 16;
	private int[] px = new int[16 * 16];
	private final Deque<int[]> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
	private boolean dirtyTex = true, unsaved;
	private DynamicTexture tex;
	private Identifier texId;
	private int texW, texH;
	private String status = "";
	private long statusUntil;

	// layout
	private int x0, y0, x1, y1, cx, cy, cell, svX, svY, svS, hueX, hueY, hueW, palX, palY, sw, palCols = 6, previewBig = 48;
	private boolean painting;
	private int lastPx = -1, lastPy = -1;

	public StudioScreen(Screen parent) {
		super(Component.translatable("packmixer.studio"));
		this.parent = parent;
		refreshTargets();
		this.target = Math.max(0, indexOf(lastKey));
		load(true);
	}

	// ------------------------------------------------------------------ loading / saving

	private Target t() {
		return targets.get(Math.min(target, targets.size() - 1));
	}

	private int indexOf(String key) {
		for (int i = 0; i < targets.size(); i++) if (targets.get(i).key().equals(key)) return i;
		return -1;
	}

	/** Quick picks + your own items from the settings (items whose texture can't be found are left out). */
	private void refreshTargets() {
		targets.clear();
		targets.addAll(TARGETS);
		java.util.List<Category> cats = PackMixerConfig.loadCategories();
		for (String id : PackMixerConfig.settings().studioItems) {
			Item item = itemById(id);
			if (item == null) continue;
			String path = texturePath(item);
			if (path == null) continue;
			String key = "item:" + plain(id);
			if (indexOf(key) >= 0) continue;
			targets.add(new Target(key, categoryFor(cats, path), path, item));
		}
	}

	static String plain(String id) {
		return id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	static Item itemById(String id) {
		String full = id.contains(":") ? id : "minecraft:" + id;
		for (Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM)
			if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString().equals(full)) return item;
		return null;
	}

	/** The category a texture belongs to (null = none: then it is always used from the Studio pack). */
	static String categoryFor(java.util.List<Category> cats, String path) {
		for (Category c : cats) {
			if (c.id.equals(DefaultCategories.FULL_PACK)) continue;
			if (c.matches(path)) return c.id;
		}
		return null;
	}

	private static String readText(String path) {
		try {
			var res = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace(path));
			if (res.isEmpty()) return null;
			try (InputStream in = res.get().open()) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		} catch (Exception e) {
			return null;
		}
	}

	private static boolean exists(String path) {
		return net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace(path)).isPresent();
	}

	/** Finds the picture of an item: its item file -> model -> texture (like "textures/item/blaze_rod.png"). */
	static String texturePath(Item item) {
		String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
		String def = readText("items/" + id + ".json");
		java.util.regex.Matcher m = def == null ? null : MODEL.matcher(def);
		if (m != null && m.find()) {
			String model = readText("models/" + m.group(1) + ".json");
			if (model != null) {
				java.util.regex.Matcher t = LAYER0.matcher(model);
				if (!t.find()) t = ANY_TEXTURE.matcher(model);
				else t.reset();
				if (t.find()) {
					String tex = "textures/" + t.group(1) + ".png";
					if (exists(tex)) return tex;
				}
			}
		}
		for (String tex : new String[]{"textures/item/" + id + ".png", "textures/block/" + id + ".png"})
			if (exists(tex)) return tex;
		return null;
	}

	/** From the item table: adds the item to your list and opens it. */
	private void addItem(String id) {
		Item item = itemById(id);
		if (item == null) return;
		if (texturePath(item) == null) {
			setStatus(Component.translatable("packmixer.studio.no_texture").getString());
			return;
		}
		String key = "item:" + plain(id);
		boolean quick = false;
		for (Target q : TARGETS) // a quick pick that is this item: just open that one
			if (q.icon() == item && !q.path().contains("entity/")) {
				key = q.key();
				quick = true;
				break;
			}
		if (!quick) {
			java.util.List<String> list = PackMixerConfig.settings().studioItems;
			list.removeIf(s -> plain(s).equals(plain(id)));
			list.add(plain(id));
			while (list.size() > 30) list.remove(0);
			PackMixerConfig.saveSettings();
			refreshTargets();
		}
		int i = indexOf(key);
		if (i >= 0) {
			target = i;
			lastKey = key;
			load(true);
		}
	}

	private Component targetName(Target tg) {
		return tg.key().startsWith("item:") ? tg.icon().getName(new net.minecraft.world.item.ItemStack(tg.icon()))
				: Component.translatable("packmixer.studio.t." + tg.key());
	}

	/** Loads the texture as it is in the game right now (your packs), or Minecraft's own one. */
	private void load(boolean current) {
		NativeImage img = null;
		try {
			if (current) {
				var res = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace(t().path()));
				if (res.isPresent()) try (InputStream in = res.get().open()) {
					img = NativeImage.read(in);
				}
			}
			if (img == null) img = BuiltinPacks.vanilla(t().path().substring("textures/".length()));
		} catch (Exception e) {
			img = null;
		}
		if (img == null) {
			setSize(16, 16);
			java.util.Arrays.fill(px, 0);
		} else {
			int iw = img.getWidth(), ih = img.getHeight();
			// an animation strip (item 16 x 160): only the first picture
			if (ih > iw && ih % iw == 0 && !t().path().contains("entity/")) ih = iw;
			int f = Math.max(1, (int) Math.ceil(Math.max(iw, ih) / (double) MAX_SIZE)); // big HD textures: made smaller
			setSize(Math.max(1, iw / f), Math.max(1, ih / f));
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) px[y * w + x] = img.getPixel(x * f, y * f);
			img.close();
		}
		undo.clear();
		redo.clear();
		unsaved = false;
		dirtyTex = true;
	}

	private void setSize(int nw, int nh) {
		w = nw;
		h = nh;
		px = new int[w * h];
	}

	/** Saves into the "Testo Studio" pack and chooses it for the category, so you see it in the game at once. */
	private void save() {
		try {
			Path dir = PackMixerConfig.packsDir().resolve(PACK);
			Path file = dir.resolve("assets/minecraft/" + t().path());
			Files.createDirectories(file.getParent());
			try (NativeImage img = new NativeImage(w, h, true)) {
				for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
				img.writeToFile(file);
				img.writeToFile(dir.resolve("pack.png"));
			}
			Files.writeString(dir.resolve("pack.mcmeta"), """
					{
					  "pack": {
					    "description": "Made with Testo Studio",
					    "min_format": 75,
					    "max_format": 75
					  }
					}
					""", StandardCharsets.UTF_8);
			PackBuilder.fixFormat(dir.resolve("pack.mcmeta"));
			// the pack list is only read again when a pack folder changes: mark the folder as changed
			Files.setLastModifiedTime(dir, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.remove(DefaultCategories.FULL_PACK); // a whole pack would cover your own work
			if (t().cat() != null) sel.put(t().cat(), PACK); // (no category: always used from the Studio pack)
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
			unsaved = false;
			setStatus(Component.translatable("packmixer.studio.saved").getString());
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Studio: could not save", e);
			setStatus(Component.translatable("packmixer.studio.save_failed").getString());
		}
	}

	private void openTable() {
		this.minecraft.gui.setScreen(ItemPickerScreen.single(this, Component.translatable("packmixer.studio.table"),
				t().key().startsWith("item:") ? t().key().substring(5) : null, this::addItem));
	}

		private void setStatus(String s) {
		status = s;
		statusUntil = System.currentTimeMillis() + 3500;
	}

	// ------------------------------------------------------------------ editing

	private void snapshot() {
		undo.push(px.clone());
		while (undo.size() > 60) undo.removeLast();
		redo.clear();
		unsaved = true;
	}

	private void undo() {
		if (undo.isEmpty()) return;
		redo.push(px.clone());
		px = undo.pop();
		dirtyTex = true;
	}

	private void redo() {
		if (redo.isEmpty()) return;
		undo.push(px.clone());
		px = redo.pop();
		dirtyTex = true;
	}

	private void set(int x, int y, int c) {
		if (x < 0 || y < 0 || x >= w || y >= h) return;
		px[y * w + x] = c;
		if (mirror) px[y * w + (w - 1 - x)] = c;
		dirtyTex = true;
	}

	private void fill(int x, int y, int c) {
		if (x < 0 || y < 0 || x >= w || y >= h) return;
		int from = px[y * w + x];
		if (from == c) return;
		ArrayDeque<int[]> q = new ArrayDeque<>();
		q.add(new int[]{x, y});
		while (!q.isEmpty()) {
			int[] p = q.poll();
			int i = p[1] * w + p[0];
			if (p[0] < 0 || p[1] < 0 || p[0] >= w || p[1] >= h || px[i] != from) continue;
			px[i] = c;
			q.add(new int[]{p[0] + 1, p[1]});
			q.add(new int[]{p[0] - 1, p[1]});
			q.add(new int[]{p[0], p[1] + 1});
			q.add(new int[]{p[0], p[1] - 1});
		}
		if (mirror) { // the mirrored side too
			int mx = w - 1 - x;
			if (px[y * w + mx] == from) fill(mx, y, c);
		}
		dirtyTex = true;
	}

	/** One tool use on a pixel (first click: before that, a step for "undo"). */
	private void apply(int x, int y, boolean first, boolean right) {
		if (x < 0 || y < 0 || x >= w || y >= h) return;
		if (right || tool == Tool.PICKER) { // right click: take the colour
			int c = px[y * w + x];
			if ((c >>> 24) > 0) setColor(c);
			return;
		}
		if (first) snapshot();
		switch (tool) {
			case PEN -> line(x, y, color);
			case ERASER -> line(x, y, 0);
			case FILL -> {
				if (first) fill(x, y, color);
			}
			default -> {
			}
		}
		lastPx = x;
		lastPy = y;
	}

	/** Pen / eraser: a line from the last pixel, so fast mouse moves leave no gaps. */
	private void line(int x, int y, int c) {
		if (lastPx < 0 || !painting) {
			set(x, y, c);
			return;
		}
		int dx = Math.abs(x - lastPx), dy = -Math.abs(y - lastPy), sx = lastPx < x ? 1 : -1, sy = lastPy < y ? 1 : -1, err = dx + dy;
		int cx0 = lastPx, cy0 = lastPy;
		while (true) {
			set(cx0, cy0, c);
			if (cx0 == x && cy0 == y) break;
			int e2 = 2 * err;
			if (e2 >= dy) { err += dy; cx0 += sx; }
			if (e2 <= dx) { err += dx; cy0 += sy; }
		}
	}

	private void setColor(int c) {
		color = c | 0xFF000000;
		float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
		if (hsv[1] > 0.01f) hue = hsv[0];
		sat = hsv[1];
		val = hsv[2];
	}

	private void colorFromHsv() {
		color = 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
	}

	// ------------------------------------------------------------------ layout / widgets

	@Override
	protected void init() {
		int ww = Math.min(this.width - 16, 560), wh = Math.min(this.height - 26, 320);
		x0 = (this.width - ww) / 2;
		y0 = Math.max(18, (this.height - wh) / 2);
		x1 = x0 + ww;
		y1 = y0 + wh;
		// left: a table of what you can paint (like the Drop Protection table), "+" opens every item of the game
		int lw = 104, ly = y0 + 26, tc = 20;
		int tcols = lw / tc, trows = Math.max(1, (y1 - 26 - ly) / tc);
		int fit = tcols * trows - 1;
		java.util.List<Integer> show = new java.util.ArrayList<>();
		for (int i = 0; i < TARGETS.size() && show.size() < fit; i++) show.add(i);
		// your own items: the newest that fit (with lots of them the oldest are not shown)
		for (int i = Math.max(TARGETS.size(), targets.size() - Math.max(0, fit - show.size())); i < targets.size(); i++) show.add(i);
		for (int n = 0; n <= show.size(); n++) {
			int bx = x0 + 8 + (n % tcols) * tc, by = ly + (n / tcols) * tc;
			if (n == show.size()) { // the "+" cell
				addRenderableWidget(new Ui.FlatButton(bx, by, tc - 2, tc - 2, Component.translatable("packmixer.studio.add"), this::openTable) {
					@Override
					protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
						boolean hover = isHoveredOrFocused();
						if (hover) hoveredTarget = null;
						g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), hover ? 0x5070C0FF : 0x30101624);
						Ice.frame(g, getX(), getY(), getX() + getWidth(), getY() + getHeight(), hover ? 0xFFDCE8FA : 0x80A9D2F2, 1);
						int mx = getX() + getWidth() / 2, my = getY() + getHeight() / 2;
						g.fill(mx - 5, my - 1, mx + 5, my + 1, 0xFFFFFFFF);
						g.fill(mx - 1, my - 5, mx + 1, my + 5, 0xFFFFFFFF);
					}
				});
				break;
			}
			final int k = show.get(n);
			final Target tg = targets.get(k);
			final Ui.Icon icon = new Ui.Icon(tg.icon());
			icon.preload();
			addRenderableWidget(new Ui.FlatButton(bx, by, tc - 2, tc - 2, targetName(tg), () -> {
				if (k == target) return;
				target = k;
				lastKey = tg.key();
				load(true);
				rebuildWidgets();
			}) {
				@Override
				protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
					boolean on = k == target, hover = isHoveredOrFocused();
					if (hover) hoveredTarget = tg;
					float a = Ui.anim("studio" + tg.key(), on, 10f);
					g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), on ? Ui.mix(0x30101624, 0xA06A9CD0, a) : hover ? 0x40FFFFFF : 0x30101624);
					if (a > 0.02f) Ice.frame(g, getX(), getY(), getX() + getWidth(), getY() + getHeight(), (int) (a * 255) << 24 | 0xDCE8FA, 1);
					Ui.item(g, icon, getX() + 1, getY() + 1, 16);
					if (tg.path().contains("entity/")) { // the placed crystal: a little "3D" mark
						Ui.small(g, "3D", getX() + getWidth() - 9, getY() + getHeight() - 7, 0xFFFFD25A);
					}
				}
			});
		}
		// right: colours, colour square, rainbow bar and preview, all above the Back button
		int rw = 112, rx = x1 - 8 - rw;
		int colTop = y0 + 26, colBottom = y1 - 26;
		int avail = colBottom - colTop;
		boolean wide = w > h;
		previewBig = wide ? 64 : 48;
		int previewH = 13 + previewBig * h / w;
		palCols = 6;
		sw = 16;
		svS = Math.min(rw - 18, avail - 6 * (sw + 2) - 6 - 12 - previewH - 4);
		if (svS < 64) { // small screen: palette in 9 columns, smaller swatches
			palCols = 9;
			sw = 10;
			svS = Math.min(rw - 18, avail - 4 * (sw + 2) - 6 - 12 - previewH - 4);
		}
		if (svS < 40) { // still tight: smaller preview
			previewBig = wide ? 48 : 32;
			previewH = 13 + previewBig * h / w;
			svS = Math.min(rw - 18, avail - (PALETTE.length / palCols) * (sw + 2) - 6 - 12 - previewH - 4);
		}
		svS = Math.max(24, svS);
		palX = rx + (rw - palCols * (sw + 2)) / 2;
		palY = colTop;
		svX = rx;
		svY = palY + (PALETTE.length + palCols - 1) / palCols * (sw + 2) + 6;
		hueX = rx;
		hueY = svY + svS + 4;
		hueW = svS;
		// tools above the canvas: each button as wide as its text; what does not fit goes in a second row
		int ax0 = x0 + 8 + lw + 8, ax1 = rx - 8;
		String[] tools = {"pen", "eraser", "fill", "picker"};
		int tx = ax0, ty = y0 + 26;
		for (int i = 0; i < tools.length; i++) {
			final Tool tl = Tool.values()[i];
			Component label = Component.translatable("packmixer.studio.tool." + tools[i]);
			int bw = UiKit.w(label) + 8;
			addRenderableWidget(new Ui.TextButton(tx, ty, bw, 13, label, tool == tl, Ui.TEXT, () -> {
				tool = tl;
				rebuildWidgets();
			}));
			tx += bw + 2;
		}
		Component mirrorLabel = Component.translatable("packmixer.studio.mirror"), gridLabel = Component.translatable("packmixer.studio.grid");
		int mw = UiKit.w(mirrorLabel) + 8, gw = UiKit.w(gridLabel) + 8;
		int rest = 4 + mw + 2 + gw + 6 + 30;
		if (tx + rest > ax1) { // second row
			tx = ax0;
			ty += 15;
		} else tx += 4;
		addRenderableWidget(new Ui.TextButton(tx, ty, mw, 13, mirrorLabel, mirror, Ui.TEXT, () -> {
			mirror = !mirror;
			rebuildWidgets();
		}));
		tx += mw + 2;
		addRenderableWidget(new Ui.TextButton(tx, ty, gw, 13, gridLabel, grid, Ui.TEXT, () -> {
			grid = !grid;
			rebuildWidgets();
		}));
		tx += gw + 6;
		addRenderableWidget(new Ui.TextButton(tx, ty, 14, 13, Component.literal("↶"), false, Ui.TEXT, this::undo));
		addRenderableWidget(new Ui.TextButton(tx + 16, ty, 14, 13, Component.literal("↷"), false, Ui.TEXT, this::redo));
		// canvas in the middle, as big as fits (whole pixels)
		int areaY0 = ty + 18, areaY1 = y1 - 36;
		cell = Math.max(1, Math.min((ax1 - ax0) / w, (areaY1 - areaY0) / h));
		cx = ax0 + (ax1 - ax0 - w * cell) / 2;
		cy = areaY0 + (areaY1 - areaY0 - h * cell) / 2;
		// bottom: load / clear / save
		int bw = (ax1 - ax0 - 6) / 4;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.studio.vanilla"), b -> {
			snapshotLoad(false);
		}).bounds(ax0, y1 - 22, bw, 14).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.studio.current"), b -> snapshotLoad(true))
				.bounds(ax0 + bw + 2, y1 - 22, bw, 14).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.studio.clear"), b -> {
			snapshot();
			java.util.Arrays.fill(px, 0);
			dirtyTex = true;
		}).bounds(ax0 + 2 * (bw + 2), y1 - 22, bw, 14).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.studio.save"), b -> save())
				.bounds(ax0 + 3 * (bw + 2), y1 - 22, bw, 14).light().build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.settings.back"), b -> onClose())
				.bounds(x1 - 8 - 50, y1 - 22, 50, 14).build());
	}

	/** Loading over your work can be undone too. */
	private void snapshotLoad(boolean current) {
		int[] before = px.clone();
		int bw = w, bh = h;
		load(current);
		if (bw == w && bh == h) {
			undo.push(before);
			unsaved = true;
		}
		rebuildWidgets();
	}

	// ------------------------------------------------------------------ input

	private int[] cellAt(double mx, double my) {
		if (mx < cx || my < cy || mx >= cx + w * cell || my >= cy + h * cell) return null;
		return new int[]{(int) ((mx - cx) / cell), (int) ((my - cy) / cell)};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		int b = event.button();
		int[] p = cellAt(mx, my);
		if (p != null && (b == LEFT || b == RIGHT)) {
			painting = true;
			lastPx = -1;
			apply(p[0], p[1], true, b == RIGHT);
			return true;
		}
		if (b == LEFT && pickColor(mx, my)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (painting) {
			int[] p = cellAt(event.x(), event.y());
			if (p != null && (p[0] != lastPx || p[1] != lastPy)) apply(p[0], p[1], false, event.button() == RIGHT);
			return true;
		}
		if (event.button() == LEFT && pickColor(event.x(), event.y())) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		painting = false;
		lastPx = -1;
		return super.mouseReleased(event);
	}

	/** Palette, colour square (saturation / brightness) and the rainbow bar (hue). */
	private boolean pickColor(double mx, double my) {
		for (int i = 0; i < PALETTE.length; i++) {
			int sx = palX + (i % palCols) * (sw + 2), sy = palY + (i / palCols) * (sw + 2);
			if (mx >= sx && mx < sx + sw && my >= sy && my < sy + sw) {
				if ((PALETTE[i] >>> 24) == 0) tool = Tool.ERASER;
				else setColor(PALETTE[i]);
				if (tool == Tool.ERASER && (PALETTE[i] >>> 24) != 0) tool = Tool.PEN;
				rebuildWidgets();
				return true;
			}
		}
		if (mx >= svX && mx < svX + svS && my >= svY && my < svY + svS) {
			sat = (float) Math.max(0, Math.min(1, (mx - svX) / (svS - 1)));
			val = 1f - (float) Math.max(0, Math.min(1, (my - svY) / (svS - 1)));
			colorFromHsv();
			return true;
		}
		if (mx >= hueX && mx < hueX + hueW && my >= hueY && my < hueY + 8) {
			hue = (float) Math.max(0, Math.min(0.999, (mx - hueX) / (hueW - 1)));
			colorFromHsv();
			return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ drawing

	/** The canvas as a texture (only uploaded again when something changed). */
	private void uploadTex() {
		if (!dirtyTex && tex != null) return;
		var tm = net.minecraft.client.Minecraft.getInstance().getTextureManager();
		if (tex == null || texW != w || texH != h) {
			if (texId != null) tm.release(texId);
			texId = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "studio/canvas_" + w + "x" + h);
			tex = new DynamicTexture(() -> "testo studio", new NativeImage(w, h, true));
			tm.register(texId, tex);
			texW = w;
			texH = h;
		}
		NativeImage img = tex.getPixels();
		if (img == null) return;
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
		tex.upload();
		dirtyTex = false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ui.header(g, this.width, null);
		Ice.on = true;
		try {
			Ice.window(g, x0, y0, x1, y1);
			UiKit.str(g, Component.translatable("packmixer.studio"), x0 + 12, y0 + 9, 0xFFFFFFFF, true);
			Ui.small(g, Component.translatable("packmixer.studio.sub").getString(), x0 + 18 + UiKit.w(Component.translatable("packmixer.studio")),
					y0 + 10, 0xFFC9D4E6);
			Target shownTarget = hoveredTarget != null ? hoveredTarget : t();
			hoveredTarget = null;
			String nm = targetName(shownTarget).getString() + (shownTarget.path().contains("entity/")
					? " · " + Component.translatable("packmixer.studio.placed").getString() : "");
			UiKit.str(g, nm, x1 - 12 - UiKit.w(nm), y0 + 9, 0xFFDCE8FA, true);
			drawCanvas(g, mouseX, mouseY);
			drawColors(g);
			drawPreview(g);
			super.extractRenderState(g, mouseX, mouseY, delta);
			String foot = System.currentTimeMillis() < statusUntil ? status
					: Component.translatable(unsaved ? "packmixer.studio.unsaved" : "packmixer.studio.hint").getString();
			Ui.smallWrapped(g, foot, cx, cy + h * cell + 4, w * cell - 34, 1, System.currentTimeMillis() < statusUntil ? Ui.GOOD : Ui.FAINT);
		} finally {
			Ice.on = false;
		}
	}

	private void drawCanvas(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int cw = w * cell, ch = h * cell;
		g.fill(cx - 2, cy - 2, cx + cw + 2, cy + ch + 2, 0xFF0C0A14);
		// checkerboard = see-through
		int ck = Math.max(4, cell);
		for (int y = 0; y < ch; y += ck)
			for (int x = 0; x < cw; x += ck)
				g.fill(cx + x, cy + y, cx + Math.min(cw, x + ck), cy + Math.min(ch, y + ck), ((x / ck + y / ck) & 1) == 0 ? 0xFF3A3846 : 0xFF2A2834);
		uploadTex();
		if (texId != null) g.blit(RenderPipelines.GUI_TEXTURED, texId, cx, cy, 0f, 0f, cw, ch, w, h, w, h, -1);
		if (grid && cell >= 5) {
			for (int x = 0; x <= w; x++) g.fill(cx + x * cell, cy, cx + x * cell + 1, cy + ch, x % 8 == 0 ? 0x50FFFFFF : 0x22FFFFFF);
			for (int y = 0; y <= h; y++) g.fill(cx, cy + y * cell, cx + cw, cy + y * cell + 1, y % 8 == 0 ? 0x50FFFFFF : 0x22FFFFFF);
		}
		if (mirror) g.fill(cx + cw / 2, cy - 4, cx + cw / 2 + 1, cy + ch + 4, 0x90FFD25A);
		int[] p = cellAt(mouseX, mouseY);
		if (p != null) { // which pixel the mouse is on
			int hx = cx + p[0] * cell, hy = cy + p[1] * cell;
			int c = tool == Tool.ERASER ? 0x80FFFFFF : (color & 0xFFFFFF) | 0xA0000000;
			g.fill(hx, hy, hx + cell, hy + cell, c);
			Ui.small(g, (p[0] + 1) + ", " + (p[1] + 1), cx + cw - 30, cy + ch + 4, Ui.FAINT);
		}
	}

	private void drawColors(GuiGraphicsExtractor g) {
		for (int i = 0; i < PALETTE.length; i++) {
			int sx = palX + (i % palCols) * (sw + 2), sy = palY + (i / palCols) * (sw + 2);
			if ((PALETTE[i] >>> 24) == 0) { // see-through = eraser
				g.fill(sx, sy, sx + sw, sy + sw, 0xFF3A3846);
				g.fill(sx, sy, sx + sw / 2, sy + sw / 2, 0xFF2A2834);
				g.fill(sx + sw / 2, sy + sw / 2, sx + sw, sy + sw, 0xFF2A2834);
			} else g.fill(sx, sy, sx + sw, sy + sw, PALETTE[i]);
			boolean on = PALETTE[i] == color && tool != Tool.ERASER || (PALETTE[i] >>> 24) == 0 && tool == Tool.ERASER;
			int fc = on ? 0xFFFFFFFF : 0x40FFFFFF;
			g.fill(sx - 1, sy - 1, sx + sw + 1, sy, fc);
			g.fill(sx - 1, sy + sw, sx + sw + 1, sy + sw + 1, fc);
			g.fill(sx - 1, sy, sx, sy + sw, fc);
			g.fill(sx + sw, sy, sx + sw + 1, sy + sw, fc);
		}
		// colour square: left to right more colour, top to bottom darker
		int steps = Math.max(2, svS / 3);
		for (int i = 0; i < steps; i++) {
			int xA = svX + i * svS / steps, xB = svX + (i + 1) * svS / steps;
			float s = i / (float) (steps - 1);
			int top = 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, s, 1f) & 0xFFFFFF);
			g.fillGradient(xA, svY, xB, svY + svS, top, 0xFF000000);
		}
		int mx = svX + Math.round(sat * (svS - 1)), my = svY + Math.round((1 - val) * (svS - 1));
		g.fill(mx - 2, my - 2, mx + 3, my - 1, 0xFFFFFFFF);
		g.fill(mx - 2, my + 2, mx + 3, my + 3, 0xFFFFFFFF);
		g.fill(mx - 2, my - 1, mx - 1, my + 2, 0xFFFFFFFF);
		g.fill(mx + 2, my - 1, mx + 3, my + 2, 0xFFFFFFFF);
		// rainbow bar
		for (int i = 0; i < hueW; i += 2)
			g.fill(hueX + i, hueY, hueX + i + 2, hueY + 8, 0xFF000000 | (java.awt.Color.HSBtoRGB(i / (float) hueW, 1f, 1f) & 0xFFFFFF));
		int hx = hueX + Math.round(hue * (hueW - 1));
		g.fill(hx - 1, hueY - 2, hx + 2, hueY + 10, 0xFFFFFFFF);
		// current colour
		int bx = svX + svS + 4, by = svY;
		g.fill(bx, by, bx + 14, by + 28, 0xFF000000 | color);
		g.fill(bx, by + 28, bx + 14, by + 29, 0x60FFFFFF);
	}

	/** Your work small, like in the hotbar / big, like in the hand. */
	private void drawPreview(GuiGraphicsExtractor g) {
		if (texId == null) return;
		int py = hueY + 12, rx = svX;
		boolean wide = w > h;
		int s1 = wide ? 32 : 16, s2 = previewBig;
		int h1 = s1 * h / w, h2 = s2 * h / w;
		Ui.small(g, Component.translatable("packmixer.studio.preview").getString(), rx, py, Ui.FAINT);
		g.fill(rx, py + 9, rx + s1 + 4, py + 13 + h1, 0x40000000);
		g.blit(RenderPipelines.GUI_TEXTURED, texId, rx + 2, py + 11, 0f, 0f, s1, h1, w, h, w, h, -1);
		g.fill(rx + s1 + 8, py + 9, rx + s1 + 12 + s2, py + 13 + h2, 0x40000000);
		g.blit(RenderPipelines.GUI_TEXTURED, texId, rx + s1 + 10, py + 11, 0f, 0f, s2, h2, w, h, w, h, -1);
	}

	@Override
	public void removed() {
		if (texId != null) net.minecraft.client.Minecraft.getInstance().getTextureManager().release(texId);
		texId = null;
		tex = null;
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
	}

	// ------------------------------------------------------------------ autotest

	/** Autotest: paint a little picture, the same way a player would (pen, fill, mirror). */
	void testPaint() {
		tool = Tool.PEN;
		setColor(0xFF2A7CFF);
		painting = true;
		lastPx = -1;
		for (int i = 0; i < Math.min(w, h); i++) apply(i, i, i == 0, false);
		painting = false;
		mirror = true;
		setColor(0xFFFF3B3B);
		painting = true;
		lastPx = -1;
		for (int i = 0; i < h / 2; i++) apply(1, i, i == 0, false);
		painting = false;
		mirror = false;
		rebuildWidgets();
	}

	void testSelect(int i) {
		target = i;
		lastKey = targets.get(i).key();
		load(true);
		rebuildWidgets();
	}

	void testSave() {
		save();
	}

	void testAdd(String id) {
		addItem(id);
		rebuildWidgets();
	}

	int testTargets() {
		return targets.size();
	}

	String testInfo() {
		int n = 0;
		for (int c : px) if ((c >>> 24) > 0) n++;
		return t().key() + " " + w + "x" + h + " pixels=" + n + " undo=" + undo.size();
	}
}
