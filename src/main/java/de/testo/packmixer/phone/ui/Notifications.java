package de.testo.packmixer.phone.ui;

import de.testo.packmixer.phone.FaceTimeService;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/**
 * iOS-style banners at the top of the game screen while the phone is put away: a light pill with the player's face,
 * name and text. An incoming call stays until it is answered or ends, with the red and green buttons and the key to
 * answer it.
 */
public final class Notifications {
    private static final long SHOW_MS = 4500, ANIM_MS = 260;

    private record Banner(UUID id, String title, String text, boolean message, long at) {}

    private final Deque<Banner> queue = new ArrayDeque<>();
    private Banner current;
    private final FaceTimeService svc;
    private final java.util.function.Supplier<String> keyName;
    private long callShownAt;

    /** @param keyName name of the key bound to "open phone", e.g. "H" */
    public Notifications(FaceTimeService svc, java.util.function.Supplier<String> keyName) {
        this.svc = svc;
        this.keyName = keyName;
    }

    public void message(UUID from, String name, String text) { post(new Banner(from, name, text, true, 0)); }

    public void message(String from, String text) { post(new Banner(null, from, text, true, 0)); }

    public void info(String title, String text) { post(new Banner(null, title, text, false, 0)); }

    private void post(Banner b) {
        if (queue.size() > 5) queue.pollFirst();
        queue.add(b);
    }

    /** A banner is on the screen or about to come. */
    public boolean showing(long now) {
        return !queue.isEmpty() || current != null && now - current.at <= SHOW_MS;
    }

    public void clear() { queue.clear(); current = null; }

    public void render(Gfx g, int screenW, long now) {
        // an incoming call stays on screen until it's answered or ends
        if (svc.callState() == FaceTimeService.CallState.INCOMING && svc.callPeer() != null) {
            if (callShownAt == 0) callShownAt = now;
            float t = Math.min(1f, (now - callShownAt) / (float) ANIM_MS);
            FaceTimeService.User p = svc.callPeer();
            FaceTimeService.Group gr = svc.callGroup();
            drawCall(g, screenW, t, p.uuid, p.username, gr != null ? gr.name : p.username, now);
            return;
        }
        callShownAt = 0;
        if (current == null || now - current.at > SHOW_MS) {
            Banner next = queue.pollFirst();
            current = next == null ? null : new Banner(next.id, next.title, next.text, next.message, now);
        }
        if (current == null) return;
        long age = now - current.at;
        float t = age < ANIM_MS ? age / (float) ANIM_MS : age > SHOW_MS - ANIM_MS ? (SHOW_MS - age) / (float) ANIM_MS : 1f;
        drawBanner(g, screenW, t, current, now);
    }

    private static int y(float t, int h) {
        float ease = 1 - (1 - t) * (1 - t);
        return Math.round(-h - 4 + (h + 10) * ease);
    }

    private void drawBanner(Gfx g, int screenW, float t, Banner b, long now) {
        int w = Math.min(230, screenW - 20), h = 34;
        int x = (screenW - w) / 2, y = y(t, h);
        float a = Math.min(1f, t * 1.5f);
        Draw.roundRect(g, x - 1, y - 1, w + 2, h + 2, 13, Draw.alpha(0x55000000, a));
        Draw.roundRect(g, x, y, w, h, 12, Draw.alpha(0xF2221C30, a));
        if (b.message) g.head(b.id, b.title, x + 17, y + h / 2, 10);
        else {
            Draw.roundRect(g, x + 7, y + 7, 20, 20, 6, Draw.alpha(Draw.GREEN, a));
            Draw.iconBubble(g, x + 17, y + 17, 11, 0xFFFFFFFF);
        }
        String when = "jetzt";
        int ww = g.textWidth(when);
        g.text(Draw.ellipsize(g, b.title, w - 50 - ww), x + 33, y + 7, Draw.alpha(0xFFF4F1FF, a), 1f);
        g.text(when, x + w - 8 - ww, y + 7, Draw.alpha(0xFF8E8E93, a), 1f);
        g.text(Draw.ellipsize(g, b.text, w - 42), x + 33, y + 19, Draw.alpha(0xFFB9B2CC, a), 1f);
    }

    private void drawCall(Gfx g, int screenW, float t, UUID id, String name, String title, long now) {
        int w = Math.min(250, screenW - 20), h = 36;
        int x = (screenW - w) / 2, y = y(t, h);
        Draw.roundRect(g, x - 1, y - 1, w + 2, h + 2, 18, 0x55000000);
        Draw.roundRect(g, x, y, w, h, 17, 0xF2221C30);
        g.head(id, name, x + 19, y + h / 2, 11);
        g.text(Draw.ellipsize(g, title, w - 120), x + 36, y + 7, 0xFFF4F1FF, 1f);
        String sub = (svc.callGroup() != null ? name + " · " : "") + "[" + keyName.get() + (svc.settings.autoVideo ? "] mit Spielbild" : "] nur Audio");
        g.text(Draw.ellipsize(g, sub, w - 110), x + 36, y + 20, 0xFF8E8E93, 1f);
        // decline and accept, the green one pulsing while it rings
        int r = 11, cy = y + h / 2;
        int gx = x + w - 8 - r, rx = gx - 2 * r - 8;
        Draw.circle(g, rx, cy, r, Draw.RED);
        Draw.iconHandset(g, rx, cy + 1, r, 0xFFFFFFFF);
        float pulse = (now % 1000) / 1000f;
        Draw.circle(g, gx, cy, r + Math.round(pulse * 4), Draw.alpha(0x6630D158, 1 - pulse));
        Draw.circle(g, gx, cy, r, Draw.GREEN);
        Draw.iconHandset(g, gx, cy - 1, r, 0xFFFFFFFF);
    }
}
