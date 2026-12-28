package de.testo.packmixer.phone;

import static de.testo.packmixer.phone.PhoneCheck.*;

import java.util.List;

/** Groups with three phones: create, messages both ways, rename, leave, nothing for who left. */
public class GroupCheck {
    static boolean has(FaceTimeService s, long chat, String text) {
        for (var m : s.messages(chat)) if (m.text.equals(text)) return true;
        return false;
    }

    public static void main(String[] args) throws Exception {
        var a = phone("GroupA");
        var b = phone("GroupB");
        var c = phone("GroupC");
        try {
            waitUntil(() -> a.user(b.me().id) != null && a.user(c.me().id) != null && b.user(c.me().id) != null
                    && c.user(a.me().id) != null && b.user(a.me().id) != null && c.user(b.me().id) != null, "directory");
            a.addContact("GroupB", PhoneCheck::done);
            a.addContact("GroupC", PhoneCheck::done);
            Object[] made = {null};
            a.createGroup("Clan", List.of(b.me().id, c.me().id), r -> made[0] = r);
            require(made[0] instanceof FaceTimeService.Group, "create: " + made[0]);
            var g = (FaceTimeService.Group) made[0];
            waitUntil(() -> b.group(g.id) != null && c.group(g.id) != null, "group reaches both");
            require("Clan".equals(b.group(g.id).name) && b.group(g.id).members.size() == 3, "group info");
            a.sendMessage(g.id, "Hallo Clan");
            waitUntil(() -> has(b, g.id, "Hallo Clan") && has(c, g.id, "Hallo Clan"), "message to all");
            waitUntil(() -> a.messages(g.id).stream().noneMatch(m -> m.pending), "both confirmed");
            require(b.unread(g.id) == 1, "unread " + b.unread(g.id));
            b.sendMessage(g.id, "Moin");
            waitUntil(() -> has(a, g.id, "Moin") && has(c, g.id, "Moin"), "reply to all");
            var fromB = c.messages(g.id).stream().filter(m -> m.text.equals("Moin")).findFirst().orElseThrow();
            require(fromB.from == b.me().id, "sender shown");
            require(c.conversations().contains(g.id), "group in chat list");
            b.renameGroup(g.id, "PvP Clan");
            waitUntil(() -> "PvP Clan".equals(a.group(g.id).name) && "PvP Clan".equals(c.group(g.id).name), "rename");
            // photos: put on the relay once (a big one in parts), every member gets the link and shows it unchanged
            int[] px = new int[1280 * 720];
            java.util.Random rnd = new java.util.Random(5);
            for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | rnd.nextInt(0xFFFFFF); // noise: a JPEG as big as it gets
            byte[] big = de.testo.packmixer.phone.ui.Photo.encode(px, 1280, 720, 1280, 720, .99f);
            require(big.length > de.testo.packmixer.phone.net.Relay.FILE_MAX, "test photo should need two parts: " + big.length);
            a.sendPhoto(g.id, big, "Screenshot");
            waitUntil(() -> b.messages(g.id).stream().anyMatch(m -> m.hasPhoto() && b.messageThumb(m) != null)
                    && c.messages(g.id).stream().anyMatch(m -> m.hasPhoto() && c.messageThumb(m) != null), "group photo shown on both");
            waitUntil(() -> a.messages(g.id).stream().filter(m -> m.hasPhoto()).noneMatch(m -> m.pending), "both confirmed the photo");
            var got = b.messages(g.id).stream().filter(m -> m.hasPhoto()).findFirst().orElseThrow();
            require(java.util.Arrays.equals(b.galleryJpeg(b.gallery().stream().filter(x -> !x.taken).findFirst().orElseThrow()), big), "photo arrives unchanged");
            require(de.testo.packmixer.phone.net.Relay.Memory.files() == 2, "uploaded once (in two parts), not once per member: " + de.testo.packmixer.phone.net.Relay.Memory.files());
            System.out.println("OK group photo " + big.length + " bytes, uploaded once in 2 parts, unchanged");
            c.leaveGroup(g.id);
            waitUntil(() -> a.group(g.id).members.size() == 2 && b.group(g.id).members.size() == 2, "leave");
            require(!c.canSend(g.id), "who left cannot send");
            a.sendMessage(g.id, "Nur noch wir");
            waitUntil(() -> has(b, g.id, "Nur noch wir"), "after leave");
            for (int i = 0; i < 40; i++) { Runnable t = main.poll(); if (t != null) t.run(); else Thread.sleep(5); }
            require(!has(c, g.id, "Nur noch wir"), "who left gets nothing");
            require(c.messages(g.id).size() > 0, "the old chat stays for who left");
            System.out.println("GROUP PASS create, 3 phones, both ways, photos, rename, leave");
        } finally {
            a.stop();
            b.stop();
            c.stop();
        }
    }
}
