package de.testo.packmixer.phone.snap;

import com.sun.net.httpserver.*;
import de.testo.packmixer.phone.net.Json;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import static de.testo.packmixer.phone.net.Json.*;

/** Standalone small private group server. Bind only to loopback behind a TLS reverse proxy. */
public final class SnapHub implements AutoCloseable {
    private final HttpServer server;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Path dir;
    private final Map<String,Object> tokens;
    private Map<String,Object> state;
    private final Map<String,Long> active = new HashMap<>();
    private final Map<String,Deque<Long>> limits = new HashMap<>();
    private final int quota = Math.clamp(Integer.getInteger("snap.quotaMiB",256),16,4096);
    private static final java.nio.charset.Charset UTF = StandardCharsets.UTF_8;
    public static String hash(byte[] data) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    static String id(String raw) { return UUID.fromString(raw).toString(); }
    private static void writeFile(Path file, byte[] bytes) throws IOException {
        var temp = Files.createTempFile(file.getParent(),".pending-",null);
        try { Files.write(temp,bytes); Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
        finally { Files.deleteIfExists(temp); }
    }
    private static Map<String,Object> read(Path file) throws IOException {
        return Files.exists(file) ? Json.parseObject(Files.readString(file)) : new LinkedHashMap<>();
    }
    public static String provision(Path dir, UUID key, String name) throws IOException {
        if (!name.matches("[A-Za-z0-9_]{1,16}")) throw new IllegalArgumentException("Invalid username");
        Files.createDirectories(dir);
        var registry=dir.resolve("keys.json");
        var keys=read(registry);
        for (String user:keys.keySet()) if (!user.equals(key.toString()) && name.equalsIgnoreCase(str(obj(keys,user),"name")))
            throw new IllegalArgumentException("Duplicate name");
        byte[] rnd=new byte[32]; new SecureRandom().nextBytes(rnd);
        String token=HexFormat.of().formatHex(rnd);
        keys.put(key.toString(),Map.of("name",name,"hash",hash(token.getBytes(UTF))));
        writeFile(registry,Json.write(keys).getBytes(UTF));
        return token;
    }
    public static void main(String[] args) throws Exception {
        if (args.length==4 && args[0].equals("add")) {
            System.out.println(provision(Path.of(args[1]),UUID.fromString(args[2]),args[3])); return;
        }
        if (args.length!=2) throw new IllegalArgumentException("add DIR UUID NAME | DIR PORT");
        var hub=new SnapHub(Path.of(args[0]),Integer.parseInt(args[1]));
        Runtime.getRuntime().addShutdownHook(new Thread(hub::close));
    }
    public SnapHub(Path dir,int port) throws IOException {
        this.dir=dir;
        tokens=read(dir.resolve("keys.json"));
        state=read(dir.resolve("state.json"));
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),16);
        server.createContext("/snap",this::handle); server.setExecutor(pool); server.start();
    }
    public String local() { return "http://127.0.0.1:"+server.getAddress().getPort()+"/snap"; }
    public void close() { server.stop(0); pool.shutdownNow(); }
    private synchronized boolean permit(String key,int max,long now) {
        var times=limits.computeIfAbsent(key,k->new ArrayDeque<>());
        while(!times.isEmpty() && times.peekFirst()<now-60000) times.removeFirst();
        if(times.size()>=max)return false;
        times.add(now); return true;
    }
    private static void answer(HttpExchange ex,int code,byte[] body) throws IOException {
        ex.getResponseHeaders().set("Cache-Control","private, no-store");
        ex.sendResponseHeaders(code,body.length); ex.getResponseBody().write(body);
    }
    private void handle(HttpExchange ex) throws IOException {
        try(ex) {
            try {
                var h=ex.getRequestHeaders();
                String who=id(h.getFirst("X-Account"));
                String key=h.getFirst("Authorization");
                if (!"/snap".equals(ex.getRequestURI().toString()) || !"POST".equals(ex.getRequestMethod()) || !tokens.containsKey(who) || key==null || !key.matches("Bearer [0-9a-f]{64}")
                        || !MessageDigest.isEqual(hash(key.substring(7).getBytes(UTF)).getBytes(UTF),str(obj(tokens,who),"hash").getBytes(UTF))) {
                    answer(ex,403,new byte[0]); return;
                }
                long now=System.currentTimeMillis();
                if(!permit(who,120,now)){answer(ex,429,new byte[0]);return;}
                String meta=h.getFirst("X-Snap");
                if(meta==null || meta.length()>6000)throw new IllegalArgumentException();
                String raw=new String(Base64.getDecoder().decode(meta),UTF);
                // Only a flat string map, never deeply nested input.
                boolean quoted=false, escape=false;
                for(int i=0;i<raw.length();i++){
                    char c=raw.charAt(i);
                    if(escape){escape=false;continue;}
                    if(quoted && c==92){escape=true;continue;}
                    if(c==34)quoted=!quoted;
                    if(!quoted && (c=='[' || c=='{' && i>0))throw new IllegalArgumentException();
                }
                var msg=Json.parseObject(raw);
                byte[] data=ex.getRequestBody().readNBytes(16*1024*1024+1);
                if(data.length>16*1024*1024){answer(ex,413,new byte[0]);return;}
                byte[] out=apply(who,msg,data,now);
                answer(ex,200,out);
            } catch (IllegalStateException e) { answer(ex,409,new byte[0]); }
              catch (RuntimeException e) { answer(ex,400,new byte[0]); }
        }
    }
    private Map<String,Object> table(String key) {
        state.computeIfAbsent(key,k->new LinkedHashMap<String,Object>());
        return obj(state,key);
    }
    private static String value(Map<String,Object> msg,String k,int size) {
        String s=Objects.toString(msg.get(k),"").strip();
        if(s.length()>size || s.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException();
        return s;
    }
    private static String pair(String a,String b){return a.compareTo(b)<0?a+b:b+a;}
    private String relation(String a,String b){
        if(table("blocked").containsKey(a+b))return "blocked";
        if(table("blocked").containsKey(b+a))return "hidden";
        String v=str(table("pairs"),pair(a,b));
        return v==null?"none":v.equals("friends")?v:v.equals(a)?"sent":"request";
    }
    private Map<String,Object> profile(String self,String target,long now) {
        String rel=relation(self,target);
        var p=obj(table("profiles"),target);
        return Map.of("id",target,"name",str(obj(tokens,target),"name"),"display",value(p,"display",24),"relation",rel,
                "online",rel.equals("friends") && bool(p,"show") && now-active.getOrDefault(target,0L)<25000);
    }
    private static void require(boolean ok){if(!ok) throw new IllegalStateException();}
    private synchronized byte[] apply(String self,Map<String,Object> msg,byte[] body,long now)throws IOException {
        String op=value(msg,"op",16), to=value(msg,"to",36), text=value(msg,"text",500);
        active.put(self,now);
        var msgs=table("messages");
        if(op.equals("fetch")){
            var m=obj(msgs,id(value(msg,"message",36)));
            String a=str(m,"from"), b=str(m,"to"), sha=str(m,"hash");
            require((self.equals(a)||self.equals(b)) && "friends".equals(relation(a,b)) && sha!=null && sha.matches("[0-9a-f]{64}"));
            return Files.readAllBytes(dir.resolve(sha));
        }
        if(op.equals("find")){
            require(permit(self+"lookup",20,now));
            for(String u:tokens.keySet())if(!u.equals(self) && (u.equalsIgnoreCase(text)||str(obj(tokens,u),"name").equalsIgnoreCase(text))
                    && !relation(self,u).equals("hidden"))return Json.write(profile(self,u,now)).getBytes(UTF);
            return "{}".getBytes(UTF);
        }
        if(!op.equals("sync"))require(permit(self+"actions",45,now));
        if(op.equals("profile"))table("profiles").put(self,Map.of("display",value(msg,"text",24),"show",bool(msg,"show")));
        else if(!op.equals("sync")){
            require(tokens.containsKey(to)&&!self.equals(to));
            String rel=relation(self,to), pair=pair(self,to);
            switch(op){
                case "request" -> {require(rel.equals("none")&&permit(self+"req",6,now));table("pairs").put(pair,self);}
                case "accept" -> {require(rel.equals("request"));table("pairs").put(pair,"friends");}
                case "remove" -> table("pairs").remove(pair);
                case "block" -> {table("blocked").put(self+to,true);table("pairs").remove(pair);}
                case "unblock" -> table("blocked").remove(self+to);
                case "report" -> {
                    require(permit(self+"reports",4,now) && !text.isBlank());
                    String ref=value(msg,"message",36);
                    if(!ref.isEmpty()){
                        var original=obj(msgs,id(ref));
                        require(pair.equals(pair(str(original,"from"),str(original,"to"))));
                    }
                    table("reports").put(UUID.randomUUID().toString(),Map.of("by",self,"target",to,"ts",now,"reason",text,"message",value(msg,"message",36)));
                }
                case "read" -> {
                    require(rel.equals("friends"));
                    var last=obj(msgs,id(value(msg,"message",36)));
                    require(to.equals(last.get("from")) && self.equals(last.get("to")));
                    long through=num(last,"ts");
                    for(String k:msgs.keySet()){
                        var m=obj(msgs,k);
                        if(to.equals(m.get("from"))&&self.equals(m.get("to"))&&num(m,"ts")<=through){
                            m.put("read",true);m.put("delivered",true);
                        }
                    }
                }
                case "send" -> {
                    require(rel.equals("friends") && (!text.isBlank()||body.length>0));
                    String type=value(msg,"type",8), reply=value(msg,"reply",36);
                    require(Set.of("text","photo","video","voice").contains(type)&&type.equals("text")== (body.length==0));
                    if(!reply.isEmpty()){
                        var orig=obj(msgs,id(reply));
                        require(pair.equals(pair(str(orig,"from"),str(orig,"to"))));
                    }
                    long used=0; int total=0,received=0;
                    for(String k:msgs.keySet()){var m=obj(msgs,k);if(to.equals(m.get("to")))received++;if(self.equals(m.get("from"))){used+=num(m,"size");total++;}}
                    require(received<2000 && total<2000 && used+body.length<=quota*1048576L);
                    String sha=body.length==0?"":hash(body);
                    if(body.length>0 && !Files.exists(dir.resolve(sha)))writeFile(dir.resolve(sha),body);
                    var item=new LinkedHashMap<String,Object>();String key=UUID.randomUUID().toString();
                    item.putAll(Map.of("id",key,"from",self,"to",to,"ts",now,"text",text,"type",type,"reply",reply,"hash",sha,"size",body.length));
                    msgs.put(key,item);
                }
                default -> throw new IllegalArgumentException();
            }
        }
        List<Map<String,Object>> contacts=new ArrayList<>(), history=new ArrayList<>();
        for(String u:tokens.keySet())if(!self.equals(u)&&!Set.of("none","hidden").contains(relation(self,u)))contacts.add(profile(self,u,now));
        boolean changed=!op.equals("sync");
        for(String id:msgs.keySet()){
            var m=obj(msgs,id); String a=str(m,"from"),b=str(m,"to");
            if(!self.equals(a)&&!self.equals(b)) continue;
            if(!relation(a,b).equals("friends"))continue;
            if(self.equals(b)&& !bool(m,"delivered") && num(m,"ts")<=num(msg,"ack")){m.put("delivered",true);changed=true;}
            history.add(m);
        }
        if(changed)try{writeFile(dir.resolve("state.json"),Json.write(state).getBytes(UTF));}
        catch(IOException e){state=read(dir.resolve("state.json"));throw e;}
        return Json.write(Map.of("id",self,"contacts",contacts,"messages",history,"profile",obj(table("profiles"),self))).getBytes(UTF);
    }
}
