package de.testo.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Pick items by clicking them: every item of the game in a grid, with a search field (name or id) and scrolling.
 * Used for Drop Protection, Durability Protection and Dropped Items. Entries with * (like "*_sword") stay as they are.
 */
public final class ItemPickerScreen extends Screen implements Backdrop.Still {
	private record Entry(Item item, String id, String name, Ui.Icon icon) {
	}

	private static List<Entry> all;

	private final Screen parent;
	private final Component heading;
	private final List<String> chosen;
	private final Consumer<List<String>> done;
	private final List<Entry> shown = new ArrayList<>();
	private EditBox search;
	private String query = "";
	private boolean onlyChosen;
	private int row, rows, cols, cell, gx, gy, x0, y0, x1, y1;
	private final Ui.Glide glide = new Ui.Glide();
	private final java.util.List<net.minecraft.client.gui.components.AbstractWidget> cells = new java.util.ArrayList<>();
	private Entry hovered;
	/** Pick one item: a click chooses it and closes (used by the Studio). */
	private boolean single;

	ItemPickerScreen(Screen parent, Component heading, List<String> current, Consumer<List<String>> done) {
		super(heading);
		this.parent = parent;
		this.heading = heading;
		this.chosen = new ArrayList<>(current);
		this.done = done;
	}

	private static List<Entry> items() {
		if (all == null) {
			List<Entry> list = new ArrayList<>();
			for (Item item : BuiltInRegistries.ITEM) {
				if (item == Items.AIR) continue;
				String id = BuiltInRegistries.ITEM.getKey(item).toString();
				String name = I18n.get(item.getDescriptionId());
				list.add(new Entry(item, id, name, new Ui.Icon(item)));
			}
			all = list;
		}
		return all;
	}

