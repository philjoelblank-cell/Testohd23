package de.philjoel.packmixer.phone.ui;

import de.philjoel.packmixer.phone.net.Json;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The skin head of any Minecraft player as a profile picture – also for contacts on other servers.
 * Loads the skin from Mojang (like every client does), keeps the 8×8 face (with the hat layer) on disk
 * and refreshes it once a day.
 */
public final class SkinHeads {
    private static final long REFRESH_MS = 24L * 3600_000L, RETRY_MS = 10L * 60_000L;
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final Map<UUID, Photo> HEADS = new ConcurrentHashMap<>();
    private static final Map<UUID, Photo> BODIES = new ConcurrentHashMap<>();
    /** The game's default skin (Steve, Alex …) for players without an own skin, as PNG bytes. */
    public static volatile java.util.function.Function<UUID, byte[]> defaultSkin;
    private static final Map<UUID, Long> TRIED = new ConcurrentHashMap<>();
    /** Shown with the default skin only because Mojang could not be reached: try again later. */
    private static final java.util.Set<UUID> PROVISIONAL = ConcurrentHashMap.newKeySet();
    private static volatile Path dir;
    /** Turned off in tests that must not go online. */
    public static volatile boolean online = true;

    private SkinHeads() {}

    public static void init(Path storeDir) { dir = storeDir == null ? null : storeDir.resolve("skins"); }

    /** The front of the whole player (16×32), like in a FaceTime video, or null while it loads. */
    public static Photo body(UUID id) {
        if (id == null) return null;
        get(id);
        return BODIES.get(id);
    }

    /** The head, or null while it loads / when the player has no own skin. */
    public static Photo get(UUID id) {
        if (id == null) return null;
        Photo p = HEADS.get(id);
        long now = System.currentTimeMillis();
        Long tried = TRIED.get(id);
        if (tried == null || ((p == null || PROVISIONAL.contains(id)) && now - tried > RETRY_MS)) {
            TRIED.put(id, now);
            CompletableFuture.runAsync(() -> load(id));
        }
        return p;
    }

    private static void load(UUID id) {
        Path file = dir == null ? null : dir.resolve(id + ".skin.png");
        boolean fresh = false;
        try {
            if (file != null && Files.isRegularFile(file)) {
                use(id, Files.readAllBytes(file));
                fresh = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < REFRESH_MS;
            }
        } catch (Exception ignored) {
        }
        if (fresh) return;
        boolean noSkin = false;
        if (online) {
            try {
                byte[] png = download(id);
                if (png != null && use(id, png)) {
                    PROVISIONAL.remove(id);
                    if (file != null) {
                        Files.createDirectories(file.getParent());
                        Files.write(file, png);
                    }
                    return;
                }
                noSkin = png == null;
            } catch (Exception ignored) {
                // offline or Mojang busy: keep the old one and try again later
            }
        }
        if (!HEADS.containsKey(id) && defaultSkin != null) {
            try {
                byte[] png = defaultSkin.apply(id);
                if (png != null) use(id, png);
            } catch (Exception ignored) {
            }
            if (!noSkin) PROVISIONAL.add(id); // a real skin may still come: retry later
        }
    }

    private static boolean use(UUID id, byte[] png) throws Exception {
        BufferedImage skin = ImageIO.read(new ByteArrayInputStream(png));
        if (skin == null || skin.getWidth() < 64 || skin.getHeight() < 32) return false;
        int[] f = face(skin), b = body(skin);
        HEADS.put(id, new Photo("head-" + id + "-" + java.util.Arrays.hashCode(f), 8, 8, f));
        BODIES.put(id, new Photo("body-" + id + "-" + java.util.Arrays.hashCode(b), 16, 32, b));
        return true;
    }

