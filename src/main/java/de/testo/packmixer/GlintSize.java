package de.testo.packmixer;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;

/**
 * The size of the enchantment glint on items. Minecraft lays the glint over the whole picture that holds all item
 * textures (the atlas). Big pictures of packs and of our effects make that picture larger, so only a tiny part of the
 * glint is left for a sword or a pickaxe: a flat tint without the moving stripes. Here the glint gets the size back
 * that it has without packs.
 */
public final class GlintSize {
	/** Size of the item atlas without packs. */
	private static final float WIDTH = 1024, HEIGHT = 512;
	/** Tests: off = like before. */
	static volatile boolean on = true;
	/** Tests: the factors that were used last (0 = never used). */
	static volatile float lastX, lastY;

	private GlintSize() {
	}

	public static void fix(Matrix4f matrix) {
		if (!on) return;
		TextureAtlasSprite s = FxParticle.sprite("glow");
		if (s == null) return;
		float w = s.contents().width() / (s.getU1() - s.getU0()), h = s.contents().height() / (s.getV1() - s.getV0());
		float x = Math.max(1, Math.min(16, w / WIDTH)), y = Math.max(1, Math.min(16, h / HEIGHT));
		if (!(x > 1 || y > 1)) return; // also when a number is not usable
		lastX = x;
		lastY = y;
		matrix.scale(x, y, 1);
	}
}
