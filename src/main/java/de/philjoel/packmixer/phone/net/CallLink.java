package de.philjoel.packmixer.phone.net;

import javax.crypto.Cipher;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The line of a call: straight from one PC to the other over UDP, no server in between.
 * <p>
 * Both phones tell each other (through the encrypted relay) where they can be reached: their addresses in the home
 * network, their IPv6 addresses and the public address a STUN server sees (Google's and Cloudflare's free ones, only
 * asked "what is my address"). Then both send small probe packets to all of the other's addresses at the same time,
 * which opens the way through both routers ("hole punching"). The first address that answers is used. Everything on
 * the line is encrypted with a key that only the two phones know.
 */
public final class CallLink {
    public interface Listener {
        void onConnected();

        void onAudio(byte[] opus);

        /** A whole video frame (JPEG) of the other side's gameplay. */
        default void onVideo(byte[] jpeg) {}

        void onClosed(String reason);
    }

    private static final byte PROBE = 1, PROBE_ACK = 2, AUDIO = 3, KEEPALIVE = 4, BYE = 5, VIDEO = 6;
    /** Video frames are cut into pieces that fit into one UDP packet everywhere. */
    private static final int VIDEO_CHUNK = 1100, VIDEO_MAX = 120_000;
    private static final int MAGIC = 0x2112A442;
    private static final String[] STUN = {"stun.l.google.com:19302", "stun1.l.google.com:19302", "stun.cloudflare.com:3478"};
    private static final long CONNECT_TIMEOUT_MS = 15_000, LOST_MS = 10_000;

    private final DatagramSocket socket;
    private final Set<String> mapped = Collections.synchronizedSet(new LinkedHashSet<>());
    private final byte[] stunTx = Crypto.random(12);
    private volatile Listener listener;
    private volatile byte[] txKey, rxKey;
    private volatile List<InetSocketAddress> remotes = List.of();
    private volatile InetSocketAddress remote;
    private volatile boolean connected, closed;
    private volatile long startedAt, lastRx, lastTx;
    private int txSeq;
    private long rxSeqMax = -1;
    private final Thread rxThread;
    private int videoTx;
    private long videoShown = -1;
    private final java.util.Map<Long, byte[][]> videoParts = new java.util.HashMap<>();

    public CallLink() throws SocketException {
        socket = new DatagramSocket(0);
        socket.setSoTimeout(250);
        rxThread = new Thread(this::receiveLoop, "Testo-Phone-Call");
        rxThread.setDaemon(true);
        rxThread.start();
    }

