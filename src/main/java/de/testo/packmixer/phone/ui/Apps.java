package de.testo.packmixer.phone.ui;

import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.FaceTimeService.CallState;
import de.testo.packmixer.phone.FaceTimeService.Message;
import de.testo.packmixer.phone.FaceTimeService.User;
import de.testo.packmixer.phone.ui.PhoneUI.ScrollArea;
import de.testo.packmixer.phone.ui.PhoneUI.Ui;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** All screens of the phone. */
public final class Apps {
    private Apps() {}

    public static App contacts(PhoneUI p) { return new Contacts(p); }
    public static App messages(PhoneUI p) { return new Messages(p); }
    public static App chat(PhoneUI p, long partnerId) { return new Chat(p, partnerId); }
    public static App camera(PhoneUI p, long partnerId) { return new Camera(p, partnerId); }
    public static App calls(PhoneUI p) { return new Calls(p); }
    public static App settings(PhoneUI p) { return new Settings(p); }
    public static App gallery(PhoneUI p) { return new Gallery(p); }

    public abstract static class App {
        final PhoneUI phone;
        App(PhoneUI phone) { this.phone = phone; }
        abstract void render(Ui ui, int w, int h);
        boolean dark() { return false; }
        /** Field that gets keyboard focus when the screen opens. */
        TextField initialField() { return null; }
        FaceTimeService svc() { return phone.svc; }
    }

    static String timeLabel(long ts) {
        Instant i = Instant.ofEpochMilli(ts);
        LocalDate d = i.atZone(ZoneId.systemDefault()).toLocalDate();
        if (d.equals(LocalDate.now())) return DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(i);
        if (d.equals(LocalDate.now().minusDays(1))) return "Gestern";
        return DateTimeFormatter.ofPattern("dd.MM.yy").withZone(ZoneId.systemDefault()).format(i);
    }

    static void errorLine(Ui ui, String err, int y) {
        if (err != null && !err.isEmpty()) ui.paragraph(err, y, Draw.RED, 10);
    }

    // ================================================================== home
    static final class Home extends App {
        Home(PhoneUI p) { super(p); }

        @Override boolean dark() { return true; }

        @Override void render(Ui ui, int w, int h) {
            Draw.vGradient(ui.offset(), 0, 0, w, h, 0xFF1C3D5A, 0xFF101828);
            // soft "wallpaper" blobs
            Draw.circle(ui.offset(), w / 4, h / 3, w / 3, 0x2230D158);
            Draw.circle(ui.offset(), w * 3 / 4, h * 2 / 3, w / 3, 0x220A84FF);

            String clock = java.time.LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
            Draw.textCentered(ui.offset(), clock, w / 2, PhoneUI.STATUS_H + 14, 0xFFFFFFFF, 3f);
            String date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", java.util.Locale.GERMAN));
            Draw.textCentered(ui.offset(), date, w / 2, PhoneUI.STATUS_H + 46, 0xCCFFFFFF, 1f);
            if (!svc().ready()) {
                String s = svc().status() == FaceTimeService.Status.CONNECTING ? "Verbinde…" : "Offline";
                int pw = ui.width(s) + 12;
                Draw.roundRect(ui.offset(), (w - pw) / 2, PhoneUI.STATUS_H + 60, pw, 13, 6, 0x88FF9F0A);
                Draw.textCentered(ui.offset(), s, w / 2, PhoneUI.STATUS_H + 63, 0xFFFFFFFF, 1f);
            }

            int icon = Math.max(26, Math.min(34, (w - 40) / 3));
            int gap = (w - icon * 2) / 3, step = icon + 22;
            int top = PhoneUI.STATUS_H + 82;
            appIcon(ui, gap, top, icon, "Kontakte", 0xFF8E8E93, 0, () -> phone.open(new Contacts(phone)), 0);
            appIcon(ui, gap * 2 + icon, top, icon, "Nachrichten", Draw.GREEN, 1, () -> phone.open(new Messages(phone)), svc().totalUnread());
            appIcon(ui, gap, top + step, icon, "FaceTime", 0xFF34C759, 2, () -> phone.open(new Calls(phone)), 0);
            appIcon(ui, gap * 2 + icon, top + step, icon, "Kamera", 0xFF3A3A3C, 4, () -> phone.open(new Camera(phone, 0)), 0);
            appIcon(ui, gap, top + step * 2, icon, "Galerie", 0xFFFF9F0A, 5, () -> phone.open(new Gallery(phone)), 0);
            appIcon(ui, gap * 2 + icon, top + step * 2, icon, "Einstellungen", 0xFF636366, 3, () -> phone.open(new Settings(phone)), 0);

            // dock
            int dockH = icon + 14;
            int dy = h - PhoneUI.HOMEBAR_H - dockH - 4;
            Draw.roundRect(ui.offset(), 8, dy, w - 16, dockH, 14, 0x33FFFFFF);
            User me = svc().me();
            if (me != null) {
                int hr = Math.min(12, dockH / 2 - 5);
                ui.offset().head(me.uuid, me.username, 18 + hr, dy + dockH / 2, hr);
                int tx = 18 + hr * 2 + 8;
                ui.text(Draw.ellipsize(ui.offset(),me.username,w-tx-49), tx, dy + dockH / 2 - 9, 0xFFFFFFFF);
                ui.text(me.formattedId(),tx,dy+dockH/2+3,0xCCFFFFFF,.76f);
                int sx=w-30,sy=dy+dockH/2;
                boolean hover=ui.button(sx-18,sy-20,36,40,phone::openSnap);
                Draw.roundRect(ui.offset(),sx-13,sy-18,26,25,8,hover?0xffa4ffe2:0xff62f4cb);
                Draw.iconPhotoCam(ui.offset(),sx,sy-6,17,0xff142332,0xff62f4cb);
                Draw.textCentered(ui.offset(),"Snap",sx,sy+10,0xffffffff,1);
            }
        }

