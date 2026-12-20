package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.ui.Photo;
import de.testo.packmixer.phone.audio.MicCapture;
import java.io.*;
import java.util.*;
import javax.sound.sampled.*;

/** JPEG keyframes with capture timestamps, optional little endian 48 kHz mono PCM. */
public record SnapMedia(String type, int duration, List<Frame> frames, byte[] sound,byte[] avc,boolean wide) {
    public SnapMedia(String type,int duration,List<Frame> frames,byte[] sound){
        this(type,duration,frames,sound,null,false);
    }
    public boolean h264(){return avc!=null;}
    public byte[] audioSlice(int start,int end,boolean mute){
        return mute?new byte[0]:Arrays.copyOfRange(sound,Math.min(sound.length,start*96),Math.min(sound.length,end*96));
    }
    private byte[] encodeAvc()throws IOException{
        var buf=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(buf)){
            out.writeInt(0x534E5004);out.writeInt(duration);out.writeInt(frames.size());
            out.writeInt(wide?1280:720);
            for(var f:frames)out.writeInt(f.ms);
            out.writeInt(avc.length);out.write(avc);
            out.writeInt(sound.length/6);
            for(int i=0;i+5<sound.length;i+=6){
                int sum=0;
                for(int j=i;j<i+6;j+=2)sum+=(sound[j]&255)|(sound[j+1]<<8);
                out.writeByte(packSpeech(sum/3));
            }
        }
        if(buf.size()>MAX)throw new IOException();
        return buf.toByteArray();
    }
    private static SnapMedia readAvc(DataInputStream in)throws IOException{
        int ms=in.readInt(),count=in.readInt(),width=in.readInt();
        if(ms<1||ms>120000||count<1||count>7200||width!=1280&&width!=720)throw new IOException();
        var times=new ArrayList<Frame>();
        int last=-1;
        for(int i=0;i<count;i++){
            int t=in.readInt();
            if(t<last||t>ms||t<0)throw new IOException();
            times.add(new Frame(t,SnapAvc.EMPTY));last=t;
        }
        int size=in.readInt();
        if(size<5||size>in.available()-4)throw new IOException();
        byte[] stream=in.readNBytes(size);
        if(stream[0]!=0||stream[1]!=0||stream[2]!=0||stream[3]!=1)throw new IOException();
        int n=in.readInt();
        if(n!=in.available()||n>ms*16)throw new IOException();
        var audio=new byte[n*6];
        for(int i=0;i<audio.length;i+=6){
            int v=unpackSpeech(in.readUnsignedByte());
            for(int j=i;j<i+6;j+=2){audio[j]=(byte)v;audio[j+1]=(byte)(v>>8);}
        }
        return new SnapMedia("video",ms,List.copyOf(times),audio,stream,width==1280);
    }
    public static final int MAX=48*1024*1024, SECONDS=120;
    // Encode off the game thread. Keep full resolution when possible and
    // progressively reduce detail on noisy frames instead of ending the clip.
    public static byte[] videoFrame(int[] px,int w,int h,int budget){
        if(budget<1024)return null;
        int target=h;
        for(int pass=0;pass<6;pass++){
            float q=pass==0?(budget>=32000?.77f:.86f):pass==1?.74f:pass==2?.67f:.58f;
            byte[] data=Photo.encode(px,w,h,w,target,q);
            if(data==null||data.length<=budget)return data;
            if(pass==0&&data.length<=budget*1.35)continue;
            target=Math.max(16,(int)(target*Math.min(.90,.95*Math.sqrt((double)budget/data.length))));
        }
        byte[] tiny=Photo.encode(px,w,h,48,48,.5f);
        return tiny!=null&&tiny.length<=budget?tiny:null;
    }

    public record Frame(int ms,byte[] jpeg){}
    public static SnapMedia photo(byte[] jpeg){return new SnapMedia("photo",0,List.of(new Frame(0,jpeg)),new byte[0]);}
    public boolean still(){return type.equals("photo");}
    public boolean voice(){return type.equals("voice");}
    public int index(int ms){
        int lo=0,hi=frames.size();
        while(lo+1<hi){
            int mid=(lo+hi)>>>1;
            if(frames.get(mid).ms<=ms)lo=mid;else hi=mid;
        }
        return lo;
    }
    // Logarithmic 8-bit speech samples for clips over a minute.
    private static int packSpeech(int value){
        int mag=Math.min(32635,Math.abs(value))+132;
        int exp=24-Integer.numberOfLeadingZeros(mag);
        return (value<0?128:0)|(exp<<4)|((mag>>(exp+3))&15);
    }
    private static int unpackSpeech(int code){
        int mag=(((code&15)*8+132)<<((code>>4)&7))-132;
        return (code&128)==0?mag:-mag;
    }
    public byte[] encode()throws IOException {
        if(h264())return encodeAvc();
        if(still())return frames.getFirst().jpeg;
        var stream=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(stream)){
            boolean compact=duration>15000 && sound.length>=6;
            boolean longSpeech=compact&&duration>60000;
            out.writeInt(longSpeech?0x534E5003:compact?0x534E5002:0x534E5001);out.writeInt(duration);out.writeInt(frames.size());
            for(var f:frames){out.writeInt(f.ms);out.writeInt(f.jpeg.length);out.write(f.jpeg);}
            if(!compact){out.writeInt(sound.length);out.write(sound);}
            else {
                // Downmix three 48 kHz samples into one 16 kHz speech sample.
                out.writeInt(sound.length/6*(longSpeech?1:2));
                for(int i=0;i+5<sound.length;i+=6){
                    int sum=0;
                    for(int j=i;j<i+6;j+=2)sum+=(sound[j]&255)|(sound[j+1]<<8);
                    if(longSpeech)out.writeByte(packSpeech(sum/3));
                    else {out.writeByte(sum/3);out.writeByte((sum/3)>>8);}
                }
            }
        }
        if(stream.size()>MAX)throw new IOException();
        return stream.toByteArray();
    }
    public static SnapMedia parse(String type,byte[] data)throws IOException {
        if(data.length>MAX)throw new IOException();
        if(type.equals("photo")){
            if(Photo.decode("check",data,1920,1920,8)==null)throw new IOException();
            return photo(data);
        }
        try(var in=new DataInputStream(new ByteArrayInputStream(data))){
            int format=in.readInt();
            if(format==0x534E5004&&"video".equals(type))return readAvc(in);
            if(format!=0x534E5001&&format!=0x534E5002&&format!=0x534E5003)throw new IOException();
            int ms=in.readInt(),n=in.readInt();
            if(ms<1||ms>SECONDS*1000||n<0||n>SECONDS*60||(!"voice".equals(type)&&!"video".equals(type))||n==0!=type.equals("voice"))throw new IOException();
            List<Frame> frames=new ArrayList<>();int last=-1;
            for(int i=0;i<n;i++){
                int at=in.readInt(),len=in.readInt();
                if(at<last||at<0||at>ms||len<2||len>4_000_000||len>in.available())throw new IOException();
                byte[] jpg=in.readNBytes(len);
                if(jpg[0]!=(byte)255 || jpg[1]!=(byte)216)throw new IOException();
                frames.add(new Frame(at,jpg));last=at;
            }
            int len=in.readInt();if(len<0||len>ms*96||len!=in.available()||(format!=0x534E5003&&len%2!=0)||n==0&&len==0)throw new IOException();
            if(format==0x534E5003){
                if(len>ms*16)throw new IOException();
                byte[] pcm=new byte[len*6];
                for(int i=0;i<pcm.length;i+=6){
                    int v=unpackSpeech(in.readUnsignedByte());
                    for(int j=i;j<i+6;j+=2){pcm[j]=(byte)v;pcm[j+1]=(byte)(v>>8);}
                }
                return new SnapMedia(type,ms,List.copyOf(frames),pcm);
            }
            if(format==0x534E5002){
                if(len>ms*32)throw new IOException();
                byte[] pcm=new byte[len*3];
                for(int i=0;i<pcm.length;i+=6){
                    byte lo=in.readByte(),hi=in.readByte();
                    for(int j=i;j<i+6;j+=2){pcm[j]=lo;pcm[j+1]=hi;}
                }
                return new SnapMedia(type,ms,List.copyOf(frames),pcm);
            }
            return new SnapMedia(type,ms,List.copyOf(frames),in.readNBytes(len));
        }
    }
    public SnapMedia cut(int start,int end,boolean mute) {
        if(still())return this;
        if(h264())throw new IllegalStateException("Use AVC export");
        if(start<0||start>=end||end>duration)throw new IllegalArgumentException();
        var out=new ArrayList<Frame>();
        if(!voice())for(int i=index(start);i<frames.size() && (out.isEmpty()||frames.get(i).ms<end);i++){
            Frame f=frames.get(i);out.add(new Frame(Math.max(0,f.ms-start),f.jpeg));
        }
        byte[] audio=mute?new byte[0]:Arrays.copyOfRange(sound,Math.min(sound.length,start*96),Math.min(sound.length,end*96));
        return new SnapMedia(type,end-start,out,audio);
    }
    /** Does not open any audio input. Only the outgoing Simple Voice Chat callback can supply data. */
    public static final class Recorder {
        private final List<Frame> frames=new ArrayList<>();
        private byte[] audio;
        private int write,bytes;
        private int rateCap=120;
        public volatile SnapAvc.Writer encoder;
        private int videoCount;
        public synchronized void enableAvc(boolean wide,int limit,int fps)throws IOException{
            encoder=new SnapAvc.Writer(wide,limit,fps);videoCount=0;
        }
        public synchronized void encoded(SnapAvc.Writer writer){if(encoder==writer)videoCount++;}
        public synchronized java.util.concurrent.Callable<SnapMedia> detach(){
            var writer=encoder;encoder=null;
            int ms=Math.clamp(Math.max(elapsed(),(write+95)/96),1,seconds*1000);
            var pcm=audio==null?new byte[0]:Arrays.copyOf(audio,write);
            cancel();
            return ()->writer.finish(ms,pcm);
        }
        public synchronized int target(int requested){return Math.min(requested,rateCap);}
        public synchronized int actualFps(){
            if(encoder!=null)return Math.round(videoCount*1000f/Math.max(1,elapsed()));
            if(frames.size()<2)return 0;
            return Math.round((frames.size()-1)*1000f/Math.max(1,frames.getLast().ms-frames.getFirst().ms));
        }
        // Keep the original timestamps and audio timeline. Thin only when full.
        private void thin(){
            int size=frames.size(), keep=Math.max(2,size*3/4);
            rateCap=Math.max(1,Math.min(rateCap,Math.round(actualFps()*.75f)));
            bytes=0;
            for(int i=0;i<keep;i++){
                Frame f=frames.get(Math.round(i*(size-1f)/(keep-1)));
                frames.set(i,f);
                bytes+=f.jpeg.length+8;
            }
            frames.subList(keep,size).clear();
        }
        private int seconds=15;
        public synchronized void durationLimit(int value){
            if(recording())throw new IllegalStateException();
            seconds=Math.clamp(value,15,SECONDS);
        }
        public synchronized int seconds(){return seconds;}
        private int reserve(){return audio==null?0:Math.max(15*96000,Math.min(seconds,60)*32000);}
        private long since;
        private boolean voice,failed;
        private LocalInput input;
        interface LocalInput {
            boolean start(java.util.function.Consumer<short[]> sink);
            void stop();
        }
        public synchronized boolean local(){return input!=null;}
        public boolean beginLocal(boolean speech){
            return beginLocal(speech,new LocalInput(){
                private final MicCapture mic=new MicCapture();
                public boolean start(java.util.function.Consumer<short[]> sink){return mic.start(sink);}
                public void stop(){mic.stop();}
            });
        }
        synchronized boolean beginLocal(boolean speech,LocalInput source){
            begin(speech,true,true,false);
            input=source;
            try {
                if(source.start(samples -> localFrame(source,samples)))return true;
            } catch(RuntimeException | LinkageError unavailable) { /* close below */ }
            cancel();
            return false;
        }
        private synchronized void localFrame(LocalInput source,short[] samples){
            if(input!=source||!mic())return;
            if(done()){source.stop();return;}
            append(samples);
        }
        private void stopInput(){
            var source=input;
            input=null;
            if(source!=null)source.stop();
        }
        public synchronized void begin(boolean voice, boolean withMic, boolean connected, boolean inCall){
            if(since!=0||inCall||voice&&!withMic||withMic&&!connected)throw new IllegalStateException();
            this.voice=voice;audio=withMic?new byte[seconds*96000]:null;rateCap=120;write=bytes=0;failed=false;frames.clear();
            since=System.nanoTime();
        }
        public synchronized int elapsed(){return since==0?0:(int)Math.min(seconds*1000,(System.nanoTime()-since)/1000000);}
        public synchronized boolean recording(){return since!=0;}
        public synchronized boolean mic(){return since!=0&&audio!=null;}
        public synchronized boolean voice(){return voice&&recording();}
        public synchronized boolean done(){return failed||elapsed()>=seconds*1000;}
        // Reserve the entire PCM track, container header and per-frame lengths.
        // Reclaim unused space when a frame is small or the client runs below target FPS.
        public synchronized int frameBudget(int limit,int fps,int at){
            int remaining=Math.max(1,seconds*1000-at);
            int slots=Math.clamp((remaining*fps+500)/1000,1,Math.max(1,seconds*60-frames.size()));
            int available=Math.min(MAX,limit)-16-bytes-reserve();
            return Math.max(0,available/slots-8);
        }
        public synchronized void frame(int at,byte[] jpeg,int limit){
            if(!recording()||voice||failed)return;
            if(jpeg==null)return;
            int room=Math.min(limit,MAX)-reserve()-24-jpeg.length;
            if(room<0)return;
            while(frames.size()>=4&&(frames.size()>=seconds*60||bytes>room))thin();
            if(bytes>room)return;
            frames.add(new Frame(Math.clamp(at,0,elapsed()),jpeg));bytes+=jpeg.length+8;
        }
        /** Silence the outgoing packet before keeping any samples. No mute settings are changed. */
        public synchronized boolean route(short[] samples,java.util.function.BooleanSupplier isolate){
            if(!mic())return false;
            if(input!=null){
                // Suppress proximity audio without mixing it into the phone microphone.
                Arrays.fill(samples,(short)0);
                try {if(!isolate.getAsBoolean())failed=true;}
                catch(RuntimeException incompatible){failed=true;}
                return true;
            }
            short[] local=samples.clone();Arrays.fill(samples,(short)0);
            try{
                if(!isolate.getAsBoolean()){failed=true;return true;}
                append(local);
            }catch(RuntimeException invalid){failed=true;}
            return true;
        }
        private int peak;
        private long sampleAt;
        public synchronized int level(){
            return mic()&&System.nanoTime()-sampleAt<250_000_000L?peak:0;
        }
        private void append(short[] local){
                if(local.length==0 || failed || elapsed()>=seconds*1000)return;
                int high=0;
                for(short v:local)high=Math.max(high,Math.abs((int)v));
                peak=Math.max(peak*3/4,Math.min(100,high*100/12000));sampleAt=System.nanoTime();
                int offset=Math.max(write,elapsed()*96-local.length*2);
                for(short v:local){if(offset+1>=audio.length)break;audio[offset++]=(byte)v;audio[offset++]=(byte)(v>>8);}
                write=Math.min(offset,audio.length);
        }
        public synchronized void cancel(){if(encoder!=null){encoder.close();encoder=null;}peak=0;sampleAt=0;stopInput();since=0;audio=null;frames.clear();failed=false;}
        public synchronized SnapMedia finish(){
            try{
                if(!recording()||failed||(!voice&&frames.isEmpty())||(mic()&&write==0))throw new IllegalStateException();
                int ms=Math.clamp(Math.max(elapsed(),(write+95)/96),1,seconds*1000);
                return new SnapMedia(voice?"voice":"video",ms,List.copyOf(frames),audio==null?new byte[0]:Arrays.copyOf(audio,write));
            }finally{cancel();}
        }
    }
    public static final class Player {
        private volatile int generation;
        private volatile SourceDataLine output;
        public void stop(){generation++;var line=output;output=null;if(line!=null){line.stop();line.flush();line.close();}}
        public void play(byte[] data,Runnable fail){
            stop(); if(data.length==0)return;
            int id=generation;
            Thread.startVirtualThread(()->{
                AudioFormat fmt=new AudioFormat(48000,16,1,true,false);
                try(var line=AudioSystem.getSourceDataLine(fmt)){
                    line.open(fmt);output=line;
                    if(id!=generation)return;
                    line.start();
                    for(int i=0;i<data.length && id==generation;i+=3840)line.write(data,i,Math.min(3840,data.length-i));
                    if(id==generation)line.drain();
                }catch(Exception e){if(id==generation)fail.run();}
                finally{if(id==generation)output=null;}
            });
        }
    }
}
