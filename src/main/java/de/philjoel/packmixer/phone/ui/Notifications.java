package de.philjoel.packmixer.phone.ui;

import de.philjoel.packmixer.phone.FaceTimeService;

import java.util.ArrayDeque;
import java.util.Deque;

/** iOS-style banners at the top of the game screen while the phone is put away. */
public final class Notifications {
    private static final long SHOW_MS = 4500, ANIM_MS = 250;

    private record Banner(String title, String text, int color, long at) {}

    private final Deque<Banner> queue = new ArrayDeque<>();
    private Banner current;
    private final FaceTimeService svc;
    private final java.util.function.Supplier<String> keyName;

    /** @param keyName name of the key bound to "open phone", e.g. "H" */
    public Notifications(FaceTimeService svc, java.util.function.Supplier<String> keyName) {
        this.svc = svc;
        this.keyName = keyName;
    }

    public void message(String from, String text) { post(new Banner(from, text, Draw.GREEN, 0)); }

    public void info(String title, String text) { post(new Banner(title, text, 0xFF8E8E93, 0)); }

    private void post(Banner b) {
        if (queue.size() > 5) queue.pollFirst();
        queue.add(b);
    }

    public void clear() { queue.clear(); current = null; }

    public void render(Gfx g, int screenW, long now) {
        // An incoming call stays on screen until it's answered or ends.
        if (svc.callState() == FaceTimeService.CallState.INCOMING && svc.callPeer() != null) {
            draw(g, screenW, 1f, "FaceTime", svc.callPeer().username + " ruft an – [" + keyName.get() + "] Handy öffnen", Draw.GREEN, true, now);
            return;
        }
        if (current == null || now - current.at > SHOW_MS) {
            Banner next = queue.pollFirst();
            current = next == null ? null : new Banner(next.title, next.text, next.color, now);
        }
        if (current == null) return;
        long age = now - current.at;
        float t = age < ANIM_MS ? age / (float) ANIM_MS : age > SHOW_MS - ANIM_MS ? (SHOW_MS - age) / (float) ANIM_MS : 1f;
        draw(g, screenW, t, current.title, current.text, current.color, false, now);
    }

    private void draw(Gfx g, int screenW, float t, String title, String text, int color, boolean call, long now) {
        int w = Math.min(220, screenW - 20), h = 30;
        int x = (screenW - w) / 2;
        float ease = 1 - (1 - t) * (1 - t);
        int y = Math.round(-h + (h + 6) * ease);
        Draw.roundRect(g, x, y, w, h, 10, Draw.alpha(0xF01C1C1E, ease));
        int ic = call && (now / 500) % 2 == 0 ? Draw.lerp(color, 0xFFFFFFFF, 0.25f) : color;
        Draw.roundRect(g, x + 6, y + 6, 18, 18, 5, Draw.alpha(ic, ease));
        if (call) Draw.iconCamera(g, x + 15, y + 15, 12, 0xFFFFFFFF); else Draw.iconBubble(g, x + 15, y + 15, 11, 0xFFFFFFFF);
        g.text(Draw.ellipsize(g, title, w - 40), x + 30, y + 5, Draw.alpha(0xFFFFFFFF, ease), 1f);
        g.text(Draw.ellipsize(g, text, w - 40), x + 30, y + 17, Draw.alpha(0xFFC7C7CC, ease), 1f);
    }
}
