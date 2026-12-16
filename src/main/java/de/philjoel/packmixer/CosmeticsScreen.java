package de.philjoel.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

/** Cosmetics (layout as in the reference video): player left, Head/Face/Back tabs and cards right. */
public class CosmeticsScreen extends Screen {
	static Cosmetics.Slot lastSlot = Cosmetics.Slot.HEAD;

	private final Screen parent;
	private final long openedAt = System.currentTimeMillis();
	private Cosmetics.Slot slot = lastSlot;
	private int x0, y0, x1, y1, previewX1;
	/** Scrolling of the card grid (tabs with many items, like Effects): first shown row, smooth glide. */
	private int rowOffset, maxRowOffset, rowPitch, gridX0, gridY0, gridX1, gridY1;
	private final java.util.List<ItemCard> cards = new java.util.ArrayList<>();
	private final Ui.Glide glide = new Ui.Glide();
	/** Test only: time spent (ns) in window, figure, effect, cards, and the frame count. */
	static final long[] PERF = new long[5];
	static final long[] PERF2 = new long[3];

	static String perfReport() {
		long n = Math.max(1, PERF[4]);
		String r = String.format("window=%.2fms figure=%.2fms effect=%.2fms cards=%.2fms (%d frames)", PERF[0] / 1e6 / n, PERF[1] / 1e6 / n,
				PERF[2] / 1e6 / n, PERF[3] / 1e6 / n, PERF[4]);
		r += String.format(" | in cards: frame=%.2fms picture=%.2fms name=%.2fms", PERF2[0] / 1e6 / n, PERF2[1] / 1e6 / n, PERF2[2] / 1e6 / n);
		java.util.Arrays.fill(PERF, 0);
		java.util.Arrays.fill(PERF2, 0);
		return r;
	}

