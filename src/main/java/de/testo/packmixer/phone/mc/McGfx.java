package de.testo.packmixer.phone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.testo.packmixer.phone.ui.Gfx;
import de.testo.packmixer.phone.ui.Photo;
import de.testo.packmixer.phone.ui.SkinHeads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Version-specific: maps the phone's drawing calls onto Minecraft 1.21.11's GuiGraphicsExtractor.
 * When porting to 26.x only this class (and the screen/keybind glue) should need changes.
 */
public final class McGfx implements Gfx {
    private final GuiGraphicsExtractor g;
    private final Font font;

    public McGfx(GuiGraphicsExtractor g, Font font) {
        this.g = g;
        this.font = font;
    }

    @Override
    public void fill(int x1, int y1, int x2, int y2, int argb) {
        if (x2 <= x1 || y2 <= y1 || (argb >>> 24) == 0) return;
        g.fill(x1, y1, x2, y2, argb);
    }

    @Override
    public void text(String s, float x, float y, int argb, float scale) {
        if (s == null || s.isEmpty() || (argb >>> 24) < 4) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        if (scale != 1f) g.pose().scale(scale, scale);
        g.text(font, s, 0, 0, argb, false);
        g.pose().popMatrix();
    }

    @Override
    public int textWidth(String s) { return font.width(s); }

    @Override
    public int fontHeight() { return font.lineHeight; }

    @Override
    public void pushClip(int x1, int y1, int x2, int y2) { g.enableScissor(x1, y1, x2, y2); }

    @Override
    public void popClip() { g.disableScissor(); }

