package de.testo.packmixer.phone.ui;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** A decoded photo (ARGB pixels). {@link #key} is unique and used by renderers to cache textures. */
public final class Photo {
    public static final int MAX_W = 1920, MAX_H = 1080;

    public final String key;
    public final int width, height;
    public final int[] argb;

    public Photo(String key, int width, int height, int[] argb) {
        this.key = key; this.width = width; this.height = height; this.argb = argb;
    }

    public static Photo decode(String key, byte[] jpeg) {
        return decode(key, jpeg, 2048, 2048, 1);
    }

    public static Photo decode(String key, byte[] jpeg, int maxW, int maxH, int sub) {
        if (jpeg == null || jpeg.length > 4_000_000) return null;
        try (var in = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
            var reader = ImageIO.getImageReadersByFormatName("jpeg").next();
            BufferedImage img;
            try {
                reader.setInput(in, true, true);
                if (reader.getWidth(0) > maxW || reader.getHeight(0) > maxH) return null;
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(sub, sub, 0, 0);
                img = reader.read(0, params);
            } finally { reader.dispose(); }
            int w = img.getWidth(), h = img.getHeight();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
            return new Photo(key, w, h, px);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Downscales a captured frame (ARGB, row-major) to at most 1920x1080 and encodes it as JPEG.
     */
    public static byte[] encodeScaled(int[] argb, int srcW, int srcH) {
        return still(argb,srcW,srcH,MAX_W,MAX_H);
    }

    /** Keep fine coloured edges on stills without exceeding the existing transfer cap. */
    public static byte[] still(int[] argb,int w,int h,int maxW,int maxH){
        byte[] data=encode(argb,w,h,maxW,maxH,.99f);
        if(data!=null && data.length<=2_500_000)return data;
        data=encode(argb,w,h,maxW,maxH,.92f);
        return data!=null&&data.length<=2_500_000?data:encode(argb,w,h,maxW,maxH,.85f);
    }

    @FunctionalInterface public interface Pixels { int read(int x,int y); }
    public record Live(Photo preview,byte[] jpeg) {}

    /** Sample directly from the world buffer. Never JPEG-decode our own thumbnail. */
    public static Live live(String key,Pixels source,int width,int height,boolean portrait,int cap){
        int a=portrait?9:16,b=portrait?16:9;
        int cropH=Math.min(height,width*b/a),cropW=cropH*a/b;
        if(cropW<1)return null;
        int h=Math.min(cap,cropH),w=Math.max(1,h*a/b);
        int[] pixels=new int[w*h];
        int x0=(width-cropW)/2,y0=(height-cropH)/2;
        int[] xs=new int[w];
        for(int x=0;x<w;x++)xs[x]=x0+x*cropW/w;
        for(int y=0;y<h;y++){
            int row=y0+y*cropH/h;
            for(int x=0;x<w;x++)pixels[y*w+x]=source.read(xs[x],row);
        }
        byte[] bytes=encodeHD(pixels,w,h);
        if(bytes==null)return null;
        int step=Math.max(1,(h+539)/540),pw=Math.max(1,w/step),ph=Math.max(1,h/step);
        int[] thumb=new int[pw*ph];
        for(int y=0;y<ph;y++)for(int x=0;x<pw;x++)
            thumb[y*pw+x]=pixels[y*step*w+x*step]|0xff000000;
        return new Live(new Photo(key,pw,ph,thumb),bytes);
    }

    /** Hysteresis prevents a quality change on each frame. Retain the 32 Mbit/s budget. */
    public static final class LiveRate {
        private int height=1080,slow,fast;
        public int height(){return height;}
        public void reset(){height=1080;slow=fast=0;}
        public void sample(long elapsed,int bytes){
            long cost=Math.max(elapsed,bytes*250L);
            slow=cost>44_000_000L?slow+1:0;
            fast=cost<25_000_000L?fast+1:0;
            if(slow>=5){height=height==1080?900:height==900?720:540;slow=0;}
            if(fast>=45){height=height==540?720:height==720?900:1080;fast=0;}
        }
    }

    public static byte[] encodeHD(int[] pixels,int w,int h){
        int limit=de.testo.packmixer.phone.net.VideoPackets.LIMIT;
        byte[] data=encode(pixels,w,h,w,h,.88f);
        if(data==null||data.length<=limit)return data;
        if(data.length<=limit*1.18){
            data=encode(pixels,w,h,w,h,.86f);
            if(data!=null&&data.length<=limit)return data;
        }
        // Reduce compression quality first for modest overshoots, then the frame size.
        int target=data.length<limit*1.35?h:Math.min(h,(int)(h*Math.sqrt((double)limit/data.length)));
        data=encode(pixels,w,h,w,Math.max(1,target),.76f);
        if(data!=null&&data.length<=limit)return data;
        if(target>540){
            data=encode(pixels,w,h,w,Math.min(720,target*4/5),.72f);
            if(data!=null&&data.length<=limit)return data;
        }
        data=encode(pixels,w,h,w,Math.min(h,360),.65f);
        return data!=null&&data.length<=limit?data:null;
    }

    public static byte[] encodeVideo(int[] pixels, int width, int height) {
        for (float q : new float[]{.87f, .74f, .56f}) {
            byte[] data = encode(pixels, width, height, 405, 720, q);
            if (data != null && data.length <= de.testo.packmixer.phone.net.VideoPackets.LEGACY_LIMIT) return data;
        }
        return encode(pixels, width, height, 270, 480, .65f);
    }

    public static byte[] encode(int[] argb, int srcW, int srcH, int maxW, int maxH, float quality) {
        float s = Math.min(1f, Math.min(maxW / (float) srcW, maxH / (float) srcH));
        int w = Math.max(1, Math.round(srcW * s)), h = Math.max(1, Math.round(srcH * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        // box filter: average all source pixels that fall into each target pixel
        if (w == srcW && h == srcH) System.arraycopy(argb,0,((java.awt.image.DataBufferInt)out.getRaster().getDataBuffer()).getData(),0,w*h);
        else for (int y = 0; y < h; y++) {
            int sy0 = y * srcH / h, sy1 = Math.max(sy0 + 1, (y + 1) * srcH / h);
            for (int x = 0; x < w; x++) {
                int sx0 = x * srcW / w, sx1 = Math.max(sx0 + 1, (x + 1) * srcW / w);
                long r = 0, g = 0, b = 0, n = 0;
                for (int yy = sy0; yy < sy1; yy++) for (int xx = sx0; xx < sx1; xx++) {
                    int p = argb[yy * srcW + xx];
                    r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
                }
                out.setRGB(x, y, (int) ((r / n) << 16 | (g / n) << 8 | (b / n)));
            }
        }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            try (ImageOutputStream ios = new javax.imageio.stream.MemoryCacheImageOutputStream(bos)) {
                writer.setOutput(ios);
                javax.imageio.metadata.IIOMetadata meta=null;
                if(quality>=.97f){
                    meta=writer.getDefaultImageMetadata(javax.imageio.ImageTypeSpecifier.createFromRenderedImage(out),param);
                    String format=meta.getNativeMetadataFormatName();
                    var root=(javax.imageio.metadata.IIOMetadataNode)meta.getAsTree(format);
                    var components=root.getElementsByTagName("componentSpec");
                    for(int i=0;i<components.getLength();i++){
                        var c=(javax.imageio.metadata.IIOMetadataNode)components.item(i);
                        c.setAttribute("HsamplingFactor","1");
                        c.setAttribute("VsamplingFactor","1");
                    }
                    meta.setFromTree(format,root);
                }
                writer.write(null, new IIOImage(out, null, meta), param);
            } finally {
                writer.dispose();
            }
            return bos.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
