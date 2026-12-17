package de.philjoel.packmixer;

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

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * /invsee on servers that have it (like HugoSMP): the server opens a chest with the other player's inventory. Next to
 * it, on the left, we show the player's name and how many of the chosen items (Mods > InvSee list) are in there.
 * Nothing is sent anywhere; we only count what the server shows you.
 */
final class InvSee {
	private static String lastName = "";
	private static long lastAt, lastClose;
	private static final Set<Screen> MARKED = Collections.newSetFromMap(new WeakHashMap<>());
	private static Map<String, Item> byId;

	static void register() {
		ClientSendMessageEvents.COMMAND.register(InvSee::onCommand);
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?> cs)) return;
			long now = System.currentTimeMillis();
			boolean fresh = now - lastAt < 6000 || (now - lastClose < 1500 && now - lastAt < 600_000); // just asked, or the server opened it again
			if (!MARKED.contains(screen) && !fresh) return;
			MARKED.add(screen);
			String name = lastName;
			ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
				if (PackMixerConfig.settings().invseeOverlay) draw(cs, g, name);
			});
			ScreenEvents.remove(screen).register(s -> lastClose = System.currentTimeMillis());
		});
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
		lastClose = 0;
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
		List<Row> out = new java.util.ArrayList<>();
		for (String raw : PackMixerConfig.settings().invseeItems) {
			if (raw == null || raw.isBlank()) continue;
			String pat = raw.trim().toLowerCase(Locale.ROOT);
			if (!pat.contains(":")) pat = "minecraft:" + pat;
			boolean wild = pat.contains("*");
			int n = 0;
			ItemStack first = ItemStack.EMPTY;
			for (Slot slot : menu.slots) {
				if (slot.container instanceof Inventory) continue;
				ItemStack st = slot.getItem();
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

	static void draw(AbstractContainerScreen<?> cs, GuiGraphics g, String who) {
		List<Row> rows = rows(cs.getMenu());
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
		int h = 22 + rows.size() * 17 + 4;
		int x1 = guiLeft - 6, x0 = Math.max(4, x1 - w);
		x1 = x0 + w;
		int y0 = guiTop, y1 = y0 + h;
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
		for (Row r : rows) {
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
