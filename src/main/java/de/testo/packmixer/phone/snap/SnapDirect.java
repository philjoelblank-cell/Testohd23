package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.FaceTimeService.User;
import de.testo.packmixer.phone.store.Store;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static de.testo.packmixer.phone.net.Json.*;

/** Uses the existing encrypted phone inbox. No public media links or shared login. */
public final class SnapDirect extends SnapLink {
    private static final int PART=900000,MAX=SnapMedia.MAX;
    /**
     * Bigger Snaps are not sent the old way (every part inside a message): that costs the relay's free limit of both
     * phones many times over and failed again and again. They wait until the friend's phone takes files (1.2.11).
     */
    static final int OLD_MAX=6_000_000;
    private final SnapSession session;
    private final FaceTimeService phone;
    private final Store disk;
    private final ExecutorService queue=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"Snap inbox");t.setDaemon(true);return t;});
    private final Map<String,Map<String,Object>> people=new LinkedHashMap<>();
    private final List<Map<String,Object>> messages=new ArrayList<>();
    private final Map<String,Transfer> pending=new HashMap<>();
    /**
     * Big Snaps go up to the relay once as encrypted files (all friends it goes to share them) and the friend gets the
     * links: before, every part went inside a message (4/3 bigger twice), again for every friend and every retry, and the
     * relay's few MB per player were used up after one or two videos.
     */
    private final Map<String,Map<String,Object>> uploads=new HashMap<>();
    private final Set<String> fetching=ConcurrentHashMap.newKeySet();
    private static final long FRESH=150*60_000L; // the relay keeps files 3 hours
    /** A big upload that stopped halfway (relay limit): the next try goes on from there instead of from the start. */
    private static final class Partial {
        final String asset;final byte[] key,sealed;final List<String> links=new ArrayList<>();final long at=System.currentTimeMillis();
        Partial(String asset,byte[] key,byte[] sealed){this.asset=asset;this.key=key;this.sealed=sealed;}
    }
    private Partial partial;
    private long notedAt;
    private void note(String text){
        long now=System.currentTimeMillis();
        if(text.equals(session.notice)&&now-notedAt<300000L)return;
        notedAt=now;session.notice=text;
    }
    private long next;
    private boolean retrying;
    public volatile int upload=-1;
    public volatile String uploading="";

    private static final long BUFFER=64L*1024*1024;
    private void defer(String mid,long delay,boolean tooLarge){
        for(int i=messages.size()-1;i>=0;i--){
            var old=messages.get(i);
            if(!mid.equals(old.get("id"))||bool(old,"delivered")||bool(old,"read"))continue;
            var m=new LinkedHashMap<>(old);
            long attempts=Math.min(6,num(old,"failures")+1);
            m.put("failures",attempts);
            // a big Snap tries again less often: every try costs a lot of the relay's free limit
            long cap=num(old,"size")>PART?3600000L:600000L;
            long when=System.currentTimeMillis()+(tooLarge?delay:Math.min(cap,delay<<(attempts-1)));
            retryAfter.put(mid,when);m.put("retryAt",when);
            m.put("queued",!tooLarge);m.put("oversize",tooLarge);
            messages.set(i,m);refresh(true);
            session.notice=tooLarge?"Zu groß für Empfänger":"Sende automatisch erneut";
            break;
        }
    }
    private void reject(User u,String mid,String token,boolean size){
        phone.snapPacket(u,Map.of("op",size?"oversize":"later","id",mid,"nonce",token));
    }
    private void streak(String id,boolean outgoing,Map<String,Object> m){
        if(!Set.of("photo","video").contains(str(m,"type")))return;
        var c=new LinkedHashMap<>(people.get(id));
        long day=java.time.LocalDate.now().toEpochDay();
        c.put(outgoing?"gave":"got",day);
        if(num(c,"gave")==day&&num(c,"got")==day&&num(c,"day")!=day){
            c.put("streak",num(c,"day")==day-1?num(c,"streak")+1:1L);
            c.put("day",day);
        }
        people.put(id,c);
    }
    private final Map<String,Long> retryAfter=new HashMap<>();
    private static final long DAY=86_400_000L;
    public static final long OUTBOX_TTL=7*DAY;
    private static boolean waiting(Map<String,Object> m,long now){
        return !bool(m,"read")&&!bool(m,"delivered")&&!bool(m,"oversize")
                &&now-num(m,"ts")<OUTBOX_TTL;
    }
    public void peerBack(User u,long now){
        String peer=u.uuid.toString();
        if(closed||!"friends".equals(rel(peer))||!pinned(u))return;
        for(var m:messages){
            if(!self.equals(m.get("from"))||!peer.equals(m.get("to"))||!waiting(m,now)
                    ||bool(m,"queued")||!Objects.equals(nonce(peer),m.get("session")))continue;
            String mid=str(m,"id");
            if(mid.equals(uploading)||now-num(m,"lastAttempt")<120000L)continue;
            retryAfter.put(mid,Math.min(now+4000L,retryAfter.getOrDefault(mid,num(m,"retryAt"))));
        }
    }
    // The local copy stays bound to the exact friendship and its pinned key.
    private void retry(long now){
        if(retrying||busy||!phone.ready())return;
        // a call is starting: nothing goes over the relay meanwhile; in a call: nothing big (the upload is for the call)
        var call=phone.callState();
        if(phone.callStarting())return;
        boolean quiet=call!=FaceTimeService.CallState.IDLE,limited=!phone.relayBulkAllowed(),chat=phone.relayChatAllowed();
        for(var m:messages){
            if(!self.equals(m.get("from"))||bool(m,"read")||bool(m,"delivered")||bool(m,"oversize"))continue;
            String id=str(m,"to"),mid=str(m,"id"),token=str(m,"session");
            if(!valid(mid)||!valid(id)||!valid(token)||!"friends".equals(rel(id))||!token.equals(nonce(id)))continue;
            if(!waiting(m,now)||now<retryAfter.getOrDefault(mid,num(m,"retryAt")))continue;
            User u=phone.snapUser(id);
            if(u==null||!pinned(u)||!u.reachable())continue;
            boolean big=num(m,"size")>PART;
            if(big&&limited){note("Relay-Limit für heute erreicht · große Snaps warten");continue;}
            if(!big&&!chat)continue; // small ones wait too, the rest of the free messages is for calls
            if(big&&quiet)continue;
            if(big&&!u.files&&num(m,"size")>OLD_MAX){waitForUpdate(mid);continue;}
            if(bool(m,"update"))flag(mid,"update",false);
            String key=phone.snapKey(u);
            long ticket=generation;
            retrying=true;uploading=mid;upload=num(m,"size")>PART?0:-1;
            retryAfter.put(mid,now+300000L);
            queue.execute(()->{
                boolean ok=false;
                try{
                    byte[] data=num(m,"size")==0?new byte[0]:disk.readBytes("direct/"+asset(m));
                    if(data==null||!SnapHub.hash(data).equals(m.get("hash")))return;
                    var meta=Map.<String,Object>of("op","send","to",id,"type",str(m,"type"),
                            "text",str(m,"text"),"reply",str(m,"reply"));
                    transmit(u,key,meta,data,mid,token,ticket,true,asset(m));
                    ok=true;
                }catch(Exception ignored){}finally{
                    boolean sent=ok;
                    session.main.execute(()->{
                        retrying=false;upload=-1;uploading="";
                        if(closed||!token.equals(nonce(id)))return;
                        if(sent&&retryAfter.getOrDefault(mid,0L)==now+300000L)markSent(mid);
                        else if(!sent)defer(mid,30000L,false);
                        retry(System.currentTimeMillis());
                    });
                }
            });
            break;
        }
    }
    /** A big Snap waits until the friend has 1.2.11 (shown in the chat as such). */
    private void waitForUpdate(String mid){
        for(var m:messages)if(mid.equals(m.get("id"))&&bool(m,"update"))return;
        flag(mid,"update",true);
        note("Großer Snap wartet: Freund braucht Testo Styles 1.2.11");
    }
    private void flag(String mid,String name,boolean on){
        for(int i=messages.size()-1;i>=0;i--){
            var old=messages.get(i);
            if(!mid.equals(old.get("id")))continue;
            var m=new LinkedHashMap<>(old);
            if(on)m.put(name,true);else m.remove(name);
            messages.set(i,m);refresh(true);break;
        }
    }
    private void markSent(String mid){
        long nextTry=System.currentTimeMillis()+7200000L;
        retryAfter.remove(mid);
        for(int i=messages.size()-1;i>=0;i--){
            if(!mid.equals(messages.get(i).get("id")))continue;
            var copy=new LinkedHashMap<>(messages.get(i));
            copy.put("lastAttempt",System.currentTimeMillis());copy.remove("failures");copy.put("retryAt",nextTry);copy.put("queued",false);
            messages.set(i,copy);if(messages.size()>400)trimHistory();refresh(true);break;
        }
    }
    private static byte[] fileAad(String hash){return ("testo-snap:"+hash).getBytes(java.nio.charset.StandardCharsets.UTF_8);}
    /** Puts a Snap on the relay (once per file, for 2.5 hours), giving the links and the key. */
    private Map<String,Object> uploaded(String asset,byte[] bytes,String hash,boolean show)throws Exception{
        synchronized(uploads){
            var done=uploads.get(asset);
            if(done!=null&&System.currentTimeMillis()-num(done,"at")<FRESH)return done;
        }
        Partial up;
        synchronized(uploads){
            up=partial!=null&&partial.asset.equals(asset)&&System.currentTimeMillis()-partial.at<FRESH?partial:null;
            if(up==null){
                byte[] fileKey=de.testo.packmixer.phone.net.Crypto.random(32);
                up=new Partial(asset,fileKey,de.testo.packmixer.phone.net.Crypto.seal(fileKey,bytes,fileAad(hash)));
            }
            partial=up;
        }
        byte[] sealed=up.sealed;
        int max=de.testo.packmixer.phone.net.Relay.FILE_MAX,n=(sealed.length+max-1)/max;
        for(int p=up.links.size();p<n;p++){ // the parts already on the relay stay (they are kept 3 hours from their upload)
            if(closed)throw new CancellationException();
            String link=phone.snapStore(Arrays.copyOfRange(sealed,p*max,Math.min(sealed.length,(p+1)*max))).get(120,TimeUnit.SECONDS);
            if(link==null||link.contains(" "))throw new IllegalStateException("upload");
            synchronized(uploads){up.links.add(link);}
            if(show)upload=(p+1)*100/n;
        }
        var done=Map.<String,Object>of("links",String.join(" ",up.links),"fk",Base64.getEncoder().encodeToString(up.key),"at",up.at);
        synchronized(uploads){uploads.put(asset,done);if(partial==up)partial=null;}
        return done;
    }
    private void transmit(User u,String key,Map<String,Object> meta,byte[] bytes,String mid,String token,long ticket,boolean show,String asset)throws Exception{
        int count=Math.max(1,(bytes.length+PART-1)/PART);
        String hash=SnapHub.hash(bytes);
        if(count>1&&u.files){ // big: as files, the message only carries the links
            var up=uploaded(asset,bytes,hash,show);
            if(closed||ticket!=generation)throw new CancellationException();
            var m=new LinkedHashMap<String,Object>(meta);
            m.put("id",mid);m.put("nonce",token);m.put("part",0);m.put("count",1);m.put("hash",hash);
            m.put("size",bytes.length);m.put("links",up.get("links"));m.put("fk",up.get("fk"));
            if(!phone.snapSendPinned(u,key,m).get(40,TimeUnit.SECONDS))throw new IllegalStateException();
            return;
        }
        for(int p=0;p<count;p++){
            if(closed||ticket!=generation)throw new CancellationException();
            var m=new LinkedHashMap<String,Object>(meta);
            m.put("id",mid);m.put("nonce",token);m.put("part",p);m.put("count",count);m.put("hash",hash);
            m.put("data",Base64.getEncoder().encodeToString(Arrays.copyOfRange(bytes,p*PART,Math.min(bytes.length,(p+1)*PART))));
            if(!phone.snapSendPinned(u,key,m).get(40,TimeUnit.SECONDS))throw new IllegalStateException();
            if(show&&count>1)upload=(p+1)*100/count;
        }
    }
    private volatile long generation;
    private static final class Transfer {
        final long created=System.currentTimeMillis();
        final byte[][] parts;
        Transfer(int n){parts=new byte[n][];}
    }
    SnapDirect(SnapSession s,Store store){
        super(s.phone.me().uuid,s.main);
        phone=s.phone;session=s;disk=store;
        var saved=disk.read("direct.json");
        for(var c:list(saved,"contacts"))people.put(str(c,"id"),c);
        messages.addAll(list(saved,"messages"));
        refresh(false);
    }
    private void refresh(boolean save){
        var all=new ArrayList<>(people.values());
        for(var u:phone.contacts())if(!people.containsKey(u.uuid.toString()))all.add(card(u,"",""));
        state=Map.of("id",self,"contacts",all,"messages",List.copyOf(messages));
        if(save){
            var copy=Map.<String,Object>of("contacts",List.copyOf(people.values()),"messages",List.copyOf(messages));
            queue.execute(()->disk.write("direct.json",copy,true));
            onUpdate.accept(state);
        }
    }
    @Override public void tick(){
        long now=System.currentTimeMillis();
        if(closed||now<next)return;
        next=now+1200;retry(now);
        pending.values().removeIf(t->now-t.created>180000);
        refresh(false);
    }
    @Override public void close(){super.close();queue.shutdown();pending.clear();}
    private Map<String,Object> card(User u,String relation,String nonce){
        return Map.of("id",u.uuid.toString(),"name",u.username,"relation",relation,"nonce",nonce,
                "key",phone.snapKey(u),"display","","online",false);
    }
    private String rel(String id){return str(people.getOrDefault(id,Map.of()),"relation");}
    private String nonce(String id){return str(people.getOrDefault(id,Map.of()),"nonce");}
    private boolean pinned(User u){
        String id=u.uuid.toString();
        return !people.containsKey(id)||Objects.equals(phone.snapKey(u),str(people.get(id),"key"));
    }
    private static boolean valid(String id){return id!=null&&id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");}
    private static String fresh(){return UUID.randomUUID().toString();}
    private User lookup(String q){
        for(User u:phone.contacts())if(u.username.equalsIgnoreCase(q)||u.uuid.toString().equalsIgnoreCase(q)||q.equals(u.facetimeId))return u;
        return null;
    }
    @Override public void request(Map<String,Object> meta,byte[] payload,Runnable ok){
        if(closed||busy){error="Bitte warten";return;}
        String op=str(meta,"op"),id=str(meta,"to");
        if("find".equals(op)){
            String q=str(meta,"text").trim();
            User match=lookup(q);
            if(match!=null){found=card(match,"","");refresh(false);return;}
            busy=true;
            phone.addContact(q,reason->{
                busy=false;if(closed)return;
                if(reason!=null){error=reason;return;}
                refresh(false);
                session.notice="Kontakt hinzugefügt";
            });return;
        }
        if(!valid(id))return;
        User u=phone.snapUser(id);
        if(u==null){error="Kontakt fehlt";return;}
        String current=rel(id);
        error="";
        if("block".equals(op)||"unblock".equals(op)||"remove".equals(op)){
            generation++;
            if(!"blocked".equals(current)&&current!=null&&pinned(u))phone.snapPacket(u,Map.of("op","remove","nonce",nonce(id)));
            if("block".equals(op))people.put(id,card(u,"blocked",""));else people.remove(id);
            pending.keySet().removeIf(k->k.startsWith(id));
            refresh(true);if(ok!=null)ok.run();return;
        }
        if(!u.reachable()||(!phone.ready()&&!"send".equals(op))){error="Handy noch offline";return;}
        if(!pinned(u)){error="Kontakt neu prüfen";return;}
        if(("request".equals(op)&&current==null)||("accept".equals(op)&&"request".equals(current))){
            String token="request".equals(op)?fresh():nonce(id);
            String nextRel="request".equals(op)?"sent":"friends";
            busy=true;
            phone.snapPacket(u,Map.of("op",op,"nonce",token)).whenCompleteAsync((sent,e)->{
                busy=false;if(closed)return;
                if(!Boolean.TRUE.equals(sent)){error="Senden fehlgeschlagen";return;}
                if(!Objects.equals(current,rel(id))||!pinned(u))return;
                people.put(id,card(u,nextRel,token));refresh(true);if(ok!=null)ok.run();
            },session.main);return;
        }
        if(!"friends".equals(current)){error="Freundschaft fehlt";return;}
        if("read".equals(op)){
            String mid=str(meta,"message");
            receipt(id,mid,"read",false);
            phone.snapPacket(u,Map.of("op","read","nonce",nonce(id),"id",mid));
            if(ok!=null)ok.run();return;
        }
        if(!"send".equals(op)){error="Nicht verfügbar";return;}
        byte[] bytes=payload==null?new byte[0]:payload;
        if(bytes.length>MAX){error="Datei zu groß";return;}
        if(!room(bytes.length,1))return;
        String mid=fresh(),token=nonce(id),key=phone.snapKey(u);
        long ticket=generation;
        busy=true;progress=0;
        queue.execute(()->{
            boolean cached=false;
            try{cache(mid,bytes);cached=true;}catch(Exception ignored){}
            boolean stored=cached;
            session.main.execute(()->{
                busy=false;progress=-1;if(closed)return;
                if(!stored){error="Speichern fehlgeschlagen";return;}
                if(!token.equals(nonce(id))||!"friends".equals(rel(id))||!pinned(u))return;
                add(self,id,mid,meta,bytes);
                if(ok!=null)ok.run();
                retry(System.currentTimeMillis());
            });
        });
    }
    @Override public void sendMany(List<String> ids,String type,String peer,String reply,byte[] data,Consumer<Set<String>> complete){
        if(closed||busy){error="Bitte warten";return;}
        if(data.length>MAX){error="Datei zu groß";return;}
        var tokens=new LinkedHashMap<String,String>();
        for(String id:ids)if(valid(id)&&!self.equals(id)&&"friends".equals(rel(id)))tokens.put(id,nonce(id));
        if(tokens.isEmpty()){complete.accept(Set.of());return;}
        if(!room(data.length,tokens.size()))return;
        String file=fresh();
        busy=true;progress=0;error="";
        queue.execute(()->{
            String hash;
            try{cache(file,data);hash=SnapHub.hash(data);}
            catch(Exception failed){
                session.main.execute(()->{busy=false;progress=-1;error="Speichern fehlgeschlagen";});return;
            }
            session.main.execute(()->{
                busy=false;progress=-1;if(closed)return;
                Set<String> sent=new LinkedHashSet<>();
                for(String id:tokens.keySet()){
                    User user=phone.snapUser(id);
                    if(user==null||!user.reachable()||!pinned(user)||!"friends".equals(rel(id))||!tokens.get(id).equals(nonce(id)))continue;
                    var meta=Map.<String,Object>of("type",type,"text","","reply",id.equals(peer)?reply:"");
                    append(self,id,fresh(),meta,data.length,hash,file);
                    sent.add(id);
                }
                if(sent.isEmpty())queue.execute(()->disk.delete("direct/"+file));
                else {trimHistory();refresh(true);retry(System.currentTimeMillis());}
                complete.accept(sent);
            });
        });
    }
    private String asset(Map<String,Object> m){
        String shared=str(m,"asset");
        return self.equals(m.get("from"))&&valid(shared)?shared:str(m,"id");
    }
    private void cache(String id,byte[] data){
        if(data.length>0){
            String path="direct/"+id;
            disk.writeBytes(path,data);
            if(!Arrays.equals(data,disk.readBytes(path)))throw new IllegalStateException("Media storage failed");
        }
    }
    private void add(String from,String to,String mid,Map<String,Object> meta,byte[] bytes){
        append(from,to,mid,meta,bytes.length,SnapHub.hash(bytes),null);
        trimHistory();refresh(true);
    }
    private void append(String from,String to,String mid,Map<String,Object> meta,int size,String hash,String file){
        var m=new LinkedHashMap<String,Object>();
        m.put("id",mid);m.put("from",from);m.put("to",to);m.put("type",str(meta,"type"));
        m.put("text",str(meta,"text"));m.put("reply",str(meta,"reply"));m.put("ts",System.currentTimeMillis());
        m.put("size",size);m.put("hash",hash);
        if(file!=null)m.put("asset",file);
        if(self.equals(from)){m.put("session",nonce(to));m.put("queued",true);m.put("retryAt",0L);}
        messages.add(m);
    }
    private boolean room(int bytes,int recipients){
        var files=new HashSet<String>();
        long reserved=bytes,now=System.currentTimeMillis();
        for(var m:messages){
            if(!self.equals(m.get("from"))||!waiting(m,now)||!Objects.equals(m.get("session"),nonce(str(m,"to"))))continue;
            recipients++;
            if(files.add(asset(m)))reserved+=num(m,"size");
        }
        if(recipients<=400&&reserved<=session.quota*1048576L)return true;
        error="Postausgang voll";
        return false;
    }
    private void trimHistory(){
        Map<String,Integer> refs=new HashMap<>();
        long total=0;
        for(var m:messages)if(refs.merge(asset(m),1,Integer::sum)==1)total+=num(m,"size");
        var it=messages.iterator();
        while((messages.size()>400||total>session.quota*1048576L)&&it.hasNext()){
            var old=it.next();
            if(self.equals(old.get("from"))&&waiting(old,System.currentTimeMillis())&&Objects.equals(old.get("session"),nonce(str(old,"to"))))continue;
            it.remove();retryAfter.remove(str(old,"id"));
            String id=asset(old);
            if(refs.merge(id,-1,Integer::sum)==0){
                total-=num(old,"size");
                if(valid(id))queue.execute(()->disk.delete("direct/"+id));
            }
        }
    }
    @Override public void fetch(Map<String,Object> m,Consumer<byte[]> result){
        String mid=str(m,"id"),id=self.equals(m.get("to"))?str(m,"from"):str(m,"to");
        if(closed||!valid(mid)||!"friends".equals(rel(id)))return;
        queue.execute(()->{
            byte[] data=disk.readBytes("direct/"+asset(m));
            boolean valid=data!=null&&SnapHub.hash(data).equals(m.get("hash"));
            session.main.execute(()->{
                if(closed||!"friends".equals(rel(id)))return;
                if(valid)result.accept(data);else error="Medium fehlt";
            });
        });
    }
    private void receipt(String peer,String mid,String flag,boolean sent){
        for(int i=messages.size()-1;i>=0;i--){
            var m=messages.get(i);
            if(!Objects.equals(mid,m.get("id"))||!peer.equals(m.get(sent?"to":"from")))continue;
            var copy=new LinkedHashMap<>(m);if(sent){
                if(!bool(m,"delivered")&&!bool(m,"read"))streak(peer,true,m);
                copy.put("queued",false);copy.remove("oversize");retryAfter.remove(mid);
            }
            copy.put(flag,true);messages.set(i,copy);refresh(true);return;
        }
    }
    public void receive(User u,Map<String,Object> m){
        String id=u.uuid.toString(),op=str(m,"op"),token=str(m,"nonce"),mid=str(m,"id");
        if(closed||!valid(token)||!pinned(u)||"blocked".equals(rel(id)))return;
        if("request".equals(op)){
            if(rel(id)==null&&people.size()<250){
                people.put(id,card(u,"request",token));refresh(true);session.notify.accept("Neue Snap-Anfrage");
            }else if("sent".equals(rel(id))&&token.compareTo(nonce(id))<0){
                people.put(id,card(u,"request",token));refresh(true);
            }
            return;
        }
        if(!token.equals(nonce(id)))return;
        if("remove".equals(op)){generation++;people.remove(id);refresh(true);return;}
        if("accept".equals(op)&&"sent".equals(rel(id))){
            people.put(id,card(u,"friends",token));refresh(true);session.notify.accept("Anfrage angenommen");return;
        }
        if(!"friends".equals(rel(id))||!valid(mid))return;
        if("oversize".equals(op)||"later".equals(op)){
            boolean size="oversize".equals(op);
            for(var prior:messages)if(mid.equals(prior.get("id"))&&id.equals(prior.get("to"))&&token.equals(prior.get("session"))){
                if(bool(m,"relink"))synchronized(uploads){uploads.remove(asset(prior));} // its files were gone: upload again
                defer(mid,size?DAY:15000L,size);break;
            }
            return;
        }
        if("read".equals(op)||"delivered".equals(op)){receipt(id,mid,op,true);return;}
        if(!"send".equals(op)||!self.equals(m.get("to")))return;
        for(var prior:messages)if(mid.equals(prior.get("id"))){
            if(id.equals(prior.get("from"))&&num(m,"part")==0)
                phone.snapPacket(u,Map.of("op","delivered","id",mid,"nonce",token));
            return;
        }
        String type=str(m,"type"),body=str(m,"data"),text=str(m,"text"),reply=str(m,"reply"),hash=str(m,"hash");
        long count=num(m,"count"),part=num(m,"part");
        if(str(m,"links")!=null){fetchFiles(u,id,mid,token,m);return;}
        if(type==null||!Set.of("text","photo","video","voice").contains(type)||body==null||body.length()>1200000||
           text==null||text.length()>500||reply==null||(!reply.isEmpty()&&!valid(reply))||hash==null||!hash.matches("[0-9a-f]{64}")||
           count<1||count>(MAX+PART-1)/PART||part<0||part>=count)return;
        String slot=id+mid;
        if(count>(session.maxMiB*1048576L+PART-1)/PART){
            if(part==0){reject(u,mid,token,true);session.notice="Snap zu groß · Limit erhöhen";}
            return;
        }
        if(!pending.containsKey(slot)&&(pending.size()>=64||pending.values().stream().mapToLong(v->(long)v.parts.length*PART).sum()+count*PART>BUFFER)){
            reject(u,mid,token,false);return;
        }
        var t=pending.computeIfAbsent(slot,k->new Transfer((int)count));
        if(t.parts.length!=count||t.parts[(int)part]!=null)return;
        byte[] piece;
        try{piece=Base64.getDecoder().decode(body);}catch(IllegalArgumentException ex){return;}
        if(part<count-1&&piece.length!=PART)return;
        if(part==count-1&&part*PART+piece.length>session.maxMiB*1048576L){
            pending.remove(slot);reject(u,mid,token,true);session.notice="Snap zu groß · Limit erhöhen";return;
        }
        t.parts[(int)part]=piece;
        for(var p:t.parts)if(p==null)return;
        queue.execute(()->{
            byte[] data=new byte[(t.parts.length-1)*PART+t.parts[t.parts.length-1].length];
            for(int k=0;k<t.parts.length;k++)System.arraycopy(t.parts[k],0,data,k*PART,t.parts[k].length);
            arrived(u,id,mid,token,m,data,()->pending.remove(slot),false);
        });
    }
    /** Checks a Snap that came in completely and keeps it (on the Snap thread; answers on the game thread). */
    private void arrived(User u,String id,String mid,String token,Map<String,Object> m,byte[] data,Runnable done,boolean fromFiles){
        String type=str(m,"type"),hash=str(m,"hash");
        boolean valid=data!=null&&hash.equals(SnapHub.hash(data))&&("text".equals(type)==(data.length==0));
        if(valid&&data.length>0){
            try{SnapMedia.parse(type,data);cache(mid,data);}
            catch(Exception invalid){valid=false;}
        }
        boolean good=valid;
        session.main.execute(()->{
            done.run();
            if(closed||!token.equals(nonce(id))||!"friends".equals(rel(id))||!pinned(u))return;
            if(!good){
                if(fromFiles)phone.snapPacket(u,Map.of("op","later","id",mid,"nonce",token,"relink",true));
                else reject(u,mid,token,false);
                return;
            }
            streak(id,false,m);add(id,self,mid,m,data);
            phone.snapPacket(u,Map.of("op","delivered","id",mid,"nonce",token));
        });
    }
    /** A big Snap as files on the relay: fetch all parts, decrypt, check. */
    private void fetchFiles(User u,String id,String mid,String token,Map<String,Object> m){
        String type=str(m,"type"),text=str(m,"text"),reply=str(m,"reply"),hash=str(m,"hash"),links=str(m,"links"),fk=str(m,"fk");
        long size=num(m,"size");
        if(type==null||!Set.of("photo","video","voice").contains(type)||text==null||text.length()>500||reply==null||
           (!reply.isEmpty()&&!valid(reply))||hash==null||!hash.matches("[0-9a-f]{64}")||fk==null||links.length()>16000||size<=0||size>MAX)return;
        if(size>session.maxMiB*1048576L){reject(u,mid,token,true);session.notice="Snap zu groß · Limit erhöhen";return;}
        byte[] fileKey;
        try{fileKey=Base64.getDecoder().decode(fk);}catch(IllegalArgumentException ex){return;}
        if(fileKey.length!=32)return;
        String[] parts=links.split(" ");
        int max=de.testo.packmixer.phone.net.Relay.FILE_MAX;
        if(parts.length<1||parts.length>(size+28+max-1)/max)return;
        String slot=id+mid;
        if(!fetching.add(slot))return; // already on its way (the friend sent it again)
        queue.execute(()->{
            byte[] data=null;
            try{
                var all=new ByteArrayOutputStream();
                for(String link:parts){
                    byte[] b=phone.snapLoad(link).get(120,TimeUnit.SECONDS);
                    if(b==null||all.size()+b.length>size+28)throw new IllegalStateException("file");
                    all.write(b);
                }
                data=de.testo.packmixer.phone.net.Crypto.open(fileKey,all.toByteArray(),fileAad(hash));
                if(data!=null&&data.length!=size)data=null;
            }catch(Exception failed){data=null;}
            arrived(u,id,mid,token,m,data,()->fetching.remove(slot),true);
        });
    }
}
