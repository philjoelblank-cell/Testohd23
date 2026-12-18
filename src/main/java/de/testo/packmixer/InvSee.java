package de.testo.packmixer;

import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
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
	private static long lastAt;
	private static final Map<Screen, String> TARGETS = new WeakHashMap<>();
	private static Map<String, Item> byId;

	static void register() {
		ClientSendMessageEvents.COMMAND.register(InvSee::onCommand);
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?> cs)) return;
			boolean own = screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
			if (!own && !TARGETS.containsKey(screen)) {
				if (!(cs.getMenu() instanceof ChestMenu) || lastAt == 0 || System.currentTimeMillis() - lastAt > 6000) return;
				TARGETS.put(screen, lastName);
				lastAt = 0;
			}
			Panel panel = new Panel();
			ScreenEvents.afterRender(screen).register((sc, g, mx, my, delta) -> {
				var cfg = PackMixerConfig.settings();
				panel.visible = false;
				if (client.player == null || !cfg.invseeOverlay || (own && !cfg.invseeOwn)) return;
				String name = own ? client.getUser().getName() : TARGETS.getOrDefault(sc, "");
				draw(cs, g, name, own, panel, mx, my);
			});
			ScreenMouseEvents.allowMouseClick(screen).register((sc, event) -> {
				if (!panel.visible || event.button() != 0 || !cs.getMenu().getCarried().isEmpty()
						|| event.x() < panel.x || event.x() >= panel.x + panel.w
						|| event.y() < panel.y || event.y() >= panel.y + 19) return true;
				panel.dx = (int) event.x() - panel.x;
				panel.dy = (int) event.y() - panel.y;
				panel.drag = true;
				return false;
			});
			ScreenMouseEvents.allowMouseRelease(screen).register((sc, event) -> {
				if (event.button() != 0 || !panel.drag) return true;
				panel.finish();
				return false;
			});
			ScreenEvents.remove(screen).register(sc -> panel.finish());
		});
	}

	private static final class Panel {
		int x, y, w, dx, dy;
		boolean drag, visible;
		void finish() {
			if (drag) PackMixerConfig.saveSettings();
			drag = false;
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
			int size = own == null ? menu.slots.size() : own.getContainerSize();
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

	static void draw(AbstractContainerScreen<?> cs, GuiGraphics g, String who, boolean own, Panel panel, int mx, int my) {
		List<Row> rows = rows(cs.getMenu(), own ? Minecraft.getInstance().player.getInventory() : null);
		if (rows.isEmpty()) return;
		Font font = Minecraft.getInstance().font;
		int imageH = cs.getMenu() instanceof ChestMenu cm ? 114 + cm.getRowCount() * 18 : 166;
		int guiLeft = (cs.width - 176) / 2, guiTop = (cs.height - imageH) / 2;
		String title = who.isEmpty() ? "InvSee" : who;
		int w = font.width(title) + 30;
		for (Row r : rows) w = Math.max(w, 22 + font.width(r.name()) + 12 + font.width("x" + r.count()) + 8);
		// not enough room left of the window (big GUI scale): only icons and numbers
		int avail = guiLeft - 10;
		boolean compact = w > avail;
		if (compact) {
			w = 0;
			for (Row r : rows) w = Math.max(w, 26 + font.width("x" + r.count()) + 8);
			w = Math.max(w, Math.min(Math.max(avail, w), font.width(title) + 16));
			title = font.plainSubstrByWidth(title, w - 14);
		}
		int shown = Math.min(rows.size(), Math.max(1, (cs.height - 34) / 17));
		int h = 26 + shown * 17;
		int x1 = guiLeft - 6, x0 = Math.max(4, x1 - w);
		var cfg = PackMixerConfig.settings();
		int rw = Math.max(1, cs.width - w - 8), rh = Math.max(1, cs.height - h - 8);
		if (panel.drag) {
			cfg.invseeX = Math.clamp((mx - panel.dx - 4.0) / rw, 0.0, 1.0);
			cfg.invseeY = Math.clamp((my - panel.dy - 4.0) / rh, 0.0, 1.0);
		}
		x0 = Math.clamp(cfg.invseeX < 0 ? x0 : 4 + (int)Math.round(rw * cfg.invseeX), 4, rw + 4);
		int y0 = Math.clamp(cfg.invseeY < 0 ? guiTop : 4 + (int)Math.round(rh * cfg.invseeY), 4, rh + 4);
		x1 = x0 + w;
		int y1 = y0 + h;
		panel.x = x0; panel.y = y0; panel.w = w; panel.visible = true;
		g.nextStratum();
		// plain: dark, a little see-through, thin frame (no menu style)
		g.fill(x0, y0, x1, y1, 0xD0141414);
		g.fill(x0, y0, x1, y0 + 1, 0xFF3A3A3A);
		g.fill(x0, y1 - 1, x1, y1, 0xFF3A3A3A);
		g.fill(x0, y0, x0 + 1, y1, 0xFF3A3A3A);
		g.fill(x1 - 1, y0, x1, y1, 0xFF3A3A3A);
		g.drawString(font, title, x0 + 8, y0 + 7, 0xFFFFFFFF, true);
		g.fill(x0 + 1, y0 + 18, x1 - 1, y0 + 19, 0xFFE8B83A);
		int y = y0 + 23;
		int page = rows.size() > shown ? (int)((System.currentTimeMillis() / 4000) % ((rows.size() + shown - 1) / shown)) : 0;
		for (Row r : rows.subList(page * shown, Math.min(rows.size(), (page + 1) * shown))) {
			if (!r.icon().isEmpty()) Ui.item(g, r.icon(), x0 + 6, y - 1, 16);
			String c = "x" + r.count();
			if (compact) {
				g.drawString(font, c, x0 + 26, y + 3, r.count() > 0 ? 0xFFFFC832 : 0xFF8A90A0, true);
			} else {
				g.drawString(font, r.name(), x0 + 26, y + 3, r.count() > 0 ? 0xFF7CFF6A : 0xFF8A90A0, true);
				g.drawString(font, c, x1 - 8 - font.width(c), y + 3, r.count() > 0 ? 0xFFFFC832 : 0xFF8A90A0, true);
			}
			y += 17;
		}
	}

	private InvSee() {
	}
}