        private void appIcon(Ui ui, int x, int y, int s, String label, int color, int kind, Runnable open, int badge) {
            boolean hov = ui.button(x - 4, y - 4, s + 8, s + 20, open);
            int c = hov ? Draw.lerp(color, 0xFFFFFFFF, 0.18f) : color;
            int lift = hov ? 1 : 0;
            Draw.roundRect(ui.offset(), x, y - lift, s, s, s / 4, c);
            int cx = x + s / 2, cy = y + s / 2 - lift;
            switch (kind) {
                case 0 -> Draw.iconPerson(ui.offset(), cx, cy, s * 2 / 3, 0xFFFFFFFF);
                case 1 -> Draw.iconBubble(ui.offset(), cx, cy, s * 3 / 5, 0xFFFFFFFF);
                case 2 -> Draw.iconCamera(ui.offset(), cx, cy, s * 3 / 5, 0xFFFFFFFF);
                case 4 -> Draw.iconPhotoCam(ui.offset(), cx, cy, s * 3 / 5, 0xFFFFFFFF, c);
                case 5 -> Draw.iconGallery(ui.offset(), cx, cy, s * 3 / 5, 0xFFFFFFFF, c);
                default -> Draw.iconGear(ui.offset(), cx, cy, s * 3 / 5, 0xFFFFFFFF, c);
            }
            Draw.textCentered(ui.offset(), label, cx, y + s + 4, 0xFFFFFFFF, 1f);
            if (badge > 0) {
                String b = badge > 99 ? "99+" : String.valueOf(badge);
                int bw = Math.max(12, ui.width(b) + 6);
                Draw.roundRect(ui.offset(), x + s - bw + 4, y - 4 - lift, bw, 12, 6, Draw.RED);
                Draw.textCentered(ui.offset(), b, x + s - bw / 2 + 4, y - 2 - lift, 0xFFFFFFFF, 1f);
            }
        }
    }

    // ================================================================== contacts
    static void contactRow(Ui ui, User u, int y, int w, String sub, int subColor, Runnable onClick, int rowH) {
        boolean hov = ui.button(0, y, w, rowH, onClick);
        if (hov) ui.fill(0, y, w, y + rowH, Draw.HOVER);
        int r = rowH / 2 - 4;
        ui.offset().head(u.uuid, u.username, 10 + r, y + rowH / 2, r);
        int tx = 16 + r * 2;
        ui.text(Draw.ellipsize(ui.g, u.username, w - tx - 20), tx, y + rowH / 2 - 9, Draw.TEXT);
        if (sub != null) ui.text(Draw.ellipsize(ui.g, sub, w - tx - 20), tx, y + rowH / 2 + 2, subColor);
        if (u.online) Draw.circle(ui.offset(), 10 + r * 2 - 1, y + rowH / 2 + r - 2, 3, Draw.GREEN);
        Draw.iconChevronRight(ui.offset(), w - 12, y + rowH / 2, 6, 0xFFC7C7CC);
        ui.fill(tx, y + rowH - 1, w, y + rowH, Draw.SEPARATOR);
    }

