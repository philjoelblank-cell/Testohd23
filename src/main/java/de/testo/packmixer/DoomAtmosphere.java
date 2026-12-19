package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Direction-space storm layers. Bake once on pack load, rotate on the GPU. */
final class DoomAtmosphere {
    static final Identifier VEIL=Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID,"dynamic/doom/veil");
    static final Identifier EYE=Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID,"dynamic/doom/eye");
    static Identifier vortex;
    private static final long ORIGIN=System.nanoTime();
    static double seconds(){return (System.nanoTime()-ORIGIN)*1e-9;}
    static float angle(Identifier layer,double t){
        if(VEIL.equals(layer))return (float)((t*.051+.07*Math.sin(t*.43))%(Math.PI*2));
        if(EYE.equals(layer))return (float)((-.23*t-.11*Math.sin(t*.81))%(Math.PI*2));
        if(layer.equals(vortex))return (float)((t*.127)%(Math.PI*2));
        return 0;
    }
    static float opacity(Identifier layer,double t){
        if(VEIL.equals(layer))return (float)(.77+.16*Math.sin(.93*t)+.06*Math.sin(2.2*t));
        if(EYE.equals(layer))return (float)(.8+.18*Math.sin(t*1.52));
        return 1;
    }
    private static double hash(int x,int y,int z){
        int n=x*73856093 ^ y*19349663 ^ z*83492791;
        n=(n^(n>>>16))*0x7feb352d;
        n=(n^(n>>>15))*0x846ca68b;
        return ((n^(n>>>16))&65535)/65535.0;
    }
    private static double smooth(double a){return a*a*(3-2*a);}
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double plane(int x,int y,int z,double u,double v){
        return mix(mix(hash(x,y,z),hash(x+1,y,z),u),mix(hash(x,y+1,z),hash(x+1,y+1,z),u),v);
    }
    private static double noise(double x,double y,double z){
        int i=(int)Math.floor(x),j=(int)Math.floor(y),k=(int)Math.floor(z);
        double u=smooth(x-i),v=smooth(y-j);
        return mix(plane(i,j,k,u,v),plane(i,j,k+1,u,v),smooth(z-k));
    }
    private static double bell(double x){return Math.exp(-x*x);}
    private static int pixel(double opacity,double light){
        int a=(int)(255*Math.clamp(opacity,0,1));
        double f=Math.clamp(light,0,1);
        return a<<24 | (int)(9+172*f*f)<<16 | (int)(67+188*f)<<8 | (int)(48+159*f);
    }
    static void bake(Minecraft mc,Identifier id){
        boolean eye=id.equals(EYE);
        int size=384;
        NativeImage img=new NativeImage(3*size,2*size,true);
        for(int face=1;face<6;face++)for(int j=0;j<size;j++)for(int i=0;i<size;i++){
            double[] p=PackExtras.faceToBox(face,2.0*i/(size-1)-1,-1,2.0*j/(size-1)-1);
            double len=Math.sqrt(p[0]*p[0]+p[1]*p[1]+p[2]*p[2]);
            double x=p[0]/len,y=p[1]/len,z=p[2]/len;
            if(y<.012 || (eye&&y<.52) || (!eye&&y>.96))continue;
            double az=Math.atan2(z,x);
            double n=noise(x*6,y*9,z*6)*.56+noise(x*15,y*26,z*15)*.27+
                noise(x*37,y*55,z*37)*.12+noise(x*81,y*102,z*81)*.05;
            int color;
            if(eye){
                double r=Math.acos(Math.min(1,y));
                double twist=3*az+15*r+2.6*(n-.5);
                double arms=Math.pow(.5+.5*Math.cos(twist),5);
                double thread=bell(Math.sin(twist*.5)*10);
                double disc=bell((r-.112)/.022)+.46*bell((r-.13)/.063);
                double edge=smooth(Math.clamp((y-.52)/.25,0,1))*smooth(Math.min(1,r/.095));
                double glow=(arms*(.12+.54*n)+.36*thread)*edge;
                color=pixel(glow+.73*disc, .33+.45*n+.38*thread+.53*disc);
            }else{
                double wave=.29+.089*Math.sin(az*3)+.052*Math.sin(az*7+1.6)+.035*Math.sin(az*11);
                double d=y-wave-(n-.5)*.084;
                double rays=noise(x*132,y*4,z*132)*.6+noise(x*47,y*2,z*47)*.4;
                double ribbon=bell(d/(d<0?.028:.15))*(.12+.62*rays*rays)+.22*bell(d/.014);
                double cloud=Math.max(0,n-.42)*.84*bell((y-.51)/.34);
                double edge=smooth(Math.clamp((y-.012)/.12,0,1))*smooth(Math.clamp((.96-y)/.24,0,1));
                color=pixel(edge*(cloud+ribbon),.14+.41*n+.68*ribbon);
            }
            img.setPixel((face%3)*size+i,(face/3)*size+j,color);
        }
        mc.getTextureManager().register(id,new DynamicTexture(()->"Doom atmosphere",img));
    }
}
