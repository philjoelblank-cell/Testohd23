package de.testo.packmixer.phone;

import de.testo.packmixer.phone.net.*;
import de.testo.packmixer.phone.audio.VoiceBackend;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.ui.Photo;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.util.function.BooleanSupplier;

public class PhoneCheck {
    static final Queue<Runnable> main = new ConcurrentLinkedQueue<>();
    static void require(boolean v, String msg) { if(!v) throw new AssertionError(msg); }
    static void waitUntil(BooleanSupplier ready, String name) throws Exception {
        long end = System.nanoTime() + 6_000_000_000L;
        while (!ready.getAsBoolean()) {
            require(System.nanoTime() < end, name);
            Runnable task = main.poll();
            if (task == null) Thread.sleep(3); else task.run();
        }
        System.out.println("OK " + name);
    }
    static FaceTimeService phone(String name) throws Exception {
        var voice = new VoiceBackend() {
            public boolean isAvailable() { return true; }
            public boolean isMicrophoneActive() { return true; }
            public Codec newCodec() { return new Codec() {
                public byte[] encode(short[] value) { return new byte[10]; }
                public short[] decode(byte[] encoded) { return new short[960]; }
                public void close() {}
            }; }
        };
        var service = new FaceTimeService(main::add, new Store(Files.createTempDirectory("testo-qa")), voice, new Relay.Memory(), q -> CompletableFuture.completedFuture(null));
        service.start(UUID.randomUUID(), name);
        return service;
    }
    static void done(String error) { require(error == null, error); }
    public static void main(String[] args) throws Exception {
        var bytes = new byte[VideoPackets.LIMIT];
        new Random(2).nextBytes(bytes);
        List<byte[]> parts = new ArrayList<>();
        VideoPackets.split(1, bytes, parts::add);
        Collections.reverse(parts);
        var rx = new VideoPackets();
        byte[] result = null;
        for (byte[] part : parts) {
            result = rx.receive(part);
            require(rx.receive(part) == null, "duplicate");
        }
        require(Arrays.equals(result,bytes), "fragments");
        require(rx.receive(new byte[2000]) == null, "size guard");
        System.out.println("OK reversed 240 kB frame, duplicates, size limit");
        int[] pixels = new Random(7).ints(1920*1080).toArray();
        if (args.length > 0) {
            var photo = javax.imageio.ImageIO.read(new java.io.File(args[0]));
            pixels=photo.getRGB(0,0,1920,1080,null,0,1920);
        }
        byte[] full = Photo.encodeScaled(pixels,1920,1080);
        Photo pic = Photo.decode("photo",full);
        require(pic.width==1920 && pic.height==1080,"full HD");
        require(Photo.decode("invalid",full,405,720,1)==null,"reject oversized frame");
        byte[] video = Photo.encodeVideo(pixels,405,720);
        Photo small = Photo.decode("video",video);
        require(video.length<=VideoPackets.LIMIT,"video size");
        System.out.println("OK photo "+pic.width+"x"+pic.height+" video "+small.width+"x"+small.height+" / "+video.length+" bytes");
        FaceTimeService.loopbackOnly=true;
        var a=phone("TestA");
        var b=phone("TestB");
        var c=phone("TestC");
        try {
            waitUntil(()->a.user(b.me().id)!=null && b.user(a.me().id)!=null,"directory");
            a.addContact("TestB",PhoneCheck::done);
            b.addContact("TestA",PhoneCheck::done);
            a.saveToGallery(full);
            a.saveToGallery(full);
            a.sendPhoto(b.me().id,full,"Test");
            waitUntil(()->b.gallery().size()==1,"photo received");
            require(a.gallery().size()==1 && a.gallery().get(0).taken,"gallery duplicates");
            require(Arrays.equals(b.galleryJpeg(b.gallery().get(0)),full),"photo unchanged");
            System.out.println("OK gallery deduplication, unchanged JPEG");
            waitUntil(()->a.user(c.me().id)!=null && b.user(c.me().id)!=null && c.user(a.me().id)!=null,"third contact");
            byte[] forward = b.galleryJpeg(b.gallery().get(0));
            b.sendPhoto(c.me().id,forward,"Weiterleitung 1");
            b.sendPhoto(c.me().id,forward,"Weiterleitung 2");
            b.sendPhoto(a.me().id,forward,"zurueck");
            a.sendPhoto(c.me().id,full,"nochmals");
            waitUntil(()->c.messages(b.me().id).size()==2 && c.messages(a.me().id).size()==1 && a.messages(b.me().id).size()==2,"forwarded to multiple recipients and returned");
            // big photos come as a file after the message: wait until every phone has fetched them
            waitUntil(()->java.util.stream.Stream.of(a,b,c).allMatch(s->s.chats().stream().allMatch(u->s.messages(u.id).stream().noneMatch(m->m.photoLoading))),"photos fetched");
            require(c.gallery().size()==1 && b.gallery().size()==1 && a.gallery().size()==1, "duplicate forwarded image");
            require(Arrays.equals(c.galleryJpeg(c.gallery().get(0)),full), "forwarded JPEG unchanged");
            System.out.println("OK all three galleries show one image, chat histories preserved");
            if (args.length > 0) new GalleryProof().render(a,b,c);
            c.tick();
            var restarted = new FaceTimeService(main::add, new Store(c.photoDir().getParent()), VoiceBackend.NONE,new Relay.Memory(), q -> CompletableFuture.completedFuture(null));
            restarted.start(c.me().uuid, "TestC");
            require(restarted.gallery().size()==1 && restarted.messages(b.me().id).size()==2 && restarted.messages(a.me().id).size()==1,"after restart");
            restarted.stop();
            System.out.println("OK after restart");
            a.startCall(b.me().id,PhoneCheck::done);
            waitUntil(()->b.callState()==FaceTimeService.CallState.INCOMING,"ringing");
            b.acceptCall();
            waitUntil(()->a.videoReady() && b.videoReady(),"video handshake");
            a.publishFrame(a.videoEpoch(),small,video);
            b.publishFrame(b.videoEpoch(),small,video);
            waitUntil(()->a.remoteFrame()!=null && b.remoteFrame()!=null,"two-way UDP images");
            require(Arrays.equals(a.remoteFrame().argb,small.argb),"decoded image");
            require(a.hd&&b.hd,"HD negotiation");
            byte[] hd=Photo.encodeHD(pixels,1920,1080);
            Photo big=Photo.decode("hd",hd,1920,1080,1);
            require(big!=null&&hd.length<=VideoPackets.LIMIT,"bounded HD");
            Thread.sleep(100);
            a.publishFrame(a.videoEpoch(),big,hd);
            b.publishFrame(b.videoEpoch(),big,hd);
            waitUntil(()->a.remoteFrame()!=null && b.remoteFrame()!=null && a.remoteFrame().width==big.width && b.remoteFrame().width==big.width,"two-way HD UDP");
            require(Arrays.equals(a.remoteFrame().argb,big.argb)&&Arrays.equals(b.remoteFrame().argb,big.argb),"decoded HD");
            System.out.println("OK HD "+big.width+"x"+big.height+" / "+hd.length+" bytes");
            int epoch=a.videoEpoch();
            a.changeCamera(false,true);
            a.publishFrame(epoch,small,video);
            require(a.localFrame()==null, "camera muted");
            a.endCall();
            waitUntil(()->b.callState()==FaceTimeService.CallState.IDLE,"hangup");
            require(a.remoteFrame()==null && b.remoteFrame()==null,"frames removed");
            System.out.println("OK stopped sharing and cleared both frames");
        } finally { a.stop(); b.stop(); c.stop(); }
        Relay.Memory.reset();
        StandaloneCheck.main(new String[0]);
    }
}
