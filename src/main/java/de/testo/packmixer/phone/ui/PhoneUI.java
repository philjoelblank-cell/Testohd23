package de.testo.packmixer.phone.ui;

import de.testo.packmixer.phone.FaceTimeService;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The phone: frame, screen, navigation, mouse and keyboard input. Immediate-mode: every frame
 * the current app draws itself and registers clickable areas; input is matched against them.
 */
public final class PhoneUI {
    public enum Key { UP, DOWN, LEFT, RIGHT, ENTER, BACK, BACKSPACE, DELETE, HOME, END, TAB }

    public static final int BEZEL = 5;
    public static final int STATUS_H = 16;
    public static final int HOMEBAR_H = 12;

    final FaceTimeService svc;

    /** Takes a photo with the game camera; provided by the Minecraft adapter. */
    public interface CameraHost {
        void capture(boolean selfie, java.util.function.Consumer<byte[]> onJpeg, java.util.function.Consumer<String> onError);
    }

    CameraHost camera;

    public void setCamera(CameraHost camera) { this.camera = camera; }
    private final Deque<Apps.App> stack = new ArrayDeque<>();
    private boolean rootLoggedIn;
    private boolean rootReady;
    private boolean callShown;

    // input state
    private List<Hit> hits = new ArrayList<>();
    private List<ScrollArea> areas = new ArrayList<>();
    int focus = -1;
    boolean keyboardMode;
    TextField activeField;
    private int lastMx = Integer.MIN_VALUE, lastMy;

    /** The black glass around the screen. */
    static final int GLASS = 0xFF09080D;
    /** Largest phone corner radius whose screen corners (BEZEL inside) still lie within the rounding. */
    static final int MAX_CORNER = (int) (BEZEL / (1 - Math.sqrt(.5))) - 1; // 16, with a pixel to spare for the soft edge

    public PhoneUI(FaceTimeService svc) { this.svc = svc; }

    // ================================================================== navigation
    public void open(Apps.App app) {
        stack.push(app);
        resetFocus();
        activeField = app.initialField();
    }

    public SnapApp openSnap(){
        ensureRoot();home();var app=new SnapApp(this);open(app);return app;
    }
    public void exitSnap(){
        stack.removeIf(a->{if(a instanceof SnapApp snap){snap.close();return true;}return false;});
        resetFocus();
    }
    public boolean walkCamera(){
        if(!(stack.peek() instanceof SnapApp app))return false;
        app.walk();
        return walking()!=null;
    }
    public SnapApp walking(){return stack.peek() instanceof SnapApp app&&svc.snap!=null&&svc.snap.free?app:null;}
    public boolean snapVisible(){return stack.peek() instanceof SnapApp;}
    public void snapDrag(int x,int y){
        if(stack.peek() instanceof SnapApp app)app.mark(x-BEZEL,y-BEZEL,true);
    }
    public void back() {
        if(stack.peek() instanceof SnapApp snap)snap.close();
        if (stack.size() > 1) stack.pop();
        resetFocus();
    }

    public void home() {
        exitSnap();
        while (stack.size() > 1) stack.pop();
        resetFocus();
    }

    boolean canGoBack() { return stack.size() > 1; }

    private void resetFocus() {
        focus = -1;
        activeField = null;
    }

    private void ensureRoot() {
        boolean loggedIn = true; // no account: the phone belongs to your Minecraft account
        if (!rootReady || loggedIn != rootLoggedIn) {
            stack.clear();
            stack.push(new Apps.Home(this));
            rootLoggedIn = loggedIn;
            rootReady = true;
            callShown = false;
            resetFocus();
        }
        boolean inCall = svc.callState() != FaceTimeService.CallState.IDLE || svc.recentCallEnd() != null;
        if (inCall && !callShown && loggedIn) {
            exitSnap();
            open(new Apps.Call(this));
            callShown = true;
        }
        if (!inCall && callShown) {
            stack.removeIf(a -> a instanceof Apps.Call);
            if (stack.isEmpty()) stack.push(new Apps.Home(this));
            callShown = false;
            resetFocus();
        }
    }

