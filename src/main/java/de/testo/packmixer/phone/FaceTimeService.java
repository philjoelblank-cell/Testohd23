package de.testo.packmixer.phone;

import de.testo.packmixer.phone.audio.MicCapture;
import de.testo.packmixer.phone.audio.PhoneCodec;
import de.testo.packmixer.phone.audio.PcmPlayer;
import de.testo.packmixer.phone.audio.VoiceBackend;
import de.testo.packmixer.phone.net.CallLink;
import de.testo.packmixer.phone.net.Crypto;
import de.testo.packmixer.phone.net.Json;
import de.testo.packmixer.phone.net.Relay;
import de.testo.packmixer.phone.store.Settings;
import de.testo.packmixer.phone.store.Store;
import de.testo.packmixer.phone.ui.Photo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything the phone does, without a server of our own.
 * <ul>
 *   <li><b>Who you are:</b> your Minecraft account (name + UUID) and a key pair made on the first start. Your phone
 *   number (9 digits) comes from your key.</li>
 *   <li><b>Messages and photos</b> go encrypted through a public relay (ntfy.sh) into the receiver's inbox; only the
 *   receiver can read them. They are kept there 12 hours, so the receiver gets them later if offline; until the receiver
 *   confirms one, this phone sends it again now and then (up to seven days).</li>
 *   <li><b>Calls</b> ring through the relay, then the voice goes straight from PC to PC ({@link CallLink}),
 *   on any server.</li>
 * </ul>
 * All public methods and listener callbacks run on the game thread (the {@code main} executor).
 */
public final class FaceTimeService {
    public enum Status { OFFLINE, CONNECTING, LOGGED_OUT, LOGGED_IN }

    public enum CallState { IDLE, OUTGOING, INCOMING, CONNECTING, ACTIVE }

    private static final String DIRECTORY = "tsph-dir-v1-q7k2m9";
    private static final long ANNOUNCE_MS = 30 * 60_000L, ONLINE_MS = 40 * 60_000L;
    private static final long RESEND_FIRST_MS = 2 * 60_000L, RESEND_MS = 30 * 60_000L, GIVE_UP_MS = 7L * 24 * 3600_000L;
    private static final long RING_ACK_MS = 12_000, RING_MS = 40_000;
    private static final int MAX_PER_CHAT = 400;

    public static final class User {
        public final long id;
        public final UUID uuid;
        public String username;
        /** The phone number. */
        public String facetimeId;
        public boolean online;
        String key;
        long lastSeen;

        User(UUID uuid) {
            this.uuid = uuid;
            this.id = idOf(uuid);
        }

        /** "123 456 789" */
        public String formattedId() {
            String f = facetimeId == null ? "" : facetimeId;
            return f.length() == 9 ? f.substring(0, 3) + " " + f.substring(3, 6) + " " + f.substring(6) : "–";
        }

        /** We have this player's key (messages can be encrypted for them). */
        public boolean reachable() {
            return key != null;
        }
    }

    public static final class Message {
        public long id;
        public final long from, to;
        public final String clientMsgId;
        public final String text;
        public long ts;
        public boolean pending;
        public boolean failed;
        public String failReason;
        String photoFile;
        byte[] localJpeg;
        long sentAt, nextSend, lastAttempt;
        String recipientKey;

        public boolean hasPhoto() {
            return photoFile != null || localJpeg != null;
        }

        Message(long id, long from, long to, String clientMsgId, String text, long ts) {
            this.id = id;
            this.from = from;
            this.to = to;
            this.clientMsgId = clientMsgId;
            this.text = text == null ? "" : text;
            this.ts = ts;
        }
    }

    public interface Listener {
        default void onStatusChanged() {}

        default void onIncomingCall(User from) {}

        default void onMessage(User from, String text) {}

        default void onCallEnded(String reasonText) {}
    }

    /** Minecraft name → {UUID, exact name}, or null if there is no such player. */
    public interface NameLookup extends Function<String, CompletableFuture<Object[]>> {}

    private final Executor main;
    private final Store store;
    public final Settings settings;
    private final VoiceBackend voice;
    private final Relay relay;
    private final NameLookup names;
    private final List<Listener> listeners = new ArrayList<>();

