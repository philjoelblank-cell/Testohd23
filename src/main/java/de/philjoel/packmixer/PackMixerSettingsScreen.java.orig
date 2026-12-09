package de.philjoel.packmixer;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

/** Settings (layout as in the reference video): list on the left, details on the right. */
public class PackMixerSettingsScreen extends Screen {
	/** A row in the list. toggle == null -> no switch; value == null -> no value text. */
	private record Entry(String id, String section, Ui.Icon icon, BooleanSupplier toggle, Consumer<Boolean> setToggle,
			Supplier<String> value) {
	}

	static String lastSelected = "item_position";
	/** Tabs across the top: one per group, so the list stays short and never has to scroll. */
	static final String[] TABS = {"items", "pvp", "screen", "menu", "sounds"};
	private static String lastTab = "items";
	private static final java.util.Map<String, String> LAST_PER_TAB = new java.util.HashMap<>();
	/** Effects page: which effect is shown (kill / mace / totem). */
	private static String fxPage = "kill";

	private final Screen parent;
	private final List<Entry> settingsEntries = new ArrayList<>();
	private final List<Entry> soundEntries = new ArrayList<>();
	private String tab = lastTab;
	private String selected = lastSelected;
	private int listOffset, maxListOffset;
	private KeyMapping listening;
	private Ui.GlassButton listeningButton;
	private final long openedAt = System.currentTimeMillis();
	private long savedAt;

	private int x0, y0, x1, y1, listX1, detailX0, boxY, boxY1, backW;
	private final List<int[]> sectionRows = new ArrayList<>();
	private final List<String> sectionTitles = new ArrayList<>();
	private final List<Object[]> rowDecor = new ArrayList<>(); // {Entry, y}

	public PackMixerSettingsScreen(Screen parent) {
		super(Component.translatable("packmixer.settings.title"));
		this.parent = parent;
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		var o = net.minecraft.client.Minecraft.getInstance().options;
		settingsEntries.add(new Entry("item_position", "items", Ui.icon(Items.ARMOR_STAND), null, null,
				() -> tr(s.itemPositionEnabled ? "packmixer.changed" : "packmixer.default")));
		settingsEntries.add(new Entry("glint", "items", Ui.icon(Items.ENCHANTED_BOOK), null, null,
				() -> Math.round(o.glintStrength().get() * 100) + "%"));
		settingsEntries.add(new Entry("dropped_loot", "items", Ui.icon(Items.DIAMOND), null, null,
				() -> tr("packmixer.loot." + s.lootMode.toLowerCase(java.util.Locale.ROOT)) + (Math.abs(s.lootScale - 1) > 0.01 ? " · " + Math.round(s.lootScale * 100) + "%" : "")));
		settingsEntries.add(new Entry("durability", "items", Ui.icon(Items.DIAMOND_PICKAXE), () -> s.durabilityActive,
				v -> s.durabilityActive = v, () -> s.durabilityActive ? limitText(s) : ""));
		settingsEntries.add(new Entry("drop_protection", "items", Ui.icon(Items.TRIPWIRE_HOOK), () -> s.dropProtection,
				v -> s.dropProtection = v, null));
		settingsEntries.add(new Entry("hit_effects", "pvp", Ui.icon(Items.NETHER_STAR), null, null, () -> {
			int n = (s.killFx.enabled ? 1 : 0) + (s.maceFx.enabled ? 1 : 0) + (s.totemFx.enabled ? 1 : 0);
			return n + " / 3";
		}));
		settingsEntries.add(new Entry("totem_pop", "pvp", Ui.icon(Items.TOTEM_OF_UNDYING), null, null, () -> Math.round(s.totemPopScale * 100) + "%"));
		settingsEntries.add(new Entry("zoom", "screen", Ui.icon(Items.SPYGLASS), () -> s.zoomEnabled, v -> s.zoomEnabled = v, null));
		settingsEntries.add(new Entry("fullbright", "screen", Ui.icon(Items.TORCH), () -> s.fullbright, v -> s.fullbright = v, null));
		settingsEntries.add(new Entry("weather", "screen", Ui.icon(Items.CLOCK), () -> s.clearWeather, v -> s.clearWeather = v, null));
		settingsEntries.add(new Entry("particles", "screen", Ui.icon(Items.BLAZE_POWDER), null, null,
				() -> o.particles().get().caption().getString() + (s.particleSize < 0.999 ? " · " + Math.round(s.particleSize * 100) + "%" : "")));
		settingsEntries.add(new Entry("low_fire", "screen", Ui.icon(Items.FIRE_CHARGE), () -> s.lowFire, v -> s.lowFire = v, null));
		settingsEntries.add(new Entry("badges", "screen", Ui.icon(Items.NAME_TAG), () -> s.showBadges, v -> s.showBadges = v, null));
		settingsEntries.add(new Entry("low_shield", "pvp", Ui.icon(Items.SHIELD), () -> s.lowShield, v -> s.lowShield = v, null));
		settingsEntries.add(new Entry("ancient_debris", "screen", Ui.icon(Items.ANCIENT_DEBRIS), () -> s.ancientDebris, v -> {
			s.ancientDebris = v;
			PackMixerConfig.saveSettings();
			PackBuilder.rebuildAndApply();
		}, null));
		settingsEntries.add(new Entry("crystal_fx", "pvp", Ui.icon(Items.END_CRYSTAL), () -> s.crystalFx, v -> {
			s.crystalFx = v;
			PackMixerConfig.saveSettings();
			PackBuilder.rebuildAndApply();
		}, null));
		settingsEntries.add(new Entry("tt", "pvp", Ui.icon(Items.CLOCK), () -> s.totemTracker, v -> s.totemTracker = v, null));
		settingsEntries.add(new Entry("language", "menu", Ui.icon(Items.BOOK), null, null,
				() -> net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected()));
		settingsEntries.add(new Entry("controls", "menu", Ui.icon(Items.COMPASS), null, null,
				() -> PackMixerClient.openKey().getTranslatedKeyMessage().getString()));
		settingsEntries.add(new Entry("packmixer", "menu", Ui.icon(Items.PAINTING), null, null, () -> ""));
		settingsEntries.add(new Entry("background", "menu", Ui.icon(Items.ITEM_FRAME), null, null,
				() -> Component.translatable("packmixer.bg." + s.menuBackground).getString()));
		settingsEntries.add(new Entry("profiles", "menu", Ui.icon(Items.CHEST), null, null, () -> {
			int n = 0;
			for (int i = 1; i <= Profiles.COUNT; i++) if (Profiles.exists(i)) n++;
			return n + " / " + Profiles.COUNT;
		}));
		for (SoundSource src : SoundSource.values()) {
			soundEntries.add(new Entry("sound." + src.getName(), "sounds", Ui.icon(Items.NOTE_BLOCK), null, null,
					() -> Math.round(o.getSoundSourceOptionInstance(src).get() * 100) + "%"));
		}
		// the tab of the entry that was open last
		if (!tab.equals("sounds")) for (Entry e : settingsEntries) if (e.id.equals(selected)) tab = e.section;
		if (entries().stream().noneMatch(e -> e.id.equals(selected))) selected = entries().get(0).id;
	}

