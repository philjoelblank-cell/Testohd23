package de.testo.packmixer.phone.snap;

import de.testo.packmixer.phone.ui.Photo;
import javax.imageio.ImageIO;
import java.io.File;
import java.util.Arrays;

public class LongClipCheck {
    static void require(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        var src=ImageIO.read(new File(args[0]));
        int[] pixels=src.getRGB(0,0,1920,1080,null,0,1920);
        if(SnapAvc.available())for(boolean wide:new boolean[]{false,true}){
            int w=wide?1280:720,h=wide?720:1280;
            int[] p=new int[w*h];
            try(var writer=new SnapAvc.Writer(wide,48<<20,60);var reader=new SnapAvc.Reader()){
                for(int i=0;i<60;i++){
                    for(int y=0;y<h;y++)System.arraycopy(pixels,y*720/h*1920+i*4,p,y*w,w);
                    writer.write(i*1000/60,p);
                }
                byte[] audio=new byte[96000];Arrays.fill(audio,(byte)10);
                var m=SnapMedia.parse("video",writer.finish(1000,audio).encode());
                require(m.h264()&&m.frames().size()==60&&m.sound().length==audio.length);
                for(int i=0;i<60;i++){
                    var frame=reader.get(m,i,1);
                    require(frame.width==w&&frame.height==h);
                }
                System.out.println("AVC PASS "+w+"x"+h+" 60 frames");
            }
        }
        int[] limits={4<<20,12<<20,16<<20}, fps={4,8,11};
        var r=new SnapMedia.Recorder[3];
        byte[][][] clips=new byte[3][2][];
        for(int i=0;i<3;i++){
            int h=new int[]{480,720,1080}[i],w=h*16/9;
            r[i]=new SnapMedia.Recorder(); r[i].durationLimit(120);
            r[i].begin(false,i!=2,true,false);
            int budget=r[i].frameBudget(limits[i],fps[i],0);
            for(int j=0;j<2;j++){
                var frame=new int[w*h];
                for(int y=0;y<h;y++)for(int x=0;x<w;x++)
                    frame[y*w+x]=pixels[y*1080/h*1920+(x*1920/w+j*80)%1920];
                clips[i][j]=SnapMedia.videoFrame(frame,w,h,budget);
                require(clips[i][j]!=null && clips[i][j].length<=budget);
                require(Photo.decode("qa",clips[i][j])!=null);
            }
            r[i].cancel();
        }
        int[] next=new int[3];
        for(int i=0;i<3;i++)r[i].begin(false,i!=2,true,false);
        var fast=new SnapMedia.Recorder();
        fast.durationLimit(120);
        var high=new byte[2][];
        for(int i=0;i<2;i++){
            int[] p=new int[405*720];
            for(int y=0;y<720;y++)System.arraycopy(pixels,y*1920+400+i*100,p,y*405,405);
            high[i]=SnapMedia.videoFrame(p,405,720,49152);
            require(Photo.decode("high",high[i]).height>=480);
        }
        fast.begin(false,false,false,false);
        int due=0,count=0;
        int audioAt=0;
        while(r[2].elapsed()<120000){
            for(int i=0;i<3;i++){
                int t=r[i].elapsed();
                if(t<120000)require(!r[i].done() || r[i].elapsed()==120000);
                while(next[i]<120*fps[i] && next[i]*1000/fps[i]<=t){
                    int at=next[i]*1000/fps[i];
                    var data=clips[i][next[i]%2];
                    require(data.length<=r[i].frameBudget(limits[i],fps[i],at));
                    r[i].frame(at,data,limits[i]);
                    next[i]++;
                }
            }
            while(due<=fast.elapsed()&&due<120000){
                fast.frame(due,high[count++%2],48<<20);
                due+=Math.round(1000f/fast.target(120));
                if(count==500)require(fast.target(120)==120);
            }
            if(r[0].elapsed()>=audioAt){
                for(int i=0;i<2;i++){
                    short[] sound=new short[960];Arrays.fill(sound,(short)442);
                    require(r[i].route(sound,()->true));
                }
                audioAt+=20;
            }
            Thread.sleep(2);
        }
        while(!fast.done())Thread.sleep(2);
        byte[] packed=fast.finish().encode();
        var decoded=SnapMedia.parse("video",packed);
        require(decoded.frames().getFirst().ms()==0&&decoded.frames().getLast().ms()>119500);
        require(decoded.frames().size()<count&&packed.length<=48<<20);
        System.out.println("FAST CLIP PASS "+count+" captured, "+decoded.frames().size()+" retained");
        for(int i=0;i<3;i++){
            require(r[i].done());
            byte[] data=r[i].finish().encode();
            var m=SnapMedia.parse("video",data);
            require(m.duration()==120000 && data.length<=limits[i]);
            require(m.frames().getLast().ms()>=119700 && m.frames().size()==fps[i]*120);
            require(i==2?m.sound().length==0:m.sound().length>11400000);
            if(i!=2){
                int pos=0;
                while(pos+2<m.sound().length && m.sound()[pos]==0 && m.sound()[pos+1]==0)pos+=2;
                int sample=(m.sound()[pos]&255)|(m.sound()[pos+1]<<8);
                require(Math.abs(sample-442)<30);
            }
            require(Photo.decode("last",m.frames().getLast().jpeg())!=null);
            System.out.printf("LONG CLIP PASS %dms %d fps %d frames last=%dms bytes=%d audio=%d%n",
                m.duration(),fps[i],m.frames().size(),m.frames().getLast().ms(),data.length,m.sound().length);
        }
    }
}
