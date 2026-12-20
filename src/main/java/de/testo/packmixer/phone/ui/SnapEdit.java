package de.testo.packmixer.phone.ui;

import de.testo.packmixer.phone.snap.SnapMedia;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.io.IOException;

/** Normalised edits are applied identically at preview and export resolution. */
final class SnapEdit {
    static final int[] INK={0xffffffff,0xffff496b,0xff5dffe0,0xffffdd64,0xff181428};
    static final String[] FONTS={"SansSerif","Serif","Monospaced"};
    record Mark(float x,float y,float endX,float endY,String label,int ink,int font){}
    record State(List<Mark> marks,int light,int contrast,int filter,int start,int end,boolean muted){}
    final ArrayList<Mark> marks=new ArrayList<>();
    final java.util.Deque<State> undo=new java.util.ArrayDeque<>();
    int light,contrast,filter,start,end,color,font,version;
    boolean muted;
    SnapEdit(int duration){end=duration;}
    State state(){return new State(List.copyOf(marks),light,contrast,filter,start,end,muted);}
    void before(){if(undo.size()==18)undo.removeLast();undo.push(state());version++;}
    void undo(){
        if(undo.isEmpty())return;
        var s=undo.pop();marks.clear();marks.addAll(s.marks);light=s.light;contrast=s.contrast;filter=s.filter;
        start=s.start;end=s.end;muted=s.muted;version++;
    }
    void mark(float x,float y,float ex,float ey,String label){
        if(marks.size()<420){marks.add(new Mark(x,y,ex,ey,label,INK[color],font));version++;}
    }
    static boolean clean(State s){return s.marks.isEmpty()&&s.filter==0&&s.light==0&&s.contrast==0;}
    private static int tone(int v,State s){return Math.clamp(Math.round((v-128)*(1+s.contrast/100f))+128+s.light,0,255);}
    static Photo draw(Photo src,State s) {
        if(src==null||clean(s))return src;
        int w=src.width,h=src.height;
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        int[] pixels=src.argb.clone();
        for(int i=0;i<pixels.length;i++){
            int p=pixels[i],r=p>>16&255,g=p>>8&255,b=p&255;
            if(s.filter==1)r=g=b=(r*3+g*6+b)/10;
            if(s.filter==2){r+=24;b-=18;}
            if(s.filter==3){r-=10;g+=6;b+=22;}
            pixels[i]=0xff000000|tone(r,s)<<16|tone(g,s)<<8|tone(b,s);
        }
        img.setRGB(0,0,w,h,pixels,0,w);
        Graphics2D g=img.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setStroke(new BasicStroke(Math.max(2,w/85f),BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            for(var m:s.marks){
                int x=Math.round(w*m.x),y=Math.round(h*m.y);
                g.setColor(new Color(m.ink,true));
                if(m.label.isEmpty())g.drawLine(x,y,Math.round(m.endX*w),Math.round(m.endY*h));
                else{
                    int size=Math.min(w,h)/(m.label.length()<=2?5:11);
                    g.setFont(new Font(FONTS[m.font],Font.BOLD,size));
                    int len=g.getFontMetrics().stringWidth(m.label);
                    if(len>w-6){g.setFont(g.getFont().deriveFont(Math.max(1f,(w-8f)*size/len)));len=g.getFontMetrics().stringWidth(m.label);}
                    int left=Math.max(2,Math.min(x-len/2,w-len-2)),base=Math.max(g.getFontMetrics().getAscent(),Math.min(y+size/3,h-g.getFontMetrics().getDescent()));
                    g.setColor(new Color(0x90000000,true));g.drawString(m.label,left+2,base+2);
                    g.setColor(new Color(m.ink,true));g.drawString(m.label,left,base);
                }
            }
        }finally{g.dispose();}
        img.getRGB(0,0,w,h,pixels,0,w);
        return new Photo(src.key,w,h,pixels);
    }
    static SnapMedia export(SnapMedia src,State edits,int cap)throws IOException{
        if(src.h264()){
            byte[] audio=src.audioSlice(edits.start,edits.end,edits.muted);
            if(clean(edits)&&edits.start==0&&edits.end==src.duration())
                return edits.muted?new SnapMedia("video",src.duration(),src.frames(),audio,src.avc(),src.wide()):src;
            try(var read=new de.testo.packmixer.phone.snap.SnapAvc.Reader();
                var write=new de.testo.packmixer.phone.snap.SnapAvc.Writer(src.wide(),cap,60)){
                int first=src.index(edits.start);
                for(int i=first;i<src.frames().size();i++){
                    int t=src.frames().get(i).ms();
                    if(t>=edits.end&&i>first)break;
                    if(Thread.currentThread().isInterrupted())throw new IOException();
                    write.write(Math.max(0,t-edits.start),draw(read.get(src,i,1),edits).argb);
                }
                return write.finish(edits.end-edits.start,audio);
            }
        }
        var clip=src.cut(edits.start,edits.end,edits.muted);
        if(clean(edits)||src.voice())return clip;
        int used=(clip.duration()>15000&&clip.sound().length>=6?clip.sound().length/6*(clip.duration()>60000?1:2):clip.sound().length)+(src.still()?0:16);
        var out=new ArrayList<SnapMedia.Frame>();
        for(var f:clip.frames()){
            if(Thread.currentThread().isInterrupted())throw new IOException();
            Photo p=draw(Photo.decode("edit",f.jpeg()),edits);
            if(p==null)throw new IOException();
            byte[] data=src.still()?Photo.still(p.argb,p.width,p.height,p.width,p.height):SnapMedia.videoFrame(p.argb,p.width,p.height,(cap-used)/(clip.frames().size()-out.size())-8);
            if(data==null||(used+=data.length+8)>cap)throw new IOException();
            out.add(new SnapMedia.Frame(f.ms(),data));
        }
        return new SnapMedia(src.type(),clip.duration(),out,clip.sound());
    }
}