    /** Opens the call screen right away (e.g. when the phone is pulled out for an incoming call). */
    public void showCallIfAny() { ensureRoot(); }

    // ================================================================== rendering
    /**
     * Draws the whole phone at (0,0) with the given outer size. mx/my is the mouse in the same
     * coordinates (outside = not hovering).
     */
    public void render(Gfx g, int phoneW, int phoneH, int mx, int my, long now) {
        ensureRoot();
        if (mx != lastMx || my != lastMy) {
            if (lastMx != Integer.MIN_VALUE) keyboardMode = false;
            lastMx = mx;
            lastMy = my;
        }
        int sw = phoneW - BEZEL * 2, sh = phoneH - BEZEL * 2;
        // the screen's square corners must stay inside the round phone, else they show as dark edges outside it
        int outerR = Math.min(MAX_CORNER, Math.max(12, phoneW / 7)), innerR = outerR - BEZEL + 1;

        // frame: a smooth titanium rim with a violet shimmer and black glass; nothing sticks out at the sides
        g.roundGradient(-1, -1, phoneW + 2, phoneH + 2, outerR + 1, 0xFF77708A, 0xFF2B2735);
        Draw.roundRect(g, 0, 0, phoneW, phoneH, outerR, GLASS);

        Ui ui = new Ui(this, g, mx - BEZEL, my - BEZEL, sw, sh, now);
        g.pushClip(BEZEL, BEZEL, BEZEL + sw, BEZEL + sh);
        ui.translateX = BEZEL;
        ui.translateY = BEZEL;
        Apps.App app = stack.peek();
        ui.dark = app != null && app.dark();
        ui.fill(0, 0, sw, sh, ui.dark ? 0xFF000000 : Draw.BG);
        if (app != null) app.render(ui, sw, sh);
        statusBar(ui, sw);
        homeBar(ui, sw, sh);
        g.popClip();
        Draw.cornerMask(new Offset(g, BEZEL, BEZEL), 0, 0, sw, sh, innerR, GLASS);
        // dynamic island with its camera
        int iw = Math.max(30, sw / 3);
        Draw.roundRect(g, BEZEL + (sw - iw) / 2, BEZEL + 3, iw, 10, 5, 0xFF000000);
        Draw.circle(g, BEZEL + (sw + iw) / 2 - 6, BEZEL + 8, 2, 0xFF1A1826);

        hits = ui.hits;
        areas = ui.areas;
        if (focus >= hits.size()) focus = hits.isEmpty() ? -1 : hits.size() - 1;
    }

    private void statusBar(Ui ui, int sw) {
        int color = ui.dark || stack.peek() instanceof Apps.Home ? 0xFFFFFFFF : Draw.TEXT;
        String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        ui.text(time, 12, 5, color);
        // connection indicator: four bars, battery
        int x = sw - 12;
        Draw.roundRect(ui.offset(), x - 14, 5, 13, 7, 2, Draw.alpha(color, 0.45f));
        ui.fill(x - 13, 6, x - 4, 11, color);
        ui.fill(x - 1, 7, x, 10, Draw.alpha(color, 0.45f));
        boolean connected = svc.ready();
        for (int i = 0; i < 4; i++) {
            int bh = 2 + i * 2;
            ui.fill(x - 34 + i * 4, 12 - bh, x - 32 + i * 4, 12, connected || i == 0 ? color : Draw.alpha(color, 0.3f));
        }
        if (svc.callState() == FaceTimeService.CallState.ACTIVE && !(stack.peek() instanceof Apps.Call)) {
            int pw = ui.g.textWidth(time) + 8;
            Draw.roundRect(ui.offset(), 8, 3, pw, 11, 5, Draw.GREEN);
            ui.text(time, 12, 5, 0xFFFFFFFF);
            ui.button(8, 3, pw, 11, () -> open(new Apps.Call(this)));
        }
    }

    private void homeBar(Ui ui, int sw, int sh) {
        int bw = sw / 3;
        int y = sh - 7;
        boolean hover = ui.button(0, sh - HOMEBAR_H, sw, HOMEBAR_H, this::home) && canGoBack();
        int c = 0xFFFFFFFF;
        Draw.roundRect(ui.offset(), (sw - bw) / 2, y, bw, 3, 1, Draw.alpha(c, hover ? 0.9f : 0.55f));
    }

