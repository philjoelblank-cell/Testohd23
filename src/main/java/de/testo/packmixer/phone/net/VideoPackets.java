package de.testo.packmixer.phone.net;

import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.function.Consumer;

/** Bounded, independently decodable JPEGs. A lost datagram never blocks the following frame. */
public final class VideoPackets {
    public static final int LEGACY_LIMIT=112_000, LIMIT=240_000;
    static final int PART = 1100;
    private static final int HEADER = 12;
    private long newest = -1;
    private final Frame[] frames = new Frame[3];

    public static void split(int id, byte[] jpg, Consumer<byte[]> send) {
        if (jpg == null || jpg.length == 0 || jpg.length > LIMIT) return;
        for (int off = 0; off < jpg.length; off += PART) {
            int n = Math.min(PART, jpg.length - off);
            send.accept(ByteBuffer.allocate(HEADER + n).putInt(id).putInt(jpg.length)
                    .putInt(off).put(jpg, off, n).array());
        }
    }

    private static final class Frame {
        final long id;
        final byte[] bytes;
        final BitSet parts = new BitSet();
        int received;
        Frame(long id, int length) { this.id = id; bytes = new byte[length]; }
    }

    public byte[] receive(byte[] packet) {
        if (packet.length <= HEADER || packet.length > PART + HEADER) return null;
        ByteBuffer b = ByteBuffer.wrap(packet);
        long id = Integer.toUnsignedLong(b.getInt());
        int len = b.getInt(), off = b.getInt();
        if (id <= newest || len <= 0 || len > LIMIT || off < 0 || off >= len || off % PART != 0
                || b.remaining() != Math.min(PART, len - off)) return null;
        int idx = (int)(id % frames.length);
        Frame f = frames[idx];
        if (f != null && f.id > id) return null;
        if (f == null || f.id != id) frames[idx] = f = new Frame(id, len);
        if (len != f.bytes.length || f.parts.get(off / PART)) return null;
        f.parts.set(off / PART);
        f.received += b.remaining();
        b.get(f.bytes, off, b.remaining());
        if (f.received != len) return null;
        newest = id;
        frames[idx] = null;
        return f.bytes;
    }
}
