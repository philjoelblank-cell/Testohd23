package de.testo.packmixer.phone;

import de.testo.packmixer.phone.audio.VoiceBackend;
import de.testo.packmixer.phone.net.Relay;
import de.testo.packmixer.phone.snap.SnapDirect;
import de.testo.packmixer.phone.snap.SnapMedia;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.ui.Photo;
import java.util.*;
import java.util.concurrent.*;
import static de.testo.packmixer.phone.net.Json.*;
import static de.testo.packmixer.phone.PhoneCheck.*;

/** Two separate phone profiles. No real directory, microphone or third-party account. */
public class InboxCheck {
    static String id(FaceTimeService p) { return p.me().uuid.toString(); }

    static boolean relation(FaceTimeService p, String other, String value) {
        return list(p.snap.link.state, "contacts").stream()
            .anyMatch(m -> other.equals(m.get("id")) && value.equals(m.get("relation")));
    }

    static List<Map<String,Object>> messages(FaceTimeService p) {
        return list(p.snap.link.state, "messages");
    }

    static void send(FaceTimeService a, FaceTimeService b, String type, byte[] payload) throws Exception {
        int count = messages(b).size();
        String caption = "Nachricht " + count;
        a.snap.link.request(Map.of("op","send","to",id(b),"type",type,"text",caption,"reply",""),payload,null);
        waitUntil(() -> !a.snap.link.busy && messages(b).size() == count+1 && messages(a).size() == count+1,
            "direct " + type + " received");
        var msg = messages(b).getLast();
        require(caption.equals(msg.get("text")) && type.equals(msg.get("type")), "wrong message");
        if (payload != null) {
            var bytes = new CompletableFuture<byte[]>();
            b.snap.link.fetch(msg, bytes::complete);
            waitUntil(bytes::isDone, type + " loaded " + payload.length + " bytes");
            require(Arrays.equals(bytes.join(), payload), "media changed");
        }
    }

