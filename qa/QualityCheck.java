package de.testo.packmixer.phone.ui;

import java.io.File;
import javax.imageio.ImageIO;
import de.testo.packmixer.phone.net.VideoPackets;

public class QualityCheck {
    static double score(int[] original,int w,int h,byte[] jpg){
        Photo decoded=Photo.decode("test",jpg);
        if(decoded==null)throw new AssertionError("JPEG");
        double sum=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int a=original[y*w+x],b=decoded.argb[(y*decoded.height/h)*decoded.width+x*decoded.width/w];
            for(int c=0;c<=16;c+=8){
                int delta=((a>>c)&255)-((b>>c)&255);
                sum+=delta*delta;
            }
        }
        return 10*Math.log10(65025.0*w*h*3/Math.max(1,sum));
    }
    static void report(String name,int[] pixels,int w,int h,byte[] old,byte[] fresh){
        double before=score(pixels,w,h,old),after=score(pixels,w,h,fresh);
        var image=Photo.decode("new",fresh);
        System.out.printf("QUALITY %s %.2f -> %.2f dB (%dx%d, %d bytes)%n",name,before,after,image.width,image.height,fresh.length);
        if(after<=before)throw new AssertionError(name);
    }
    public static void main(String[] args)throws Exception{
        var img=ImageIO.read(new File(args[0]));
        int w=img.getWidth(),h=img.getHeight();
        if(w!=1920||h!=1080)throw new AssertionError(w+"x"+h);
        int[] p=img.getRGB(0,0,w,h,null,0,w);
        report("camera",p,w,h,Photo.encode(p,w,h,w,h,.94f),Photo.encodeScaled(p,w,h));
        int[] down=new int[1280*720];
        for(int y=0;y<720;y++)for(int x=0;x<1280;x++)down[y*1280+x]=p[y*h/720*w+x*w/1280];
        report("snap",p,w,h,Photo.encode(down,1280,720,1280,720,.95f),Photo.still(p,w,h,w,h));
        var rate=new Photo.LiveRate();
        var frame=Photo.live("qa",(x,y)->p[y*w+x],w,h,false,rate.height());
        byte[] old=Photo.encode(down,1280,720,1280,720,.70f);
        if(old.length>VideoPackets.LIMIT)old=Photo.encode(down,1280,720,640,360,.60f);
        report("call",p,w,h,old,frame.jpeg());
        if(frame.jpeg().length>VideoPackets.LIMIT)throw new AssertionError();
        for(int i=0;i<15;i++)rate.sample(50000000,180000);
        if(rate.height()!=540)throw new AssertionError();
        for(int i=0;i<135;i++)rate.sample(10000000,40000);
        if(rate.height()!=1080)throw new AssertionError();
        System.out.println("Adaptive 1080/900/720/540 PASS");
    }
}
