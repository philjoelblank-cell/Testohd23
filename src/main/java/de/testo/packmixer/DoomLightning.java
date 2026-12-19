package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import java.util.HashMap;

/** Extract painted lightning once, then replay its shapes in short, localised bursts. */
final class DoomLightning {
    private static final HashMap<Identifier,DoomLightning> active=new HashMap<>();
    private final DynamicTexture texture;
    private final int[] original;
    private final java.util.Random random=new java.util.Random();
    private final Burst[] strikes=new Burst[4];
    private final Shape[] shapes;
    private final boolean night;
    private record Shape(int face,int center,int radius,int top,int end) {}
    private static final Shape[] DAY={new Shape(4,163,66,61,295),new Shape(4,378,92,42,289),
            new Shape(5,112,60,92,300),new Shape(5,402,56,111,290)};
    private static final Shape[] NIGHT={new Shape(3,283,74,113,247),new Shape(4,211,42,116,245)};
    private final byte[] glow;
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
        this.night=night; shapes=night?NIGHT:DAY;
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
            }
        }
        // Separate the painted light from its background. Feather the margins.
        glow=new byte[original.length];
        for(Shape s:shapes)lift(img,s,distance);
        if(night)lift(img,new Shape(5,436,45,145,244),distance);
        else {
            // The western stroke straddles the wrap from face 2 to face 3.
            for(int y=0;y<306;y++){
                int a=index(2,420,y),b=index(3,36,y);
                for(int x=421;x<548;x++){
                    int i=index(x<512?2:3,x%512,y);
                    double w=smooth(Math.min(Math.min(x-420,548-x)/20.,(306-y)/20.));
                    put(img,i,blend(original[i],blend(original[a],original[b],(x-420)/128.),w));
                }
                put(img,index(3,0,y),original[index(2,511,y)]);
            }
        }
        for(int i=0;i<4;i++)strikes[i]=new Burst(i+2);
        texture=new DynamicTexture(()->"Doom storm",img);
    }
    private int index(int face,int x,int y){return (face/3*side+y)*width+face%3*side+x;}
    private void put(NativeImage img,int i,int c){original[i]=c;img.setPixel(i%width,i/width,c);}
    private static double smooth(double t){t=Math.clamp(t,0.,1.);return t*t*(3-2*t);}
    private static int blend(int a,int b,double t){
        int f=(int)(256*t);
        return (a&0xff000000)|((((a&0xff00ff)*(256-f)+(b&0xff00ff)*f)>>>8)&0xff00ff)
            |((((a&0xff00)*(256-f)+(b&0xff00)*f)>>>8)&0xff00);
    }
    private void lift(NativeImage img,Shape s,byte[] distance){
        // Fill from nearby sky in two dimensions so a lone star cannot smear across a row.
        int w=s.radius*2+1,h=s.end-s.top;
        int[] fill=new int[w*h];
        for(int row=0;row<h;row++){
            int base=index(s.face,s.center-s.radius,s.top+row);
            for(int x=0;x<w;x++){
                int c=original[base+x];
                if(distance[base+x]<16 || (night && (c>>8&255)>155)){
                    int a=original[base],b=original[base+w-1];
                    if(night && s.top+row>=221 && Math.min(a>>8&255,b>>8&255)<6){
                        c=x<w/2?a:b;
                        fill[row*w+x]=c;
                        continue;
                    }
                    if(night && (a>>8&255)>155)a=b;
                    if(night && (b>>8&255)>155)b=a;
                    c=blend(a,b,x/(double)(w-1));
                }
                fill[row*w+x]=c;
            }
        }
        for(int k=0;k<55;k++)for(int row=1;row<h-1;row++){
            int base=index(s.face,s.center-s.radius,s.top+row);
            for(int x=1;x<w-1;x++){
                if(distance[base+x]>=16)continue;
                // Keep the horizon crisp where the bolt ends on the ridge.
                if(s.top+row>=(night?221:250))continue;
                int p=row*w+x;
                int a=fill[p-1],b=fill[p+1],c=fill[p-w],e=fill[p+w];
                int rb=((a&0xff00ff)+(b&0xff00ff)+(c&0xff00ff)+(e&0xff00ff)+0x20002)>>2;
                int g=((a&0xff00)+(b&0xff00)+(c&0xff00)+(e&0xff00)+0x200)>>2;
                fill[p]=0xff000000|(rb&0xff00ff)|(g&0xff00);
            }
        }
        for(int y=s.top;y<s.end;y++){
            int mid=index(s.face,s.center,y);
            for(int dx=1-s.radius;dx<s.radius;dx++){
                int i=mid+dx,d=distance[i];
                if(d>=23)continue;
                double edge=smooth(Math.min(s.radius-Math.abs(dx),Math.min(y-s.top,s.end-y))/8.);
                int bg=fill[(y-s.top)*w+dx+s.radius];
                int extra=(original[i]>>8&255)-(bg>>8&255);
                if(night && d>2 && extra>90 && (original[i]>>8&255)-(original[i]>>16&255)<16)continue;
                double core=Math.clamp(extra/175.,0.,1.)*Math.exp(-d*.36);
                glow[i]=(byte)(255*edge*smooth((23-d)/14.)*Math.min(1.,core+.29*Math.exp(-d*.15)));
                if(d<16)put(img,i,blend(original[i],bg,edge*smooth((16-d)/7.)));
            }
        }
    }
    static void update(Identifier id){
        var a=active.get(id);
        if(a!=null)a.animate(System.nanoTime());
    }
    private final class Burst {
        final int face;
        int center=-1,sign,count;
        Shape shape;
        double start,interval;
        boolean visible,scheduled;
        Burst(int face){this.face=face;}
        void choose(){
            int limit=night&&face==5?339:405;
            int x;
            do{x=random.nextInt(105,limit);}while(Math.abs(x-center)<100);
            center=x;
            shape=shapes[random.nextInt(shapes.length)];
            sign=random.nextBoolean()?1:-1;
            count=1+random.nextInt(3);
            interval=.36+random.nextDouble()*.09;
        }
        boolean tick(NativeImage img,double now){
            if(!scheduled){scheduled=true;start=now+((face%2)*.95)+random.nextDouble()*.45;}
            if(now<start)return false;
            if(shape==null){choose();start=now;}
            double elapsed=now-start;
            int pulse=Math.min(count-1,(int)(elapsed/interval));
            double age=elapsed-pulse*interval;
            boolean clearing=age>.55;
            if(clearing&&!visible)return false;
            // Each return stroke lights the same channel, followed by a slower green tail.
            double power=pulse==0?1.:pulse==1?.88:1.04;
            double flash=power*Math.exp(-Math.max(0,age-.065)*17);
            double tail=Math.exp(-age*6.8);
            for(int y=shape.top;y<shape.end;y++){
                int src=index(shape.face,shape.center,y),dst=index(face,center,y);
                double v=(y-shape.top)/(double)(shape.end-shape.top);
                double front=smooth((age+.032-v*.058)/.022);
                for(int x=1-shape.radius;x<shape.radius;x++){
                    int lum=glow[src+x]&255;
                    if(lum==0)continue;
                    int i=dst+sign*x,c=original[i];
                    if(!clearing){
                        double l=front*lum;
                        int r=Math.min(255,(c>>16&255)+(int)(l*(flash*1.13+.20*tail)));
                        int g=Math.min(255,(c>>8&255)+(int)(l*(flash*1.62+.81*tail)));
                        int b=Math.min(255,(c&255)+(int)(l*(flash*1.32+.34*tail)));
                        c=(c&0xff000000)|r<<16|g<<8|b;
                    }
                    img.setPixel(i%width,i/width,c);
                }
            }
            visible=!clearing;
            if(clearing){shape=null;start=now+.78+random.nextDouble()*1.08;}
            return true;
        }
    }
    private void animate(long now){
        if(now<next)return;
        next=now+33333333L;
        var img=texture.getPixels();
        if(img==null)return;
        boolean changed=false;
        for(Burst strike:strikes)changed|=strike.tick(img,now*1e-9);
        if(changed)texture.upload();
    }
}
