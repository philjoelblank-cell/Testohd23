package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import java.util.Random;

/** A small set of forked storm paths on the four vertical faces of the Doom cubemap. */
final class DoomLightning {
    static final Identifier ID = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "dynamic/doom_bolts");
    private static final int SIZE = 384;
    private static final Random random = new Random(79401L);
    static void load(Minecraft mc) {
        NativeImage pixels = new NativeImage(SIZE * 3, SIZE * 2, true);
        for (int face : new int[]{2, 3, 4, 5}) {
            int ox = face % 3 * SIZE, oy = face / 3 * SIZE;
            for (int i = 0; i < 2; i++) {
                int x = ox + 78 + i * 195 + random.nextInt(50);
                branch(pixels, ox, x, oy + 2, random.nextInt(85) - 42, 136 + random.nextInt(60), true);
            }
        }
        mc.getTextureManager().register(ID, new DynamicTexture(() -> "Doom lightning", pixels));
    }

    private static void branch(NativeImage img, int ox, int x, int y, int dx, int len, boolean main) {
        int start = x;
        for (int k = 0; k < len; k += 9) {
            int end = Math.clamp(start + dx * (k + 9) / len + random.nextInt(31) - 15, ox + 11, ox + SIZE - 12);
            for (int j = 0; j < 9; j++) {
                int px = x + (end - x) * j / 9;
                for (int offset = -9; offset <= 9; offset++) {
                    double a = (1 - 0.9 * k / len) * (main ? 1 : .58);
                    int green = (int)(a * (offset == 0 ? 255 : 130 * Math.exp(-.32 * Math.abs(offset))));
                    int c = offset == 0 ? green * 4 / 5 : green / 5;
                    if ((img.getPixel(px + offset, y + k + j) >> 8 & 255) < green)
                        img.setPixel(px + offset, y + k + j, 0xFF000000 | c << 16 | green << 8 | c);
                }
            }
            x = end;
            if (main && k > 18 && k < len - 24 && random.nextInt(4) == 0)
                branch(img, ox, x, y + k + 9, random.nextBoolean() ? 44 : -44, 32 + random.nextInt(37), false);
        }
    }
    private DoomLightning() {}
}
