package de.testo.packmixer;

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
import net.minecraft.client.gui.components.Tooltip;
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
public class PackMixerSettingsScreen extends Screen implements Backdrop.Still {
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
	/** Start page with the cards (false = one mod's page). Tests open a page directly. */
	private boolean grid = !openDetail;
	public static boolean openDetail;
	static final java.util.function.Consumer<PackMixerSettingsScreen> TRAILER = scr -> net.minecraft.client.Minecraft.getInstance()
			.gui.setScreen(new TrailerScreen(scr, ChangelogScreen.modVersion(), sinceForReplay(ChangelogScreen.modVersion())));

	/** Replay: everything new in this update series (1.15.0, 1.15.1, 1.15.2 ... of the current 1.15). */
	static String sinceForReplay(String v) {
		String[] p = v.split("[^0-9]+");
		try {
			int minor = Integer.parseInt(p[1]);
			return p[0] + "." + (minor - 1) + ".9";
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** Tests: which tab the start page shows. */
	static void lastTabForTest(String t) {
		lastTab = t;
		lastSelected = "";
	}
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
		settingsEntries.add(new Entry("studio", "items", Ui.icon(Items.PAINTING), null, null, null));
		settingsEntries.add(new Entry("no_hotbar_drop", "items", Ui.icon(Items.BARRIER), () -> s.noHotbarDrop,
				v -> s.noHotbarDrop = v, null));
		settingsEntries.add(new Entry("hit_effects", "pvp", Ui.icon(Items.NETHER_STAR), null, null, () -> {
			int n = (s.killFx.enabled ? 1 : 0) + (s.maceFx.enabled ? 1 : 0) + (s.totemFx.enabled ? 1 : 0);
			return n + " / 3";
		}));
		settingsEntries.add(new Entry("totem_pop", "pvp", Ui.icon(Items.TOTEM_OF_UNDYING), null, null, () -> Math.round(s.totemPopScale * 100) + "%"));
		settingsEntries.add(new Entry("zoom", "screen", Ui.icon(Items.SPYGLASS), () -> s.zoomEnabled, v -> s.zoomEnabled = v, null));
		settingsEntries.add(new Entry("fullbright", "screen", Ui.icon(Items.TORCH), () -> s.fullbright, v -> s.fullbright = v, null));
		settingsEntries.add(new Entry("weather", "screen", Ui.icon(Items.CLOCK), () -> s.clearWeather, v -> s.clearWeather = v, null));
		settingsEntries.add(new Entry("live_sky", "screen", Ui.icon(Items.ENDER_EYE), () -> s.liveSky, v -> {
			s.liveSky = v;
			PackMixerConfig.saveSettings();
			SkyboxRenderer.markDirty();
		}, null));
		settingsEntries.add(new Entry("particles", "screen", Ui.icon(Items.BLAZE_POWDER), null, null,
				() -> o.particles().get().caption().getString() + (s.particleSize < 0.999 ? " · " + Math.round(s.particleSize * 100) + "%" : "")));
		settingsEntries.add(new Entry("low_fire", "screen", Ui.icon(Items.FIRE_CHARGE), () -> s.lowFire, v -> s.lowFire = v, null));
		settingsEntries.add(new Entry("badges", "screen", Ui.icon(Items.NAME_TAG), () -> s.showBadges, v -> s.showBadges = v, null));
		settingsEntries.add(new Entry("low_shield", "pvp", Ui.icon(Items.SHIELD), () -> s.lowShield, v -> s.lowShield = v, null));
		settingsEntries.add(new Entry("cobweb", "pvp", Ui.icon(Items.COBWEB), () -> s.cobwebOutline, v -> {
			s.cobwebOutline = v;
			PackMixerConfig.saveSettings();
			PackBuilder.rebuildAndApply();
		}, () -> s.cobwebWidth + " px"));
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
		settingsEntries.add(new Entry("hit_crosshair", "pvp", Ui.icon(Items.TARGET), () -> s.hitCrosshair, v -> s.hitCrosshair = v, null));
		settingsEntries.add(new Entry("low_particles", "pvp", Ui.icon(Items.WIND_CHARGE), () -> s.lowParticles, v -> s.lowParticles = v, null));
		settingsEntries.add(new Entry("no_explosions", "pvp", Ui.icon(Items.TNT), () -> s.noExplosions, v -> s.noExplosions = v, null));
		settingsEntries.add(new Entry("crystal_glow", "pvp", Ui.icon(Items.END_CRYSTAL), () -> s.crystalGlow, v -> s.crystalGlow = v,
				() -> s.crystalGlow ? s.crystalGlowStrength + "%" : ""));
		settingsEntries.add(new Entry("pop_chams", "pvp", Ui.icon(Items.ARMOR_STAND), () -> s.popChams, v -> s.popChams = v, null));
		settingsEntries.add(new Entry("tt", "pvp", Ui.icon(Items.CLOCK), () -> s.totemTracker, v -> s.totemTracker = v, null));
		settingsEntries.add(new Entry("invsee", "pvp", Ui.icon(Items.CHEST), () -> s.invseeOverlay, v -> s.invseeOverlay = v,
				() -> s.invseeItems.size() + " Items"));
		settingsEntries.add(new Entry("phone", "menu", Ui.icon(Items.RECOVERY_COMPASS), () -> s.phone, v -> s.phone = v,
				() -> de.testo.packmixer.phone.mc.PhoneKeys.INSTANCE == null ? "" : de.testo.packmixer.phone.mc.PhoneKeys.INSTANCE.openKeyName()));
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

	/** For the main menu: every mod feature with its picture, switch and short text. */
	record Mod(String id, String section, Ui.Icon icon, BooleanSupplier on, Consumer<Boolean> set, String title, String text) {
	}

	static List<Mod> mods() {
		List<Mod> out = new ArrayList<>();
		PackMixerSettingsScreen all = new PackMixerSettingsScreen(null);
		for (Entry e : all.settingsEntries) {
			if (e.icon() != null) e.icon().preload();
			String d = tr("packmixer.feature." + e.id + ".short");
			if (d.startsWith("packmixer.")) d = e.value != null ? e.value.get() : "";
			out.add(new Mod(e.id, e.section, e.icon, e.toggle, e.setToggle, all.title(e).getString(), d));
		}
		return out;
	}

	private boolean direct;
	/** The main menu's window and sidebar around this page. */
	private final HubScreen shell = new HubScreen(null);

	/** One mod's own page; back leads to the parent. */
	static PackMixerSettingsScreen page(Screen parent, String id) {
		if (id.startsWith("sound.")) lastTab = "sounds";
		else if (lastTab.equals("sounds")) lastTab = "items";
		lastSelected = id;
		PackMixerSettingsScreen s = new PackMixerSettingsScreen(parent);
		s.grid = id.startsWith("sound.");
		s.direct = true;
		return s;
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

	/** The options use the room they have: a little more air between the rows. */
	private void spread() {
		if (grid) return;
		int top = boxY + 16, bottom = top, right = preview == null ? x1 : preview[0] - 2;
		List<AbstractWidget> rows = new ArrayList<>();
		for (var c : children())
			if (c instanceof AbstractWidget w && w.getY() >= top && w.getY() < y1 - 30 && w.getX() + w.getWidth() <= right) {
				rows.add(w);
				bottom = Math.max(bottom, w.getY() + w.getHeight());
			}
		if (bottom <= top) return;
		float f = Math.min(1.34f, (y1 - 34 - top) / (float) (bottom - top + 4));
		if (f <= 1.02f) return;
		if (durabilityItemsY >= top) durabilityItemsY = top + Math.round((durabilityItemsY - top) * f);
		for (AbstractWidget w : rows) {
			w.setY(top + Math.round((w.getY() - top) * f));
			if (w.getHeight() >= 11 && w.getHeight() <= 16) w.setHeight(Math.round(w.getHeight() * Math.min(f, 1.25f)));
		}
	}

	@Override
	protected void init() {
		build();
		spread();
	}

	private void build() {
		durabilityItemsY = -1;
		for (Entry e : settingsEntries) if (e.icon() != null) e.icon().preload();
		for (Entry e : soundEntries) if (e.icon() != null) e.icon().preload();
		GuiFit.fit(this, !grid && selected.equals("crystal_glow") ? 300 : 250); // the page with the most controls
		boolean invPreview = !grid && selected.equals("invsee");
		shell.embed(HubScreen.Page.MODS);
		x0 = shell.cx0;
		x1 = shell.cx1;
		y0 = shell.cy0;
		y1 = shell.cy1;
		int w = x1 - x0;
		listX1 = x0 + Math.max(130, w * 2 / 5);
		detailX0 = listX1 + 8;
		sectionRows.clear();
		sectionTitles.clear();
		rowDecor.clear();

		// the grid of mods (start page)
		if (grid) {
			initGrid();
			return;
		}
		// a mod's own page: settings on the left, preview (if it has one) on the right
		boolean hasPreview = invPreview || selected.equals("hit_effects") || selected.equals("totem_pop") || selected.equals("dropped_loot") || selected.equals("low_shield")
				|| selected.equals("cobweb") || selected.equals("crystal_glow") || selected.equals("pop_chams") || selected.equals("no_explosions") || selected.equals("low_particles") || selected.equals("hit_crosshair");
		int innerW = x1 - x0 - 28;
		// Leave the preview as much room as the panel has beside a normal inventory.
		int controls = invPreview ? Math.clamp(innerW - this.width / 2 + 72, 152, 340) : (int)(innerW * 0.56);
		int[] leftFree = {x0 + 14 + controls + 10, y0 + 46, innerW - controls - 10, y1 - 32 - (y0 + 46)};
		// details (right)
		int x = x0 + 14;
		int cw = hasPreview ? controls : Math.min(innerW, 340);
		if (!hasPreview) x = (x0 + x1) / 2 - cw / 2;
		boxY = y0 + 30;
		preview = null;
		int y = boxY + 16;
		Entry e = entries().stream().filter(en -> en.id.equals(selected)).findFirst().orElse(entries().get(0));
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		var options = this.minecraft.options;

		// Back (to the grid) and Reset to default at the bottom
		int backBtnW = Math.max(60, UiKit.w(Component.translatable("packmixer.settings.back")) + 24);
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.settings.back"), b -> onClose()).bounds(x0 + 14, y1 - 26, backBtnW, 17).build());
		int rw = UiKit.w(Component.translatable("packmixer.reset_default")) + 24;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.reset_default"), b -> { resetEntry(e); saved(); rebuildWidgets(); })
				.bounds(x1 - 14 - rw, y1 - 26, rw, 17).build());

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
			case "live_sky" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.sky_quality"), s.liveSkyQuality, 25, 100, v -> s.liveSkyQuality = (int) Math.round(v),
						v -> Math.round(v) + "%")); y += 18;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.sky_weather", () -> s.skyWeather, v -> {
					s.skyWeather = v;
					SkyWeather.markDirty();
				})); y += 18;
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
				addRenderableWidget(itemList(x, y + 10, cw - 74, s.durabilityIgnoredItems, list -> s.durabilityIgnoredItems = list,
						"minecraft:elytra, minecraft:stone_*"));
				addRenderableWidget(pickerButton(x + cw - 70, y + 10, 70, "packmixer.feature.durability", s.durabilityIgnoredItems,
						list -> s.durabilityIgnoredItems = list));
				itemsLabel = "packmixer.durability.items";
				durabilityItemsY = y;
				y += 30;
			}
			case "dropped_loot" -> {
				String[] modes = {"VANILLA", "STILL", "FACE", "FACE_2D", "FLAT"};
				int bw = (cw - 4) / 2; // two columns, so the page fits on small screens too
				for (int i = 0; i < modes.length; i++) {
					String m = modes[i];
					addRenderableWidget(new Ui.TextButton(x + (i % 2) * (bw + 4), y + (i / 2) * 16, bw, 14,
							Component.translatable("packmixer.loot." + m.toLowerCase(java.util.Locale.ROOT)),
							m.equals(s.lootMode), Ui.TEXT, () -> { s.lootMode = m; saved(); rebuildWidgets(); }));
				}
				y += 16 * ((modes.length + 1) / 2) + 2;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.size"), s.lootScale, 0.25, 3, v -> s.lootScale = v, v -> Math.round(v * 100) + "%")); y += 18;
				// which items get the look (none chosen = all items)
				Ui.GlassButton only = pickerButton(x, y, cw, "packmixer.feature.dropped_loot", s.lootItems, list -> s.lootItems = list);
				only.setMessage(Component.translatable(s.lootItems.isEmpty() ? "packmixer.loot.all_items" : "packmixer.loot.some_items", s.lootItems.size()));
				addRenderableWidget(only); y += 18;
				// some items bigger than the others (an elytra, a totem ...)
				int half = (cw - 4) / 2;
				Ui.GlassButton bigBtn = pickerButton(x, y, half, "packmixer.loot.big_title", s.lootBigItems, list -> s.lootBigItems = list);
				bigBtn.setMessage(Component.translatable("packmixer.loot.big", s.lootBigItems.size()));
				addRenderableWidget(bigBtn);
				addRenderableWidget(slider(x + half + 4, y, half, tr("packmixer.loot.big_size"), s.lootBigScale, 1.0, 4.0, v -> s.lootBigScale = v,
						v -> Math.round(v * 100) + "%")); y += 18;
			}
			case "invsee" -> {
				// which items the list next to /invsee counts
				addRenderableWidget(itemList(x, y + 10, cw - 74, s.invseeItems, list -> s.invseeItems = list, "minecraft:totem_of_undying, *_potion"));
				addRenderableWidget(pickerButton(x + cw - 70, y + 10, 70, "packmixer.invsee.picker_title", s.invseeItems, list -> s.invseeItems = list));
				itemsLabel = "packmixer.invsee.items";
				durabilityItemsY = y;
				y += 30;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.invsee.own", () -> s.invseeOwn, v -> s.invseeOwn = v)); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.size"), InvSeeLayout.limit(s.invseeScale),
						InvSeeLayout.MIN, InvSeeLayout.MAX, v -> s.invseeScale = Math.round(v * 100) / 100.0,
						v -> Math.round(v * 100) + "%")); y += 18;
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.invsee.reset"), b -> {
					s.invseeX = s.invseeY = -1;
					saved();
				}).bounds(x, y, cw, 14).build()); y += 18;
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
				int hw2 = (cw - 4) / 2;
				addRenderableWidget(simpleToggle(x, y, hw2, "packmixer.drop.lock_icon", () -> s.dropLockIcon, v -> s.dropLockIcon = v));
				addRenderableWidget(simpleToggle(x + hw2 + 4, y, hw2, "packmixer.drop.inventory", () -> s.dropInventory, v -> s.dropInventory = v)); y += 18;
				addRenderableWidget(itemList(x, y + 10, cw - 74, s.dropProtectedItems, list -> s.dropProtectedItems = list, "minecraft:golden_apple, *_sword"));
				addRenderableWidget(pickerButton(x + cw - 70, y + 10, 70, "packmixer.drop.picker_title", s.dropProtectedItems,
						list -> s.dropProtectedItems = list));
				itemsLabel = "packmixer.drop.items";
				durabilityItemsY = y;
				y += 30;
			}
			case "totem_pop" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.size"), s.totemPopScale, 0.2, 2.5, v -> s.totemPopScale = v, v -> Math.round(v * 100) + "%")); y += 18;
				Ui.GlassButton test = Ui.glass(Component.translatable("packmixer.test_ingame"), b -> {
					closeAll();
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
					closeAll();
					var pl = this.minecraft.player;
					if (pl != null) HitEffects.play(fx, pl.position().add(pl.getLookAngle().multiply(1, 0, 1).normalize().scale(4)), 1.0);
				}).bounds(fx.rainbow ? x : x2, y, fx.rainbow ? cw : hw, 14).build();
				test.active = this.minecraft.player != null;
				addRenderableWidget(test); y += 18;
				int ph = Math.max(0, y1 - 24 - y);
				if (ph >= 26) { preview = new int[]{x, y, cw, ph}; y += ph; }
			}
			case "cobweb" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.cobweb.width"), s.cobwebWidth, 1, 8, v -> {
					int px = (int) Math.round(v);
					if (px != s.cobwebWidth) {
						s.cobwebWidth = px;
						cobwebDirty = System.currentTimeMillis();
					}
				}, v -> Math.round(v) + " px")); y += 18;
				y = colorPicker(x, y, cw, () -> s.cobwebColor, c -> {
					s.cobwebColor = c;
					cobwebDirty = System.currentTimeMillis();
				}, simpleToggle(0, 0, 10, "packmixer.cobweb.web", () -> s.cobwebShowWeb, v -> {
					s.cobwebShowWeb = v;
					cobwebDirty = System.currentTimeMillis();
				}));
			}
			case "studio" -> {
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.studio.open"), b -> this.minecraft.gui.setScreen(new StudioScreen(this)))
						.bounds(x, y, cw, 16).light().build()); y += 20;
			}
			case "crystal_glow" -> {
				int hw = (cw - 4) / 2, x2 = x + hw + 4;
				String[] tabs = {"colors", "light"};
				for (int i = 0; i < 2; i++) {
					String p = tabs[i];
					addRenderableWidget(new Ui.TextButton(i == 0 ? x : x2, y, hw, 13, Component.translatable("packmixer.crystal_glow.page." + p), p.equals(glowPage), Ui.TEXT, () -> {
						glowPage = p;
						rebuildWidgets();
					}));
				}
				y += 16;
				if (glowPage.equals("light")) {
					addRenderableWidget(slider(x, y, cw, tr("packmixer.crystal_glow.strength"), s.crystalGlowStrength, 0, 100, v -> s.crystalGlowStrength = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
					addRenderableWidget(slider(x, y, hw, tr("packmixer.crystal_glow.bloom"), s.crystalBloomStrength, 0, 200, v -> s.crystalBloomStrength = (int) Math.round(v), v -> Math.round(v) + "%"));
					addRenderableWidget(slider(x2, y, hw, tr("packmixer.crystal_glow.spread"), s.crystalGlowSpread, 0, 100, v -> s.crystalGlowSpread = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
					addRenderableWidget(slider(x, y, hw, tr("packmixer.crystal_glow.pulse"), s.crystalPulse, 0, 100, v -> s.crystalPulse = (int) Math.round(v), v -> Math.round(v) + "%"));
					addRenderableWidget(slider(x2, y, hw, tr("packmixer.fx.speed"), s.crystalPulseSpeed, 0, 100, v -> s.crystalPulseSpeed = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
					addRenderableWidget(slider(x, y, hw, tr("packmixer.crystal_glow.core"), s.crystalCoreSize, 60, 130, v -> s.crystalCoreSize = (int) Math.round(v), v -> Math.round(v) + "%"));
					addRenderableWidget(slider(x2, y, hw, tr("packmixer.crystal_glow.glass"), s.crystalGlassOpacity, 0, 100, v -> s.crystalGlassOpacity = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
					addRenderableWidget(simpleToggle(x, y, cw, "packmixer.crystal_glow.glint", () -> s.crystalGlint, v -> s.crystalGlint = v)); y += 18;
				} else {
					String mode = s.crystalGlowMode;
					String[] modes = {"SOLID", "BLEND", "RAINBOW"};
					int mw = (cw - 4) / 3;
					for (int i = 0; i < 3; i++) {
						String m = modes[i];
						addRenderableWidget(new Ui.TextButton(x + i * (mw + 2), y, mw, 13, Component.translatable("packmixer.crystal_glow.mode." + m.toLowerCase(java.util.Locale.ROOT)), m.equals(mode), Ui.TEXT, () -> {
							s.crystalGlowMode = m;
							saved();
							rebuildWidgets();
						}));
					}
					y += 16;
					if (!mode.equals("SOLID")) {
						addRenderableWidget(slider(x, y, cw, tr("packmixer.crystal_glow.color_speed"), s.crystalColorSpeed, 0, 100, v -> s.crystalColorSpeed = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
					}
					// what the palette below changes
					List<String> parts = mode.equals("BLEND") ? List.of("core", "second", "bloom", "glass") : mode.equals("RAINBOW") ? List.of("bloom", "glass") : List.of("core", "bloom", "glass");
					if (!parts.contains(glowPart)) glowPart = parts.get(0);
					int sw = (cw - 2 * (parts.size() - 1)) / parts.size();
					for (int i = 0; i < parts.size(); i++) addRenderableWidget(glowTarget(x + i * (sw + 2), y, sw, 14, parts.get(i), mode, s));
					y += 18;
					y = colorPicker(x, y, cw, () -> glowColor(s, glowPart), c -> {
						switch (glowPart) {
							case "second" -> s.crystalGlowColor2 = c;
							case "bloom" -> s.crystalBloomColor = c;
							case "glass" -> s.crystalGlassColor = c;
							default -> s.crystalGlowColor = c;
						}
					}, null);
				}
			}
			case "pop_chams" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.pop_chams.seconds"), s.popChamsSeconds, 1, 8,
						v -> s.popChamsSeconds = (int) Math.round(v), v -> Math.round(v) + " s")); y += 18;
				y = colorPicker(x, y, cw, () -> s.popChamsColor, c -> s.popChamsColor = c, null);
			}
			case "low_particles" -> {
				addRenderableWidget(slider(x, y, cw, tr("packmixer.low_particles.totem"), s.lowTotemParticles, 0, 100, v -> s.lowTotemParticles = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.low_particles.wind"), s.lowWindParticles, 0, 100, v -> s.lowWindParticles = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.low_particles.crit"), s.lowCritParticles, 0, 100, v -> s.lowCritParticles = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
				addRenderableWidget(slider(x, y, cw, tr("packmixer.low_particles.potion"), s.lowPotionParticles, 0, 100, v -> s.lowPotionParticles = (int) Math.round(v), v -> Math.round(v) + "%")); y += 18;
			}
			case "hit_crosshair" -> {
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.hit_crosshair.players", () -> s.hitCrosshairPlayers, v -> s.hitCrosshairPlayers = v)); y += 18;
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
				// 9 rows: a bit closer together when the window is small, so nothing runs into Back / Reset
				int pitch = Math.max(15, Math.min(18, (y1 - 24 - y) / 9));
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.resourcepacks", () -> s.includeResourcePacksFolder,
						v -> s.includeResourcePacksFolder = v)); y += pitch;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.chat", () -> s.chatMessageOnApply, v -> s.chatMessageOnApply = v)); y += pitch;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.snow", () -> s.menuSnow, v -> s.menuSnow = v)); y += pitch;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.crystal_silent", () -> s.crystalSilent, v -> s.crystalSilent = v)); y += pitch;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.autoupdate", () -> s.autoUpdate, v -> s.autoUpdate = v)); y += pitch;
				// your version and what the updater is doing; click = look for an update now
				updateBtn = addRenderableWidget(Ui.glass(Updater.statusText(), b -> Updater.checkNow())
						.tooltip(Ui.Tip.create(Component.translatable("packmixer.update.tooltip"))).bounds(x, y, cw, 14).build()); y += pitch;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.share_cosmetics", () -> s.shareCosmetics, v -> s.shareCosmetics = v)); y += pitch;
				addRenderableWidget(simpleToggle(x, y, cw, "packmixer.settings.show_cosmetics", () -> s.showOthersCosmetics, v -> s.showOthersCosmetics = v)); y += pitch;
				addRenderableWidget(Ui.glass(Component.translatable("packmixer.builtin.regenerate"), b -> {
					b.active = false;
					s.builtinPacksVersion = 0;
					BuiltinPacks.generateIfNeeded(written -> { b.active = true; saved(); PackBuilder.rebuildAndApply(); }, true);
				}).bounds(x, y, cw, 14).build()); y += pitch;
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
		if (hasPreview) preview = leftFree;
		if (selected.equals("hit_effects") && !fx(PackMixerConfig.settings()).rainbow && leftFree[3] > 110) {
			// colour palette above the preview, like a paint program: pick colour 1 or 2, then click a colour
			PackMixerConfig.HitFx fx = fx(PackMixerConfig.settings());
			int px = leftFree[0], py = leftFree[1], pw = leftFree[2];
			int sw = Math.max(6, Math.min(12, (pw - 4) / PALETTE[0].length));
			int bh = 14, half = (pw - 4) / 2;
			addRenderableWidget(colorTarget(px, py, half, bh, 1, fx));
			addRenderableWidget(colorTarget(px + half + 4, py, half, bh, 2, fx));
			int gy = py + bh + 4;
			int gx = px + (pw - sw * PALETTE[0].length) / 2;
			for (int r = 0; r < PALETTE.length; r++)
				for (int c = 0; c < PALETTE[r].length; c++) {
					int col = PALETTE[r][c];
					addRenderableWidget(new Ui.FlatButton(gx + c * sw, gy + r * sw, sw, sw, Component.literal("#" + String.format("%06X", col)), () -> {
						if (colorSlot == 2) fx.color2 = col;
						else fx.color = col;
						saved();
						rebuildWidgets();
					}) {
						@Override
						protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
							int cur = colorSlot == 2 ? HitEffects.second(fx) : fx.color & 0xFFFFFF;
							g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF000000 | col);
							if (cur == col) Ice.frame(g, getX() - 1, getY() - 1, getX() + getWidth() + 1, getY() + getHeight() + 1, 0xFFFFFFFF, 1);
							else if (isHoveredOrFocused()) g.outline(getX(), getY(), getWidth(), getHeight(), 0xC0FFFFFF);
						}
					});
				}
			int used = bh + 4 + sw * PALETTE.length + 6;
			preview = new int[]{leftFree[0], leftFree[1] + used, leftFree[2], leftFree[3] - used};
		}
	}

	// ------------------------------------------------------------------ start page: one card per mod

	private final List<Object[]> cards = new ArrayList<>(); // {Entry, x, y, w, h}

	private void initGrid() {
		cards.clear();
		// tabs (Items, PvP, Display, Menu, Sounds) as icy buttons under the title
		int tabY = y0 + 40;
		int tabW = (x1 - x0 - 24 - 4 * (TABS.length - 1)) / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			String t = TABS[i];
			addRenderableWidget(new Ui.TextButton(x0 + 12 + i * (tabW + 4), tabY, tabW, 14, Component.literal(tr("packmixer.tab." + t)),
					t.equals(tab), Ui.TEXT, () -> switchTab(t)));
		}
		// cards
		List<Entry> list = entries();
		int n = list.size();
		int gx0 = x0 + 12, gx1 = x1 - 12, gy0 = tabY + 20, gy1 = y1 - 28;
		int cols = n <= 6 ? 3 : 4;
		int rows = (n + cols - 1) / cols;
		int gap = 6;
		int cwid = (gx1 - gx0 - gap * (cols - 1)) / cols;
		int chei = Math.min(78, (gy1 - gy0 - gap * (rows - 1)) / Math.max(1, rows));
		int used = rows * chei + gap * (rows - 1);
		int top = gy0 + Math.max(0, (gy1 - gy0 - used) / 2);
		for (int i = 0; i < n; i++) {
			Entry e = list.get(i);
			int r = i / cols, c = i % cols;
			int inRow = Math.min(cols, n - r * cols);
			int rowX = gx0 + (gx1 - gx0 - (inRow * cwid + (inRow - 1) * gap)) / 2; // last row centred
			int cx = rowX + c * (cwid + gap), cy = top + r * (chei + gap);
			cards.add(new Object[]{e, cx, cy, cwid, chei});
			addRenderableWidget(new Ui.FlatButton(cx, cy, cwid, chei, title(e), () -> {
				selected = e.id;
				lastSelected = e.id;
				grid = false;
				rebuildWidgets();
			}) {
				@Override
				protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				}
			});
		}
		// bottom: Texture Styles | Profiles | Design
		int bw = (x1 - x0 - 24 - 12) / 3, by = y1 - 22;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.mods.textures"), b -> closeAll()).bounds(x0 + 12, by, bw, 15).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.feature.profiles"), b -> openEntry("profiles")).bounds(x0 + 18 + bw, by, bw, 15).build());
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.mods.design"), b -> openEntry("background")).bounds(x0 + 24 + 2 * bw, by, bw, 15).build());
		// close
		addRenderableWidget(new Ui.TextButton(x1 - 22, y0 + 6, 14, 14, Component.literal("✕"), false, Ui.TEXT, this::closeAll));
		// play the trailer of this version again
		addRenderableWidget(new Ui.TextButton(x1 - 40, y0 + 6, 14, 14, Component.literal("▶"), false, Ui.TEXT,
				() -> TRAILER.accept(this)));
	}

	private void openEntry(String id) {
		for (Entry e : settingsEntries)
			if (e.id.equals(id)) {
				tab = e.section;
				lastTab = tab;
			}
		selected = id;
		lastSelected = id;
		grid = false;
		rebuildWidgets();
	}

	private void renderGrid(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// title: big "Testo" in the brand colours + "Mods", credits under it
		String a = "Testo", b = " Mods";
		float sc = 2f;
		int tw = (int) ((UiKit.w(a) + UiKit.w(b)) * sc);
		g.pose().pushMatrix();
		g.pose().translate((x0 + x1) / 2f - tw / 2f, y0 + 9);
		g.pose().scale(sc, sc);
		Ui.gradientText(g, a, 0, 0);
		UiKit.str(g, b, UiKit.w(a), 0, 0xFFFFFFFF, true);
		g.pose().popMatrix();
		String credit = tr("packmixer.mods.credits");
		int cwd = UiKit.w(credit);
		UiKit.str(g, credit, (x0 + x1) / 2 - cwd / 2, y0 + 28, 0xFFE8EEF8, true);
		// cards
		Object[] hoveredCard = null;
		for (Object[] c : cards) {
			int cx = (int) c[1], cy = (int) c[2], w = (int) c[3], h = (int) c[4];
			if (mouseX >= cx && mouseX < cx + w && mouseY >= cy && mouseY < cy + h) hoveredCard = c;
		}
		for (Object[] c : cards) if (c != hoveredCard) gridCard(g, c, mouseX, mouseY);
		if (hoveredCard != null) gridCard(g, hoveredCard, mouseX, mouseY); // on top while it is zoomed
	}

	/** One card of the Mods grid; on hover it zooms in a little (smoothly, around its middle). */
	private void gridCard(GuiGraphicsExtractor g, Object[] c, int mouseX, int mouseY) {
		{
			Entry e = (Entry) c[0];
			int cx = (int) c[1], cy = (int) c[2], w = (int) c[3], h = (int) c[4];
			boolean hover = mouseX >= cx && mouseX < cx + w && mouseY >= cy && mouseY < cy + h;
			float hv = Ui.anim("card" + e.id, hover, 9f);
			float sc = 1f + 0.07f * hv;
			g.pose().pushMatrix();
			g.pose().translate(cx + w / 2f, cy + h / 2f);
			g.pose().scale(sc, sc);
			g.pose().translate(-(cx + w / 2f), -(cy + h / 2f));
			Ice.card(g, cx, cy, cx + w, cy + h, hv, e.id.hashCode());
			int icon = Math.max(12, Math.min(32, h - 30));
			float lift = hv * 2;
			g.pose().pushMatrix();
			g.pose().translate(0, -lift);
			Ui.item(g, e.icon, cx + w / 2 - icon / 2, cy + 6 + (h - 30 - icon) / 2 + 4, icon);
			g.pose().popMatrix();
			String t = title(e).getString();
			String d = e.id.startsWith("sound.") ? (e.value != null ? e.value.get() : "") : tr("packmixer.feature." + e.id + ".short");
			if (d.startsWith("packmixer.")) d = e.value != null ? e.value.get() : "";
			t = fit(t, w - 6);
			d = fit(d, w - 6);
			UiKit.str(g, t, cx + w / 2 - UiKit.w(t) / 2, cy + h - 21, 0xFFFFFFFF, true);
			boolean off = isOff(e);
			if (off) d = fit(tr("packmixer.disabled"), w - 6); // switched off: say so instead of the description
			UiKit.str(g, d, cx + w / 2 - UiKit.w(d) / 2, cy + h - 11, off ? 0xFFFF6B6B : 0xFFC9D4E6, true);
			if (e.toggle != null) Ice.toggle(g, cx + w - 17, cy + 6, e.toggle.getAsBoolean(), "card" + e.id);
			g.pose().popMatrix();
		}
	}

	/** Autotest: middle of a card in the Mods grid (GUI coordinates), or null. */
	int[] testCardCenter(int i) {
		if (i >= cards.size()) return null;
		Object[] c = cards.get(i);
		return new int[]{(int) c[1] + (int) c[3] / 2, (int) c[2] + (int) c[4] / 2};
	}

	/** True when the mod is switched off (its switch, or all three effects). */
	private boolean isOff(Entry e) {
		if (e.toggle != null) return !e.toggle.getAsBoolean();
		if (e.id.equals("hit_effects")) {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			return !s.killFx.enabled && !s.maceFx.enabled && !s.totemFx.enabled;
		}
		return false;
	}

	private String fit(String t, int w) {
		if (UiKit.w(t) <= w) return t;
		return this.font.plainSubstrByWidth(t, w - UiKit.w("...")).trim() + "...";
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
				int tw = UiKit.w(label) + 4 + Ui.smallWidth(String.valueOf(count)) + 4;
				int tx = getX() + (getWidth() - tw) / 2;
				UiKit.str(g, label, tx, getY() + 3, Ui.mix(Ui.DIM, Ui.TEXT, Math.max(sel, hv)), false);
				int bx = tx + UiKit.w(label) + 4;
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
			case "live_sky" -> { s.liveSky = true; s.liveSkyQuality = 60; s.skyWeather = true; SkyboxRenderer.markDirty(); SkyWeather.markDirty(); }
			case "weather" -> s.clearWeather = false;
			case "particles" -> {
				o.particles().set(net.minecraft.server.level.ParticleStatus.ALL);
				s.particleSize = 1.0;
			}
			case "low_fire" -> { s.lowFire = false; s.fireOffset = 0.3; }
			case "low_shield" -> { s.lowShield = false; s.shieldOffset = 0.25; }
			case "cobweb" -> { s.cobwebOutline = false; s.cobwebWidth = 2; s.cobwebColor = 0xFFFFFF; s.cobwebShowWeb = true; PackBuilder.rebuildAndApply(); }
			case "durability" -> {
				s.durabilityActive = true; s.durabilityLimitType = "PERCENTAGE"; s.durabilityMinPercent = 10; s.durabilityMinDurability = 30;
				s.durabilityIgnoreUnenchanted = false; s.durabilityWhitelist = false; s.durabilityIgnoredItems = new ArrayList<>();
			}
			case "ancient_debris" -> { s.ancientDebris = false; PackBuilder.rebuildAndApply(); }
			case "dropped_loot" -> { s.lootMode = "VANILLA"; s.lootScale = 1.0; s.lootItems = new ArrayList<>(); s.lootBigItems = new ArrayList<>(); s.lootBigScale = 1.8; }
			case "no_hotbar_drop" -> s.noHotbarDrop = false;
			case "drop_protection" -> {
				s.dropProtection = true; s.dropMode = "CONFIRM"; s.dropProtectValuable = true; s.dropProtectEnchanted = true; s.dropInventory = true;
				s.dropProtectedItems = new ArrayList<>();
				s.dropLockIcon = true;
			}
			case "totem_pop" -> s.totemPopScale = 1.0;
			case "invsee" -> {
				s.invseeOverlay = true;
				s.invseeOwn = false;
				s.invseeScale = 1.0;
				s.invseeX = s.invseeY = -1;
				s.invseeItems = new PackMixerConfig.Settings().invseeItems;
			}
			case "hit_effects" -> {
				PackMixerConfig.Settings d = new PackMixerConfig.Settings();
				switch (fxPage) {
					case "mace" -> s.maceFx = d.maceFx;
					case "totem" -> s.totemFx = d.totemFx;
					default -> { s.killFx = d.killFx; s.killFxPlayers = d.killFxPlayers; s.killFxMobs = d.killFxMobs; }
				}
			}
			case "crystal_fx" -> { s.crystalFx = false; PackBuilder.rebuildAndApply(); }
			case "hit_crosshair" -> { s.hitCrosshair = false; s.hitCrosshairPlayers = false; }
			case "low_particles" -> {
				PackMixerConfig.Settings d = new PackMixerConfig.Settings();
				s.lowParticles = false;
				s.lowTotemParticles = d.lowTotemParticles;
				s.lowWindParticles = d.lowWindParticles;
				s.lowCritParticles = d.lowCritParticles;
				s.lowPotionParticles = d.lowPotionParticles;
			}
			case "no_explosions" -> s.noExplosions = false;
			case "pop_chams" -> { s.popChams = false; s.popChamsColor = 0xB026FF; s.popChamsSeconds = 3; }
			case "crystal_glow" -> {
				PackMixerConfig.Settings d = new PackMixerConfig.Settings();
				s.crystalGlow = false;
				s.crystalGlowMode = d.crystalGlowMode;
				s.crystalGlowColor = d.crystalGlowColor;
				s.crystalGlowColor2 = d.crystalGlowColor2;
				s.crystalBloomColor = d.crystalBloomColor;
				s.crystalGlassColor = d.crystalGlassColor;
				s.crystalColorSpeed = d.crystalColorSpeed;
				s.crystalGlowStrength = d.crystalGlowStrength;
				s.crystalBloomStrength = d.crystalBloomStrength;
				s.crystalGlowSpread = d.crystalGlowSpread;
				s.crystalPulse = d.crystalPulse;
				s.crystalPulseSpeed = d.crystalPulseSpeed;
				s.crystalCoreSize = d.crystalCoreSize;
				s.crystalGlassOpacity = d.crystalGlassOpacity;
				s.crystalGlint = d.crystalGlint;
			}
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

	/** Which colour the palette changes (1 = main, 2 = second). */
	private static int colorSlot = 1;
	private static final int[][] PALETTE = palette();

	private static int[][] palette() {
		int n = 12;
		int[][] p = new int[4][n];
		for (int i = 0; i < n; i++) {
			float h = i / (float) n;
			p[0][i] = HitEffects.fromHsv(h, 0.85f, 1f);
			p[1][i] = HitEffects.fromHsv(h, 0.45f, 1f);
			p[2][i] = HitEffects.fromHsv(h, 0.9f, 0.6f);
			int g = 255 - i * 255 / (n - 1);
			p[3][i] = g << 16 | g << 8 | g;
		}
		p[0][9] = 0xB48CFF; // the purple from the reference
		return p;
	}

	private static String glowPage = "colors", glowPart = "core";

	/** Autotest: which of the two Crystal Glow pages opens. */
	static void testGlow(String page) {
		glowPage = page;
	}

	private static int glowColor(PackMixerConfig.Settings s, String part) {
		return switch (part) {
			case "second" -> s.crystalGlowColor2;
			case "bloom" -> s.crystalBloomColor < 0 ? s.crystalGlowColor : s.crystalBloomColor;
			case "glass" -> s.crystalGlassColor < 0 ? 0xFFFFFF : s.crystalGlassColor;
			default -> s.crystalGlowColor;
		} & 0xFFFFFF;
	}

	/** Core / second colour / light / glass: chooses what the palette changes; a second click on light or glass goes back to automatic. */
	private Ui.FlatButton glowTarget(int x, int y, int w, int h, String part, String mode, PackMixerConfig.Settings s) {
		String name = tr("packmixer.crystal_glow.part." + (part.equals("core") && mode.equals("BLEND") ? "first" : part));
		return new Ui.FlatButton(x, y, w, h, Component.literal(name), () -> {
			if (glowPart.equals(part) && part.equals("bloom")) s.crystalBloomColor = -1;
			if (glowPart.equals(part) && part.equals("glass")) s.crystalGlassColor = -1;
			glowPart = part;
			saved();
			rebuildWidgets();
		}) {
			@Override
			protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				boolean on = glowPart.equals(part), auto = part.equals("bloom") && s.crystalBloomColor < 0 || part.equals("glass") && s.crystalGlassColor < 0;
				Ice.pill(g, getX(), getY(), getX() + getWidth(), getY() + getHeight(), on ? 1f : isHoveredOrFocused() ? 0.5f : 0f, true, name.length() * 13);
				int left = 5;
				if (!auto) {
					UiKit.round(g, getX() + 4, getY() + 3, 8, getHeight() - 6, 2, 0xFF000000 | glowColor(s, part));
					left = 15;
				}
				String t = name + (auto ? " · " + tr("packmixer.fx.auto") : "");
				if (Ui.smallWidth(t) > getWidth() - left - 2) t = name;
				Ui.small(g, t, getX() + left, getY() + (getHeight() - 6) / 2, on ? 0xFFFFFFFF : 0xFFC9D4E6);
			}
		};
	}

	/**
	 * Any colour you like: a field for the code (#RRGGBB) with the colour next to it, the palette to click on, and sliders
	 * for hue, saturation and brightness. An extra switch can stand beside the code.
	 */
	private int colorPicker(int x, int y, int w, java.util.function.IntSupplier get, java.util.function.IntConsumer set, Ui.GlassButton extra) {
		int half = (w - 4) / 2, boxW = (extra != null ? half : w) - 18;
		boolean[] own = {false}; // the field is being filled by us, not typed into
		var code = new UiKit.Box(this.font, x + 18, y, boxW, 14, Component.translatable("packmixer.color.code"));
		code.setMaxLength(7);
		code.setValue("#" + String.format("%06X", get.getAsInt() & 0xFFFFFF));
		code.setResponder(text -> {
			String hex = text.startsWith("#") ? text.substring(1) : text;
			if (own[0] || !hex.matches("[0-9a-fA-F]{6}")) return;
			set.accept(Integer.parseInt(hex, 16));
			saved();
		});
		addRenderableWidget(code);
		addRenderableOnly((g, mx, my, d) -> UiKit.round(g, code.getX() - 18, code.getY(), 14, 14, 3, 0xFF000000 | get.getAsInt())); // the page may move its widgets
		if (extra != null) {
			extra.setX(x + half + 4);
			extra.setY(y);
			extra.setWidth(half);
			addRenderableWidget(extra);
		}
		int py = y + 18, cell = w / 12, cellH = Math.min(cell, 9), px = x + (w - cell * 12) / 2;
		for (int r = 0; r < PALETTE.length; r++)
			for (int c = 0; c < 12; c++) {
				int col = PALETTE[r][c];
				addRenderableWidget(new Ui.FlatButton(px + c * cell, py + r * cellH, cell, cellH, Component.literal("#" + String.format("%06X", col)), () -> {
					set.accept(col);
					saved();
					rebuildWidgets();
				}) {
					@Override
					protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
						g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF000000 | col);
						if ((get.getAsInt() & 0xFFFFFF) == col) Ice.frame(g, getX() - 1, getY() - 1, getX() + getWidth() + 1, getY() + getHeight() + 1, 0xFFFFFFFF, 1);
						else if (isHoveredOrFocused()) g.outline(getX(), getY(), getWidth(), getHeight(), 0xC0FFFFFF);
					}
				});
			}
		int sy = py + PALETTE.length * cellH + 5;
		float[] hsv = HitEffects.toHsv(get.getAsInt());
		Runnable mix = () -> {
			set.accept(HitEffects.fromHsv(hsv[0], hsv[1], hsv[2]) & 0xFFFFFF);
			own[0] = true;
			code.setValue("#" + String.format("%06X", get.getAsInt() & 0xFFFFFF));
			own[0] = false;
		};
		addRenderableWidget(slider(x, sy, w, tr("packmixer.fx.hue"), hsv[0], 0, 1, v -> { hsv[0] = (float) v; mix.run(); }, v -> Math.round(v * 360) + "°"));
		addRenderableWidget(slider(x, sy + 18, half, tr("packmixer.fx.saturation"), hsv[1], 0, 1, v -> { hsv[1] = (float) v; mix.run(); }, v -> Math.round(v * 100) + "%"));
		addRenderableWidget(slider(x + half + 4, sy + 18, half, tr("packmixer.fx.brightness"), hsv[2], 0, 1, v -> { hsv[2] = (float) v; mix.run(); }, v -> Math.round(v * 100) + "%"));
		return sy + 36;
	}

	/** "Colour 1 #B48CFF" / "Colour 2 auto" button: chooses what the palette changes; on colour 2 a second click goes back to auto. */
	private Ui.FlatButton colorTarget(int x, int y, int w, int h, int slot, PackMixerConfig.HitFx fx) {
		return new Ui.FlatButton(x, y, w, h, Component.literal("colour " + slot), () -> {
			if (slot == 2 && colorSlot == 2 && fx.color2 >= 0) {
				fx.color2 = -1;
				saved();
			}
			colorSlot = slot;
			rebuildWidgets();
		}) {
			@Override
			protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				boolean on = colorSlot == slot;
				Ice.pill(g, getX(), getY(), getX() + getWidth(), getY() + getHeight(), on ? 1f : isHoveredOrFocused() ? 0.5f : 0f, true, slot * 13);
				int col = slot == 2 ? HitEffects.second(fx) : fx.color & 0xFFFFFF;
				g.fill(getX() + 3, getY() + 3, getX() + 11, getY() + getHeight() - 3, 0xFF000000 | col);
				String t = Component.translatable("packmixer.fx.color" + slot).getString()
						+ (slot == 2 && fx.color2 < 0 ? " · " + Component.translatable("packmixer.fx.auto").getString() : " #" + String.format("%06X", col));
				if (Ui.smallWidth(t) > getWidth() - 17) t = Component.translatable("packmixer.fx.color" + slot).getString()
						+ (slot == 2 && fx.color2 < 0 ? " · " + Component.translatable("packmixer.fx.auto").getString() : "");
				Ui.small(g, t, getX() + 14, getY() + (getHeight() - 6) / 2, on ? 0xFFFFFFFF : 0xFFC9D4E6);
			}
		};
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
	/** Opens the item picker; the button shows how many items are chosen. */
	private Ui.GlassButton pickerButton(int x, int y, int w, String headingKey, List<String> current, Consumer<List<String>> set) {
		return Ui.glass(Component.translatable("packmixer.picker.open", current.size()), b -> this.minecraft.gui.setScreen(
				new ItemPickerScreen(this, Component.translatable(headingKey), current, list -> {
					set.accept(list);
					saved();
				}))).bounds(x, y, w, 14).build();
	}

	private net.minecraft.client.gui.components.EditBox itemList(int x, int y, int w, List<String> current, Consumer<List<String>> set, String hint) {
		var box = new UiKit.Box(this.font, x, y, w, 14, Component.empty());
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
			case "invsee" -> InvSee.preview(g, px, py, pw, ph);
			case "dropped_loot" -> SettingsPreviews.loot(g, px, py, pw, ph, s.lootMode, (float) s.lootScale, t);
			case "totem_pop" -> SettingsPreviews.totem(g, px, py, pw, ph, (float) s.totemPopScale, t);
			case "low_shield" -> SettingsPreviews.shield(g, px, py, pw, ph, s.lowShield ? (float) s.shieldOffset : 0f, t);
			case "hit_crosshair" -> SettingsPreviews.crosshair(g, px, py, pw, ph, s.hitCrosshair, t);
			case "low_particles" -> SettingsPreviews.lowParticles(g, px, py, pw, ph, s, t);
			case "no_explosions" -> SettingsPreviews.explosion(g, px, py, pw, ph, s.noExplosions, t);
			case "pop_chams" -> SettingsPreviews.popChams(g, px, py, pw, ph, s.popChams, s.popChamsColor, s.popChamsSeconds, t);
			case "cobweb" -> SettingsPreviews.cobweb(g, px, py, pw, ph, s.cobwebOutline ? s.cobwebWidth : 0, s.cobwebColor, s.cobwebShowWeb, t);
			case "crystal_glow" -> SettingsPreviews.crystalGlow(g, px, py, pw, ph, s.crystalGlow, s.crystalGlowColor, s.crystalGlowStrength, s.crystalGlassOpacity, s.crystalGlint, t);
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
		Ui.GlassButton b = Ui.glass(onOff(Component.translatable(key), get.getAsBoolean()), btn -> {
			set.accept(!get.getAsBoolean());
			saved();
			rebuildWidgets();
		}).bounds(x, y, w, 14).build();
		b.switchState = get;
		b.plainLabel = Component.translatable(key);
		return b;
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
				if (Ice.on) { // like the reference: name left, value right, thin line with a white knob under it
					String msg = getMessage().getString();
					int colon = msg.lastIndexOf(": ");
					String name = colon > 0 ? msg.substring(0, colon) : msg, val = colon > 0 ? msg.substring(colon + 2) : "";
					UiKit.str(g, name, x + 2, y, 0xFFF4F8FF, true);
					UiKit.str(g, val, x + w - 2 - UiKit.w(val), y, 0xFFF4F8FF, true);
					int ty = y + h - 3, kx = x + 2 + (int) ((w - 8) * this.value);
					UiKit.round(g, x + 2, ty - 1, w - 4, 3, 1, 0xFF343444);
					if (kx > x + 3) UiKit.round(g, x + 2, ty - 1, kx - x - 2, 3, 1, UiKit.accent());
					UiKit.glow(g, kx + 2, ty, 20, 20, UiKit.alpha(UiKit.accent(), 0.5f + 0.4f * hv));
					UiKit.round(g, kx - 1, ty - 4, 8, 8, 4, 0xFFFFFFFF);
					return;
				}
				g.fill(x, y, x + w, y + h, 0x30000000);
				int fill = (int) (w * this.value);
				g.fillGradient(x, y, x + fill, y + h, Ui.mix(0xC0E6E4F0, 0xE0F4F3FA, hv), Ui.mix(0xA0C4C1D6, 0xC0D2D0E0, hv));
				g.fill(x, y, x + fill, y + 1, 0x50FFFFFF);
				Ui.glow(g, x + fill - 1, y - 1, 3, h + 2, 0xFFFFFF, 0.6f + 0.4f * hv);
				g.fill(x + fill - 1, y - 1, x + fill + 2, y + h + 1, 0xFFFFFFFF);
				g.outline(x, y, w, h, Ui.mix(0x40FFFFFF, 0x90FFFFFF, hv));
				int tw = UiKit.w(getMessage());
				int tx = x + fill + 6;
				if (fill + 6 + tw > w - 4) tx = fill - 6 - tw >= 4 ? x + fill - 6 - tw : x + (w - tw) / 2;
				UiKit.str(g, getMessage(), tx, y + 3, Ui.TEXT, true);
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
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		return shell.clickShell(this, event.x(), event.y()) || super.mouseClicked(event, doubleClick);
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
		shell.drawShell(g, mouseX, mouseY);
		Ice.on = true;
		try {
			if (grid) {
				renderGrid(g, mouseX, mouseY, delta);
				super.extractRenderState(g, mouseX, mouseY, delta);
				return;
			}
			Entry e = entries().stream().filter(en -> en.id.equals(selected)).findFirst().orElse(entries().get(0));
			// header: its item, name and one line about it, like the cards of the Mods page
			UiKit.glow(g, x0 + 26, y0 + 22, 44, 44, UiKit.alpha(UiKit.accent(), 0.5f));
			Ui.item(g, e.icon, x0 + 15, y0 + 11, 22);
			String name = title(e).getString();
			UiKit.text(g, UiKit.F.L, name, x0 + 44, y0 + 16, UiKit.TEXT);
			if (isOff(e)) UiKit.text(g, UiKit.F.B, tr("packmixer.disabled"), x0 + 50 + UiKit.width(UiKit.F.L, name), y0 + 16.5f, UiKit.RED);
			String desc = e.id.startsWith("sound.") ? tr("packmixer.sound.desc") : tr("packmixer.feature." + e.id + ".desc");
			Ui.smallWrapped(g, desc, x0 + 44, y0 + 25, x1 - 14 - x0 - 44, 2, UiKit.MUTED);
			if (System.currentTimeMillis() - savedAt < 2500) {
				String t = "✓ " + tr("packmixer.saved");
				Ui.small(g, t, (x0 + x1) / 2 - Ui.smallWidth(t) / 2, y1 - 21, UiKit.GREEN);
			}
			if (preview != null) {
				Ice.card(g, preview[0] - 2, preview[1] - 2, preview[0] + preview[2] + 2, preview[1] + preview[3] + 2, 0, 5);
				drawPreview(g, e.id, preview[0], preview[1] + 12, preview[2], preview[3] - 12);
				UiKit.str(g, tr("packmixer.preview_label"), preview[0] + 4, preview[1] + 2, 0xFFFFFFFF, true);
			}
			if (durabilityItemsY >= 0) Ui.small(g, tr(itemsLabel), preview != null ? x0 + 16 : (x0 + x1) / 2 - Math.min(x1 - x0 - 28, 340) / 2 + 2, durabilityItemsY + 2, 0xFFC9D4E6);
			super.extractRenderState(g, mouseX, mouseY, delta);
			Ui.drawTips(g, this, mouseX, mouseY);
		} finally {
			Ice.on = false;
		}
	}

	@Override
	public void onClose() {
		if (!grid && !openDetail && !(direct && !tab.equals("sounds"))) { // Esc on a mod's page: back to the cards
			grid = true;
			listening = null;
			rebuildWidgets();
			return;
		}
		closeAll();
	}

	/** Leaves the Mods menu (saves first). */
	private void closeAll() {
		PackMixerConfig.saveSettings();
		this.minecraft.options.save();
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Cobweb outline: colours to pick from, and when it was last changed (the texture is rebuilt shortly after). */
	private static final int[] COBWEB_COLORS = {0xFFFFFF, 0xFF3A3A, 0xFFD23A, 0x4CFF6A, 0x3AE8FF, 0x3A7BFF, 0xB45CFF, 0xFF6FD8, 0x111111};
	private static final String[] COBWEB_NAMES = {"white", "red", "yellow", "green", "cyan", "blue", "purple", "pink", "black"};
	private long cobwebDirty;
	/** The update line on the Testo Styles page (its text follows the updater). */
	private Ui.GlassButton updateBtn;

	private static String cobwebColorName(int c) {
		for (int k = 0; k < COBWEB_COLORS.length; k++) if (COBWEB_COLORS[k] == c) return COBWEB_NAMES[k];
		return "white";
	}

	@Override
	public void tick() {
		super.tick();
		if (updateBtn != null && !updateBtn.getMessage().getString().equals(Updater.statusText().getString()))
			updateBtn.setMessage(Updater.statusText());
		// rebuild the cobweb texture once the slider has been left alone for a moment (not on every pixel of the drag)
		if (cobwebDirty != 0 && System.currentTimeMillis() - cobwebDirty > 600) {
			cobwebDirty = 0;
			PackMixerConfig.saveSettings();
			if (PackMixerConfig.settings().cobwebOutline) PackBuilder.rebuildAndApply();
		}
	}

	@Override
	public void removed() {
		super.removed();
		GuiFit.restore();
		if (cobwebDirty != 0) {
			cobwebDirty = 0;
			PackMixerConfig.saveSettings();
			if (PackMixerConfig.settings().cobwebOutline) PackBuilder.rebuildAndApply();
		}
	}
}
