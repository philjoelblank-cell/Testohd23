package de.testo.packmixer.phone;

import static de.testo.packmixer.phone.PhoneCheck.*;
import de.testo.packmixer.phone.net.Relay;
import de.testo.packmixer.phone.snap.SnapDirect;
import de.testo.packmixer.phone.snap.SnapMedia;
import de.testo.packmixer.phone.ui.Photo;
import java.util.*;
import static de.testo.packmixer.phone.net.Json.*;

/**
 * Snaps through the phone inbox: big ones go to the relay once as encrypted files (shared by all friends), the friend
 * gets the links; a friend on an older version still gets the old way.
 */
public class SnapDirectCheck {
    static SnapDirect link(FaceTimeService s) { return (SnapDirect) s.snap.link; }

    static void tickAll(FaceTimeService... all) { for (var s : all) s.snap.tick(); }

    static boolean got(FaceTimeService to, FaceTimeService from, String type, int count) {
        tickAll(to, from);
        return list(link(to).state, "messages").stream().filter(m -> from.me().uuid.toString().equals(m.get("from")) && type.equals(m.get("type"))).count() >= count;
    }

    static boolean delivered(FaceTimeService from, FaceTimeService to) {
        tickAll(to, from);
        return list(link(from).state, "messages").stream().filter(m -> to.me().uuid.toString().equals(m.get("to")))
                .allMatch(m -> bool(m, "delivered") || bool(m, "read"));
    }

    static void friends(FaceTimeService a, FaceTimeService b) throws Exception {
        String bid = b.me().uuid.toString(), aid = a.me().uuid.toString();
        link(a).request(Map.of("op", "request", "to", bid), null, null);
        waitUntil(() -> { tickAll(a, b); return list(link(b).state, "contacts").stream().anyMatch(c -> aid.equals(c.get("id")) && "request".equals(c.get("relation"))); }, "request arrives");
        link(b).request(Map.of("op", "accept", "to", aid), null, null);
        waitUntil(() -> { tickAll(a, b); return list(link(a).state, "contacts").stream().anyMatch(c -> bid.equals(c.get("id")) && "friends".equals(c.get("relation"))); }, "friends");
    }

