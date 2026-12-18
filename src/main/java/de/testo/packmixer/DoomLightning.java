package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import java.util.HashMap;

/** Deform the actual lit paths in the two original atlases, fading to zero at face edges. */
final class DoomLightning {
    private static final HashMap<Identifier,DoomLightning> active=new HashMap<>();
    private final DynamicTexture texture;
    private final int[] original, offsets;
    private final int width,side;
    private long next;
    static void reset(){active.clear();}
    static Identifier load(Minecraft mc,Identifier source){
        Identifier id=Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID,"dynamic/doom/"+source.getPath());
        if(active.containsKey(id))return id;
        try(var in=mc.getResourceManager().open(source)){
            NativeImage img=NativeImage.read(in);
            if(img.getWidth()!=1536||img.getHeight()!=1024){img.close();return source;}
            var animation=new DoomLightning(img);
            mc.getTextureManager().register(id,animation.texture);
            active.put(id,animation);
            return id;
        }catch(Exception e){return source;}
    }
    private DoomLightning(NativeImage img){
        width=img.getWidth();side=width/3;
        original=new int[width*img.getHeight()];
        int[] work=new int[original.length];
        int n=0;
        for(int y=0;y<img.getHeight();y++)for(int x=0;x<width;x++)original[y*width+x]=img.getPixel(x,y);
        for(int y=0;y<side*2;y++)for(int face=y<side?2:0;face<3;face++){
            if(y%side>side*0.54)continue;
            int base=y*width+face*side;
            int end=1; // Exclude the first texel as well as the last on every face.
            for(int x=12;x<side-12;x++){
                int i=base+x,c=original[i],g=c>>8&255;
                if(g<142||g<(c&255)+12||g-(((original[i-11]>>8&255)+(original[i+11]>>8&255))/2)<32)continue;
                for(int k=Math.max(end,x-25);k<=Math.min(side-2,x+25);k++)work[n++]=base+k;
                end=x+26;
            }
        }
        offsets=java.util.Arrays.copyOf(work,n);
        texture=new DynamicTexture(()->"Doom storm",img);
    }
    static void update(Identifier id){
        var a=active.get(id);
        if(a!=null)a.animate(System.nanoTime());
    }
    private void animate(long now){
        if(now<next||offsets.length==0)return;
        next=now+33333333L;
        var img=texture.getPixels();
        if(img==null)return;
        double t=now*1e-9;
        int last=-1; double drift=0;
        for(int i:offsets){
            int x=i%width,y=i/width,u=x%side,v=y%side;
            int row=i/side;
            if(last!=row){
                last=row;
                drift=(6*Math.sin(t*3.4+v*.038+x/side*2)+2*Math.sin(t*7.2-v*.093))
                    *Math.min(1,Math.min(v,side-v)/26.0);
            }
            double d=drift*Math.min(1,Math.min(u-1,side-2-u)/22.0);
            int k=(int)Math.floor(d),f=(int)((d-k)*256),a=original[i+k],b=original[i+k+1];
            int rb=(((a&0xff00ff)*(256-f)+(b&0xff00ff)*f)>>>8)&0xff00ff;
            int green=(((a&0xff00)*(256-f)+(b&0xff00)*f)>>>8)&0xff00;
            img.setPixel(x,y,(a&0xff000000)|rb|green);
        }
        texture.upload();
    }
}
