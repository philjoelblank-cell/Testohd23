package de.testo.mods;

import de.testo.mods.UiKit.Anim;
import de.testo.mods.UiKit.F;
import de.testo.mods.phone.FaceTimeService;
import de.testo.mods.phone.mc.McGfx;
import de.testo.mods.phone.mc.PhoneClient;
import de.testo.mods.phone.ui.Apps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/** The main menu of the mod: sidebar on the left, the chosen page on the right. */
public class HubScreen extends Screen implements Backdrop.Still {
	enum Page {
		HOME("home"), TEXTURES("textures"), COSMETICS("cosmetics"), MODS("mods"), PHONE("phone"), FRIENDS("friends"), SETTINGS("settings");

		final String icon;

		Page(String icon) {
			this.icon = icon;
		}

		String title() {
			return UiKit.t("page." + icon);
		}
	}

	private enum Sort {STANDARD, NAME, RARITY, FAVORITES}

	/** Stays while you play: where you were. */
	static Page page = PackMixerClient.MODS_ONLY ? Page.MODS : Page.HOME;
	private static Cosmetics.Slot slotFilter;
	private static boolean outfitsOpen, emotesOpen;
	private static String modTab = "";
	private static Cosmetics.Rarity rarityFilter;
	private static boolean onlyFavorites;
	private static Sort sort = Sort.STANDARD;
	private static final Component TITLE = Component.literal("Testo Mods");

	private final Screen parent;
	private final Anim open = new Anim(220), pageIn = new Anim(180), navY = new Anim(200);
	private final Map<String, Anim> hovers = new HashMap<>();
	private final List<Node> nodes = new ArrayList<>(), popup = new ArrayList<>();
	int x0, y0, x1, y1, cx0, cy0, cx1, cy1;
	private boolean compact, opened;
	private int px0, py0, px1, py1; // preview panel (px1 <= px0: none)
	private int popX, popY, popW, popH;
	private int sx0, sy0, sx1, sy1, contentH;
	private float scroll, scrollTo;
	private boolean dragScroll, dragDoll;
	private Slider dragSlider;
	private float yaw = -20, yawTo = -20, zoom = 1, zoomTo = 1;
	private int ticks;
	private final Field search = new Field("search", 28), petName = new Field("petname", 16), outfitName = new Field("outfit", 20);
	private Field typing;
	private int renaming = -1, confirmDelete = -1;
	private Node focused;
	private String hoverPet = "";
	private int hoverEmote = -1;
	private float look; // the sky moves a little against the mouse
	private String friendsState = "";

	public HubScreen(Screen parent) {
		super(TITLE);
		this.parent = parent;
	}

	static HubScreen at(Page p) {
		page = p;
		slotFilter = null;
		outfitsOpen = emotesOpen = false;
		return new HubScreen(null);
	}

	/** A page on top of another screen; closing leads back to it. */
	static HubScreen open(Screen parent, Page p) {
		at(p);
		return new HubScreen(parent);
	}

	/** The cosmetics page with one kind chosen (null = all). */
	static HubScreen cosmetics(Cosmetics.Slot s) {
		HubScreen h = at(Page.COSMETICS);
		slotFilter = s;
		return h;
	}

	private static boolean pets() {
		return page == Page.COSMETICS && slotFilter == Cosmetics.Slot.PET && !outfitsOpen && !emotesOpen;
	}

	// ------------------------------------------------------------------ the frame for other screens
	private Page shellOf;

	/** The window with the sidebar around another screen (textures, a mod's page); its room is cx0..cx1, cy0..cy1. */
	void embed(Page p) {
		Page real = page;
		shellOf = page = p;
		init(this.minecraft.getWindow().getGuiScaledWidth(), this.minecraft.getWindow().getGuiScaledHeight());
		navY.jump(navTarget());
		page = real;
	}

	void drawShell(GuiGraphics g, int mouseX, int mouseY) {
		Page real = page;
		page = shellOf;
		UiKit.frame();
		window(g);
		Node hot = hot(mouseX, mouseY);
		for (Node n : nodes) one(g, n, hot, mouseX, mouseY);
		page = real;
	}

	/** A click on the sidebar: the other screen closes (and saves) as always, then the page opens. */
	boolean clickShell(Screen from, double mx, double my) {
		if (!(hot(mx, my) instanceof Nav n)) return false;
		click();
		if (n.target == shellOf && shellOf == Page.TEXTURES) return true;
		from.onClose();
		HubScreen h = this.minecraft.screen instanceof HubScreen now ? now : at(page);
		if (this.minecraft.screen != h) this.minecraft.setScreen(h);
		h.go(n.target);
		return true;
	}

	private static PackMixerConfig.Settings cfg() {
		return PackMixerConfig.settings();
	}

	// ================================================================== building blocks
	private abstract class Node {
		final int x, y, w, h;
		final Anim hover;
		boolean scrolls;
		Runnable click, right;
		String tip;

		Node(String key, int x, int y, int w, int h) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.hover = hovers.computeIfAbsent(key, k -> new Anim(180));
		}

		boolean has(double mx, double my) {
			if (scrolls) {
				if (mx < sx0 || mx >= sx1 || my < sy0 || my >= sy1) return false;
				my += scroll;
			}
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}

		void press(double mx, double my) {
			if (click != null) click.run();
		}

