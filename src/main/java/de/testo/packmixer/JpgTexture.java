package de.testo.packmixer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * A photo-like picture of the mod stored as JPG: a third of the size of a PNG. Minecraft itself only reads PNG,
 * so the picture is unpacked here. Everything else (smooth scaling from the .mcmeta, reloading) works as usual.
 */
final class JpgTexture extends ReloadableTexture {
	/** The pictures in memory and when they were last shown. */
	private static final Map<Identifier, Long> KNOWN = new HashMap<>();

	private JpgTexture(Identifier id) {
		super(id);
	}

	/** The picture textures/&lt;path&gt;.jpg, ready to be drawn. */
	static Identifier of(String path) {
		Identifier id = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/" + path + ".jpg");
		if (KNOWN.put(id, System.nanoTime()) == null) Minecraft.getInstance().getTextureManager().registerAndLoad(id, new JpgTexture(id));
		return id;
	}

	private static final String[] TRAILER = {"menu", "6", "sky", "8", "pack", "12", "v5_", "6", "look", "6", "cards", "3"};
	private static int next;
	private static long lastTrailer;

	/** While the trailer runs its pictures are unpacked one by one, so no scene has to wait; afterwards they go again. */
	static void tick(Minecraft mc) {
		if (mc.gui.screen() instanceof TrailerScreen t) {
			lastTrailer = System.nanoTime();
			if (!t.shows("skies")) return;
			int n = next;
			for (int i = 0; i < TRAILER.length; i += 2) {
				int count = Integer.parseInt(TRAILER[i + 1]);
				if (n < count) {
					of("trailer/" + TRAILER[i] + n);
					next++;
					return;
				}
				n -= count;
			}
		} else if (lastTrailer != 0 && System.nanoTime() - lastTrailer > 2_000_000_000L) {
			release("trailer");
			lastTrailer = 0;
			next = 0;
		}
		if (KNOWN.isEmpty() || mc.gui.screen() instanceof TrailerScreen) return;
		long gone = System.nanoTime() - CosModels.KEEP; // sky pictures no menu showed for a while
		KNOWN.entrySet().removeIf(e -> {
			if (e.getValue() > gone) return false;
			mc.getTextureManager().release(e.getKey());
			return true;
		});
	}

	/** Gives the graphics memory of all pictures in this folder back. */
	static void release(String folder) {
		KNOWN.keySet().removeIf(id -> {
			if (!id.getPath().startsWith("textures/" + folder + "/")) return false;
			Minecraft.getInstance().getTextureManager().release(id);
			return true;
		});
	}

	@Override
	public TextureContents loadContents(ResourceManager resources) throws IOException {
		Resource r = resources.getResourceOrThrow(resourceId());
		BufferedImage in;
		try (InputStream s = r.open()) {
			in = ImageIO.read(s);
		}
		if (in == null) throw new IOException("not a picture: " + resourceId());
		int w = in.getWidth(), h = in.getHeight();
		int[] px = in.getRGB(0, 0, w, h, null, 0, w);
		NativeImage out = new NativeImage(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setPixel(x, y, px[y * w + x] | 0xFF000000);
		return new TextureContents(out, r.metadata().getSection(TextureMetadataSection.TYPE).orElse(null));
	}
}
