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
            if(r[0].elapsed()>=audioAt){
                for(int i=0;i<2;i++){
                    short[] sound=new short[960];Arrays.fill(sound,(short)442);
                    require(r[i].route(sound,()->true));
                }
                audioAt+=20;
            }
            Thread.sleep(2);
        }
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
