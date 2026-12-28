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
    private final Photo.LiveRate rate=new Photo.LiveRate();
    private int lastEpoch=-1;
    /** Call video: frames on their way (one per video thread), the newest one sent, and since when it is stuck. */
    private int inFlight;
    private long published, flightSince;
    private boolean gpuFailed;
    private static boolean allowed(Minecraft mc, FaceTimeService svc) {
        return PhoneClient.enabled() && ((svc.videoReady() && svc.shareVideo) ||
                (svc.snap!=null && svc.snap.camera && (mc.screen instanceof PhoneScreen || svc.snap.free && mc.screen==null) && svc.callState()==FaceTimeService.CallState.IDLE)) && mc.level != null
            && mc.player != null && mc.player.isAlive() && mc.getCameraEntity() == mc.player
            && mc.getOverlay() == null && (mc.screen == null || mc.screen instanceof PhoneScreen)
            && (mc.isWindowActive() || Boolean.getBoolean("testohd.autotest")) && !mc.options.hideGui;
    }
    boolean nested() { return inFrontPass; }
    String path() { return gpuFailed ? "screenshot (" + ScreenGrab.lastError + ")" : "gpu"; }

    void world(Minecraft mc, DeltaTracker delta, FaceTimeService svc, boolean before) {
        if (inFrontPass || !allowed(mc, svc)) return;
        var snap=svc.snap;
        boolean app=snap!=null && snap.camera && svc.callState()==FaceTimeService.CallState.IDLE;
        boolean front=app?snap.front:svc.frontView;
        CameraType view=front?CameraType.THIRD_PERSON_FRONT:CameraType.FIRST_PERSON;
        boolean extra=(front||app) && mc.options.getCameraType()!=view;
        long now = System.nanoTime();
        if (before != extra || now < next) return;
        if (!app && svc.hd) {
            callFrame(mc, delta, svc, now, extra, view);
            return;
        }
        if (busy && now < next + 2_000_000_000L) return;
        busy = true;
        long ticket = ++serial;
        int hz=app?(snap.recorder.recording()?snap.recordingFps():24):svc.hd?120:12;
        long interval=1_000_000_000L/hz;
        // Correct small render-tick overruns without queuing a backlog.
        next=Math.max(next,now-interval/2)+interval;
        long session=app?snap.epoch:0;
        int at=app?snap.recorder.elapsed():0;
        int quality=app?(snap.recorder.recording()?snap.resolution:1080):0;
        boolean wide=app&&snap.wide, recording=app&&snap.recorder.recording();
        var encoder=recording?snap.recorder.encoder:null;
        int budget=recording?snap.captureBudget():-1;
        int epoch = svc.videoEpoch();
        boolean hd=svc.hd;
        boolean smooth=!app&&hd&&svc.settings.smoothCalls;
        if(!smooth||lastEpoch!=epoch){rate.reset();lastEpoch=epoch;}
        int zoom=app?snap.zoom:1;
        int cap=Math.min(smooth?rate.height():1080,svc.networkHeight());
        if(!app&&hd&&svc.networkHeight()<1080)next=Math.max(next,now+(svc.networkHeight()<=480?33333333L:16666667L));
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
            int factor = encoder!=null?1:Math.max(1, mc.getWindow().getHeight() / (app ? quality : hd ? cap : portrait ? 1080 : 720));
            Screenshot.takeScreenshot(mc.getMainRenderTarget(), factor, image ->
                CompletableFuture.supplyAsync(() -> app ? snapFrame(image,ticket,quality,wide,budget,zoom,encoder,at) : encode(image, ticket, portrait, hd, cap)).whenComplete((frame, failure) ->
                    mc.execute(() -> {
                        if (ticket != serial) return;
                        busy = false;
                        if(frame==null&&encoder!=null&&snap.recorder.encoder==encoder){
                            snap.recorder.cancel();snap.free=false;
                            snap.notice="H.264 fehlgeschlagen";
                            snap.settings.put("jpegOnly",true);
                            return;
                        }
                        if (frame != null && allowed(mc, svc)) {
                            if(encoder!=null)snap.recorder.encoded(encoder);
                            else if(app)snap.capture(session,frame.data,frame.preview,at);
                            else {
                                // 32 Mbit/s JPEG budget, never queue stale frames.
                                if(smooth)rate.sample(System.nanoTime()-now,frame.data.length);
                                if(hd)next=Math.max(next,now+frame.data.length*250L);
                                svc.publishFrame(epoch, frame.preview, frame.data);
                            }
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

    /**
     * The shared gameplay of a call: as many frames as the line and the PC carry (up to 60 a second), each shrunk
     * cleanly to the size {@link de.testo.packmixer.phone.ui.LiveControl} chose. Several frames are made at the
     * same time on the phone's video threads; the game thread only starts the copy on the graphics card.
     */
    private void callFrame(Minecraft mc, DeltaTracker delta, FaceTimeService svc, long now, boolean extra, CameraType view) {
        var live = svc.live;
        if (inFlight >= live.threads()) {
            if (now - flightSince < 2_000_000_000L) return;
            inFlight = 0; // a frame got lost on the way: start again
        }
        int epoch = svc.videoEpoch();
        if (lastEpoch != epoch) { live.reset(); lastEpoch = epoch; published = serial; }
        boolean portrait = svc.frontView;
        var target = mc.getMainRenderTarget();
        int sw = target.width, sh = target.height;
        int a = portrait ? 9 : 16, b = portrait ? 16 : 9;
        int cropH = Math.min(sh, sw * b / a), cropW = cropH * a / b;
        if (cropW < 16 || cropH < 16) return;
        boolean auto = svc.settings.smoothCalls;
        live.decide(svc.videoRate(), Math.min(1080, cropH), portrait, auto ? 0 : Math.min(1080, cropH), now);
        long interval = live.interval();
        // 1.21.11 draws the world a second time for the selfie view: at most 30 of those a second, the game stays smooth
        if (extra) interval = Math.max(interval, 33_333_333L);
        next = Math.max(next, now - interval / 2) + interval;
        int targetH = live.height();
        float quality = live.quality();
        long ticket = ++serial;
        if (inFlight == 0) flightSince = now;
        inFlight++;
        CameraType saved = mc.options.getCameraType();
        try {
            // A second pass only for the selfie view. Restore camera before the player's normal render.
            if (extra) {
                inFrontPass = true;
                mc.options.setCameraType(view);
                mc.gameRenderer.updateCamera(delta);
                mc.gameRenderer.renderLevel(delta);
            }
            boolean started = false;
            if (!gpuFailed) {
                try {
                    int x0 = (sw - cropW) / 2, y0 = (sh - cropH) / 2;
                    started = ScreenGrab.grab(target, y0, cropH, raw -> {
                        if (raw == null) { gpuFailed = true; landed(mc, svc, epoch, ticket, null, portrait); return; }
                        CompletableFuture.supplyAsync(() -> {
                            try {
                                long t0 = System.nanoTime();
                                return timed(Photo.liveFromGpu("live-l-" + ticket, raw.rgba(), raw.width(), x0, cropW, raw.height(), portrait, targetH, quality,
                                        de.testo.packmixer.phone.net.VideoPackets.LIMIT), t0);
                            } finally { ScreenGrab.recycle(raw.rgba()); }
                        }, live.pool()).whenComplete((frame, failure) -> mc.execute(() -> landed(mc, svc, epoch, ticket, frame, portrait)));
                    });
                } catch (RuntimeException | LinkageError e) {
                    gpuFailed = true; // this graphics setup cannot do it: Minecraft's screenshot from now on
                    ScreenGrab.lastError = "grab: " + e;
                }
            }
            if (!started) {
                int factor = Math.max(1, cropH / Math.max(1, targetH));
                Screenshot.takeScreenshot(target, factor, image ->
                    CompletableFuture.supplyAsync(() -> {
                        try (image) {
                            long t0 = System.nanoTime();
                            return timed(Photo.live("live-l-" + ticket, image::getPixel, image.getWidth(), image.getHeight(), portrait, targetH, quality,
                                    de.testo.packmixer.phone.net.VideoPackets.LIMIT), t0);
                        }
                    }, live.pool()).whenComplete((frame, failure) -> mc.execute(() -> landed(mc, svc, epoch, ticket, frame, portrait))));
            }
        } catch (RuntimeException failure) {
            inFlight = Math.max(0, inFlight - 1);
            svc.changeCamera(false, false);
        } finally {
            if (extra) {
                inFrontPass = false;
                mc.options.setCameraType(saved);
                mc.gameRenderer.updateCamera(delta);
            }
        }
    }

    private record Timed(Photo.Live live, long encodeNanos) {}

    private static Timed timed(Photo.Live live, long t0) {
        return live == null ? null : new Timed(live, Math.max(0, System.nanoTime() - t0));
    }

    /** A call frame is ready (game thread): only send it when no newer one went out already. */
    private void landed(Minecraft mc, FaceTimeService svc, int epoch, long ticket, Timed frame, boolean portrait) {
        inFlight = Math.max(0, inFlight - 1);
        if (frame == null || ticket <= published || epoch != svc.videoEpoch() || !allowed(mc, svc)) return;
        published = ticket;
        var l = frame.live();
        svc.live.sample(l.height(), portrait, l.quality(), l.jpeg().length, l.prepNanos(), frame.encodeNanos());
        svc.publishFrame(epoch, l.preview(), l.jpeg());
    }

    private static Frame snapFrame(NativeImage img,long ticket,int height,boolean wide,int budget,int zoom,de.testo.packmixer.phone.snap.SnapAvc.Writer encoder,int at) {
        try(img){
            int xUnits=wide?16:9, yUnits=wide?9:16;
            int srcH=Math.max(1, Math.min(img.getHeight(),img.getWidth()*yUnits/xUnits)/zoom);
            int srcW=Math.max(1,srcH*xUnits/yUnits);
            // Avoid repeated full-size JPEG passes when the byte cap is small.
            int target=budget<0?height:Math.min(height,(int)Math.sqrt(budget*6.5*yUnits/xUnits));
            int h=Math.min(srcH,target), w=Math.max(1,h*xUnits/yUnits);
            if(encoder!=null){w=wide?1280:720;h=wide?720:1280;}
            // cut out, then shrink with the area filter (clean edges instead of skipped pixels)
            int ox=(img.getWidth()-srcW)/2, oy=(img.getHeight()-srcH)/2;
            int[] crop=new int[srcW*srcH];
            for(int y=0;y<srcH;y++)for(int x=0;x<srcW;x++)crop[y*srcW+x]=img.getPixel(ox+x,oy+y);
            int[] px=Photo.scale(crop,srcW,srcH,w,h);
            if(encoder!=null){
                try{encoder.write(at,px);return new Frame(null,null);}
                catch(java.io.IOException e){return null;}
            }
            byte[] data=budget>=0?de.testo.packmixer.phone.snap.SnapMedia.videoFrame(px,w,h,budget):Photo.still(px,w,h,w,h);
            if(data==null)return null;
            // Keep the uncompressed camera preview instead of decoding our own JPEG.
            int step=h>=1000?2:1, pw=Math.max(1,w/step),ph=Math.max(1,h/step);
            int[] preview=step==1?px:new int[pw*ph];
            for(int y=0;y<ph;y++)for(int x=0;x<pw;x++)
                preview[y*pw+x]=px[y*step*w+x*step]|0xff000000;
            return new Frame(new Photo("live-s-"+ticket,pw,ph,preview),data);
        }
    }
    private record Frame(Photo preview, byte[] data) {}
    private static Frame encode(NativeImage img, long ticket, boolean portrait, boolean hd,int cap) {
        try (img) {
            if(hd){
                var live=Photo.live("live-l-"+ticket,img::getPixel,img.getWidth(),img.getHeight(),portrait,cap);
                return live==null?null:new Frame(live.preview(),live.jpeg());
            }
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
            return new Frame(Photo.decode("live-l-" + ticket, data, 1920, 1080, 2), data);
        }
    }
}
