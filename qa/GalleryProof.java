package de.testo.packmixer.phone;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;
import de.testo.packmixer.phone.ui.*;

final class GalleryProof implements Gfx {
    final BufferedImage screen = new BufferedImage(1664, 1024, BufferedImage.TYPE_INT_RGB);
    final Graphics2D g=screen.createGraphics();
    final ArrayDeque<Shape> clips = new ArrayDeque<>();
    final Font face = new Font("SansSerif",Font.PLAIN,9);
    int thumbnails;
    public void fill(int a,int b,int x,int y,int c) { g.setColor(new Color(c,true));g.fillRect(a,b,x-a,y-b); }
    public void text(String s,float x,float y,int c,float scale) {
        g.setColor(new Color(c,true));g.setFont(face.deriveFont(9*scale));
        g.drawString(s,x,y+8*scale);
    }
    public int fontHeight(){return 9;}
    public int textWidth(String s){return g.getFontMetrics(face).stringWidth(s);}
    public void pushClip(int x,int y,int x2,int y2){ clips.push(g.getClip()); g.clipRect(x,y,x2-x,y2-y); }
    public void popClip(){g.setClip(clips.pop());}
    public void image(Photo p,int x,int y,int w,int h){
        var b=new BufferedImage(p.width,p.height,BufferedImage.TYPE_INT_RGB);
        b.setRGB(0,0,p.width,p.height,p.argb,0,p.width);
        g.drawImage(b,x,y,w,h,null);
        if(p.key.startsWith("thumb-"))thumbnails++;
    }
    void render(FaceTimeService a,FaceTimeService b,FaceTimeService c) throws Exception {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        fill(0,0,1664,1024,0xff101823);
        text("TESTO STYLES   /   1.1.1      •      LOKALER UI-TEST",64,34,0xff70debb,2.4f);
        text("Dasselbe Foto in drei Galerien",64,79,0xfff1f5fe,5f);
        text("A sendet an B und C. B leitet zweimal an C und einmal an A zurück.",65,153,0xffb5c3d8,2.7f);
        int i=0;
        for(var svc : new FaceTimeService[]{a,b,c}){
            int x=72+524*i;
            int msgs=svc.chats().stream().mapToInt(u->(int)svc.messages(u.id).stream().filter(m->m.hasPhoto()).count()).sum();
            text("Handy "+(char)('A'+i)+"   ·   "+msgs+" Fotonachrichten",x+5,241,0xfff1f5fe,2.7f);
            g.translate(x,296);g.scale(1.95,1.95);g.setClip(-4,-4,222,323);
            var ui=new PhoneUI(svc);ui.showCallIfAny();ui.open(Apps.gallery(ui));
            thumbnails=0;
            ui.render(this,212,312,-100,-100,System.currentTimeMillis());
            if (thumbnails!=1)throw new AssertionError("gallery thumbnails: "+thumbnails);
            g.setClip(null);g.scale(1/1.95,1/1.95);g.translate(-x,-296);
            text(thumbnails+" Galeriebild",x+6,931,0xff70debb,2.7f);
            i++;
        }
        g.dispose();ImageIO.write(screen,"png",new File("Galerietest.png"));
    }
}
