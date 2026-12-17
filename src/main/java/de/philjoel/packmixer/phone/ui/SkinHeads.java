package de.philjoel.packmixer.phone.ui;

import de.philjoel.packmixer.phone.net.Json;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
    private static final Map<UUID, Long> TRIED = new ConcurrentHashMap<>();
    private static volatile Path dir;
    /** Turned off in tests that must not go online. */
    public static volatile boolean online = true;

    private SkinHeads() {}

    public static void init(Path storeDir) { dir = storeDir == null ? null : storeDir.resolve("skins"); }

    /** The head, or null while it loads / when the player has no own skin. */
    public static Photo get(UUID id) {
        if (id == null) return null;
        Photo p = HEADS.get(id);
        long now = System.currentTimeMillis();
        Long tried = TRIED.get(id);
        if (tried == null || (p == null && now - tried > RETRY_MS)) {
            TRIED.put(id, now);
            CompletableFuture.runAsync(() -> load(id));
        }
        return p;
    }

    private static void load(UUID id) {
        Path file = dir == null ? null : dir.resolve(id + ".png");
        boolean fresh = false;
        try {
            if (file != null && Files.isRegularFile(file)) {
                Photo p = fromPng(id, Files.readAllBytes(file));
                if (p != null) HEADS.put(id, p);
                fresh = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < REFRESH_MS;
            }
        } catch (Exception ignored) {
        }
        if (fresh || !online) return;
        try {
            int[] face = download(id);
            if (face == null) return; // no own skin: the game shows the default skin
            Photo p = new Photo("head-" + id + "-" + java.util.Arrays.hashCode(face), 8, 8, face);
            HEADS.put(id, p);
            if (file != null) {
                Files.createDirectories(file.getParent());
                Files.write(file, toPng(face));
            }
        } catch (Exception ignored) {
            // offline or Mojang busy: keep the old head and try again later
        }
    }

    /** Mojang profile → skin URL → 8×8 face with the hat layer on top. */
    private static int[] download(UUID id) throws Exception {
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
        if (img.statusCode() != 200 || img.body().length > 200_000) return null;
        BufferedImage skin = ImageIO.read(new ByteArrayInputStream(img.body()));
        if (skin == null || skin.getWidth() < 64 || skin.getHeight() < 32) return null;
        return face(skin);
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

    private static Photo fromPng(UUID id, byte[] png) throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        if (img == null || img.getWidth() != 8 || img.getHeight() != 8) return null;
        int[] px = img.getRGB(0, 0, 8, 8, null, 0, 8);
        return new Photo("head-" + id + "-" + java.util.Arrays.hashCode(px), 8, 8, px);
    }

    private static byte[] toPng(int[] face) throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 8, 8, face, 0, 8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** Tests: put a head in directly. */
    public static void put(UUID id, int[] face) { HEADS.put(id, new Photo("head-" + id, 8, 8, face)); TRIED.put(id, System.currentTimeMillis()); }

    static List<UUID> known() { return List.copyOf(HEADS.keySet()); }
}