    /** Where this phone can be reached ("ip:port", "[ipv6]:port"). Asks the STUN servers (waits up to a second). */
    public List<String> candidates() {
        int port = socket.getLocalPort();
        List<String> out = new ArrayList<>();
        for (String s : STUN) {
            try {
                String host = s.substring(0, s.lastIndexOf(':'));
                int p = Integer.parseInt(s.substring(s.lastIndexOf(':') + 1));
                for (InetAddress a : InetAddress.getAllByName(host)) send(stunRequest(), new InetSocketAddress(a, p));
            } catch (IOException | RuntimeException ignored) {
                // that STUN server is not reachable from here, the others may be
            }
        }
        long until = System.currentTimeMillis() + 1000;
        while (System.currentTimeMillis() < until && mapped.size() < 2) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                break;
            }
        }
        synchronized (mapped) {
            out.addAll(mapped);
        }
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a.isLinkLocalAddress() || a.isLoopbackAddress() || a.isAnyLocalAddress()) continue;
                    if (a instanceof Inet6Address && (a.getAddress()[0] & 0xFE) == 0xFC) continue; // unique local, not routed
                    String c = format(new InetSocketAddress(a, port));
                    if (!out.contains(c)) out.add(c);
                }
            }
        } catch (SocketException ignored) {
        }
        return out.size() > 12 ? out.subList(0, 12) : out;
    }

    /** For tests: only the loopback address. */
    public List<String> loopbackCandidates() {
        return List.of("127.0.0.1:" + socket.getLocalPort());
    }

    /**
     * Starts probing the other phone. Both sides call this with the other's addresses and the same call key;
     * {@code caller} decides which direction uses which half of the key.
     */
    public void start(List<String> remoteCandidates, byte[] callKey, boolean caller, Listener l) {
        List<InetSocketAddress> r = new ArrayList<>();
        for (String c : remoteCandidates) {
            InetSocketAddress a = parse(c);
            if (a != null) r.add(a);
        }
        remotes = r;
        byte[] a = Crypto.hkdf(callKey, "caller".getBytes(StandardCharsets.UTF_8), 32);
        byte[] b = Crypto.hkdf(callKey, "callee".getBytes(StandardCharsets.UTF_8), 32);
        txKey = caller ? a : b;
        rxKey = caller ? b : a;
        listener = l;
        startedAt = System.currentTimeMillis();
        Thread t = new Thread(this::driveLoop, "Testo-Phone-Call-Probe");
        t.setDaemon(true);
        t.start();
    }

    public boolean isConnected() {
        return connected && !closed;
    }

    public void sendAudio(byte[] opus) {
        InetSocketAddress to = remote;
        if (!connected || closed || to == null) return;
        packet(AUDIO, opus, to);
    }

    /** Sends one frame of the gameplay (JPEG), in pieces; a frame with a lost piece is simply skipped. */
    public void sendVideo(byte[] jpeg) {
        InetSocketAddress to = remote;
        if (!connected || closed || to == null || jpeg == null || jpeg.length == 0 || jpeg.length > VIDEO_MAX) return;
        int count = (jpeg.length + VIDEO_CHUNK - 1) / VIDEO_CHUNK;
        if (count > 255) return;
        int id;
        synchronized (this) {
            id = ++videoTx;
        }
        for (int i = 0; i < count; i++) {
            int off = i * VIDEO_CHUNK, len = Math.min(VIDEO_CHUNK, jpeg.length - off);
            byte[] p = new byte[6 + len];
            writeInt(p, 0, id);
            p[4] = (byte) i;
            p[5] = (byte) count;
            System.arraycopy(jpeg, off, p, 6, len);
            packet(VIDEO, p, to);
        }
    }

    private void videoPart(byte[] p) {
        if (p.length < 7) return;
        long id = readInt(p, 0) & 0xFFFFFFFFL;
        int i = p[4] & 0xFF, count = p[5] & 0xFF;
        if (count == 0 || i >= count) return;
        byte[] whole = null;
        synchronized (videoParts) {
            if (id <= videoShown) return; // older than what is on screen
            byte[][] parts = videoParts.computeIfAbsent(id, k -> new byte[count][]);
            if (parts.length != count) return;
            parts[i] = Arrays.copyOfRange(p, 6, p.length);
            int len = 0;
            for (byte[] part : parts) {
                if (part == null) { len = -1; break; }
                len += part.length;
            }
            if (len > 0 && len <= VIDEO_MAX) {
                whole = new byte[len];
                int o = 0;
                for (byte[] part : parts) { System.arraycopy(part, 0, whole, o, part.length); o += part.length; }
                videoShown = id;
                videoParts.keySet().removeIf(k -> k <= id);
            }
            if (videoParts.size() > 4) videoParts.keySet().removeIf(k -> k < id - 3); // lost pieces: forget old frames
        }
        Listener l = listener;
        if (whole != null && l != null) l.onVideo(whole);
    }

    /** Hangs up (tells the other side if it can still be reached). */
    public void close() {
        if (closed) return;
        InetSocketAddress to = remote;
        if (to != null && txKey != null) for (int i = 0; i < 3; i++) packet(BYE, new byte[0], to);
        closed = true;
        socket.close();
    }

    // ------------------------------------------------------------------ inside
    private void driveLoop() {
        long nextProbe = 0;
        while (!closed) {
            long now = System.currentTimeMillis();
            if (!connected) {
                if (now - startedAt > CONNECT_TIMEOUT_MS) {
                    finish("Verbindung nicht möglich");
                    return;
                }
                if (now >= nextProbe) {
                    for (InetSocketAddress a : remotes) packet(PROBE, new byte[0], a);
                    nextProbe = now + 150;
                }
            } else {
                if (now - lastRx > LOST_MS) {
                    finish("Verbindung abgebrochen");
                    return;
                }
                if (now - lastTx > 1000 && remote != null) packet(KEEPALIVE, new byte[0], remote);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void finish(String reason) {
        boolean was = closed;
        close();
        Listener l = listener;
        if (!was && l != null) l.onClosed(reason);
    }

    private void receiveLoop() {
        byte[] buf = new byte[2048];
        while (!closed) {
            DatagramPacket p = new DatagramPacket(buf, buf.length);
            try {
                socket.receive(p);
            } catch (SocketTimeoutException e) {
                continue;
            } catch (IOException e) {
                return;
            }
            byte[] d = Arrays.copyOf(p.getData(), p.getLength());
            InetSocketAddress from = (InetSocketAddress) p.getSocketAddress();
            if (d.length >= 20 && readInt(d, 4) == MAGIC) {
                stunResponse(d);
                continue;
            }
            handle(d, from);
        }
    }

    private void handle(byte[] d, InetSocketAddress from) {
        byte[] key = rxKey;
        if (key == null || d.length < 5 + 16) return;
        byte type = d[0];
        long seq = readInt(d, 1) & 0xFFFFFFFFL;
        byte[] plain;
        try {
            plain = Crypto.gcm(Cipher.DECRYPT_MODE, key, nonce(seq), Arrays.copyOfRange(d, 5, d.length), new byte[]{type});
        } catch (RuntimeException e) {
            return; // not ours / forged
        }
        lastRx = System.currentTimeMillis();
        if (remote == null || (!connected && type == PROBE_ACK)) remote = from;
        switch (type) {
            case PROBE -> packet(PROBE_ACK, new byte[0], from);
            case AUDIO -> {
                synchronized (this) {
                    if (seq <= rxSeqMax - 200 || seq == rxSeqMax) return; // replayed or doubled
                    rxSeqMax = Math.max(rxSeqMax, seq);
                }
                Listener l = listener;
                if (connected && l != null) l.onAudio(plain);
            }
            case VIDEO -> {
                if (connected) videoPart(plain);
            }
            case BYE -> {
                finish("Anruf beendet");
                return;
            }
            default -> {
            }
        }
        if (!connected && (type == PROBE || type == PROBE_ACK || type == KEEPALIVE || type == AUDIO)) {
            connected = true;
            Listener l = listener;
            if (l != null) l.onConnected();
        }
    }

    private void packet(byte type, byte[] payload, InetSocketAddress to) {
        byte[] key = txKey;
        if (key == null || closed) return;
        int seq;
        synchronized (this) {
            seq = ++txSeq;
        }
        byte[] c = Crypto.gcm(Cipher.ENCRYPT_MODE, key, nonce(seq & 0xFFFFFFFFL), payload, new byte[]{type});
        byte[] out = new byte[5 + c.length];
        out[0] = type;
        writeInt(out, 1, seq);
        System.arraycopy(c, 0, out, 5, c.length);
        send(out, to);
        lastTx = System.currentTimeMillis();
    }

    private void send(byte[] data, InetSocketAddress to) {
        try {
            socket.send(new DatagramPacket(data, data.length, to));
        } catch (IOException | RuntimeException ignored) {
            // e.g. no IPv6 route: the other addresses may work
        }
    }

    private static byte[] nonce(long seq) {
        byte[] n = new byte[12];
        for (int i = 0; i < 8; i++) n[11 - i] = (byte) (seq >>> (8 * i));
        return n;
    }

    private byte[] stunRequest() {
        byte[] r = new byte[20];
        r[0] = 0;
        r[1] = 1; // binding request
        writeInt(r, 4, MAGIC);
        System.arraycopy(stunTx, 0, r, 8, 12);
        return r;
    }

    private void stunResponse(byte[] d) {
        if (d[0] != 1 || d[1] != 1) return; // binding success
        for (int i = 0; i < 12; i++) if (d[8 + i] != stunTx[i]) return;
        int len = ((d[2] & 0xFF) << 8) | (d[3] & 0xFF), pos = 20;
        while (pos + 4 <= 20 + len && pos + 4 <= d.length) {
            int type = ((d[pos] & 0xFF) << 8) | (d[pos + 1] & 0xFF), alen = ((d[pos + 2] & 0xFF) << 8) | (d[pos + 3] & 0xFF);
            int v = pos + 4;
            if ((type == 0x0020 || type == 0x0001) && v + 4 <= d.length) {
                boolean xor = type == 0x0020;
                int family = d[v + 1] & 0xFF;
                int port = ((d[v + 2] & 0xFF) << 8) | (d[v + 3] & 0xFF);
                if (xor) port ^= MAGIC >>> 16;
                byte[] addr = family == 1 ? new byte[4] : new byte[16];
                if (v + 4 + addr.length <= d.length) {
                    for (int i = 0; i < addr.length; i++) {
                        byte b = d[v + 4 + i];
                        if (xor) b ^= i < 4 ? (byte) (MAGIC >>> (24 - 8 * i)) : d[8 + i - 4];
                        addr[i] = b;
                    }
                    try {
                        mapped.add(format(new InetSocketAddress(InetAddress.getByAddress(addr), port & 0xFFFF)));
                    } catch (IOException ignored) {
                    }
                }
            }
            pos = v + ((alen + 3) & ~3);
        }
    }

    static String format(InetSocketAddress a) {
        InetAddress ip = a.getAddress();
        String h = ip.getHostAddress();
        int pct = h.indexOf('%');
        if (pct >= 0) h = h.substring(0, pct);
        return (ip instanceof Inet4Address ? h : "[" + h + "]") + ":" + a.getPort();
    }

    static InetSocketAddress parse(String c) {
        try {
            int colon = c.lastIndexOf(':');
            String host = c.substring(0, colon);
            if (host.startsWith("[")) host = host.substring(1, host.length() - 1);
            if (!host.matches("[0-9a-fA-F:.]+")) return null; // addresses only, never names to look up
            return new InetSocketAddress(InetAddress.getByName(host), Integer.parseInt(c.substring(colon + 1)));
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    private static int readInt(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16) | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static void writeInt(byte[] b, int o, int v) {
        b[o] = (byte) (v >>> 24);
        b[o + 1] = (byte) (v >>> 16);
        b[o + 2] = (byte) (v >>> 8);
        b[o + 3] = (byte) v;
    }
}