    // ------------------------------------------------------------------ player heads
    @Override
    public void head(java.util.UUID id, String name, int cx, int cy, int r) {
        Identifier skin = skinOf(id); // players the game knows right now: their live skin
        if (skin == null && id != null) {
            Photo p = SkinHeads.get(id); // everyone else (other servers): loaded from Mojang
            if (p != null) {
                headImage(p, cx, cy, r);
                return;
            }
            skin = defaultSkin(id); // no own skin (or still loading): Steve/Alex & co.
        }
        if (skin == null) {
            Gfx.super.head(id, name, cx, cy, r);
            return;
        }
        int s = r * 2, x = cx - r, y = cy - r;
        g.fill(x - 1, y - 1, x + s + 1, y + s + 1, 0x40000000);
        g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 8, 8, s, s, 8, 8, 64, 64);   // face
        g.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 40, 8, s, s, 8, 8, 64, 64);  // hat layer
    }

    /** The skin of a player the game knows right now (yourself, or someone on the same server), else null. */
    private static Identifier skinOf(java.util.UUID id) {
        if (id == null) return null;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && id.equals(mc.player.getUUID())) return mc.player.getSkin().body().texturePath();
            if (mc.getConnection() == null) return null;
            var info = mc.getConnection().getPlayerInfo(id);
            return info == null ? null : info.getSkin().body().texturePath();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Identifier defaultSkin(java.util.UUID id) {
        try {
            return net.minecraft.client.resources.DefaultPlayerSkin.get(id).body().texturePath();
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ photos
    /** Uploaded photo textures, least recently used ones are freed. */
    private static final Map<String, Identifier> TEXTURES = new LinkedHashMap<>(32, 0.75f, true);
    private static final int MAX_TEXTURES = 32;
    private static int counter;
    private record Stream(Identifier id, DynamicTexture texture, String key) {}
    private static final Map<String, Stream> streams = new java.util.HashMap<>();
    private static Identifier videoTexture(Photo photo) {
        String slot = de.testo.packmixer.phone.ui.Photo.streamSlot(photo.key); // one texture per person, not one for all
        Stream old = streams.get(slot);
        if (old != null && old.key.equals(photo.key)) return old.id;
        Identifier id = Identifier.fromNamespaceAndPath("testohd_styles", "phone_video/" + slot);
        NativeImage img = old == null ? null : old.texture.getPixels();
        boolean allocate = img == null || img.getWidth() != photo.width || img.getHeight() != photo.height;
        if (allocate) img = new NativeImage(photo.width, photo.height, false);
        for (int y = 0; y < photo.height; y++)
            for (int x = 0; x < photo.width; x++) img.setPixel(x, y, photo.argb[y * photo.width + x]);
        DynamicTexture tex;
        if (allocate) {
            tex = new DynamicTexture(() -> "Testo call", img);
            Minecraft.getInstance().getTextureManager().register(id, tex);
        } else {
            tex = old.texture;
            tex.upload();
        }
        streams.put(slot, new Stream(id, tex, photo.key));
        return id;
    }

    /** Tests: the live pictures on screen right now, one texture each. */
    public static String videoSlots() {
        return String.join(",", new java.util.TreeSet<>(streams.keySet()));
    }

    static void releaseVideo() {
        for (Stream s : streams.values()) Minecraft.getInstance().getTextureManager().release(s.id);
        streams.clear();
    }

    // ------------------------------------------------------------------ smooth shapes
    /** Small pictures of smooth corners, discs and lights (made once per size and colour). */
    private record Shape(Identifier id, int w, int h) {}
    private static final Map<String, Shape> SHAPES = new LinkedHashMap<>(256, 0.75f, true);
    private static final int MAX_SHAPES = 600;
    private static final double STEP = Math.pow(2, .25);

    /** Real screen pixels per layout pixel here, in steps of 19 % (a moving phone needs only a few sizes). */
    private float density() {
        var m = g.pose();
        float sx = (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01());
        float gui = Minecraft.getInstance().getWindow().getWidth() / (float) Math.max(1, g.guiWidth());
        double d = Math.max(.25, sx * gui);
        return (float) Math.pow(STEP, Math.round(Math.log(d) / Math.log(STEP)));
    }

    private Shape shape(String key, java.util.function.Supplier<Photo> make) {
        Shape s = SHAPES.get(key);
        if (s != null) return s;
        Photo p = make.get();
        NativeImage img = new NativeImage(p.width, p.height, false);
        for (int y = 0; y < p.height; y++) for (int x = 0; x < p.width; x++) img.setPixel(x, y, p.argb[y * p.width + x]);
        Identifier id = Identifier.fromNamespaceAndPath("testohd_styles", "phone_shape/" + (counter++));
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "testo phone shape", img));
        SHAPES.put(key, s = new Shape(id, p.width, p.height));
        if (SHAPES.size() > MAX_SHAPES) {
            var eldest = SHAPES.entrySet().iterator().next();
            SHAPES.remove(eldest.getKey());
            Minecraft.getInstance().getTextureManager().release(eldest.getValue().id());
        }
        return s;
    }

    private void part(Shape s, int x, int y, int w, int h, int u, int v, int uw, int vh) {
        if (w <= 0 || h <= 0) return;
        g.blit(RenderPipelines.GUI_TEXTURED, s.id(), x, y, u, v, w, h, uw, vh, s.w(), s.h());
    }

    @Override
    public void roundRect(int x, int y, int w, int h, int r, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        int R = Math.min(160, Math.round(r * density()));
        if (r == 0 || R <= r) { de.testo.packmixer.phone.ui.Draw.blockyRoundRect(this, x, y, w, h, r, argb); return; }
        final int rr = R;
        Shape d = shape("d" + rr + "/" + argb, () -> de.testo.packmixer.phone.ui.ShapeArt.disc("d", rr, argb));
        fill(x + r, y, x + w - r, y + h, argb);
        fill(x, y + r, x + r, y + h - r, argb);
        fill(x + w - r, y + r, x + w, y + h - r, argb);
        part(d, x, y, r, r, 0, 0, R, R);
        part(d, x + w - r, y, r, r, R, 0, R, R);
        part(d, x, y + h - r, r, r, 0, R, R, R);
        part(d, x + w - r, y + h - r, r, r, R, R, R, R);
    }

    @Override
    public void cornerMask(int x, int y, int w, int h, int r, int argb) {
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        int R = Math.min(160, Math.round(r * density()));
        if (r == 0 || R <= r) { de.testo.packmixer.phone.ui.Draw.blockyCornerMask(this, x, y, w, h, r, argb); return; }
        final int rr = R;
        Shape m = shape("m" + rr + "/" + argb, () -> de.testo.packmixer.phone.ui.ShapeArt.mask("m", rr, argb));
        part(m, x, y, r, r, 0, 0, R, R);
        part(m, x + w - r, y, r, r, R, 0, R, R);
        part(m, x, y + h - r, r, r, 0, R, R, R);
        part(m, x + w - r, y + h - r, r, r, R, R, R, R);
    }

    @Override
    public void glow(int cx, int cy, int r, int argb) {
        if (r <= 0 || (argb >>> 24) == 0) return;
        int R = Math.max(2, Math.min(200, Math.round(r * density() / 2))); // soft: half the pixels are plenty
        final int rr = R;
        Shape s = shape("g" + rr + "/" + argb, () -> de.testo.packmixer.phone.ui.ShapeArt.glow("g", rr, argb));
        part(s, cx - r, cy - r, r * 2, r * 2, 0, 0, s.w(), s.h());
    }

    @Override
    public void roundGradient(int x, int y, int w, int h, int r, int top, int bottom) {
        if (w <= 0 || h <= 0) return;
        float d = density();
        int W = Math.max(1, Math.min(512, Math.round(w * d))), H = Math.max(1, Math.min(512, Math.round(h * d)));
        int R = Math.round(Math.max(0, Math.min(r, Math.min(w, h) / 2)) * d);
        Shape s = shape("rg" + W + "x" + H + "r" + R + "/" + top + "/" + bottom,
                () -> de.testo.packmixer.phone.ui.ShapeArt.roundGradient("rg", W, H, R, top, bottom));
        part(s, x, y, w, h, 0, 0, W, H);
    }

    /** Real screen pixels of a spot of w x h on the current GUI (GUI scale and phone scale included). */
    private int[] physical(int w, int h) {
        var m = g.pose();
        float sx = (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01());
        float sy = (float) Math.sqrt(m.m10() * m.m10() + m.m11() * m.m11());
        float gui = Minecraft.getInstance().getWindow().getWidth() / (float) Math.max(1, g.guiWidth());
        return new int[]{Math.max(1, Math.round(w * sx * gui)), Math.max(1, Math.round(h * sy * gui))};
    }

    @Override
    public void image(Photo photo, int x, int y, int w, int h) {
        int[] shown = physical(w, h);
        if (photo.key.startsWith("live-r-")) {
            // the other phone's picture: frames are decoded at exactly this size (clean, little work here)
            var client = PhoneClient.get();
            if (client != null) client.service().noteVideoSize(shown[0], shown[1]);
        } else if (!photo.key.startsWith("live-")) {
            photo = de.testo.packmixer.phone.ui.PhotoLevels.forDisplay(photo, shown[0], shown[1]);
        }
        String key = photo.key;
        Identifier id = key.startsWith("live-") ? videoTexture(photo) : TEXTURES.get(key);
        if (id == null) {
            NativeImage img = new NativeImage(photo.width, photo.height, false);
            for (int py = 0; py < photo.height; py++)
                for (int px = 0; px < photo.width; px++) img.setPixel(px, py, photo.argb[py * photo.width + px]);
            id = Identifier.fromNamespaceAndPath("testohd_styles", "phone_photo/" + (counter++));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "testo phone photo", img));
            TEXTURES.put(key, id);
            if (TEXTURES.size() > MAX_TEXTURES) {
                Map.Entry<String, Identifier> eldest = TEXTURES.entrySet().iterator().next();
                TEXTURES.remove(eldest.getKey());
                Minecraft.getInstance().getTextureManager().release(eldest.getValue());
            }
        }
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, w, h, photo.width, photo.height, photo.width, photo.height);
    }
}
