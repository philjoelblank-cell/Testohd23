package de.testo.packmixer.phone.mc;

import de.testo.packmixer.PackMixerConfig;
import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.audio.VoiceBackend;
import de.testo.packmixer.phone.net.Json;
import de.testo.packmixer.phone.net.Relay;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.ui.Notifications;
import de.testo.packmixer.phone.ui.PhoneUI;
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
            @Override public boolean permitsSnapAudio() { return voice.permitsSnapAudio(); }
            @Override public boolean snapMuted() { return voice.snapMuted(); }
            @Override public Codec newCodec() { return voice.newCodec(); }
        };
        Store store = new Store(FabricLoader.getInstance().getConfigDir().resolve("testo-phone"));
        Relay.Ntfy.useFile(FabricLoader.getInstance().getConfigDir().resolve("testo-phone").resolve("relay-use.txt"));
        de.testo.packmixer.phone.ui.SkinHeads.init(store.dir());
        de.testo.packmixer.phone.ui.SkinHeads.defaultSkin = PhoneClient::defaultSkinPng;
        de.testo.packmixer.phone.net.PhoneLog.sink = line -> de.testo.packmixer.PackMixerClient.LOGGER.info("[Testo Phone] {}", line);
        service = new FaceTimeService(r -> Minecraft.getInstance().execute(r), store, delegating, Boolean.getBoolean("testohd.autotest") ? new Relay.Memory() : new Relay.Ntfy(), PhoneClient::lookup);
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
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(this::firstStart));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> {
            camera.cancel(mc, false);
            video.restore(mc);
            if(service.snap!=null)service.snap.leave();
            service.endCall();
            holder.reset();
            phone.blur();
        }));

        // phone in the left hand while playing (the mouse stays on the camera) + banners
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("testohd_styles", "phone"), (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!enabled() || mc.gui.screen() instanceof PhoneScreen || HudHide.hidden(mc) || camera.isCapturing()) return;
            if(phone.walking()!=null){
                graphics.text(mc.font,phone.walking().walkHint(),8,8,0xFFFFFFFF,true);
                return;
            }
            renderer.render(graphics, phone, holder, graphics.guiWidth(), graphics.guiHeight(), -1, -1, false);
            if (service.videoReady() && !holder.isOut() && mc.gui.screen() == null && mc.gui.overlay()==null
                    && (mc.isWindowActive() || Boolean.getBoolean("testohd.autotest")))
                callHud(new McGfx(graphics,mc.font),graphics.guiWidth(),graphics.guiHeight());
            notifications.render(new McGfx(graphics, mc.font), graphics.guiWidth(), System.currentTimeMillis());
        });
    }

    // Render after the world pass, so neither preview is recorded into outgoing video.
    private void callHud(McGfx g,int width,int height) {
        var remote=service.remoteFrame();
        var local=service.localFrame();
        int maxW=Math.min(148,width/4), maxH=Math.min(125,height/4);
        int right=8;
        if(service.callGroup()!=null){ // group call: one small picture per person
            int gw=Math.min(110,width/5), gh=Math.min(95,height/5);
            for(var e:service.remoteFrames()){
                String name=e.getKey().username;
                if(e.getValue()!=null) right=callTile(g,e.getValue(),right,8,gw,gh,name,0xff6cedbc)+3;
                else {
                    int w=Math.max(gw/2,g.textWidth(name)+8);
                    g.fill(right,8,right+w,24,0xdc101820);
                    g.text(name,right+4,12,0xffc7d4e0,1);
                    right+=w+3;
                }
            }
            right-=3;
        }
        else if(remote!=null) right=callTile(g,remote,8,8,maxW,maxH,"FaceTime · "+service.remoteFps()+" fps",0xff6cedbc);
        else {
            String label="Kein Spielbild";
            int w=Math.max(maxW,g.textWidth(label)+8);
            g.fill(8,8,8+w,24,0xdc101820);
            g.text(label,12,12,0xffc7d4e0,1);
            right=8+w;
        }
        int x=right+3;
        if(local!=null){
            callTile(g,local,x,8,Math.max(32,maxW*2/5),maxH/2,service.hd?"Du · "+service.live.label():"Du",0xff6cedbc);
        } else {
            String status=service.shareVideo?"Du: …":"Du: aus";
            g.fill(x,8,x+g.textWidth(status)+8,24,0xdc101820);
            g.text(status,x+4,12,0xffffc979,1);
        }
    }
    private static int callTile(McGfx g,de.testo.packmixer.phone.ui.Photo frame,int x,int y,
                                int maxW,int maxH,String label,int color){
        int w=Math.max(1,Math.min(maxW,maxH*frame.width/frame.height));
        int h=Math.max(1,w*frame.height/frame.width);
        int box=Math.max(w,g.textWidth(label)+6);
        g.fill(x,y,x+box+2,y+h+15,0xe5101820);
        g.image(frame,x+1+(box-w)/2,y+1,w,h);
        g.text(label,x+4,y+h+4,color,1);
        return x+box+2;
    }

    private void start(Minecraft mc) {
        UUID id = mc.getUser().getProfileId();
        String name = mc.getUser().getName();
        if (id != null && service.me()==null) {
            service.start(id,name);
            service.snap.notify = text -> notifications.info("Snap", text);
        }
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
        if (mc.gui.screen() instanceof PhoneScreen) { // already open: stays open and up (a new screen would put it down)
            holder.takeOut();
            holder.setFocused(true);
            phone.showCallIfAny();
            return;
        }
        mc.gui.setScreen(new PhoneScreen(phone, holder, renderer));
    }

    private final GameVideo video = new GameVideo();
    /** Tests: how the call video reads the screen ("gpu" = straight from the graphics card). */
    /** The phone is in the left hand: the 3D item of the off hand would show behind it, so it is left out. */
    public static boolean hidesOffhand() {
        var c = instance;
        if (c == null || !enabled() || !c.holder.isOut()) return false;
        var p = Minecraft.getInstance().player;
        return p != null && p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
    }

    /** The hotbar shows the off-hand slot on the left (where the phone is). */
    static boolean offhandSlotLeft() {
        var p = Minecraft.getInstance().player;
        return p != null && !p.getOffhandItem().isEmpty() && p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
    }

    public static String videoPath() { var c = instance; return c == null ? "-" : c.video.path(); }
    public static boolean cameraZoom(double amount){
        var c=instance;
        return c!=null&&c.phone!=null&&c.phone.walking()!=null&&Minecraft.getInstance().gui.screen()==null&&c.phone.walking().zoom(amount);
    }
    public static boolean cameraInput(int button) {
        PhoneClient c = instance;
        if(c!=null&&c.phone!=null&&c.phone.walking()!=null&&Minecraft.getInstance().gui.screen()==null){
            if(button==0)c.phone.walking().shutter();
            else if(button==1)c.phone.exitSnap();
            else return false;
            return true;
        }
        if (c == null || c.camera == null || !c.camera.isCapturing() || Minecraft.getInstance().gui.screen() != null) return false;
        if (button == 0) c.camera.shutter();
        else if (button == 1) c.camera.cancel(Minecraft.getInstance(), true);
        else return false;
        return true;
    }

    public static void worldPass() {
        PhoneClient c = instance;
        if (c == null || c.camera == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (c.camera.isCapturing()) {
            c.camera.rendered(mc);
        } else if (c.service.videoReady() || c.service.snap!=null && c.service.snap.camera)
            c.video.world(mc,c.service);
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

    /** Something of the phone moves on the game screen: a call, a banner, or the phone going in or out of the hand. */
    public boolean busyOnScreen() {
        if (service != null && service.callState() != FaceTimeService.CallState.IDLE) return true;
        if (!enabled() || HudHide.hidden(Minecraft.getInstance())) return false;
        long now = System.currentTimeMillis();
        return holder.moving(now) || notifications != null && notifications.showing(now);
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

    private boolean walking;
    private void tick(Minecraft mc) {
        video.prepare(mc,service);
        if (service.snap!=null && (service.snap.camera||service.snap.recorder.recording()) &&
                (!enabled() || (!(mc.gui.screen() instanceof PhoneScreen) && !(service.snap.free && mc.gui.screen()==null)) || mc.player==null || !mc.player.isAlive()
                || mc.gui.overlay()!=null || HudHide.hidden(mc) || (!mc.isWindowActive() && !Boolean.getBoolean("testohd.autotest"))
                || service.callState()!=FaceTimeService.CallState.IDLE || service.snap.recorder.mic()&&!service.snap.canMic())) {
            phone.exitSnap();
        }
        if (!enabled()) {
            camera.cancel(mc, false);
            service.endCall();
            McGfx.releaseVideo();
            if (holder.isOut()) holder.reset();
            while (PhoneKeys.INSTANCE.open.consumeClick()) { }
            return;
        }
        start(mc);
        if(!phone.snapVisible()&&service.callState()==FaceTimeService.CallState.IDLE)McGfx.releaseVideo();
        service.tick();
        var app=phone.walking();
        if(app!=null){
            if(mc.gui.screen() instanceof PhoneScreen){mc.gui.setScreen(null);holder.reset();}
            walking=true;
            app.walkTick();
            while(PhoneKeys.INSTANCE.open.consumeClick())service.snap.free=false;
            while(PhoneKeys.INSTANCE.close.consumeClick())phone.exitSnap();
            if(phone.walking()!=null)return;
        }
        if(walking){
            walking=false;
            if(phone.snapVisible()&&mc.gui.screen()==null&&mc.player!=null&&mc.player.isAlive())
                mc.gui.setScreen(new PhoneScreen(phone,holder,renderer));
        }
        camera.tick(mc);
        if (camera.isCapturing()) {
            while (PhoneKeys.INSTANCE.open.consumeClick()) { }
            while (PhoneKeys.INSTANCE.close.consumeClick()) { }
            return;
        }
        PhoneKeys keys = PhoneKeys.INSTANCE;
        // phone key during gameplay: take the phone out, or (already in the hand) free the cursor to use it.
        // The cursor is never freed without this key, so PvP is never interrupted.
        boolean ringing = service.callState() == FaceTimeService.CallState.INCOMING;
        while (keys.open.consumeClick()) {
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
            if (mc.gui.screen() != null) continue;
            if (service.callState() == FaceTimeService.CallState.INCOMING) service.declineCall();
            else holder.putAway();
        }
        // Restore normal play once the call connects. The phone key reopens controls.
        FaceTimeService.CallState cs = service.callState();
        if (cs == FaceTimeService.CallState.ACTIVE && lastCall != FaceTimeService.CallState.ACTIVE) {
            if(mc.gui.screen() instanceof PhoneScreen)mc.gui.setScreen(null);
            holder.reset();
            outForCall=false;
        }
        if (cs != FaceTimeService.CallState.ACTIVE && lastCall == FaceTimeService.CallState.ACTIVE) McGfx.releaseVideo();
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
