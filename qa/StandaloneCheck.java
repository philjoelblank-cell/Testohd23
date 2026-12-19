package de.testo.packmixer.phone;

import de.testo.packmixer.phone.audio.*;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.net.Relay;
import de.testo.packmixer.phone.ui.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.util.function.Consumer;
import static de.testo.packmixer.phone.PhoneCheck.*;

public class StandaloneCheck {
    static class Device implements FaceTimeService.Device {
        Consumer<short[]> sink;
        final Queue<short[]> received = new ConcurrentLinkedQueue<>();
        public boolean open(Consumer<short[]> sink){this.sink=sink;return true;}
        public void close(){sink=null;}
        public void play(short[] pcm){received.add(pcm);}
    }
    static FaceTimeService create(String name,Device dev)throws Exception{
        var p=new FaceTimeService(PhoneCheck.main::add,new Store(Files.createTempDirectory("audio-test")),
            VoiceBackend.NONE,new Relay.Memory(),q->CompletableFuture.completedFuture(null),dev);
        p.start(UUID.randomUUID(),name);
        return p;
    }
    static short[] tone(int v){
        short[] frame=new short[960];
        Arrays.fill(frame,(short)v);
        return frame;
    }
    public static void main(String[] args)throws Exception{
        FaceTimeService.loopbackOnly=true;
        var left=new Device();var right=new Device();
        var a=create("Caller",left);var b=create("Answer",right);
        try{
            require(a.callsAvailable()&&a.snap.canMic()&&b.snap.canMic(),"phone without voice mod");
            require(new PhoneCodec().decode(new byte[15])==null,"invalid audio");
            waitUntil(()->a.user(b.me().id)!=null&&b.user(a.me().id)!=null,"directory");
            a.addContact("Answer",PhoneCheck::done);b.addContact("Caller",PhoneCheck::done);
            a.startCall(b.me().id,PhoneCheck::done);
            waitUntil(()->b.callState()==FaceTimeService.CallState.INCOMING,"ringing without SVC");
            require(left.sink==null&&right.sink==null,"no input while ringing");
            b.acceptCall();
            waitUntil(()->a.videoReady()&&b.videoReady()&&left.sink!=null&&right.sink!=null,"connected without SVC");
            require(!b.snap.canMic(),"exclude Snap in call");
            left.sink.accept(tone(720));right.sink.accept(tone(-450));
            waitUntil(()->!left.received.isEmpty()&&!right.received.isEmpty(),"two-way phone audio");
            require(Arrays.equals(left.received.poll(),tone(-450))&&Arrays.equals(right.received.poll(),tone(720)),"voice samples");
            var old=left.sink;
            a.togglePhoneMic();
            require(left.sink==null&&a.micMuted,"mute releases device");
            old.accept(tone(3));
            a.togglePhoneMic();
            old.accept(tone(4));
            left.sink.accept(tone(111));
            waitUntil(()->!right.received.isEmpty(),"unmute");
            require(Arrays.equals(right.received.poll(),tone(111)),"no stale audio");
            a.endCall();
            waitUntil(()->b.callState()==FaceTimeService.CallState.IDLE,"hangup");
            require(left.sink==null&&right.sink==null&&a.snap.canMic(),"release microphone");
            var ui=new PhoneUI(a);
            var app=ui.openSnap();
            app.go(SnapApp.Page.CAMERA);
            a.snap.jpeg=Photo.encode(new int[160*90],160,90,160,90,.8f);
            a.snap.captured=System.nanoTime();
            app.selectVideo();app.cameraButton();
            require(a.snap.recorder.recording()&&a.snap.recorder.seconds()==120&&app.walkHint().contains("Linksklick zum Beenden"),"two minute HUD");
            a.snap.recorder.frame(0,a.snap.jpeg,12<<20);
            app.shutter();
            require(!a.snap.recorder.recording()&&app.media!=null&&app.page==SnapApp.Page.VIEW,"click to finish");
            System.out.println("STANDALONE PASS voice, mute, hangup and manual stop");
        }finally{a.stop();b.stop();}
    }
}