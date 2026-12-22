package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.IOException;
import java.io.InputStream;

/**
 * An animation of the mod kept in one lossless PNG. Either the frames lie below each other (name.s32.png) or first
 * the top rows of all frames, then all second rows and so on (name.r32.png): neighbouring frames look almost the same,
 * so the second way often packs much smaller. Every pixel is exactly the one that was drawn.
 */
final class Frames implements AutoCloseable {
	final NativeImage image;
	final int count, width, height;
	private final boolean rows;

	private Frames(NativeImage image, int count, boolean rows) {
		this.image = image;
		this.count = count;
		this.rows = rows;
		this.width = image.getWidth();
		this.height = image.getHeight() / count;
	}

	/** @param base path below assets/testohd_styles without ".r32.png" */
	static Frames load(String base, int count) throws IOException {
		for (String kind : new String[]{"r", "s"}) {
			try (InputStream in = Frames.class.getResourceAsStream("/assets/" + PackMixerClient.MOD_ID + "/" + base + "." + kind + count + ".png")) {
				if (in != null) return new Frames(NativeImage.read(in), count, kind.equals("r"));
			}
		}
		throw new java.io.FileNotFoundException(base);
	}

	int pixel(int frame, int x, int y) {
		return image.getPixel(x, rows ? y * count + frame : frame * height + y);
	}

	/** All frames below each other; this picture is used up. */
	NativeImage strip() {
		if (!rows) return image;
		NativeImage out = new NativeImage(width, height * count, false);
		for (int f = 0; f < count; f++)
			for (int y = 0; y < height; y++)
				for (int x = 0; x < width; x++) out.setPixel(x, f * height + y, pixel(f, x, y));
		image.close();
		return out;
	}

	@Override
	public void close() {
		image.close();
	}
}
