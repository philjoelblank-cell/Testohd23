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
    private final float[] weights;
    private final int width,side;
    private long next;
    static void reset(){active.clear();}
    static Identifier load(Minecraft mc,Identifier source){
        Identifier id=Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID,"dynamic/doom/"+source.getPath());
        if(active.containsKey(id))return id;
        try(var in=mc.getResourceManager().open(source)){
            NativeImage img=NativeImage.read(in);
            if(img.getWidth()!=1536||img.getHeight()!=1024){img.close();return source;}
            var animation=new DoomLightning(img,source.getPath().endsWith("/sky2.png"));
            mc.getTextureManager().register(id,animation.texture);
            active.put(id,animation);
            return id;
        }catch(Exception e){return source;}
    }
    // The painted night atlas contains hundreds of green stars and a bright eclipse.
    // Only long connected strokes can seed a moving bolt. Bridge gaps of one texel.
    private void retainBolts(byte[] mask){
        int[] queue=new int[side*side];
        for(int face=2;face<6;face++){
            int base=face/3*side*width+face%3*side;
            for(int y=0;y<side;y++)for(int x=0;x<side;x++){
                int start=base+y*width+x;
                if(mask[start]!=0)continue;
                int count=1,bottom=y;
                queue[0]=start;
                mask[start]=-1;
                for(int head=0;head<count;head++){
                    int p=queue[head],row=(p-base)/width;
                    bottom=Math.max(bottom,row);
                    // Candidates already have a horizontal margin of 12 pixels.
                    for(int dy=Math.max(-2,-row);dy<=2 && row+dy<side;dy++)
                        for(int dx=-2;dx<=2;dx++){
                            int q=p+dy*width+dx;
                            if(mask[q]==0){mask[q]=-1;queue[count++]=q;}
                        }
                }
                byte mark=(byte)(bottom-y>=32 ? -1 : 48);
                for(int j=0;j<count;j++)mask[queue[j]]=mark;
            }
        }
        for(int i=0;i<mask.length;i++)if(mask[i]==-1)mask[i]=0;
    }
    private DoomLightning(NativeImage img,boolean night){
        width=img.getWidth();side=width/3;
        original=new int[width*img.getHeight()];
        // Grow a continuous two-dimensional mask across dim parts of the same bolt.
        // Fade the displacement smoothly instead of switching whole scanlines.
        byte[] distance=new byte[original.length];
        java.util.Arrays.fill(distance,(byte)48);
        int n=0;
        for(int y=0;y<img.getHeight();y++)for(int x=0;x<width;x++)original[y*width+x]=img.getPixel(x,y);
        for(int y=0;y<side*2;y++)for(int face=y<side?2:0;face<3;face++){
            if(y%side>side*0.54)continue;
            // Keep the eclipse rim above its fork out of the seed mask (512 px faces).
            if(night && y>=side && face==2 && y-side<152)continue;
            int base=y*width+face*side;
            for(int x=12;x<side-12;x++){
                int i=base+x,c=original[i],g=c>>8&255;
                if(g>=142&&g>=(c&255)+12&&g-(((original[i-11]>>8&255)+(original[i+11]>>8&255))/2)>=32)
                    distance[i]=0;
            }
        }
        if(night)retainBolts(distance);
        // Two chamfer passes per face. No sampling or propagation across atlas boundaries.
        for(int face=2;face<6;face++){
            int base=face/3*side*width+face%3*side;
            for(int y=1;y<side-1;y++)for(int x=1;x<side-1;x++){
                int i=base+y*width+x;
                distance[i]=(byte)Math.min(distance[i],1+Math.min(distance[i-1],distance[i-width]));
            }
            for(int y=side-2;y>0;y--)for(int x=side-2;x>0;x--){
                int i=base+y*width+x;
                distance[i]=(byte)Math.min(distance[i],1+Math.min(distance[i+1],distance[i+width]));
                if(distance[i]<(night?24:48))n++;
            }
        }
        offsets=new int[n];weights=new float[n];
        int k=0;
        for(int i=0;i<distance.length;i++)if(distance[i]<(night?24:48)){
            int x=i%side,y=i/width%side;
            if(x==0||x==side-1||y==0||y==side-1)continue;
            float t=Math.min(1f,night?(24-distance[i])/19f:(48-distance[i])/31f);
            if(night && i/width>=side && i%width>=2*side)
                t*=Math.clamp((y-144)/18f,0f,1f);
            float edge=Math.min(1f,Math.min(x-1,side-2-x)/22f);
            offsets[k]=i;
            weights[k++]=t*t*(3-2*t)*edge;
        }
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
        int last=-1; double drift=0,pulse=0;
        for(int point=0;point<offsets.length;point++){
            int i=offsets[point];
            int x=i%width,y=i/width,v=y%side;
            int row=i/side;
            if(last!=row){
                last=row;
                // Travelling charge, then a soft return stroke. Each direction has its own phase.
                double phase=t/(4.7+.51*(row%3))+.29*(row%3)+(y/side)*.43-v*.00029;
                phase=phase-Math.floor(phase)-.26;
                pulse=Math.exp(-phase*phase*230)+.35*Math.exp(-Math.pow((phase-.125)*16,2));
                drift=(6*Math.sin(t*3.4+v*.038+x/side*2)+2*Math.sin(t*7.2-v*.093))
                    *Math.min(1,Math.min(v,side-v)/26.0);
            }
            double d=drift*weights[point];
            int k=(int)Math.floor(d),f=(int)((d-k)*256),a=original[i+k],b=original[i+k+1];
            int rb=(((a&0xff00ff)*(256-f)+(b&0xff00ff)*f)>>>8)&0xff00ff;
            int green=(((a&0xff00)*(256-f)+(b&0xff00)*f)>>>8)&0xff00;
            int c=rb|green;
            double light=weights[point]*pulse;
            int red=Math.min(255,(c>>16)+(int)(light*54));
            int g=Math.min(255,(c>>8&255)+(int)(light*86));
            int blue=Math.min(255,(c&255)+(int)(light*65));
            img.setPixel(x,y,(a&0xff000000)|red<<16|g<<8|blue);
        }
        texture.upload();
    }
}
