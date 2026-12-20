package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.ui.Photo;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.*;
import static de.testo.packmixer.phone.net.Json.*;

/** One Minecraft profile. Storage and credentials are independent of launcher instance. */
public final class SnapSession {
    public final FaceTimeService phone;
    public final SnapMedia.Recorder recorder=new SnapMedia.Recorder();
    public final SnapMedia.Player player=new SnapMedia.Player();
    public final Executor main;
    private final ExecutorService work=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Snap media");t.setDaemon(true);return t;});
    private final Store disk;
    public final Map<String,Object> settings;
    public SnapLink link;
    public volatile String notice="";
    public Consumer<String> notify=s->{};
    public boolean free, wide, light, autoSave, front, camera, busy;
    public int zoom=1;
    public int resolution,fps,maxMiB,quota;
    public long epoch;
    public Photo live;
    public byte[] jpeg;
    public long captured;
    private final Set<String> seen=new HashSet<>();
    private final Set<String> remembered=new HashSet<>();
    private final ArrayDeque<Map<String,Object>> downloads=new ArrayDeque<>();
    public record Media(String sha,String type,long time,long size){}
    public volatile List<Media> library=List.of();
    public SnapSession(FaceTimeService svc,Executor main,Path root){
        phone=svc;this.main=main;disk=new Store(root);
        settings=disk.read("options.json");
        wide=bool(settings,"wide");light=bool(settings,"light");autoSave=bool(settings,"autosave");
        resolution=option("height",720,480,1080);fps=option("captureFps",120,15,120);
        quota=option("quota",128,32,1024);
        maxMiB=option("limit",48,4,Math.min(48,quota));
        if(!settings.containsKey("captureFps")&&maxMiB==12)maxMiB=Math.min(48,quota);
        var auth=disk.read("connection.json");
        if(!auth.isEmpty())try{
            connect(new SnapLink(phone.me().uuid,str(auth,"url"),str(auth,"token"),main));
        }catch(Exception e){notice="Zugang prüfen";}
        work.execute(this::scan);
    }
    public void usePhoneInbox(){
        if(link==null&&!Files.exists(disk.dir().resolve("connection.json")))
            connect(new SnapDirect(this,disk));
    }
    public void connect(SnapLink api){
        if(link!=null)link.close();
        if(!(api instanceof SnapDirect))maxMiB=Math.min(maxMiB,16);
        link=api;link.onUpdate=this::update;
    }
    private int option(String key,int fallback,int min,int max){return settings.containsKey(key)?Math.clamp(num(settings,key),min,max):fallback;}
    public void save(){
        settings.remove("seconds");settings.putAll(Map.of("wide",wide,"light",light,"autosave",autoSave,"height",resolution,"captureFps",fps,"limit",maxMiB,"quota",quota));
        var copy=Map.copyOf(settings);work.execute(()->disk.write("options.json",copy,true));
    }
    public void tick(){
        if(link==null)return;
        if(!link.busy&&!downloads.isEmpty()){
            var m=downloads.removeFirst();
            if(autoSave && !has(str(m,"hash")) && num(m,"size")<=maxMiB*1048576L)
                link.fetch(m,data->importMedia(str(m,"type"),data));
        }
        link.tick();
    }
    private void update(Map<String,Object> data){
        for(var c:list(data,"contacts"))if("friends".equals(c.get("relation"))&&remembered.add(str(c,"id")))
            phone.snapContact(UUID.fromString(str(c,"id")),str(c,"name"));
        String last=null;
        for(var m:list(data,"messages")){
            if(!link.self.equals(m.get("to"))||!seen.add(str(m,"id")))continue;
            if(!bool(m,"read"))last="Neuer Snap";
            if(autoSave&&!"text".equals(m.get("type"))&&!bool(settings,"removed-"+str(m,"hash"))&&downloads.size()<50)
                downloads.add(m);
        }
        if(last!=null)notify.accept(last);
    }
    public boolean canMic(){
        if(phone.callState()!=FaceTimeService.CallState.IDLE)return false;
        return phone.snapMicAvailable();
    }
    public int recordingFps(){
        return recorder.encoder==null?recorder.target(fps):Math.min(60,fps);
    }
    public int captureBudget(){
        return Math.clamp(maxMiB*1024,12000,49152);
    }
    public boolean start(boolean voice, boolean withMic){
        boolean ready=canMic();
        if(busy||recorder.recording() || phone.callState()!=FaceTimeService.CallState.IDLE || (voice||withMic)&&(!ready||!withMic)){
            notice="Mikro gerade belegt";return false;
        }
        player.stop();epoch++;recorder.durationLimit(voice?15:SnapMedia.SECONDS);
        if(withMic){
            if(!recorder.beginLocal(voice)){notice="Mikro nicht verfügbar";return false;}
        }else{
            recorder.begin(voice,withMic,ready,false);
        }
        notice="";
        if(!voice&&maxMiB>=12&&!bool(settings,"jpegOnly")&&SnapAvc.available()){
            try{recorder.enableAvc(wide,maxMiB*1048576,Math.min(fps,60));}
            catch(IOException e){notice="H.264 fehlt · Standardvideo";}
        }
        return true;
    }
    public void leave(){
        free=false;camera=false;zoom=1;epoch++;recorder.cancel();player.stop();live=null;jpeg=null;captured=0;
    }
    public void close(){leave();if(link!=null)link.close();work.shutdown();}
    public void capture(long ticket,byte[] jpg,Photo preview,int at){
        if(ticket!=epoch||!camera||jpg==null||preview==null)return;
        live=preview;jpeg=jpg;captured=System.nanoTime();
        recorder.frame(at,jpg,maxMiB*1048576);
    }
    public boolean has(String hash){return library.stream().anyMatch(a->a.sha.equals(hash));}
    public void star(String hash){settings.put("star-"+hash,!bool(settings,"star-"+hash));save();}
    private String file(Media m){return "media/"+m.sha+"."+m.type;}
    private void scan(){
        var out=new ArrayList<Media>();
        for(String name:disk.list("media"))try{
            if(!name.matches("[0-9a-f]{64}\\.(photo|video|voice)"))continue;
            var path=disk.dir().resolve("media/"+name);
            out.add(new Media(name.substring(0,64),name.substring(65),Files.getLastModifiedTime(path).toMillis(),Files.size(path)));
        }catch(IOException ignored){}
        out.sort(Comparator.comparingLong(Media::time).reversed());library=List.copyOf(out);
    }
    public void delete(Media m){
        settings.put("removed-"+m.sha,true);save();work.execute(()->{disk.delete(file(m));scan();});
    }
    public void importMedia(String type,byte[] bytes){
        if(bytes.length>maxMiB*1048576){notice="Datei zu groß";return;}
        int cap=quota;
        work.execute(()->{
            try{
                String sha=SnapHub.hash(bytes);
                if(has(sha)){notice="Schon gespeichert";return;}
                if(library.stream().mapToLong(Media::size).sum()+bytes.length>cap*1048576L){notice="Speicher voll";return;}
                var m=new Media(sha,type,System.currentTimeMillis(),bytes.length);
                SnapMedia.parse(type,bytes);
                Path path=disk.dir().resolve(file(m));
                Files.createDirectories(path.getParent());
                Path tmp=Files.createTempFile(path.getParent(),"snap-",null);
                try{Files.write(tmp,bytes);Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE);}
                finally{Files.deleteIfExists(tmp);}
                scan();notice="Gespeichert";
                main.execute(()->{if(settings.remove("removed-"+sha)!=null)save();});
            }catch(Exception e){notice="Speichern fehlgeschlagen";}
        });
    }
    public void thumbnail(Media m,Consumer<Photo> result){
        work.execute(()->{
            Photo out=null;
            try{
                if(m.size<=SnapMedia.MAX){
                    SnapMedia snap=SnapMedia.parse(m.type,disk.readBytes(file(m)));
                    if(snap.h264()){
                        if(SnapAvc.available())try(var reader=new SnapAvc.Reader()){out=reader.get(snap,0,8);}
                    }else out=Photo.decode("snap-thumb-"+m.sha,snap.frames().getFirst().jpeg(),1920,1920,8);
                }
            }catch(Exception ignored){}
            Photo image=out;main.execute(()->result.accept(image));
        });
    }
    public void open(Media m,Consumer<SnapMedia> result){
        process(()->{
            if(m.size>SnapMedia.MAX)throw new IOException();
            byte[] data=disk.readBytes(file(m));if(!m.sha.equals(SnapHub.hash(data)))throw new IOException();
            return SnapMedia.parse(m.type,data);
        },result);
    }
    public <T> void process(Callable<T> job,Consumer<T> result){
        if(busy)return;
        long ticket=epoch;busy=true;
        work.execute(()->{
            try{T out=job.call();main.execute(()->{busy=false;if(ticket==epoch)result.accept(out);});}
            catch(Exception e){main.execute(()->{busy=false;notice="Medium prüfen";});}
        });
    }
    public void send(String peer,String text,String reply,SnapMedia media,Runnable ok){
        if(link==null){notice="Kein Snap-Server";return;}
        var msg=Map.<String,Object>of("op","send","to",peer,"text",text,"reply",reply,"type",media==null?"text":media.type());
        if(media==null)link.request(msg,null,ok);
        else process(media::encode,b->{if(b.length<=maxMiB*1048576)link.request(msg,b,ok);else notice="Datei zu groß";});
    }
}