	private List<Entry> entries() {
		if (tab.equals("sounds")) return soundEntries;
		List<Entry> list = new ArrayList<>();
		for (Entry e : settingsEntries) if (e.section.equals(tab)) list.add(e);
		return list;
	}

	private static String tr(String key) {
		return Component.translatable(key).getString();
	}

	private Component title(Entry e) {
		if (e.id.startsWith("sound.")) return Component.translatable("soundCategory." + e.id.substring(6));
		return Component.translatable("packmixer.feature." + e.id);
	}

	@Override
	protected void init() {
		durabilityItemsY = -1;
		for (Entry e : settingsEntries) if (e.icon() != null) e.icon().preload();
		for (Entry e : soundEntries) if (e.icon() != null) e.icon().preload();
		GuiFit.fit(this);
		int w = Math.min(this.width - 16, Math.max(380, (int) (this.width * 0.66)));
		int h = Math.min(this.height - 26, Math.max(220, (int) (this.height * 0.7)));
		x0 = (this.width - w) / 2;
		x1 = x0 + w;
		y0 = Math.max(18, (this.height - h) / 2);
		y1 = y0 + h;
		listX1 = x0 + Math.max(130, w * 2 / 5);
		detailX0 = listX1 + 8;
		sectionRows.clear();
		sectionTitles.clear();
		rowDecor.clear();

		// header: < Back
		backW = this.font.width(Component.literal("< ").append(Component.translatable("packmixer.settings.back"))) + 10;
		addRenderableWidget(new Ui.TextButton(x0 + 10, y0 + 4, backW, 12, Component.literal("< ").append(Component.translatable("packmixer.settings.back")),
				false, Ui.TEXT, this::onClose));

		// tabs across the whole window
		int tabY = y0 + 24;
		int tabW = (x1 - x0 - 16 - 2 * (TABS.length - 1)) / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			String t = TABS[i];
			int count = t.equals("sounds") ? soundEntries.size() : (int) settingsEntries.stream().filter(en -> en.section.equals(t)).count();
			addRenderableWidget(tab(x0 + 8 + i * (tabW + 2), tabY, tabW, tr("packmixer.tab." + t), count, t.equals(tab), () -> switchTab(t)));
		}

