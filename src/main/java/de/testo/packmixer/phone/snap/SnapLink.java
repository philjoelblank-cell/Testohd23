package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.net.Json;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.io.*;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.*;
import static de.testo.packmixer.phone.net.Json.*;

/** All network I/O runs on one worker. Never use public message topics for Snap. */
public class SnapLink implements AutoCloseable {
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private final URI endpoint;
    private final String token;
    public final String self;
    private final Executor main;
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"Snap transfers");t.setDaemon(true);return t;});
    public Map<String,Object> state=Map.of();
    public Map<String,Object> found=Map.of();
    public boolean busy; public volatile boolean closed;
    public volatile int progress=-1;
    public String error="";
    public Consumer<Map<String,Object>> onUpdate=m->{};
    private long next,ack;
    // A background poll must never consume the user's click. Keep one pending
    // action at most and never retry a submitted POST with an unknown outcome.
    private boolean polling;
    private Runnable pending;
    SnapLink(UUID id,Executor main){
        this.main=main;self=id.toString();endpoint=null;token=null;
    }
    public SnapLink(UUID id,String server,String token,Executor main) {
        this.main=main;self=id.toString();this.token=token;endpoint=URI.create(server);
        if(!token.matches("[a-f0-9]{64}") || endpoint.getHost()==null || endpoint.getUserInfo()!=null ||
            !("https".equals(endpoint.getScheme()) || ("http".equals(endpoint.getScheme()) && "127.0.0.1".equals(endpoint.getHost()))))
            throw new IllegalArgumentException("Invalid Snap connection");
    }
    public void close(){closed=true;pending=null;io.shutdownNow();}
    public void tick(){
        if(!closed&&!busy&&System.currentTimeMillis()>=next) request(Map.of("op","sync","ack",ack),null,null);
    }
    public void action(String op,String to,String text){request(Map.of("op",op,"to",to,"text",text),null,null);}
    public void request(Map<String,Object> meta, byte[] payload, Runnable ok){
        run(meta,payload,bytes->{
            var data=Json.parseObject(new String(bytes,StandardCharsets.UTF_8));
            if("find".equals(meta.get("op"))){found=data;if(data.isEmpty())error="Nicht gefunden";}
            else {
                if(!self.equals(data.get("id")))throw new IllegalStateException();
                state=data;
                for(var m:list(data,"messages"))ack=Math.max(ack,num(m,"ts"));
                onUpdate.accept(state);
            }
            if(ok!=null)ok.run();
        });
    }
    public void sendMany(List<String> ids,String type,String peer,String reply,byte[] data,Consumer<Set<String>> complete){
        if(closed||busy){error="Bitte warten";return;}
        busy=true;error="";
        var sent=new LinkedHashSet<String>();
        io.execute(()->{
            Map<String,Object> latest=null;
            for(String id:new LinkedHashSet<>(ids)){
                if(closed)return;
                if(self.equals(id))continue;
                try{
                    var meta=Map.<String,Object>of("op","send","to",id,"type",type,"text","","reply",id.equals(peer)?reply:"");
                    var response=Json.parseObject(new String(exchange(meta,data,null),StandardCharsets.UTF_8));
                    if(!self.equals(response.get("id")))continue;
                    latest=response;sent.add(id);
                }catch(Exception failed){if(closed)return;}
            }
            var update=latest;
            main.execute(()->{
                busy=false;progress=-1;if(closed)return;
                if(update!=null){
                    state=update;
                    for(var m:list(state,"messages"))ack=Math.max(ack,num(m,"ts"));
                    onUpdate.accept(state);
                }
                complete.accept(sent);
            });
        });
    }
    public void fetch(Map<String,Object> m,Consumer<byte[]> result){
        run(Map.of("op","fetch","message",str(m,"id")),null,b->{
            if(b.length==num(m,"size"))result.accept(b);
            else error="Dateifehler";
        },str(m,"hash"));
    }
    private void run(Map<String,Object> meta,byte[] blob,Consumer<byte[]> result){run(meta,blob,result,null);}
    private void run(Map<String,Object> meta,byte[] blob,Consumer<byte[]> result,String expected){
        if(closed)return;
        boolean sync="sync".equals(meta.get("op"));
        if(busy){
            if(polling&&!sync&&pending==null)pending=()->run(meta,blob,result,expected);
            else if(!sync)error="Bitte kurz warten";
            return;
        }
        busy=true;polling=sync;
        if(!sync)error="";
        CompletableFuture.supplyAsync(()->{
            try{return exchange(meta,blob,expected);}catch(Exception failed){throw new CompletionException(failed);}
        },io).whenCompleteAsync((b,e)->{
            progress=-1;busy=false;polling=false;
            if(closed)return;
            next=System.currentTimeMillis()+(e==null?4500:12000);
            if(e!=null)error=e.getCause() instanceof IOException ? "Verbindung prüfen" : "Zugriff verweigert";
            else {
                if(error.equals("Verbindung prüfen"))error="";
                try{result.accept(b);}catch(RuntimeException invalid){error="Ungültige Antwort";}
            }
            Runnable action=pending;
            pending=null;
            if(action!=null&&!closed)action.run();
        },main);
    }
    byte[] exchange(Map<String,Object> msg,byte[] bytes,String expected) throws Exception {
        var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(45)).header("X-Account",self)
            .header("Authorization","Bearer "+token).header("X-Snap",Base64.getEncoder().encodeToString(Json.write(msg).getBytes(StandardCharsets.UTF_8)));
        var body=bytes==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofInputStream(()->new ByteArrayInputStream(bytes){
            public synchronized int read(byte[] b,int off,int len){int n=super.read(b,off,len);progress=pos*100/Math.max(1,count);return n;}
        });
        var res=HTTP.send(request.POST(body).build(),HttpResponse.BodyHandlers.ofInputStream());
        try(var stream=res.body()){
            if(res.statusCode()!=200)throw new IllegalStateException();
            long size=res.headers().firstValueAsLong("Content-Length").orElse(-1);
            if(size==-1){
                byte[] chunked=stream.readNBytes(16*1024*1024+1);
                if(chunked.length==0||chunked.length>16*1024*1024||expected!=null&&!expected.equals(SnapHub.hash(chunked)))throw new IOException();
                return chunked;
            }
            if(size<1||size>16*1024*1024)throw new IOException();
            byte[] data=new byte[(int)size];
            for(int n=0;n<size;){
                int got=stream.read(data,n,(int)size-n);if(got<0)throw new EOFException(); n+=got;
                if(expected!=null)progress=n*100/data.length;
            }
            if(expected!=null&&!expected.equals(SnapHub.hash(data)))throw new IOException();
            return data;
        }
    }
}