    // ================================================================== input
    /** Left click in phone coordinates. Returns true if it hit the phone. */
    public boolean click(int mx, int my, int phoneW, int phoneH) {
        boolean inside = mx >= 0 && my >= 0 && mx < phoneW && my < phoneH;
        int x = mx - BEZEL, y = my - BEZEL;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x1 && x < h.x2 && y >= h.y1 && y < h.y2) {
                activate(i);
                return true;
            }
        }
        activeField = null;
        return inside;
    }

    public void scroll(int mx, int my, double amount) {
        if(stack.peek() instanceof SnapApp app&&app.zoom(amount))return;
        int x = mx - BEZEL, y = my - BEZEL;
        for (ScrollArea a : areas) {
            if (x >= a.x && x < a.x + a.w && y >= a.y && y < a.y + a.h) {
                a.scrollBy((int) Math.round(-amount * 18));
                return;
            }
        }
    }

    private void activate(int index) {
        focus = index;
        Hit h = hits.get(index);
        if (h.field != null) { activeField = h.field; activeField.end(); return; }
        activeField = null;
        if (h.action != null) h.action.run();
    }

    /** Returns true if the phone should close. */
    public boolean key(Key k, boolean ctrl) {
        TextField f = activeField;
        if (f != null) {
            switch (k) {
                case BACKSPACE -> { f.backspace(); return false; }
                case DELETE -> { f.delete(); return false; }
                case LEFT -> { f.left(); return false; }
                case RIGHT -> { f.right(); return false; }
                case HOME -> { f.home(); return false; }
                case END -> { f.end(); return false; }
                case ENTER -> { if (f.onSubmit != null) f.onSubmit.run(); return false; }
                default -> {}
            }
        }
        switch (k) {
            case BACK -> { return true; }
            case UP -> moveFocus(-1);
            case DOWN, TAB -> moveFocus(1);
            case LEFT, BACKSPACE -> { if (canGoBack() && !(stack.peek() instanceof Apps.Call)) back(); }
            case RIGHT, ENTER -> {
                if (focus >= 0 && focus < hits.size()) activate(focus);
                else moveFocus(1);
            }
            default -> {}
        }
        return false;
    }

    public void typed(String s) {
        if (activeField != null) activeField.insert(s);
    }

    public void paste(String s) {
        if (activeField != null && s != null) activeField.insert(s.replace('\n', ' '));
    }

    private void moveFocus(int dir) {
        keyboardMode = true;
        if (hits.isEmpty()) { focus = -1; return; }
        int next = focus < 0 ? (dir > 0 ? 0 : hits.size() - 1) : focus + dir;
        if (next < 0 || next >= hits.size()) {
            // at the edge of a list: scroll it instead
            ScrollArea a = focus >= 0 ? hits.get(focus).area : null;
            if (a != null && a.scrollBy(dir * 30)) return;
            next = Math.floorMod(next, hits.size());
        }
        focus = next;
        Hit h = hits.get(focus);
        activeField = h.field;
    }

    /** Mouse left the phone (back to gameplay): stop typing, hide keyboard focus. */
    public void blur() {
        exitSnap();
        activeField = null;
        keyboardMode = false;
        focus = -1;
    }

    /** True while the user is typing into a field (Minecraft must not react to keys then). */
    public boolean isTyping() { return activeField != null; }

    // ================================================================== frame context
    record Hit(int x1, int y1, int x2, int y2, Runnable action, TextField field, ScrollArea area) {}

    /** Vertical scroll state of one list. */
    static final class ScrollArea {
        int offset, max, x, y, w, h;
        boolean stickToBottom;
        private boolean atBottom = true;
        boolean scrollBy(int d) {
            int old = offset;
            offset = Math.max(0, Math.min(max, offset + d));
            atBottom = offset >= max;
            return offset != old;
        }
    }

    /** Gfx shifted by a fixed offset. */
    static final class Offset implements Gfx {
        final Gfx g; final int dx, dy;
        Offset(Gfx g, int dx, int dy) { this.g = g; this.dx = dx; this.dy = dy; }
        public void fill(int x1, int y1, int x2, int y2, int c) { g.fill(x1 + dx, y1 + dy, x2 + dx, y2 + dy, c); }
        public void text(String s, float x, float y, int c, float scale) { g.text(s, x + dx, y + dy, c, scale); }
        public int textWidth(String s) { return g.textWidth(s); }
        public int fontHeight() { return g.fontHeight(); }
        public void pushClip(int x1, int y1, int x2, int y2) { g.pushClip(x1 + dx, y1 + dy, x2 + dx, y2 + dy); }
        public void popClip() { g.popClip(); }
        public void image(Photo p, int x, int y, int w, int h) { g.image(p, x + dx, y + dy, w, h); }
        public void head(java.util.UUID id, String name, int cx, int cy, int r) { g.head(id, name, cx + dx, cy + dy, r); }
        public void roundRect(int x, int y, int w, int h, int r, int c) { g.roundRect(x + dx, y + dy, w, h, r, c); }
        public void cornerMask(int x, int y, int w, int h, int r, int c) { g.cornerMask(x + dx, y + dy, w, h, r, c); }
        public void glow(int cx, int cy, int r, int c) { g.glow(cx + dx, cy + dy, r, c); }
        public void roundGradient(int x, int y, int w, int h, int r, int top, int bottom) { g.roundGradient(x + dx, y + dy, w, h, r, top, bottom); }
    }

    /** Per-frame drawing + hit registration in screen coordinates (0,0 = top-left of the display). */
    static final class Ui {
        final PhoneUI phone;
        final Gfx g;
        final int mx, my, w, h;
        final long now;
        int translateX, translateY;
        boolean dark;
        final List<Hit> hits = new ArrayList<>();
        final List<ScrollArea> areas = new ArrayList<>();
        private final Deque<int[]> clips = new ArrayDeque<>();
        private ScrollArea currentArea;
        private Offset offset;

        Ui(PhoneUI phone, Gfx g, int mx, int my, int w, int h, long now) {
            this.phone = phone; this.g = g; this.mx = mx; this.my = my; this.w = w; this.h = h; this.now = now;
            clips.push(new int[]{0, 0, w, h});
        }

        Gfx offset() {
            if (offset == null) offset = new Offset(g, translateX, translateY);
            return offset;
        }

        FaceTimeService svc() { return phone.svc; }

        void fill(int x1, int y1, int x2, int y2, int c) { offset().fill(x1, y1, x2, y2, c); }
        void text(String s, int x, int y, int c) { offset().text(s, x, y, c, 1f); }
        void text(String s, float x, float y, int c, float scale) { offset().text(s, x, y, c, scale); }
        int width(String s) { return g.textWidth(s); }
        int fh() { return g.fontHeight(); }

        void clip(int x1, int y1, int x2, int y2) {
            int[] p = clips.peek();
            int[] c = {Math.max(p[0], x1), Math.max(p[1], y1), Math.min(p[2], x2), Math.min(p[3], y2)};
            clips.push(c);
            offset().pushClip(c[0], c[1], Math.max(c[0], c[2]), Math.max(c[1], c[3]));
        }

        void unclip() {
            clips.pop();
            offset().popClip();
        }

        private int[] clipped(int x, int y, int w, int h) {
            int[] c = clips.peek();
            int x1 = Math.max(c[0], x), y1 = Math.max(c[1], y), x2 = Math.min(c[2], x + w), y2 = Math.min(c[3], y + h);
            return x2 > x1 && y2 > y1 ? new int[]{x1, y1, x2, y2} : null;
        }

        boolean mouseIn(int x, int y, int w, int h) {
            int[] r = clipped(x, y, w, h);
            return r != null && mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3];
        }

        /** Registers a clickable area; returns true if it should look highlighted. */
        boolean button(int x, int y, int w, int h, Runnable action) {
            int[] r = clipped(x, y, w, h);
            if (r == null) return false;
            int index = hits.size();
            hits.add(new Hit(r[0], r[1], r[2], r[3], action, null, currentArea));
            boolean focused = phone.keyboardMode && phone.focus == index;
            return focused || (!phone.keyboardMode && mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3]);
        }

        void field(TextField f, int x, int y, int w, int h) {
            int[] r = clipped(x, y, w, h);
            boolean hover = false;
            if (r != null) {
                hits.add(new Hit(r[0], r[1], r[2], r[3], null, f, currentArea));
                hover = mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3];
            }
            f.render(offset(), x, y, w, h, phone.activeField == f, hover, now);
        }

        /** Starts a scrollable region; returns the y where content starts (already scrolled). */
        int beginScroll(ScrollArea a, int x, int y, int w, int h) {
            a.x = x; a.y = y; a.w = w; a.h = h;
            a.offset = Math.max(0, Math.min(a.max, a.offset));
            areas.add(a);
            currentArea = a;
            clip(x, y, x + w, y + h);
            return y - a.offset;
        }

        void endScroll(ScrollArea a, int contentHeight) {
            boolean wasBottom = a.offset >= a.max;
            a.max = Math.max(0, contentHeight - a.h);
            if (a.stickToBottom && (wasBottom || a.atBottom)) a.offset = a.max;
            a.offset = Math.max(0, Math.min(a.max, a.offset));
            unclip();
            currentArea = null;
            if (a.max > 0) { // scroll indicator
                int barH = Math.max(12, a.h * a.h / Math.max(1, contentHeight));
                int barY = a.y + (a.h - barH) * a.offset / Math.max(1, a.max);
                Draw.roundRect(offset(), a.x + a.w - 3, barY, 2, barH, 1, dark ? 0x66FFFFFF : 0x44000000);
            }
        }

        // ---------------------------------------------------------------- common widgets
        /** Large iOS-style title with optional back button and right-side icon button. */
        int header(String title, boolean back, String rightLabel, Runnable right) {
            int y = STATUS_H + 2;
            int tc = dark ? 0xFFFFFFFF : Draw.TEXT;
            if (back) {
                String label = "Zurück";
                int bw = width(label) + 14;
                boolean hov = button(2, y, bw, 14, phone::back);
                Draw.iconChevronLeft(offset(), 6, y + 7, 7, hov ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE);
                text(label, 14, y + 3, hov ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE);
            }
            if (right != null) {
                int rw = Math.max(16, width(rightLabel) + 8);
                boolean hov = button(w - rw - 4, y, rw, 14, right);
                if ("+".equals(rightLabel)) Draw.iconPlus(offset(), w - rw / 2 - 4, y + 7, 9, hov ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE);
                else text(rightLabel, w - rw, y + 3, hov ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE);
            }
            y += back || right != null ? 16 : 2;
            float scale = Math.max(1f, Math.min(1.6f, (w - 20) / (float) Math.max(1, width(title))));
            text(title, 10, y + (1.6f - scale) * fh() / 2f, tc, scale);
            return y + Math.round(fh() * 1.6f) + 6;
        }

        /** Filled pill button; returns the bottom y. */
        int pillButton(String label, int x, int y, int bw, int color, boolean enabled, Runnable action) {
            int bh = 20;
            boolean hov = enabled && button(x, y, bw, bh, action);
            int c = enabled ? (hov ? Draw.lerp(color, 0xFF000000, 0.15f) : color) : Draw.alpha(color, 0.35f);
            Draw.roundRect(offset(), x, y, bw, bh, 10, c);
            Draw.textCentered(offset(), label, x + bw / 2, y + 6, 0xFFFFFFFF, 1f);
            return y + bh;
        }

        /** Plain blue text button, centered. */
        int linkButton(String label, int cx, int y, Runnable action) {
            int lw = width(label) + 10;
            boolean hov = button(cx - lw / 2, y, lw, 14, action);
            Draw.textCentered(offset(), label, cx, y + 3, hov ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE, 1f);
            return y + 14;
        }

        /** Wrapped paragraph, centered; returns bottom y. */
        int paragraph(String s, int y, int color, int margin) {
            for (String line : Draw.wrap(g, s, w - margin * 2)) {
                Draw.textCentered(offset(), line, w / 2, y, color, 1f);
                y += fh() + 2;
            }
            return y;
        }
    }
}
