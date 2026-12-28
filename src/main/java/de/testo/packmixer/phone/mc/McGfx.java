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
        String slot = photo.key.substring(0, 6);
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

    static void releaseVideo() {
        for (Stream s : streams.values()) Minecraft.getInstance().getTextureManager().release(s.id);
        streams.clear();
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
