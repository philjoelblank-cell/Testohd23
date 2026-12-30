package de.testo.packmixer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/** Anchor, obsidian and co. never get see-through: holes are filled with the dark colour of the texture, solid ones stay as they are. */
public class SolidTexturesCheck {
    static void require(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    static byte[] png(BufferedImage img) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        // an anchor top with a see-through middle and a half see-through ring (like a pack made for glass anchors)
        BufferedImage holey = new BufferedImage(16, 32, BufferedImage.TYPE_INT_ARGB); // two frames
        for (int y = 0; y < 32; y++)
            for (int x = 0; x < 16; x++) {
                int fy = y % 16;
                boolean hole = x >= 5 && x <= 10 && fy >= 5 && fy <= 10, ring = !hole && x >= 3 && x <= 12 && fy >= 3 && fy <= 12;
                holey.setRGB(x, y, hole ? 0x00FFFFFF : ring ? 0x80C040FF : 0xFF402060);
            }
        byte[] in = png(holey);
        require(!SolidTextures.opaque(in), "holes are found");
        byte[] fixed = SolidTextures.solid(in);
        require(fixed != null, "holes get filled");
        require(SolidTextures.opaque(fixed), "nothing see-through left");
        BufferedImage out = ImageIO.read(new ByteArrayInputStream(fixed));
        require(out.getWidth() == 16 && out.getHeight() == 32, "same size (animation frames stay)");
        require((out.getRGB(0, 0) & 0xFFFFFF) == 0x402060, "solid pixels keep their colour");
        int hole = out.getRGB(8, 8) & 0xFFFFFF, ring = out.getRGB(3, 8) & 0xFFFFFF;
        long r = 0, g = 0, b = 0, n = 0; // the dark colour: 45 % of everything that is at least half solid
        for (int y = 0; y < 32; y++)
            for (int x = 0; x < 16; x++) {
                int c = holey.getRGB(x, y);
                if ((c >>> 24) < 0x80) continue;
                r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF; n++;
            }
        require(hole == ((int) (r / n * 0.45) << 16 | (int) (g / n * 0.45) << 8 | (int) (b / n * 0.45)), "hole gets the dark colour: " + Integer.toHexString(hole));
        require(((ring >> 16) & 0xFF) > 0x40 && ((ring >> 16) & 0xFF) < 0xC0, "half see-through is mixed: " + Integer.toHexString(ring));
        require(out.getRGB(8, 24) == out.getRGB(8, 8), "second frame the same");

        BufferedImage solid = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) solid.setRGB(x, y, 0xFF101018 + x);
        byte[] s = png(solid);
        require(SolidTextures.opaque(s), "solid is solid");
        require(SolidTextures.solid(s) == null, "solid stays untouched");
        // a palette picture with a see-through colour (tRNS), like many packs save them
        BufferedImage pal = new BufferedImage(16, 16, BufferedImage.TYPE_BYTE_INDEXED, new java.awt.image.IndexColorModel(8, 2,
                new byte[]{0, (byte) 0xA0}, new byte[]{0, 0x30}, new byte[]{0, (byte) 0xF0}, new byte[]{0, (byte) 0xFF}));
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) pal.getRaster().setSample(x, y, 0, x < 8 ? 1 : 0);
        byte[] p = png(pal);
        require(!SolidTextures.opaque(p), "palette holes are found");
        require(SolidTextures.opaque(SolidTextures.solid(p)), "palette holes get filled");
        require(SolidTextures.solid("no picture".getBytes()) == null && !SolidTextures.opaque(null), "broken files are left alone");
        System.out.println("SOLID PASS anchor holes filled with " + Integer.toHexString(hole) + ", solid textures untouched");
    }
}
