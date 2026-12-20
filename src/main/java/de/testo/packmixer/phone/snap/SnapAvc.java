package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.ui.Photo;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Raw H.264 only, over pipes. No network protocols, shell or media files. */
public final class SnapAvc {
    private static final String EXE=find();
    public static boolean available(){return EXE!=null;}
    private static String find(){
        boolean win=System.getProperty("os.name","").startsWith("Windows");
        String explicit=System.getProperty("testohd.ffmpeg","");
        var paths=new ArrayList<String>();
        if(!explicit.isBlank())paths.add(explicit);
        if(win){
            paths.add("C:/ffmpeg/bin/ffmpeg.exe");
            paths.add("C:/Program Files/ffmpeg/bin/ffmpeg.exe");
            String local=System.getenv("LOCALAPPDATA");
            if(local!=null)paths.add(local+"/Microsoft/WinGet/Links/ffmpeg.exe");
            for(String dir:System.getenv().getOrDefault("PATH","").split(";")){
                if(dir.toLowerCase(Locale.ROOT).contains("ffmpeg"))paths.add(dir+"/ffmpeg.exe");
            }
        }else paths.addAll(List.of("/usr/bin/ffmpeg","/usr/local/bin/ffmpeg","/opt/homebrew/bin/ffmpeg"));
        for(String name:paths)try{
            Path p=Path.of(name);
            if(p.isAbsolute()&&Files.isRegularFile(p)&&Files.isExecutable(p))return p.toString();
        }catch(InvalidPathException ignored){}
        return null;
    }
    private static Process open(String... args)throws IOException{
        if(EXE==null)throw new IOException("FFmpeg fehlt");
        var cmd=new ArrayList<>(List.of(EXE,"-nostdin","-loglevel","error","-protocol_whitelist","pipe"));
        cmd.addAll(List.of(args));
        return new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }
    public static final class Writer implements AutoCloseable {
        private final Process proc;
        private final CompletableFuture<byte[]> result=new CompletableFuture<>();
        private final List<SnapMedia.Frame> stamps=new ArrayList<>();
        private final byte[] raw=new byte[1280*720*4];
        private final boolean wide;
        private final int limit;
        public Writer(boolean landscape,int cap,int fps)throws IOException{
            wide=landscape;limit=cap;
            int k=Math.min(3000,(cap-2200000)/16000);
            if(k<500)throw new IOException();
            proc=open("-f","rawvideo","-pix_fmt","bgra","-video_size",wide?"1280x720":"720x1280",
                "-framerate",""+fps,"-i","pipe:0","-an","-c:v","libx264","-preset","ultrafast",
                "-tune","zerolatency","-threads","4","-pix_fmt","yuv420p","-g",""+fps,
                "-b:v",k+"k","-maxrate",k+"k","-bufsize",k+"k","-f","h264","pipe:1");
            Thread.startVirtualThread(()->{
                try(var in=proc.getInputStream()){
                    byte[] data=in.readNBytes(cap+1);
                    if(data.length>cap||data.length==0||proc.waitFor()!=0)throw new IOException();
                    result.complete(data);
                }catch(Exception e){proc.destroyForcibly();result.completeExceptionally(e);}
            });
        }
        public synchronized void write(int time,int[] pixels)throws IOException{
            if(stamps.size()>=7200)return;
            if(pixels.length*4!=raw.length)throw new IOException();
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(pixels);
            proc.getOutputStream().write(raw);
            stamps.add(new SnapMedia.Frame(time,EMPTY));
        }
        public SnapMedia finish(int ms,byte[] sound)throws IOException{
            CompletableFuture.delayedExecutor(10,TimeUnit.SECONDS).execute(()->{if(proc.isAlive())proc.destroyForcibly();});
            try{
                synchronized(this){proc.getOutputStream().close();}
                byte[] data=result.get(8,TimeUnit.SECONDS);
                if(stamps.isEmpty()||data.length+stamps.size()*4+24+sound.length/6>limit)throw new IOException();
                return new SnapMedia("video",ms,List.copyOf(stamps),sound,data,wide);
            }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
            catch(ExecutionException|TimeoutException e){throw new IOException(e);}
            finally{close();}
        }
        public void close(){if(proc.isAlive())proc.destroyForcibly();}
    }
    static final byte[] EMPTY=new byte[0];
    public static final class Reader implements AutoCloseable {
        private Process proc;
        private SnapMedia clip;
        private int current=-1,w,h;
        private byte[] raw;
        private Photo last;
        private void start(SnapMedia m,int scale)throws IOException{
            close();clip=m;current=-1;
            w=(m.wide()?1280:720)/scale;h=(m.wide()?720:1280)/scale;
            raw=new byte[w*h*4];
            var p=open("-max_alloc","33554432","-threads","2","-max_pixels","1048576","-f","h264","-i","pipe:0",
                "-an","-vf","scale="+w+":"+h,"-frames:v",""+m.frames().size(),"-fps_mode","passthrough",
                "-threads","1","-pix_fmt","bgra","-f","rawvideo","pipe:1");
            proc=p;
            Thread.startVirtualThread(()->{
                try(var out=p.getOutputStream()){out.write(m.avc());}
                catch(IOException ignored){}
            });
        }
        public synchronized Photo get(SnapMedia m,int index,int scale)throws IOException{
            if(clip!=m||index<current||proc==null||w!=(m.wide()?1280:720)/scale)start(m,scale);
            if(index==current)return last;
            Process p=proc;
            var guard=CompletableFuture.delayedExecutor(10,TimeUnit.SECONDS);
            var active=new AtomicBoolean(true);
            guard.execute(()->{if(active.get())p.destroyForcibly();});
            try{
                while(current<index){
                    if(p.getInputStream().readNBytes(raw,0,raw.length)!=raw.length)throw new EOFException();
                    current++;
                }
                int[] pixels=new int[w*h];
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels);
                last=new Photo("live-p-"+System.nanoTime(),w,h,pixels);
                return last;
            }finally{active.set(false);}
        }
        public synchronized void close(){
            if(proc!=null)proc.destroyForcibly();
            proc=null;clip=null;last=null;raw=null;
        }
    }
}
