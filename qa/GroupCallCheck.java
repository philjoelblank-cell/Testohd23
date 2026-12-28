package de.testo.packmixer.phone;

import de.testo.packmixer.phone.ui.Photo;
import static de.testo.packmixer.phone.PhoneCheck.*;

import java.util.List;

/** A FaceTime group call with three phones: everyone hears and sees everyone, one leaves, the call goes on. */
public class GroupCallCheck {
    public static void main(String[] args) throws Exception {
        FaceTimeService.loopbackOnly = true;
        var a = phone("CallA");
        var b = phone("CallB");
        var c = phone("CallC");
        try {
            waitUntil(() -> a.user(b.me().id) != null && a.user(c.me().id) != null && b.user(c.me().id) != null
                    && c.user(a.me().id) != null && b.user(a.me().id) != null && c.user(b.me().id) != null, "directory");
            Object[] made = {null};
            a.createGroup("Clan", List.of(b.me().id, c.me().id), r -> made[0] = r);
            var g = (FaceTimeService.Group) made[0];
            waitUntil(() -> b.group(g.id) != null && c.group(g.id) != null, "group");
            for (var s : List.of(a, b, c)) for (var u : s.members(s.group(g.id))) u.online = true;
            a.startGroupCall(g.id, PhoneCheck::done);
            waitUntil(() -> b.callState() == FaceTimeService.CallState.INCOMING && c.callState() == FaceTimeService.CallState.INCOMING, "both ringing");
            require(b.callGroup() != null && "Clan".equals(b.callTitle()), "group shown when ringing");
            b.acceptCall();
            waitUntil(() -> a.callState() == FaceTimeService.CallState.ACTIVE && b.callState() == FaceTimeService.CallState.ACTIVE, "first joins");
            c.acceptCall();
            waitUntil(() -> a.callPeople().size() == 2 && b.callPeople().size() == 2 && c.callPeople().size() == 2, "everyone with everyone");
            // sound: everyone speaks, everyone hears the others
            short[] tone = new short[960];
            for (int i = 0; i < tone.length; i++) tone[i] = (short) (8000 * Math.sin(i / 7.0));
            long before = c.mixed;
            for (int i = 0; i < 25; i++) { a.testSpeak(tone); b.testSpeak(tone); Thread.sleep(20); Runnable t = main.poll(); if (t != null) t.run(); }
            waitUntil(() -> c.mixed > before + 5, "voices mixed");
            // pictures: A's gameplay reaches B and C
            int[] px = new int[320 * 180];
            for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (i * 37);
            byte[] jpg = Photo.encode(px, 320, 180, 320, 180, .9f);
            a.changeCamera(true, false);
            for (int i = 0; i < 20; i++) { a.publishFrame(a.videoEpoch(), new Photo("p" + i, 32, 18, new int[32 * 18]), jpg); Thread.sleep(30); Runnable t = main.poll(); if (t != null) t.run(); }
            waitUntil(() -> b.remoteFrames().stream().anyMatch(e -> e.getKey().id == a.me().id && e.getValue() != null)
                    && c.remoteFrames().stream().anyMatch(e -> e.getKey().id == a.me().id && e.getValue() != null), "gameplay to both");
            require(b.remoteFrames().size() == 2, "two tiles for B");
            // C sends too: B must see two different people in two different pictures (one stream each)
            c.changeCamera(true, false);
            for (int i = 0; i < 20; i++) { c.publishFrame(c.videoEpoch(), new Photo("q" + i, 32, 18, new int[32 * 18]), jpg); Thread.sleep(30); Runnable t = main.poll(); if (t != null) t.run(); }
            waitUntil(() -> b.remoteFrames().stream().allMatch(e -> e.getValue() != null), "B has both pictures");
            var tiles = b.remoteFrames();
            String s0 = Photo.streamSlot(tiles.get(0).getValue().key), s1 = Photo.streamSlot(tiles.get(1).getValue().key);
            require(!s0.equals(s1), "one picture stream per person: " + s0 + " / " + s1);
            require(s0.equals("live-r-" + tiles.get(0).getKey().id) && s1.equals("live-r-" + tiles.get(1).getKey().id), "stream named after the person: " + s0 + " " + s1);
            require(Photo.streamSlot("live-r-123").equals("live-r") && Photo.streamSlot("live-l-7").equals("live-l"), "1:1 calls keep their stream");
            c.endCall();
            waitUntil(() -> a.callPeople().size() == 1 && b.callPeople().size() == 1, "one leaves, call goes on");
            require(a.callState() == FaceTimeService.CallState.ACTIVE, "still in the call");
            a.endCall();
            waitUntil(() -> b.callState() == FaceTimeService.CallState.IDLE, "last one alone: call over");
            System.out.println("GROUP CALL PASS 3 phones, everyone linked, voices mixed, video to all, one picture per person, leave");
        } finally {
            a.stop();
            b.stop();
            c.stop();
        }
    }
}