	public CosmeticsScreen(Screen parent) {
		super(Component.translatable("packmixer.cosmetics"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Ui.preloadCosmetics();
		GuiFit.fit(this);
		int w = Math.min(this.width - 16, Math.max(380, (int) (this.width * 0.62)));
		int h = Math.min(this.height - 26, Math.max(220, (int) (this.height * 0.66)));
		x0 = (this.width - w) / 2;
		x1 = x0 + w;
		y0 = Math.max(18, (this.height - h) / 2);
		y1 = y0 + h;
		previewX1 = x0 + Math.max(110, w * 7 / 20);
		PackMixerConfig.Settings s = PackMixerConfig.settings();

		// "On" switch top-right
		Component on = Component.literal(s.cosmeticsEnabled ? "■ " : "□ ")
				.append(Component.translatable(s.cosmeticsEnabled ? "packmixer.on_short" : "packmixer.off_short"))
				.withStyle(s.cosmeticsEnabled ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED); // green = on, red = off
		addRenderableWidget(Ui.glass(on, b -> {
			s.cosmeticsEnabled = !s.cosmeticsEnabled;
			PackMixerConfig.saveSettings();
			rebuildWidgets();
		}).bounds(x1 - 10 - 34, y0 + 4, 34, 12).light().build());

		// tabs
		int tabsX = previewX1 + 6;
		int nTabs = Cosmetics.Slot.values().length;
		int tabW = (x1 - 10 - tabsX - 4 * (nTabs - 1)) / nTabs;
		int i = 0;
		for (Cosmetics.Slot sl : Cosmetics.Slot.values()) {
			final Cosmetics.Slot target = sl;
			boolean activeTab = sl == slot;
			boolean worn = !sl.get().isEmpty();
			// icy tabs like in the Mods menu (a dot: something is worn there)
			addRenderableWidget(new Ui.TextButton(tabsX + i * (tabW + 4), y0 + 24, tabW, 14,
					Component.translatable("packmixer.slot." + sl.name().toLowerCase()).append(worn ? " •" : ""), activeTab, Ui.TEXT, () -> {
				slot = target;
				lastSlot = target;
				rowOffset = 0;
				rebuildWidgets();
			}));
			i++;
		}

		// cards
		int gx0 = tabsX;
		int gy0 = y0 + 44;
		int gw = x1 - 10 - gx0;
		int cols = slot.items.size() + 1 > 12 ? 5 : 4;
		int cw = (gw - (cols - 1) * 4) / cols;
		int total = slot.items.size() + 1; // + "None"
		int rows = (total + cols - 1) / cols;
		int areaH = y1 - 22 - gy0;
		// cards never get squeezed: at least big enough for the picture and the name, the rest scrolls
		int ch = Math.max(Math.min(cw, 46), Math.min(cw, (areaH - 4 * (rows - 1)) / Math.max(2, rows)));
		ch = Math.min(ch, cw);
		rowPitch = ch + 4;
		int visRows = Math.max(1, (areaH + 4) / rowPitch);
		maxRowOffset = Math.max(0, rows - visRows);
		rowOffset = Math.max(0, Math.min(rowOffset, maxRowOffset));
		gridX0 = gx0; gridY0 = gy0; gridX1 = gx0 + gw; gridY1 = gy0 + areaH;
		if (maxRowOffset > 0) { // room for the scrollbar
			cw = (gw - 6 - (cols - 1) * 4) / cols;
		}
		String current = slot.get();
		cards.clear();
		for (int n = rowOffset * cols; n < Math.min(total, (rowOffset + visRows) * cols); n++) {
			String id = n == 0 ? "" : slot.items.get(n - 1);
			int r = n / cols - rowOffset;
			int x = gx0 + (n % cols) * (cw + 4);
			int y = gy0 + r * rowPitch;
			ItemCard card = new ItemCard(x, y, cw, ch, id, id.equals(current));
			if (!id.isEmpty()) {
				Cosmetics.Rarity rarity = Cosmetics.rarity(id);
				card.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("packmixer.hat." + id)
						.append(Component.literal("\n")).append(Component.translatable("packmixer.rarity." + rarity.name().toLowerCase()).withStyle(rarity.format))));
			}
			addRenderableWidget(card);
			cards.add(card);
		}

		// footer
		if (slot == Cosmetics.Slot.EFFECT) {
			Component fp = Component.translatable("packmixer.effects.first_person").append(": ").append(Component.translatable(s.effectsFirstPerson ? "packmixer.on" : "packmixer.off"));
			int fw = this.font.width(fp) + 12;
			addRenderableWidget(Ui.glass(fp, b -> {
				s.effectsFirstPerson = !s.effectsFirstPerson;
				PackMixerConfig.saveSettings();
				rebuildWidgets();
			}).bounds((previewX1 + x1) / 2 - fw / 2, y1 - 17, fw, 13).build());
		}
		int remW = this.font.width(Component.translatable("packmixer.cosmetics.remove_all")) + 14;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.cosmetics.remove_all"), b -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			rebuildWidgets();
		}).bounds(x0 + 8, y1 - 18, remW, 13).build());
		int backW = this.font.width(Component.translatable("packmixer.settings.back")) + 16;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.settings.back"), b -> onClose())
				.bounds(x1 - 10 - backW, y1 - 18, backW, 13).build());
	}

	/** Card with a small dark bust wearing the item (like the reference). */
	private class ItemCard extends Ui.FlatButton {
		private final String id;
		private final boolean selected;

		ItemCard(int x, int y, int w, int h, String id, boolean selected) {
			super(x, y, w, h, id.isEmpty() ? Component.translatable("packmixer.cosmetics.none") : Component.translatable("packmixer.hat." + id), () -> {
				slot.set(id);
				CosmeticsScreen.this.rebuildWidgets();
			});
			this.id = id;
			this.selected = selected;
			this.animKey = "cos" + slot + id;
			this.seed = (id + slot).hashCode();
		}

		private final String animKey;
		private final int seed;
		/** The name cut to the card width, worked out once (not on every frame). */
		private String shortLabel;
		private int shortLabelW = -1;

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			Cosmetics.Rarity rarity = id.isEmpty() ? Cosmetics.Rarity.COMMON : Cosmetics.rarity(id);
			// icy card like the Mods menu
			float hv = Ui.anim(animKey, isHoveredOrFocused(), 9f);
			long p0 = System.nanoTime();
			Ice.card(g, x, y, x + w, y + h, Math.max(hv, selected ? 0.6f : 0f), seed);
			long p1 = System.nanoTime();
			PERF2[0] += p1 - p0;
			if (!id.isEmpty()) {
				// rarity glow from the bottom
				g.fillGradient(x + 2, y + h / 2, x + w - 2, y + h - 1, rarity.color & 0x00FFFFFF, (rarity.color & 0x00FFFFFF) | 0x30000000);
				g.fill(x + 3, y + h - 2, x + w - 3, y + h - 1, rarity.color);
			}
			int cx = x + w / 2;
			int headS = Math.max(8, h / 3);
			int headY = y + h / 2 - headS / 2 - 2;
			float t = Ui.time();
			if (id.isEmpty()) {
				g.outline(cx - 9, headY - 2, 18, 18, Ui.DIM);
				for (int k = -8; k <= 8; k++) g.fill(cx + k, headY + 7 - k, cx + k + 1, headY + 8 - k, Ui.DIM);
			} else if (slot == Cosmetics.Slot.EFFECT) {
				// animated swirl of the effect symbol
				String glyph = EFFECT_GLYPH.getOrDefault(id, "✦");
				int col = EFFECT_COLOR.getOrDefault(id, 0xFFFFFFFF);
				int r = Math.max(6, h / 4);
				for (int k = 0; k < 4; k++) {
					double a = t * 1.6 + k * Math.PI / 2;
					int gx = cx + (int) (Math.cos(a) * r) - 3;
					int gy = y + h / 2 - 6 + (int) (Math.sin(a) * r * 0.5);
					g.text(font, glyph, gx, gy, k % 2 == 0 ? col : Ui.lerp(col, 0xFFFFFFFF, 0.5f), false);
				}
				g.pose().pushMatrix();
				g.pose().translate(cx, y + h / 2f - 4);
				g.pose().scale(2f, 2f);
				g.text(font, glyph, -font.width(glyph) / 2, -4, col, true);
				g.pose().popMatrix();
			} else {
				// one 3D model: a dark bust wearing the item, so it sits exactly where it sits on your skin
				int is = Math.min(w - 6, h - 12);
				float bob = (float) Math.sin(t * 2 + id.hashCode() % 7) * 1.2f;
				g.pose().pushMatrix();
				g.pose().translate(0, bob);
				Ui.cosmetic(g, Cosmetics.cardStack(id), id, cx - is / 2, y + 2, is);
				g.pose().popMatrix();
			}
			long p2 = System.nanoTime();
			PERF2[1] += p2 - p1;
			if (shortLabelW != w) {
				String label = getMessage().getString();
				if (Ui.smallWidth(label) > w - 4) {
					while (label.length() > 1 && Ui.smallWidth(label + "..") > w - 4) label = label.substring(0, label.length() - 1);
					label = label + "..";
				}
				shortLabel = label;
				shortLabelW = w;
			}
			String label = shortLabel;
			Ui.small(g, label, cx - Ui.smallWidth(label) / 2, y + h - 9, id.isEmpty() ? (selected ? Ui.TEXT : Ui.DIM)
					: rarity == Cosmetics.Rarity.COMMON ? (selected ? Ui.TEXT : Ui.DIM) : rarity.color);
			if (rarity == Cosmetics.Rarity.LEGENDARY && !id.isEmpty()) {
				// running golden shimmer around legendary cards
				int per = 2 * (w + h);
				int pos = (int) ((t * 60) % per);
				for (int k = 0; k < 14; k++) {
					int pp = (pos + k) % per;
					int px, py;
					if (pp < w) { px = x + pp; py = y; }
					else if (pp < w + h) { px = x + w - 1; py = y + pp - w; }
					else if (pp < 2 * w + h) { px = x + w - 1 - (pp - w - h); py = y + h - 1; }
					else { px = x; py = y + h - 1 - (pp - 2 * w - h); }
					g.fill(px, py, px + 1, py + 1, Ui.lerp(0x00FFC23A, 0xFFFFE9A0, k / 13f));
				}
			}
			if (selected) Ui.selectedFrame(g, x, y, w, h);
			PERF2[2] += System.nanoTime() - p2;
		}
	}

	private static final java.util.Map<String, String> EFFECT_GLYPH = java.util.Map.ofEntries(
			java.util.Map.entry("fx_cursed_aura", "✹"), java.util.Map.entry("fx_domain", "◈"), java.util.Map.entry("fx_orbit_rings", "◎"), java.util.Map.entry("fx_red_rings", "◎"), java.util.Map.entry("fx_heavenly", "☁"), java.util.Map.entry("fx_thunder_aura", "⚡"), java.util.Map.entry("fx_fire_aura", "✹"), java.util.Map.entry("fx_ice_aura", "❄"), java.util.Map.entry("fx_wind_aura", "≈"), java.util.Map.entry("fx_blood_aura", "●"), java.util.Map.entry("fx_gravity", "●"), java.util.Map.entry("fx_void_aura", "■"), java.util.Map.entry("fx_star_aura", "★"), java.util.Map.entry("fx_waves", "≈"), java.util.Map.entry("fx_flame_pillars", "✹"), java.util.Map.entry("fx_sakura", "✿"), java.util.Map.entry("fx_paper", "▯"), java.util.Map.entry("fx_chains", "⛓"), java.util.Map.entry("fx_cursed_chains", "⛓"), java.util.Map.entry("fx_demon", "✹"), java.util.Map.entry("fx_spirit", "✺"), java.util.Map.entry("fx_shadow", "●"), java.util.Map.entry("fx_lightning_burst", "⚡"), java.util.Map.entry("fx_energy_rings", "◎"), java.util.Map.entry("fx_dragon_aura", "✦"), java.util.Map.entry("fx_rising_cubes", "■"),
			java.util.Map.entry("fx_sparkle", "✦"), java.util.Map.entry("fx_souls", "✺"), java.util.Map.entry("fx_flames", "✹"),
			java.util.Map.entry("fx_snow", "❄"), java.util.Map.entry("fx_cherry", "✿"), java.util.Map.entry("fx_enchant", "✧"),
			java.util.Map.entry("fx_hearts", "♥"), java.util.Map.entry("fx_notes", "♪"), java.util.Map.entry("fx_rainbow", "◎"),
			java.util.Map.entry("fx_galaxy", "✪"), java.util.Map.entry("fx_totem", "✵"), java.util.Map.entry("fx_lightning", "⚡"),
			java.util.Map.entry("fx_void", "●"), java.util.Map.entry("fx_lightwings", "❦"),
			java.util.Map.entry("fx_inferno", "✹"), java.util.Map.entry("fx_plasma", "✺"), java.util.Map.entry("fx_frost", "❄"),
			java.util.Map.entry("fx_energy", "◎"), java.util.Map.entry("fx_thunder", "⚡"), java.util.Map.entry("fx_blackhole", "◉"),
			java.util.Map.entry("fx_holo", "◇"), java.util.Map.entry("fx_toxic", "☣"), java.util.Map.entry("fx_matrix", "▤"),
			java.util.Map.entry("fx_heartbeat", "♥"), java.util.Map.entry("orb_ghosts", "☺"), java.util.Map.entry("orb_crystals", "◆"),
			java.util.Map.entry("orb_rings", "◯"), java.util.Map.entry("orb_wisps", "✧"), java.util.Map.entry("orb_hearts", "♥"),
			java.util.Map.entry("trail_plasma", "✺"), java.util.Map.entry("trail_inferno", "✹"), java.util.Map.entry("trail_frost", "❄"),
			java.util.Map.entry("trail_void", "●"), java.util.Map.entry("trail_yinyang", "☯"), java.util.Map.entry("trail_rainbow", "◎"));
	private static final java.util.Map<String, Integer> EFFECT_COLOR = java.util.Map.ofEntries(
			java.util.Map.entry("fx_cursed_aura", 0xFF8A4CFF), java.util.Map.entry("fx_domain", 0xFF9A5CFF), java.util.Map.entry("fx_orbit_rings", 0xFFB070FF), java.util.Map.entry("fx_red_rings", 0xFFFF2A3A), java.util.Map.entry("fx_heavenly", 0xFFF4F6FF), java.util.Map.entry("fx_thunder_aura", 0xFFFFE24A), java.util.Map.entry("fx_fire_aura", 0xFFFF6A16), java.util.Map.entry("fx_ice_aura", 0xFF9FE8FF), java.util.Map.entry("fx_wind_aura", 0xFFF0F4FF), java.util.Map.entry("fx_blood_aura", 0xFFD0101E), java.util.Map.entry("fx_gravity", 0xFF8A3CFF), java.util.Map.entry("fx_void_aura", 0xFF6A1FD0), java.util.Map.entry("fx_star_aura", 0xFFFFD84A), java.util.Map.entry("fx_waves", 0xFF4FC8FF), java.util.Map.entry("fx_flame_pillars", 0xFFFF8A2A), java.util.Map.entry("fx_sakura", 0xFFFF8AC0), java.util.Map.entry("fx_paper", 0xFFF2E8C8), java.util.Map.entry("fx_chains", 0xFFA8A8B0), java.util.Map.entry("fx_cursed_chains", 0xFF9A4CFF), java.util.Map.entry("fx_demon", 0xFFD8100E), java.util.Map.entry("fx_spirit", 0xFFA8E8FF), java.util.Map.entry("fx_shadow", 0xFF4A1A7A), java.util.Map.entry("fx_lightning_burst", 0xFF6FD8FF), java.util.Map.entry("fx_energy_rings", 0xFF35F2DD), java.util.Map.entry("fx_dragon_aura", 0xFF9A4CFF), java.util.Map.entry("fx_rising_cubes", 0xFF7A3CFF),
			java.util.Map.entry("fx_sparkle", 0xFFFFF4C0), java.util.Map.entry("fx_souls", 0xFF5FE6FF), java.util.Map.entry("fx_flames", 0xFFFF8A2A),
			java.util.Map.entry("fx_snow", 0xFFDFF4FF), java.util.Map.entry("fx_cherry", 0xFFFFA8D8), java.util.Map.entry("fx_enchant", 0xFFB38CFF),
			java.util.Map.entry("fx_hearts", 0xFFFF4D6A), java.util.Map.entry("fx_notes", 0xFF6BFF8F), java.util.Map.entry("fx_rainbow", 0xFFFF7AD9),
			java.util.Map.entry("fx_galaxy", 0xFF8A6CFF), java.util.Map.entry("fx_totem", 0xFFB6FF4A), java.util.Map.entry("fx_lightning", 0xFF7DF9FF),
			java.util.Map.entry("fx_void", 0xFF9B30FF), java.util.Map.entry("fx_lightwings", 0xFFFFF6D0),
			java.util.Map.entry("fx_inferno", 0xFFFF3A1A), java.util.Map.entry("fx_plasma", 0xFFFF4FD8), java.util.Map.entry("fx_frost", 0xFF8FF5EA),
			java.util.Map.entry("fx_energy", 0xFF35F2DD), java.util.Map.entry("fx_thunder", 0xFFFFB800),
			java.util.Map.entry("fx_blackhole", 0xFFB45CFF), java.util.Map.entry("fx_holo", 0xFF9FE8FF), java.util.Map.entry("fx_toxic", 0xFF45FF2A),
			java.util.Map.entry("fx_matrix", 0xFF00FF66), java.util.Map.entry("fx_heartbeat", 0xFFFF1F5A),
			java.util.Map.entry("orb_ghosts", 0xFFFFFFFF), java.util.Map.entry("orb_crystals", 0xFFB45CFF), java.util.Map.entry("orb_rings", 0xFFFFD23A),
			java.util.Map.entry("orb_wisps", 0xFF2EC8FF), java.util.Map.entry("orb_hearts", 0xFFFF3A6A),
			java.util.Map.entry("trail_plasma", 0xFFFF6FE0), java.util.Map.entry("trail_inferno", 0xFFFF8A1F), java.util.Map.entry("trail_frost", 0xFF5FE0FF),
			java.util.Map.entry("trail_void", 0xFF7A2BFF), java.util.Map.entry("trail_yinyang", 0xFFFFFFFF), java.util.Map.entry("trail_rainbow", 0xFFFFD23A));

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		FrameStats.frame();
		float in = Ui.intro(openedAt);
		g.pose().pushMatrix();
		g.pose().translate(0, (1 - in) * 6);
		renderContent(g, mouseX, mouseY, delta);
		g.pose().popMatrix();
	}

	private void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ui.header(g, this.width, null);
		Ice.on = true;
		try {
			renderIcy(g, mouseX, mouseY, delta);
		} finally {
			Ice.on = false;
		}
	}

	/** Same look as the Mods menu: frosted window with icicles, the preview in its own icy box. */
	private void renderIcy(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		long tA = System.nanoTime();
		Ice.window(g, x0, y0, x1, y1);
		g.text(this.font, Component.translatable("packmixer.cosmetics"), x0 + 12, y0 + 9, 0xFFFFFFFF, true);
		Ui.small(g, Component.translatable("packmixer.cosmetics.only_you").getString(),
				x0 + 16 + this.font.width(Component.translatable("packmixer.cosmetics")), y0 + 10, 0xFFC9D4E6);
		Ice.card(g, x0 + 6, y0 + 24, previewX1 - 2, y1 - 22, 0, 7);

		if (this.minecraft.player != null) {
			int top = y0 + 26;
			int bottom = y1 - 24;
			// a bit smaller than before, so the effects around the figure fit into the box too
			int size = Math.max(24, Math.min(72, Math.min((bottom - top) * 10 / 27, (previewX1 - x0 - 14) * 10 / 26)));
			long tB = System.nanoTime();
			// the figure, seen a little from above, with your effects around it exactly as in the world
			float pcx = (x0 + 6 + previewX1 - 4) / 2f, pcy = (top + bottom) / 2f;
			float xAngle = (float) Math.atan((pcx - mouseX) / 40.0F), yAngle = (float) Math.atan((pcy - mouseY) / 40.0F);
			previewYaw = 180.0F + xAngle * 20.0F;
			float tilt = (yAngle * 20.0F + PREVIEW_TILT) * (float) (Math.PI / 180.0);
			float partial = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			g.enableScissor(x0 + 7, y0 + 25, previewX1 - 3, y1 - 23); // effects stay inside the preview box
			drawPreviewFx(g, true, pcx, pcy, size, tilt, partial);
			g.disableScissor();
			previewEntity(g, x0 + 6, top, previewX1 - 4, bottom, size, xAngle, yAngle, tilt);
			long tC = System.nanoTime();
			g.enableScissor(x0 + 7, y0 + 25, previewX1 - 3, y1 - 23);
			drawPreviewFx(g, false, pcx, pcy, size, tilt, partial);
			g.disableScissor();
			PERF[0] += tB - tA; PERF[1] += tC - tB; PERF[2] += System.nanoTime() - tC;
			String hint = Component.translatable("packmixer.cosmetics.rotate").getString();
			Ui.small(g, hint, (x0 + previewX1) / 2 - Ui.smallWidth(hint) / 2, y1 - 30, Ui.FAINT);
		} else {
			// main menu (no player yet): show what you wear as big items
			int cx = (x0 + previewX1) / 2, cy = (y0 + 26 + y1 - 24) / 2;
			int n = 0;
			for (Cosmetics.Slot sl : new Cosmetics.Slot[]{Cosmetics.Slot.HEAD, Cosmetics.Slot.FACE, Cosmetics.Slot.BACK, Cosmetics.Slot.MANTLE}) {
				String id = sl.get();
				if (id.isEmpty()) continue;
				int size = n == 0 ? 56 : 30;
				int iy = n == 0 ? cy - 40 : cy + 22;
				int ix = n == 0 ? cx - size / 2 : cx - 34 + (n - 1) * 38;
				float bob = (float) Math.sin(Ui.time() * 2 + n) * 2;
				g.pose().pushMatrix();
				g.pose().translate(0, bob);
				Ui.cosmetic(g, Cosmetics.hatStack(id), id, ix, iy, size);
				g.pose().popMatrix();
				n++;
			}
		}

		// cards glide to their new rows when scrolling (drawn clipped to the grid)
		int glideY = Math.round(glide.now());
		if (glideY != 0) Ui.hide(cards);
		long tD = System.nanoTime();
		super.extractRenderState(g, mouseX, mouseY, delta);
		PERF[3] += System.nanoTime() - tD;
		PERF[4]++;
		if (glideY != 0) Ui.drawShifted(g, cards, glideY, gridX0 - 2, gridY0 - 2, gridX1 + 2, gridY1 + 2, mouseX, mouseY, delta);
		if (maxRowOffset > 0) { // scrollbar
			int sx = gridX1 - 2, h = gridY1 - gridY0;
			int thumb = Math.max(14, h / (maxRowOffset + 1));
			int ty = gridY0 + (h - thumb) * rowOffset / maxRowOffset;
			g.fill(sx, gridY0, sx + 1, gridY1, 0x30FFFFFF);
			g.fill(sx - 1, ty, sx + 2, ty + thumb, 0xC0FFFFFF);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (maxRowOffset > 0 && scrollY != 0 && mouseX >= gridX0 && mouseX <= gridX1 + 4) {
			int dir = scrollY < 0 ? 1 : -1;
			int before = rowOffset;
			rowOffset = Math.max(0, Math.min(rowOffset + dir, maxRowOffset));
			if (rowOffset != before) {
				glide.kick(dir * rowPitch);
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/** A drawn version of the worn effect: sparkles rising around the body, a ring at the feet / orbit / trail. */
	private void effectPreview(GuiGraphicsExtractor g, float cx, float cy, int size) {
		String id = Cosmetics.Slot.EFFECT.get();
		if (id.isEmpty() || !PackMixerConfig.settings().cosmeticsEnabled) return;
		String glyph = EFFECT_GLYPH.getOrDefault(id, "✦");
		int col = EFFECT_COLOR.getOrDefault(id, 0xFFFFFFFF) & 0xFFFFFF;
		float t = Ui.time(), feet = cy + size * 0.9f, waist = cy + size * 0.1f;
		int n = 14;
		for (int i = 0; i < n; i++) {
			float x, y, a, sc;
			if (id.startsWith("orb_")) { // orbiting around the waist
				double ang = t * 1.4 + i * Math.PI * 2 / 5;
				if (i >= 5) break;
				x = cx + (float) Math.cos(ang) * size * 0.55f;
				y = waist + (float) Math.sin(ang) * size * 0.12f;
				a = Math.sin(ang) < 0 ? 0.55f : 1f;
				sc = 1.4f;
			} else if (id.startsWith("trail_")) { // a trail behind the feet
				float ph = (t * 0.7f + i / (float) n) % 1f;
				x = cx + (ph - 0.5f) * size * 1.3f;
				y = feet - 3 - (float) Math.sin(i * 1.7 + t * 3) * 3 - ph * 6;
				a = (float) Math.sin(ph * Math.PI);
				sc = 1f;
			} else { // sparkles rising around the body
				float ph = (t * 0.45f + i / (float) n) % 1f;
				double ang = i * 2.399963 + t * 1.1;
				x = cx + (float) Math.cos(ang) * size * (0.35f + 0.25f * (i % 3) / 2f);
				y = feet - ph * size * 1.9f + (float) Math.sin(ang) * size * 0.08f;
				a = (float) Math.sin(ph * Math.PI) * (Math.sin(ang) < 0 ? 0.6f : 1f);
				sc = 1.1f + 0.6f * ((i * 7) % 5) / 4f;
			}
			int alpha = Math.max(0, Math.min(255, (int) (a * 255)));
			if (alpha < 8) continue;
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().scale(sc, sc);
			g.text(font, glyph, -font.width(glyph) / 2, -4, alpha << 24 | col, false);
			g.pose().popMatrix();
		}
		if (!id.startsWith("orb_") && !id.startsWith("trail_")) { // a soft turning ring at the feet
			int m = 28;
			for (int i = 0; i < m; i++) {
				double ang = t * 0.9 + i * Math.PI * 2 / m;
				int px = Math.round(cx + (float) Math.cos(ang) * size * 0.5f), py = Math.round(feet + (float) Math.sin(ang) * size * 0.1f);
				int aa = (int) ((Math.sin(ang) < 0 ? 0x50 : 0xB0) * (0.6f + 0.4f * (float) Math.sin(t * 3 + i)));
				g.fill(px - 1, py, px + 1, py + 1, Math.max(0, aa) << 24 | col);
			}
		}
	}

	/** How far the menu figure is seen from above (degrees), so rings on the ground read like in the game. */
	private static final float PREVIEW_TILT = -14f;
	private float previewYaw = 180f;
	private int previewTicks;

	@Override
	public void tick() {
		super.tick();
		// your effects for the preview: the same code as in the world, one tick at a time
		previewTicks++;
		CosmeticEffects.previewTick(this.minecraft, previewTicks, previewYaw);
		FxParticle.tickPreview();
	}

	/** Like the inventory figure (follows the mouse), plus a small tilt so you see it a little from above. */
	private void previewEntity(GuiGraphicsExtractor g, int bx0, int by0, int bx1, int by1, int size, float xAngle, float yAngle, float tilt) {
		var player = this.minecraft.player;
		org.joml.Quaternionf rotation = new org.joml.Quaternionf().rotateZ((float) Math.PI);
		org.joml.Quaternionf xRotation = new org.joml.Quaternionf().rotateX(tilt);
		rotation.mul(xRotation);
		var dispatcher = this.minecraft.getEntityRenderDispatcher();
		var state = dispatcher.getRenderer(player).createRenderState(player, 1.0F);
		state.lightCoords = 15728880;
		state.shadowPieces.clear();
		state.outlineColor = 0;
		if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState ls) {
			ls.bodyRot = 180.0F + xAngle * 20.0F;
			ls.yRot = xAngle * 20.0F;
			ls.xRot = ls.pose != net.minecraft.world.entity.Pose.FALL_FLYING ? -yAngle * 20.0F : 0.0F;
			ls.boundingBoxWidth = ls.boundingBoxWidth / ls.scale;
			ls.boundingBoxHeight = ls.boundingBoxHeight / ls.scale;
			ls.scale = 1.0F;
		}
		org.joml.Vector3f translation = new org.joml.Vector3f(0.0F, state.boundingBoxHeight / 2.0F + 0.0625F, 0.0F);
		g.entity(state, size, translation, rotation, xRotation, bx0, by0, bx1, by1);
	}

	/**
	 * Draws the preview pieces of your effects (the real pictures, colours, sizes and movements) projected exactly
	 * like the figure: first the ones behind it, then the ones in front.
	 */
	private void drawPreviewFx(GuiGraphicsExtractor g, boolean behind, float cx, float cy, int size, float tilt, float partial) {
		if (FxParticle.PREVIEW_LIST.isEmpty()) return;
		double cos = Math.cos(tilt), sin = Math.sin(tilt), mid = 1.8 / 2 + 0.0625;
		float flat = (float) Math.max(0.12, Math.abs(sin));
		for (FxParticle p : FxParticle.PREVIEW_LIST) {
			double[] pos = p.previewPos(partial);
			double y = pos[1] - mid, z = pos[2];
			double y2 = y * cos - z * sin, z2 = y * sin + z * cos;
			if ((z2 > 0) != behind) continue;
			int col = p.previewColor(partial);
			if ((col >>> 24) < 3) continue;
			var sprite = p.previewSprite();
			if (sprite == null) continue;
			float sx = cx - (float) (pos[0] * size), sy = cy - (float) (y2 * size);
			float half = p.getQuadSize(partial) * size;
			if (half < 0.3f) continue;
			g.pose().pushMatrix();
			g.pose().translate(sx, sy);
			switch (p.previewFace()) {
				case FLAT -> g.pose().scale(1f, flat);
				case CAMERA -> {
					float r = p.previewRoll(partial);
					if (r != 0) g.pose().rotate(r);
				}
				default -> {
				}
			}
			g.pose().scale(half / 8f, half / 8f);
			g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, sprite, -8, -8, 16, 16, col);
			g.pose().popMatrix();
		}
	}

	/** Autotest: scroll the card grid down by some rows. */
	void testScroll(int rows) {
		for (int i = 0; i < rows; i++) mouseScrolled(gridX0 + 5, gridY0 + 5, 0, -1);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		FxParticle.PREVIEW_LIST.clear();
		super.removed();
		GuiFit.restore();
	}
}
