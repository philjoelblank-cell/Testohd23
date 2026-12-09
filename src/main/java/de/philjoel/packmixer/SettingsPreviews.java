package de.philjoel.packmixer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Small animated previews in the settings: dropped items, the totem pop and the hit effects. */
final class SettingsPreviews {
	private static final ItemStack SWORD = new ItemStack(Items.NETHERITE_SWORD);
	private static final ItemStack TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);
	private static final ItemStack PEARL = new ItemStack(Items.ENDER_PEARL);

	private SettingsPreviews() {
	}

	/** Dropped items over a strip of ground, moving like the chosen mode. */
	static void loot(GuiGraphicsExtractor g, int x, int y, int w, int h, String mode, float scale, float t) {
		int ground = y + h - 12;
		g.fill(x + 1, ground, x + w - 1, y + h - 1, 0xFF3B6B2A);
		g.fill(x + 1, ground, x + w - 1, ground + 2, 0xFF5FA545);
		ItemStack[] items = {SWORD, TOTEM, PEARL};
		for (int i = 0; i < items.length; i++) {
			float cx = x + w * (i + 1) / 4f;
			float size = Math.min(22, h / 3f) * scale;
			float bob = 0, turn = 1, squash = 1;
			switch (mode) {
				case "STILL" -> { }
				case "FACE" -> bob = (float) Math.sin(t * 2 + i) * 2.5f;
				case "FACE_2D" -> bob = -2;
				case "FLAT" -> squash = 0.32f;
				default -> { // vanilla: bobs and turns
					bob = (float) Math.sin(t * 2 + i) * 2.5f;
					turn = (float) Math.cos(t * 1.6 + i * 1.3);
					if (Math.abs(turn) < 0.12f) turn = Math.copySign(0.12f, turn);
				}
			}
			float cy = ground - size * squash / 2 - (squash < 1 ? 0 : 3) + bob;
			// shadow
			int sw = (int) (size * 0.45f * Math.abs(turn) + 3);
			g.fill((int) cx - sw, ground - 1, (int) cx + sw, ground, 0x50000000);
			g.pose().pushMatrix();
			g.pose().translate(cx, cy);
			g.pose().scale(size / 16f * turn, size / 16f * squash);
			g.item(items[i], -8, -8);
			g.pose().popMatrix();
		}
	}

	/** The totem flying in front of a little "screen", at the chosen size. */
	static void totem(GuiGraphicsExtractor g, int x, int y, int w, int h, float scale, float t) {
		float p = (t % 2.2f) / 2.0f;
		if (p > 1) return; // short pause between two pops
		// roughly Minecraft's curve: comes close fast, turns, flies back
		float k = 10.25f * p * p * p * p * p - 24.95f * p * p * p * p + 25.5f * p * p * p - 13.8f * p * p + 4.0f * p;
		float near = (float) Math.sin(k * Math.PI);
		float size = Math.max(2, (h * 0.75f) * near * scale * 0.8f);
		float spin = (float) Math.cos(Math.abs(Math.sin(k * Math.PI)) * 15.7);
		if (Math.abs(spin) < 0.15f) spin = Math.copySign(0.15f, spin);
		g.pose().pushMatrix();
		g.pose().translate(x + w / 2f, y + h / 2f);
		g.pose().scale(size / 16f * spin, size / 16f);
		g.item(TOTEM, -8, -8);
		g.pose().popMatrix();
	}

	/** The effect from a little above, looping. */
	static void effect(GuiGraphicsExtractor g, int x, int y, int w, int h, PackMixerConfig.HitFx fx, float t) {
		float cx = x + w / 2f, ground = y + h - 8;
		float unit = Math.min(w / 8f, h / 3.2f) * (float) fx.size;
		float speed = (float) fx.speed;
		float p = (t * speed % 1.4f) / 1.0f; // 0..1 effect, then a short pause
		if (p > 1) p = 1.01f;
		int n = (int) Math.round(32 * fx.density);
		// the "player": a little figure
		g.fill((int) cx - 2, (int) ground - 12, (int) cx + 2, (int) ground, 0xA0FFFFFF);
		g.fill((int) cx - 3, (int) ground - 17, (int) cx + 3, (int) ground - 12, 0xC0FFFFFF);
		if (p > 1) return;
		float ease = 1 - (1 - p) * (1 - p);
		int alpha = (int) (255 * Math.min(1, (1 - p) * 2.5));
		switch (fx.type) {
			case "BURST" -> {
				for (int i = 0; i < n * 2; i++) {
					double u = i / (double) (n * 2), yy = 1 - 2 * u, r = Math.sqrt(1 - yy * yy), a = i * 2.399963;
					float px = (float) (Math.cos(a) * r) * 2 * unit * ease, py = (float) yy * 2 * unit * ease, pz = (float) (Math.sin(a) * r) * 2 * unit * ease;
					dot(g, cx + px, ground - unit - py + pz * 0.35f, fx, u, alpha, pz);
				}
			}
			case "PILLAR" -> {
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					float px = (float) Math.cos(a) * 0.7f * unit, pz = (float) Math.sin(a) * 0.7f * unit;
					float rise = (2.5f + 1.5f * ((i * 7) % 5) / 5f) * unit * ease;
					dot(g, cx + px, ground - rise + pz * 0.35f, fx, u, alpha, pz);
				}
				ring(g, cx, ground, 1.2f * unit * ease, n, fx, alpha);
			}
			case "NOVA" -> {
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					float r = (0.4f + 1.8f * ease) * unit;
					float px = (float) Math.cos(a) * r, pz = (float) Math.sin(a) * r;
					dot(g, cx + px, ground - 0.2f * unit - 2 * unit * ease + pz * 0.35f, fx, u, alpha, pz);
				}
			}
			default -> {
				ring(g, cx, ground, 3 * unit * ease, n * 3 / 2, fx, alpha);
				float p2 = Math.max(0, p - 0.25f) / 0.75f;
				if (p2 > 0) ring(g, cx, ground, 2 * unit * (1 - (1 - p2) * (1 - p2)), n, fx, alpha);
			}
		}
	}

	private static void ring(GuiGraphicsExtractor g, float cx, float ground, float r, int n, PackMixerConfig.HitFx fx, int alpha) {
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2;
			float pz = (float) Math.sin(a) * r;
			dot(g, cx + (float) Math.cos(a) * r, ground + pz * 0.35f, fx, u, alpha, pz);
		}
	}

	/** One particle; the ones further away are a little darker. */
	private static void dot(GuiGraphicsExtractor g, float x, float y, PackMixerConfig.HitFx fx, double along, int alpha, float depth) {
		int rgb = HitEffects.color(fx, along);
		int a = Math.max(0, Math.min(255, (int) (alpha * (depth < 0 ? 0.7f : 1f))));
		int ix = Math.round(x), iy = Math.round(y);
		g.fill(ix - 1, iy - 1, ix + 1, iy + 1, a << 24 | rgb);
	}
}
