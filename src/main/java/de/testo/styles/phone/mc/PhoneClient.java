package de.testo.styles.phone.mc;

import de.testo.styles.PackMixerConfig;
import de.testo.styles.phone.FaceTimeService;
import de.testo.styles.phone.audio.VoiceBackend;
import de.testo.styles.phone.net.Json;
import de.testo.styles.phone.net.Relay;
import de.testo.styles.phone.store.Store;
import de.testo.styles.phone.ui.Notifications;
import de.testo.styles.phone.ui.PhoneUI;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The Testo phone: a smartphone in the left hand with contacts, SMS (with photo/selfie) and calls - across servers,
 * without a server of our own (see {@link FaceTimeService}). Wires the version-independent part to Minecraft.
 */
public final class PhoneClient {
    private static PhoneClient instance;
    /** Replaced by the Simple Voice Chat plugin once its API is ready. */
    private static volatile VoiceBackend voice = VoiceBackend.NONE;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    private FaceTimeService service;
    private PhoneUI phone;
    private final PhoneHolder holder = new PhoneHolder();
    private final PhoneRenderer renderer = new PhoneRenderer();
    private CameraCapture camera;
    private Notifications notifications;
    private int ringTicks;
    /** The phone came out by itself for a call (answered with the key): goes away again after the call. */
    private boolean outForCall;
    private FaceTimeService.CallState lastCall = FaceTimeService.CallState.IDLE;

    public static PhoneClient get() {
        return instance;
    }

    public FaceTimeService service() {
        return service;
    }

    public static void setVoiceBackend(VoiceBackend backend) {
        voice = backend;
    }

    static boolean enabled() {
        return PackMixerConfig.settings().phone;
    }

    /** Called from the mod's client entrypoint. */
    public static void init() {
        instance = new PhoneClient();
        instance.setup();
    }

