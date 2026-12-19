package de.testo.packmixer.phone.snap;

import java.nio.file.*;
import java.util.*;
import static de.testo.packmixer.phone.net.Json.*;
import de.testo.packmixer.phone.ui.Photo;
import static java.nio.charset.StandardCharsets.UTF_8;

public class SnapCheck {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("Check "+checks); checks++;}
    interface Operation {void perform() throws Exception;}
    static void denied(Operation run)throws Exception{
        try{run.perform();throw new AssertionError("Permission granted");}catch(IllegalStateException|IllegalArgumentException expected){checks++;}
    }
    static Map<String,Object> call(SnapLink link, Map<String,Object> request,byte[] body)throws Exception{
        return parseObject(new String(link.exchange(request,body,null),UTF_8));
    }
    static Map<String,Object> op(SnapLink link,String name,String to)throws Exception{
        return call(link,Map.of("op",name,"to",to),null);
    }
    public static void main(String[] args)throws Exception{
        byte[] image=Photo.encode(new int[320*180],320,180,320,180,.94f);
        var r=new SnapMedia.Recorder();
        class Source implements SnapMedia.Recorder.LocalInput {
            java.util.function.Consumer<short[]> sink;
            boolean available=true,closed;
            public boolean start(java.util.function.Consumer<short[]> target){sink=target;return available;}
            public void stop(){closed=true;}
        }
        var first=new Source();
        check(r.beginLocal(false,first)&&r.local());
        r.frame(0,image,SnapMedia.MAX);
        first.sink.accept(new short[]{1234,-1234});
        byte[] sound=r.finish().sound();
        check(first.closed&&!r.local()&&sound[sound.length-4]==(byte)1234);
        var second=new Source();
        check(r.beginLocal(true,second));
        first.sink.accept(new short[]{567});
        denied(()->r.finish());
        check(second.closed);
        var absent=new Source();
        absent.available=false;
        check(!r.beginLocal(true,absent)&&absent.closed&&!r.recording());
        var aborted=new Source();
        check(r.beginLocal(true,aborted));
        r.cancel();
        check(aborted.closed&&!r.mic());
        var changed=new Source();
        check(r.beginLocal(true,changed));
        short[] unexpected={12};
        check(r.route(unexpected,()->true)&&unexpected[0]==0&&!r.done());
        check(r.route(new short[]{5},()->false)&&r.done());
        denied(()->r.finish());
        check(changed.closed);
        var speech=new Source();
        check(r.beginLocal(true,speech));
        speech.sink.accept(new short[]{42});
        check(r.finish().voice()&&speech.closed);
        System.out.println("Private Snap microphone PASS");
        denied(()->r.begin(true,false,true,false));
        denied(()->r.begin(false,true,false,false));
        denied(()->r.begin(false,true,true,true));
        r.begin(false,false,false,false);
        short[] pcm={123,-400,88};
        check(!r.route(pcm,()->true)&&pcm[0]==123);
        r.frame(0,image,1000000);Thread.sleep(23);r.frame(20,image,1000000);
        var silent=r.finish();
        check(silent.sound().length==0 && silent.index(21)==1);
        r.begin(true,true,true,false);
        check(r.route(pcm,()->Arrays.equals(pcm,new short[3])));
        var voice=r.finish();
        check(voice.sound()[voice.sound().length-6]==123);
        check(!r.route(new short[]{5},()->true));
        r.begin(false,true,true,false);r.frame(0,image,SnapMedia.MAX);
        r.route(new short[]{42},()->false);
        denied(r::finish);check(!r.mic());
        r.begin(false,true,true,false);r.cancel();check(!r.mic()&&!r.recording());
        r.begin(false,true,true,false);r.frame(0,image,SnapMedia.MAX);denied(r::finish);
        r.begin(false,true,true,false);r.frame(0,image,SnapMedia.MAX);
        short[] tone=new short[4800];Arrays.fill(tone,(short)421);
        r.route(tone,()->true);var video=r.finish();
        check(video.sound().length>=9600 && video.cut(20,60,true).sound().length==0 && video.cut(20,60,false).sound().length==3840);
        Path dir=Files.createTempDirectory("snap-check");
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID();
        String ka=SnapHub.provision(dir,a,"Alpha"),kb=SnapHub.provision(dir,b,"Beta"),kc=SnapHub.provision(dir,c,"Gamma");
        check(!Files.readString(dir.resolve("keys.json")).contains(ka));
        denied(()->new SnapLink(a,"http://example.org/snap",ka,Runnable::run));
        String last="";
        try(var hub=new SnapHub(dir,0);
            var x=new SnapLink(a,hub.local(),ka,Runnable::run);
            var y=new SnapLink(b,hub.local(),kb,Runnable::run);
            var z=new SnapLink(c,hub.local(),kc,Runnable::run);
            var wrong=new SnapLink(a,hub.local(),kc,Runnable::run)){
            denied(()->op(wrong,"sync",""));
            check(y.self.equals(call(x,Map.of("op","find","text","beta"),null).get("id")));
            check(y.self.equals(call(x,Map.of("op","find","text",y.self),null).get("id")));
            var send=Map.<String,Object>of("op","send","to",y.self,"type","photo");
            denied(()->call(x,send,image));
            op(x,"request",y.self);op(y,"remove",x.self);
            denied(()->op(y,"accept",x.self));
            op(x,"request",y.self);denied(()->call(x,send,image));
            op(y,"accept",x.self);
            check(!bool(list(op(x,"sync",""),"contacts").getFirst(),"online"));
            call(y,Map.of("op","profile","show",true,"text","Hi"),null);
            check(bool(list(op(x,"sync",""),"contacts").getFirst(),"online"));
            y.close();
            for(var media:List.of(SnapMedia.photo(image),silent,video,voice)){
                byte[] raw=media.encode();
                var result=call(x,Map.of("op","send","type",media.type(),"to",y.self),raw);
                var m=list(result,"messages").getLast();last=str(m,"id");
                var req=Map.<String,Object>of("op","fetch","message",last);
                denied(()->z.exchange(req,null,null));
                check(!bool(m,"delivered")&&!bool(m,"read"));
            }
            call(x,Map.of("op","send","to",y.self,"type","text","text","Hey ☀","reply",last),null);
        }
        try(var hub=new SnapHub(dir,0);var x=new SnapLink(a,hub.local(),ka,Runnable::run);
            var y=new SnapLink(b,hub.local(),kb,Runnable::run)){
            var inbox=list(op(y,"sync",""),"messages");check(inbox.size()==5);
            check(last.equals(inbox.getLast().get("reply")));
            for(var m:inbox.subList(0,4)){
                byte[] bytes=y.exchange(Map.of("op","fetch","message",str(m,"id")),null,str(m,"hash"));
                var media=SnapMedia.parse(str(m,"type"),bytes);check(Arrays.equals(bytes,media.encode()));
            }
            call(y,Map.of("op","sync","ack",num(inbox.getLast(),"ts")),null);
            call(y,Map.of("op","read","message",last,"to",x.self),null);
            var out=list(op(x,"sync",""),"messages");check(bool(out.getFirst(),"read")&&bool(out.getLast(),"delivered"));
            var tasks=new java.util.concurrent.LinkedBlockingQueue<Runnable>();
            try(var sender=new SnapLink(a,hub.local(),ka,tasks::add)){
                boolean[] sent={false};
                sender.tick();
                check(sender.busy);
                sender.request(Map.of("op","send","to",y.self,"type","video"),video.encode(),()->sent[0]=true);
                for(int i=0;i<2;i++){
                    var task=tasks.poll(5,java.util.concurrent.TimeUnit.SECONDS);
                    check(task!=null);task.run();
                }
                check(sent[0]&&!sender.busy);
                var after=list(op(y,"sync",""),"messages");
                check(after.size()==6&&"video".equals(after.getLast().get("type")));
            }
            call(y,Map.of("op","report","to",x.self,"text","Test"),null);op(y,"block",x.self);
            check(list(op(x,"sync",""),"messages").isEmpty());
            String ref=last;
            denied(()->call(x,Map.of("op","fetch","message",ref),null));
            denied(()->op(x,"request",y.self));
            op(y,"unblock",x.self);op(x,"request",y.self);
        }
        try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
        System.out.println("Snap PASS "+checks+" checks, three accounts, offline delivery and restart, synthetic audio");
    }
}