    public static void main(String[] args) throws Exception {
        var a = phone("SnapA");
        var b = phone("SnapB");
        var c = phone("SnapC");
        try {
            waitUntil(() -> a.user(b.me().id) != null && b.user(a.me().id) != null && a.user(c.me().id) != null && c.user(a.me().id) != null, "directory");
            a.addContact("SnapB", PhoneCheck::done);
            a.addContact("SnapC", PhoneCheck::done);
            b.addContact("SnapA", PhoneCheck::done);
            c.addContact("SnapA", PhoneCheck::done);
            waitUntil(() -> a.user(b.me().id).files && a.user(c.me().id).files, "new phones say they take files");
            friends(a, b);
            friends(a, c);
            System.out.println("OK snap friends");

            // a big photo (noise, about 2.4 MB): goes up as 2 files, the message only carries the links
            int[] px = new int[1100 * 620];
            var rnd = new Random(3);
            for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | rnd.nextInt(0xFFFFFF);
            byte[] jpeg = Photo.encode(px, 1100, 620, 1100, 620, .99f);
            byte[] raw = SnapMedia.photo(jpeg).encode();
            require(raw.length > 2_000_000, "big enough for 2 files: " + raw.length);
            int before = Relay.Memory.files();
            link(a).request(Map.of("op", "send", "to", b.me().uuid.toString(), "type", "photo", "text", "", "reply", ""), raw, null);
            try { waitUntil(() -> got(b, a, "photo", 1), "big snap arrives"); }
            catch (AssertionError e) {
                System.out.println("A error=" + link(a).error + " notice=" + a.snap.notice + " busy=" + link(a).busy);
                for (var m : list(link(a).state, "messages")) { var x = new LinkedHashMap<>(m); x.remove("text"); System.out.println("A msg " + x); }
                System.out.println("B notice=" + b.snap.notice + " files=" + Relay.Memory.files());
                throw e;
            }
            waitUntil(() -> delivered(a, b), "big snap delivered");
            require(Relay.Memory.files() - before == 2, "uploaded once in 2 files: " + (Relay.Memory.files() - before));
            System.out.println("OK big snap " + raw.length + " bytes as 2 files, delivered");

            // to two friends at once: the files are shared, not uploaded per friend
            before = Relay.Memory.files();
            boolean[] done = {false};
            link(a).sendMany(List.of(b.me().uuid.toString(), c.me().uuid.toString()), "photo", "", "", raw, s -> done[0] = true);
            waitUntil(() -> done[0] && got(b, a, "photo", 2) && got(c, a, "photo", 1), "snap to two friends");
            waitUntil(() -> delivered(a, b) && delivered(a, c), "both delivered");
            require(Relay.Memory.files() - before == 2, "shared files for both friends: " + (Relay.Memory.files() - before));
            System.out.println("OK one upload for two friends");

            // a friend on an older version (no files): the old way still works
            a.user(c.me().id).files = false;
            before = Relay.Memory.files();
            link(a).request(Map.of("op", "send", "to", c.me().uuid.toString(), "type", "photo", "text", "", "reply", ""), raw, null);
            waitUntil(() -> got(c, a, "photo", 2), "old way arrives");
            waitUntil(() -> delivered(a, c), "old way delivered");
            require(Relay.Memory.files() == before, "no files for an old phone");
            System.out.println("OK older friend gets it the old way");
            a.user(c.me().id).files = true;

            // the relay said its free limit is used up: big Snaps wait (no upload, nothing published), then go
            Relay.Memory.full = true;
            before = Relay.Memory.files();
            int sent = Relay.Memory.PUBLISHED.get();
            link(a).request(Map.of("op", "send", "to", b.me().uuid.toString(), "type", "photo", "text", "", "reply", ""), raw, null);
            long until = System.currentTimeMillis() + 3000;
            waitUntil(() -> { tickAll(a, b); return System.currentTimeMillis() > until; }, "limited: big snap waits");
            require(Relay.Memory.files() == before && Relay.Memory.PUBLISHED.get() == sent, "nothing uploaded while limited");
            require(a.snap.notice.contains("Relay-Limit"), "limit shown: " + a.snap.notice);
            Relay.Memory.full = false;
            waitUntil(() -> got(b, a, "photo", 3), "after the limit it arrives");
            waitUntil(() -> delivered(a, b), "delivered after the limit");
            System.out.println("OK relay limit: big snap waited, then arrived");

            // the free messages for big things are used up today: big Snaps wait, small ones (a text) still go
            Relay.Memory.bulkFull = true;
            int filesNow = Relay.Memory.files();
            link(a).request(Map.of("op", "send", "to", b.me().uuid.toString(), "type", "photo", "text", "", "reply", ""), raw, null);
            long gap = System.currentTimeMillis() + 800;
            waitUntil(() -> { tickAll(a, b); return System.currentTimeMillis() > gap; }, "photo queued");
            link(a).request(Map.of("op", "send", "to", b.me().uuid.toString(), "type", "text", "text", "kurz", "reply", ""), new byte[0], null);
            waitUntil(() -> got(b, a, "text", 1), "small snap still goes when big ones wait");
            long hold = System.currentTimeMillis() + 2500;
            waitUntil(() -> { tickAll(a, b); return System.currentTimeMillis() > hold; }, "big one waits");
            require(Relay.Memory.files() == filesNow, "no big upload while the budget is used up");
            Relay.Memory.bulkFull = false;
            waitUntil(() -> got(b, a, "photo", 4), "big one goes when there is budget again");
            System.out.println("OK budget: big snaps wait, small ones go");

            // the relay's file space runs out after the first file: the next try goes on from the second file
            Relay.Memory.storesLeft = 1;
            before = Relay.Memory.files();
            link(a).request(Map.of("op", "send", "to", b.me().uuid.toString(), "type", "photo", "text", "", "reply", ""), raw, null);
            long half = System.currentTimeMillis() + 3000;
            waitUntil(() -> { tickAll(a, b); return System.currentTimeMillis() > half; }, "upload stops halfway");
            require(Relay.Memory.files() - before == 1, "one file up: " + (Relay.Memory.files() - before));
            Relay.Memory.storesLeft = -1;
            long resumeBy = System.nanoTime() + 45_000_000_000L;
            while (!got(b, a, "photo", 5)) {
                require(System.nanoTime() < resumeBy, "resumed upload arrives");
                Runnable t = main.poll();
                if (t == null) Thread.sleep(20); else t.run();
            }
            waitUntil(() -> delivered(a, b), "resumed delivered");
            require(Relay.Memory.files() - before == 2, "resumed, not uploaded again: " + (Relay.Memory.files() - before) + " files");
            System.out.println("OK upload resumed after the relay ran full (2 files, not 3)");

            // a very big Snap to a friend whose phone does not take files: waits for their update, nothing published
            a.user(c.me().id).files = false;
            byte[] huge = Arrays.copyOf(raw, 6_500_000);
            sent = Relay.Memory.PUBLISHED.get();
            link(a).request(Map.of("op", "send", "to", c.me().uuid.toString(), "type", "photo", "text", "", "reply", ""), huge, null);
            long w = System.currentTimeMillis() + 3000;
            waitUntil(() -> { tickAll(a, c); return System.currentTimeMillis() > w; }, "huge snap waits for the update");
            require(Relay.Memory.PUBLISHED.get() == sent, "not sent the old way: " + (Relay.Memory.PUBLISHED.get() - sent) + " packets");
            require(list(link(a).state, "messages").stream().anyMatch(m -> bool(m, "update")), "marked as waiting for the update");
            int filesBefore = Relay.Memory.files();
            a.user(c.me().id).files = true;
            waitUntil(() -> { tickAll(a, c); return Relay.Memory.files() - filesBefore >= 4; }, "after the update it goes up as files");
            require(list(link(a).state, "messages").stream().noneMatch(m -> bool(m, "update")), "update mark gone");
            System.out.println("OK huge snap waited for the friend's update, then went as files");
            System.out.println("SNAP DIRECT PASS big snaps as files once, shared by friends, older phones the old way, relay limit waits, uploads resume");
        } finally {
            a.stop(); b.stop(); c.stop();
        }
    }
}
