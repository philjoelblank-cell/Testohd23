package de.philjoel.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.UUID;

/** The /invsee window: armour and offhand on the left, the inventory, the hotbar (held slot marked), a short count
 * of totems, pearls, golden apples, potions and crystals. Only to look at. */
final class InvSeeScreen extends Screen {
	private static final int S = 18;
	private final UUID target;
	private final String name;
	private final boolean self;
	private final long openedAt = System.currentTimeMillis();
	private long lastAsk = System.currentTimeMillis();
	private int px0, py0, px1, py1, gx, gy, ax;

	InvSeeScreen(UUID target, String name, boolean self) {
		super(Component.translatable("packmixer.invsee.title", name));
		this.target = target;
		this.name = name;
		this.self = self;
	}

	@Override
	protected void init() {
		int w = 9 * S + 52, h = 20 + 8 + 5 * S + 4 + 34;
		px0 = (this.width - w) / 2;
		py0 = (this.height - h) / 2;
		px1 = px0 + w;
		py1 = py0 + h;
		ax = px0 + 10;
		gx = px0 + 40;
		gy = py0 + 28;
	}

	@Override
	public void tick() {
		long now = System.currentTimeMillis();
		InvSee.Snap s = InvSee.snap(target);
		if (self) {
			if (this.minecraft.player != null) InvSee.testPut(target, this.minecraft.player);
			return;
		}
		if (s == null && now - openedAt > 6000) { // no answer: they do not share it -> ask the server
			InvSee.chat(Component.translatable("packmixer.invsee.no_answer", name));
			this.minecraft.gui.setScreen(null);
			InvSee.toServer(name);
			return;
		}
		if (now - lastAsk > 5000) { // keep it fresh while the window is open
			lastAsk = now;
			InvSee.ask(target);
		}
	}

	/** Slot positions: index -> x, y. */
	private int[] pos(int i) {
		if (i < 9) return new int[]{gx + i * S, gy + 4 * S + 4};          // hotbar (below the armour column)
		if (i < 36) return new int[]{gx + ((i - 9) % 9) * S, gy + ((i - 9) / 9) * S};
		if (i < 40) return new int[]{ax, gy + (39 - i) * S};               // head on top
		return new int[]{ax, gy + 4 * S + 4};                               // offhand next to the hotbar
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ui.window(g, px0, py0, px1, py1);
		Ui.headerBar(g, px0, py0, px1);
		Ui.brand(g, px0 + 10, py0 + 6, Component.translatable("packmixer.invsee.title", name).getString());
		InvSee.Snap snap = InvSee.snap(target);
		ItemStack hover = ItemStack.EMPTY;
		for (int i = 0; i < InvSee.SLOTS; i++) {
			int[] p = pos(i);
			boolean held = snap != null && i == snap.selected();
			g.fill(p[0], p[1], p[0] + S - 1, p[1] + S - 1, held ? 0x90FFFFFF : 0x50FFFFFF);
			g.fill(p[0] + 1, p[1] + 1, p[0] + S - 2, p[1] + S - 2, 0xC0101420);
			if (snap == null) continue;
			ItemStack st = snap.items()[i];
			if (st == null || st.isEmpty()) continue;
			Ui.item(g, st, p[0] + 1, p[1] + 1, 16);
			if (mouseX >= p[0] && mouseX < p[0] + S - 1 && mouseY >= p[1] && mouseY < p[1] + S - 1) hover = st;
		}
		g.nextStratum(); // durability bars and counts above the items
		if (snap != null) for (int i = 0; i < InvSee.SLOTS; i++) {
			ItemStack st = snap.items()[i];
			if (st == null || st.isEmpty()) continue;
			int[] p = pos(i);
			if (st.isBarVisible()) {
				int bw = st.getBarWidth();
				g.fill(p[0] + 2, p[1] + 14, p[0] + 15, p[1] + 16, 0xFF000000);
				g.fill(p[0] + 2, p[1] + 14, p[0] + 2 + bw, p[1] + 15, 0xFF000000 | st.getBarColor());
			}
			if (st.getCount() > 1) {
				String c = String.valueOf(st.getCount());
				g.text(this.font, c, p[0] + 17 - this.font.width(c), p[1] + 9, 0xFFFFFFFF, true);
			}
		}
		int ty = gy + 5 * S + 10;
		if (snap == null) {
			g.text(this.font, Component.translatable("packmixer.invsee.waiting", name).getString(), px0 + 10, ty, 0xFFC9D4E6, false);
		} else {
			long age = (System.currentTimeMillis() - snap.at()) / 1000;
			// what counts in a fight: little icons with how many
			int sx = px0 + 10;
			int[] n = InvSee.counts(snap);
			for (int k = 0; k < n.length; k++) {
				Ui.item(g, InvSee.COUNT_ICONS[k], sx, ty - 2, 12);
				String c = String.valueOf(n[k]);
				g.text(this.font, c, sx + 14, ty, n[k] > 0 ? 0xFFFFE08A : 0xFF8A90A0, false);
				sx += 14 + this.font.width(c) + 8;
			}
			ty += 13;
			Ui.small(g, Component.translatable(self ? "packmixer.invsee.you" : "packmixer.invsee.age", age).getString(), px0 + 10, ty + 1, 0xFFC9D4E6);
		}
		super.extractRenderState(g, mouseX, mouseY, delta);
		if (!hover.isEmpty() && this.minecraft.level != null) {
			g.nextStratum();
			tooltip(g, hover, mouseX, mouseY);
		}
	}

	private void tooltip(GuiGraphicsExtractor g, ItemStack st, int mx, int my) {
		List<Component> lines = st.getTooltipLines(Item.TooltipContext.of(this.minecraft.level), this.minecraft.player, TooltipFlag.NORMAL);
		int w = 0;
		for (Component l : lines) w = Math.max(w, this.font.width(l));
		int h = lines.size() * 10 + 6;
		int x = Math.min(mx + 10, this.width - w - 10), y = Math.max(4, Math.min(my - 6, this.height - h - 4));
		g.fill(x - 4, y - 4, x + w + 4, y + h - 2, 0xF0100A1C);
		g.fill(x - 4, y - 4, x + w + 4, y - 3, 0xFF6A4CC8);
		g.fill(x - 4, y + h - 3, x + w + 4, y + h - 2, 0xFF6A4CC8);
		int yy = y;
		for (Component l : lines) {
			g.text(this.font, l, x, yy, 0xFFFFFFFF, true);
			yy += 10;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
