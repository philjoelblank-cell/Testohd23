package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.ui.*;
import java.util.*;
import java.nio.file.Files;
import java.util.concurrent.*;
import static de.testo.packmixer.phone.net.Json.*;

/** Only used by the headless client. Both accounts communicate through the real loopback server. */
public final class SnapRun {
    public SnapApp app;
    public SnapSession session;
    private SnapHub hub;
    private SnapLink peer;
    /** The Snap friend of the test (Luna). */
    public UUID peerId(){return peer==null?null:peer.self==null?null:UUID.fromString(peer.self);}
    public volatile String status="starting";
    public void start(PhoneUI ui,SnapSession s){
        if(!Boolean.getBoolean("testohd.autotest"))throw new IllegalStateException();
        app=ui.openSnap();session=s;
        Thread.startVirtualThread(()->{
            try{
                var root=Files.createTempDirectory("snap-tests");
                UUID a=s.phone.me().uuid,b=UUID.randomUUID();
                String key=SnapHub.provision(root,a,"CameraTest"),other=SnapHub.provision(root,b,"Luna");
                hub=new SnapHub(root,0);
                peer=new SnapLink(b,hub.local(),other,Runnable::run);
                var local=new SnapLink(a,hub.local(),key,s.main);
                local.exchange(Map.of("op","request","to",b.toString()),null,null);
                peer.exchange(Map.of("op","accept","to",a.toString()),null,null);
                peer.exchange(Map.of("op","profile","show",true,"text","Luna"),null,null);
                peer.exchange(Map.of("op","send","to",a.toString(),"type","text","text","Zeig mal dein Biom!"),null,null);
                s.main.execute(()->{s.connect(local);app.peer=b.toString();status="connected";});
            }catch(Exception e){status="failed";throw new IllegalStateException(e);}
        });
    }
    public void saveSend(String text){
        var m=Objects.requireNonNull(app.media);
        session.process(m::encode,bytes->{
            session.importMedia(m.type(),bytes);session.importMedia(m.type(),bytes);
            // Exercise a send alongside normal inbox polling.
            session.link.tick();
            session.send(peer.self,text,"",m,()->{
                Thread.startVirtualThread(()->{
                    try{
                        var state=parseObject(new String(peer.exchange(Map.of("op","sync"),null,null),java.nio.charset.StandardCharsets.UTF_8));
                        var item=list(state,"messages").getLast();
                        byte[] got=peer.exchange(Map.of("op","fetch","message",str(item,"id")),null,str(item,"hash"));
                        if(!Arrays.equals(got,bytes))throw new IllegalStateException();
                        peer.exchange(Map.of("op","read","to",session.link.self,"message",str(item,"id")),null,null);
                        status=m.type();
                    }catch(Exception e){status="failed";throw new IllegalStateException(e);}
                });
            });
        });
    }
    public void close(){
        if(session!=null&&session.link!=null){session.link.close();session.link=null;}
        if(peer!=null)peer.close();if(hub!=null)hub.close();
    }
}