    static final class Contacts extends App {
        final ScrollArea scroll = new ScrollArea();
        Contacts(PhoneUI p) { super(p); }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Kontakte", true, "+", () -> phone.open(new AddContact(phone)));
            List<User> list = svc().contacts();
            if (list.isEmpty()) {
                y = ui.paragraph("Noch keine Kontakte. Füge Freunde über ihren Minecraft-Namen oder ihre Handynummer hinzu.", y + 20, Draw.TEXT2, 14) + 10;
                ui.pillButton("Kontakt hinzufügen", 20, y, w - 40, Draw.BLUE, svc().ready(), () -> phone.open(new AddContact(phone)));
                return;
            }
            int bottom = h - PhoneUI.HOMEBAR_H;
            int cy = ui.beginScroll(scroll, 0, y, w, bottom - y);
            int start = cy, rowH = 30;
            ui.fill(0, cy, w, cy + rowH * list.size(), Draw.CARD);
            for (User u : list) {
                contactRow(ui, u, cy, w, !u.reachable() ? "Wartet auf Antwort" : u.online ? "Online" : "Offline",
                        u.online && u.reachable() ? Draw.GREEN : Draw.TEXT2, () -> phone.open(new Contact(phone, u.id)), rowH);
                cy += rowH;
            }
            ui.endScroll(scroll, cy - start + 8);
        }
    }

    static final class AddContact extends App {
        final TextField query = new TextField("Minecraft-Name oder Nummer", false, 20);
        String error, info;
        boolean busy;

        AddContact(PhoneUI p) {
            super(p);
            query.onSubmit = this::add;
        }

        @Override TextField initialField() { return query; }

        void add() {
            if (busy || query.text().isBlank()) return;
            busy = true;
            error = null;
            svc().addContact(query.text(), e -> {
                busy = false;
                if (e == null) { info = "Hinzugefügt"; phone.back(); } else error = e;
            });
        }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Hinzufügen", true, null, null);
            y = ui.paragraph("Dein Freund braucht auch Testo Styles. Ihr könnt schreiben, sobald er einmal online war.", y, Draw.TEXT2, 10) + 6;
            ui.field(query, 10, y, w - 20, 20);
            y += 28;
            y = ui.pillButton(busy ? "Suche…" : "Hinzufügen", 10, y, w - 20, Draw.BLUE, !busy && svc().ready(), this::add) + 8;
            errorLine(ui, error, y);
            User me = svc().me();
            if (me != null) ui.paragraph("Deine Nummer: " + me.formattedId(), h - PhoneUI.HOMEBAR_H - 16, Draw.TEXT2, 10);
        }
    }

    static final class Contact extends App {
        final long userId;
        boolean confirmRemove;
        String error;

        Contact(PhoneUI p, long userId) { super(p); this.userId = userId; }

        @Override void render(Ui ui, int w, int h) {
            User u = svc().user(userId);
            int y = ui.header("", true, null, null) - 18;
            if (u == null) return;
            int r = Math.min(34, w / 5);
            ui.offset().head(u.uuid, u.username, w / 2, y + r, r);
            y += r * 2 + 8;
            Draw.textCentered(ui.offset(), u.username, w / 2, y, Draw.TEXT, 1.5f);
            y += 16;
            Draw.textCentered(ui.offset(), !u.reachable() ? "Wartet auf Antwort" : u.online ? "Online" : "Offline", w / 2, y,
                    u.online && u.reachable() ? Draw.GREEN : Draw.TEXT2, 1f);
            y += 18;

            int bw = (w - 40) / 2;
            boolean canCall = svc().callsAvailable() && u.reachable() && svc().isContact(userId);
            actionTile(ui, 15, y, bw, "Nachricht", Draw.BLUE, 1, true, () -> phone.open(new Chat(phone, userId)));
            actionTile(ui, 25 + bw, y, bw, "FaceTime", Draw.GREEN, 2, canCall,
                    () -> svc().startCall(userId, e -> error = e));
            y += 46;
            if (!svc().callsAvailable()) y = ui.paragraph("Anrufe benötigen Simple Voice Chat.", y, Draw.TEXT2, 10) + 4;
            else if (!u.reachable()) y = ui.paragraph("Sobald " + u.username + " einmal online war, könnt ihr schreiben und telefonieren.", y, Draw.TEXT2, 10) + 4;

            Draw.roundRect(ui.offset(), 10, y, w - 20, 30, 8, Draw.CARD);
            ui.text("Nummer", 18, y + 5, Draw.TEXT2);
            ui.text(u.formattedId(), 18, y + 17, Draw.TEXT);
            y += 38;

            if (svc().isContact(userId)) {
                String label = confirmRemove ? "Wirklich entfernen?" : "Kontakt entfernen";
                boolean hov = ui.button(10, y, w - 20, 22, () -> {
                    if (!confirmRemove) { confirmRemove = true; return; }
                    svc().removeContact(userId, e -> { if (e == null) phone.back(); else error = e; });
                });
                Draw.roundRect(ui.offset(), 10, y, w - 20, 22, 8, hov ? 0xFFFFECEB : Draw.CARD);
                Draw.textCentered(ui.offset(), label, w / 2, y + 7, Draw.RED, 1f);
                y += 30;
            } else {
                y = ui.pillButton("Zu Kontakten hinzufügen", 10, y, w - 20, Draw.BLUE, svc().ready(),
                        () -> svc().addContactById(userId, e -> error = e)) + 8;
            }
            errorLine(ui, error, y);
        }
    }

    static void actionTile(Ui ui, int x, int y, int bw, String label, int color, int icon, boolean enabled, Runnable action) {
        boolean hov = enabled && ui.button(x, y, bw, 38, action);
        Draw.roundRect(ui.offset(), x, y, bw, 38, 10, hov ? 0xFFE5E5EA : Draw.CARD);
        int c = enabled ? color : 0xFFC7C7CC;
        if (icon == 1) Draw.iconBubble(ui.offset(), x + bw / 2, y + 13, 14, c); else Draw.iconCamera(ui.offset(), x + bw / 2, y + 13, 14, c);
        Draw.textCentered(ui.offset(), label, x + bw / 2, y + 25, c, 1f);
    }

    // ================================================================== messages
    static final class Messages extends App {
        final ScrollArea scroll = new ScrollArea();
        Messages(PhoneUI p) { super(p); }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Nachrichten", true, "+", () -> phone.open(new PickContact(phone)));
            List<User> chats = svc().chats();
            if (chats.isEmpty()) {
                ui.paragraph("Noch keine Nachrichten. Tippe auf + um einen Chat zu starten.", y + 20, Draw.TEXT2, 14);
                return;
            }
            int bottom = h - PhoneUI.HOMEBAR_H;
            int cy = ui.beginScroll(scroll, 0, y, w, bottom - y), start = cy, rowH = 34;
            ui.fill(0, cy, w, cy + rowH * chats.size(), Draw.CARD);
            for (User u : chats) {
                Message last = svc().lastMessage(u.id);
                int unread = svc().unread(u.id);
                boolean hov = ui.button(0, cy, w, rowH, () -> phone.open(new Chat(phone, u.id)));
                if (hov) ui.fill(0, cy, w, cy + rowH, Draw.HOVER);
                if (unread > 0) Draw.circle(ui.offset(), 5, cy + rowH / 2, 3, Draw.BLUE);
                int r = rowH / 2 - 4;
                ui.offset().head(u.uuid, u.username, 12 + r, cy + rowH / 2, r);
                int tx = 18 + r * 2;
                String time = last == null ? "" : timeLabel(last.ts);
                int tw = ui.width(time);
                ui.text(Draw.ellipsize(ui.g, u.username, w - tx - tw - 14), tx, cy + 6, Draw.TEXT);
                Draw.textRight(ui.offset(), time, w - 8, cy + 6, Draw.TEXT2);
                if (last != null) {
                    String pre = svc().me() != null && last.from == svc().me().id ? "Du: " : "";
                    ui.text(Draw.ellipsize(ui.g, pre + (last.text.isEmpty() && last.hasPhoto() ? "Foto" : last.text), w - tx - 10), tx, cy + 19, unread > 0 ? Draw.TEXT : Draw.TEXT2);
                }
                ui.fill(tx, cy + rowH - 1, w, cy + rowH, Draw.SEPARATOR);
                cy += rowH;
            }
            ui.endScroll(scroll, cy - start + 8);
        }
    }

    static final class PickContact extends App {
        final ScrollArea scroll = new ScrollArea();
        PickContact(PhoneUI p) { super(p); }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Neue Nachricht", true, null, null);
            List<User> list = svc().contacts();
            if (list.isEmpty()) { ui.paragraph("Füge zuerst Kontakte hinzu.", y + 20, Draw.TEXT2, 14); return; }
            int cy = ui.beginScroll(scroll, 0, y, w, h - PhoneUI.HOMEBAR_H - y), start = cy;
            ui.fill(0, cy, w, cy + 30 * list.size(), Draw.CARD);
            for (User u : list) {
                contactRow(ui, u, cy, w, null, 0, () -> { phone.back(); phone.open(new Chat(phone, u.id)); }, 30);
                cy += 30;
            }
            ui.endScroll(scroll, cy - start + 8);
        }
    }

    static final class Chat extends App {
        final long partner;
        final ScrollArea scroll = new ScrollArea();
        final TextField input = new TextField("Nachricht", false, 1000);
        String error;
        long errorAt;

        Chat(PhoneUI p, long partner) {
            super(p);
            this.partner = partner;
            scroll.stickToBottom = true;
            scroll.offset = Integer.MAX_VALUE / 2;
            input.onSubmit = this::send;
        }

        @Override TextField initialField() { return input; }

        void showError(String e) { error = e; errorAt = System.currentTimeMillis(); }

        void send() {
            if (input.text().isBlank()) return;
            svc().sendMessage(partner, input.text());
            input.clear();
            scroll.offset = Integer.MAX_VALUE / 2; // jump to the newest message
        }

        @Override void render(Ui ui, int w, int h) {
            User u = svc().user(partner);
            if (u == null) { phone.back(); return; }
            svc().markRead(partner);

            // compact header: back, avatar + name, call button
            int top = PhoneUI.STATUS_H;
            int headH = 34;
            ui.fill(0, 0, w, top + headH, 0xFFF9F9F9);
            ui.fill(0, top + headH - 1, w, top + headH, Draw.SEPARATOR);
            boolean hb = ui.button(2, top + 4, 22, 24, phone::back);
            Draw.iconChevronLeft(ui.offset(), 8, top + 16, 8, hb ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE);
            boolean hn = ui.button(w / 2 - 40, top + 1, 80, headH - 2, () -> phone.open(new Contact(phone, partner)));
            ui.offset().head(u.uuid, u.username, w / 2, top + 11, 8);
            Draw.textCentered(ui.offset(), Draw.ellipsize(ui.g, u.username, w - 70), w / 2, top + 22, hn ? Draw.BLUE : Draw.TEXT, 1f);
            boolean canCall = svc().callsAvailable() && u.online && svc().isContact(partner);
            boolean hc = canCall && ui.button(w - 26, top + 6, 22, 20, () -> svc().startCall(partner, this::showError));
            Draw.iconCamera(ui.offset(), w - 15, top + 16, 14, canCall ? (hc ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE) : 0xFFC7C7CC);

            int y = top + headH;
            if (!svc().isContact(partner)) {
                boolean ha = ui.button(0, y, w, 16, () -> svc().addContactById(partner, this::showError));
                ui.fill(0, y, w, y + 16, ha ? 0xFFE1EDFF : 0xFFEEF4FF);
                Draw.textCentered(ui.offset(), "Nicht in Kontakten – Hinzufügen", w / 2, y + 4, Draw.BLUE, 1f);
                y += 16;
            }

            int inputH = 26;
            int bottom = h - PhoneUI.HOMEBAR_H - inputH;
            int cy = ui.beginScroll(scroll, 0, y, w, bottom - y), start = cy;
            cy += 6;
            long myId = svc().me() == null ? -1 : svc().me().id;
            long lastTs = 0;
            int maxBubble = w * 3 / 4 - 12;
            for (Message m : svc().messages(partner)) {
                if (m.ts - lastTs > 15 * 60_000) {
                    Draw.textCentered(ui.offset(), timeLabel(m.ts), w / 2, cy, Draw.TEXT2, 1f);
                    cy += 12;
                }
                lastTs = m.ts;
                boolean mine = m.from == myId;
                List<String> lines = m.text.isEmpty() ? List.of() : Draw.wrap(ui.g, m.text, maxBubble);
                int tw = 0;
                for (String l : lines) tw = Math.max(tw, ui.width(l));
                int photoW = 0, photoH = 0;
                Photo photo = null;
                if (m.hasPhoto()) {
                    photo = svc().messageThumb(m);
                    photoW = maxBubble;
                    photoH = photo == null ? maxBubble * 9 / 16 : Math.min(maxBubble * 4 / 3, photoW * photo.height / Math.max(1, photo.width));
                    tw = Math.max(tw, photoW - 6);
                }
                int bw = tw + 14;
                int textH = lines.isEmpty() ? 0 : lines.size() * (ui.fh() + 1) + 9;
                int bh = (photoH > 0 ? photoH + 6 : 0) + (textH > 0 ? textH - (photoH > 0 ? 4 : 0) : 0);
                int bx = mine ? w - bw - 8 : 8;
                int color = mine ? (m.failed ? 0xFFFF8A80 : Draw.alpha(Draw.BLUE, m.pending ? 0.55f : 1f)) : Draw.BUBBLE_THEM;
                Draw.roundRect(ui.offset(), bx, cy, bw, bh, 9, color);
                int ly = cy + 5;
                if (photoH > 0) {
                    int px = bx + 3, py = cy + 3, pwid = bw - 6;
                    Photo shown = photo;
                    boolean hp = shown != null && ui.button(px, py, pwid, photoH, () -> { Photo full = svc().photo(m); if (full != null) phone.open(new PhotoView(phone, full)); });
                    if (shown != null) ui.offset().image(shown, px, py, pwid, photoH);
                    else {
                        ui.fill(px, py, px + pwid, py + photoH, 0xFF3A3A3C);
                        Draw.textCentered(ui.offset(), "Lädt…", px + pwid / 2, py + photoH / 2 - 4, 0xFFAEAEB2, 1f);
                    }
                    if (hp) ui.fill(px, py, px + pwid, py + photoH, 0x22FFFFFF);
                    ly = py + photoH + 4;
                }
                for (String l : lines) { ui.text(l, bx + 7, ly, mine ? 0xFFFFFFFF : Draw.TEXT); ly += ui.fh() + 1; }
                cy += bh + 2;
                if (m.failed) {
                    String s = "Nicht zugestellt – tippen zum erneut Senden";
                    boolean hr = ui.button(8, cy, w - 16, 11, () -> svc().retry(m));
                    Draw.textRight(ui.offset(), Draw.ellipsize(ui.g, s, w - 20), w - 8, cy + 1, hr ? Draw.BLUE : Draw.RED);
                    cy += 12;
                } else if (m.pending) {
                    Draw.textRight(ui.offset(), "Wird gesendet…", w - 8, cy + 1, Draw.TEXT2);
                    cy += 12;
                }
                cy += 3;
            }
            ui.endScroll(scroll, cy - start + 4);

            // input bar
            int iy = bottom;
            ui.fill(0, iy, w, iy + inputH + PhoneUI.HOMEBAR_H, 0xFFF9F9F9);
            ui.fill(0, iy, w, iy + 1, Draw.SEPARATOR);
            boolean hasCam = phone.camera != null;
            if (hasCam) {
                boolean hk = ui.button(2, iy + 3, 22, 20, () -> phone.open(new Camera(phone, partner)));
                Draw.iconCamera(ui.offset(), 13, iy + 13, 13, hk ? Draw.alpha(Draw.BLUE, 0.6f) : Draw.BLUE);
            }
            int fx = hasCam ? 26 : 6;
            ui.field(input, fx, iy + 4, w - 28 - fx, 18);
            boolean can = !input.text().isBlank();
            boolean hs = can && ui.button(w - 26, iy + 3, 22, 20, this::send);
            Draw.circle(ui.offset(), w - 15, iy + 13, 9, can ? (hs ? Draw.lerp(Draw.BLUE, 0xFF000000, 0.15f) : Draw.BLUE) : 0xFFC7C7CC);
            Draw.iconArrowUp(ui.offset(), w - 15, iy + 13, 10, 0xFFFFFFFF);
            if (error != null && System.currentTimeMillis() - errorAt < 4000) {
                Draw.roundRect(ui.offset(), 8, bottom - 18, w - 16, 14, 6, 0xEEFF453A);
                Draw.textCentered(ui.offset(), Draw.ellipsize(ui.g, error, w - 24), w / 2, bottom - 15, 0xFFFFFFFF, 1f);
            }
        }
    }

    // ================================================================== camera
    static final class Camera extends App {
        final long partner;
        String error;
        boolean busy;

        Camera(PhoneUI p, long partner) { super(p); this.partner = partner; }

        @Override boolean dark() { return true; }

        void shoot(boolean selfie) {
            if (busy || phone.camera == null) return;
            busy = true;
            error = null;
            phone.camera.capture(selfie, jpeg -> {
                busy = false;
                svc().saveToGallery(jpeg); // like a real phone: every photo is kept
                phone.back();
                phone.open(new PhotoPreview(phone, partner, jpeg, selfie));
            }, e -> { busy = false; error = e.isEmpty() ? null : e; });
        }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Kamera", true, null, null);
            y = ui.paragraph("Mit der Maus umsehen. Linksklick löst aus. Rechtsklick oder Esc bricht ab.", y, 0xFFAEAEB2, 10) + 12;
            int bh = Math.max(50, (h - y - PhoneUI.HOMEBAR_H - 60) / 2);
            tile(ui, 12, y, w - 24, bh, "Foto", "was du gerade siehst", false);
            tile(ui, 12, y + bh + 10, w - 24, bh, "Selfie", "dein Spieler von vorne", true);
            errorLine(ui, error, y + bh * 2 + 18);
        }

        private void tile(Ui ui, int x, int y, int tw, int th, String title, String sub, boolean selfie) {
            boolean hov = !busy && ui.button(x, y, tw, th, () -> shoot(selfie));
            Draw.roundRect(ui.offset(), x, y, tw, th, 14, hov ? 0xFF3A3A3C : 0xFF2C2C2E);
            int cx = x + tw / 2, cy = y + th / 2 - 8;
            Draw.circle(ui.offset(), cx, cy, 13, hov ? 0xFFFFFFFF : 0xFFE5E5EA);
            if (selfie) Draw.iconPerson(ui.offset(), cx, cy, 18, 0xFF2C2C2E); else Draw.iconPhotoCam(ui.offset(), cx, cy, 15, 0xFF2C2C2E, hov ? 0xFFFFFFFF : 0xFFE5E5EA);
            Draw.textCentered(ui.offset(), title, cx, cy + 17, 0xFFFFFFFF, 1f);
            Draw.textCentered(ui.offset(), sub, cx, cy + 28, 0xFF8E8E93, 1f);
        }
    }

    static final class PhotoPreview extends App {
        final long partner;
        final byte[] jpeg;
        final boolean selfie;
        final Photo photo;
        final TextField caption = new TextField("Bildunterschrift (optional)", false, 200);

        PhotoPreview(PhoneUI p, long partner, byte[] jpeg, boolean selfie) {
            super(p);
            this.partner = partner;
            this.jpeg = jpeg;
            this.selfie = selfie;
            this.photo = Photo.decode("preview-" + System.nanoTime(), jpeg);
            caption.onSubmit = this::send;
        }

        @Override boolean dark() { return true; }

        void send() {
            if (partner == 0) { // from the camera app: choose who gets it
                phone.back();
                phone.open(new PickForPhoto(phone, jpeg, caption.text()));
                return;
            }
            svc().sendPhoto(partner, jpeg, caption.text());
            phone.back(); // back to the chat
        }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Vorschau", true, null, null);
            int maxH = h - y - PhoneUI.HOMEBAR_H - 64;
            if (photo != null) {
                int pw = w - 16, ph = pw * photo.height / Math.max(1, photo.width);
                if (ph > maxH) { ph = maxH; pw = ph * photo.width / Math.max(1, photo.height); }
                ui.offset().image(photo, (w - pw) / 2, y, pw, ph);
                y += ph + 8;
            } else {
                y = ui.paragraph("Foto konnte nicht gelesen werden.", y, Draw.RED, 10) + 8;
            }
            ui.field(caption, 8, y, w - 16, 18);
            y += 24;
            int bw = (w - 24) / 2;
            ui.pillButton("Neu", 8, y, bw, 0xFF3A3A3C, true, () -> { phone.back(); phone.open(new Camera(phone, partner)); });
            ui.pillButton(partner == 0 ? "Senden an…" : "Senden", 16 + bw, y, bw, Draw.BLUE, photo != null, this::send);
            y += 26;
            if (partner == 0) ui.paragraph("In der Galerie gespeichert", y, 0xFF8E8E93, 10);
        }
    }

    /** Whom to send a photo to (from the camera or the gallery). */
    static final class PickForPhoto extends App {
        final ScrollArea scroll = new ScrollArea();
        final byte[] jpeg;
        final String caption;

        PickForPhoto(PhoneUI p, byte[] jpeg, String caption) {
            super(p);
            this.jpeg = jpeg;
            this.caption = caption == null ? "" : caption;
        }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Senden an", true, null, null);
            List<User> list = svc().contacts();
            if (list.isEmpty()) { ui.paragraph("Füge zuerst Kontakte hinzu.", y + 20, Draw.TEXT2, 14); return; }
            int cy = ui.beginScroll(scroll, 0, y, w, h - PhoneUI.HOMEBAR_H - y), start = cy;
            ui.fill(0, cy, w, cy + 30 * list.size(), Draw.CARD);
            for (User u : list) {
                contactRow(ui, u, cy, w, null, 0, () -> {
                    svc().sendPhoto(u.id, jpeg, caption);
                    phone.back();
                    phone.open(new Chat(phone, u.id));
                }, 30);
                cy += 30;
            }
            ui.endScroll(scroll, cy - start + 8);
        }
    }

    /** All photos: the ones you took and the ones from your chats. */
    static final class Gallery extends App {
        final ScrollArea scroll = new ScrollArea();
        Gallery(PhoneUI p) { super(p); }

        @Override boolean dark() { return true; }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("Galerie", true, "+", () -> phone.open(new Camera(phone, 0)));
            if (svc().snap!=null) {
                ui.pillButton("Snap · Fotos & Videos",8,y,w-16,0xff286558,true,()->phone.openSnap().go(SnapApp.Page.GALLERY));
                y+=25;
            }
            List<FaceTimeService.GalleryItem> items = svc().gallery();
            if (items.isEmpty()) {
                ui.paragraph("Noch keine Fotos. Mach eins mit der Kamera – oder schick dir eins im Chat.", y + 20, 0xFFAEAEB2, 14);
                return;
            }
            int cols = 3, gap = 2, cell = (w - gap * (cols - 1)) / cols;
            int cy = ui.beginScroll(scroll, 0, y, w, h - PhoneUI.HOMEBAR_H - y), start = cy;
            for (int i = 0; i < items.size(); i++) {
                FaceTimeService.GalleryItem it = items.get(i);
                int x = (i % cols) * (cell + gap), yy = cy + (i / cols) * (cell + gap);
                if (yy + cell <= y || yy >= h - PhoneUI.HOMEBAR_H) continue;
                boolean hov = ui.button(x, yy, cell, cell, () -> phone.open(new GalleryView(phone, it)));
                Photo p = svc().thumb(it.path);
                if (p == null) ui.fill(x, yy, x + cell, yy + cell, 0xFF2C2C2E);
                else {
                    // square crop from the middle
                    int pw = p.width, ph = p.height;
                    if (pw >= ph) {
                        int dw = cell * pw / Math.max(1, ph);
                        ui.offset().pushClip(x, yy, x + cell, yy + cell);
                        ui.offset().image(p, x - (dw - cell) / 2, yy, dw, cell);
                        ui.offset().popClip();
                    } else {
                        int dh = cell * ph / Math.max(1, pw);
                        ui.offset().pushClip(x, yy, x + cell, yy + cell);
                        ui.offset().image(p, x, yy - (dh - cell) / 2, cell, dh);
                        ui.offset().popClip();
                    }
                }
                if (hov) ui.fill(x, yy, x + cell, yy + cell, 0x33FFFFFF);
            }
            int rows = (items.size() + cols - 1) / cols;
            ui.endScroll(scroll, rows * (cell + gap) + 8);
        }
    }

    static final class GalleryView extends App {
        final FaceTimeService.GalleryItem item;
        boolean confirmDelete;
        GalleryView(PhoneUI p, FaceTimeService.GalleryItem item) { super(p); this.item = item; }

        @Override boolean dark() { return true; }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("", true, null, null);
            Photo photo = svc().galleryPhoto(item);
            int bottomBar = 90;
            ui.pillButton("In Snap öffnen", 8, h - PhoneUI.HOMEBAR_H - 35, w-16, 0xff286558, photo!=null, () -> {
                byte[] jpeg = svc().galleryJpeg(item);
                if (jpeg!=null) phone.openSnap().show(de.testo.packmixer.phone.snap.SnapMedia.photo(jpeg));
            });
            if (photo != null) {
                int pw = w, ph = pw * photo.height / Math.max(1, photo.width);
                int maxH = h - y - PhoneUI.HOMEBAR_H - bottomBar;
                if (ph > maxH) { ph = maxH; pw = ph * photo.width / Math.max(1, photo.height); }
                ui.offset().image(photo, (w - pw) / 2, y + (maxH - ph) / 2, pw, ph);
            }
            String when = timeLabel(item.ts);
            User from = item.taken ? null : svc().user(item.chatPartner);
            Draw.textCentered(ui.offset(), item.taken ? "Aufgenommen · " + when : "Chat mit " + (from == null ? "?" : from.username) + " · " + when,
                    w / 2, h - PhoneUI.HOMEBAR_H - bottomBar + 6, 0xFFAEAEB2, 1f);
            int by = h - PhoneUI.HOMEBAR_H - bottomBar + 22;
            int bw = item.taken ? (w - 24) / 2 : w - 16;
            ui.pillButton("Senden an…", 8, by, bw, Draw.BLUE, photo != null, () -> {
                byte[] jpeg = svc().galleryJpeg(item);
                if (jpeg != null) phone.open(new PickForPhoto(phone, jpeg, ""));
            });
            if (item.taken) ui.pillButton(confirmDelete ? "Wirklich?" : "Löschen", 16 + bw, by, bw, Draw.RED, true, () -> {
                if (!confirmDelete) { confirmDelete = true; return; }
                svc().deleteFromGallery(item);
                phone.back();
            });
        }
    }

    static final class PhotoView extends App {
        final Photo photo;
        PhotoView(PhoneUI p, Photo photo) { super(p); this.photo = photo; }

        @Override boolean dark() { return true; }

        @Override void render(Ui ui, int w, int h) {
            ui.header("", true, null, null);
            int pw = w, ph = pw * photo.height / Math.max(1, photo.width);
            int maxH = h - PhoneUI.STATUS_H - 40;
            if (ph > maxH) { ph = maxH; pw = ph * photo.width / Math.max(1, photo.height); }
            ui.offset().image(photo, (w - pw) / 2, (h - ph) / 2, pw, ph);
        }
    }

    // ================================================================== FaceTime (calls)
    static final class Calls extends App {
        final ScrollArea scroll = new ScrollArea();
        String error;
        Calls(PhoneUI p) { super(p); }

        @Override void render(Ui ui, int w, int h) {
            int y = ui.header("FaceTime", true, null, null);
            if (svc().settings.autoVideo) y = ui.paragraph("Dein Spielbild startet beim Verbinden.", y, Draw.TEXT2, 10) + 3;
            if (!svc().callsAvailable()) {
                Draw.roundRect(ui.offset(), 10, y, w - 20, 54, 10, Draw.CARD);
                Draw.textCentered(ui.offset(), "Simple Voice Chat fehlt", w / 2, y + 8, Draw.TEXT, 1f);
                ui.paragraph("Installiere Simple Voice Chat, um Anrufe zu nutzen. SMS funktionieren trotzdem.", y + 22, Draw.TEXT2, 14);
                return;
            }
            if (!svc().microphoneActive()) {
                y = ui.paragraph("Ohne Voice-Server nutzt der Anruf das lokale Mikrofon.", y, Draw.ORANGE, 10) + 4;
            }
            if (error != null) y = ui.paragraph(error, y, Draw.RED, 10) + 4;
            List<User> list = svc().contacts();
            if (list.isEmpty()) { ui.paragraph("Füge zuerst Kontakte hinzu.", y + 20, Draw.TEXT2, 14); return; }
            int rowH = 30;
            int cy = ui.beginScroll(scroll, 0, y, w, h - PhoneUI.HOMEBAR_H - y), start = cy;
            ui.fill(0, cy, w, cy + rowH * list.size(), Draw.CARD);
            for (User u : list) {
                int r = rowH / 2 - 4;
                ui.offset().head(u.uuid, u.username, 10 + r, cy + rowH / 2, r);
                int tx = 16 + r * 2;
                ui.text(Draw.ellipsize(ui.g, u.username, w - tx - 40), tx, cy + 6, Draw.TEXT);
                ui.text(!u.reachable() ? "Wartet auf Antwort" : u.online ? "Online" : "Offline", tx, cy + 17, u.online && u.reachable() ? Draw.GREEN : Draw.TEXT2);
                boolean can = u.reachable();
                boolean hov = can && ui.button(w - 34, cy + 4, 28, rowH - 8, () -> { error = null; svc().startCall(u.id, e -> error = e); });
                Draw.roundRect(ui.offset(), w - 32, cy + 6, 24, rowH - 12, 9, can ? (hov ? Draw.lerp(Draw.GREEN, 0xFF000000, 0.15f) : Draw.GREEN) : 0xFFE5E5EA);
                Draw.iconCamera(ui.offset(), w - 20, cy + rowH / 2, 12, 0xFFFFFFFF);
                ui.fill(tx, cy + rowH - 1, w, cy + rowH, Draw.SEPARATOR);
                cy += rowH;
            }
            ui.endScroll(scroll, cy - start + 8);
        }
    }

    static final class Call extends App {
        Call(PhoneUI p) { super(p); }

        @Override boolean dark() { return true; }

        @Override void render(Ui ui, int w, int h) {
            User peer = svc().callPeer();
            String name = peer == null ? "" : peer.username;
            CallState st = svc().callState();
            if (st == CallState.ACTIVE && peer != null) {
                video(ui, w, h, peer);
                return;
            }
            Draw.vGradient(ui.offset(), 0, 0, w, h, Draw.lerp(Draw.avatarColor(name), 0xFF000000, 0.55f), 0xFF000000);
            int r = Math.min(40, w / 4);
            int ay = h / 4;
            if (st == CallState.OUTGOING || st == CallState.INCOMING) {
                // pulsing ring while it rings
                float t = (ui.now % 1400) / 1400f;
                Draw.circle(ui.offset(), w / 2, ay, r + (int) (t * 14), Draw.alpha(0x55FFFFFF, 1 - t));
            }
            ui.offset().head(peer == null ? null : peer.uuid, name, w / 2, ay, r);
            Draw.textCentered(ui.offset(), name, w / 2, ay + r + 12, 0xFFFFFFFF, 1.6f);
            String state;
            String ended = svc().recentCallEnd();
            if (st == CallState.IDLE) state = ended == null ? "" : ended;
            else if (st == CallState.OUTGOING) state = "FaceTime wird angerufen…";
            else if (st == CallState.INCOMING) state = svc().settings.autoVideo ? "Annehmen mit Spielbild" : "Nur Audio annehmen";
            else if (st == CallState.CONNECTING) state = "Verbinde…";
            else {
                long s = Math.max(0, (System.currentTimeMillis() - svc().callStartedAt()) / 1000);
                state = String.format("%02d:%02d", s / 60, s % 60);
            }
            Draw.textCentered(ui.offset(), state, w / 2, ay + r + 32, 0xCCFFFFFF, 1f);
            if (st == CallState.ACTIVE && !svc().microphoneActive()) {
                ui.paragraph("Mikrofon nicht aktiv – Simple Voice Chat verbinden bzw. Push-to-Talk drücken.", ay + r + 48, Draw.ORANGE, 12);
            }

            int by = h - PhoneUI.HOMEBAR_H - 64;
            int br = 18;
            if (st == CallState.INCOMING) {
                roundAction(ui, w / 4, by, br, Draw.RED, "Ablehnen", false, svc()::declineCall);
                roundAction(ui, w * 3 / 4, by, br, Draw.GREEN, "Annehmen", true, svc()::acceptCall);
            } else if (st != CallState.IDLE) {
                roundAction(ui, w / 2, by, br, Draw.RED, "Beenden", false, svc()::endCall);
            }
        }

        private void portrait(Gfx g, Photo frame, int x, int y, int w, int h) {
            if(frame.width>frame.height){
                int height=Math.max(1,w*frame.height/frame.width);
                g.fill(x,y,x+w,y+h,0xFF0F121B);
                g.image(frame,x,y+(h-height)/2,w,height);
                return;
            }
            int dw = Math.max(w, h * frame.width / frame.height);
            int dh = Math.max(h, w * frame.height / frame.width);
            g.pushClip(x, y, x + w, y + h);
            g.image(frame, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh);
            g.popClip();
        }

        private void video(Ui ui, int w, int h, User peer) {
            Gfx g = ui.offset();
            var service = svc();
            Photo remote = service.remoteFrame(), local = service.localFrame();
            if (remote != null) portrait(g, remote, 0, 0, w, h);
            else {
                Draw.vGradient(g, 0, 0, w, h, 0xFF293446, 0xFF0F121B);
                g.head(peer.uuid, peer.username, w / 2, h * 42 / 100, 23);
                Draw.textCentered(g, service.videoReady() ? "Kein Spielbild" : "Nur Audio", w / 2, h * 42 / 100 + 31, 0xFFDCE3EB, 1);
            }
            int pw = Math.max(34, w / 4), ph = pw * 16 / 9;
            int x = w - pw - 7, top = PhoneUI.STATUS_H + 4;
            int time = (int)Math.max(0, (ui.now - service.callStartedAt()) / 1000);
            Draw.roundRect(g, 6, top, x - 12, 30, 8, 0x990A0D13);
            ui.text(Draw.ellipsize(ui.g, peer.username, x - 25), 12, top + 6, 0xFFFFFFFF);
            Draw.circle(g, 14, top + 21, 2, local == null ? 0xFFFFB24C : Draw.GREEN);
            ui.text(String.format("%02d:%02d", time / 60, time % 60), 21, top + 17, 0xFFE6EBF0);
            if (service.videoReady()) {
                Draw.roundRect(g, x - 1, top - 1, pw + 2, ph + 2, 7, 0xBBFFFFFF);
                ui.fill(x, top, x + pw, top + ph, 0xFF1E222D);
                if (local != null) portrait(g, local, x, top, pw, ph);
                else Draw.textCentered(g, service.shareVideo ? "…" : "Aus", x + pw / 2, top + ph / 2 - 4, 0xFFDDDDDD, 1);
                Draw.cornerMask(g, x, top, pw, ph, 6, 0xFF22262F);
            }
            int y = h - PhoneUI.HOMEBAR_H - 73;
            Draw.roundRect(g, 6, y - 6, w - 12, 75, 15, 0xA60D1018);
            int size = (w - 20) / 3;
            boolean camera = service.videoReady() && service.shareVideo;
            for (int i = 0; i < 3; i++) {
                int cx = 10 + size * i + size / 2;
                boolean selected = i == 0 ? camera : i == 1 ? !service.micMuted : service.frontView;
                Runnable action = switch (i) {
                    case 0 -> () -> service.changeCamera(!service.shareVideo, service.frontView);
                    case 1 -> () -> service.micMuted = !service.micMuted;
                    default -> () -> service.changeCamera(true, !service.frontView);
                };
                boolean enabled = i == 1 || service.videoReady();
                boolean hover = enabled && ui.button(cx - size / 2, y, size, 26, action);
                Draw.roundRect(g, cx - size / 2 + 1, y, size - 2, 23, 10,
                    hover ? 0xCC585D67 : selected && enabled ? 0xB9424855 : 0xA9161C28);
                String label = i == 0 ? (camera ? "Video" : "Aus") : i == 1 ? (service.micMuted ? "Stumm" : "Mikro") : (service.frontView ? "Front" : "Spiel");
                Draw.textCentered(g, label, cx, y + 7, !enabled ? 0xFF888A92 : selected ? 0xFFFFFFFF : 0xFFFFCAA5, 1f);
            }
            roundAction(ui, w / 2, y + 42, 13, Draw.RED, "Beenden", false, service::endCall);
        }

        private void roundAction(Ui ui, int cx, int cy, int r, int color, String label, boolean accept, Runnable action) {
            boolean hov = ui.button(cx - r - 4, cy - r - 4, r * 2 + 8, r * 2 + 20, action);
            Draw.circle(ui.offset(), cx, cy, hov ? r + 1 : r, hov ? Draw.lerp(color, 0xFFFFFFFF, 0.15f) : color);
            Draw.iconHandset(ui.offset(), cx, cy - (accept ? 1 : -1), r, 0xFFFFFFFF);
            Draw.textCentered(ui.offset(), label, cx, cy + r + 5, 0xFFFFFFFF, 1f);
        }
    }

    // ================================================================== settings
    static final class Settings extends App {
        final ScrollArea scroll = new ScrollArea();
        boolean confirmLogout;
        Settings(PhoneUI p) { super(p); }

        static void toggle(Ui ui, int x, int y, boolean on) {
            Draw.roundRect(ui.offset(), x, y, 26, 14, 7, on ? Draw.GREEN : 0xFFE5E5EA);
            Draw.circle(ui.offset(), on ? x + 19 : x + 7, y + 7, 6, 0xFFFFFFFF);
        }

        @Override void render(Ui ui, int w, int h) {
            int y0 = ui.header("Einstellungen", true, null, null);
            int y = ui.beginScroll(scroll, 0, y0, w, h - PhoneUI.HOMEBAR_H - y0), start = y;
            var s = svc().settings;
            User me = svc().me();
            if (me != null) {
                Draw.roundRect(ui.offset(), 8, y, w - 16, 40, 10, Draw.CARD);
                ui.offset().head(me.uuid, me.username, 26, y + 20, 13);
                ui.text(Draw.ellipsize(ui.g, me.username, w - 60), 46, y + 9, Draw.TEXT);
                ui.text("Nr. " + me.formattedId(), 46, y + 22, Draw.TEXT2);
                y += 48;
            }

            int rowH = 22;
            int cardTop = y;
            int cardH = toggleHeight(ui, w, "Im Anruf hört dich nur dein Partner")
                    + toggleHeight(ui, w, "Spielbild bei Anruf teilen")
                    + toggleHeight(ui, w, "Flüssiges Video (bis 720p)")
                    + toggleHeight(ui, w, "Frontansicht") + rowH + 14;
            Draw.roundRect(ui.offset(), 8, y, w - 16, cardH, 10, Draw.CARD);
            y = toggleRow(ui, w, y, "Im Anruf hört dich nur dein Partner", s.muteProximityDuringCall,
                    () -> { s.muteProximityDuringCall = !s.muteProximityDuringCall; s.save(); });
            y = toggleRow(ui, w, y, "Spielbild bei Anruf teilen", s.autoVideo,
                    () -> { s.autoVideo = !s.autoVideo; s.save(); svc().changeCamera(s.autoVideo, s.frontCamera); });
            y = toggleRow(ui, w, y, "Frontansicht", s.frontCamera,
                    () -> { s.frontCamera = !s.frontCamera; s.save(); svc().changeCamera(svc().shareVideo, s.frontCamera); });
            y = toggleRow(ui, w, y, "Flüssiges Video (bis 720p)", s.smoothCalls,
                    () -> { s.smoothCalls = !s.smoothCalls; s.save(); });
            // call volume: label on its own line, controls below
            ui.text("Anruf-Lautstärke", 16, y + 6, Draw.TEXT);
            int cy = y + 18;
            int cx = w / 2;
            boolean hm = ui.button(cx - 40, cy - 2, 18, 18, () -> { s.callVolume = Math.max(0, s.callVolume - 10); s.save(); });
            boolean hp = ui.button(cx + 22, cy - 2, 18, 18, () -> { s.callVolume = Math.min(200, s.callVolume + 10); s.save(); });
            Draw.circle(ui.offset(), cx - 31, cy + 7, 8, hm ? 0xFFD1D1D6 : 0xFFE5E5EA);
            Draw.circle(ui.offset(), cx + 31, cy + 7, 8, hp ? 0xFFD1D1D6 : 0xFFE5E5EA);
            Draw.textCentered(ui.offset(), "-", cx - 31, cy + 3, Draw.TEXT, 1f);
            Draw.textCentered(ui.offset(), "+", cx + 31, cy + 3, Draw.TEXT, 1f);
            Draw.textCentered(ui.offset(), s.callVolume + "%", cx, cy + 3, Draw.TEXT2, 1f);
            y = cardTop + cardH + 8;


            String voice = svc().callsAvailable() ? (svc().microphoneActive() ? "verbunden" : "installiert, nicht verbunden") : "nicht installiert";
            y = ui.paragraph("Simple Voice Chat: " + voice, y, Draw.TEXT2, 12) + 2;
            y = ui.paragraph("Tasten änderst du unter Optionen › Steuerung › Testo Handy.", y, Draw.TEXT2, 12) + 2;
            y = ui.paragraph("Nachrichten sind Ende-zu-Ende verschlüsselt. Anrufe gehen direkt von PC zu PC.", y, Draw.TEXT2, 12) + 8;
            Draw.textCentered(ui.offset(), "Testo Handy · Made by Testo", w / 2, y, 0xFFC7C7CC, 1f);
            y += 14;
            ui.endScroll(scroll, y - start);
        }

        private static int toggleHeight(Ui ui, int w, String label) {
            return Math.max(22, Draw.wrap(ui.g, label, w - 64).size() * (ui.fh() + 1) + 12);
        }

        private int toggleRow(Ui ui, int w, int y, String label, boolean on, Runnable flip) {
            List<String> lines = Draw.wrap(ui.g, label, w - 64);
            int rowH = toggleHeight(ui, w, label);
            boolean hov = ui.button(8, y, w - 16, rowH, flip);
            if (hov) ui.fill(8, y, w - 8, y + rowH, Draw.HOVER);
            int ty = y + (rowH - lines.size() * (ui.fh() + 1)) / 2 + 1;
            for (String l : lines) { ui.text(l, 16, ty, Draw.TEXT); ty += ui.fh() + 1; }
            toggle(ui, w - 16 - 26, y + (rowH - 14) / 2, on);
            ui.fill(16, y + rowH - 1, w - 8, y + rowH, Draw.SEPARATOR);
            return y + rowH;
        }
    }
}
