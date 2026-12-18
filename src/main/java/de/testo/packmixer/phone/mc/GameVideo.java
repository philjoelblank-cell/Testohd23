package de.testo.packmixer.phone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.ui.Photo;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import java.util.concurrent.CompletableFuture;

/** A portrait from the world pass, before HUD, messages, the phone or inventory are drawn. */
final class GameVideo {
    private boolean inFrontPass, busy;
    private long next, serial;
    private static boolean allowed(Minecraft mc, FaceTimeService svc) {
        return PhoneClient.enabled() && ((svc.videoReady() && svc.shareVideo) ||
                (svc.snap!=null && svc.snap.camera && mc.gui.screen() instanceof PhoneScreen && svc.callState()==FaceTimeService.CallState.IDLE)) && mc.level != null
            && mc.player != null && mc.player.isAlive() && mc.getCameraEntity() == mc.player
            && mc.gui.overlay() == null && (mc.gui.screen() == null || mc.gui.screen() instanceof PhoneScreen)
            && (mc.isWindowActive() || Boolean.getBoolean("testohd.autotest")) && !HudHide.hidden(mc);
    }
    boolean nested() { return inFrontPass; }

    void world(Minecraft mc, DeltaTracker delta, FaceTimeService svc, boolean before) {
        if (inFrontPass || !allowed(mc, svc)) return;
        var snap=svc.snap;
        boolean app=snap!=null && snap.camera && svc.callState()==FaceTimeService.CallState.IDLE;
        boolean front=app?snap.front:svc.frontView;
        CameraType view=front?CameraType.THIRD_PERSON_FRONT:CameraType.FIRST_PERSON;
        boolean extra=(front||app) && mc.options.getCameraType()!=view;
        long now = System.nanoTime();
        if (before != extra || now < next) return;
        if (busy && now < next + 2_000_000_000L) return;
        busy = true;
        long ticket = ++serial;
        next=now+(app?1_000_000_000L/(snap.recorder.recording()?snap.fps:12):83_333_333L);
        long session=app?snap.epoch:0;
        int at=app?snap.recorder.elapsed():0;
        int quality=app?snap.resolution:0;
        int epoch = svc.videoEpoch();
        boolean portrait = svc.frontView;
        CameraType saved = mc.options.getCameraType();
        try {
            // A second pass only for the selfie view. Restore camera before the player's normal render.
            if (extra) {
                inFrontPass = true;
                mc.options.setCameraType(view);
                mc.gameRenderer.updateCamera(delta);
                mc.gameRenderer.renderLevel(delta);
            }
            int factor = Math.max(1, mc.getWindow().getHeight() / (app ? quality : portrait ? 1080 : 720));
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), factor, image ->
                CompletableFuture.supplyAsync(() -> app ? snapFrame(image,ticket,quality) : encode(image, ticket, portrait)).whenComplete((frame, failure) ->
                    mc.execute(() -> {
                        if (ticket != serial) return;
                        busy = false;
                        if (frame != null && allowed(mc, svc)) {
                            if(app)snap.capture(session,frame.data,frame.preview,at);
                            else svc.publishFrame(epoch, frame.preview, frame.data);
                        }
                    })));
        } catch (RuntimeException failure) {
            busy = false;
            if(app){snap.leave();snap.notice="Kamera nicht verfügbar";}else svc.changeCamera(false,false);
        } finally {
            if (extra) {
                inFrontPass = false;
                mc.options.setCameraType(saved);
                mc.gameRenderer.updateCamera(delta);
            }
        }
    }

    private static Frame snapFrame(NativeImage img,long ticket,int height) {
        try(img){
            int h=Math.min(img.getHeight(),height);
            int w=Math.min(img.getWidth(),h*9/16);
            int srcH=Math.min(img.getHeight(),img.getWidth()*16/9),srcW=Math.max(1,srcH*9/16);
            int[] px=new int[w*h];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)
                px[y*w+x]=img.getPixel((img.getWidth()-srcW)/2+x*srcW/w,(img.getHeight()-srcH)/2+y*srcH/h);
            byte[] data=Photo.encode(px,w,h,w,h,.86f);
            return data==null?null:new Frame(Photo.decode("live-s-"+ticket,data,1080,1080,Math.max(1,h/480)),data);
        }
    }
    private record Frame(Photo preview, byte[] data) {}
    private static Frame encode(NativeImage img, long ticket, boolean portrait) {
        try (img) {
            int h = Math.min(img.getHeight(), img.getWidth() * 16 / 9);
            // Frame the eyes roughly one third from the top, with room for armour below.
            if (portrait) h = Math.max(1, h * 2 / 3);
            int w = Math.max(1, h * 9 / 16);
            int left = (img.getWidth() - w) / 2, top = (img.getHeight() - h) / 2;
            if (portrait) top = Math.min(img.getHeight() - h, top + h / 6);
            int[] pixels = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                pixels[y * w + x] = img.getPixel(left + x, top + y);
            byte[] data = Photo.encodeVideo(pixels, w, h);
            if (data == null) return null;
            return new Frame(Photo.decode("live-l-" + ticket, data, 405, 720, 2), data);
        }
    }
}
