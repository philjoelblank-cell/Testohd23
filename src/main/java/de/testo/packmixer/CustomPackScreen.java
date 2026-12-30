package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Your own pack: a name, a style (light, clear, deep) and one or two colours; the whole pack (crystals, blocks, totem
 * eyes, OP gap, sky ...) is made from them, like the built-in style packs. The sky can be changed in the sky editor.
 */
public class CustomPackScreen extends Screen implements Backdrop.Still {
	/** Mouse button for "left" on this Minecraft version. */
	private static final int LEFT = 1;
	private static final int BAD = 0xFFFF8A8A;

	/** The pack that was saved last: the mixer chooses it as whole pack when you go back (taken once). */
	private static String chosen;

	/** Something for the mixer to take over: a saved pack, or packs that were renamed or deleted. */
	static boolean pending() {
		return chosen != null || CustomPacks.hasMoved();
	}

	static String takeChosen() {
		String c = chosen;
		chosen = null;
		return c;
	}

	private final Screen parent;
	/** The pack being changed (a copy until it is saved) and the saved version it came from (null = new). */
	private CustomPacks.Pack edit, original;
	private int which; // 0 = main colour, 1 = accent
	private float hue, sat, val;
	private UiKit.Box nameBox;
	private String status = "";
	private int statusColor = Ui.FAINT;
	private long deleteArmedUntil, backArmedUntil;
	private boolean unsaved, building;
	private DynamicTexture tex;
	private Identifier texId;
	private boolean dirtyPreview = true;
	private long lastPreview;
	private int x0, y0, x1, y1, svX, svY, svS, hueY, prevX, prevY, prevS, swY;
	/** The list of your packs: where it is, how many rows fit, the first one shown. */
	private int listX, listY, listW, rows, listTop;

	public CustomPackScreen(Screen parent) {
		super(Component.translatable("packmixer.custom"));
		this.parent = parent;
		List<CustomPacks.Pack> all = CustomPacks.all();
		if (all.isEmpty()) startNew();
		else open(all.get(all.size() - 1));
	}

	private void startNew() {
		original = null;
		String n = Component.translatable("packmixer.custom.default_name").getString();
		String name = n;
		for (int i = 2; CustomPacks.check(name, null) != null && i < 100; i++) name = n + " " + i;
		edit = CustomPacks.create(name, "nacht", 0x6A1DA4, 0xB05CFF);
		unsaved = true;
		pickFromColor();
		dirtyPreview = true;
	}

	private void open(CustomPacks.Pack p) {
		original = p;
		edit = p.copy();
		unsaved = false;
		pickFromColor();
		dirtyPreview = true;
	}

	private int color() {
		return which == 0 ? edit.main : edit.accent;
	}

	private void pickFromColor() {
		int c = color();
		float[] hsb = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
		hue = hsb[0];
		sat = hsb[1];
		val = hsb[2];
	}

	private void colorFromPick() {
		int c = java.awt.Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF;
		if (which == 0) CustomPacks.recolor(edit, edit.style, c, edit.accent);
		else CustomPacks.recolor(edit, edit.style, edit.main, c);
		changed();
	}

