package de.testo.packmixer.phone;

import static de.testo.packmixer.phone.PhoneCheck.*;
import de.testo.packmixer.phone.FaceTimeService.CallState;
import de.testo.packmixer.phone.net.Relay;
import java.util.function.BooleanSupplier;

/**
 * 1:1 calls when the relay loses packets (busy, or its free limit for a moment): the call is offered again until the
 * other phone rings, ringing/answer/decline are sent again, a late copy of an ended call does not ring again.
 */
public class CallRelayCheck {
    static void pump(BooleanSupplier ready, String name, long seconds, FaceTimeService... all) throws Exception {
        long end = System.nanoTime() + seconds * 1_000_000_000L, nextTick = 0;
        while (!ready.getAsBoolean()) {
            require(System.nanoTime() < end, name);
            if (System.nanoTime() > nextTick) {
                for (var s : all) s.tick();
                nextTick = System.nanoTime() + 50_000_000L;
            }
            Runnable task = main.poll();
            if (task == null) Thread.sleep(3); else task.run();
        }
        System.out.println("OK " + name);
    }

    static void hold(long ms, FaceTimeService... all) throws Exception {
        long end = System.currentTimeMillis() + ms;
        pump(() -> System.currentTimeMillis() > end, "wait " + ms + " ms", ms / 1000 + 5, all);
    }

    static void call(FaceTimeService a, FaceTimeService b, String name) throws Exception { call(a, b, name, 1500); }

    /** A calls, B lets it ring {@code ringMs}, answers, both talk, A hangs up. */
    static void call(FaceTimeService a, FaceTimeService b, String name, long ringMs) throws Exception {
        a.startCall(b.me().id, PhoneCheck::done);
        pump(() -> b.callState() == CallState.INCOMING || a.callState() == CallState.IDLE, name + ": rings", 30, a, b);
        require(b.callState() == CallState.INCOMING, name + ": B rings (A: " + a.recentCallEnd() + ")");
        hold(ringMs, a, b);
        require(a.callState() == CallState.OUTGOING, name + ": A still calling (" + a.recentCallEnd() + ")");
        b.acceptCall();
        pump(() -> a.callState() == CallState.ACTIVE && b.callState() == CallState.ACTIVE
                || a.callState() == CallState.IDLE || b.callState() == CallState.IDLE, name + ": connects", 40, a, b);
        require(a.callState() == CallState.ACTIVE && b.callState() == CallState.ACTIVE,
                name + ": both in the call (A: " + a.recentCallEnd() + ", B: " + b.recentCallEnd() + ")");
        a.endCall();
        pump(() -> b.callState() == CallState.IDLE, name + ": hang up reaches B", 30, a, b);
        require("Anruf beendet".equals(b.recentCallEnd()), name + ": B sees the end: " + b.recentCallEnd());
    }

    public static void main(String[] args) throws Exception {
        FaceTimeService.loopbackOnly = true;
        Relay.Memory.reset();
        var a = phone("CallerA");
        var b = phone("CalleeB");
        var c = phone("ThirdC");
        try {
            pump(() -> a.user(b.me().id) != null && b.user(a.me().id) != null && a.user(c.me().id) != null
                    && c.user(a.me().id) != null && b.user(c.me().id) != null && c.user(b.me().id) != null, "directory", 10, a, b, c);
            a.addContact("CalleeB", PhoneCheck::done);
            b.addContact("CallerA", PhoneCheck::done);
            hold(500, a, b);

            call(a, b, "clean relay");
            hold(500, a, b);

            // the other phone rings, but its "ringing" is lost: before, the caller gave up after 12 s ("Nicht erreichbar")
            // while the other one still saw the call
            Relay.Memory.PUBLISHED.set(0);
            Relay.Memory.dropAt = 2; // 1 = offer, 2 = ringing
            call(a, b, "ringing lost, answered after 15 s", 15000);
            // the answer is lost: before, the caller rang on and the other phone gave up ("Verbindung nicht möglich")
            Relay.Memory.PUBLISHED.set(0);
            Relay.Memory.dropAt = 3; // 3 = answer
            call(a, b, "answer lost");
            // the offer itself is lost: it is offered again
            Relay.Memory.PUBLISHED.set(0);
            Relay.Memory.dropAt = 1;
            call(a, b, "offer lost");
            Relay.Memory.dropAt = 0;

            // every second packet anywhere is lost
            Relay.Memory.PUBLISHED.set(0);
            Relay.Memory.dropEvery = 2;
            call(a, b, "every 2nd packet lost");
            call(b, a, "every 2nd packet lost, other way");
            Relay.Memory.dropEvery = 3;
            call(a, b, "every 3rd packet lost");

            // declined while packets get lost: the caller learns it, and the call does not ring again
            Relay.Memory.dropEvery = 2;
            a.startCall(b.me().id, PhoneCheck::done);
            pump(() -> b.callState() == CallState.INCOMING, "rings for decline", 30, a, b);
            b.declineCall();
            pump(() -> a.callState() == CallState.IDLE, "decline reaches A", 30, a, b);
            require("Abgelehnt".equals(a.recentCallEnd()), "A sees declined: " + a.recentCallEnd());
            hold(6000, a, b);
            require(b.callState() == CallState.IDLE, "ended call does not ring again");
            Relay.Memory.dropEvery = 0;

            // nobody there: still ends cleanly (no ringing comes back)
            Relay.Memory.down = true;
            a.startCall(b.me().id, PhoneCheck::done);
            pump(() -> a.callState() == CallState.IDLE, "unreachable ends", 40, a, b);
            require("Nicht erreichbar".equals(a.recentCallEnd()), "unreachable: " + a.recentCallEnd());
            Relay.Memory.down = false;
            hold(3000, a, b);
            require(b.callState() == CallState.IDLE, "B did not ring for a call that is over");

            call(a, b, "relay back");

            // group call while every 3rd packet is lost: everyone still gets linked with everyone
            Object[] made = {null};
            a.createGroup("Clan", java.util.List.of(b.me().id, c.me().id), r -> made[0] = r);
            var g = (FaceTimeService.Group) made[0];
            pump(() -> b.group(g.id) != null && c.group(g.id) != null, "group", 10, a, b, c);
            for (var s : java.util.List.of(a, b, c)) for (var u : s.members(s.group(g.id))) u.online = true;
            Relay.Memory.PUBLISHED.set(0);
            Relay.Memory.dropEvery = 3;
            a.startGroupCall(g.id, PhoneCheck::done);
            pump(() -> b.callState() == CallState.INCOMING && c.callState() == CallState.INCOMING, "group rings", 30, a, b, c);
            b.acceptCall();
            c.acceptCall();
            pump(() -> a.callPeople().size() == 2 && b.callPeople().size() == 2 && c.callPeople().size() == 2, "group: everyone with everyone", 45, a, b, c);
            a.endCall();
            b.endCall();
            c.endCall();
            Relay.Memory.dropEvery = 0;
            hold(4000, a, b, c);
            require(a.callState() == CallState.IDLE && b.callState() == CallState.IDLE && c.callState() == CallState.IDLE, "group call over, nothing rings again");
            System.out.println("CALL RELAY PASS calls connect with lost offer/ringing/answer, every 2nd/3rd relay packet lost, decline arrives, no late ringing, group call linked");
        } finally {
            Relay.Memory.dropEvery = 0;
            Relay.Memory.dropAt = 0;
            Relay.Memory.down = false;
            a.stop();
            b.stop();
            c.stop();
        }
    }
}