    private void setup() {
        PhoneKeys.INSTANCE = new PhoneKeys();
        VoiceBackend delegating = new VoiceBackend() {
            @Override public boolean isAvailable() { return voice.isAvailable(); }
            @Override public boolean isMicrophoneActive() { return voice.isMicrophoneActive(); }
            @Override public Codec newCodec() { return voice.newCodec(); }
        };
        Store store = new Store(FabricLoader.getInstance().getConfigDir().resolve("testo-phone"));
        de.testo.styles.phone.ui.SkinHeads.init(store.dir());
        de.testo.styles.phone.ui.SkinHeads.defaultSkin = PhoneClient::defaultSkinPng;
        service = new FaceTimeService(r -> Minecraft.getInstance().execute(r), store, delegating, new Relay.Ntfy(), PhoneClient::lookup);
        phone = new PhoneUI(service);
        camera = new CameraCapture(() -> Minecraft.getInstance().gui.setScreen(new PhoneScreen(phone, holder, renderer)));
        phone.setCamera(camera);
        notifications = new Notifications(service, PhoneKeys.INSTANCE::openKeyName);

        service.addListener(new FaceTimeService.Listener() {
            @Override public void onIncomingCall(FaceTimeService.User from) { ringTicks = 0; }

            @Override public void onMessage(FaceTimeService.User from, String text) {
                if (!enabled()) return;
                Minecraft mc = Minecraft.getInstance();
                if (!(mc.gui.screen() instanceof PhoneScreen)) notifications.message(from.uuid, from.username, text);
                playUi(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.6f);
            }

            @Override public void onCallEnded(String reason) {
                if (!(Minecraft.getInstance().gui.screen() instanceof PhoneScreen)) notifications.info("FaceTime", reason);
            }
        });

        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            if (enabled()) start(mc);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> service.stop());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientTickEvents.START_CLIENT_TICK.register(mc -> camera.preTick(mc)); // viewfinder: clicks are for the camera
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(this::firstStart));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> {
            holder.reset();
            phone.blur();
        }));

        // phone in the left hand while playing (the mouse stays on the camera) + banners
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("testohd_styles", "phone"), (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            if (camera.isAiming() && mc.gui.screen() == null) {
                camera.renderViewfinder(graphics, graphics.guiWidth(), graphics.guiHeight());
                return;
            }
            if (!enabled() || mc.gui.screen() instanceof PhoneScreen || HudHide.hidden(mc) || camera.isCapturing()) return;
            renderer.render(graphics, phone, holder, graphics.guiWidth(), graphics.guiHeight(), -1, -1, false);
            notifications.render(new McGfx(graphics, mc.font), graphics.guiWidth(), System.currentTimeMillis());
        });
    }

    private void start(Minecraft mc) {
        UUID id = mc.getUser().getProfileId();
        String name = mc.getUser().getName();
        if (id != null) service.start(id, name);
    }

    /** The first time in a world: a short hint where the phone is. */
    private void firstStart() {
        if (!enabled() || service.settings.setupShown) return;
        service.settings.setupShown = true;
        service.settings.save();
        notifications.info("Testo Handy", "Drück " + PhoneKeys.INSTANCE.openKeyName() + " für dein Handy");
    }

    /** Opens the phone (from the mods menu or a test). */
    public void open() {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled()) return;
        start(mc);
        notifications.clear();
        mc.gui.setScreen(new PhoneScreen(phone, holder, renderer));
    }

    // ------------------------------------------------------------ FaceTime: your gameplay live to the other side
    private static final java.util.concurrent.ExecutorService VIDEO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Testo-Phone-Video");
        t.setDaemon(true);
        return t;
    });
    private long lastVideoAt;
    private volatile boolean videoBusy;

    /** About 4 pictures a second of what you see, small (320x180), only during a call with video on. */
    private void captureVideo(Minecraft mc) {
        if (service == null || !service.wantsVideoFrame() || videoBusy || camera.isCapturing() || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (now - lastVideoAt < 200) return; // 5 pictures a second
        lastVideoAt = now;
        videoBusy = true;
        try {
            net.minecraft.client.Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> VIDEO.execute(() -> {
                // scaled down and packed here, not on the game thread: the game keeps running smoothly
                int vw = de.testo.styles.phone.ui.Photo.VIDEO_W, vh = de.testo.styles.phone.ui.Photo.VIDEO_H;
                try (img) {
                    int w = img.getWidth(), h = img.getHeight();
                    // keep the screen's shape: as wide as allowed, as high as that gives (or the other way round)
                    int maxW = vw, maxH = vh;
                    vw = Math.min(maxW, w);
                    vh = Math.max(1, Math.round(vw * (float) h / Math.max(1, w)));
                    if (vh > maxH) { vh = Math.min(maxH, h); vw = Math.max(1, Math.round(vh * (float) w / Math.max(1, h))); }
                    int[] px = new int[vw * vh];
                    for (int y = 0; y < vh; y++)
                        for (int x = 0; x < vw; x++) { // 4 samples per pixel: smooth
                            long r = 0, g = 0, b = 0;
                            for (int k = 0; k < 4; k++) {
                                int sx = Math.min(w - 1, (int) ((x + 0.25 + 0.5 * (k & 1)) * w / vw));
                                int sy = Math.min(h - 1, (int) ((y + 0.25 + 0.5 * (k >> 1)) * h / vh));
                                int p = img.getPixel(sx, sy);
                                r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255;
                            }
                            px[y * vw + x] = 0xFF000000 | (int) (r / 4) << 16 | (int) (g / 4) << 8 | (int) (b / 4);
                        }
                    byte[] jpeg = de.testo.styles.phone.ui.Photo.encodeVideo(px, vw, vh);
                    if (jpeg != null) service.sendVideoFrame(jpeg);
                } catch (RuntimeException ignored) {
                    // one frame less
                } finally {
                    videoBusy = false;
                }
            }));
        } catch (RuntimeException e) {
            videoBusy = false;
        }
    }

    /** True while the phone is in the left hand: the item there is hidden, like in a real FaceTime video. */
    public static boolean phoneInHand() {
        PhoneClient c = instance;
        return c != null && enabled() && c.holder.isOut() && !c.holder.isPuttingAway();
    }

    /** The game's default skin (Steve, Alex …) for a player without an own skin. */
    private static byte[] defaultSkinPng(java.util.UUID id) {
        try {
            var tex = net.minecraft.client.resources.DefaultPlayerSkin.get(id).body().texturePath();
            var res = Minecraft.getInstance().getResourceManager().getResource(tex);
            if (res.isEmpty()) return null;
            try (var in = res.get().open()) {
                return in.readAllBytes();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Tests: open the viewfinder (photo), it waits for the shutter. */
    public void testViewfinder() {
        camera.capture(false, jpeg -> service.saveToGallery(jpeg), e -> { });
    }

    /** Tests: press the shutter in the viewfinder. */
    public void testShoot() {
        camera.autoShoot = 0;
    }

    /** Tests: a message banner like a real one. */
    public void testBanner() {
        notifications.message(Minecraft.getInstance().getUser().getProfileId(), Minecraft.getInstance().getUser().getName(), "Bist du online?");
    }

    /** Tests: the phone in the hand while playing (as after a click next to it). */
    public void testInHand() {
        holder.takeOut();
        holder.setFocused(false);
    }

    /** Puts the phone away (tests). */
    public void putAway() {
        holder.putAway();
    }

    public PhoneUI ui() {
        return phone;
    }

    private void tick(Minecraft mc) {
        if (!enabled()) {
            if (holder.isOut()) holder.reset();
            while (PhoneKeys.INSTANCE.open.consumeClick()) { }
            return;
        }
        start(mc);
        service.tick();
        camera.tick(mc);
        captureVideo(mc);
        PhoneKeys keys = PhoneKeys.INSTANCE;
        // phone key during gameplay: take the phone out, or (already in the hand) free the cursor to use it.
        // The cursor is never freed without this key, so PvP is never interrupted.
        boolean ringing = service.callState() == FaceTimeService.CallState.INCOMING;
        while (keys.open.consumeClick()) {
            if (camera.isAiming()) { camera.shoot(); continue; } // phone key in the viewfinder: take the photo
            if (mc.gui.screen() != null) continue;
            if (ringing) { // answer: the phone comes into the hand with the call, you keep playing
                service.acceptCall();
                if (!holder.isOut() || holder.isPuttingAway()) {
                    holder.takeOut();
                    outForCall = true;
                }
                holder.setFocused(false);
                ringing = false;
                continue;
            }
            notifications.clear();
            mc.gui.setScreen(new PhoneScreen(phone, holder, renderer));
        }
        // optional extra key: decline a call, or put the phone away straight from gameplay
        while (keys.close.consumeClick()) {
            if (camera.isAiming()) { camera.cancel(); continue; }
            if (mc.gui.screen() != null) continue;
            if (service.callState() == FaceTimeService.CallState.INCOMING) service.declineCall();
            else holder.putAway();
        }
        // call connected: like in a FaceTime video the phone goes into the hand and you keep playing –
        // the mouse turns the camera again, the call shows on the phone in the corner
        FaceTimeService.CallState cs = service.callState();
        if (cs == FaceTimeService.CallState.ACTIVE && lastCall != FaceTimeService.CallState.ACTIVE) {
            if (mc.gui.screen() instanceof PhoneScreen) {
                mc.gui.setScreen(null);
                outForCall = true;
            } else if (!holder.isOut() || holder.isPuttingAway()) {
                holder.takeOut();
                outForCall = true;
            }
            holder.setFocused(false);
        }
        lastCall = cs;
        if (outForCall && service.callState() == FaceTimeService.CallState.IDLE && service.recentCallEnd() == null) {
            outForCall = false;
            if (!(mc.gui.screen() instanceof PhoneScreen)) holder.putAway();
        }
        if (service.callState() == FaceTimeService.CallState.INCOMING) {
            if (ringTicks++ % 40 == 0) playUi(SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f);
        } else {
            ringTicks = 0;
        }
    }

    private static void playUi(net.minecraft.sounds.SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 0.6f));
    }

    /** Minecraft name → UUID, from Mojang (the same lookup every launcher uses). */
    static CompletableFuture<Object[]> lookup(String name) {
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/"
                + URLEncoder.encode(name, StandardCharsets.UTF_8))).timeout(Duration.ofSeconds(10)).GET().build();
        return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
            if (r.statusCode() != 200) return null;
            Map<String, Object> m = Json.parseObject(r.body());
            String hex = Json.str(m, "id"), n = Json.str(m, "name");
            if (hex == null || hex.length() != 32) return null;
            UUID u = UUID.fromString(hex.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
            return new Object[]{u, n == null ? name : n};
        });
    }
}