	private void changed() {
		unsaved = true;
		dirtyPreview = true;
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		int ww = Math.min(this.width - 16, 470), wh = Math.min(this.height - 26, 270);
		x0 = (this.width - ww) / 2;
		y0 = Math.max(18, (this.height - wh) / 2);
		x1 = x0 + ww;
		y1 = y0 + wh;
		// left: your packs and "new"
		int lx = x0 + 8, lw = 104, ly = y0 + 26;
		addRenderableWidget(new Ui.TextButton(lx, ly, lw, 14, Component.translatable("packmixer.custom.new"), original == null && unsaved, Ui.TEXT, () -> {
			startNew();
			rebuildWidgets();
		}));
		rows = Math.max(1, (y1 - 30 - ly - 16) / 15);
		listX = lx;
		listY = ly + 16;
		listW = lw;
		List<CustomPacks.Pack> all = CustomPacks.all();
		listTop = Math.max(0, Math.min(listTop, all.size() - rows));
		for (int i = 0; i + listTop < all.size() && i < rows; i++) {
			CustomPacks.Pack p = all.get(i + listTop);
			addRenderableWidget(new Ui.TextButton(lx, ly + 16 + i * 15, lw, 14, Component.literal(p.name), p == original, Ui.TEXT, () -> {
				open(p);
				rebuildWidgets();
			}));
		}
		// middle: name, style, colours
		int mx = lx + lw + 12, mw = 168;
		if (nameBox == null) {
			nameBox = new UiKit.Box(this.font, 0, 0, mw - 40, 14, Component.translatable("packmixer.custom.name"));
			nameBox.setMaxLength(20);
		}
		nameBox.setX(mx + 40);
		nameBox.setY(ly);
		nameBox.setWidth(mw - 40);
		nameBox.setResponder(v -> { });
		if (!nameBox.getValue().equals(edit.name)) nameBox.setValue(edit.name);
		nameBox.setResponder(v -> {
			if (!v.equals(edit.name)) {
				edit.name = v;
				unsaved = true;
			}
		});
		addRenderableWidget(nameBox);
		int sy = ly + 22, bw = (mw - 40 - 4) / 3;
		for (int i = 0; i < CustomPacks.STYLES.length; i++) {
			String st = CustomPacks.STYLES[i];
			addRenderableWidget(new Ui.TextButton(mx + 40 + i * (bw + 2), sy, bw, 14, Component.translatable("packmixer.custom.style." + st), st.equals(edit.style), Ui.TEXT, () -> {
				if (st.equals(edit.style)) return;
				CustomPacks.recolor(edit, st, edit.main, edit.accent);
				changed();
				rebuildWidgets();
			}));
		}
		swY = sy + 22;
		for (int i = 0; i < 2; i++) {
			final int k = i;
			addRenderableWidget(new Ui.TextButton(mx + 40 + i * ((mw - 40) / 2 + 1), swY, (mw - 40) / 2 - 1, 14,
					Component.translatable(i == 0 ? "packmixer.custom.main" : "packmixer.custom.accent"), which == i, Ui.TEXT, () -> {
				which = k;
				pickFromColor();
				rebuildWidgets();
			}));
		}
		svX = mx;
		svY = swY + 22;
		svS = Math.max(40, Math.min(mw - 22, y1 - 34 - svY - 14));
		hueY = svY + svS + 4;
		// right: preview, sky colours, sky editor
		prevX = mx + mw + 14;
		prevS = Math.max(48, Math.min(x1 - 10 - prevX, 112));
		prevY = ly;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.custom.sky"), b -> this.minecraft.gui.setScreen(new SkyEditorScreen(this, edit, this::skyChanged)))
				.bounds(prevX, prevY + prevS + 26, prevS, 14).build());
		// bottom
		int by = y1 - 22;
		addRenderableWidget(Ui.glass(Component.translatable("packmixer.custom.save"), b -> save()).bounds(mx, by, 80, 14).light().build());
		if (original != null) {
			addRenderableWidget(Ui.glass(Component.translatable(System.currentTimeMillis() < deleteArmedUntil ? "packmixer.custom.delete.confirm" : "packmixer.custom.delete"),
					b -> delete()).bounds(mx + 84, by, 84, 14).build());
		}
		boolean armed = System.currentTimeMillis() < backArmedUntil;
		addRenderableWidget(Ui.glass(Component.translatable(armed ? "packmixer.custom.discard" : "packmixer.settings.back"), b -> back())
				.bounds(x1 - 8 - (armed ? 84 : 50), by, armed ? 84 : 50, 14).build());
	}

	/** Back: with changes that are not saved yet a second click is needed (they are lost). */
	private void back() {
		if (unsaved && !building && System.currentTimeMillis() >= backArmedUntil) {
			backArmedUntil = System.currentTimeMillis() + 3000;
			setStatus(Component.translatable("packmixer.custom.unsaved_back").getString(), 0xFFFFD25A);
			rebuildWidgets();
			return;
		}
		close();
	}

	private void skyChanged() {
		unsaved = true;
	}

	// ------------------------------------------------------------------ actions

	private void save() {
		if (building) return;
		String name = edit.name == null ? "" : edit.name.trim();
		String err = CustomPacks.check(name, original);
		if (err != null) {
			setStatus(Component.translatable(err).getString(), BAD);
			return;
		}
		CustomPacks.Pack p = edit.copy();
		p.name = name;
		building = true;
		setStatus(Component.translatable("packmixer.custom.building").getString(), Ui.FAINT);
		CustomPacks.put(p, original, () -> {
			building = false;
			if (BuiltinPacks.lastCustomOk) {
				chosen = CustomPacks.full(p);
				setStatus(Component.translatable("packmixer.custom.saved").getString(), Ui.GOOD);
			} else setStatus(Component.translatable("packmixer.custom.failed").getString(), BAD);
		});
		original = p;
		edit = p.copy();
		unsaved = false;
		rebuildWidgets();
	}

	private void delete() {
		if (original == null || building) return;
		if (System.currentTimeMillis() >= deleteArmedUntil) {
			deleteArmedUntil = System.currentTimeMillis() + 3000;
			rebuildWidgets();
			return;
		}
		deleteArmedUntil = 0;
		String full = CustomPacks.full(original);
		CustomPacks.delete(original);
		if (full.equals(chosen)) chosen = null;
		List<CustomPacks.Pack> all = CustomPacks.all();
		if (all.isEmpty()) startNew();
		else open(all.get(all.size() - 1));
		setStatus(Component.translatable("packmixer.custom.deleted").getString(), Ui.FAINT);
		rebuildWidgets();
	}

	private void setStatus(String s, int color) {
		status = s;
		statusColor = color;
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == LEFT && pick(event.x(), event.y())) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (event.button() == LEFT && pick(event.x(), event.y())) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
		if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && CustomPacks.all().size() > rows) {
			int top = Math.max(0, Math.min(listTop - (int) Math.signum(dy), CustomPacks.all().size() - rows));
			if (top != listTop) {
				listTop = top;
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, dx, dy);
	}

	/** Colour square (colourfulness / brightness) and rainbow bar (hue) of the chosen colour. */
	private boolean pick(double mx, double my) {
		if (mx >= svX && mx < svX + svS && my >= svY && my < svY + svS) {
			sat = (float) Math.max(0, Math.min(1, (mx - svX) / (svS - 1)));
			val = 1f - (float) Math.max(0, Math.min(1, (my - svY) / (svS - 1)));
			colorFromPick();
			return true;
		}
		if (mx >= svX && mx < svX + svS && my >= hueY && my < hueY + 8) {
			hue = (float) Math.max(0, Math.min(0.999, (mx - svX) / (svS - 1)));
			colorFromPick();
			return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ drawing

	/** The pack's picture (sword, totem, crystal in its colours), made again at most 10 times a second while you pick. */
	private void preview() {
		if (!dirtyPreview && tex != null) return;
		long now = System.currentTimeMillis();
		if (tex != null && now - lastPreview < 100) return;
		lastPreview = now;
		dirtyPreview = false;
		int[] px = BuiltinPacks.customIcon(CustomPacks.colors(edit));
		if (px == null) return;
		var tm = net.minecraft.client.Minecraft.getInstance().getTextureManager();
		if (tex == null) {
			texId = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "custom/preview");
			tex = new DynamicTexture(() -> "testo own pack", new NativeImage(128, 128, true));
			tm.register(texId, tex);
		}
		NativeImage img = tex.getPixels();
		if (img == null) return;
		for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) img.setPixel(x, y, px[y * 128 + x]);
		tex.upload();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Ui.header(g, this.width, null);
		Ice.on = true;
		try {
			Ice.window(g, x0, y0, x1, y1);
			Component title = Component.translatable("packmixer.custom");
			UiKit.str(g, title, x0 + 12, y0 + 9, 0xFFFFFFFF, true);
			Ui.small(g, Component.translatable("packmixer.custom.sub").getString(), x0 + 18 + UiKit.w(title), y0 + 10, 0xFFC9D4E6);
			int mx = svX;
			Ui.small(g, Component.translatable("packmixer.custom.name").getString(), mx, nameBox.getY() + 3, Ui.FAINT);
			Ui.small(g, Component.translatable("packmixer.custom.style").getString(), mx, nameBox.getY() + 25, Ui.FAINT);
			Ui.small(g, Component.translatable("packmixer.custom.colors").getString(), mx, swY + 3, Ui.FAINT);
			drawPicker(g);
			preview();
			Ui.small(g, Component.translatable("packmixer.custom.preview").getString(), prevX, prevY - 1, Ui.FAINT);
			g.fill(prevX - 1, prevY + 8, prevX + prevS + 1, prevY + 10 + prevS, 0x50000000);
			if (texId != null) g.blit(RenderPipelines.GUI_TEXTURED, texId, prevX, prevY + 9, 0f, 0f, prevS, prevS, 128, 128, 128, 128, -1);
			// the three colours of its sky
			Ui.small(g, Component.translatable("packmixer.custom.sky_colors").getString(), prevX, prevY + prevS + 12, Ui.FAINT);
			int cw = prevS / 3;
			for (int i = 0; i < 3; i++) g.fill(prevX + i * cw, prevY + prevS + 20, prevX + (i + 1) * cw - 1, prevY + prevS + 24, 0xFF000000 | edit.sky[i]);
			super.extractRenderState(g, mouseX, mouseY, delta);
			String foot = !status.isEmpty() ? status : unsaved ? Component.translatable("packmixer.custom.unsaved").getString() : "";
			if (!foot.isEmpty()) Ui.smallWrapped(g, foot, prevX, y1 - 46, x1 - 10 - prevX, 2, status.isEmpty() ? Ui.FAINT : statusColor);
		} finally {
			Ice.on = false;
		}
	}

	private void drawPicker(GuiGraphicsExtractor g) {
		// the two colours, the chosen one framed
		int sx = svX + svS + 6;
		for (int i = 0; i < 2; i++) {
			int c = i == 0 ? edit.main : edit.accent, y = svY + i * 22;
			g.fill(sx, y, sx + 16, y + 16, 0xFF000000 | c);
			int fc = which == i ? 0xFFFFFFFF : 0x40FFFFFF;
			g.fill(sx - 1, y - 1, sx + 17, y, fc);
			g.fill(sx - 1, y + 16, sx + 17, y + 17, fc);
			g.fill(sx - 1, y, sx, y + 16, fc);
			g.fill(sx + 16, y, sx + 17, y + 16, fc);
		}
		int steps = Math.max(2, svS / 3);
		for (int i = 0; i < steps; i++) {
			int xA = svX + i * svS / steps, xB = svX + (i + 1) * svS / steps;
			float s = i / (float) (steps - 1);
			g.fillGradient(xA, svY, xB, svY + svS, 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, s, 1f) & 0xFFFFFF), 0xFF000000);
		}
		int px = svX + Math.round(sat * (svS - 1)), py = svY + Math.round((1 - val) * (svS - 1));
		g.fill(px - 2, py - 2, px + 3, py - 1, 0xFFFFFFFF);
		g.fill(px - 2, py + 2, px + 3, py + 3, 0xFFFFFFFF);
		g.fill(px - 2, py - 1, px - 1, py + 2, 0xFFFFFFFF);
		g.fill(px + 2, py - 1, px + 3, py + 2, 0xFFFFFFFF);
		for (int i = 0; i < svS; i += 2)
			g.fill(svX + i, hueY, svX + i + 2, hueY + 8, 0xFF000000 | (java.awt.Color.HSBtoRGB(i / (float) svS, 1f, 1f) & 0xFFFFFF));
		int hx = svX + Math.round(hue * (svS - 1));
		g.fill(hx - 1, hueY - 2, hx + 2, hueY + 10, 0xFFFFFFFF);
	}

	@Override
	public void removed() {
		if (texId != null) net.minecraft.client.Minecraft.getInstance().getTextureManager().release(texId);
		texId = null;
		tex = null;
	}

	/** Escape works like "Back". */
	@Override
	public void onClose() {
		back();
	}

	private void close() {
		this.minecraft.gui.setScreen(parent);
	}

	private boolean armedShown;

	@Override
	public void tick() {
		long now = System.currentTimeMillis();
		boolean armed = now < deleteArmedUntil || now < backArmedUntil;
		if (armedShown && !armed) { // the "click again" buttons go back to normal
			if (status.equals(Component.translatable("packmixer.custom.unsaved_back").getString())) status = "";
			rebuildWidgets();
		}
		armedShown = armed;
	}

	// ------------------------------------------------------------------ autotest

	/** Autotest: a new pack in these colours and style, saved like with the button. */
	void testMake(String name, String style, int main, int accent) {
		startNew();
		edit = CustomPacks.create(name, style, main, accent);
		which = 0;
		pickFromColor();
		nameBox = null;
		rebuildWidgets();
		save();
	}

	boolean testBusy() {
		return building;
	}

	String testStatus() {
		return status;
	}

	CustomPacks.Pack testEdit() {
		return edit;
	}

	void testSave() {
		save();
	}

	void testOpen(String fullName) {
		CustomPacks.Pack p = CustomPacks.get(fullName);
		if (p != null) open(p);
		nameBox = null;
		rebuildWidgets();
	}

	void testRename(String name) {
		edit.name = name;
		nameBox = null;
		rebuildWidgets();
	}

	void testDelete() {
		delete();
		delete();
	}
}