    private Status status = Status.CONNECTING;
    private String statusText = "";
    private User me;
    private PrivateKey myPrivate;
    private String myKey;
    private final Map<Long, User> users = new HashMap<>();
    private final Map<String, Long> byNumber = new HashMap<>();
    private final List<Long> contactIds = new ArrayList<>();
    private final Map<Long, List<Message>> chats = new HashMap<>();
    private final Map<Long, Long> readUpTo = new HashMap<>();
    private final Map<Long, Set<String>> seen = new HashMap<>();
    private final Map<Long, String> keyChanged = new HashMap<>();
    private final Map<String, Photo> photos = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Photo> e) {
            return size() > 8; // full photos (up to 2560x1440): only the last few stay in memory
        }
    };
    private long seq;
    private String since;
    private final Map<String, Long> acked = new HashMap<>();
    private boolean dirty, started;
    private long lastAnnounce, lastResendCheck;

    // calls
    private volatile CallState callState = CallState.IDLE;
    private String callId;
    private byte[] callKey;
    private List<String> offerCands;
    private User callPeer;
    private long callStartedAt, callSince;
    private boolean ringAcked;
    private String lastCallEnd;
    private long lastCallEndAt;
    private volatile CallLink link;
    private Photo localFrame, remoteFrame;
    private long localAt, remoteAt;
    public volatile boolean micMuted;
    public volatile boolean shareVideo = true, frontView = true;
    private boolean peerVideo;
    public volatile boolean hd;
    private final java.util.concurrent.atomic.AtomicBoolean sendingFrame=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile int videoEpoch;
    public int videoEpoch() { return videoEpoch; }
    public int networkHeight(){var current=link;return current==null?1080:current.networkHeight();}
    /** Size, quality and frame rate of the shared gameplay (see {@link LiveControl}). */
    public final de.testo.packmixer.phone.ui.LiveControl live = new de.testo.packmixer.phone.ui.LiveControl();
    /** Bits a second the call's line carries for video right now. */
    public double videoRate(){var current=link;return current==null?(monitor?60e6:20e6):current.videoRate();}
    /** How large the other phone's picture is shown (real screen pixels): frames are shrunk to that cleanly. */
    private volatile int shownW, shownH;
    private volatile long shownAt;
    public void noteVideoSize(int w,int h){
        long now=System.nanoTime();
        if(now-shownAt>700_000_000L){shownW=w;shownH=h;}
        else{shownW=Math.max(shownW,w);shownH=Math.max(shownH,h);}
        shownAt=now;
    }
    /** Frames of the other phone that arrived in the last second (for the call screen). */
    private final java.util.ArrayDeque<Long> remoteTimes=new java.util.ArrayDeque<>();
    public synchronized int remoteFps(){
        long now=System.nanoTime();
        while(!remoteTimes.isEmpty()&&now-remoteTimes.peekFirst()>1_000_000_000L)remoteTimes.pollFirst();
        return remoteTimes.size();
    }
    private synchronized void countRemote(){remoteTimes.addLast(System.nanoTime());if(remoteTimes.size()>240)remoteTimes.pollFirst();}
    private Photo decodeLive(String key,byte[] jpeg){
        int w=shownW,h=shownH;
        boolean known=w>0&&h>0&&System.nanoTime()-shownAt<3_000_000_000L;
        return known?Photo.decodeFit(key,jpeg,1920,1920,Math.max(64,w),Math.max(64,h)):Photo.decode(key,jpeg,1920,1920,1);
    }
    public boolean videoReady() { return callState == CallState.ACTIVE && peerVideo; }
    public Photo remoteFrame() { return System.nanoTime() - remoteAt < 1_500_000_000L ? remoteFrame : null; }
    public Photo localFrame() { return shareVideo && System.nanoTime() - localAt < 1_500_000_000L ? localFrame : null; }
    public void changeCamera(boolean enabled, boolean front) {
        shareVideo = enabled;
        frontView = front;
        localFrame = null;
        videoEpoch++;
    }
    /** Local camera monitor for the automated client, without a remote peer or microphone. */
    private boolean monitor;
    public void testMonitor(boolean enabled) {
        if (!Boolean.getBoolean("testohd.autotest") || link != null || me == null) return;
        monitor = enabled;
        callPeer = enabled ? me : null;
        callState = enabled ? CallState.ACTIVE : CallState.IDLE;
        peerVideo = enabled;
        changeCamera(enabled, true);
        callStartedAt = System.currentTimeMillis();
        remoteFrame = null;
    }
    public void publishFrame(int epoch, Photo preview, byte[] jpeg) {
        if (monitor && epoch == videoEpoch && videoReady() && shareVideo) {
            localAt = remoteAt = System.nanoTime();
            localFrame = preview;
            remoteFrame = decodeLive("live-r-" + remoteAt, jpeg);
            countRemote();
            return;
        }
        CallLink current = link;
        if (!videoReady() || !shareVideo || current == null || videoEpoch != epoch || preview == null) return;
        localFrame = preview;
        localAt = System.nanoTime();
        if(!sendingFrame.compareAndSet(false,true))return;
        CompletableFuture.runAsync(() -> {
            try { if (link == current && videoEpoch == epoch && shareVideo) current.sendVideo(jpeg); }finally{sendingFrame.set(false);}
        });
    }
    private volatile VoiceBackend.Codec txCodec, rxCodec;
    private final PcmPlayer player;
    private final MicCapture mic = new MicCapture();
    private boolean nativeSpeech;
    private volatile int captureId;
    interface Device {
        boolean open(java.util.function.Consumer<short[]> sink);
        void play(short[] pcm);
        void close();
    }
    private final Device device;
    private volatile boolean deviceActive;

    public FaceTimeService(Executor main, Store store, VoiceBackend voice, Relay relay, NameLookup names) {
        this(main,store,voice,relay,names,null);
    }

    FaceTimeService(Executor main, Store store, VoiceBackend voice, Relay relay, NameLookup names, Device device) {
        this.device=device;
        this.main = main;
        this.store = store;
        this.settings = new Settings(store);
        this.voice = voice;
        this.relay = relay;
        this.names = names;
        this.player = new PcmPlayer(() -> settings.callVolume);
    }

    public void addListener(Listener l) {
        listeners.add(l);
    }

    // ================================================================== start / stop
    /** Starts the phone for this Minecraft account. */
    public volatile de.testo.packmixer.phone.snap.SnapSession snap;
    public void snapContact(UUID uuid,String username) {
        if(me==null||me.uuid.equals(uuid))return;
        User u=users.computeIfAbsent(idOf(uuid),k->new User(uuid));
        if(!u.uuid.equals(uuid))return;
        if(u.username==null)u.username=username;
        if(!contactIds.contains(u.id)){contactIds.add(u.id);dirty=true;fireStatus();}
    }
    public boolean snapMuted(){return voice.isAvailable() && voice.snapMuted() && !mic.isRunning();}
    public boolean snapMicAvailable(){return callState==CallState.IDLE && !mic.isRunning() && !deviceActive;}
    public void start(UUID uuid, String name) {
        if (started || uuid == null) return;
        started = true;
        me = new User(uuid);
        me.username = name;
        var home = Boolean.getBoolean("testohd.autotest") || relay instanceof Relay.Memory
                ? store.dir() : java.nio.file.Path.of(System.getProperty("user.home"),".testo-snap");
        snap = new de.testo.packmixer.phone.snap.SnapSession(this,main,home.resolve(uuid.toString()));
        Map<String, Object> keys = store.read("key-" + uuid + ".json");
        myPrivate = Crypto.decodePrivate(Json.str(keys, "private"));
        myKey = Json.str(keys, "public");
        if (myPrivate == null || Crypto.decodePublic(myKey) == null) {
            KeyPair kp = Crypto.newKeyPair();
            myPrivate = kp.getPrivate();
            myKey = Crypto.encodePublic(kp.getPublic());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("private", Crypto.encodePrivate(kp.getPrivate()));
            m.put("public", myKey);
            store.write("key-" + uuid + ".json", m, true);
        }
        me.key = myKey;
        me.facetimeId = Crypto.number(myKey);
        me.online = true;
        users.put(me.id, me);
        load();
        snap.usePhoneInbox();
        setStatus(Status.CONNECTING, "Verbinde…");
        relay.subscribe(List.of(inbox(uuid), DIRECTORY), since, line -> main.execute(() -> receive(line)),
                up -> main.execute(() -> {
                    if (up) {
                        setStatus(Status.LOGGED_IN, "");
                        announce();
                    } else setStatus(Status.OFFLINE, "Keine Verbindung – neuer Versuch läuft");
                }));
    }

    public void stop() {
        if (callState != CallState.IDLE) endCall();
        if(snap!=null)snap.close();
        relay.close();
        save();
    }

    /** Called every game tick. */
    public void tick() {
        long now = System.currentTimeMillis();
        if (me == null) return;
        if(snap!=null)snap.tick();
        if (ready() && now - lastAnnounce > ANNOUNCE_MS) announce();
        if (now - lastResendCheck > 5000) {
            lastResendCheck = now;
            resendDue(now);
            for (User u : users.values()) if (u != me) u.online = now - u.lastSeen < ONLINE_MS;
        }
        if (callState == CallState.OUTGOING && !ringAcked && now - callSince > RING_ACK_MS) endCallLocally("Nicht erreichbar", true);
        else if ((callState == CallState.OUTGOING || callState == CallState.INCOMING) && now - callSince > RING_MS) {
            boolean in = callState == CallState.INCOMING;
            if (!in) sendCall("end", Map.of("r", "missed"));
            endCallLocally(in ? "Verpasster Anruf" : "Keine Antwort", true);
        }
        if (dirty) save();
    }

    /** Nothing to reconnect by hand: the relay connection retries by itself. */
    public void reconnectNow() {}

    // ================================================================== relay
    static String inbox(UUID uuid) {
        return "tsph-" + Crypto.hex(Crypto.sha256("testo-phone-inbox-v1:" + uuid)).substring(0, 28);
    }

    static long idOf(UUID u) {
        long v = (u.getMostSignificantBits() ^ u.getLeastSignificantBits()) & Long.MAX_VALUE;
        return v == 0 ? 1 : v;
    }

    private void announce() {
        lastAnnounce = System.currentTimeMillis();
        relay.publish(DIRECTORY, "d1;" + me.uuid + ";" + me.username + ";" + myKey + ";" + lastAnnounce);
    }

    private void receive(String line) {
        if (me == null || line == null) return;
        if (line.startsWith("d1;")) {
            directory(line);
            return;
        }
        if (!line.startsWith("{")) return;
        Map<String, Object> env;
        try {
            env = Json.parseObject(line);
        } catch (RuntimeException e) {
            return;
        }
        long v = Json.num(env, "v");
        if (v != 1 && v != 2) return;
        UUID from;
        try {
            from = UUID.fromString(String.valueOf(Json.str(env, "f")));
        } catch (RuntimeException e) {
            return;
        }
        if (from.equals(me.uuid)) return;
        String key = Json.str(env, "k");
        PublicKey pk = Crypto.decodePublic(key);
        if (pk == null) return;
        if (v == 2) { // hello: someone added us and needs our key
            User u = learn(from, Json.str(env, "n"), key);
            u.lastSeen = System.currentTimeMillis();
            sendTo(u, Map.of("t", "key"));
            fireStatus();
            return;
        }
        byte[] shared = Crypto.sharedKey(myPrivate, pk);
        byte[] plain = Crypto.open(shared, Crypto.unb64(Json.str(env, "c")), aad(from, me.uuid));
        if (plain == null) return; // not for us, or forged
        Map<String, Object> m;
        try {
            m = Json.parseObject(new String(plain, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return;
        }
        if("snap1".equals(m.get("t"))){
            if(snap==null||!(snap.link instanceof de.testo.packmixer.phone.snap.SnapDirect direct))return;
            User known=users.get(idOf(from));
            if(known!=null&&(!known.uuid.equals(from)||known.key!=null&&!key.equals(known.key)))return;
            if(known==null&&!"request".equals(m.get("op")))return;
            direct.receive(learn(from,Json.str(env,"n"),key),m);
            return;
        }
        User u = learn(from, Json.str(env, "n"), key);
        u.lastSeen = System.currentTimeMillis();
        u.online = true;
        handle(u, m);
        fireStatus();
    }

    private void directory(String line) {
        String[] p = line.split(";");
        if (p.length < 5) return;
        try {
            UUID u = UUID.fromString(p[1]);
            if (u.equals(me.uuid) || Crypto.decodePublic(p[3]) == null) return;
            User user = learn(u, p[2], p[3]);
            long ts = Long.parseLong(p[4].trim());
            if (ts <= System.currentTimeMillis() + 60_000) user.lastSeen = Math.max(user.lastSeen, ts);
            user.online = System.currentTimeMillis() - user.lastSeen < ONLINE_MS;
            // A fresh announcement can follow a long absence. Give cached acknowledgments time to arrive.
            long now = System.currentTimeMillis();
            if (ready() && ts >= now - 120_000L && ts <= now + 60_000L && p[3].equals(user.key)) {
                for (Message msg : chats.getOrDefault(user.id, List.of()))
                    if (msg.pending && msg.from == me.id && now - msg.lastAttempt >= 120_000L)
                        msg.nextSend = Math.min(msg.nextSend, now + 4000L);
                if (snap != null && snap.link instanceof de.testo.packmixer.phone.snap.SnapDirect direct)
                    direct.peerBack(user, now);
            }
            fireStatus();
        } catch (RuntimeException ignored) {
        }
    }

    /** Remembers a player and their key (the first key seen is kept; a new one is taken but noted in the chat). */
    private User learn(UUID uuid, String name, String key) {
        User u = users.computeIfAbsent(idOf(uuid), k -> new User(uuid));
        if (name != null && name.matches("[A-Za-z0-9_]{1,16}")) u.username = name;
        if (u.username == null) u.username = uuid.toString().substring(0, 8);
        if (key != null && !key.equals(u.key)) {
            if (u.key != null) keyChanged.put(u.id, "Sicherheitsschlüssel von " + u.username + " hat sich geändert (neu installiert?)");
            u.key = key;
            u.facetimeId = Crypto.number(key);
            byNumber.put(u.facetimeId, u.id);
            dirty = true;
            flushTo(u);
        }
        return u;
    }

    private static byte[] aad(UUID from, UUID to) {
        return (from + ">" + to).getBytes(StandardCharsets.UTF_8);
    }

    /** Sends an encrypted packet to a player's inbox. */
    public User snapUser(String uuid){
        UUID id=UUID.fromString(uuid);
        User u=users.get(idOf(id));
        return u!=null&&u.uuid.equals(id)&&u!=me?u:null;
    }
    public String snapKey(User u){return u.key==null?"":u.key;}
    public CompletableFuture<Boolean> snapPacket(User u,Map<String,Object> msg){
        return snapSendPinned(u,u.key,msg);
    }
    public CompletableFuture<Boolean> snapSendPinned(User u,String key,Map<String,Object> msg){
        if(key==null||!key.equals(u.key)||!ready())return CompletableFuture.completedFuture(false);
        var packet=new LinkedHashMap<String,Object>(msg);
        packet.put("t","snap1");
        return sendWithKey(u,packet,key);
    }
    private CompletableFuture<Boolean> sendTo(User u, Map<String, Object> payload) {
        return sendWithKey(u,payload,u==null?null:u.key);
    }
    private CompletableFuture<Boolean> sendWithKey(User u,Map<String,Object> payload,String recipientKey) {
        if (u == null || recipientKey == null || !ready()) return CompletableFuture.completedFuture(false);
        PublicKey pk = Crypto.decodePublic(recipientKey);
        byte[] shared = Crypto.sharedKey(myPrivate, pk);
        if (shared == null) return CompletableFuture.completedFuture(false);
        byte[] sealed = Crypto.seal(shared, Json.write(payload).getBytes(StandardCharsets.UTF_8), aad(me.uuid, u.uuid));
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("v", 1);
        env.put("f", me.uuid.toString());
        env.put("n", me.username);
        env.put("k", myKey);
        env.put("c", Crypto.b64(sealed));
        return relay.publish(inbox(u.uuid), Json.write(env));
    }

    /** "Hello, here is my key" to a player whose key we do not have yet (they answer with theirs). */
    private void hello(UUID uuid) {
        if (!ready()) return;
        // the hello is the only thing not encrypted for the receiver (we have no key yet): it carries only our key
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("v", 2);
        env.put("f", me.uuid.toString());
        env.put("n", me.username);
        env.put("k", myKey);
        relay.publish(inbox(uuid), Json.write(env));
    }

    // ================================================================== incoming
    private void handle(User u, Map<String, Object> m) {
        switch (String.valueOf(Json.str(m, "t"))) {
            case "key" -> {
                // they told us their key: nothing else to do (learn() already sent what was waiting)
            }
            case "msg" -> {
                String id = Json.str(m, "id");
                if (id == null) return;
                Long last = acked.get(id);
                if (last == null || System.currentTimeMillis() - last > 60_000) { // confirm it (again, if the sender asks again)
                    acked.put(id, System.currentTimeMillis());
                    sendTo(u, Map.of("t", "ack", "ids", List.of(id)));
                }
                if (!seen.computeIfAbsent(u.id, k -> new HashSet<>()).add(id)) return; // already have it
                Message msg = new Message(++seq, u.id, me.id, id, Json.str(m, "text"), Math.min(System.currentTimeMillis(), Json.num(m, "ts")));
                if (msg.ts <= 0) msg.ts = System.currentTimeMillis();
                byte[] jpeg = Crypto.unb64(Json.str(m, "photo"));
                if (jpeg != null && jpeg.length > 4 && jpeg.length <= 4_000_000 && (jpeg[0] & 0xFF) == 0xFF && (jpeg[1] & 0xFF) == 0xD8) {
                    String file = "photo-" + safe(id) + ".jpg";
                    store.writeBytes("photos/" + file, jpeg);
                    msg.photoFile = file;
                }
                note(u);
                add(u.id, msg);
                String preview = msg.text.isEmpty() && msg.hasPhoto() ? "Foto" : msg.text;
                for (Listener l : listeners) l.onMessage(u, preview);
            }
            case "ack" -> {
                List<Object> ids = m.get("ids") instanceof List<?> l ? new ArrayList<>(l) : List.of();
                for (Message x : chats.getOrDefault(u.id, List.of()))
                    if (x.from == me.id && ids.contains(x.clientMsgId) && (x.pending || x.failed)) {
                        x.pending = false;
                        x.failed = false;
                        dirty = true;
                    }
            }
            case "call" -> incomingCall(u, m);
            case "ringing" -> {
                if (callState == CallState.OUTGOING && u == callPeer && String.valueOf(callId).equals(Json.str(m, "id"))) ringAcked = true;
            }
            case "answer" -> {
                if (callState != CallState.OUTGOING || u != callPeer || !String.valueOf(callId).equals(Json.str(m, "id"))) return;
                peerVideo = Json.bool(m, "video"); hd=peerVideo&&Json.bool(m,"hd");
                nativeSpeech=PhoneCodec.ID.equals(Json.str(m,"audio"));
                if(!nativeSpeech&&!voice.isAvailable()){
                    sendCall("end",Map.of());
                    endCallLocally("Gegenstelle braucht Update",true);
                    return;
                }
                callState = CallState.CONNECTING;
                List<String> cands = strings(m.get("c"));
                CallLink l = link;
                if (l != null) l.start(cands, callKey, true, linkListener());
            }
            case "decline" -> {
                if (callState != CallState.IDLE && u == callPeer && String.valueOf(callId).equals(Json.str(m, "id")))
                    endCallLocally("update".equals(Json.str(m,"r"))?"Handy-Update nötig":"busy".equals(Json.str(m, "r")) ? "Besetzt" : "Abgelehnt", true);
            }
            case "end" -> {
                if (callState != CallState.IDLE && u == callPeer && String.valueOf(callId).equals(Json.str(m, "id")))
                    endCallLocally(callState == CallState.INCOMING ? "Verpasster Anruf" : "Anruf beendet", true);
            }
            default -> {
            }
        }
    }

    private void note(User u) {
        String n = keyChanged.remove(u.id);
        if (n == null) return;
        Message sys = new Message(++seq, 0, me.id, "sys-" + seq, n, System.currentTimeMillis());
        add(u.id, sys);
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) if (x instanceof String s && s.length() < 64) out.add(s);
        return out.size() > 16 ? out.subList(0, 16) : out;
    }

    private static String safe(String s) {
        return s.replaceAll("[^A-Za-z0-9-]", "").substring(0, Math.min(40, s.replaceAll("[^A-Za-z0-9-]", "").length()));
    }

    // ================================================================== contacts
    public List<User> contacts() {
        List<User> l = new ArrayList<>();
        for (Long id : contactIds) if (users.containsKey(id)) l.add(users.get(id));
        l.sort(Comparator.comparing(u -> u.username.toLowerCase()));
        return l;
    }

    public boolean isContact(long userId) {
        return contactIds.contains(userId);
    }

    public User user(long id) {
        return users.get(id);
    }

    /** Adds a contact by Minecraft name or phone number. {@code onDone} gets null on success, else the reason. */
    public void addContact(String query, Consumer<String> onDone) {
        String q = query == null ? "" : query.trim();
        String digits = q.replaceAll("[\\s-]", "");
        if (digits.matches("\\d{9}")) {
            Long id = byNumber.get(digits);
            if (id == null) {
                onDone.accept("Nummer nicht gefunden – war der Spieler heute online?");
                return;
            }
            addContactById(id, onDone);
            return;
        }
        if (!q.matches("[A-Za-z0-9_]{1,16}")) {
            onDone.accept("Gib einen Minecraft-Namen oder eine 9-stellige Nummer ein");
            return;
        }
        for (User u : users.values())
            if (u != me && u.username.equalsIgnoreCase(q)) {
                addContactById(u.id, onDone);
                return;
            }
        if (q.equalsIgnoreCase(me.username)) {
            onDone.accept("Das bist du selbst");
            return;
        }
        names.apply(q).whenCompleteAsync((r, e) -> {
            if (e != null || r == null) {
                onDone.accept(e != null ? "Minecraft nicht erreichbar" : "Diesen Minecraft-Spieler gibt es nicht");
                return;
            }
            UUID uuid = (UUID) r[0];
            if (uuid.equals(me.uuid)) {
                onDone.accept("Das bist du selbst");
                return;
            }
            User u = users.computeIfAbsent(idOf(uuid), k -> new User(uuid));
            u.username = (String) r[1];
            addContactById(u.id, onDone);
            if (u.key == null) hello(uuid);
        }, main);
    }

    public void addContactById(long userId, Consumer<String> onDone) {
        User u = users.get(userId);
        if (u == null || u == me) {
            onDone.accept("Spieler nicht gefunden");
            return;
        }
        if (!contactIds.contains(userId)) contactIds.add(userId);
        dirty = true;
        if (u.key != null) sendTo(u, Map.of("t", "key"));
        else hello(u.uuid);
        fireStatus();
        onDone.accept(null);
    }

    public void removeContact(long userId, Consumer<String> onDone) {
        contactIds.remove(userId);
        dirty = true;
        fireStatus();
        onDone.accept(null);
    }

    // ================================================================== messages
    public void sendMessage(long partner, String text) {
        String t = text == null ? "" : text.replace("\r", "").trim();
        if (t.isEmpty() || me == null) return;
        if (t.length() > 1000) t = t.substring(0, 1000);
        Message m = new Message(++seq, me.id, partner, UUID.randomUUID().toString(), t, System.currentTimeMillis());
        m.pending = true;
        add(partner, m);
        transmit(m);
    }

    /** Sends a photo (JPEG from the camera) with an optional caption. */
    public void sendPhoto(long partner, byte[] jpeg, String caption) {
        if (me == null || jpeg == null || jpeg.length == 0) return;
        jpeg = Photo.forSending(jpeg); // older phones show at most 2048 pixels wide
        String t = caption == null ? "" : caption.replace("\r", "").trim();
        if (t.length() > 1000) t = t.substring(0, 1000);
        Message m = new Message(++seq, me.id, partner, UUID.randomUUID().toString(), t, System.currentTimeMillis());
        m.pending = true;
        String file = "photo-" + safe(m.clientMsgId) + ".jpg";
        store.writeBytes("photos/" + file, jpeg);
        m.photoFile = file;
        m.localJpeg = jpeg;
        add(partner, m);
        transmit(m);
    }

    /** The photo of a message (read from disk once, then kept in memory). */
    public Photo photo(Message m) {
        String key = m.photoFile != null ? m.photoFile : "local-" + m.clientMsgId;
        Photo p = photos.get(key);
        if (p != null) return p;
        byte[] jpeg = m.localJpeg != null ? m.localJpeg : store.readBytes("photos/" + m.photoFile);
        if (jpeg == null) return null;
        p = Photo.decode(key, jpeg);
        if (p != null) photos.put(key, p);
        return p;
    }

    public void retry(Message m) {
        if (m.from != me.id) return;
        m.failed = false;
        m.pending = true;
        m.failReason = null;
        m.recipientKey = null;
        m.sentAt = System.currentTimeMillis();
        transmit(m);
    }

    public void discard(Message m) {
        List<Message> l = chats.get(m.to);
        if (l != null && l.remove(m)) dirty = true;
    }

    private void transmit(Message m) {
        User u = users.get(m.to);
        long now = System.currentTimeMillis();
        if (m.sentAt == 0) m.sentAt = now;
        m.lastAttempt = now;
        m.nextSend = now + (m.nextSend == 0 ? RESEND_FIRST_MS :
                now - m.sentAt < 86400000L ? RESEND_MS : 2 * 3600000L);
        dirty = true;
        if (u == null || u.key == null) {
            if (u != null) hello(u.uuid); // waits until we have their key
            return;
        }
        Map<String, Object> p = new LinkedHashMap<>();
        if (m.recipientKey == null) m.recipientKey = u.key;
        if (!m.recipientKey.equals(u.key)) {
            m.pending = false;
            m.failed = true;
            m.failReason = "Schlüssel geändert";
            return;
        }
        p.put("t", "msg");
        p.put("id", m.clientMsgId);
        p.put("ts", m.ts);
        p.put("text", m.text);
        byte[] jpeg = m.localJpeg != null ? m.localJpeg : (m.photoFile != null ? store.readBytes("photos/" + m.photoFile) : null);
        if (m.hasPhoto() && (jpeg == null || jpeg.length == 0)) {
            m.pending = false;
            m.failed = true;
            m.failReason = "Foto fehlt";
            return;
        }
        if (jpeg != null) p.put("photo", Crypto.b64(jpeg));
        sendTo(u, p);
    }

    /** Sends what was waiting for this player's key. */
    private void flushTo(User u) {
        for (Message m : chats.getOrDefault(u.id, List.of())) if (m.from == me.id && m.pending && System.currentTimeMillis() - m.sentAt <= GIVE_UP_MS) transmit(m);
    }

    private void resendDue(long now) {
        if (!ready()) return;
        for (List<Message> l : chats.values())
            for (Message m : l) {
                if (m.from != me.id || !m.pending) continue;
                if (now - m.sentAt > GIVE_UP_MS) {
                    m.pending = false;
                    m.failed = true;
                    m.failReason = "Nicht zugestellt";
                    dirty = true;
                } else if (now >= m.nextSend) transmit(m);
            }
    }

    private void add(long partner, Message m) {
        cachedGallery = null;
        List<Message> l = chats.computeIfAbsent(partner, k -> new ArrayList<>());
        l.add(m);
        l.sort(Comparator.comparingLong((Message x) -> x.ts).thenComparingLong(x -> x.id));
        while (l.size() > MAX_PER_CHAT) {
            int index = 0;
            while (index < l.size() && l.get(index).pending) index++;
            if (index >= l.size() - 1) break;
            Message old = l.remove(index);
            if (old.photoFile != null) store.delete("photos/" + old.photoFile);
        }
        dirty = true;
        fireStatus();
    }

    /** Messages with a partner, oldest first. */
    public List<Message> messages(long partner) {
        return new ArrayList<>(chats.getOrDefault(partner, List.of()));
    }

    /** Chat partners, newest conversation first. */
    public List<User> chats() {
        List<User> l = new ArrayList<>();
        for (Map.Entry<Long, List<Message>> e : chats.entrySet())
            if (!e.getValue().isEmpty() && users.containsKey(e.getKey())) l.add(users.get(e.getKey()));
        l.sort(Comparator.comparingLong((User u) -> -lastMessage(u.id).ts));
        return l;
    }

    public Message lastMessage(long partner) {
        List<Message> l = chats.get(partner);
        return l == null || l.isEmpty() ? null : l.get(l.size() - 1);
    }

    public int unread(long partner) {
        if (me == null) return 0;
        long upTo = readUpTo.getOrDefault(partner, 0L);
        int n = 0;
        for (Message m : chats.getOrDefault(partner, List.of())) if (m.from == partner && m.id > upTo) n++;
        return n;
    }

    public int totalUnread() {
        int n = 0;
        for (Long p : chats.keySet()) n += unread(p);
        return n;
    }

    public void markRead(long partner) {
        long newest = 0;
        for (Message m : chats.getOrDefault(partner, List.of())) newest = Math.max(newest, m.id);
        if (newest == 0 || readUpTo.getOrDefault(partner, 0L) >= newest) return;
        readUpTo.put(partner, newest);
        dirty = true;
    }

    // ================================================================== gallery
    /** A photo in the gallery: one you took ({@code taken}), or one from a chat. */
    public static final class GalleryItem {
        public final String path;
        public final long ts;
        public final boolean taken;
        public final long chatPartner;

        GalleryItem(String path, long ts, boolean taken, long chatPartner) {
            this.path = path;
            this.ts = ts;
            this.taken = taken;
            this.chatPartner = chatPartner;
        }
    }

    /** Keeps a photo from the camera in the gallery. */
    public void saveToGallery(byte[] jpeg) {
        if (jpeg == null || jpeg.length == 0) return;
        String fingerprint = fingerprint(jpeg);
        if (gallery().stream().anyMatch(g -> fingerprint.equals(hashes.get(g.path)))) return;
        String path = "gallery/photo-" + System.currentTimeMillis() + ".jpg";
        store.writeBytes(path, jpeg);
        hashes.put(path, fingerprint);
        cachedGallery = null;
    }

    private final Map<String, String> hashes = new HashMap<>();
    private List<GalleryItem> cachedGallery;
    private static String fingerprint(byte[] data) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data));
        } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    /** All photos, newest first: the ones you took and the ones from your chats. */
    public List<GalleryItem> gallery() {
        if (cachedGallery != null) return cachedGallery;
        List<GalleryItem> out = new ArrayList<>();
        for (String f : store.list("gallery")) {
            if (!f.endsWith(".jpg")) continue;
            long ts = 0;
            try {
                ts = Long.parseLong(f.replaceAll("\\D", ""));
            } catch (NumberFormatException ignored) {
            }
            out.add(new GalleryItem("gallery/" + f, ts, true, 0));
        }
        for (Map.Entry<Long, List<Message>> e : chats.entrySet())
            for (Message m : e.getValue())
                if (m.photoFile != null) out.add(new GalleryItem("photos/" + m.photoFile, m.ts, false, e.getKey()));
        out.sort(Comparator.comparingLong((GalleryItem g) -> -g.ts));
        Map<String, GalleryItem> unique = new LinkedHashMap<>();
        for (GalleryItem item : out) {
            String key = hashes.computeIfAbsent(item.path, path -> {
                byte[] bytes = store.readBytes(path);
                return bytes == null ? null : fingerprint(bytes);
            });
            if (key == null) continue;
            GalleryItem old = unique.get(key);
            if (old == null || (!old.taken && item.taken)) unique.put(key, item);
        }
        cachedGallery = unique.values().stream().sorted(Comparator.comparingLong((GalleryItem g) -> g.ts).reversed()).toList();
        return cachedGallery;
    }

    private final Map<String, Photo> thumbs = new LinkedHashMap<>(128, .75f, true) {
        protected boolean removeEldestEntry(Map.Entry<String, Photo> e) { return size() > 96; }
    };
    public Photo thumb(String path) {
        return thumbs.computeIfAbsent(path, k -> {
            byte[] data = store.readBytes(k);
            return Photo.decodeFit("thumb-" + k, data, Photo.DECODE_MAX, Photo.DECODE_MAX, 480, 480); // small and clean
        });
    }
    public Photo messageThumb(Message m) { return m.photoFile == null ? photo(m) : thumb("photos/" + m.photoFile); }

    public Photo galleryPhoto(GalleryItem g) {
        Photo p = photos.get(g.path);
        if (p != null) return p;
        byte[] jpeg = store.readBytes(g.path);
        if (jpeg == null) return null;
        p = Photo.decode(g.path, jpeg);
        if (p != null) photos.put(g.path, p);
        return p;
    }

    public byte[] galleryJpeg(GalleryItem g) {
        return store.readBytes(g.path);
    }

    /** Deletes a photo you took (photos from chats stay in their chat). */
    public void deleteFromGallery(GalleryItem g) {
        if (g.taken) {
            String key = hashes.get(g.path);
            for (var entry : hashes.entrySet()) {
                if (entry.getKey().startsWith("gallery/") && entry.getValue().equals(key)) store.delete(entry.getKey());
            }
        }
        cachedGallery = null;
        photos.remove(g.path);
    }

    // ================================================================== saving
    private String file() {
        return "phone-" + me.uuid + ".json";
    }

    private void load() {
        Map<String, Object> s = store.read(file());
        seq = Json.num(s, "seq");
        since = Json.str(s, "since");
        for (Map<String, Object> o : Json.list(s, "users")) {
            try {
                User u = users.computeIfAbsent(idOf(UUID.fromString(Json.str(o, "uuid"))), k -> new User(UUID.fromString(Json.str(o, "uuid"))));
                u.username = Json.str(o, "name");
                u.key = Json.str(o, "key");
                if (u.key != null) {
                    u.facetimeId = Crypto.number(u.key);
                    byNumber.put(u.facetimeId, u.id);
                }
                u.lastSeen = Json.num(o, "seen");
                if (Json.bool(o, "contact") && !contactIds.contains(u.id)) contactIds.add(u.id);
                long upTo = Json.num(o, "read");
                if (upTo > 0) readUpTo.put(u.id, upTo);
                for (Map<String, Object> mm : Json.list(o, "messages")) {
                    boolean mine = Json.bool(mm, "mine");
                    boolean sys = Json.bool(mm, "sys");
                    Message m = new Message(Json.num(mm, "id"), sys ? 0 : mine ? me.id : u.id, mine ? u.id : me.id,
                            Json.str(mm, "cid"), Json.str(mm, "text"), Json.num(mm, "ts"));
                    m.pending = Json.bool(mm, "pending");
                    m.failed = Json.bool(mm, "failed");
                    m.failReason = Json.str(mm, "reason");
                    m.photoFile = Json.str(mm, "photo");
                    m.sentAt = Json.num(mm, "sent");
                    m.recipientKey = Json.str(mm, "recipientKey");
                    if (m.pending && m.recipientKey == null) m.recipientKey = u.key;
                    chats.computeIfAbsent(u.id, k -> new ArrayList<>()).add(m);
                    if (!mine && m.clientMsgId != null) seen.computeIfAbsent(u.id, k -> new HashSet<>()).add(m.clientMsgId);
                }
            } catch (RuntimeException ignored) {
                // one broken entry must not lose the rest
            }
        }
        dirty = false;
    }

    private void save() {
        if (me == null) return;
        dirty = false;
        List<Object> list = new ArrayList<>();
        for (User u : users.values()) {
            if (u == me) continue;
            boolean contact = contactIds.contains(u.id);
            List<Message> msgs = chats.getOrDefault(u.id, List.of());
            if (!contact && msgs.isEmpty() && u.key == null) continue;
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("uuid", u.uuid.toString());
            o.put("name", u.username);
            if (u.key != null) o.put("key", u.key);
            o.put("seen", u.lastSeen);
            o.put("contact", contact);
            o.put("read", readUpTo.getOrDefault(u.id, 0L));
            List<Object> ml = new ArrayList<>();
            for (Message m : msgs) {
                Map<String, Object> mm = new LinkedHashMap<>();
                mm.put("id", m.id);
                mm.put("mine", m.from == me.id);
                if (m.from == 0) mm.put("sys", true);
                mm.put("cid", m.clientMsgId);
                mm.put("text", m.text);
                mm.put("ts", m.ts);
                if (m.pending && m.recipientKey != null) mm.put("recipientKey", m.recipientKey);
                if (m.pending) mm.put("pending", true);
                if (m.failed) mm.put("failed", true);
                if (m.failReason != null) mm.put("reason", m.failReason);
                if (m.photoFile != null) mm.put("photo", m.photoFile);
                if (m.sentAt != 0) mm.put("sent", m.sentAt);
                ml.add(mm);
            }
            o.put("messages", ml);
            list.add(o);
        }
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("seq", seq);
        String pos = relay.position();
        if (pos != null) since = pos;
        if (since != null) s.put("since", since);
        s.put("users", list);
        store.write(file(), s, true);
    }

    // ================================================================== calls
    public boolean callsAvailable() {
        return true;
    }

    public boolean microphoneActive() {
        return deviceActive || mic.isRunning();
    }

    public CallState callState() {
        return callState;
    }

    public User callPeer() {
        return callPeer;
    }

    public long callStartedAt() {
        return callStartedAt;
    }

    /** Short text shown for a few seconds after a call ended, else null. */
    public String recentCallEnd() {
        return System.currentTimeMillis() - lastCallEndAt < 3000 ? lastCallEnd : null;
    }

    public void startCall(long userId, Consumer<String> onError) {
        if(snap!=null && snap.recorder.recording()){onError.accept("Snap-Aufnahme läuft");return;}
        User u = users.get(userId);
        if (!ready()) {
            onError.accept("Keine Verbindung");
            return;
        }
        if (u == null || u.key == null) {
            onError.accept("Warte noch auf " + (u == null ? "den Kontakt" : u.username) + " (war noch nicht online)");
            return;
        }
        if (callState != CallState.IDLE) {
            onError.accept("Du bist bereits in einem Anruf");
            return;
        }
        CallLink l;
        try {
            l = new CallLink();
        } catch (java.net.SocketException e) {
            onError.accept("Anruf konnte nicht starten");
            return;
        }
        link = l;
        nativeSpeech=false;
        callState = CallState.OUTGOING;
        callPeer = u;
        callId = UUID.randomUUID().toString();
        callKey = Crypto.random(32);
        callSince = System.currentTimeMillis();
        ringAcked = false;
        lastCallEnd = null;
        String id = callId;
        CompletableFuture.supplyAsync(() -> loopbackOnly ? l.loopbackCandidates() : l.candidates()).thenAcceptAsync(cands -> {
            if (!id.equals(callId) || callState != CallState.OUTGOING) return;
            sendCall("call", Map.of("key", Crypto.b64(callKey), "c", cands, "video", true, "hd", true, "audio", PhoneCodec.ID));
        }, main);
        fireStatus();
    }

    /** For tests: calls on this PC only (loopback addresses, no STUN). */
    static volatile boolean loopbackOnly;

    private void incomingCall(User u, Map<String, Object> m) {
        String id = Json.str(m, "id");
        byte[] key = Crypto.unb64(Json.str(m, "key"));
        if (id == null || key == null || key.length != 32) return;
        if (callState != CallState.IDLE || (snap!=null && snap.recorder.recording())) {
            if (!id.equals(callId)) sendTo(u, Map.of("t", "decline", "id", id, "r", "busy"));
            return;
        }
        nativeSpeech=PhoneCodec.ID.equals(Json.str(m,"audio"));
        if (!nativeSpeech && !voice.isAvailable()) {
            sendTo(u, Map.of("t", "decline", "id", id,"r","update"));
            return;
        }
        callState = CallState.INCOMING;
        callId = id;
        callKey = key;
        callPeer = u;
        offerCands = strings(m.get("c"));
        peerVideo = Json.bool(m, "video"); hd=peerVideo&&Json.bool(m,"hd");
        callSince = System.currentTimeMillis();
        lastCallEnd = null;
        sendTo(u, Map.of("t", "ringing", "id", id));
        for (Listener l : listeners) l.onIncomingCall(u);
    }

    public void acceptCall() {
        if (callState != CallState.INCOMING) return;
        CallLink l;
        try {
            l = new CallLink();
        } catch (java.net.SocketException e) {
            endCallLocally("Anruf konnte nicht starten", true);
            return;
        }
        link = l;
        callState = CallState.CONNECTING;
        String id = callId;
        List<String> theirs = offerCands;
        CompletableFuture.supplyAsync(() -> loopbackOnly ? l.loopbackCandidates() : l.candidates()).thenAcceptAsync(cands -> {
            if (!id.equals(callId)) return;
            sendCall("answer", Map.of("c", cands, "video", true, "hd", true, "audio",nativeSpeech?PhoneCodec.ID:"opus"));
            l.start(theirs, callKey, false, linkListener());
        }, main);
        fireStatus();
    }

    public void declineCall() {
        if (callState != CallState.INCOMING) return;
        sendCall("decline", Map.of());
        endCallLocally("Abgelehnt", true);
    }

    public void endCall() {
        if (callState == CallState.IDLE) return;
        if (callState == CallState.INCOMING) {
            declineCall();
            return;
        }
        sendCall("end", Map.of());
        endCallLocally("Anruf beendet", true);
    }

    private void sendCall(String type, Map<String, Object> extra) {
        if (callPeer == null || callId == null) return;
        Map<String, Object> p = new LinkedHashMap<>(extra);
        p.put("t", type);
        p.put("id", callId);
        sendTo(callPeer, p);
    }

    private CallLink.Listener linkListener() {
        String id = callId;
        return new CallLink.Listener() {
            @Override
            public void onConnected() {
                main.execute(() -> {
                    if (id.equals(callId) && callState == CallState.CONNECTING) beginAudio();
                });
            }

            @Override
            public void onAudio(byte[] opus) {
                VoiceBackend.Codec c = rxCodec;
                if (c == null) return;
                short[] pcm;
                synchronized (c) {
                    pcm = c.decode(opus);
                }
                if(pcm==null||rxCodec!=c)return;
                if(device!=null)device.play(pcm);else player.push(pcm);
            }

            // One active decode and one replaceable frame per call. No backlog on the game thread.
            private byte[] latest;
            private boolean decoding;
            private long decodeAfter;
            @Override
            public synchronized void onVideo(byte[] jpeg) {
                long now=System.nanoTime();
                if(now<decodeAfter)return;
                decodeAfter=now+(hd?12_000_000L:35_000_000L);
                if(decoding){latest=jpeg;return;}
                decoding=true;
                decode(jpeg);
            }
            private void decode(byte[] jpeg){
                long stamp=System.nanoTime();
                CompletableFuture.supplyAsync(()->decodeLive("live-r-"+stamp,jpeg))
                    .whenComplete((image,failure)->main.execute(()->complete(image)));
            }
            private synchronized void complete(Photo image){
                boolean active=id.equals(callId)&&videoReady();
                if(active&&image!=null){
                    remoteFrame=image;
                    remoteAt=System.nanoTime();
                    countRemote();
                }
                byte[] pending=latest;
                latest=null;
                if(active&&pending!=null)decode(pending);
                else decoding=false;
            }

            @Override
            public void onClosed(String reason) {
                main.execute(() -> {
                    if (id.equals(callId)) endCallLocally(reason, true);
                });
            }
        };
    }

    private void beginAudio() {
        try {
            txCodec = nativeSpeech?new PhoneCodec():voice.newCodec();
            rxCodec = nativeSpeech?new PhoneCodec():voice.newCodec();
        } catch (RuntimeException e) {
            endCall();
            lastCallEnd = "Audio konnte nicht starten";
            return;
        }
        callStartedAt = System.currentTimeMillis();
        if(device==null)player.start();
        micMuted = false;
        changeCamera(settings.autoVideo, settings.frontCamera);
        callState = CallState.ACTIVE;
        openPhoneMic();
        fireStatus();
    }

    private void endCallLocally(String reason, boolean announce) {
        boolean wasInCall = callState != CallState.IDLE;
        callState = CallState.IDLE;
        changeCamera(false, true);
        peerVideo = false; hd=false;
        remoteFrame = null;
        callId = null;
        CallLink l = link;
        link = null;
        if (l != null) l.close();
        closePhoneMic();
        player.stop();
        VoiceBackend.Codec t = txCodec, r = rxCodec;
        txCodec = null;
        rxCodec = null;
        if (t != null) t.close();
        if (r != null) r.close();
        if (reason != null && wasInCall) {
            lastCallEnd = reason;
            lastCallEndAt = System.currentTimeMillis();
            if (announce) for (Listener li : listeners) li.onCallEnded(reason);
        }
        fireStatus();
    }

    /** True while the microphone should not also go to nearby players. */
    public boolean suppressProximityVoice() {
        return callState == CallState.ACTIVE && settings.muteProximityDuringCall;
    }

    // Only the phone's selected input can feed a call. Closing invalidates late frames.
    private void openPhoneMic(){
        int ticket=++captureId;
        java.util.function.Consumer<short[]> sink=pcm->{
            if(ticket==captureId)sendFrame(pcm);
        };
        if(device!=null)deviceActive=device.open(sink);
        else if(!loopbackOnly)mic.start(sink);
    }
    private void closePhoneMic(){
        captureId++;
        if(deviceActive){deviceActive=false;device.close();}
        mic.stop();
    }
    public void togglePhoneMic(){
        if(callState!=CallState.ACTIVE)return;
        if(!micMuted&&microphoneActive()){
            micMuted=true;
            closePhoneMic();
        }else{
            micMuted=false;
            openPhoneMic();
        }
    }

    private void sendFrame(short[] pcm) {
        VoiceBackend.Codec c = txCodec;
        CallLink l = link;
        if (micMuted || callState != CallState.ACTIVE || c == null || l == null || pcm == null || pcm.length == 0) return;
        byte[] opus;
        synchronized (c) {
            opus = c.encode(pcm);
        }
        if (opus != null && opus.length > 0) l.sendAudio(opus);
    }

    // ================================================================== helpers
    public Status status() {
        return status;
    }

    public String statusText() {
        return statusText;
    }

    public User me() {
        return me;
    }

    public boolean ready() {
        return status == Status.LOGGED_IN && me != null;
    }

    private void setStatus(Status s, String text) {
        status = s;
        statusText = text == null ? "" : text;
        fireStatus();
    }

    private void fireStatus() {
        for (Listener l : listeners) l.onStatusChanged();
    }

    /** For tests: runs after everything queued on the main executor so far. */
    CompletableFuture<Void> barrier() {
        return CompletableFuture.runAsync(() -> {}, main);
    }

    /** Where photos are kept (for tests). */
    Path photoDir() {
        return store.dir().resolve("photos");
    }

    static boolean exists(Path p) {
        return Files.exists(p);
    }
}
