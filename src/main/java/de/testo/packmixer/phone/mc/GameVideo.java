package de.testo.packmixer.phone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.ui.Photo;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import java.util.concurrent.CompletableFuture;

/** A portrait from the world pass, before HUD, messages, the phone or inventory are drawn. */
final class GameVideo {
    private CameraType restore;
    private boolean busy;
    private long next, serial;
    private final Photo.LiveRate rate=new Photo.LiveRate();
    private int lastEpoch=-1;
    private static boolean allowed(Minecraft mc, FaceTimeService svc) {
        return PhoneClient.enabled() && ((svc.videoReady() && svc.shareVideo) ||
                (svc.snap!=null && svc.snap.camera && (mc.gui.screen() instanceof PhoneScreen || svc.snap.free && mc.gui.screen()==null) && svc.callState()==FaceTimeService.CallState.IDLE)) && mc.level != null
            && mc.player != null && mc.player.isAlive() && mc.getCameraEntity() == mc.player
            && mc.gui.overlay() == null && (mc.gui.screen() == null || mc.gui.screen() instanceof PhoneScreen)
            && (mc.isWindowActive() || Boolean.getBoolean("testohd.autotest")) && !HudHide.hidden(mc);
    }
    // 26.x extracts the frame before rendering. Change perspective only while the
    // focused phone controls the camera. Never re-enter the renderer.
    void prepare(Minecraft mc, FaceTimeService svc) {
        if (allowed(mc,svc) && (mc.gui.screen() instanceof PhoneScreen || svc.snap!=null&&svc.snap.free)) {
            if (restore == null) restore=mc.options.getCameraType();
            boolean front = svc.snap!=null && svc.snap.camera ? svc.snap.front : svc.frontView;
            CameraType view=front?CameraType.THIRD_PERSON_FRONT:CameraType.FIRST_PERSON;
            if(mc.options.getCameraType()!=view)mc.options.setCameraType(view);
        } else restore(mc);
    }
    void restore(Minecraft mc) {
        if (restore!=null) {mc.options.setCameraType(restore);restore=null;}
    }
    void world(Minecraft mc,FaceTimeService svc) {
        if(!allowed(mc,svc))return;
        var snap=svc.snap;
        boolean app=snap!=null && snap.camera && svc.callState()==FaceTimeService.CallState.IDLE;
        if(app && mc.options.getCameraType()!=(snap.front?CameraType.THIRD_PERSON_FRONT:CameraType.FIRST_PERSON))return;
        long now = System.nanoTime();
        if (now < next) return;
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
        boolean portrait = mc.options.getCameraType()==CameraType.THIRD_PERSON_FRONT;
        try {
            int factor = encoder!=null?1:Math.max(1, mc.getWindow().getHeight() / (app ? quality : hd ? cap : portrait ? 1080 : 720));
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), factor, image ->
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
        }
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
            int[] px=new int[w*h];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)
                px[y*w+x]=img.getPixel((img.getWidth()-srcW)/2+x*srcW/w,(img.getHeight()-srcH)/2+y*srcH/h);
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