    public static void main(String[] args) throws Exception {
        Relay.Memory.reset();
        var a = phone("InboxA");
        var b = phone("InboxB");
        FaceTimeService next = null;
        try {
            require(a.snap.link instanceof SnapDirect && b.snap.link instanceof SnapDirect, "missing inbox");
            waitUntil(() -> a.user(b.me().id)!=null && b.user(a.me().id)!=null, "directory");
            a.addContact("InboxB", PhoneCheck::done);
            b.addContact("InboxA", PhoneCheck::done);
            String first = id(a), second = id(b);
            a.snap.link.request(Map.of("op","request","to",second),null,null);
            waitUntil(() -> relation(b,first,"request") && relation(a,second,"sent"), "friend request");
            b.snap.link.request(Map.of("op","accept","to",first),null,null);
            waitUntil(() -> relation(a,second,"friends") && relation(b,first,"friends"), "mutual confirmation");
            send(a,b,"text",null);
            byte[] jpg = Photo.encode(new Random(17).ints(640*360).toArray(),640,360,640,360,.9f);
            send(b,a,"photo",jpg);
            send(a,b,"voice",new SnapMedia("voice",100,List.of(),new byte[9600]).encode());
            var frames = new ArrayList<SnapMedia.Frame>();
            for(int i=0;i<20;i++) frames.add(new SnapMedia.Frame(i*50,jpg));
            byte[] clip = new SnapMedia("video",1000,frames,new byte[96000]).encode();
            require(clip.length>1800000,"expected at least three parts");
            send(a,b,"video",clip);
            var uuid = b.me().uuid;
            var root = b.photoDir().getParent();
            b.tick();
            b.stop();
            a.user(b.me().id).online=false;
            a.sendMessage(b.me().id,"offline SMS");
            a.sendPhoto(b.me().id,jpg,"offline Foto");
            var out=a.messages(b.me().id);
            require(out.size()==2 && out.stream().allMatch(m->m.pending),"early receipt");
            for(var m:out){
                m.sentAt-=2*86400000L;
                m.lastAttempt-=2*86400000L;
                m.nextSend=System.currentTimeMillis()+3600000L;
            }
            a.tick();
            require(out.stream().allMatch(m->m.pending&&!m.failed),"expired before seven days");
            a.snap.link.request(Map.of("op","send","to",second,"text","offline","type","text","reply",""),null,null);
            waitUntil(() -> !a.snap.link.busy && messages(a).size()==5 && !bool(messages(a).getLast(),"queued"), "sent while offline");
            a.snap.link.request(Map.of("op","send","to",second,"text","offline film","type","video","reply",""),clip,null);
            waitUntil(()->messages(a).size()==6&&!bool(messages(a).getLast(),"queued"),"multipart video sent while offline");
            var resumed = new FaceTimeService(PhoneCheck.main::add, new Store(root), VoiceBackend.NONE,
                new Relay.Memory(), q -> CompletableFuture.completedFuture(null));
            next = resumed;
            resumed.start(uuid,"InboxB");
            waitUntil(() -> messages(resumed).size()==6 && messages(resumed).stream().anyMatch(m->"offline".equals(m.get("text"))),
                "offline message and history after restart");
            waitUntil(()->resumed.messages(a.me().id).size()==2 && out.stream().noneMatch(m->m.pending)
                && bool(messages(a).get(4),"delivered") && bool(messages(a).get(5),"delivered"),"offline SMS, photo and Snap receipts");
            require(resumed.gallery().stream().anyMatch(g->Arrays.equals(jpg,resumed.galleryJpeg(g))),"offline photo changed");
            require(relation(resumed,first,"friends"), "lost friendship");
            var bytes = new CompletableFuture<byte[]>();
            resumed.snap.link.fetch(messages(resumed).get(3),bytes::complete);
            waitUntil(bytes::isDone,"cached clip after restart");
            require(Arrays.equals(clip,bytes.join()),"reopened clip differs");
            var later=new CompletableFuture<byte[]>();
            resumed.snap.link.fetch(messages(resumed).stream().filter(m->"offline film".equals(m.get("text"))).findFirst().orElseThrow(),later::complete);
            waitUntil(later::isDone,"offline video at main menu without joining a world");
            require(Arrays.equals(clip,later.join()),"changed offline video");
            waitUntil(()->bool(messages(a).getLast(),"delivered"),"delivery confirmed");
            var c=phone("InboxC");
            try {
                waitUntil(()->a.user(c.me().id)!=null&&c.user(a.me().id)!=null,"third profile");
                a.addContact("InboxC",PhoneCheck::done);
                c.addContact("InboxA",PhoneCheck::done);
                a.snap.link.request(Map.of("op","request","to",id(c)),null,null);
                waitUntil(()->relation(c,first,"request")&&relation(a,id(c),"sent"),"third request");
                c.snap.link.request(Map.of("op","accept","to",first),null,null);
                waitUntil(()->relation(a,id(c),"friends")&&relation(c,first,"friends"),"third confirmation");
                var ui=new de.testo.packmixer.phone.ui.PhoneUI(a);
                var app=ui.openSnap();
                var g=new GalleryProof();g.g.setClip(0,0,500,500);
                app.show(SnapMedia.photo(jpg));
                java.util.function.BiConsumer<Integer,Integer> tap=(x,y)->{
                    ui.render(g,170,310,-1,-1,System.currentTimeMillis()+500);
                    ui.click(x+5,y+5,170,310);
                };
                tap.accept(120,262);
                tap.accept(80,55);
                tap.accept(80,55);
                tap.accept(80,270);
                tap.accept(80,86);
                tap.accept(80,86);
                require(!a.snap.busy&&!a.snap.link.busy&&messages(a).size()==6,"selection sent prematurely");
                tap.accept(80,55);
                tap.accept(80,270);
                waitUntil(()->messages(c).size()==1&&messages(resumed).size()==7&&messages(a).size()==8,"multi delivery");
                var one=messages(a).get(6);var two=messages(a).get(7);
                require(!one.get("id").equals(two.get("id"))&&one.get("asset").equals(two.get("asset")),"shared local file, independent ids");
                require(messages(c).getFirst().get("hash").equals(messages(resumed).getLast().get("hash")),"different media");
                var local=new CompletableFuture<byte[]>();
                a.snap.link.fetch(two,local::complete);
                waitUntil(local::isDone,"shared outgoing media");
                require(Arrays.equals(local.join(),jpg),"changed shared file");
                app.show(SnapMedia.photo(jpg));
                tap.accept(120,262);
                tap.accept(80,55);
                tap.accept(80,86);
                tap.accept(80,270);
                waitUntil(()->messages(c).size()+messages(resumed).size()==9,"one remaining recipient");
                require(messages(a).size()==9,"deselected friend still included");
                waitUntil(()->!a.snap.link.busy&&!bool(messages(a).getLast(),"queued"),"queue clear");
                app.peer=second;app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CHAT);
                for(int i=0;i<3;i++)ui.render(g,170,310,-1,-1,System.currentTimeMillis()+500);
                tap.accept(65,195);
                app.peer=id(c);app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CHAT);
                var barrier=new CompletableFuture<byte[]>();
                a.snap.link.fetch(two,barrier::complete);
                waitUntil(barrier::isDone,"chat switch barrier");
                require(!a.snap.busy&&app.page==de.testo.packmixer.phone.ui.SnapApp.Page.CHAT,"stale media");
                app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CAMERA);
                for(int i=0;i<8;i++)ui.scroll(75,90,1);
                require(a.snap.zoom==4,"zoom upper bound");
                ui.scroll(75,90,-1);require(a.snap.zoom==3,"zoom out");
                app.go(de.testo.packmixer.phone.ui.SnapApp.Page.HOME);
                require(a.snap.zoom==1,"zoom reset");
                int initial=messages(c).size();
                c.snap.maxMiB=4;
                a.snap.link.request(Map.of("op","send","to",id(c),"text","","type","video","reply",""),clip,null);
                waitUntil(()->messages(a).size()==10&&bool(messages(a).getLast(),"oversize"),"size rejection visible");
                require(messages(c).size()==initial,"oversized video accepted");
                String token=str(list(c.snap.link.state,"contacts").stream().filter(x->first.equals(x.get("id"))).findFirst().get(),"nonce");
                String hash=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(jpg));
                for(int i=0;i<5;i++){
                    var packet=new HashMap<String,Object>(Map.of("id",UUID.randomUUID().toString(),"op","send","to",id(c),"type","photo","nonce",token,"hash",hash,"part",0,"count",1,"text","","reply",""));
                    packet.put("data",Base64.getEncoder().encodeToString(jpg));
                    ((SnapDirect)c.snap.link).receive(c.user(a.me().id),packet);
                }
                waitUntil(()->messages(c).size()==initial+5,"five simultaneous photos");
                waitUntil(()->list(a.snap.link.state,"contacts").stream().anyMatch(x->second.equals(x.get("id"))&&num(x,"streak")==1),"mutual streak");
                System.out.println("MULTI PASS");
            } finally {c.stop();}
            System.out.println("INBOX PASS");
        } finally {
            a.stop();
            if (next!=null) next.stop();
            else if (!b.snap.link.closed) b.stop();
        }
    }
}
