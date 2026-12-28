package de.testo.packmixer.phone.ui;

/** Single-line input used inside the phone (username, password, messages, server address). */
public final class TextField {
    public final StringBuilder value = new StringBuilder();
    public int cursor;
    public final String placeholder;
    public final boolean masked;
    public final int maxLength;
    public Runnable onSubmit;
    private int scrollX;

    public TextField(String placeholder, boolean masked, int maxLength) {
        this.placeholder = placeholder;
        this.masked = masked;
        this.maxLength = maxLength;
    }

    public String text() { return value.toString(); }

    public void set(String s) {
        value.setLength(0);
        value.append(s == null ? "" : s);
        cursor = value.length();
    }

    public void clear() { set(""); }

    public void insert(String s) {
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 32 && c != 127 && c != '§') clean.append(c);
        }
        int room = maxLength - value.length();
        if (room <= 0) return;
        String add = clean.length() > room ? clean.substring(0, room) : clean.toString();
        value.insert(cursor, add);
        cursor += add.length();
    }

    public void backspace() { if (cursor > 0) { value.deleteCharAt(cursor - 1); cursor--; } }
    public void delete() { if (cursor < value.length()) value.deleteCharAt(cursor); }
    public void left() { cursor = Math.max(0, cursor - 1); }
    public void right() { cursor = Math.min(value.length(), cursor + 1); }
    public void home() { cursor = 0; }
    public void end() { cursor = value.length(); }

    private String shown() { return masked ? "•".repeat(value.length()) : value.toString(); }

    void render(Gfx g, int x, int y, int w, int h, boolean focused, boolean hover, long now) {
        Draw.roundRect(g, x, y, w, h, Math.min(8, h / 2), focused ? Draw.FIELD_HOVER : (hover ? Draw.FIELD_HOVER : Draw.FIELD));
        g.fill(x + 4, y + h - 1, x + w - 4, y + h, focused ? Draw.BLUE : Draw.SEPARATOR);
        int pad = 6;
        int ty = y + (h - g.fontHeight()) / 2 + 1;
        int inner = w - pad * 2;
        String s = shown();
        if (s.isEmpty()) {
            g.text(Draw.ellipsize(g, placeholder, inner), x + pad, ty, focused ? Draw.DISABLED : Draw.TEXT2, 1f);
            if (!focused) return;
        }
        int cursorPx = g.textWidth(s.substring(0, Math.min(cursor, s.length())));
        if (cursorPx - scrollX > inner) scrollX = cursorPx - inner;
        if (cursorPx - scrollX < 0) scrollX = cursorPx;
        if (g.textWidth(s) - scrollX < inner) scrollX = Math.max(0, g.textWidth(s) - inner);
        g.pushClip(x + pad, y, x + w - pad, y + h);
        g.text(s, x + pad - scrollX, ty, Draw.TEXT, 1f);
        if (focused && (now / 500) % 2 == 0) {
            int cx = x + pad - scrollX + cursorPx;
            g.fill(cx, ty - 1, cx + 1, ty + g.fontHeight(), Draw.BLUE);
        }
        g.popClip();
    }
}
