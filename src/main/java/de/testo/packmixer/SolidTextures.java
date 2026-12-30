package de.testo.packmixer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/**
 * Since Minecraft 26.1 a single see-through pixel makes a whole block face see-through, while the blocks next to it
 * still hide their sides behind it. A respawn anchor or obsidian with holes in its texture therefore showed the caves
 * under it (x-ray). Before 26.1 such pixels were simply drawn solid. Here the textures of blocks that are solid in
 * Minecraft get solid again: a see-through pixel gets the dark colour of its texture, a half see-through one is mixed
 * onto it. Pure Java without Minecraft classes, so it can be checked outside of the game.
 */
final class SolidTextures {
	/** True if the picture has no pixel that is (partly) see-through. False for anything that isn't a picture. */
	static boolean opaque(byte[] png) {
		BufferedImage img = read(png);
		if (img == null) return false;
		int w = img.getWidth(), h = img.getHeight();
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) if ((img.getRGB(x, y) >>> 24) != 0xFF) return false;
		return true;
	}

	/** The same picture without see-through pixels, or null if it has none (or isn't a picture). */
	static byte[] solid(byte[] png) {
		BufferedImage img = read(png);
		if (img == null) return null;
		int w = img.getWidth(), h = img.getHeight();
		long r = 0, g = 0, b = 0, n = 0;
		boolean holes = false;
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				int p = img.getRGB(x, y), a = p >>> 24;
				if (a != 0xFF) holes = true;
				if (a < 0x80) continue;
				r += (p >> 16) & 0xFF;
				g += (p >> 8) & 0xFF;
				b += p & 0xFF;
				n++;
			}
		if (!holes) return null;
		// dark version of the texture's own colour (black if nothing in it is solid)
		int back = n == 0 ? 0 : (int) (r / n * 0.45) << 16 | (int) (g / n * 0.45) << 8 | (int) (b / n * 0.45);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				int p = img.getRGB(x, y), a = p >>> 24;
				int c = a == 0xFF ? p & 0xFFFFFF : mix(back, p & 0xFFFFFF, a / 255.0);
				out.setRGB(x, y, 0xFF000000 | c);
			}
		try {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			if (!ImageIO.write(out, "png", bytes)) return null;
			return bytes.toByteArray();
		} catch (Exception e) {
			return null;
		}
	}

	private static int mix(int a, int b, double t) {
		int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bl = (int) Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return r << 16 | g << 8 | bl;
	}

	private static BufferedImage read(byte[] png) {
		if (png == null) return null;
		try {
			return ImageIO.read(new ByteArrayInputStream(png));
		} catch (Exception e) {
			return null;
		}
	}

	private SolidTextures() {
	}
}