    /** Mojang profile → skin URL → the skin PNG (null: the player has no own skin). */
    private static byte[] download(UUID id) throws Exception {
        String hex = id.toString().replace("-", "");
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(
                URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + hex))
                .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) return null;
        String url = null;
        for (Map<String, Object> prop : Json.list(Json.parseObject(r.body()), "properties")) {
            if (!"textures".equals(Json.str(prop, "name"))) continue;
            String json = new String(Base64.getDecoder().decode(Json.str(prop, "value")), StandardCharsets.UTF_8);
            url = Json.str(Json.obj(Json.obj(Json.parseObject(json), "textures"), "SKIN"), "url");
        }
        if (url == null) return null;
        URI u = URI.create(url);
        if (u.getHost() == null || !u.getHost().equals("textures.minecraft.net")) return null; // only Mojang's skin server
        u = URI.create("https://textures.minecraft.net" + u.getRawPath());
        HttpResponse<byte[]> img = HTTP.send(HttpRequest.newBuilder(u).timeout(Duration.ofSeconds(10)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        if (img.statusCode() != 200 || img.body().length > 200_000) throw new java.io.IOException("skin " + img.statusCode());
        return img.body();
    }

    /** Front view: head, body, arms, legs, each with its outer layer. 16×32, transparent around. */
    public static int[] body(BufferedImage skin) {
        int k = skin.getWidth() / 64;
        boolean modern = skin.getHeight() >= skin.getWidth(); // 64×64: own left arm/leg + outer layers
        boolean slim = modern && ((skin.getRGB(54 * k, 20 * k) >>> 24) == 0); // Alex-type arms are 3 pixels
        int aw = slim ? 3 : 4;
        int[] out = new int[16 * 32];
        // (sx, sy) front of the part in the skin, (ox, oy) outer layer or -1, size, target
        part(skin, k, out, 8, 8, 40, 8, 8, 8, 4, 0, false);                       // head
        part(skin, k, out, 20, 20, modern ? 20 : -1, 36, 8, 12, 4, 8, false);     // body
        part(skin, k, out, 44, 20, modern ? 44 : -1, 36, aw, 12, 4 - aw, 8, false); // right arm (viewer's left)
        if (modern) part(skin, k, out, 36, 52, 52, 52, aw, 12, 12, 8, false);   // left arm
        else part(skin, k, out, 44, 20, -1, 0, aw, 12, 12, 8, true);
        part(skin, k, out, 4, 20, modern ? 4 : -1, 36, 4, 12, 4, 20, false);      // right leg
        if (modern) part(skin, k, out, 20, 52, 4, 52, 4, 12, 8, 20, false);     // left leg
        else part(skin, k, out, 4, 20, -1, 0, 4, 12, 8, 20, true);
        return out;
    }

    private static void part(BufferedImage skin, int k, int[] out, int sx, int sy, int ox, int oy,
                             int w, int h, int tx, int ty, boolean mirror) {
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int xx = mirror ? w - 1 - x : x;
                int c = skin.getRGB((sx + xx) * k, (sy + y) * k) | 0xFF000000;
                if (ox >= 0) {
                    int top = skin.getRGB((ox + xx) * k, (oy + y) * k), a = top >>> 24;
                    if (a > 0) c = blend(c, top, a);
                }
                out[(ty + y) * 16 + tx + x] = c;
            }
    }

    public static int[] face(BufferedImage skin) {
        int k = skin.getWidth() / 64; // HD skins
        int[] out = new int[64];
        for (int y = 0; y < 8; y++)
            for (int x = 0; x < 8; x++) {
                int base = skin.getRGB((8 + x) * k, (8 + y) * k) | 0xFF000000;
                int hat = skin.getRGB((40 + x) * k, (8 + y) * k);
                int a = hat >>> 24;
                out[y * 8 + x] = a == 0 ? base : blend(base, hat, a);
            }
        return out;
    }

    private static int blend(int base, int top, int a) {
        int r = (((top >> 16) & 255) * a + ((base >> 16) & 255) * (255 - a)) / 255;
        int g = (((top >> 8) & 255) * a + ((base >> 8) & 255) * (255 - a)) / 255;
        int b = ((top & 255) * a + (base & 255) * (255 - a)) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Tests: put a skin in directly. */
    public static void put(UUID id, BufferedImage skin) {
        HEADS.put(id, new Photo("head-" + id, 8, 8, face(skin)));
        BODIES.put(id, new Photo("body-" + id, 16, 32, body(skin)));
        TRIED.put(id, System.currentTimeMillis());
    }

    static List<UUID> known() { return List.copyOf(HEADS.keySet()); }
}