		abstract void draw(GuiGraphics g, float hv, int mx, int my);
	}

	/** Button with an icon and / or a label. Style 0 quiet, 1 accent, 2 selected chip, 3 danger. */
	private final class Btn extends Node {
		final String icon, label;
		final int style;

		Btn(String key, int x, int y, int w, int h, String icon, String label, int style, Runnable click) {
			super(key, x, y, w, h);
			this.icon = icon;
			this.style = style;
			this.click = click;
			this.label = label == null ? null : UiKit.fit(F.B, label, w - (icon == null ? 6 : 20));
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			int bg = style == 1 ? Ui.mix(UiKit.accent(), UiKit.accent2(), hv * 0.5f) : style == 2 ? Ui.mix(UiKit.CARD, UiKit.accent(), 0.32f + 0.12f * hv)
					: Ui.mix(0xB8262633, 0xF03A3A52, hv);
			if (style == 1) UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.45f + 0.35f * hv));
			UiKit.round(g, x, y, w, h, 6, bg);
			if (style == 1) UiKit.plate(g, x, y, w, h, 6, UiKit.SIDE, UiKit.alpha(UiKit.accent2(), 0.55f));
			if (style == 2) UiKit.ring(g, x, y, w, h, 6, UiKit.alpha(UiKit.accent2(), 0.75f));
			else UiKit.plate(g, x, y, w, h, 6, UiKit.RIM, 0x34FFFFFF);
			int c = style == 1 ? UiKit.onAccent() : style == 3 ? Ui.mix(UiKit.MUTED, UiKit.RED, 0.35f + 0.65f * hv) : style == 2 ? UiKit.TEXT : Ui.mix(UiKit.MUTED, UiKit.TEXT, hv);
			if (label == null) {
				UiKit.icon(g, icon, x + w / 2, y + h / 2, 10, c);
				return;
			}
			int tw = UiKit.width(F.B, label), all = tw + (icon == null ? 0 : 13), tx = x + (w - all) / 2;
			if (icon != null) {
				UiKit.icon(g, icon, tx + 5, y + h / 2, 10, c);
				tx += 13;
			}
			UiKit.text(g, F.B, label, tx, y + h / 2f, c);
		}
	}

	private int btnW(String icon, String label) {
		return UiKit.width(F.B, label) + (icon == null ? 14 : 27);
	}

	private final class Nav extends Node {
		final Page target;
		final String label;

		Nav(Page p, int x, int y, int w, int h) {
			super("nav" + p, x, y, w, h);
			target = p;
			label = compact ? "" : UiKit.fit(F.B, p.title(), w - 28);
			click = () -> go(p);
			if (compact) tip = p.title();
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			boolean on = page == target;
			if (!on && hv > 0) UiKit.plate(g, x, y, w, h, 6, UiKit.SIDE, UiKit.alpha(0x60FFFFFF, hv * 0.6f));
			int c = on ? 0xFFFFFFFF : Ui.mix(0xFFAEAEC2, UiKit.TEXT, hv);
			int ix = compact ? x + w / 2 : x + 13;
			UiKit.icon(g, target.icon, ix, y + h / 2, 11, c);
			if (!compact) UiKit.text(g, F.B, label, x + 24, y + h / 2f, c);
			if (target == Page.PHONE && unread() > 0) {
				int bx = compact ? x + w - 6 : x + w - 9;
				UiKit.round(g, bx - 2, y + h / 2 - 2, 5, 5, 2, UiKit.accent2());
			}
		}
	}

	private final class Field extends Node {
		final String id;
		final int max;
		String value = "", hint = "", icon;
		int caret;
		Consumer<String> changed = v -> { };
		Runnable enter;
		int fx, fy, fw, fh;

		Field(String id, int max) {
			super("field" + id, 0, 0, 0, 0);
			this.id = id;
			this.max = max;
		}

		Field place(int x, int y, int w, int h, String hint, String icon) {
			fx = x;
			fy = y;
			fw = w;
			fh = h;
			this.hint = hint;
			this.icon = icon;
			return this;
		}

		void set(String v) {
			value = v;
			caret = v.length();
		}

		private void insert(String s) {
			StringBuilder b = new StringBuilder();
			s.codePoints().filter(c -> c >= 32 && c != 127 && c != 167).forEach(b::appendCodePoint);
			String add = b.substring(0, Math.min(b.length(), Math.max(0, max - value.length())));
			if (add.isEmpty()) return;
			value = value.substring(0, caret) + add + value.substring(caret);
			caret += add.length();
			changed.accept(value);
		}

		@Override
		boolean has(double mx, double my) {
			if (scrolls) {
				if (mx < sx0 || mx >= sx1 || my < sy0 || my >= sy1) return false;
				my += scroll;
			}
			return mx >= fx && mx < fx + fw && my >= fy && my < fy + fh;
		}

		@Override
		void press(double mx, double my) {
			if (!value.isEmpty() && mx >= fx + fw - 13) {
				set("");
				changed.accept("");
			}
			typing = this;
			caret = value.length();
			double at = mx - fx - (icon == null ? 6 : 18);
			for (int i = 0; i <= value.length(); i++)
				if (UiKit.width(F.M, value.substring(0, i)) >= at - 2) {
					caret = i;
					break;
				}
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			boolean on = typing == this;
			UiKit.glass(g, fx, fy, fw, fh, 6, Ui.mix(0xB8262633, 0xF03A3A52, hv));
			if (on) UiKit.ring(g, fx, fy, fw, fh, 6, UiKit.accent2());
			int tx = fx + 6;
			if (icon != null) {
				UiKit.icon(g, icon, fx + 10, fy + fh / 2, 9, on ? UiKit.accent2() : UiKit.MUTED);
				tx = fx + 18;
			}
			float cy = fy + fh / 2f;
			int room = fx + fw - 14 - tx;
			if (value.isEmpty()) UiKit.text(g, F.M, hint, tx, cy, UiKit.MUTED);
			int off = Math.max(0, UiKit.width(F.M, value.substring(0, caret)) - room);
			g.enableScissor(tx - 1, fy, fx + fw - 13, fy + fh);
			UiKit.text(g, F.M, value, tx - off, cy, UiKit.TEXT);
			if (on && ((long) UiKit.now() / 500) % 2 == 0) {
				int c = tx - off + UiKit.width(F.M, value.substring(0, caret));
				g.fill(c, fy + fh / 2 - 5, c + 1, fy + fh / 2 + 5, UiKit.accent2());
			}
			g.disableScissor();
			if (!value.isEmpty()) UiKit.icon(g, "close", fx + fw - 8, fy + fh / 2, 8, UiKit.MUTED);
		}
	}

	private final class Toggle extends Node {
		final String label, sub;
		final BooleanSupplier on;
		final Anim knob;
		final boolean bare;

		Toggle(String key, int x, int y, int w, int h, String label, String sub, boolean bare, BooleanSupplier on, Consumer<Boolean> set) {
			super(key, x, y, w, h);
			this.label = UiKit.fit(F.B, label, w - 38);
			this.sub = sub == null ? null : UiKit.fit(F.S, sub, w - 44);
			this.on = on;
			this.bare = bare;
			knob = hovers.computeIfAbsent(key + "#", k -> new Anim(150));
			knob.set(on.getAsBoolean() ? 1 : 0);
			click = () -> {
				set.accept(!on.getAsBoolean());
				PackMixerConfig.saveSettings();
			};
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			knob.set(on.getAsBoolean() ? 1 : 0);
			float k = knob.get();
			if (!bare) UiKit.glass(g, x, y, w, h, 8, Ui.mix(0xC81B1B28, 0xF02C2C40, hv));
			int in = bare ? 0 : 9;
			UiKit.text(g, F.B, label, x + in, sub == null ? y + h / 2f : y + h / 2f - 5, UiKit.TEXT);
			if (sub != null) UiKit.text(g, F.S, sub, x + in, y + h / 2f + 6, UiKit.MUTED);
			int sw = 20, sh = 11, tx = x + w - in - sw, ty = y + (h - sh) / 2;
			switchAt(g, tx, ty, k);
		}
	}

	private static void switchAt(GuiGraphics g, int tx, int ty, float k) {
		int sw = 20, sh = 11;
		if (k > 0) UiKit.halo(g, tx, ty, sw, sh, UiKit.alpha(UiKit.accent(), 0.5f * k));
		UiKit.round(g, tx, ty, sw, sh, 5, Ui.mix(0xFF3A3A4C, UiKit.accent(), k));
		g.pose().pushMatrix();
		g.pose().translate(UiKit.snap(k * (sw - sh)), 0);
		UiKit.round(g, tx + 2, ty + 2, sh - 4, sh - 4, 3, Ui.mix(0xFFC4C4D0, UiKit.onAccent(), k));
		g.pose().popMatrix();
	}

	private final class Slider extends Node {
		final String label;
		final double min, max, step;
		final DoubleSupplier get;
		final DoubleConsumer set;
		final java.util.function.DoubleFunction<String> show;
		final boolean hue;

		Slider(String key, int x, int y, int w, int h, String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set,
				java.util.function.DoubleFunction<String> show, boolean hue) {
			super(key, x, y, w, h);
			this.label = label;
			this.min = min;
			this.max = max;
			this.step = step;
			this.get = get;
			this.set = set;
			this.show = show;
			this.hue = hue;
		}

		void drag(double mx) {
			double t = Math.max(0, Math.min(1, (mx - x - 12) / (w - 24.0)));
			set.accept(min + Math.round(t * (max - min) / step) * step);
		}

		@Override
		void press(double mx, double my) {
			dragSlider = this;
			drag(mx);
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			UiKit.glass(g, x, y, w, h, 8, Ui.mix(0xC81B1B28, 0xF02C2C40, hv));
			UiKit.text(g, F.B, label, x + 9, y + 10, UiKit.TEXT);
			String v = show.apply(get.getAsDouble());
			UiKit.text(g, F.M, v, x + w - 9 - UiKit.width(F.M, v), y + 10, UiKit.accent2());
			int tx = x + 12, tw = w - 24, ty = y + h - 10;
			int kx = tx + (int) Math.round(Math.max(0, Math.min(1, (get.getAsDouble() - min) / (max - min))) * tw);
			if (hue) {
				for (int i = 0; i < tw; i++) g.fill(tx + i, ty - 1, tx + i + 1, ty + 2, 0xFF000000 | java.awt.Color.HSBtoRGB(i / (float) tw, 0.67f, 1f));
			} else {
				UiKit.round(g, tx, ty - 1, tw, 3, 1, 0xFF343444);
				if (kx > tx + 1) UiKit.round(g, tx, ty - 1, kx - tx, 3, 1, UiKit.accent());
				UiKit.glow(g, kx, ty, 22, 22, UiKit.alpha(UiKit.accent(), 0.6f));
			}
			UiKit.round(g, kx - 4, ty - 4, 9, 9, 4, 0xFFFFFFFF);
			UiKit.round(g, kx - 2, ty - 2, 5, 5, 2, UiKit.accent());
		}
	}

	/** A cosmetic: picture, name, rarity, star and the "worn" mark. */
	private final class Card extends Node {
		final Cosmetics.Slot slot;
		final String id, name, rarityName;
		final F nameFont;
		final Cosmetics.Rarity rarity;
		final ItemStack stack;

		Card(Cosmetics.Slot slot, String id, int x, int y, int w, int h) {
			super("card" + id, x, y, w, h);
			this.slot = slot;
			this.id = id;
			String full = nameOf(id);
			nameFont = UiKit.width(F.B, full) <= w - 8 ? F.B : F.S; // long names get smaller instead of being cut
			name = UiKit.fit(nameFont, full, w - 6);
			rarity = Cosmetics.rarity(id);
			rarityName = I18n.get("packmixer.rarity." + rarity.name().toLowerCase(Locale.ROOT));
			stack = Cosmetics.cardStack(id);
			right = () -> star(id);
		}

		@Override
		void press(double mx, double my) {
			if (mx >= x + w - 17 && my + (scrolls ? scroll : 0) < y + 17) {
				star(id);
				return;
			}
			slot.set(worn() ? "" : id);
			if (slot == Cosmetics.Slot.PET) rebuild();
		}

		boolean worn() {
			return id.equals(slot.get());
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			boolean worn = worn();
			int rc = rarity == Cosmetics.Rarity.COMMON ? 0xFF7C7C92 : rarity.color;
			float in = enter(y);
			g.pose().pushMatrix();
			g.pose().translate(0, UiKit.snap((1 - in) * 14));
			if (worn) UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.85f));
			else if (hv > 0) UiKit.halo(g, x, y, w, h, UiKit.alpha(rc, 0.32f * hv));
			UiKit.round(g, x, y, w, h, 8, 0xE0161620);
			UiKit.plate(g, x, y, w, h, 8, UiKit.UP, UiKit.alpha(rc, 0.38f + 0.14f * hv));
			int size = h - 30, cx = x + w / 2, cy = y + 4 + size / 2;
			UiKit.glow(g, cx, cy, w, size * 5 / 4, UiKit.alpha(rc, 0.26f + 0.24f * hv));
			if (rarity == Cosmetics.Rarity.LEGENDARY) UiKit.dust(g, x + 4, y + 6, w - 8, h - 14, 7, 0xFFFFE2A0);
			if (slot == Cosmetics.Slot.EFFECT) effectPicture(g, id, x + 2, y + 3 - Math.round(scrolls ? scroll : 0) + Math.round((1 - in) * 14), w - 4, h - 26, hv > 0.4f);
			g.pose().pushMatrix();
			float s = 1 + 0.06f * hv;
			g.pose().translate(cx, cy);
			g.pose().scale(s, s);
			if (slot != Cosmetics.Slot.EFFECT) Ui.cosmetic(g, stack, id, -size / 2, -size / 2, size);
			g.pose().popMatrix();
			UiKit.center(g, nameFont, name, cx, y + h - 18, UiKit.TEXT);
			UiKit.center(g, F.T, rarityName, cx, y + h - 8, Ui.mix(rc, 0xFFFFFFFF, 0.25f));
			boolean fav = cfg().cosmeticFavorites.contains(id);
			if (fav || hv > 0.02f) UiKit.icon(g, fav ? "starfull" : "star", x + w - 9, y + 9, 9, UiKit.alpha(fav ? 0xFFFFC94A : UiKit.TEXT, fav ? 1 : hv));
			if (worn) {
				UiKit.ring(g, x, y, w, h, 8, UiKit.accent2());
				UiKit.round(g, x + 4, y + 4, 11, 11, 5, UiKit.accent());
				UiKit.icon(g, "check", x + 9, y + 9, 8, UiKit.onAccent());
			} else if (hv > 0) UiKit.ring(g, x, y, w, h, 8, UiKit.alpha(rc, hv));
			UiKit.plate(g, x, y, w, h, 8, UiKit.RIM, 0x3CFFFFFF);
			g.pose().popMatrix();
		}
	}

	// ------------------------------------------------------------------ real effects and emotes on the cards
	private static final class Fx {
		final List<FxParticle> parts = new ArrayList<>();
		int tick, seen;
		boolean fast;
	}

	private final Map<String, Fx> effects = new HashMap<>();
	private static final float CARD_TILT = (float) Math.toRadians(-12), CARD_YAW = -20;

	/** The effect itself, exactly as in the world, around a small figure of you. Screen coordinates. */
	private void effectPicture(GuiGraphics g, String id, int x, int y, int w, int h, boolean hover) {
		if (this.minecraft.player == null || y + h < sy0 || y > sy1) return;
		Fx fx = effects.get(id);
		if (fx == null) {
			effects.put(id, fx = new Fx());
			for (int i = 0; i < 30; i++) CosmeticEffects.previewEffect(this.minecraft, ++fx.tick, 180 + CARD_YAW, id, fx.parts); // already running when it appears
		}
		fx.seen = ticks;
		fx.fast = hover;
		float partial = UiKit.still() && !hover ? 0 : this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int size = Math.max(8, Math.round(Math.min(h / 2.65f, w / 2.9f)));
		float cx = x + w / 2f, cy = y + h / 2f + size * 0.02f;
		g.pose().pushMatrix();
		g.pose().identity();
		g.enableScissor(x, y, x + w, y + h);
		CosmeticsScreen.drawPreviewFx(g, fx.parts, true, cx, cy, size, CARD_TILT, partial);
		miniFigure(g, x, y, w, h, size, 0.02f, 0, id, partial, hover);
		CosmeticsScreen.drawPreviewFx(g, fx.parts, false, cx, cy, size, CARD_TILT, partial);
		g.disableScissor();
		g.pose().popMatrix();
	}

	/** One figure on a card: its last picture and until when it is good enough. */
	private static final class Mini {
		net.minecraft.client.renderer.entity.state.EntityRenderState state;
		double until;
	}

	private final Map<String, Mini> minis = new HashMap<>();

	/**
	 * You, small and without your cosmetics: with one effect or doing one emote. The figure under the mouse moves with
	 * every frame, the others up to 60 (emotes) or 30 (just standing) times a second, so many of them do not cost fps.
	 */
	private void miniFigure(GuiGraphics g, int x, int y, int w, int h, int size, float down, int stateId, String effect, float partial, boolean hover) {
		var tilt = new org.joml.Quaternionf().rotateX(CARD_TILT);
		var rot = new org.joml.Quaternionf().rotateZ((float) Math.PI).mul(tilt);
		var at = new org.joml.Vector3f(0, 1.8f / 2 + 0.0625f + down, 0);
		String key = effect + stateId;
		Mini m = minis.get(key);
		if (hover || m == null || UiKit.now() >= m.until) {
			boolean first = m == null;
			if (first) minis.put(key, m = new Mini());
			m.state = miniState(stateId, effect, partial);
			double every = stateId != 0 && !UiKit.still() ? 1000 / 60.0 : 1000 / 30.0;
			m.until = UiKit.now() + (first ? every * (1 + (minis.size() * 0.618) % 1) : every); // not all in the same frame
			if (!hover) StillFigures.keep(m.state);
		}
		g.submitEntityRenderState(m.state, size, at, rot, tilt, x, y, x + w, y + h);
	}

	private net.minecraft.client.renderer.entity.state.EntityRenderState miniState(int stateId, String effect, float partial) {
		var player = this.minecraft.player;
		var state = this.minecraft.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, partial);
		state.lightCoords = 15728880;
		state.shadowPieces.clear();
		state.outlineColor = 0;
		state.nameTag = null;
		if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState ls) {
			ls.bodyRot = 180 + CARD_YAW;
			ls.yRot = ls.xRot = 0;
			ls.boundingBoxWidth /= ls.scale;
			ls.boundingBoxHeight /= ls.scale;
			ls.scale = 1;
		}
		if (state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState a) {
			a.rightHandItemState.clear();
			a.leftHandItemState.clear();
			a.showCape = false;
			if (stateId != 0) {
				a.id = stateId;
				Emotes.fixCape(a, null);
			}
		}
		Cosmetics.markCard(state, effect);
		return state;
	}

	/** Big tile with icon, title and one line (Home, links). */
	private final class Tile extends Node {
		final String icon, title;
		final List<String> sub;

		Tile(String key, int x, int y, int w, int h, String icon, String title, String sub, Runnable click) {
			super(key, x, y, w, h);
			this.icon = icon;
			this.title = UiKit.fit(F.B, title, w - 46);
			this.sub = UiKit.wrap(F.S, sub, w - 46);
			this.click = click;
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			if (hv > 0) UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.28f * hv));
			UiKit.round(g, x, y, w, h, 9, 0xCC161620);
			UiKit.plate(g, x, y, w, h, 9, UiKit.SIDE, UiKit.alpha(UiKit.accent(), 0.20f + 0.28f * hv));
			UiKit.plate(g, x, y, w, h, 9, UiKit.RIM, 0x3CFFFFFF);
			if (hv > 0) UiKit.ring(g, x, y, w, h, 9, UiKit.alpha(UiKit.accent2(), hv * 0.8f));
			int b = 20, by = y + h / 2 - b / 2;
			UiKit.round(g, x + 8, by, b, b, 6, UiKit.accent());
			UiKit.plate(g, x + 8, by, b, b, 6, UiKit.UP, UiKit.alpha(UiKit.accent2(), 0.7f));
			UiKit.icon(g, icon, x + 8 + b / 2, y + h / 2, 11, UiKit.onAccent());
			int lines = Math.min(2, sub.size());
			float ty = y + h / 2f - lines * 4.5f;
			UiKit.text(g, F.B, title, x + 35, ty, UiKit.TEXT);
			for (int i = 0; i < lines; i++) UiKit.text(g, F.S, sub.get(i), x + 35, ty + 10 + i * 8.5f, UiKit.MUTED);
		}
	}

	/** Something that is only drawn. */
	private interface Paint {
		void draw(GuiGraphics g, int mx, int my);
	}

	private final class Deco extends Node {
		final Paint paint;

		Deco(int x, int y, int w, int h, Paint p) {
			super("deco", x, y, w, h);
			paint = p;
		}

		@Override
		boolean has(double mx, double my) {
			return false;
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			paint.draw(g, mx, my);
		}
	}

	private <T extends Node> T add(T n) {
		nodes.add(n);
		return n;
	}

	private <T extends Node> T addScroll(T n) {
		n.scrolls = true;
		nodes.add(n);
		contentH = Math.max(contentH, (n instanceof Field f ? f.fy + f.fh : n.y + n.h) - sy0);
		return n;
	}

	private void deco(int x, int y, F f, String s, int color) {
		add(new Deco(x, y, 0, 0, (g, mx, my) -> UiKit.text(g, f, s, x, y, color)));
	}

	private void scrollArea(int ax0, int ay0, int ax1, int ay1) {
		sx0 = ax0;
		sy0 = ay0;
		sx1 = ax1;
		sy1 = ay1;
		contentH = 0;
	}

	// ================================================================== layout
	@Override
	protected void init() {
		Ui.preloadCosmetics();
		GuiFit.fit(this);
		UiKit.frame();
		int w = Math.min(this.width - 12, Math.max(414, Math.min(760, (int) (this.width * 0.9))));
		int h = Math.min(this.height - 12, Math.max(236, Math.min(450, (int) (this.height * 0.9))));
		x0 = (this.width - w) / 2;
		x1 = x0 + w;
		y0 = (this.height - h) / 2;
		y1 = y0 + h;
		compact = w < 500;
		cx0 = x0 + (compact ? 36 : 112);
		cx1 = x1 - 5;
		cy0 = y0 + 5;
		cy1 = y1 - 5;
		search.changed = v -> {
			scroll = scrollTo = 0;
			rebuild();
		};
		petName.changed = v -> {
			String pet = Cosmetics.Slot.PET.get();
			if (pet.isEmpty()) return;
			Pets.setName(pet, v);
			CosmeticSync.publishSoon();
		};
		petName.enter = () -> typing = null;
		outfitName.enter = this::finishRename;
		popup.clear();
		rebuild();
		if (!opened) {
			opened = true;
			open.restart();
			pageIn.restart();
			shownAt = UiKit.now();
			navY.jump(navTarget());
		}
	}

	private int navPitch() {
		return Math.min(26, (y1 - y0 - 34 - 34) / (PackMixerClient.MODS_ONLY ? 1 : Page.values().length));
	}

	private int navTarget() {
		return y0 + 40 + (PackMixerClient.MODS_ONLY ? 0 : page.ordinal()) * navPitch();
	}

	private void go(Page p) {
		if (PackMixerClient.MODS_ONLY && p != Page.MODS) return;
		if (p == Page.TEXTURES) {
			this.minecraft.setScreen(new PackMixerScreen(this));
			return;
		}
		if (p == Page.PHONE) {
			if (PhoneClient.get() != null) PhoneClient.get().open();
			return;
		}
		if (p == page) return;
		page = p;
		slotFilter = null;
		outfitsOpen = emotesOpen = false;
		typing = null;
		renaming = confirmDelete = -1;
		scroll = scrollTo = 0;
		search.set("");
		pageIn.restart();
		shownAt = UiKit.now();
		navY.set(navTarget());
		rebuild();
	}

	private void rebuild() {
		nodes.clear();
		focused = null;
		px1 = px0 = 0;
		scrollArea(0, 0, 0, 0);
		int pitch = navPitch();
		if (PackMixerClient.MODS_ONLY) page = Page.MODS; // Testo Mods: only the mods
		for (Page p : Page.values()) {
			if (PackMixerClient.MODS_ONLY && p != Page.MODS) continue;
			add(new Nav(p, x0 + 6, y0 + 40 + (PackMixerClient.MODS_ONLY ? 0 : p.ordinal()) * pitch, cx0 - x0 - 12, Math.min(22, pitch - 2)));
		}
		if (shellOf != null) return;
		add(new Btn("close", cx1 - 24, cy0 + 8, 16, 16, "close", null, 0, this::onClose)).tip = UiKit.t("close");
		switch (page) {
			case HOME -> home();
			case MODS -> mods();
			case FRIENDS -> friends();
			case SETTINGS -> settings();
			default -> cosmetics();
		}
		scrollTo = Math.max(0, Math.min(scrollTo, maxScroll()));
	}

	private int maxScroll() {
		return Math.max(0, contentH + 6 - (sy1 - sy0));
	}

	// ------------------------------------------------------------------ home
	private void home() {
		int L = cx0 + 16, W = cx1 - cx0, R = cx0 + W * 57 / 100;
		px1 = cx1 + 2;
		px0 = px1 - W * 54 / 100;
		py0 = cy0 + 2;
		py1 = cy1 - 6;
		String user = this.minecraft.getUser().getName();
		F big = UiKit.width(F.H, user) <= R - L ? F.H : F.X;
		String hello = UiKit.t("home.hello"), name = UiKit.fit(big, user, R - L), line = UiKit.t("home.version", ChangelogScreen.modVersion());
		add(new Deco(L, cy0, 0, 0, (g, mx, my) -> {
			UiKit.text(g, F.T, hello, L + 1, cy0 + 19, UiKit.accent2());
			UiKit.text(g, big, name, L, cy0 + 40, UiKit.TEXT);
			UiKit.text(g, F.M, line, L + 1, cy0 + 63, 0xFFB9B9CC);
		}));
		add(new Btn("news", cx1 - 44, cy0 + 8, 16, 16, "star", null, 0, () -> this.minecraft.setScreen(new ChangelogScreen(this, ChangelogScreen.modVersion())))).tip = UiKit.t("home.news");
		// what is on right now
		int worn = 0, all = 0;
		for (Cosmetics.Slot s : Cosmetics.Slot.values()) {
			if (!s.get().isEmpty()) worn++;
			all += s.items.size();
		}
		FaceTimeService svc = phoneService();
		int online = 0, friends = 0;
		if (svc != null) for (FaceTimeService.User u : svc.contacts()) {
			friends++;
			if (u.online && u.reachable()) online++;
		}
		String[][] stats = {{worn + " / " + Cosmetics.Slot.values().length, UiKit.t("home.worn")}, {String.valueOf(all), UiKit.t("home.all")},
				{online + " / " + friends, UiKit.t("home.online")}};
		int gap = 6, sw = (R - L - 2 * gap) / 3, y = cy0 + 74;
		for (int i = 0; i < 3; i++) {
			int x = L + i * (sw + gap), yy = y;
			String v = stats[i][0], t = UiKit.fit(F.S, stats[i][1], sw - 12);
			add(new Deco(x, y, sw, 30, (g, mx, my) -> {
				UiKit.glass(g, x, yy, sw, 30, 8, 0xEE161620);
				UiKit.text(g, F.L, v, x + 8, yy + 11, UiKit.TEXT);
				UiKit.text(g, F.S, t, x + 8, yy + 22, 0xFFB9B9CC);
			}));
		}
		y += 36;
		String b1 = UiKit.t("home.go"), b2 = Page.TEXTURES.title();
		int w1 = Math.min(btnW("cosmetics", b1) + 8, (R - L - gap) * 3 / 5), w2 = Math.min(btnW("textures", b2) + 6, R - L - gap - w1);
		add(new Btn("homeCos", L, y, w1, 20, "cosmetics", b1, 1, () -> go(Page.COSMETICS)));
		add(new Btn("homeTex", L + w1 + gap, y, w2, 20, "textures", b2, 0, () -> go(Page.TEXTURES)));
		y += 26;
		Object[][] tiles = {{"mods", Page.MODS}, {"phone", Page.PHONE}, {"friends", Page.FRIENDS}, {"run", null}};
		int tw = (R - L - gap) / 2, th = Math.min(46, (cy1 - 10 - y - gap) / 2);
		y = cy1 - 12 - 2 * th - gap;
		for (int i = 0; i < tiles.length; i++) {
			Page p = (Page) tiles[i][1];
			String k = p != null ? p.icon : "emotes";
			add(new Tile("home" + i, L + i % 2 * (tw + gap), y + i / 2 * (th + gap), tw, th, (String) tiles[i][0], UiKit.t("home." + k), UiKit.t("home." + k + ".sub"), p != null ? () -> go(p) : () -> {
				go(Page.COSMETICS);
				emotesOpen = true;
				rebuild();
			}));
		}
	}

	// ------------------------------------------------------------------ mods
	private void mods() {
		int L = cx0 + 14, R = cx1 - 14;
		int sw = Math.max(86, Math.min(130, (cx1 - cx0) / 4));
		List<PackMixerSettingsScreen.Mod> all = PackMixerSettingsScreen.mods();
		deco(L, cy0 + 16, F.L, page.title(), UiKit.TEXT);
		add(search.place(cx1 - 30 - sw, cy0 + 8, sw, 16, UiKit.t("search"), "search"));
		int x = L, y = cy0 + 32;
		for (String t : new String[]{"", "items", "pvp", "screen", "menu", "sounds"}) {
			String name = t.isEmpty() ? UiKit.t("all") : I18n.get("packmixer.tab." + t);
			int w = UiKit.width(F.B, name) + 16;
			add(new Btn("modtab" + t, x, y, w, 15, null, name, modTab.equals(t) ? 2 : 0, () -> {
				modTab = t;
				scroll = scrollTo = 0;
				rebuild();
			}));
			x += w + 3;
		}
		y += 21;
		scrollArea(L - 4, y - 3, R + 4, cy1 - 8);
		String q = search.value.toLowerCase(Locale.ROOT).strip();
		int gap = 6, cols = Math.max(2, (R - L + gap) / (150 + gap)), w = (R - L - gap * (cols - 1)) / cols, n = 0;
		if (modTab.equals("sounds")) {
			for (net.minecraft.sounds.SoundSource src : net.minecraft.sounds.SoundSource.values()) {
				String name = I18n.get("soundCategory." + src.getName());
				if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)) continue;
				var opt = this.minecraft.options.getSoundSourceOptionInstance(src);
				addScroll(new Slider("snd" + src.getName(), L + n % cols * (w + gap), y + n / cols * 38, w, 32, UiKit.fit(F.B, name, w - 50), 0, 1, 0.01, opt::get, v -> opt.set(v),
						v -> Math.round(v * 100) + " %", false));
				n++;
			}
			if (n == 0) info(L, R, "search", UiKit.t("empty.search"));
			return;
		}
		for (PackMixerSettingsScreen.Mod m : all) {
			if (!modTab.isEmpty() && !m.section().equals(modTab)) continue;
			if (!q.isEmpty() && !(m.title() + " " + m.text()).toLowerCase(Locale.ROOT).contains(q)) continue;
			addScroll(new ModCard(m, L + n % cols * (w + gap), y + n / cols * 46, w, 40));
			n++;
		}
		if (n == 0) info(L, R, "search", UiKit.t("empty.search"));
	}

	/** A feature of the mod: its item, name, short text and switch; a click opens its settings. */
	private final class ModCard extends Node {
		final PackMixerSettingsScreen.Mod mod;
		final String title, text;
		final F titleFont;
		final Anim knob;

		ModCard(PackMixerSettingsScreen.Mod m, int x, int y, int w, int h) {
			super("mod" + m.id(), x, y, w, h);
			mod = m;
			int room = w - 40 - (m.on() == null ? 14 : 30);
			titleFont = UiKit.width(F.B, m.title()) <= room ? F.B : F.T;
			title = UiKit.fit(titleFont, m.title(), room);
			text = UiKit.fit(F.S, m.text(), room);
			knob = hovers.computeIfAbsent("modk" + m.id(), k -> new Anim(150));
		}

		@Override
		void press(double mx, double my) {
			if (mod.on() != null && mx >= x + w - 32) {
				mod.set().accept(!mod.on().getAsBoolean());
				PackMixerConfig.saveSettings();
			} else minecraft.setScreen(PackMixerSettingsScreen.page(HubScreen.this, mod.id()));
		}

		@Override
		void draw(GuiGraphics g, float hv, int mx, int my) {
			boolean on = mod.on() == null || mod.on().getAsBoolean();
			knob.set(on ? 1 : 0);
			float k = knob.get();
			g.pose().pushMatrix();
			g.pose().translate(0, UiKit.snap((1 - enter(y)) * 14));
			if (hv > 0) UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.28f * hv));
			UiKit.round(g, x, y, w, h, 9, 0xD8161620);
			UiKit.plate(g, x, y, w, h, 9, UiKit.SIDE, UiKit.alpha(UiKit.accent(), (0.10f + 0.24f * k) + 0.14f * hv));
			if (hv > 0) UiKit.ring(g, x, y, w, h, 9, UiKit.alpha(UiKit.accent2(), 0.7f * hv));
			UiKit.plate(g, x, y, w, h, 9, UiKit.RIM, 0x3CFFFFFF);
			UiKit.glow(g, x + 20, y + 20, 38, 38, UiKit.alpha(UiKit.accent2(), 0.25f + 0.3f * hv));
			g.pose().pushMatrix();
			g.pose().translate(x + 20, y + 20);
			g.pose().scale(1 + 0.06f * hv, 1 + 0.06f * hv);
			Ui.item(g, mod.icon(), -11, -11, 22);
			g.pose().popMatrix();
			UiKit.text(g, titleFont, title, x + 38, y + 15, Ui.mix(0xFFB4B4C6, UiKit.TEXT, k));
			UiKit.text(g, F.S, text, x + 38, y + 26, UiKit.MUTED);
			if (mod.on() != null) switchAt(g, x + w - 28, y + 15, k);
			else UiKit.icon(g, "arrow", x + w - 13, y + 20, 10, Ui.mix(UiKit.MUTED, UiKit.TEXT, hv));
			g.pose().popMatrix();
		}
	}

	/** Cards come in one row after the other when a page opens. */
	private float enter(int y) {
		if (UiKit.still()) return 1;
		float t = (float) Math.max(0, Math.min(1, (UiKit.now() - shownAt - Math.max(0, y - sy0) * 0.9) / 260));
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	private double shownAt;

	// ------------------------------------------------------------------ cosmetics
	private int panelWidth() {
		return Math.max(112, Math.min(200, (cx1 - cx0) * 31 / 100));
	}

	/** Preview panel at the right edge, with its buttons. */
	private void panel(int pw, boolean tools) {
		px1 = cx1 - 10;
		px0 = px1 - pw;
		py0 = cy0 + 32;
		py1 = cy1 - 10;
		if (!tools) return;
		int y = py1 - 22, n = 0;
		boolean pets = pets();
		if (pets) {
			String[] icons = {"idle", "walk", "run", "jump", "pets"};
			int bw = (pw - 12 - 4 * 3) / 5;
			for (int i = 0; i < 5; i++) {
				int m = i;
				add(new Btn("move" + i, px0 + 6 + i * (bw + 3), y, bw, 16, icons[i], null, Pets.menuMove == i ? 2 : 0, () -> {
					Pets.menuMove = m;
					rebuild();
				})).tip = UiKit.t("pet.move" + i);
			}
			y -= 22;
			String pet = Cosmetics.Slot.PET.get();
			if (!pet.isEmpty()) {
				if (typing != petName) petName.set(Pets.name(pet));
				add(petName.place(px0 + 6, y, pw - 12, 18, UiKit.t("pet.name"), "edit"));
				y -= 18;
			}
			add(new Toggle("cosOn", px0 + 8, y + 2, pw - 16, 14, UiKit.t("visible"), null, true, () -> cfg().cosmeticsEnabled, v -> {
				cfg().cosmeticsEnabled = v;
				CosmeticSync.publishSoon();
			}));
		} else {
			int bw = (pw - 12 - 2 * 3) / 3;
			add(new Btn("rot", px0 + 6, y, bw, 16, "rotate", null, 0, () -> {
				yawTo = -20;
				zoomTo = 1;
			})).tip = UiKit.t("reset_view");
			add(new Btn("saveOutfit", px0 + 6 + bw + 3, y, bw, 16, "outfit", null, 0, this::saveOutfit)).tip = UiKit.t("outfit.save");
			add(new Btn("none", px0 + 6 + 2 * (bw + 3), y, bw, 16, "trash", null, 3, () -> {
				for (Cosmetics.Slot s : Cosmetics.Slot.values()) s.set("");
				rebuild();
			})).tip = UiKit.t("remove_all");
			y -= 20;
			add(new Toggle("cosOn", px0 + 8, y + 2, pw - 16, 14, UiKit.t("visible"), null, true, () -> cfg().cosmeticsEnabled, v -> {
				cfg().cosmeticsEnabled = v;
				CosmeticSync.publishSoon();
			}));
			if (slotFilter == Cosmetics.Slot.EFFECT) {
				y -= 17;
				add(new Toggle("fxFirst", px0 + 8, y + 2, pw - 16, 14, UiKit.t("first_person"), null, true, () -> cfg().effectsFirstPerson, v -> cfg().effectsFirstPerson = v));
			}
		}
		py1 = y - 2; // the figure's room; the box itself goes down to the edge
	}

	private void cosmetics() {
		int L = cx0 + 14, pw = panelWidth();
		panel(pw, true);
		int R = px0 - 10;
		deco(L, cy0 + 16, F.L, page.title(), UiKit.TEXT);
		int sw = Math.max(86, Math.min(130, (cx1 - cx0) / 4)), sx = cx1 - 30 - sw;
		if (!outfitsOpen && !emotesOpen) {
			add(search.place(sx, cy0 + 8, sw, 16, UiKit.t("search"), "search"));
			add(new Btn("sort", sx - 20, cy0 + 8, 16, 16, "sort", null, sort == Sort.STANDARD ? 0 : 2, () -> sortMenu(sx - 20))).tip = UiKit.t("sort");
			add(new Btn("filter", sx - 40, cy0 + 8, 16, 16, "filter", null, rarityFilter == null && !onlyFavorites ? 0 : 2, () -> filterMenu(sx - 40))).tip = UiKit.t("filter");
		}
		int gy = cy0 + 32;
		if (page == Page.COSMETICS) { // chips
			int x = L;
			List<Cosmetics.Slot> chips = new ArrayList<>();
			chips.add(null);
			chips.addAll(List.of(Cosmetics.Slot.values()));
			for (Cosmetics.Slot s : chips) {
				String name = s == null ? UiKit.t("all") : s == Cosmetics.Slot.BACK ? UiKit.t("wings") : I18n.get("packmixer.slot." + s.name().toLowerCase(Locale.ROOT));
				int w = UiKit.width(F.B, name) + 14;
				if (x + w > R) {
					x = L;
					gy += 18;
				}
				add(new Btn("chip" + s, x, gy, w, 15, null, name, !outfitsOpen && !emotesOpen && slotFilter == s ? 2 : 0, () -> {
					slotFilter = s;
					outfitsOpen = emotesOpen = false;
					shownAt = UiKit.now();
					scroll = scrollTo = 0;
					rebuild();
				}));
				x += w + 3;
			}
			for (int k = 0; k < 2; k++) {
				boolean emotes = k == 0;
				String name = UiKit.t(emotes ? "home.emotes" : "outfits");
				int w = UiKit.width(F.B, name) + 14;
				if (x + w > R) {
					x = L;
					gy += 18;
				}
				add(new Btn(emotes ? "chipEmotes" : "chipOutfits", x, gy, w, 15, null, name, (emotes ? emotesOpen : outfitsOpen) ? 2 : 0, () -> {
					outfitsOpen = !emotes;
					emotesOpen = emotes;
					typing = null;
					scroll = scrollTo = 0;
					shownAt = UiKit.now();
					rebuild();
				}));
				x += w + 3;
			}
			gy += 21;
		}
		scrollArea(L - 5, gy - 4, R + 5, cy1 - 8);
		if (emotesOpen) {
			emotes(L, R, gy);
			return;
		}
		if (outfitsOpen) {
			outfits(L, R, gy);
			return;
		}
		List<Object[]> items = new ArrayList<>();
		String q = search.value.toLowerCase(Locale.ROOT).strip();
		for (Cosmetics.Slot s : Cosmetics.Slot.values()) {
			if (slotFilter != null && slotFilter != s) continue;
			for (String id : s.items) {
				if (rarityFilter != null && Cosmetics.rarity(id) != rarityFilter) continue;
				if (onlyFavorites && !cfg().cosmeticFavorites.contains(id)) continue;
				if (!q.isEmpty() && !nameOf(id).toLowerCase(Locale.ROOT).contains(q)) continue;
				items.add(new Object[]{s, id});
			}
		}
		Comparator<Object[]> order = switch (sort) {
			case STANDARD -> null;
			case NAME -> Comparator.comparing(o -> nameOf((String) o[1]), java.text.Collator.getInstance());
			case RARITY -> Comparator.comparing(o -> -Cosmetics.rarity((String) o[1]).ordinal());
			case FAVORITES -> Comparator.comparing(o -> cfg().cosmeticFavorites.contains((String) o[1]) ? 0 : 1);
		};
		if (order != null) items.sort(order);
		if (items.isEmpty()) {
			String s = UiKit.t(onlyFavorites && q.isEmpty() ? "empty.favorites" : "empty.search");
			List<String> lines = UiKit.wrap(F.M, s, R - L - 10);
			int mid = (sy0 + sy1) / 2;
			add(new Deco(L, mid, 0, 0, (g, mx, my) -> {
				UiKit.icon(g, "search", (L + R) / 2, mid - 18, 18, UiKit.alpha(UiKit.MUTED, 0.6f));
				for (int i = 0; i < lines.size(); i++) UiKit.center(g, F.M, lines.get(i), (L + R) / 2f, mid + i * 11, UiKit.MUTED);
			}));
			return;
		}
		int gap = 6, cols = Math.max(2, (R - L + gap) / (82 + gap)), w = (R - L - gap * (cols - 1)) / cols, h = Math.min(88, w * 9 / 10 + 8);
		for (int i = 0; i < items.size(); i++)
			addScroll(new Card((Cosmetics.Slot) items.get(i)[0], (String) items.get(i)[1], L + i % cols * (w + gap), gy + i / cols * (h + gap), w, h));
	}

	/** Emotes: the figure shows the one under the mouse, a click plays it in the world. */
	private void emotes(int L, int R, int y) {
		int gap = 6, cols = Math.max(2, (R - L + gap) / (82 + gap)), w = (R - L - gap * (cols - 1)) / cols, h = Math.min(88, w * 9 / 10 + 8);
		for (int i = 0; i < Emotes.ALL.size(); i++) {
			Emotes.Emote e = Emotes.ALL.get(i);
			int index = i;
			String full = I18n.get("packmixer.emote." + e.id());
			F f = UiKit.width(F.B, full) <= w - 8 ? F.B : F.S;
			String name = UiKit.fit(f, full, w - 6);
			Node n = new Node("emote" + e.id(), L + i % cols * (w + gap), y + i / cols * (h + gap), w, h) {
				@Override
				void draw(GuiGraphics g, float hv, int mx, int my) {
					if (hv > 0.5f) hoverEmote = index;
					g.pose().pushMatrix();
					g.pose().translate(0, UiKit.snap((1 - enter(y)) * 14));
					if (hv > 0) UiKit.halo(g, x, y, w, h, UiKit.alpha(UiKit.accent(), 0.28f * hv));
					UiKit.round(g, x, y, w, h, 8, 0xE0161620);
					UiKit.plate(g, x, y, w, h, 8, UiKit.UP, UiKit.alpha(UiKit.accent(), 0.35f + 0.3f * hv));
					if (hv > 0) UiKit.ring(g, x, y, w, h, 8, UiKit.alpha(UiKit.accent2(), hv));
					UiKit.plate(g, x, y, w, h, 8, UiKit.RIM, 0x3CFFFFFF);
					UiKit.glow(g, x + w / 2, y + (h - 18) / 2, w, h, UiKit.alpha(UiKit.accent2(), 0.22f + 0.15f * hv));
					int ay = y + 3 - Math.round(scroll) + Math.round((1 - enter(y)) * 14), ah = h - 20;
					if (minecraft.player != null && ay + ah > sy0 && ay < sy1) {
						g.pose().pushMatrix();
						g.pose().identity();
						miniFigure(g, x + 2, ay, w - 4, ah, Math.round(ah / 2.35f), 0.02f, -(Emotes.PREVIEW + index), "", 0, hv > 0.4f);
						g.pose().popMatrix();
					}
					UiKit.center(g, f, name, x + w / 2f, y + h - 10, UiKit.TEXT);
					g.pose().popMatrix();
				}
			};
			n.click = () -> {
				minecraft.setScreen(null);
				Emotes.play(e.id());
			};
			addScroll(n);
		}
	}

	static String nameOf(String id) {
		return I18n.get("packmixer.hat." + id);
	}

	private void star(String id) {
		List<String> f = cfg().cosmeticFavorites;
		if (!f.remove(id)) f.add(id);
		PackMixerConfig.saveSettings();
		if (onlyFavorites || sort == Sort.FAVORITES) rebuild();
	}

	private void menu(int x, int y, String[] labels, boolean[] on, Runnable[] act) {
		popup.clear();
		int w = 0;
		for (String l : labels) w = Math.max(w, UiKit.width(F.B, l) + 34);
		popW = w + 8;
		popH = labels.length * 17 + 8;
		popX = Math.min(x, cx1 - popW - 4);
		popY = y;
		for (int i = 0; i < labels.length; i++) {
			int k = i, iw = w;
			Node n = new Node("menu" + i, popX + 4, popY + 4 + i * 17, w, 17) {
				@Override
				void draw(GuiGraphics g, float hv, int mx, int my) {
					if (hv > 0) UiKit.round(g, x, y, iw, h, 4, UiKit.alpha(UiKit.HOVER, hv));
					UiKit.text(g, F.B, labels[k], x + 7, y + h / 2f, on[k] ? UiKit.accent2() : Ui.mix(UiKit.MUTED, UiKit.TEXT, hv));
					if (on[k]) UiKit.icon(g, "check", x + iw - 10, y + h / 2, 9, UiKit.accent2());
				}
			};
			n.click = () -> {
				popup.clear();
				act[k].run();
				scroll = scrollTo = 0;
				rebuild();
			};
			popup.add(n);
		}
	}

	private void sortMenu(int x) {
		Sort[] v = Sort.values();
		String[] l = new String[v.length];
		boolean[] on = new boolean[v.length];
		Runnable[] a = new Runnable[v.length];
		for (int i = 0; i < v.length; i++) {
			Sort s = v[i];
			l[i] = UiKit.t("sort." + s.name().toLowerCase(Locale.ROOT));
			on[i] = sort == s;
			a[i] = () -> sort = s;
		}
		menu(x, cy0 + 27, l, on, a);
	}

	private void filterMenu(int x) {
		Cosmetics.Rarity[] v = Cosmetics.Rarity.values();
		int n = v.length + 2;
		String[] l = new String[n];
		boolean[] on = new boolean[n];
		Runnable[] a = new Runnable[n];
		l[0] = UiKit.t("filter.all");
		on[0] = rarityFilter == null && !onlyFavorites;
		a[0] = () -> {
			rarityFilter = null;
			onlyFavorites = false;
		};
		l[1] = UiKit.t("filter.favorites");
		on[1] = onlyFavorites;
		a[1] = () -> onlyFavorites = !onlyFavorites;
		for (int i = 0; i < v.length; i++) {
			Cosmetics.Rarity r = v[i];
			l[i + 2] = I18n.get("packmixer.rarity." + r.name().toLowerCase(Locale.ROOT));
			on[i + 2] = rarityFilter == r;
			a[i + 2] = () -> rarityFilter = rarityFilter == r ? null : r;
		}
		menu(x, cy0 + 27, l, on, a);
	}

	// ------------------------------------------------------------------ outfits
	private void saveOutfit() {
		PackMixerConfig.Outfit o = new PackMixerConfig.Outfit();
		for (Cosmetics.Slot s : Cosmetics.Slot.values()) if (!s.get().isEmpty()) o.parts.put(s.name(), s.get());
		if (o.parts.isEmpty()) {
			outfitsOpen = page == Page.COSMETICS;
			rebuild();
			return;
		}
		int n = cfg().outfits.size() + 1;
		o.name = UiKit.t("outfit.name", n);
		cfg().outfits.add(o);
		PackMixerConfig.saveSettings();
		outfitsOpen = true;
		emotesOpen = false;
		rebuild();
		scrollTo = maxScroll();
	}

	private void wear(PackMixerConfig.Outfit o) {
		for (Cosmetics.Slot s : Cosmetics.Slot.values()) s.set(Cosmetics.current(s, o.parts.getOrDefault(s.name(), "")));
	}

	private static boolean wears(PackMixerConfig.Outfit o) {
		for (Cosmetics.Slot s : Cosmetics.Slot.values()) if (!Cosmetics.current(s, o.parts.getOrDefault(s.name(), "")).equals(s.get())) return false;
		return true;
	}

	private void finishRename() {
		if (renaming >= 0 && renaming < cfg().outfits.size() && !outfitName.value.isBlank()) {
			cfg().outfits.get(renaming).name = outfitName.value.strip();
			PackMixerConfig.saveSettings();
		}
		renaming = -1;
		typing = null;
		rebuild();
	}

	private void outfits(int L, int R, int y) {
		List<PackMixerConfig.Outfit> all = cfg().outfits;
		int w = R - L;
		addScroll(new Tile("outfitNew", L, y, w, 34, "plus", UiKit.t("outfit.save"), UiKit.t(all.isEmpty() ? "outfit.none" : "outfit.save.sub"), this::saveOutfit));
		y += 40;
		for (int i = 0; i < all.size(); i++) {
			PackMixerConfig.Outfit o = all.get(i);
			int n = i, yy = y;
			boolean naming = renaming == i;
			List<Object[]> pics = new ArrayList<>();
			for (Cosmetics.Slot s : Cosmetics.Slot.values()) {
				String id = Cosmetics.current(s, o.parts.getOrDefault(s.name(), ""));
				if (!id.isEmpty()) pics.add(new Object[]{id, s == Cosmetics.Slot.EFFECT ? null : Cosmetics.cardStack(id)});
			}
			String name = naming ? "" : UiKit.fit(F.B, o.name, w - 70);
			Node card = new Node("outfit" + i, L, y, w, 52) {
				@Override
				void press(double mx, double my) {
					wear(o);
				}

				@Override
				void draw(GuiGraphics g, float hv, int mx, int my) {
					boolean on = wears(o);
					if (on) UiKit.halo(g, x, yy, w, h, UiKit.alpha(UiKit.accent(), 0.7f));
					UiKit.glass(g, x, yy, w, h, 8, Ui.mix(0xD8161620, 0xF0282838, on ? 0 : hv));
					UiKit.plate(g, x, yy, w, h, 8, UiKit.SIDE, UiKit.alpha(UiKit.accent(), on ? 0.45f : 0.15f));
					if (on) UiKit.ring(g, x, yy, w, h, 8, UiKit.accent2());
					UiKit.text(g, F.B, name, x + 9, yy + 11, UiKit.TEXT);
					int s = Math.min(26, (w - 18) / Math.max(1, pics.size()));
					for (int k = 0; k < pics.size(); k++) {
						int ix = x + 7 + k * s;
						String id = (String) pics.get(k)[0];
						if (pics.get(k)[1] == null) effectPicture(g, id, ix - 2, yy + 17 - Math.round(scroll), s + 3, 33, false);
						else Ui.cosmetic(g, (ItemStack) pics.get(k)[1], id, ix, yy + 21, s - 1);
					}
				}
			};
			// buttons first: they lie on the card and get the click
			addScroll(card);
			if (naming) addScroll(outfitName.place(L + 6, y + 4, w - 70, 15, UiKit.t("outfit.rename"), null));
			addScroll(new Btn("oren" + i, R - 38, y + 4, 15, 15, naming ? "check" : "edit", null, 0, () -> {
				if (naming) {
					finishRename();
					return;
				}
				renaming = n;
				confirmDelete = -1;
				outfitName.set(o.name);
				typing = outfitName;
				rebuild();
			})).tip = UiKit.t("outfit.rename");
			addScroll(new Btn("odel" + i, R - 20, y + 4, 15, 15, confirmDelete == i ? "check" : "trash", null, confirmDelete == i ? 1 : 3, () -> {
				if (confirmDelete != n) confirmDelete = n;
				else {
					all.remove(n);
					confirmDelete = renaming = -1;
					PackMixerConfig.saveSettings();
				}
				rebuild();
			})).tip = UiKit.t(confirmDelete == i ? "outfit.delete.sure" : "outfit.delete");
			y += 58;
		}
	}

	// ------------------------------------------------------------------ friends
	/** The phone, if this mod has one running (Testo Mods has none). */
	private static FaceTimeService phoneService() {
		PhoneClient p = PhoneClient.get();
		return p == null ? null : p.service();
	}

	private static int unread() {
		FaceTimeService s = phoneService();
		return s == null ? 0 : s.totalUnread();
	}

	private String friendsNow() {
		FaceTimeService s = phoneService();
		if (s == null) return "";
		StringBuilder b = new StringBuilder();
		for (FaceTimeService.User u : s.contacts()) b.append(u.username).append(u.online).append(u.reachable()).append(s.unread(u.id)).append(';');
		return b.toString();
	}

	private void phoneApp(java.util.function.Function<de.testo.mods.phone.ui.PhoneUI, Apps.App> app) {
		PhoneClient p = PhoneClient.get();
		if (p == null) return;
		p.open();
		if (p.ui() == null) return;
		p.ui().home();
		p.ui().open(app.apply(p.ui()));
	}

	private void friends() {
		int L = cx0 + 14, R = cx1 - 14;
		friendsState = friendsNow();
		deco(L, cy0 + 16, F.L, page.title(), UiKit.TEXT);
		FaceTimeService svc = phoneService();
		List<FaceTimeService.User> list = svc == null ? List.of() : new ArrayList<>(svc.contacts());
		if (!cfg().phone || svc == null) {
			info(L, R, "phone", UiKit.t(cfg().phone ? "friends.offline" : "friends.phone_off"));
			return;
		}
		String label = UiKit.t("friends.add");
		int bw = btnW("plus", label);
		add(new Btn("fadd", cx1 - 30 - bw, cy0 + 8, bw, 16, "plus", label, 1, () -> phoneApp(Apps::contacts)));
		if (list.isEmpty()) {
			info(L, R, "friends", UiKit.t("friends.none"));
			return;
		}
		list.sort(Comparator.comparing((FaceTimeService.User u) -> u.online && u.reachable() ? 0 : 1).thenComparing(u -> u.username.toLowerCase(Locale.ROOT)));
		scrollArea(L - 2, cy0 + 34, R + 4, cy1 - 8);
		int y = cy0 + 34;
		for (FaceTimeService.User u : list) {
			int yy = y, w = R - L, unread = svc.unread(u.id);
			boolean on = u.online && u.reachable();
			String state = UiKit.t(!u.reachable() ? "friends.waiting" : on ? "friends.online" : "friends.away");
			String name = UiKit.fit(F.B, u.username, w - 90);
			Node row = new Node("friend" + u.id, L, y, w, 34) {
				@Override
				void draw(GuiGraphics g, float hv, int mx, int my) {
					UiKit.glass(g, x, yy, w, h, 9, Ui.mix(0xD8161620, 0xF0282838, hv));
					UiKit.plate(g, x, yy, w, h, 9, UiKit.SIDE, UiKit.alpha(on ? UiKit.GREEN : UiKit.accent(), on ? 0.16f : 0.12f));
					new McGfx(g, font).head(u.uuid, u.username, x + 18, yy + 17, 10);
					UiKit.round(g, x + 24, yy + 23, 7, 7, 3, UiKit.CARD);
					UiKit.round(g, x + 25, yy + 24, 5, 5, 2, on ? UiKit.GREEN : 0xFF5A5A6A);
					UiKit.text(g, F.B, name, x + 38, yy + 12, UiKit.TEXT);
					UiKit.text(g, F.S, state, x + 38, yy + 23, on ? UiKit.GREEN : UiKit.MUTED);
					if (unread > 0) {
						String s = String.valueOf(unread);
						int bw = Math.max(12, UiKit.width(F.S, s) + 8), bx = x + w - 34 - bw;
						UiKit.round(g, bx, yy + 11, bw, 12, 6, UiKit.accent());
						UiKit.center(g, F.S, s, bx + bw / 2f, yy + 17, UiKit.onAccent());
					}
				}
			};
			row.click = () -> phoneApp(p -> Apps.chat(p, u.id));
			addScroll(row);
			addScroll(new Btn("fchat" + u.id, R - 26, y + 8, 18, 18, "phone", null, 0, () -> phoneApp(p -> Apps.chat(p, u.id)))).tip = UiKit.t("friends.write");
			y += 40;
		}
	}

	private void info(int L, int R, String icon, String text) {
		List<String> lines = UiKit.wrap(F.M, text, Math.min(260, R - L));
		int mid = (cy0 + cy1) / 2;
		add(new Deco(L, mid, 0, 0, (g, mx, my) -> {
			UiKit.glow(g, (L + R) / 2, mid - 20, 90, 70, UiKit.alpha(UiKit.accent(), 0.35f));
			UiKit.icon(g, icon, (L + R) / 2, mid - 20, 24, UiKit.accent2());
			for (int i = 0; i < lines.size(); i++) UiKit.center(g, F.M, lines.get(i), (L + R) / 2f, mid + 6 + i * 12, UiKit.MUTED);
		}));
	}

	// ------------------------------------------------------------------ settings
	private static final int[] SWATCHES = {UiKit.DEFAULT_ACCENT, 0x5B8CFF, 0x2EC5E0, 0x35D07F, 0xF5C542, 0xFF8A3D, 0xFF5470, 0xFF6AC1, 0xE8E8F0};

	private void settings() {
		int L = cx0 + 14, gap = 6, half = (cx1 - 14 - L - gap) / 2, R = L + 2 * half + gap;
		PackMixerConfig.Settings s = cfg();
		deco(L, cy0 + 16, F.L, page.title(), UiKit.TEXT);
		scrollArea(L - 2, cy0 + 32, R + 4, cy1 - 8);
		int y = cy0 + 32;
		addScroll(new Tile("allMods", L, y, half, 36, "mods", UiKit.t("set.mods"), UiKit.t("set.mods.sub"), () -> go(Page.MODS)));
		addScroll(new Tile("others", L + half + gap, y, half, 36, "rotate", UiKit.t("set.reset"), UiKit.t("set.reset.sub"), () -> {
			PackMixerConfig.Settings d = new PackMixerConfig.Settings();
			s.uiAccent = d.uiAccent;
			s.uiBlur = d.uiBlur;
			s.uiOpacity = d.uiOpacity;
			s.uiAnimSpeed = d.uiAnimSpeed;
			s.uiAnimations = d.uiAnimations;
			s.uiPerformance = d.uiPerformance;
			s.uiFreeze = d.uiFreeze;
			PackMixerConfig.saveSettings();
			rebuild();
		}));
		y += 42;
		// accent colour: ready-made ones and a free one
		int ay = y, aw = R - L;
		String al = UiKit.t("set.accent");
		addScroll(new Deco(L, y, aw, 26, (g, mx, my) -> {
			UiKit.glass(g, L, ay, aw, 26, 8, 0xC81B1B28);
			UiKit.text(g, F.B, al, L + 9, ay + 13, UiKit.TEXT);
		}));
		for (int i = 0; i < SWATCHES.length; i++) {
			int c = SWATCHES[i];
			Node n = new Node("sw" + i, R - 8 - (SWATCHES.length - i) * 17, y + 5, 16, 16) {
				@Override
				void draw(GuiGraphics g, float hv, int mx, int my) {
					if (s.uiAccent == c) UiKit.ring(g, x, y, 16, 16, 8, 0xFFFFFFFF);
					else if (hv > 0) UiKit.ring(g, x, y, 16, 16, 8, UiKit.alpha(UiKit.MUTED, hv));
					UiKit.round(g, x + 3, y + 3, 10, 10, 5, 0xFF000000 | c);
				}
			};
			n.click = () -> {
				s.uiAccent = c;
				PackMixerConfig.saveSettings();
			};
			addScroll(n);
		}
		y += 32;
		addScroll(new Slider("hue", L, y, half, 32, UiKit.t("set.hue"), 0, 1, 0.005, () -> java.awt.Color.RGBtoHSB(s.uiAccent >> 16 & 255, s.uiAccent >> 8 & 255, s.uiAccent & 255, null)[0],
				v -> s.uiAccent = java.awt.Color.HSBtoRGB((float) Math.min(0.995, v), 0.67f, 1f) & 0xFFFFFF, v -> String.format("#%06X", s.uiAccent), true));
		addScroll(new Slider("opacity", L + half + gap, y, half, 32, UiKit.t("set.opacity"), 0.5, 1, 0.01, () -> s.uiOpacity, v -> s.uiOpacity = v, v -> Math.round(v * 100) + " %", false));
		y += 38;
		addScroll(new Slider("speed", L, y, half, 32, UiKit.t("set.speed"), 0.5, 2, 0.1, () -> s.uiAnimSpeed, v -> s.uiAnimSpeed = v,
				v -> String.format(Locale.ROOT, "%.1fx", v), false));
		toggle("blur", L + half + gap, y, half, () -> s.uiBlur, v -> s.uiBlur = v);
		y += 38;
		toggle("animations", L, y, half, () -> s.uiAnimations, v -> s.uiAnimations = v);
		toggle("performance", L + half + gap, y, half, () -> s.uiPerformance, v -> s.uiPerformance = v);
		y += 38;
		toggle("freeze", L, y, R - L, () -> s.uiFreeze, v -> s.uiFreeze = v);
		y += 38;
		toggle("share", L, y, half, () -> s.shareCosmetics, v -> s.shareCosmetics = v);
		toggle("others", L + half + gap, y, half, () -> s.showOthersCosmetics, v -> s.showOthersCosmetics = v);
		y += 38;
		addScroll(new Tile("news2", L, y, half, 36, "star", UiKit.t("home.news"), UiKit.t("set.news.sub"), () -> this.minecraft.setScreen(new ChangelogScreen(this, ChangelogScreen.modVersion()))));
		addScroll(new Tile("trailer", L + half + gap, y, half, 36, "motion", UiKit.t("set.trailer"), UiKit.t("set.trailer.sub"),
				() -> this.minecraft.setScreen(new TrailerScreen(this, ChangelogScreen.modVersion(), PackMixerSettingsScreen.sinceForReplay(ChangelogScreen.modVersion())))));
	}

	private void toggle(String key, int x, int y, int w, BooleanSupplier get, Consumer<Boolean> set) {
		addScroll(new Toggle("set." + key, x, y, w, 32, UiKit.t("set." + key), UiKit.t("set." + key + ".sub"), false, get, set));
	}

	// ================================================================== drawing
	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		if (this.minecraft.level == null) this.renderPanorama(g, delta);
		if (cfg().uiBlur && !cfg().uiPerformance) this.renderBlurredBackground(g);
		else Backdrop.background(this, g, false);
		g.fill(0, 0, this.width, this.height, 0x73050508);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		long begin = System.nanoTime();
		FrameStats.frame();
		UiKit.frame();
		scroll = UiKit.follow(scroll, scrollTo);
		yaw = UiKit.follow(yaw, yawTo);
		zoom = UiKit.still() ? zoomTo : Math.abs(zoomTo - zoom) < 0.002f ? zoomTo : zoom + (zoomTo - zoom) * 0.18f;
		look = UiKit.still() ? 0 : look + ((mouseX / (float) this.width - 0.5f) * 0.25f - look) * 0.08f;
		float in = open.get();
		g.pose().pushMatrix();
		g.pose().translate(0, UiKit.snap((1 - in) * 8));
		window(g);

		Node hot = hot(mouseX, mouseY);
		if (hot instanceof Card c && c.slot == Cosmetics.Slot.PET) hoverPet = c.id;
		else hoverPet = "";
		if (px1 > px0) preview(g, delta);
		for (Node n : nodes) if (!n.scrolls) one(g, n, hot, mouseX, mouseY);
		if (sx1 > sx0) {
			g.enableScissor(sx0, sy0, sx1, sy1);
			g.pose().pushMatrix();
			float sc = UiKit.snap(scroll);
			g.pose().translate(0, -sc);
			for (Node n : nodes) {
				if (!n.scrolls) continue;
				int top = n instanceof Field f ? f.fy : n.y, h = n instanceof Field f ? f.fh : n.h;
				if (top + h < sy0 + sc || top > sy1 + sc) continue;
				one(g, n, hot, mouseX, mouseY);
			}
			g.pose().popMatrix();
			g.disableScissor();
			scrollbar(g, mouseX, mouseY);
		}
		// the new page fades in
		float p = pageIn.get();
		if (p < 1) UiKit.round(g, cx0, cy0, cx1 - cx0, cy1 - cy0, 8, UiKit.alpha(0xFF0A0A11, (1 - p) * 0.9f));
		if (!popup.isEmpty()) {
			g.nextStratum();
			UiKit.shadow(g, popX, popY, popW, popH, 0.7f);
			UiKit.round(g, popX, popY, popW, popH, 7, 0xF8181824);
			UiKit.ring(g, popX, popY, popW, popH, 7, UiKit.LINE);
			for (Node n : popup) one(g, n, hot, mouseX, mouseY);
		}
		if (hot != null && hot.tip != null && dragSlider == null && hot.hover.get() > 0.9f) {
			g.nextStratum();
			int w = UiKit.width(F.S, hot.tip) + 12, tx = Math.max(2, Math.min(this.width - w - 2, mouseX - w / 2)), ty = mouseY - 20 < 2 ? mouseY + 14 : mouseY - 20;
			if (hot instanceof Nav) {
				tx = cx0 + 2;
				ty = hot.y + hot.h / 2 - 7;
			}
			UiKit.round(g, tx, ty, w, 14, 4, 0xFF2C2C3C);
			UiKit.text(g, F.S, hot.tip, tx + 6, ty + 7, UiKit.TEXT);
		}
		g.pose().popMatrix();
		testNanos += System.nanoTime() - begin;
		testFrames++;
	}

	private void one(GuiGraphics g, Node n, Node hot, int mx, int my) {
		n.hover.set(n == hot || n == focused ? 1 : 0);
		n.draw(g, n.hover.get(), mx, my);
		if (n == focused) {
			if (n instanceof Field f) UiKit.ring(g, f.fx - 1, f.fy - 1, f.fw + 2, f.fh + 2, 6, 0xFFFFFFFF);
			else UiKit.ring(g, n.x - 1, n.y - 1, n.w + 2, n.h + 2, 6, 0xFFFFFFFF);
		}
	}

	private Node hot(double mx, double my) {
		List<Node> from = popup.isEmpty() ? nodes : popup;
		for (int i = from.size() - 1; i >= 0; i--) if (from.get(i).has(mx, my)) return from.get(i);
		return null;
	}

	private void window(GuiGraphics g) {
		int w = x1 - x0, h = y1 - y0;
		float a = (float) cfg().uiOpacity;
		UiKit.shadow(g, x0, y0, w, h, 0.85f);
		UiKit.halo(g, x0, y0, w, h, UiKit.alpha(UiKit.accent(), 0.40f));
		UiKit.round(g, x0, y0, w, h, 12, UiKit.alpha(0xFF08080D, a));
		boolean home = page == Page.HOME;
		UiKit.sky(g, x0, y0, w, h, 12, home ? 0.95f : 0.62f, look);
		if (home) {
			UiKit.plate(g, x0, y0, w * 3 / 4, h, 12, UiKit.SIDE, 0xE607070C);
			UiKit.plate(g, x0, y0 + h / 2, w, h - h / 2, 12, UiKit.UP, 0xB007070C);
			UiKit.dust(g, cx0, cy0, cx1 - cx0, cy1 - cy0, 26, UiKit.accent2());
		} else {
			UiKit.plate(g, x0, y0, w / 2, h, 12, UiKit.SIDE, 0xD808080D);
			UiKit.round(g, cx0, cy0, cx1 - cx0, cy1 - cy0, 9, 0xBE0D0D15);
			UiKit.plate(g, cx0, cy0, cx1 - cx0, cy1 - cy0, 9, UiKit.RIM, 0x2CFFFFFF);
		}
		UiKit.ring(g, x0, y0, w, h, 12, UiKit.alpha(UiKit.accent2(), 0.30f));
		UiKit.plate(g, x0, y0, w, h, 12, UiKit.RIM, 0x55FFFFFF);
		// logo
		int lx = compact ? (x0 + cx0) / 2 - 9 : x0 + 11;
		UiKit.emblem(g, lx + 9, y0 + 21, 24);
		if (!compact) {
			UiKit.text(g, F.L, "Testo", lx + 26, y0 + 17f, UiKit.TEXT);
			UiKit.text(g, F.S, "Styles", lx + 26, y0 + 27f, UiKit.accent2());
		}
		// marker of the page, slides to the chosen entry
		int nh = Math.min(22, navPitch() - 2);
		g.pose().pushMatrix();
		g.pose().translate(0, UiKit.snap(navY.get()));
		UiKit.halo(g, x0 + 6, 0, cx0 - x0 - 12, nh, UiKit.alpha(UiKit.accent(), 0.35f));
		UiKit.round(g, x0 + 6, 0, cx0 - x0 - 12, nh, 7, UiKit.alpha(UiKit.accent(), 0.30f));
		UiKit.plate(g, x0 + 6, 0, cx0 - x0 - 12, nh, 7, UiKit.SIDE, UiKit.alpha(UiKit.accent(), 0.85f));
		UiKit.plate(g, x0 + 6, 0, cx0 - x0 - 12, nh, 7, UiKit.RIM, 0x60FFFFFF);
		g.pose().popMatrix();
		// profile
		var user = this.minecraft.getUser();
		int py = y1 - 28, hx = compact ? (x0 + cx0) / 2 : x0 + 21;
		new McGfx(g, this.font).head(this.minecraft.player == null ? user.getProfileId() : this.minecraft.player.getUUID(), user.getName(), hx, py + 11, 8);
		if (!compact) {
			UiKit.text(g, F.B, UiKit.fit(F.B, user.getName(), cx0 - x0 - 42), x0 + 35, py + 7, UiKit.TEXT);
			UiKit.text(g, F.S, "v" + ChangelogScreen.modVersion(), x0 + 35, py + 17, UiKit.MUTED);
		}
	}

	private void scrollbar(GuiGraphics g, int mx, int my) {
		int max = maxScroll();
		if (max <= 0) return;
		int h = sy1 - sy0, th = Math.max(16, h * h / (h + max)), ty = sy0 + Math.round((h - th) * scroll / max);
		UiKit.round(g, sx1, ty, 3, th, 1, dragScroll ? UiKit.accent() : 0xFF3A3A4A);
	}

	/** The figure (or, on the pet page, the pet) with everything it wears. */
	private void preview(GuiGraphics g, float delta) {
		int bottom = cy1 - 10;
		boolean pets = pets(), home = page == Page.HOME;
		int cx = (px0 + px1) / 2, h = py1 - py0, w = px1 - px0;
		if (!home) {
			UiKit.round(g, px0, py0, w, bottom - py0, 10, 0xC012121C);
			UiKit.plate(g, px0, py0, w, bottom - py0, 10, UiKit.UP, UiKit.alpha(UiKit.accent(), 0.30f));
			UiKit.plate(g, px0, py0, w, bottom - py0, 10, UiKit.RIM, 0x3CFFFFFF);
		}
		int size = Math.max(14, Math.round(Math.min(h * 0.37f, w * (home ? 0.33f : 0.35f)) * zoom));
		if (home) g.enableScissor(x0 + 2, y0 + 2, x1 - 2, y1 - 2);
		else g.enableScissor(px0 + 1, py0 + 1, px1 - 1, bottom - 1);
		UiKit.stage(g, cx, (py0 + py1) / 2 + Math.round(size * 0.95f), py0 - 4, Math.round(size * 2.1f));
		if (!home) UiKit.dust(g, px0, py0, w, h, 12, UiKit.accent2());
		g.disableScissor();
		g.enableScissor(px0 + 1, py0 + 1, px1 - 1, py1);
		String title = null;
		if (this.minecraft.player != null) {
			float partial = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			float tilt = (float) Math.toRadians(-12);
			String pet = !hoverPet.isEmpty() ? hoverPet : Cosmetics.Slot.PET.get();
			if (pets && pet.isEmpty()) pet = Cosmetics.Slot.PET.items.get(0);
			if (pets) title = nameOf(pet);
			float mid = (py0 + py1) / 2f;
			if (!pets) CosmeticsScreen.drawPreviewFx(g, true, cx, mid, size, tilt, partial);
			figure(g, size, tilt, partial, pets ? pet : null);
			hoverEmote = -1;
			if (!pets) CosmeticsScreen.drawPreviewFx(g, false, cx, mid, size, tilt, partial);
		} else {
			List<String> worn = new ArrayList<>();
			for (Cosmetics.Slot s : Cosmetics.Slot.values()) if (s != Cosmetics.Slot.EFFECT && !s.get().isEmpty()) worn.add(s.get());
			for (int i = 0; i < worn.size(); i++) {
				int s = 34, x = cx - s + i % 2 * s, y = (py0 + py1) / 2 - (worn.size() + 1) / 2 * s / 2 + i / 2 * s;
				Ui.cosmetic(g, Cosmetics.cardStack(worn.get(i)), worn.get(i), x, y, s - 2);
			}
		}
		g.disableScissor();
		if (title != null) UiKit.center(g, F.L, title, cx, py0 + 13, UiKit.TEXT);
	}

	private void figure(GuiGraphics g, int size, float tilt, float partial, String pet) {
		var player = this.minecraft.player;
		var state = this.minecraft.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, partial);
		state.lightCoords = 15728880;
		state.shadowPieces.clear();
		state.outlineColor = 0;
		state.nameTag = null;
		if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState ls) {
			ls.bodyRot = 180 + yaw;
			ls.yRot = 0;
			ls.xRot = 0;
			ls.boundingBoxWidth /= ls.scale;
			ls.boundingBoxHeight /= ls.scale;
			ls.scale = 1;
		}
		if (pet != null) {
			Pets.markSolo(state, pet);
			state.isInvisible = true;
			if (state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState a) {
				a.isInvisibleToPlayer = true;
				a.headEquipment = a.chestEquipment = a.legsEquipment = a.feetEquipment = ItemStack.EMPTY;
				a.headItem.clear();
				a.rightHandItemState.clear();
				a.leftHandItemState.clear();
				a.showCape = false;
				a.arrowCount = a.stingerCount = 0;
			}
		} else {
			Pets.markGui(state);
			if (hoverEmote >= 0 && state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState a) {
				a.id = -(Emotes.PREVIEW + hoverEmote);
				Emotes.fixCape(a, null);
			}
		}
		var rot = new org.joml.Quaternionf().rotateZ((float) Math.PI);
		var tiltQ = new org.joml.Quaternionf().rotateX(tilt);
		rot.mul(tiltQ);
		g.submitEntityRenderState(state, size, new org.joml.Vector3f(0, 1.8f / 2 + 0.0625f, 0), rot, tiltQ, px0 + 1, py0 + 1, px1 - 1, py1);
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		if (px1 > px0 && !pets()) {
			CosmeticEffects.previewTick(this.minecraft, ticks, 180 + yaw);
			FxParticle.tickPreview();
		}
		effects.values().removeIf(fx -> ticks - fx.seen > 60);
		for (var e : effects.entrySet()) {
			Fx fx = e.getValue();
			if (ticks - fx.seen < 4 && (fx.fast || !UiKit.still())) CosmeticEffects.previewEffect(this.minecraft, ++fx.tick, 180 + CARD_YAW, e.getKey(), fx.parts);
		}
		if (page == Page.FRIENDS && ticks % 20 == 0 && !friendsNow().equals(friendsState)) rebuild();
	}

	// ================================================================== input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		focused = null;
		Node hot = hot(mx, my);
		if (!popup.isEmpty() && hot == null) {
			popup.clear();
			return true;
		}
		if (typing != null && hot != typing) {
			if (typing == outfitName) finishRename();
			typing = null;
			hot = hot(mx, my);
		}
		if (hot != null) {
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				if (hot.right != null) hot.right.run();
				return true;
			}
			if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
			if (!(hot instanceof Field) && !(hot instanceof Slider)) click();
			hot.press(mx, my);
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && maxScroll() > 0 && mx >= sx1 - 1 && mx <= sx1 + 5 && my >= sy0 && my < sy1) {
			dragScroll = true;
			return true;
		}
		if (px1 > px0 && mx >= px0 && mx < px1 && my >= py0 && my < py1) {
			dragDoll = true;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void click() {
		this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragSlider != null) dragSlider.drag(event.x());
		else if (dragDoll) {
			yawTo += (float) dx * 1.6f;
			yaw = yawTo;
		} else if (dragScroll) {
			int h = sy1 - sy0, max = maxScroll(), th = Math.max(16, h * h / (h + max));
			scroll = scrollTo = (float) Math.max(0, Math.min(max, scrollTo + dy * max / Math.max(1, h - th)));
		} else return super.mouseDragged(event, dx, dy);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragSlider != null) {
			PackMixerConfig.saveSettings();
			this.minecraft.options.save();
		}
		dragSlider = null;
		dragDoll = dragScroll = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (!popup.isEmpty()) return true;
		if (px1 > px0 && mx >= px0 && mx < px1 && my >= py0 && my < py1) {
			zoomTo = (float) Math.max(0.6, Math.min(2.2, zoomTo * Math.pow(1.12, sy)));
			return true;
		}
		scrollTo = (float) Math.max(0, Math.min(maxScroll(), scrollTo - sy * 42));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		boolean ctrl = (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
		if (key == InputConstants.KEY_ESCAPE) {
			if (!popup.isEmpty()) popup.clear();
			else if (typing != null) {
				if (typing == outfitName) {
					renaming = -1;
					typing = null;
					rebuild();
				}
				typing = null;
			} else onClose();
			return true;
		}
		if (typing != null) {
			Field f = typing;
			switch (key) {
				case InputConstants.KEY_BACKSPACE -> {
					if (f.caret > 0) {
						int from = ctrl ? 0 : f.value.offsetByCodePoints(f.caret, -1);
						f.value = f.value.substring(0, from) + f.value.substring(f.caret);
						f.caret = from;
						f.changed.accept(f.value);
					}
				}
				case InputConstants.KEY_DELETE -> {
					if (f.caret < f.value.length()) {
						f.value = f.value.substring(0, f.caret) + f.value.substring(f.value.offsetByCodePoints(f.caret, 1));
						f.changed.accept(f.value);
					}
				}
				case InputConstants.KEY_LEFT -> f.caret = f.caret == 0 ? 0 : f.value.offsetByCodePoints(f.caret, -1);
				case InputConstants.KEY_RIGHT -> f.caret = f.caret >= f.value.length() ? f.caret : f.value.offsetByCodePoints(f.caret, 1);
				case InputConstants.KEY_HOME -> f.caret = 0;
				case InputConstants.KEY_END -> f.caret = f.value.length();
				case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
					if (f.enter != null) f.enter.run();
					else typing = null;
				}
				default -> {
					if (ctrl && key == InputConstants.KEY_V) f.insert(this.minecraft.keyboardHandler.getClipboard());
				}
			}
			return true;
		}
		if (ctrl && key == InputConstants.KEY_F && nodes.contains(search)) {
			typing = search;
			return true;
		}
		if (key == InputConstants.KEY_TAB && !nodes.isEmpty()) { // everything can be reached with the keyboard
			boolean back = (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
			int i = nodes.indexOf(focused);
			for (int k = 0; k < nodes.size(); k++) {
				i = Math.floorMod(i + (back ? -1 : 1), nodes.size());
				if (!(nodes.get(i) instanceof Deco)) break;
			}
			focused = nodes.get(i);
			if (focused.scrolls) {
				int top = (focused instanceof Field f ? f.fy : focused.y) - sy0;
				if (top < scrollTo) scrollTo = Math.max(0, top - 4);
				else if (top + focused.h > scrollTo + sy1 - sy0) scrollTo = Math.min(maxScroll(), top + focused.h - (sy1 - sy0) + 6);
			}
			return true;
		}
		if (focused != null) {
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
				Node n = focused;
				if (n instanceof Field f) typing = f;
				else if (!(n instanceof Slider)) {
					click();
					n.press(n.x + 1, n.y + n.h - 1 - (n.scrolls ? scroll : 0));
				}
				return true;
			}
			if (focused instanceof Slider s && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
				s.set.accept(Math.max(s.min, Math.min(s.max, s.get.getAsDouble() + (key == InputConstants.KEY_LEFT ? -s.step : s.step))));
				PackMixerConfig.saveSettings();
				return true;
			}
		}
		if (PackMixerClient.openKey().matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (typing == null) return super.charTyped(event);
		typing.insert(Character.toString(event.codepoint()));
		return true;
	}

	@Override
	public void onClose() {
		this.minecraft.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		if (typing == outfitName) finishRename();
		FxParticle.PREVIEW_LIST.clear();
		super.removed();
		GuiFit.restore();
	}

	// ================================================================== autotest
	/** Time of our own drawing code. */
	static long testNanos, testFrames;

	/** Presses the element with this key (as built above) like a mouse click; false if it is not there. */
	boolean testPress(String key) {
		Anim a = hovers.get(key);
		for (List<Node> l : List.of(popup, nodes))
			for (Node n : List.copyOf(l))
				if (n.hover == a && a != null) {
					if (n instanceof Field f) f.press(f.fx + 20, f.fy + 5);
					else n.press(n.x + 2, n.y + n.h - 2 - (n.scrolls ? scroll : 0));
					return true;
				}
		PackMixerClient.LOGGER.warn("autotest: HUB nothing to press: {}", key);
		return false;
	}

	/** Middle of a sidebar entry. */
	static int[] testNav(Screen any, Page p) {
		HubScreen h = new HubScreen(null);
		h.embed(Page.MODS);
		for (Node n : h.nodes) if (n instanceof Nav v && v.target == p) return new int[]{n.x + n.w / 2, n.y + n.h / 2};
		return new int[]{0, 0};
	}

	void testType(String s) {
		if (typing != null) typing.insert(s);
	}

	void testScroll(float px) {
		scrollTo = Math.min(maxScroll(), px);
	}

	void testTurn(float deg, float z) {
		yawTo = deg;
		zoomTo = z;
	}

	/** Checks the layout: everything inside its area, nothing on top of each other. */
	void testLayout(String name) {
		int bad = 0;
		for (int i = 0; i < nodes.size(); i++) {
			Node a = nodes.get(i);
			if (a.w == 0 && !(a instanceof Field)) continue;
			int[] p = box(a);
			if (p[0] < x0 || p[2] > x1 || !a.scrolls && (p[1] < y0 || p[3] > y1)) {
				bad++;
				PackMixerClient.LOGGER.warn("autotest: HUB {} outside: {} {}", name, a.getClass().getSimpleName(), java.util.Arrays.toString(p));
			}
			for (int k = i + 1; k < nodes.size(); k++) {
				Node b = nodes.get(k);
				if (b.w == 0 && !(b instanceof Field) || a.scrolls != b.scrolls) continue;
				int[] q = box(b);
				boolean inside = q[0] >= p[0] && q[1] >= p[1] && q[2] <= p[2] && q[3] <= p[3]; // buttons on a card are meant to be there
				if (!inside && p[0] < q[2] && q[0] < p[2] && p[1] < q[3] && q[1] < p[3]) {
					bad++;
					PackMixerClient.LOGGER.warn("autotest: HUB {} overlap: {} {} / {} {}", name, a.getClass().getSimpleName(), java.util.Arrays.toString(p),
							b.getClass().getSimpleName(), java.util.Arrays.toString(q));
				}
			}
		}
		PackMixerClient.LOGGER.info("autotest: HUB layout {} {}x{}: {} elements, {} problems, scroll {}", name, width, height, nodes.size(), bad, maxScroll());
	}

	private static int[] box(Node n) {
		return n instanceof Field f ? new int[]{f.fx, f.fy, f.fx + f.fw, f.fy + f.fh} : new int[]{n.x, n.y, n.x + n.w, n.y + n.h};
	}
}