	private static String plain(String id) {
		return id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	private boolean isChosen(Entry e) {
		for (String c : chosen) {
			String p = c.trim().toLowerCase(Locale.ROOT);
			if (p.isEmpty()) continue;
			if (!p.contains(":")) p = "minecraft:" + p;
			if (p.equals(e.id) || (p.contains("*") && DurabilityGuard.matches(e.id, p))) return true;
		}
		return false;
	}

	/** A table where one click picks one item and goes back. */
	static ItemPickerScreen single(Screen parent, Component heading, String current, Consumer<String> done) {
		ItemPickerScreen s = new ItemPickerScreen(parent, heading, current == null ? List.of() : List.of(current),
				list -> {
					if (!list.isEmpty()) done.accept(list.get(0));
				});
		s.single = true;
		return s;
	}

	private void toggle(Entry e) {
		if (single) {
			chosen.clear();
			chosen.add(plain(e.id));
			onClose();
			return;
		}
		boolean removed = chosen.removeIf(c -> {
			String p = c.trim().toLowerCase(Locale.ROOT);
			return p.equals(e.id) || p.equals(plain(e.id));
		});
		if (!removed) chosen.add(plain(e.id));
	}

	private void filter() {
		shown.clear();
		String q = query.trim().toLowerCase(Locale.ROOT);
		for (Entry e : items()) {
			if (onlyChosen && !isChosen(e)) continue;
			if (q.isEmpty() || e.id.contains(q) || e.name.toLowerCase(Locale.ROOT).contains(q)) shown.add(e);
		}
	}

	@Override
	protected void init() {
		int w = Math.min(this.width - 20, 420), h = Math.min(this.height - 20, 300);
		x0 = (this.width - w) / 2;
		y0 = (this.height - h) / 2;
		x1 = x0 + w;
		y1 = y0 + h;
		if (search == null) {
			search = new EditBox(this.font, 0, 0, 160, 14, Component.translatable("packmixer.search"));
			search.setMaxLength(50);
			search.setHint(Component.translatable("packmixer.picker.search"));
			search.setResponder(v -> {
				query = v;
				row = 0;
				rebuildWidgets();
				setFocused(search);
				search.setFocused(true);
			});
		}
		search.setX(x0 + 12);
		search.setY(y0 + 26);
		search.setWidth(Math.min(180, w / 2));
		addRenderableWidget(search);
		if (!single) addOnlyChosen();
		layoutGrid();
	}

	private void addOnlyChosen() {
		int fw = this.font.width(Component.translatable("packmixer.picker.only_chosen")) + 30;
		Ui.GlassButton only = Ui.glass(Component.translatable("packmixer.picker.only_chosen"), b -> {
			onlyChosen = !onlyChosen;
			row = 0;
			rebuildWidgets();
		}).bounds(x1 - 12 - fw, y0 + 26, fw, 14).build();
		only.switchState = () -> onlyChosen;
		only.plainLabel = Component.translatable("packmixer.picker.only_chosen");
		addRenderableWidget(only);
	}

	private void layoutGrid() {
		filter();
		cell = 20;
		gx = x0 + 12;
		gy = y0 + 46;
		cols = Math.max(1, (x1 - 20 - gx) / cell);
		rows = Math.max(1, (y1 - 46 - gy) / cell);
		int total = (shown.size() + cols - 1) / cols;
		row = Math.max(0, Math.min(row, total - rows));
		cells.clear();
		for (int i = 0; i < rows * cols; i++) {
			int idx = (row * cols) + i;
			if (idx >= shown.size()) break;
			Entry e = shown.get(idx);
			e.icon.preload();
			int cx = gx + (i % cols) * cell, cy = gy + (i / cols) * cell;
			cells.add(addRenderableWidget(new Ui.FlatButton(cx, cy, cell - 2, cell - 2, Component.literal(e.name), () -> {
				toggle(e);
				if (onlyChosen) rebuildWidgets();
			}) {
				@Override
				protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
					boolean on = isChosen(e), hover = isHoveredOrFocused();
					if (hover) hovered = e;
					float a = Ui.anim("pick" + e.id, on, 10f);
					g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), on ? Ui.mix(0x30101624, 0xA06A9CD0, a) : hover ? 0x40FFFFFF : 0x30101624);
					if (a > 0.02f) Ice.frame(g, getX(), getY(), getX() + getWidth(), getY() + getHeight(), (int) (a * 255) << 24 | 0xDCE8FA, 1);
					Ui.item(g, e.icon, getX() + 1, getY() + 1, 16);
					if (on) g.fill(getX() + getWidth() - 4, getY() + 1, getX() + getWidth() - 1, getY() + 4, 0xFF7CFFB2);
				}
			}));
		}
		// bottom: clear, done (one-pick table: only back)
		int bw = 90;
		if (single) {
			addRenderableWidget(Ui.glass(Component.translatable("packmixer.settings.back"), b -> {
				chosen.clear();
				onClose();
			}).bounds(x1 - 12 - bw, y1 - 22, bw, 15).build());
			return;
		}
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.picker.clear"), b -> {
			chosen.removeIf(c -> !c.contains("*"));
			rebuildWidgets();
		}).bounds(x0 + 12, y1 - 22, bw, 15).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.picker.done"), b -> onClose()).bounds(x1 - 12 - bw, y1 - 22, bw, 15).build());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0) {
			int before = row, dir = scrollY > 0 ? -1 : 1;
			row += dir;
			int total = (shown.size() + cols - 1) / cols;
			row = Math.max(0, Math.min(row, Math.max(0, total - rows)));
			if (row != before) glide.kick(dir * cell); // glide instead of jumping
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ice.on = true;
		try {
			Ui.header(g, this.width, null);
			Ice.window(g, x0, y0, x1, y1, 10);
			g.text(this.font, heading, x0 + 12, y0 + 9, 0xFFFFFFFF, true);
			int n = 0;
			for (String c : chosen) if (!c.isBlank()) n++;
			String count = single ? Component.translatable("packmixer.picker.found", shown.size()).getString()
					: Component.translatable("packmixer.picker.count", n, shown.size()).getString();
			g.text(this.font, count, x1 - 12 - this.font.width(count), y0 + 9, 0xFFC9D4E6, true);
			// scroll bar
			int total = Math.max(1, (shown.size() + cols - 1) / cols);
			int barH = y1 - 46 - gy;
			if (total > rows) {
				int th = Math.max(10, barH * rows / total), ty = gy + (barH - th) * row / Math.max(1, total - rows);
				g.fill(x1 - 14, gy, x1 - 12, gy + barH, 0x40A9D2F2);
				g.fill(x1 - 15, ty, x1 - 11, ty + th, 0xFFDCE8FA);
			}
			hovered = null;
			int glideY = Math.round(glide.now());
			if (glideY != 0) Ui.hide(cells);
			super.extractRenderState(g, mouseX, mouseY, delta);
			if (glideY != 0) Ui.drawShifted(g, cells, glideY, gx - 2, gy - 1, x1 - 16, gy + rows * cell, mouseX, mouseY, delta);
			if (shown.isEmpty()) {
				String none = Component.translatable("packmixer.picker.none").getString();
				g.text(this.font, none, (x0 + x1) / 2 - this.font.width(none) / 2, gy + 30, 0xFFC9D4E6, true);
			}
			if (hovered != null) {
				String t = hovered.name + "  ·  " + plain(hovered.id);
				g.text(this.font, t, (x0 + x1) / 2 - this.font.width(t) / 2, y1 - 38, 0xFFFFFFFF, true);
			}
		} finally {
			Ice.on = false;
		}
	}

	@Override
	public void onClose() {
		done.accept(new ArrayList<>(chosen));
		this.minecraft.gui.setScreen(parent);
	}
}
