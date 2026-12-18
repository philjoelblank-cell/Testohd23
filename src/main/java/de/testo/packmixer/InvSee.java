package de.testo.packmixer;

import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.RecipeBookType;
import de.testo.packmixer.mixin.ContainerScreenAccessor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import java.util.WeakHashMap;

/**
 * /invsee on servers that have it (like HugoSMP): the server opens a chest with the other player's inventory. Next to
 * it, on the left, we show the player's name and how many of the chosen items (Mods > InvSee list) are in there.
 * Nothing is sent anywhere; we only count what the server shows you.
 */
final class InvSee {
	private static String lastName = "";
	private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientPacketListener> lastConnection;
	private static long lastAt;
	private static final Map<Screen, String> TARGETS = new WeakHashMap<>();
	private static Map<String, Item> byId;

	static void register() {
		ClientSendMessageEvents.COMMAND.register(InvSee::onCommand);
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?> cs)) return;
			boolean own = screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
			if (!TARGETS.containsKey(screen)) {
				// A pending request belongs to one connection and the next container only.
				boolean pending = lastAt != 0 && lastConnection != null && lastConnection.get() == client.getConnection()
						&& System.currentTimeMillis() - lastAt <= 6000;
				lastAt = 0;
				lastConnection = null;
				if (!own) {
					if (!pending || !(cs.getMenu() instanceof ChestMenu)) return;
					if (screen.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
							&& (tr.getKey().equals("container.chest") || tr.getKey().equals("container.chestDouble"))) return;
					TARGETS.put(screen, lastName);
				}
			}
			Panel panel = new Panel();
			ScreenEvents.afterExtract(screen).register((sc, g, mx, my, delta) -> {
				var cfg = PackMixerConfig.settings();
				panel.layout = null;
				if (AutoTest.ENABLED) AutoTest.invFrame = null;
				if (client.player == null || !cfg.invseeOverlay || (own && !cfg.invseeOwn)) return;
				String name = own ? client.player.getGameProfile().name() : TARGETS.getOrDefault(sc, "");
				draw(cs, g, name, own, panel, mx, my);
			});
			ScreenMouseEvents.allowMouseScroll(screen).register((sc, x, y, horizontal, vertical) -> {
				if (panel.layout == null || !panel.layout.header(x, y) || vertical == 0 || panel.drag
						|| !cs.getMenu().getCarried().isEmpty()) return true;
				var cfg = PackMixerConfig.settings();
				cfg.invseeScale = InvSeeLayout.limit(Math.round((cfg.invseeScale + Math.copySign(0.1, vertical)) * 100) / 100.0);
				panel.dirty = true;
				return false;
			});
			ScreenMouseEvents.allowMouseClick(screen).register((sc, event) -> {
				if (panel.layout == null || event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || !cs.getMenu().getCarried().isEmpty()
						|| !panel.layout.header(event.x(), event.y())) return true;
				panel.dx = (int) event.x() - panel.layout.x();
				panel.dy = (int) event.y() - panel.layout.y();
				panel.drag = true;
				return false;
			});
			ScreenMouseEvents.allowMouseRelease(screen).register((sc, event) -> {
				if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || !panel.drag) return true;
				panel.finish();
				return false;
			});
			ScreenEvents.remove(screen).register(sc -> panel.finish());
		});
	}

	private static final class Panel {
		InvSeeLayout layout;
		int dx, dy;
		boolean drag, dirty;
		void finish() {
			if (drag || dirty) PackMixerConfig.saveSettings();
			drag = dirty = false;
		}
	}

	/** You typed a command: remember it if it is /invsee (or /openinv) and whose inventory you asked for. */
	static void onCommand(String command) {
		String[] p = command.trim().split("\\s+");
		if (p.length == 0) return;
		String c = p[0].toLowerCase(Locale.ROOT);
		if (c.contains(":")) c = c.substring(c.indexOf(':') + 1);
		if (!c.equals("invsee") && !c.equals("openinv")) return;
		String name = p.length > 1 ? p[1] : "";
		// the name as the player has it (right capital letters), from the player list
		net.minecraft.client.multiplayer.ClientPacketListener conn = Minecraft.getInstance().getConnection();
		if (conn != null && !name.isEmpty()) for (net.minecraft.client.multiplayer.PlayerInfo pi : conn.getOnlinePlayers())
			if (pi.getProfile().name().equalsIgnoreCase(name)) name = pi.getProfile().name();
		lastName = name;
		lastConnection = new java.lang.ref.WeakReference<>(conn);
		lastAt = System.currentTimeMillis();
	}

	private static Item item(String id) {
		if (byId == null) {
			Map<String, Item> m = new HashMap<>();
			for (Item it : BuiltInRegistries.ITEM) m.put(BuiltInRegistries.ITEM.getKey(it).toString(), it);
			byId = m;
		}
		return byId.get(id);
	}

	/** One line of the list: which item, its icon and name, how many. */
	record Row(ItemStack icon, Component name, int count) {
	}

	/** Counts the chosen items in the window's own slots (not in your inventory at the bottom). */
	static List<Row> rows(AbstractContainerMenu menu) {
		return rows(menu, null);
	}

	private static List<Row> rows(AbstractContainerMenu menu, Inventory own) {
		List<Row> out = new java.util.ArrayList<>();
		for (String raw : PackMixerConfig.settings().invseeItems) {
			if (raw == null || raw.isBlank()) continue;
			String pat = raw.trim().toLowerCase(Locale.ROOT);
			if (!pat.contains(":")) pat = "minecraft:" + pat;
			boolean wild = pat.contains("*");
			int n = 0;
			ItemStack first = ItemStack.EMPTY;
			int size = own != null ? own.getContainerSize() : menu == null ? 0 : menu.slots.size();
			for (int i = 0; i < size; i++) {
				if (own == null && menu.slots.get(i).container instanceof Inventory) continue;
				ItemStack st = own == null ? menu.slots.get(i).getItem() : own.getItem(i);
				if (st.isEmpty()) continue;
				String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
				if (wild ? DurabilityGuard.matches(id, pat) : id.equals(pat)) {
					n += st.getCount();
					if (first.isEmpty()) first = st;
				}
			}
			ItemStack icon;
			Component name;
			if (!wild) {
				Item it = item(pat);
				if (it == null) continue;
				icon = new ItemStack(it);
				name = icon.getHoverName();
			} else {
				icon = first.isEmpty() ? ItemStack.EMPTY : new ItemStack(first.getItem());
				name = Component.literal(raw.trim());
			}
			out.add(new Row(icon, name, n));
		}
		return out;
	}

	static void draw(AbstractContainerScreen<?> cs, GuiGraphicsExtractor g, String who, boolean own, Panel panel, int mx, int my) {
		List<Row> rows = rows(cs.getMenu(), own ? Minecraft.getInstance().player.getInventory() : null);
		if (rows.isEmpty()) return;
		Font font = Minecraft.getInstance().font;
		var area = (ContainerScreenAccessor) cs;
		int left = area.packmixer$leftPos(), top = area.packmixer$topPos();
		int right = left + area.packmixer$imageWidth(), bottom = top + area.packmixer$imageHeight();
		if (cs instanceof InventoryScreen && Minecraft.getInstance().player.getRecipeBook().isOpen(RecipeBookType.CRAFTING)) {
			// In wide mode the book sits to the left. On narrow screens it replaces the central inventory.
			// Include the category tabs that stick out beyond the main recipe panel.
			int bookLeft = cs.width < 379 ? (cs.width - 147) / 2 : left - 151;
			left = Math.max(0, Math.min(left, bookLeft - 33));
			top = Math.min(top, (cs.height - 166) / 2);
			bottom = Math.max(bottom, top + 166);
		}
		String title = who.isEmpty() ? "InvSee" : who;
		var metrics = measure(font, title, rows);
		var cfg = PackMixerConfig.settings();
		InvSeeLayout box = InvSeeLayout.fit(cs.width, cs.height, left, top, right, bottom, metrics.full(),
				metrics.count(), font.width(title), rows.size(), cfg.invseeScale, cfg.invseeX, cfg.invseeY);
		if (box == null) return;
		if (panel.drag) {
			cfg.invseeX = InvSeeLayout.relative(mx - panel.dx, cs.width, box.pixelsWide());
			cfg.invseeY = InvSeeLayout.relative(my - panel.dy, cs.height, box.pixelsHigh());
			box = InvSeeLayout.fit(cs.width, cs.height, left, top, right, bottom, metrics.full(),
					metrics.count(), font.width(title), rows.size(), cfg.invseeScale, cfg.invseeX, cfg.invseeY);
		}
		panel.layout = box;
		if (AutoTest.ENABLED) AutoTest.invFrame = new AutoTest.InvFrame(cs, who, rows, box);
		g.nextStratum();
		renderPanel(g, font, rows, title, box, box.x(), box.y(), box.scale());
	}

	private record Metrics(int full, int count) {}

	private static Metrics measure(Font font, String title, List<Row> rows) {
		int full = font.width(title) + 16, countWidth = 0;
		for (Row r : rows) {
			int digits = font.width("x" + r.count());
			countWidth = Math.max(countWidth, digits);
			full = Math.max(full, 42 + font.width(r.name()) + digits);
		}
		return new Metrics(full, countWidth);
	}

	/** Same labels, counts and renderer as the inventory. No screen listeners or changes to its saved position. */
	static void preview(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		List<Row> rows = rows(null, mc.player == null ? null : mc.player.getInventory());
		if (rows.isEmpty()) {
			g.centeredText(mc.font, Component.translatable("packmixer.invsee.picker_title"), x + w / 2, y + h / 2 - 4, 0xFFCCD5E3);
			return;
		}
		String title = mc.player == null ? "InvSee" : mc.player.getGameProfile().name();
		var metrics = measure(mc.font, title, rows);
		var window = mc.getWindow();
		int normal = window.calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
		int sw = Math.ceilDiv(window.getWidth(), normal), sh = Math.ceilDiv(window.getHeight(), normal);
		int left = (sw - 176) / 2, top = (sh - 166) / 2;
		var box = InvSeeLayout.fit(sw, sh, left, top, left + 176, top + 166, metrics.full(), metrics.count(),
				mc.font.width(title), rows.size(), PackMixerConfig.settings().invseeScale, -1, -1);
		if (box == null || w < 8 || h < 8) return;
		// GuiFit may temporarily use a smaller GUI scale than the actual inventory.
		float scale = box.scale() * normal / window.getGuiScale();
		scale = Math.min(scale, Math.min((w - 6f) / box.width(), (h - 6f) / 43));
		int shown = Math.clamp((int)(((h - 6) / scale - 26) / 17), 1, box.shown());
		int height = 26 + 17 * shown;
		var sample = new InvSeeLayout(0, 0, box.width(), height, shown, scale, box.compact());
		int px = x + (w - sample.pixelsWide()) / 2, py = y + (h - sample.pixelsHigh()) / 2;
		renderPanel(g, mc.font, rows, title, sample, px, py, scale);
	}

	private static void renderPanel(GuiGraphicsExtractor g, Font font, List<Row> rows, String title,
			InvSeeLayout box, int x, int y, float scale) {
		g.pose().pushMatrix();
		try {
			g.pose().translate(x, y);
			g.pose().scale(scale, scale);
			paint(g, font, rows, title, box);
		} finally {
			g.pose().popMatrix();
		}
	}

	private static void paint(GuiGraphicsExtractor g, Font font, List<Row> rows, String title, InvSeeLayout box) {
		int x0 = 0, y0 = 0, x1 = box.width(), y1 = box.height(), shown = box.shown();
		boolean compact = box.compact();
		title = shorten(font, title, x1 - 14);
		// plain: dark, a little see-through, thin frame (no menu style)
		g.fill(x0, y0, x1, y1, 0xD0141414);
		g.fill(x0, y0, x1, y0 + 1, 0xFF3A3A3A);
		g.fill(x0, y1 - 1, x1, y1, 0xFF3A3A3A);
		g.fill(x0, y0, x0 + 1, y1, 0xFF3A3A3A);
		g.fill(x1 - 1, y0, x1, y1, 0xFF3A3A3A);
		g.text(font, title, x0 + 8, y0 + 7, 0xFFFFFFFF, true);
		g.fill(x0 + 1, y0 + 18, x1 - 1, y0 + 19, 0xFFE8B83A);
		int y = y0 + 23;
		int page = rows.size() > shown ? (int)((System.currentTimeMillis() / 4000) % ((rows.size() + shown - 1) / shown)) : 0;
		for (Row r : rows.subList(page * shown, Math.min(rows.size(), (page + 1) * shown))) {
			if (!r.icon().isEmpty()) Ui.item(g, r.icon(), x0 + 6, y - 1, 16);
			String c = "x" + r.count();
			if (compact) {
				g.text(font, c, x0 + 26, y + 3, r.count() > 0 ? 0xFFFFC832 : 0xFF8A90A0, true);
			} else {
				g.text(font, shorten(font, r.name().getString(), x1 - 40 - font.width(c)), x0 + 26, y + 3, r.count() > 0 ? 0xFF7CFF6A : 0xFF8A90A0, true);
				g.text(font, c, x1 - 8 - font.width(c), y + 3, r.count() > 0 ? 0xFFFFC832 : 0xFF8A90A0, true);
			}
			y += 17;
		}
	}

	private static String shorten(Font font, String text, int width) {
		return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
	}

	private InvSee() {
	}
}
