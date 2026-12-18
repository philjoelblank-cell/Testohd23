package de.testo.packmixer.phone;
import de.testo.packmixer.phone.ui.Photo;
import static de.testo.packmixer.phone.PhoneCheck.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.imageio.ImageIO;
import java.io.*;
public class FrameRateCheck {
 public static void main(String[] args)throws Exception{
  FaceTimeService.loopbackOnly=true;
  var a=phone("TestA");var b=phone("TestB");
  try{
   waitUntil(()->a.user(b.me().id)!=null && b.user(a.me().id)!=null,"directory");
   a.addContact("TestB",PhoneCheck::done);b.addContact("TestA",PhoneCheck::done);
   a.startCall(b.me().id,PhoneCheck::done);
   waitUntil(()->b.callState()==FaceTimeService.CallState.INCOMING,"ringing");b.acceptCall();
   waitUntil(()->a.videoReady() && b.videoReady(),"ready");
   for(String f:args)for(String mode:new String[]{"Full","Smooth"}){
    var img=ImageIO.read(new File(f)); int w=img.getWidth(),h=img.getHeight(); var px=img.getRGB(0,0,w,h,null,0,w);
    var sent=new AtomicInteger();
    long start=System.nanoTime(),until=start+5000000000L;
    var encoder=CompletableFuture.runAsync(()->{
     var rate=new Photo.LiveRate();
     while(System.nanoTime()<until){
      long begin=System.nanoTime();
      var live=Photo.live("local",(x,y)->px[y*w+x],w,h,false,mode.equals("Full")?1080:rate.height());
      byte[] data=live.jpeg();
      rate.sample(System.nanoTime()-begin,data.length);
      a.publishFrame(a.videoEpoch(),live.preview(),data); sent.incrementAndGet();
      java.util.concurrent.locks.LockSupport.parkNanos(Math.max(16666667L,data.length*250L)-(System.nanoTime()-begin));
     }
    });
    int n=0;Photo last=b.remoteFrame();
    var sizes=new java.util.TreeMap<Integer,Integer>();
    while(System.nanoTime()<until+200000000L){
     Runnable r=main.poll();if(r!=null)r.run();else Thread.sleep(1);
     var frame=b.remoteFrame();if(frame!=null&&frame!=last){n++;last=frame;sizes.merge(frame.height,1,Integer::sum);}
    }
    encoder.join();
    require(n>0,"missing frames");
    System.out.println(f+" "+mode+" in 5s attempts="+sent+" received="+n+" fps="+n/5.0+" heights="+sizes);
   }
   a.endCall();
  }finally{a.stop();b.stop();}
 }
}