		// list
		int listY0 = tabY + 17;
		int listY1 = y1 - 18;
		// rows get a little lower when the window is small, so the whole list fits without scrolling
		int rowH = Math.max(11, Math.min(15, (listY1 - listY0) / Math.max(1, entries().size())));
		List<Object> rows = new ArrayList<>();
		String section = null;
		for (Entry e : entries()) {
			rows.add(e);
		}
		int visible = Math.max(1, (listY1 - listY0) / rowH);
		maxListOffset = Math.max(0, rows.size() - visible);
		listOffset = Math.max(0, Math.min(listOffset, maxListOffset));
		// free room under the list (used for a preview when the settings on the right fill the whole height)
		int freeY = listY0 + Math.min(visible, rows.size() - listOffset) * rowH + 8;
		int[] leftFree = {x0 + 8, freeY, listX1 - x0 - 12, Math.min(110, listY1 - freeY)};
		for (int i = 0; i < visible && listOffset + i < rows.size(); i++) {
			Object row = rows.get(listOffset + i);
			int y = listY0 + i * rowH;
			if (row instanceof String sec) {
				long count = entries().stream().filter(en -> en.section.equals(sec)).count();
				sectionRows.add(new int[]{y, (int) count});
				sectionTitles.add(tr("packmixer.section." + sec));
				continue;
			}
			Entry e = (Entry) row;
			int reserve = e.toggle != null ? 28 : e.value != null && !e.value.get().isEmpty() ? Ui.smallWidth(e.value.get()) + 12 : 6;
			int room = listX1 - x0 - 12 - font.width("     ") - reserve;
			String name = title(e).getString();
			if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("...")).trim() + "...";
			addRenderableWidget(new Ui.TextButton(x0 + 8, y, listX1 - x0 - 12, rowH - 1, Component.literal("     " + name),
					e.id.equals(selected), Ui.TEXT, () -> {
				selected = e.id;
				lastSelected = e.id;
				listening = null;
				rebuildWidgets();
			}));
			rowDecor.add(new Object[]{e, y});
		}

		// details (right)
		int x = detailX0 + 8;
		int cw = Math.min(250, x1 - 12 - x);
		boxY = y0 + 60;
		preview = null;
		int y = boxY + 16;
		Entry e = entries().stream().filter(en -> en.id.equals(selected)).findFirst().orElse(entries().get(0));
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		var options = this.minecraft.options;

		// "Reset" in the box header
		addRenderableWidget(new Ui.TextButton(x1 - 12 - 30, boxY + 2, 28, 11, Component.translatable("packmixer.reset_short"), false, Ui.FAINT,
				() -> { resetEntry(e); saved(); rebuildWidgets(); }));

		if (e.toggle != null) {
			addRenderableWidget(toggleButton(x, y, cw, e));
			y += 18;
		}
		if (e.id.startsWith("sound.")) {
			SoundSource src = SoundSource.valueOf(SoundSource.values()[soundEntries.indexOf(e)].name());
			OptionInstance<Double> opt = options.getSoundSourceOptionInstance(src);
			addRenderableWidget(slider(x, y, cw, title(e).getString(), opt.get(), 0, 1, opt::set, v -> Math.round(v * 100) + "%"));
			y += 18;
		}
		switch (e.id) {
			case "item_position" -> {
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.enabled", () -> s.itemPositionEnabled, v -> s.itemPositionEnabled = v)); y += 18;
				addRenderableWidget(slider(x, y, cw, "X", s.itemX, -1, 1, v -> s.itemX = v, v -> String.format("%.2f", v))); y += 18;
				addRenderableWidget(slider(x, y, cw, "Y", s.itemY, -1, 1, v -> s.itemY = v, v -> String.format("%.2f", v))); y += 18;
				addRenderableWidget(slider(x, y, cw, "Z", s.itemZ, -1, 1, v -> s.itemZ = v, v -> String.format("%.2f", v))); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.size"), s.itemScale, 0.3, 1.5, v -> s.itemScale = v, v -> Math.round(v * 100) + "%")); y += 18;
			}
			case "glint" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.glint_strength"), options.glintStrength().get(), 0, 1,
						v -> options.glintStrength().set(v), v -> Math.round(v * 100) + "%")); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.glint_speed"), options.glintSpeed().get(), 0, 1,
						v -> options.glintSpeed().set(v), v -> Math.round(v * 100) + "%")); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.glint_gear", () -> s.glintOnlyGear, v -> s.glintOnlyGear = v)); y += 18;
			}
			case "zoom" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.zoom_strength"), s.zoomFactor, 1.5, 10, v -> s.zoomFactor = v,
						v -> String.format("%.1fx", v))); y += 18;
				addRenderableWidget(keyButton(x, y, cw, Features.zoomKey())); y += 18;
			}
			case "particles" -> {
				addRenderableWidget(Ui.glass(particlesLabel(), b -> {
					net.minecraft.server.level.ParticleStatus[] all = net.minecraft.server.level.ParticleStatus.values();
					options.particles().set(all[(options.particles().get().ordinal() + 1) % all.length]);
					saved();
					b.setMessage(particlesLabel());
				}).bounds(x, y, cw, 14).build()); y += 18;
				addRenderableWidget(slider(x, y, cw, Component.translatable("packmixer.settings.particle_size").getString(), s.particleSize, 0.2, 1,
						v -> s.particleSize = v, v -> Math.round(v * 100) + "%")); y += 18;
			}
			case "low_fire" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.fire_height"), s.fireOffset, 0, 0.5, v -> s.fireOffset = v,
						v -> Math.round(v / 0.5 * 100) + "%")); y += 18;
			}
			case "badges" -> {
				addRenderableWidget(Ui.glass(Component.translatable(s.badgeLeft ? "packmixer.badge.left" : "packmixer.badge.right"), b -> {
					s.badgeLeft = !s.badgeLeft;
					saved();
					b.setMessage(Component.translatable(s.badgeLeft ? "packmixer.badge.left" : "packmixer.badge.right"));
				}).bounds(x, y, cw, 14).build()); y += 18;
			}
			case "durability" -> {
				addRenderableWidget(Ui.glass(limitLabel(s), b -> {
					String[] types = {"PERCENTAGE", "DURABILITY", "BOTH"};
					int i = java.util.Arrays.asList(types).indexOf(s.durabilityLimitType);
					s.durabilityLimitType = types[(i + 1) % types.length];
					saved();
					rebuildWidgets();
				}).bounds(x, y, cw, 14).build()); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.durability.min_percent"), s.durabilityMinPercent, 0, 100,
						v -> s.durabilityMinPercent = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.durability.min_durability"), s.durabilityMinDurability, 0, 500,
						v -> s.durabilityMinDurability = (int) Math.round(v), v -> String.valueOf(Math.round(v)))); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.durability.ignore_unenchanted", () -> s.durabilityIgnoreUnenchanted,
						v -> s.durabilityIgnoreUnenchanted = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.durability.whitelist", () -> s.durabilityWhitelist,
						v -> s.durabilityWhitelist = v)); y += 18;
				addRenderableWidget(itemList(x, y + 10, cw, s.durabilityIgnoredItems, list -> s.durabilityIgnoredItems = list,
						"minecraft:elytra, minecraft:stone_*"));
				itemsLabel = "packmixer.durability.items";
				durabilityItemsY = y;
				y += 30;
			}
			case "dropped_loot" -> {
				String[] modes = {"VANILLA", "STILL", "FACE", "FACE_2D", "FLAT"};
				int bw = Math.max(90, cw / 2 - 2);
				for (String m : modes) {
					addRenderableWidget(new Ui.TextButton(x, y, bw, 14, Component.translatable("packmixer.loot." + m.toLowerCase(java.util.Locale.ROOT)),
							m.equals(s.lootMode), Ui.TEXT, () -> { s.lootMode = m; saved(); rebuildWidgets(); }));
					y += 16;
				}
				preview = new int[]{x + bw + 6, y - 16 * modes.length, cw - bw - 6, 16 * modes.length - 2};
				addRenderableWidget(slider(x, y, cw, tr("packmixer.size"), s.lootScale, 0.25, 3, v -> s.lootScale = v, v -> Math.round(v * 100) + "%")); y += 18;
			}
			case "drop_protection" -> {
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.drop.mode").append(": ").append(Component.translatable(
						"BLOCK".equals(s.dropMode) ? "packmixer.drop.mode.block" : "packmixer.drop.mode.confirm").withStyle(ChatFormatting.AQUA)), b -> {
					s.dropMode = "BLOCK".equals(s.dropMode) ? "CONFIRM" : "BLOCK";
					saved();
					rebuildWidgets();
				}).bounds(x, y, cw, 14).build()); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.drop.valuable", () -> s.dropProtectValuable, v -> s.dropProtectValuable = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.drop.enchanted", () -> s.dropProtectEnchanted, v -> s.dropProtectEnchanted = v)); y += 18;
				addRenderableWidget(itemList(x, y + 10, cw, s.dropProtectedItems, list -> s.dropProtectedItems = list, "minecraft:golden_apple, *_sword"));
				itemsLabel = "packmixer.drop.items";
				durabilityItemsY = y;
				y += 30;
			}
			case "totem_pop" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.size"), s.totemPopScale, 0.2, 2.5, v -> s.totemPopScale = v, v -> Math.round(v * 100) + "%")); y += 18;
				Ui.GlassButton test = Ui.glass(Component.translatable("packmixer.test_ingame"), b -> {
					onClose();
					this.minecraft.gameRenderer.displayItemActivation(new net.minecraft.world.item.ItemStack(Items.TOTEM_OF_UNDYING));
				}).bounds(x, y, cw, 14).build();
				test.active = this.minecraft.player != null;
				addRenderableWidget(test); y += 18;
				int ph = Math.max(0, y1 - 24 - y);
				if (ph >= 30) { preview = new int[]{x, y, cw, ph}; y += ph; }
			}
			case "hit_effects" -> {
				String[] pages = {"kill", "mace", "totem"};
				int pw = (cw - 4) / 3;
				for (int i = 0; i < pages.length; i++) {
					String p = pages[i];
					addRenderableWidget(new Ui.TextButton(x + i * (pw + 2), y, pw, 13, Component.translatable("packmixer.fx.page." + p),
							p.equals(fxPage), Ui.TEXT, () -> { fxPage = p; rebuildWidgets(); }));
				}
				y += 16;
				PackMixerConfig.HitFx fx = fx(s);
				int hw = (cw - 4) / 2, x2 = x + hw + 4;
				float[] hsv = HitEffects.toHsv(fx.color);
				addRenderableWidget(simpleToggle(x, y, hw, "packmixer.enabled", () -> fx.enabled, v -> fx.enabled = v));
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.fx.type." + fx.type.toLowerCase(java.util.Locale.ROOT)), b -> {
					int i = java.util.Arrays.asList(HitEffects.TYPES).indexOf(fx.type);
					fx.type = HitEffects.TYPES[(i + 1) % HitEffects.TYPES.length];
					saved();
					rebuildWidgets();
				}).bounds(x2, y, hw, 14).build()); y += 16;
				if (fxPage.equals("kill")) {
					addRenderableWidget(simpleToggle(x, y, hw, "packmixer.fx.players", () -> s.killFxPlayers, v -> s.killFxPlayers = v));
					addRenderableWidget(simpleToggle(x2, y, hw, "packmixer.fx.mobs", () -> s.killFxMobs, v -> s.killFxMobs = v)); y += 16;
				}
				addRenderableWidget(slider(x, y, hw, tr("packmixer.size"), fx.size, 0.25, 2, v -> fx.size = v, v -> Math.round(v * 100) + "%"));
				addRenderableWidget(slider(x2, y, hw, tr("packmixer.fx.density"), fx.density, 0.25, 2, v -> fx.density = v, v -> Math.round(v * 100) + "%")); y += 16;
				addRenderableWidget(slider(x, y, hw, tr("packmixer.fx.speed"), fx.speed, 0.25, 2, v -> fx.speed = v, v -> Math.round(v * 100) + "%"));
				addRenderableWidget(simpleToggle(x2, y, hw, "packmixer.fx.rainbow", () -> fx.rainbow, v -> fx.rainbow = v)); y += 16;
				if (!fx.rainbow) {
					addRenderableWidget(slider(x, y, hw, tr("packmixer.fx.hue"), hsv[0], 0, 1,
							v -> { hsv[0] = (float) v; fx.color = HitEffects.fromHsv(hsv[0], hsv[1], hsv[2]); }, v -> Math.round(v * 360) + "°"));
					addRenderableWidget(slider(x2, y, hw, tr("packmixer.fx.saturation"), hsv[1], 0, 1,
							v -> { hsv[1] = (float) v; fx.color = HitEffects.fromHsv(hsv[0], hsv[1], hsv[2]); }, v -> Math.round(v * 100) + "%")); y += 16;
					addRenderableWidget(slider(x, y, hw, tr("packmixer.fx.brightness"), hsv[2], 0.2, 1,
							v -> { hsv[2] = (float) v; fx.color = HitEffects.fromHsv(hsv[0], hsv[1], hsv[2]); }, v -> Math.round(v * 100) + "%"));
				}
				Ui.GlassButton test = Ui.glass(Component.translatable("packmixer.test_ingame"), b -> {
					onClose();
					var pl = this.minecraft.player;
					if (pl != null) HitEffects.play(fx, pl.position().add(pl.getLookAngle().multiply(1, 0, 1).normalize().scale(4)), 1.0);
				}).bounds(fx.rainbow ? x : x2, y, fx.rainbow ? cw : hw, 14).build();
				test.active = this.minecraft.player != null;
				addRenderableWidget(test); y += 18;
				int ph = Math.max(0, y1 - 24 - y);
				if (ph >= 26) { preview = new int[]{x, y, cw, ph}; y += ph; }
			}
			case "low_shield" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.shield_height"), s.shieldOffset, 0, 0.5, v -> s.shieldOffset = v,
						v -> Math.round(v / 0.5 * 100) + "%")); y += 18;
			}
			case "tt" -> {
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.tt.reset"), b -> { TotemTracker.reset(); saved(); })
						.bounds(x, y, cw, 14).build()); y += 18;
			}
			case "language" -> {
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.language.open"), b -> this.minecraft.gui.setScreen(
						new net.minecraft.client.gui.screens.options.LanguageSelectScreen(this, options, this.minecraft.getLanguageManager())))
						.bounds(x, y, cw, 14).build()); y += 18;
			}
			case "controls" -> {
				addRenderableWidget(keyButton(x, y, cw, PackMixerClient.openKey())); y += 18;
				addRenderableWidget(keyButton(x, y, cw, Features.zoomKey())); y += 18;
			}
			case "packmixer" -> {
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.resourcepacks", () -> s.includeResourcePacksFolder,
						v -> s.includeResourcePacksFolder = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.chat", () -> s.chatMessageOnApply, v -> s.chatMessageOnApply = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.snow", () -> s.menuSnow, v -> s.menuSnow = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.crystal_silent", () -> s.crystalSilent, v -> s.crystalSilent = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.autoupdate", () -> s.autoUpdate, v -> s.autoUpdate = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.share_cosmetics", () -> s.shareCosmetics, v -> s.shareCosmetics = v)); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.show_cosmetics", () -> s.showOthersCosmetics, v -> s.showOthersCosmetics = v)); y += 18;
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.builtin.regenerate"), b -> {
					b.active = false;
					s.builtinPacksVersion = 0;
					BuiltinPacks.generateIfNeeded(written -> { b.active = true; saved(); PackBuilder.rebuildAndApply(); }, true);
				}).bounds(x, y, cw, 14).build()); y += 18;
			}
			case "background" -> { // little pictures to click on, two per row
				// as big as possible, but always inside the window
				int n = Ui.BACKGROUNDS.size(), avail = y1 - 22 - y;
				int cols = 2, tw = 0, th = 0;
				for (cols = 2; cols <= 5; cols++) {
					tw = (cw - 4 * (cols - 1)) / cols;
					th = tw * 9 / 16;
					int rowCount = (n + cols - 1) / cols;
					if (rowCount * (th + 4) <= avail) break;
				}
				final int c = Math.min(cols, 5);
				for (int i = 0; i < n; i++) {
					String id = Ui.BACKGROUNDS.get(i);
					int bx = x + (i % c) * (tw + 4), by = y + (i / c) * (th + 4);
					addRenderableWidget(new Ui.FlatButton(bx, by, tw, th, Component.translatable("packmixer.bg." + id), () -> {
						s.menuBackground = id;
						saved();
						rebuildWidgets();
					}) {
						@Override
						protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
							int x = getX(), y = getY(), w = getWidth(), h = getHeight();
							g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, Ui.background(id), x, y, 0f, 0f, w, h, 512, 288, 512, 288);
							boolean on = id.equals(s.menuBackground);
							g.fill(x, y + h - 10, x + w, y + h, 0x90000000);
							String label = getMessage().getString();
							while (label.length() > 1 && Ui.smallWidth(label) > w - 5) label = label.substring(0, label.length() - 1);
							Ui.small(g, label, x + 3, y + h - 8, on ? 0xFFFFD86B : Ui.TEXT);
							if (on) g.outline(x, y, w, h, 0xFFFFD86B);
							else if (isHoveredOrFocused()) g.outline(x, y, w, h, 0x90FFFFFF);
						}
					});
				}
				y += ((n + c - 1) / c) * (th + 4);
			}
			case "profiles" -> {
				int bw = (cw - 4) / 2;
				for (int slot = 1; slot <= Profiles.COUNT; slot++) {
					final int sl = slot;
					addRenderableWidget(Ui.glass(Component.translatable("packmixer.profile.save", sl), b -> { Profiles.save(sl); saved(); rebuildWidgets(); })
							.bounds(x, y, bw, 14).build());
					Ui.GlassButton load = Ui.glass(Component.translatable("packmixer.profile.load", sl), b -> { Profiles.load(sl); saved(); })
							.bounds(x + bw + 4, y, bw, 14).build();
					load.active = Profiles.exists(sl);
					addRenderableWidget(load);
					y += 18;
				}
			}
			default -> {
			}
		}
		boxY1 = y + 2;
		if (preview == null && leftFree[3] >= 40 && (selected.equals("hit_effects") || selected.equals("totem_pop") || selected.equals("dropped_loot")))
			preview = leftFree;

		// footer: Save
		int saveW = 58;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.save"), b -> onClose()).bounds(x1 - 12 - saveW, y1 - 17, saveW, 13).light().build());
	}

	private AbstractWidget tab(int x, int y, int w, String label, int count, boolean on, Runnable action) {
		return new Ui.FlatButton(x, y, w, 13, Component.literal(label), action) {
			@Override
			protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				float sel = Ui.anim("tab" + label, on, 8f), hv = Ui.anim("tabh" + label, isHoveredOrFocused(), 10f);
				int a = (int) Math.max(sel * 0x40, hv * 0x20);
				if (a > 0) g.fillGradient(getX(), getY(), getX() + getWidth(), getY() + getHeight(), a << 24 | 0xFFFFFF, (int) (a * 0.5f) << 24 | 0xFFFFFF);
				if (sel > 0.01f) { // underline that grows out of the middle
					int half = Math.round(getWidth() / 2f * sel), mid = getX() + getWidth() / 2;
					g.fill(mid - half, getY() + getHeight() - 1, mid + half, getY() + getHeight() + 1, 0xFFFFFFFF);
				}
				int tw = font.width(label) + 4 + Ui.smallWidth(String.valueOf(count)) + 4;
				int tx = getX() + (getWidth() - tw) / 2;
				g.text(font, label, tx, getY() + 3, Ui.mix(Ui.DIM, Ui.TEXT, Math.max(sel, hv)), false);
				int bx = tx + font.width(label) + 4;
				g.fill(bx, getY() + 3, bx + Ui.smallWidth(String.valueOf(count)) + 4, getY() + 10, 0x40FFFFFF);
				Ui.small(g, String.valueOf(count), bx + 2, getY() + 4, Ui.DIM);
			}
		};
	}

	private void switchTab(String t) {
		LAST_PER_TAB.put(tab, selected);
		tab = t;
		lastTab = t;
		listOffset = 0;
		String remembered = LAST_PER_TAB.get(t);
		selected = remembered != null && entries().stream().anyMatch(e -> e.id.equals(remembered)) ? remembered : entries().get(0).id;
		lastSelected = selected;
		listening = null;
		rebuildWidgets();
	}

	private void resetEntry(Entry e) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		var o = this.minecraft.options;
		switch (e.id) {
			case "item_position" -> { s.itemPositionEnabled = false; s.itemX = 0; s.itemY = 0; s.itemZ = 0; s.itemScale = 1; }
			case "glint" -> { o.glintStrength().set(0.75); o.glintSpeed().set(0.5); s.glintOnlyGear = true; }
			case "zoom" -> { s.zoomEnabled = true; s.zoomFactor = 4; }
			case "fullbright" -> s.fullbright = false;
			case "weather" -> s.clearWeather = false;
			case "particles" -> {
				o.particles().set(net.minecraft.server.level.ParticleStatus.ALL);
				s.particleSize = 1.0;
			}
			case "low_fire" -> { s.lowFire = false; s.fireOffset = 0.3; }
			case "low_shield" -> { s.lowShield = false; s.shieldOffset = 0.25; }
			case "durability" -> {
				s.durabilityActive = true; s.durabilityLimitType = "PERCENTAGE"; s.durabilityMinPercent = 10; s.durabilityMinDurability = 30;
				s.durabilityIgnoreUnenchanted = false; s.durabilityWhitelist = false; s.durabilityIgnoredItems = new ArrayList<>();
			}
			case "ancient_debris" -> { s.ancientDebris = false; PackBuilder.rebuildAndApply(); }
			case "dropped_loot" -> { s.lootMode = "VANILLA"; s.lootScale = 1.0; }
			case "drop_protection" -> {
				s.dropProtection = true; s.dropMode = "CONFIRM"; s.dropProtectValuable = true; s.dropProtectEnchanted = true;
				s.dropProtectedItems = new ArrayList<>();
			}
			case "totem_pop" -> s.totemPopScale = 1.0;
			case "hit_effects" -> {
				PackMixerConfig.Settings d = new PackMixerConfig.Settings();
				switch (fxPage) {
					case "mace" -> s.maceFx = d.maceFx;
					case "totem" -> s.totemFx = d.totemFx;
					default -> { s.killFx = d.killFx; s.killFxPlayers = d.killFxPlayers; s.killFxMobs = d.killFxMobs; }
				}
			}
			case "crystal_fx" -> { s.crystalFx = false; PackBuilder.rebuildAndApply(); }
			case "tt" -> { s.totemTracker = true; TotemTracker.reset(); }
			case "controls" -> {
				PackMixerClient.openKey().setKey(PackMixerClient.openKey().getDefaultKey());
				Features.zoomKey().setKey(Features.zoomKey().getDefaultKey());
				KeyMapping.resetMapping();
			}
			case "packmixer" -> { s.includeResourcePacksFolder = true; s.chatMessageOnApply = true; s.menuSnow = false; s.autoUpdate = true; s.shareCosmetics = true; s.showOthersCosmetics = true; s.crystalSilent = false; }
			default -> {
				if (e.id.startsWith("sound.")) {
					SoundSource src = SoundSource.values()[soundEntries.indexOf(e)];
					o.getSoundSourceOptionInstance(src).set(1.0);
				}
			}
		}
		o.save();
	}

	private int durabilityItemsY = -1;
	private String itemsLabel = "packmixer.durability.items";
	/** Area of the live preview on the current page (x, y, w, h), or null. */
	private int[] preview;

	private static PackMixerConfig.HitFx fx(PackMixerConfig.Settings s) {
		return switch (fxPage) {
			case "mace" -> s.maceFx;
			case "totem" -> s.totemFx;
			default -> s.killFx;
		};
	}

	/** Text field for item ids ("minecraft:" may be left out, * as placeholder), saved while typing. */
	private net.minecraft.client.gui.components.EditBox itemList(int x, int y, int w, List<String> current, Consumer<List<String>> set, String hint) {
		var box = new net.minecraft.client.gui.components.EditBox(this.font, x, y, w, 14, Component.empty());
		box.setMaxLength(2000);
		box.setValue(String.join(", ", current));
		box.setHint(Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY));
		box.setResponder(text -> {
			List<String> list = new ArrayList<>();
			for (String p : text.split("[,;\\s]+")) if (!p.isBlank()) list.add(p.trim());
			set.accept(list);
			saved();
		});
		return box;
	}

	/** Live previews: dropped items, the totem pop, the hit effects. */
	private void drawPreview(GuiGraphicsExtractor g, String id, int px, int py, int pw, int ph) {
		g.fill(px, py, px + pw, py + ph, 0x40000000);
		g.outline(px, py, pw, ph, 0x30FFFFFF);
		g.enableScissor(px + 1, py + 1, px + pw - 1, py + ph - 1);
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		float t = (System.currentTimeMillis() % 100000) / 1000f;
		switch (id) {
			case "dropped_loot" -> SettingsPreviews.loot(g, px, py, pw, ph, s.lootMode, (float) s.lootScale, t);
			case "totem_pop" -> SettingsPreviews.totem(g, px, py, pw, ph, (float) s.totemPopScale, t);
			case "hit_effects" -> SettingsPreviews.effect(g, px, py, pw, ph, fx(s), t);
			default -> {
			}
		}
		g.disableScissor();
	}

	private static String limitText(PackMixerConfig.Settings s) {
		return switch (s.durabilityLimitType) {
			case "DURABILITY" -> String.valueOf(s.durabilityMinDurability);
			case "BOTH" -> s.durabilityMinPercent + "% / " + s.durabilityMinDurability;
			default -> s.durabilityMinPercent + "%";
		};
	}

	private static Component limitLabel(PackMixerConfig.Settings s) {
		return Component.translatable("packmixer.durability.limit_type").append(": ")
				.append(Component.translatable("packmixer.durability.type." + s.durabilityLimitType.toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.AQUA));
	}

	private void saved() {
		PackMixerConfig.saveSettings();
		savedAt = System.currentTimeMillis();
	}

	private Ui.GlassButton toggleButton(int x, int y, int w, Entry e) {
		return simpleToggle(x, y, w, "packmixer.enabled", e.toggle, e.setToggle);
	}

	private Ui.GlassButton simpleToggle(int x, int y, int w, String key, BooleanSupplier get, Consumer<Boolean> set) {
		return Ui.glass(onOff(Component.translatable(key), get.getAsBoolean()), b -> {
			set.accept(!get.getAsBoolean());
			saved();
			rebuildWidgets();
		}).bounds(x, y, w, 14).build();
	}

	private static Component onOff(Component label, boolean on) {
		return label.copy().append(": ").append(on
				? Component.translatable("packmixer.on").withStyle(ChatFormatting.GREEN)
				: Component.translatable("packmixer.off").withStyle(ChatFormatting.RED));
	}

	private Ui.GlassButton keyButton(int x, int y, int w, KeyMapping key) {
		Ui.GlassButton[] ref = new Ui.GlassButton[1];
		ref[0] = Ui.glass(keyLabel(key), b -> {
			listening = key;
			listeningButton = ref[0];
			b.setMessage(keyLabel(key));
		}).bounds(x, y, w, 14).build();
		return ref[0];
	}

	private Component particlesLabel() {
		return Component.translatable("packmixer.feature.particles").append(": ").append(this.minecraft.options.particles().get().caption());
	}

	private Component keyLabel(KeyMapping key) {
		Component name = listening == key
				? Component.literal("> ").append(Component.translatable("packmixer.settings.key.press")).append(" <").withStyle(ChatFormatting.YELLOW)
				: key.getTranslatedKeyMessage();
		return Component.translatable(key.getName()).append(": ").append(name);
	}

	/** Slider in the reference style: light filled bar with a handle and the text on top. */
	private AbstractWidget slider(int x, int y, int w, String label, double value, double min, double max,
			DoubleConsumer setter, DoubleFunction<String> format) {
		double norm = (value - min) / (max - min);
		return new AbstractSliderButton(x, y, w, 14, Component.empty(), Math.max(0, Math.min(1, norm))) {
			{
				updateMessage();
			}

			private double real() {
				return min + this.value * (max - min);
			}

			@Override
			public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				int x = getX(), y = getY(), w = getWidth(), h = getHeight();
				float hv = Ui.anim("slider" + x + "," + y, isHoveredOrFocused(), 9f);
				g.fill(x, y, x + w, y + h, 0x30000000);
				int fill = (int) (w * this.value);
				g.fillGradient(x, y, x + fill, y + h, Ui.mix(0xC0E6E4F0, 0xE0F4F3FA, hv), Ui.mix(0xA0C4C1D6, 0xC0D2D0E0, hv));
				g.fill(x, y, x + fill, y + 1, 0x50FFFFFF);
				Ui.glow(g, x + fill - 1, y - 1, 3, h + 2, 0xFFFFFF, 0.6f + 0.4f * hv);
				g.fill(x + fill - 1, y - 1, x + fill + 2, y + h + 1, 0xFFFFFFFF);
				g.outline(x, y, w, h, Ui.mix(0x40FFFFFF, 0x90FFFFFF, hv));
				int tw = font.width(getMessage());
				int tx = x + fill + 6;
				if (fill + 6 + tw > w - 4) tx = fill - 6 - tw >= 4 ? x + fill - 6 - tw : x + (w - tw) / 2;
				g.text(font, getMessage(), tx, y + 3, Ui.TEXT, true);
			}

			@Override
			protected void updateMessage() {
				setMessage(Component.literal(label + ": " + format.apply(real())));
			}

			@Override
			protected void applyValue() {
				setter.accept(real());
				saved();
			}
		};
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (listening != null) {
			if (!event.isEscape()) {
				listening.setKey(InputConstants.getKey(event));
				KeyMapping.resetMapping();
				this.minecraft.options.save();
				saved();
			}
			KeyMapping k = listening;
			listening = null;
			if (listeningButton != null) listeningButton.setMessage(keyLabel(k));
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX < listX1 && scrollY != 0) {
			listOffset += scrollY > 0 ? -1 : 1;
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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

	private void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ui.header(g, this.width, null);
		Ui.window(g, x0, y0, x1, y1);
		Ui.headerBar(g, x0, y0, x1);
		Ui.brand(g, x0 + 18 + backW, y0 + 6, tr("packmixer.settings"));
		g.fill(x0 + 8, y0 + 38, x1 - 8, y0 + 39, Ui.LINE);
		if (System.currentTimeMillis() - savedAt < 2500) {
			String t = "✓ " + tr("packmixer.saved");
			Ui.small(g, t, x1 - 10 - Ui.smallWidth(t), y0 + 7, Ui.DIM);
		}
		// list separator
		g.fill(listX1 + 2, y0 + 42, listX1 + 3, y1 - 20, Ui.LINE);

		// detail header + box (behind the widgets)
		Entry e = entries().stream().filter(en -> en.id.equals(selected)).findFirst().orElse(entries().get(0));
		int x = detailX0 + 8;
		Ui.item(g, e.icon, x, y0 + 43, 10);
		g.text(this.font, title(e), x + 14, y0 + 43, Ui.TEXT, false);
		String desc = e.id.startsWith("sound.") ? tr("packmixer.sound.desc") : tr("packmixer.feature." + e.id + ".desc");
		Ui.smallWrapped(g, desc, x + 14, y0 + 52, x1 - 14 - (x + 14), 1, Ui.FAINT);
		g.fill(x - 4, boxY, x1 - 10, boxY1, 0x38000000);
		Ui.section(g, title(e).getString(), null, x, boxY + 4);
		g.fill(x, boxY + 14, x1 - 14, boxY + 15, Ui.LINE);
		if (preview != null) drawPreview(g, e.id, preview[0], preview[1], preview[2], preview[3]);

		if (durabilityItemsY >= 0) Ui.small(g, tr(itemsLabel), x, durabilityItemsY + 2, Ui.FAINT);
		super.extractRenderState(g, mouseX, mouseY, delta);

		// list decorations: icons, values, switches
		for (int i = 0; i < sectionRows.size(); i++) {
			int[] sr = sectionRows.get(i);
			g.fill(x0 + 9, sr[0] + 3, x0 + 10, sr[0] + 10, Ui.TEXT);
			Ui.small(g, sectionTitles.get(i).toUpperCase(), x0 + 13, sr[0] + 4, Ui.TEXT);
			Ui.small(g, String.valueOf(sr[1]), x0 + 15 + Ui.smallWidth(sectionTitles.get(i).toUpperCase()), sr[0] + 4, Ui.FAINT);
		}
		for (Object[] rd : rowDecor) {
			Entry en = (Entry) rd[0];
			int y = (int) rd[1];
			Ui.item(g, en.icon, x0 + 13, y + 2, 10);
			if (en.toggle != null) {
				Ui.drawSwitch(g, listX1 - 22, y + 3, en.toggle.getAsBoolean());
			} else if (en.value != null) {
				String v = en.value.get();
				if (!v.isEmpty()) Ui.small(g, v, listX1 - 8 - Ui.smallWidth(v), y + 4, Ui.FAINT);
			}
		}
		Ui.smallWrapped(g, tr("packmixer.settings.footer"), x0 + 10, y1 - 13, x1 - 12 - 58 - 8 - (x0 + 10), 1, Ui.FAINT);
	}

	@Override
	public void onClose() {
		PackMixerConfig.saveSettings();
		this.minecraft.options.save();
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		super.removed();
		GuiFit.restore();
	}
}
