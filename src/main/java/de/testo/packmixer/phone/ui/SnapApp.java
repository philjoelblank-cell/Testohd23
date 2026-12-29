package de.testo.packmixer.phone.ui;

import de.testo.packmixer.phone.snap.*;
import de.testo.packmixer.phone.ui.PhoneUI.Ui;
import de.testo.packmixer.phone.ui.PhoneUI.ScrollArea;
import java.util.*;
import java.util.concurrent.*;
import static de.testo.packmixer.phone.net.Json.*;

/** Mouse-first Snap screens in the same coordinate system as the other phone apps. */
public final class SnapApp extends Apps.App {
    public enum Page { HOME,CAMERA,EDIT,VIEW,FRIENDS,PERSON,CHAT,GALLERY,SETTINGS,REPORT }
    public Page page=Page.HOME;
    private static final int MINT=0xffa6f6dc,INK=0xff15192f,RED=0xffff879f;
    private final SnapSession s;
    private Ui u;
    private int w,h,bg,card,fg,sub;
    private long opened,countdown,started;
    private int delay,mode;
    private boolean chatsOnly,microphone,playing,decoding,choosing,favourites;
    private final TextField search=field("Name oder Nummer",36),input=field("Nachricht",420),caption=field("Dein Text",32),
        alias=field("Anzeigename",24),reason=field("Grund",180);
    private final ScrollArea scroll=new ScrollArea();
    public SnapMedia media;
    public String peer="",reply="";
    private String flag="",lastRead="",sticker="";
    private SnapEdit edit;
    private Photo preview;
    private int frame=-1,revision=-1,penX,penY,penW,penH;
    private float prevX,prevY;
    private boolean pen;
    private final Map<String,Long> pending=new HashMap<>();
    private final Map<String,String> labels=new HashMap<>();
    private final Map<String,Photo> thumbs=new LinkedHashMap<>();
    private final Set<String> loading=new HashSet<>();
    private SnapSession.Media selected;
    private String toast="";
    private long flash;
    private static TextField field(String label,int n){return new TextField(label,false,n);}
    public SnapApp(PhoneUI phone){
        super(phone);s=phone.svc.snap;
        if(s.link!=null)alias.set(str(obj(s.link.state,"profile"),"display"));
        input.onSubmit=this::sendText;
        search.onSubmit=this::find;
        opened=System.currentTimeMillis();
    }
    @Override boolean dark(){return !s.light||page==Page.CAMERA;}
    public void close(){stop();choosing=false;recipients.clear();s.leave();media=null;preview=null;thumbs.clear();countdown=0;playing=false;microphone=false;}
    public void go(Page target){
        if(page==Page.CAMERA||s.recorder.recording())s.leave();
        else s.epoch++;
        if(target==Page.HOME)chatsOnly=false;
        stop();countdown=0;pen=false;page=target;opened=System.currentTimeMillis();
        phone.activeField=null;scroll.offset=0;scroll.max=0;scroll.stickToBottom=target==Page.CHAT;
        if(target==Page.CAMERA){s.camera=true;s.epoch++;s.jpeg=null;s.live=null;microphone=false;mode=0;}
        if(target==Page.HOME){media=null;preview=null;edit=null;selected=null;choosing=false;reply="";input.clear();}
        if(target==Page.SETTINGS&&s.link!=null)alias.set(str(obj(s.link.state,"profile"),"display"));
    }
    public void openPerson(String id){if(!peer.equals(id)){flag=reply="";input.clear();}peer=id;go(Page.PERSON);}
    private void back(){
        if(s.recorder.recording()){s.recorder.cancel();s.epoch++;mode=0;microphone=false;s.camera=true;s.notice="Abgebrochen";return;}
        if(page==Page.HOME)phone.back();
        else if(page==Page.REPORT)go(Page.PERSON);
        else if(page==Page.PERSON||page==Page.CHAT){choosing=false;go(Page.FRIENDS);}
        else if(page==Page.EDIT)go(Page.VIEW);
        else if(page==Page.FRIENDS&&choosing){choosing=false;go(Page.VIEW);}
        else go(Page.HOME);
    }
    private void box(int x,int y,int width,int height,int c){Draw.roundRect(u.offset(),x,y,width,height,Math.min(10,height/2),c);}
    private String fit(String t,int size){return Draw.ellipsize(u.offset(),t,Math.max(1,size));}
    private void text(String t,int x,int y,int c){u.text(t,x,y,c);}
    private void center(String t,int x,int y,int c){Draw.textCentered(u.offset(),t,x,y,c,1);}
    private void btn(String t,int x,int y,int width,int height,int color,Runnable click){
        boolean over=u.button(x,y,width,height,click);
        box(x,y,width,height,over?Draw.lerp(color,fg,.16f):color);
        center(fit(t,width-5),x+width/2,y+(height-8)/2,color==MINT||color==RED?INK:fg);
    }
    private void pair(String a,String b,int y,Runnable left,Runnable right){
        int n=(w-20)/2;btn(a,8,y,n,20,card,left);btn(b,12+n,y,n,20,MINT,right);
    }
    private void single(String label,int y,Runnable run){btn(label,8,y,w-16,22,card,run);}
    private void heading(String title){
        btn(page==Page.HOME?"×":"‹",7,20,21,19,card,this::back);
        text(fit(title,w-63),33,26,fg);
        if(!s.recorder.recording()){
            btn(page==Page.HOME?"":"⌂",w-28,20,21,19,card,()->go(page==Page.HOME?Page.SETTINGS:Page.HOME));
            if(page==Page.HOME)Draw.iconGear(u.offset(),w-18,29,13,fg,card);
        }
    }
    @Override void render(Ui ui,int width,int height){
        u=ui;w=width;h=height;
        bg=dark()?0xff101024:0xfff6f4ff;card=dark()?0xff252541:0xffe6e2fc;
        fg=dark()?0xfff5f7ff:0xff131c33;sub=dark()?0xffbbbada:0xff51496e;
        u.fill(0,0,w,h,bg);
        labels.clear();
        if(s.link!=null)for(var c:list(s.link.state,"contacts"))labels.put(str(c,"id"),display(c));
        switch(page){
            case HOME -> home();
            case CAMERA -> camera();
            case VIEW,EDIT -> viewer();
            case FRIENDS -> friends();
            case PERSON -> person();
            case CHAT -> chat();
            case GALLERY -> gallery();
            case SETTINGS -> settings();
            case REPORT -> report();
        }
        if(s.link!=null&&!s.link.error.isEmpty()){s.notice=s.link.error;s.link.error="";}
        if(!s.notice.isEmpty()){toast=s.notice;s.notice="";flash=u.now+2000;}
        if(s.link!=null && s.link.progress>=0){
            int n=s.link.progress;
            box(8,h-31,w-16,16,card);box(8,h-31,(w-16)*n/100,16,0xff376572);center(n+" %",w/2,h-27,0xffffffff);
        }else if((flash>u.now||s.busy)&&!s.recorder.recording()){
            boolean picker=page==Page.FRIENDS&&choosing;
            int y=picker?21:42,bannerWidth=picker?w-62:w-16;
            box((w-bannerWidth)/2,y,bannerWidth,18,0xff35415d);center(fit(s.busy?"Verarbeite …":toast,bannerWidth-6),w/2,y+5,0xffffffff);
        }
        float fade=1f-Math.clamp((u.now-opened)/155f,0f,1f);
        if(fade>0)u.fill(0,17,w,h-12,Draw.alpha(bg,fade*.66f));
    }
    private void mochi(int x,int y,int r,int tint,boolean wink){
        var g=u.offset();
        Draw.roundRect(g,x-r,y-r+2,2*r,2*r-2,r-2,tint);
        int d=r/3;
        Draw.circle(g,x-d,y,2,INK);
        if(wink)u.fill(x+d-2,y,x+d+3,y+1,INK);
        else Draw.circle(g,x+d,y,2,INK);
        u.fill(x-2,y+4,x+2,y+5,INK);
        for(int a:new int[]{-1,1})box(x+a*(d+3)-2,y+3,5,2,0xffff8caa);
    }
    private void tile(int x,int y,int width,int height,int kind,String title,int count,Runnable action){
        boolean over=u.button(x,y,width,height,action);
        int color=kind==0?0xffb7acff:kind==1?0xffffa7c7:0xff92dafa;
        int tile=over?Draw.lerp(card,color,.25f):card;
        box(x,y,width,height,tile);
        int cx=x+width/2,cy=y+height/2-6;
        if(kind==0)Draw.iconBubble(u.offset(),cx,cy,17,color);
        else if(kind==1)Draw.iconPerson(u.offset(),cx,cy,17,color);
        else Draw.iconGallery(u.offset(),cx,cy,17,color,tile);
        float labelScale=Math.min(1f,(width-4f)/Math.max(1,u.width(title)));
        Draw.textCentered(u.offset(),title,cx,cy+12,fg,labelScale);
        if(count>0){box(x+width-21,y+3,18,12,RED);center(count>9?"9+":""+count,x+width-12,y+5,INK);}
    }
    private void home(){
        heading("Snap");
        int unread=0,requests=0;
        if(s.link!=null){
            for(var c:list(s.link.state,"contacts"))if("request".equals(c.get("relation")))requests++;
            for(var m:list(s.link.state,"messages"))if(s.link.self.equals(m.get("to"))&&!bool(m,"read"))unread++;
        }
        int third=(w-24)/3, bottom=h-40;
        int th=Math.clamp((h-112)/3,44,65);
        int y=bottom-th,hero=y-52;
        boolean over=u.button(7,45,w-14,hero,()->go(Page.CAMERA));
        int shade=over?0xffd5cdff:0xffb9adff;
        box(7,45,w-14,hero,shade);
        int cy=45+hero/2;
        mochi(w/2-18,cy-7,17,0xffffe7f1,false);
        mochi(w/2+15,cy-11,19,MINT,true);
        center("✦",w/2-46,cy-24,INK);center("★",w/2+45,cy-5,INK);
        box(17,45+hero-28,w-34,22,INK);
        Draw.iconPhotoCam(u.offset(),w/2-29,45+hero-17,14,MINT,INK);
        center("Kamera",w/2+10,45+hero-21,0xffffffff);
        tile(7,y,third,th,0,"Chats",unread,()->{choosing=false;chatsOnly=true;go(Page.FRIENDS);});
        tile(12+third,y,third,th,1,"Freunde",requests,()->{choosing=false;chatsOnly=false;go(Page.FRIENDS);});
        tile(17+2*third,y,w-24-2*third,th,2,"Galerie",0,()->go(Page.GALLERY));
        String status=s.link instanceof SnapDirect?(svc().ready()?"Verbunden":"Warte auf Netz"):s.link==null?"Lokal":s.link.state.isEmpty()?"Verbinde …":"Verbunden";
        Draw.circle(u.offset(),w/2-u.width(status)/2-8,h-25,3,svc().ready()?0xff39c997:0xffffb947);
        center(status,w/2,h-29,sub);
    }
    private void image(Photo photo,int x,int y,int width,int height){
        if(photo==null)return;
        float f=Math.min(width/(float)photo.width,height/(float)photo.height);
        penW=Math.round(photo.width*f);penH=Math.round(photo.height*f);
        penX=x+(width-penW)/2;penY=y+(height-penH)/2;
        u.offset().image(photo,penX,penY,penW,penH);
    }
    public void shutter(){
        if(s.busy)return;
        if(s.recorder.recording()){finish();return;}
        if(countdown!=0){countdown=0;return;}
        if(mode==0&&delay>0){countdown=System.currentTimeMillis()+delay*1000L;return;}
        capture();
    }
    private void capture(){
        if(page!=Page.CAMERA)return;
        if(mode!=2&&(s.jpeg==null||System.nanoTime()-s.captured>2000000000L)){s.notice="Warte auf Kamera";return;}
        if(mode==0)show(SnapMedia.photo(s.jpeg));
        else if(s.start(mode==2,mode==2||microphone)){s.camera=mode!=2;}
        else s.free=false;
    }
    public void finish(){
        s.free=false;
        if(s.recorder.encoder!=null){
            s.camera=false;
            var job=s.recorder.detach();
            s.process(()->{
                try{return job.call();}catch(Exception bad){return null;}
            },m->{
                if(m==null){s.notice="H.264 prüfen · FFmpeg";s.camera=true;mode=0;microphone=false;}
                else show(m);
            });return;
        }
        try{show(s.recorder.finish());}catch(IllegalStateException ex){s.notice="Keine Aufnahme";s.camera=true;mode=0;microphone=false;}
    }
    private void toggleAudio(){
        if(microphone){microphone=false;countdown=0;return;}
        if(!s.canMic()){s.notice="Mikro gerade belegt";return;}
        if(mode==0)selectVideo();
        countdown=0;
        microphone=true;
        s.notice="Video · Standardmikro";
    }
    public void selectVideo(){mode=1;countdown=0;s.camera=true;s.epoch++;microphone=false;}
    public void video(boolean withMic){mode=1;microphone=withMic;shutter();}
    public void flip(){if(!s.recorder.recording()){s.front=!s.front;s.epoch++;s.live=null;s.jpeg=null;}}
    // Enter gameplay before taking a photo. Video and timed photos start immediately.
    public void cameraButton(){
        if(mode!=2&&!s.recorder.recording()){
            walk();
            if(mode==0 && delay==0)return;
        }
        shutter();
    }
    public void walk(){
        if(page==Page.CAMERA&&mode!=2&&s.camera)s.free=true;
    }
    public void walkTick(){
        if(s.recorder.recording()&&s.recorder.done())finish();
        else if(countdown>0&&System.currentTimeMillis()>=countdown){countdown=0;capture();}
    }
    public String walkHint(){
        if(s.recorder.recording()){
            int t=s.recorder.elapsed()/1000;
            return String.format(Locale.ROOT,"● %02d:%02d / 02:00 · %d FPS · %s · Linksklick zum Beenden",t/60,t%60,s.recorder.actualFps(),s.recorder.mic()?"Mikro "+s.recorder.level()+"%":"Stumm");
        }
        String what=countdown>0?"Timer "+Math.max(0,(countdown-System.currentTimeMillis()+999)/1000):mode==0?"Foto":microphone?"Video + Mikro":"Video stumm";
        return "Snap · "+s.zoom+"x · Linksklick: "+what+" · Rechts/Esc: Zurück";
    }
    private void camera(){
        if(s.recorder.done()&&s.recorder.recording()){finish();return;}
        if(countdown>0&&u.now>=countdown){countdown=0;capture();return;}
        boolean rec=s.recorder.recording();
        heading(rec?"Aufnahme":mode==2?"Sprache":s.front?"Frontkamera":"Rückkamera");
        if(mode!=2)image(s.live,0,43,w,h-133);
        else {
            for(int i=-7;i<=7;i++){int v=rec?2+s.recorder.level()*(8-Math.abs(i))/22:3;
                box(w/2+i*7-2,h/2-v-13,4,2*v,MINT);}
            center("Standardmikro · privat",w/2,h/2+28,fg);
        }
        if(mode!=2){box(w/2-13,h-111,26,15,card);center(s.zoom+"x",w/2,h-107,fg);}
        if(rec){
            if(s.recorder.mic()){box(9,66,w-18,4,card);box(9,66,(w-18)*s.recorder.level()/100,4,MINT);}
            box(9,46,w-18,18,RED);
            center((s.recorder.mic()?"● MIKRO ":"● STUMM ")+String.format(Locale.ROOT,"%.1f/%ds",s.recorder.elapsed()/1000.0,s.recorder.seconds()),w/2,51,INK);
            single("Abbrechen",h-89,()->{s.recorder.cancel();s.epoch++;s.camera=true;microphone=false;mode=0;});
        }else{
            int n=(w-18)/3;
            for(int i=0;i<3;i++){int k=i;btn(new String[]{"Foto","Video","Ton"}[i],7+i*(n+2),h-87,n,19,i==mode?MINT:card,()->{if(k==1){selectVideo();return;}mode=k;countdown=0;s.camera=k!=2;s.epoch++;microphone=false;});}
            if(mode!=2)btn(microphone?"Ton aus":"Ton an",w-66,45,58,18,microphone?RED:card,this::toggleAudio);
            if(microphone && mode==1){
                box(8,67,w-16,16,card);
                center("Mikro nur für Snap",w/2,71,fg);
            }
            if(mode==0)btn(delay+" s",8,h-53,37,23,card,()->delay=(delay+3)%9);
            if(mode!=2)btn("Bewegen",8,45,52,18,card,this::walk);
            if(mode!=2)btn("Flip",w-45,h-53,37,23,card,this::flip);
            if(countdown>0)Draw.textCentered(u.offset(),""+((countdown-u.now+999)/1000),w/2,h/2-15,MINT,3f);
        }
        int cy=h-41;
        boolean hover=u.button(w/2-22,cy-22,44,44,this::cameraButton);
        Draw.circle(u.offset(),w/2,cy,hover?22:20,rec?RED:0xffffffff);
        Draw.circle(u.offset(),w/2,cy,18,bg);
        if(rec)box(w/2-8,cy-8,16,16,RED);
        else Draw.circle(u.offset(),w/2,cy,hover?16:14,mode==0?MINT:RED);
    }
    public void show(SnapMedia m){
        go(Page.VIEW);media=m;edit=new SnapEdit(m.duration());frame=revision=-1;preview=null;
        caption.clear();sticker="";selected=null;
    }
    private SnapAvc.Reader reader=new SnapAvc.Reader();
    private void stop(){
        playing=false;s.player.stop();
        var old=reader;reader=new SnapAvc.Reader();
        Thread.startVirtualThread(old::close);
    }
    public void play(){
        if(media.h264()&&!SnapAvc.available()){s.notice="FFmpeg fehlt";return;}
        if(playing){stop();return;}
        playing=true;started=System.currentTimeMillis();
        s.player.play(media.audioSlice(edit.start,edit.end,edit.muted),()->s.notice="Keine Audioausgabe");
    }
    private void decode(int index){
        if(media.h264()&&!SnapAvc.available()){if(playing)stop();center("FFmpeg fehlt",w/2,80,sub);return;}
        if(decoding||media.voice()||frame==index&&revision==edit.version)return;
        int v=edit.version;var original=media;var style=edit.state();
        decoding=true;
        var current=reader;
        CompletableFuture.supplyAsync(()->{
            try{return SnapEdit.draw(original.h264()?current.get(original,index,2):
                Photo.decode("live-p-"+System.nanoTime(),original.frames().get(index).jpeg(),1920,1920,1),style);}
            catch(java.io.IOException e){return null;}
        })
            .whenCompleteAsync((p,err)->{
                decoding=false;if(media!=original||edit.version!=v||current!=reader){if(current!=reader)Thread.startVirtualThread(current::close);return;}
                frame=index;revision=v;preview=p;if(p==null){s.notice=original.h264()?"FFmpeg prüfen":"Defektes Bild";if(playing)stop();}
            },s.main);
    }
    private void export(java.util.function.Consumer<SnapMedia> result){
        stop();var original=media;var state=edit.state();
        s.process(()->SnapEdit.export(original,state,s.maxMiB*1048576),result);
    }
    private void viewer(){
        boolean editor=page==Page.EDIT;
        heading(editor?"Bearbeiten":media.still()?"Foto":media.voice()?"Sprachnachricht":
            "Video · "+Math.round(media.frames().size()*1000f/Math.max(1,media.duration()))+" FPS");
        int foot=h-(editor?146:96);
        int ms=playing?(int)(u.now-started)+edit.start:edit.start;
        if(playing&&ms>=edit.end){stop();ms=edit.start;}
        if(media.voice())center("♫  "+(edit.end-edit.start)/1000.0+" s",w/2,h/2-20,fg);
        else{
            decode(media.index(ms));image(preview,4,44,w-8,foot-47);
            if(editor && preview!=null)u.button(penX,penY,penW,penH,()->mark(u.mx,u.my,false));
        }
        if(!media.still()){
            int pos=Math.clamp((ms-edit.start)*(w-16)/Math.max(1,edit.end-edit.start),0,w-16);
            u.fill(8,foot-4,w-8,foot-2,card);u.fill(8,foot-4,8+pos,foot-2,MINT);
        }
        if(editor){
            u.field(caption,7,foot,w-14,17);
            int k=(w-18)/3;
            btn(pen?"Stift ✓":"Stift",7,foot+21,k,18,pen?MINT:card,()->{pen=!pen;sticker="";});
            btn("Farbe",9+k,foot+21,k,18,card,()->edit.color=(edit.color+1)%SnapEdit.INK.length);
            box(10+k,foot+35,k-2,3,SnapEdit.INK[edit.color]);
            btn(new String[]{"Sans","Serif","Mono"}[edit.font],11+2*k,foot+21,k,18,card,()->edit.font=(edit.font+1)%3);
            btn(sticker.isEmpty()?"Sticker":sticker,7,foot+42,k,18,card,()->{pen=false;sticker=switch(sticker){case ""->"♥";case "♥"->"★";case "★"->"☺";case "☺"->"⚡";case "⚡"->"☀";case "☀"->"♫";case "♫"->"✿";case "✿"->"☁";default->"";};});
            btn(new String[]{"Filter","S/W","Warm","Kühl"}[edit.filter],9+k,foot+42,k,18,card,()->{edit.before();edit.filter=(edit.filter+1)%4;});
            btn("Undo",11+2*k,foot+42,k,18,card,()->edit.undo());
            pair("Licht "+edit.light,"Kontr. "+edit.contrast,foot+63,()->{edit.before();edit.light=edit.light>=60?-60:edit.light+20;},
                ()->{edit.before();edit.contrast=edit.contrast>=60?-60:edit.contrast+20;});
            if(!media.still()){
                btn("+0,5 s",7,foot+86,k,18,card,()->{if(edit.start+500<edit.end){edit.before();edit.start+=500;}});
                btn("-0,5 s",9+k,foot+86,k,18,card,()->{if(edit.end-500>edit.start){edit.before();edit.end-=500;}});
                btn(edit.muted?"Stumm":"Ton",11+2*k,foot+86,k,18,card,()->{edit.before();edit.muted=!edit.muted;});
            }else center("Zum Platzieren antippen",w/2,foot+91,sub);
            pair("Zurück","Fertig",foot+107,this::back,()->go(Page.VIEW));
        }else{
            if(!media.still())pair(playing?"Pause":"Play",String.format(Locale.ROOT,"%.1f s",(edit.end-edit.start)/1000f),foot,this::play,this::play);
            pair(media.voice()?"Zurück":"Editor","Speichern",foot+24,()->{if(media.voice())back();else go(Page.EDIT);},
                ()->export(m->s.process(m::encode,data->s.importMedia(m.type(),data))));
            pair("Neu","Senden",foot+49,()->go(Page.CAMERA),this::pickRecipients);
        }
    }
    void mark(int x,int y,boolean drag){
        if(page!=Page.EDIT||preview==null||x<penX||x>=penX+penW||y<penY||y>=penY+penH||drag&&!pen)return;
        float nx=(x-penX)/(float)penW,ny=(y-penY)/(float)penH;
        String t=pen?"":sticker.isEmpty()?caption.text():sticker;
        if(!pen&&t.isBlank()){s.notice="Text oder Sticker wählen";return;}
        if(!drag){edit.before();prevX=nx;prevY=ny;}
        edit.mark(prevX,prevY,nx,ny,t);prevX=nx;prevY=ny;
    }
    private static String display(Map<String,Object> p){
        String name=Objects.toString(p.get("display"),"");
        return name.isBlank()?Objects.toString(p.get("name"),"Snap"):name;
    }
    private Map<String,Object> contact(){
        if(s.link!=null){
            for(var c:list(s.link.state,"contacts"))if(peer.equals(c.get("id")))return c;
            if(peer.equals(s.link.found.get("id")))return s.link.found;
        }
        return Map.of();
    }
    public void find(){
        if(s.link==null){s.notice="Kein Snap-Server";return;}
        s.link.action("find","",search.text());
    }
    private final Set<String> recipients=new LinkedHashSet<>();
    /** The list of friends to send the snap to. */
    public void pickRecipients(){stop();recipients.clear();choosing=true;go(Page.FRIENDS);}
    /** Who the snap goes to (ids). */
    public Set<String> chosen(){return java.util.Collections.unmodifiableSet(recipients);}
    public boolean zoom(double amount){
        if(page!=Page.CAMERA||mode==2||amount==0)return false;
        int next=Math.clamp(s.zoom+(amount>0?1:-1),1,4);
        if(next!=s.zoom){s.zoom=next;s.epoch++;s.jpeg=null;s.captured=0;}
        return true;
    }
    private boolean favorite(String id){return bool(s.settings,"friend-"+id);}
    private void sendChosen(){
        if(recipients.isEmpty()||s.busy||s.link.busy)return;
        var ids=List.copyOf(recipients);
        var link=s.link;long ticket=s.epoch;
        String source=peer,quote=reply;
        var original=media;var state=edit.state();int limit=s.maxMiB*1048576;
        s.process(()->SnapEdit.export(original,state,limit).encode(),data->{
            if(data.length>limit){s.notice="Datei zu groß";return;}
            if(link!=s.link)return;
            link.sendMany(ids,original.type(),source,quote,data,sent->{
                if(ticket!=s.epoch||link!=s.link)return;
                recipients.removeAll(sent);
                if(sent.size()!=ids.size()){s.notice=sent.size()+" von "+ids.size()+" gesendet";return;}
                choosing=false;flag=reply="";input.clear();
                if(ids.size()==1){peer=ids.getFirst();go(Page.CHAT);}
                else {chatsOnly=true;go(Page.FRIENDS);}
                s.notice=(link instanceof SnapDirect?"Im Postausgang · ":"Gesendet · ")+ids.size();
            });
        });
    }
    private int contactRow(Map<String,Object> c,int y){
        String id=str(c,"id"),rel=str(c,"relation");
        if(choosing&&s.link.self.equals(id))return y;
        if((choosing||chatsOnly)&&!"friends".equals(rel))return y;
        Runnable action=()->{
            if(choosing){
                if(!s.busy&&!s.link.busy&&!recipients.add(id))recipients.remove(id);
            }else if("friends".equals(rel)){peer=id;flag=reply="";input.clear();go(Page.CHAT);}
            else openPerson(id);
        };
        boolean selectedRow=choosing&&recipients.contains(id);
        boolean over=u.button(7,y,w-14,32,action);
        box(7,y,w-14,32,selectedRow?Draw.lerp(card,MINT,.25f):over?Draw.lerp(card,fg,.12f):card);
        u.offset().head(UUID.fromString(id),str(c,"name"),24,y+16,11);
        long days=num(c,"day")>=java.time.LocalDate.now().toEpochDay()-1?num(c,"streak"):0;
        String fire=days>0?"🔥"+days:"";
        int fw=days>0?14+6*Long.toString(days).length():0;
        text(fit((favorite(id)?"★ ":"")+display(c),w-69-fw),41,y+6,fg);
        if(days>0)text(fire,w-27-fw,y+6,0xffff983a);
        String info=switch(rel){case "sent"->"Angefragt";case "request"->"Neue Anfrage";case "blocked"->"Blockiert";
            case "friends"->choosing?(selectedRow?"Ausgewählt":"Auswählen"):bool(c,"online")?"Online":"Chat";default->"Hinzufügen";};
        int badge=0;
        if("friends".equals(rel)&&!choosing){
            for(var m:list(s.link.state,"messages")){
                if(id.equals(m.get("from"))&&!bool(m,"read"))badge++;
                if(chatsOnly&&(id.equals(m.get("from"))||id.equals(m.get("to")))){
                    info=switch(str(m,"type")){case "photo"->"Foto";case "voice"->"Sprache";case "video"->"Video";default->str(m,"text");};
                }
            }
        }
        text(fit(info,w-68),41,y+18,sub);
        if(badge>0){box(w-29,y+9,18,14,RED);center(badge>9?"9+":""+badge,w-20,y+12,INK);}
        else if(choosing){box(w-24,y+10,12,12,selectedRow?MINT:sub);box(w-22,y+12,8,8,card);if(selectedRow)box(w-20,y+14,4,4,MINT);}
        else text("›",w-20,y+12,fg);
        return y+36;
    }
    /** A group of the phone in the send list: picks all its members who are Snap friends. */
    private int groupRow(de.testo.packmixer.phone.FaceTimeService.Group g,Set<String> available,int y){
        if(g.left)return y;
        Set<String> ids=new LinkedHashSet<>();
        for(var m:svc().members(g)){String id=m.uuid.toString();if(available.contains(id))ids.add(id);}
        if(ids.isEmpty())return y;
        boolean on=recipients.containsAll(ids);
        boolean over=u.button(7,y,w-14,32,()->{
            if(s.busy||s.link.busy)return;
            if(on)recipients.removeAll(ids);else recipients.addAll(ids);
        });
        box(7,y,w-14,32,on?Draw.lerp(card,MINT,.25f):over?Draw.lerp(card,fg,.12f):card);
        Apps.groupBadge(u,g,24,y+16,11);
        text(fit(g.name,w-69),41,y+6,fg);
        text(fit(on?"Ausgewählt · "+ids.size():"Gruppe · "+ids.size()+(ids.size()==1?" Freund":" Freunde"),w-68),41,y+18,sub);
        box(w-24,y+10,12,12,on?MINT:sub);box(w-22,y+12,8,8,card);if(on)box(w-20,y+14,4,4,MINT);
        return y+36;
    }
    private void friends(){
        heading(choosing?"Senden an":chatsOnly?"Chats":"Freunde");
        if(s.link==null){u.paragraph("Gespeicherten Serverzugang prüfen.",61,sub,12);return;}
        if(!choosing&&!chatsOnly){u.field(search,7,48,w-54,20);btn("Los",w-43,48,36,20,MINT,this::find);}
        var entries=list(s.link.state,"contacts");
        Set<String> available=new LinkedHashSet<>();
        if(choosing){
            for(var c:entries)if("friends".equals(c.get("relation"))&&!s.link.self.equals(c.get("id")))available.add(str(c,"id"));
            recipients.retainAll(available);
            boolean all=!available.isEmpty()&&recipients.containsAll(available);
            btn(all?"Alle abwählen":"Alle auswählen",7,46,w-14,21,card,()->{
                if(s.busy||s.link.busy)return;
                recipients.clear();if(!all)recipients.addAll(available);
            });
            if(available.isEmpty())center("Keine Freunde",w/2,85,sub);
            boolean enabled=!recipients.isEmpty()&&!s.busy&&!s.link.busy;
            btn("Senden · "+recipients.size(),7,h-40,w-14,23,enabled?MINT:card,this::sendChosen);
        }
        int top=choosing?73:chatsOnly?46:75;
        int y=u.beginScroll(scroll,0,top,w,h-top-(choosing?45:17)),start=y;
        if(!chatsOnly&&!choosing){entries=new ArrayList<>(entries);entries.sort(Comparator.comparingInt(c->"request".equals(c.get("relation"))?0:"friends".equals(c.get("relation"))?1:2));}
        if(chatsOnly&&!choosing){
            Map<String,Long> recent=new HashMap<>();
            for(var m:list(s.link.state,"messages")){
                String id=str(m,s.link.self.equals(m.get("to"))?"from":"to");
                recent.merge(id,num(m,"ts"),Math::max);
            }
            entries=new ArrayList<>(entries);
            entries.sort(Comparator.comparingLong(c->-recent.getOrDefault(str(c,"id"),0L)));
        }
        if(!chatsOnly&&!choosing&&!s.link.found.isEmpty()&&entries.stream().noneMatch(c->c.get("id").equals(s.link.found.get("id"))))
            y=contactRow(s.link.found,y);
        if(chatsOnly&&!choosing&&s.link instanceof SnapDirect d&&d.upload>=0){
            box(8,y,w-16,16,card);box(8,y,(w-16)*d.upload/100,16,0xff376572);
            center("Upload "+d.upload+" %",w/2,y+4,fg);y+=20;
        }
        if(choosing||chatsOnly){
            entries=new ArrayList<>(entries);
            entries.sort(Comparator.comparingInt(c->favorite(str(c,"id"))?0:1));
        }
        if(choosing)for(var g:svc().groups())y=groupRow(g,available,y);
        for(var c:entries)y=contactRow(c,y);
        if(y==start&&!choosing){y=u.paragraph(s.link instanceof SnapDirect?"Gib einen Namen oder eine Handynummer unter Freunde ein. Beide brauchen die neue Mod.":"Noch keine Freunde",y+8,sub,10)+12;}
        if(!choosing&&!chatsOnly&&svc().contacts().stream().anyMatch(c->!labels.containsKey(c.uuid.toString()))){
            text("Handykontakte",10,y+5,sub);y+=18;
            for(var user:svc().contacts()){
                var id=user.uuid.toString();if(labels.containsKey(id))continue;
                single(user.username,y,()->{search.set(id);scroll.offset=0;find();});y+=26;
            }
        }
        u.endScroll(scroll,y-start+8);
    }
    public void relation(String op){
        if(s.link==null)return;
        s.link.request(Map.of("op",op,"to",peer),null,()->{
            s.link.found=Map.of();search.clear();go(Page.FRIENDS);
        });
    }
    private void person(){
        heading("Profil");var c=contact();
        if(c.isEmpty()){center("Nicht verfügbar",w/2,80,sub);return;}
        u.offset().head(UUID.fromString(peer),str(c,"name"),w/2,76,23);
        center(fit(display(c),w-14),w/2,106,fg);center("@"+str(c,"name"),w/2,120,sub);
        String rel=str(c,"relation");
        switch(rel){
            case "friends" -> {single("Chat",143,()->go(Page.CHAT));single("Entfernen",170,()->relation("remove"));}
            case "request" -> pair("Ablehnen","Annehmen",143,()->relation("remove"),()->relation("accept"));
            case "sent" -> single("Zurückziehen",143,()->relation("remove"));
            case "blocked" -> single("Freigeben",143,()->relation("unblock"));
            default -> single("Anfrage senden",143,()->relation("request"));
        }
        if("friends".equals(rel))single(favorite(peer)?"★ Favorit entfernen":"☆ Als Favorit",s.link instanceof SnapDirect?228:254,()->{
            s.settings.put("friend-"+peer,!favorite(peer));s.save();
        });
        if(!"blocked".equals(rel))single("Blockieren",201,()->relation("block"));
        if(!(s.link instanceof SnapDirect))single("Melden",228,()->{reason.clear();go(Page.REPORT);});
    }
    private void report(){
        heading("Melden");u.paragraph("Deine Meldung geht an die Moderation des Snap-Servers.",54,sub,12);
        u.field(reason,8,121,w-16,22);
        single("Meldung senden",153,()->{
            if(reason.text().isBlank()){s.notice="Grund angeben";return;}
            s.link.request(Map.of("op","report","to",peer,"text",reason.text(),"message",flag),null,()->{s.notice="Gemeldet";go(Page.HOME);});
        });
    }
    public void sendText(){
        if(!input.text().isBlank())s.send(peer,input.text(),reply,null,()->{input.clear();reply="";scroll.offset=Integer.MAX_VALUE;});
    }
    private void chat(){
        heading(labels.getOrDefault(peer,"Chat"));
        if(s.link==null||!"friends".equals(contact().get("relation"))){center("Kein Zugriff",w/2,66,sub);return;}
        btn("Profil",7,45,46,16,card,()->openPerson(peer));
        btn("Foto",57,45,41,16,card,()->go(Page.CAMERA));
        btn("Ton",102,45,w-109,16,card,()->{go(Page.CAMERA);mode=2;s.camera=false;});
        int top=66,height=h-144;
        int y=u.beginScroll(scroll,0,top,w,height),start=y;
        List<Map<String,Object>> messages=list(s.link.state,"messages");
        Map<String,String> quotes=new HashMap<>();
        String unread="";
        for(var m:messages){
            if(!peer.equals(m.get("to"))&&!peer.equals(m.get("from")))continue;
            boolean mine=peer.equals(m.get("to"));
            String type=str(m,"type"),mid=str(m,"id"),response=quotes.get(str(m,"reply"));
            boolean file=!"text".equals(type);
            String t=file?switch(type){case "photo"->"▸ Foto";case "voice"->"▸ Sprachnachricht";default->"▸ Video";}:str(m,"text");
            if(file && !"".equals(m.get("text")))t+=" "+str(m,"text");
            quotes.put(mid,t);
            int x=mine?28:7,bw=w-35;
            var lines=Draw.wrap(u.offset(),t,bw-14);
            int bh=22+lines.size()*11+(response==null?0:12);
            if(y+bh>=top&&y<top+height){
                if(!mine&&!bool(m,"read")&&y+bh<=top+height)unread=mid;
                boolean over=u.button(x,y,bw,bh,()->{
                    flag=mid;
                    if(!file){reply=mid;return;}
                    if(num(m,"size")>s.maxMiB*1048576L){s.notice="Dateilimit erhöhen";return;}
                    long ticket=s.epoch;String owner=peer;
                    s.link.fetch(m,bytes->{if(page==Page.CHAT&&ticket==s.epoch&&owner.equals(peer))s.process(()->SnapMedia.parse(type,bytes),this::show);});
                });
                box(x,y,bw,bh,over?Draw.lerp(card,fg,.15f):mine?MINT:card);
                int ty=y+6;
                if(response!=null){text(fit("› "+response,bw-14),x+6,ty,mine?0xff416066:sub);ty+=12;}
                for(String l:lines){text(l,x+7,ty,mine?INK:fg);ty+=11;}
                String meta=Apps.timeLabel(num(m,"ts"))+(mine?bool(m,"read")?" · Gelesen":bool(m,"delivered")?" · Zugestellt":s.link instanceof SnapDirect && u.now-num(m,"ts")>SnapDirect.OUTBOX_TTL?" · Unbestätigt":bool(m,"queued")?" · Wartet":s.link instanceof SnapDirect?" · Ausstehend":" · Gesendet":"");
                if(mine&&s.link instanceof SnapDirect direct&&!bool(m,"delivered")&&!bool(m,"read")){
                    if(bool(m,"oversize"))meta="Zu groß für Empfänger";
                    else if(bool(m,"update"))meta="Wartet · Freund braucht 1.2.11";
                    else if(mid.equals(direct.uploading)&&direct.upload>=0)meta="Upload "+direct.upload+" %";
                    else if(bool(m,"queued")&&num(m,"retryAt")>u.now)meta="Neuer Versuch in "+((num(m,"retryAt")-u.now)/1000+1)+" s";
                }
                u.text(fit(meta,bw-8),x+7,ty+1,mine?0xff34584e:sub,.8f);
                btn("↩",mine?5:w-24,y+3,18,17,card,()->{reply=mid;flag=mid;});
            }
            y+=bh+4;
        }
        u.endScroll(scroll,y-start+3);
        if(!unread.isEmpty()&&!unread.equals(lastRead)&&!s.link.busy){
            String id=unread;
            s.link.request(Map.of("op","read","to",peer,"message",id),null,()->lastRead=id);
        }
        int yy=h-72;
        if(!reply.isEmpty())btn("× "+fit(quotes.getOrDefault(reply,"Antwort"),w-34),7,yy,w-14,16,card,()->reply="");
        else{
            String[] icons={"♥","☺","★","☀","♫","✿","⚡"};
            int slot=(w-14)/8;
            for(int i=0;i<icons.length;i++){
                String emoji=icons[i];
                btn(emoji,7+i*slot,yy,slot-1,17,card,()->input.insert(emoji));
            }
            int gx=7+7*slot;
            btn("",gx,yy,slot,17,card,()->go(Page.GALLERY));
            Draw.iconGallery(u.offset(),gx+slot/2,yy+8,12,fg,card);
        }
        u.field(input,7,h-49,w-48,23);btn("➤",w-38,h-49,31,23,MINT,this::sendText);
    }
    private void gallery(){
        heading("Galerie");
        pair(favourites?"Alle":"♥ Favoriten","Handy",47,()->{favourites=!favourites;scroll.offset=0;},()->phone.open(Apps.gallery(phone)));
        int top=74,y=u.beginScroll(scroll,0,top,w,h-top-17),start=y;
        for(var m:s.library){
            boolean star=bool(s.settings,"star-"+m.sha());if(favourites&&!star)continue;
            if(y+42>=top&&y<h-17){
                boolean hover=u.button(7,y,w-53,41,()->s.open(m,clip->{show(clip);selected=m;}));
                box(7,y,w-53,41,hover?Draw.lerp(card,fg,.15f):card);
                if(!m.type().equals("voice")&&thumbs.get(m.sha())==null&&loading.size()<4&&loading.add(m.sha())){
                    s.thumbnail(m,img->{
                        loading.remove(m.sha());
                        if(thumbs.size()>=24)thumbs.remove(thumbs.keySet().iterator().next());
                        if(img!=null)thumbs.put(m.sha(),img);
                    });
                }
                Photo img=thumbs.get(m.sha());
                if(img!=null)image(img,10,y+3,30,35);else center(m.type().equals("voice")?"♫":"…",25,y+17,fg);
                text(switch(m.type()){case "voice"->"Sprache";case "video"->"Video";default->"Foto";},44,y+8,fg);
                text(Apps.timeLabel(m.time()),44,y+23,sub);
                btn("♥",w-42,y,34,19,star?MINT:card,()->s.star(m.sha()));
                btn(pending.getOrDefault(m.sha(),0L)>u.now?"OK":"×",w-42,y+22,34,19,card,()->{
                    if(pending.getOrDefault(m.sha(),0L)>u.now)s.delete(m);
                    else pending.put(m.sha(),u.now+2500);
                });
            }
            y+=46;
        }
        if(y==start)center("Keine Aufnahmen",w/2,y+19,sub);
        u.endScroll(scroll,y-start+2);
    }
    private void settings(){
        heading("Einstellungen");
        int top=48,y=u.beginScroll(scroll,0,top,w,h-top-16),start=y;
        boolean avc=SnapAvc.available()&&!bool(s.settings,"jpegOnly")&&s.maxMiB>=12;
        single(!SnapAvc.available()?"FFmpeg fehlt":s.maxMiB<12?"H.264 ab 12 MB":avc?"H.264 · 720p":"Standardvideo",y,()->{
            if(SnapAvc.available()&&s.maxMiB>=12){s.settings.put("jpegOnly",avc);s.save();}
        });y+=26;
        pair(avc?"720p":"Video "+s.resolution+"p",(avc?Math.min(60,s.fps):s.fps)+" FPS",y,()->{if(avc)return;s.resolution=s.resolution==480?720:s.resolution==720?1080:480;s.save();},
            ()->{s.fps=s.fps==15?30:s.fps==30?60:s.fps==60&&!avc?120:15;s.save();});y+=26;
        single(s.wide?"Querformat · 16:9":"Hochformat · 9:16",y,()->{s.wide=!s.wide;s.save();});y+=26;
        single(s.light?"Helles Design":"Dunkles Design",y,()->{s.light=!s.light;s.save();});y+=26;
        single("Empfang speichern "+(s.autoSave?"An":"Aus"),y,()->{s.autoSave=!s.autoSave;s.save();});y+=26;
        single("Datei · "+s.maxMiB+" MB",y,()->{int max=s.link instanceof SnapDirect?Math.min(48,s.quota):16;
            s.maxMiB=s.maxMiB>=max?4:s.maxMiB>=16?Math.min(max,s.maxMiB+16):s.maxMiB+4;s.save();});y+=26;
        single("Speicher · "+s.quota+" MB",y,()->{s.quota=s.quota>=512?64:s.quota*2;s.maxMiB=Math.min(s.quota,s.maxMiB);s.save();});y+=29;
        if(s.link instanceof SnapDirect){y=u.paragraph("Direkt über dein Handy. Online-Status bleibt privat.",y,sub,10)+6;}else if(s.link!=null){
            boolean show=bool(obj(s.link.state,"profile"),"show");
            single("Online zeigen "+(show?"An":"Aus"),y,()->profile(!show));y+=27;
            u.field(alias,7,y,w-14,20);y+=23;single("Name speichern",y,()->profile(show));y+=27;
        }else{center("Kein Snap-Server",w/2,y+2,sub);y+=18;}
        text("Deine ID",9,y,fg);y+=12;
        String id=svc().me().uuid.toString();
        text(id.substring(0,18),9,y,sub);text(id.substring(18),9,y+11,sub);y+=30;
        u.endScroll(scroll,y-start);
    }
    private void profile(boolean show){
        s.link.request(Map.of("op","profile","text",alias.text(),"show",show),null,()->s.notice="Profil gespeichert");
    }
}
