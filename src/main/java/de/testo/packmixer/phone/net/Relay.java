package de.testo.packmixer.phone.net;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Where the phones meet: topics on a public relay (ntfy.sh, the same free service the cosmetics already use). Nothing
 * of our own runs anywhere. Everything put on it is encrypted for the receiver (see {@link Crypto}); the relay only
 * sees random-looking topic names and unreadable blobs. ntfy keeps messages 12 hours, so a phone that was offline
 * gets what came in meanwhile when it connects again.
 */
public interface Relay {
    /** Posts a text to a topic. Completes with true when the relay took it. */
    CompletableFuture<Boolean> publish(String topic, String body);

    /**
     * Listens to topics; {@code onLine} gets every message text, starting after {@code since} (an id from
     * {@link #position()}, or null for everything the relay still has).
     */
    void subscribe(List<String> topics, String since, Consumer<String> onLine, Consumer<Boolean> onConnected);

    /** Where the subscription is (to go on from there after a restart), or null. */
    default String position() { return null; }

    /** Keeps a file on the relay for a few hours (at most {@link #FILE_MAX} bytes); completes with its link, or null. */
    default CompletableFuture<String> store(byte[] data) { return CompletableFuture.completedFuture(null); }

    /** What {@link #store} kept, or null (gone or not reachable). */
    default CompletableFuture<byte[]> load(String link) { return CompletableFuture.completedFuture(null); }

    /** ntfy.sh keeps files up to 2 MB (2 MiB) for free; a little room for what ntfy adds. */
    int FILE_MAX = 2_000_000;

    /**
     * The relay said its free limit for this player is used up for now ("too many" or "no room for files"). Big things
     * (Snap files, photos) then wait, so what is left goes to calls and messages.
     */
    default boolean limited() { return false; }

    /**
     * Big things (Snap files, photos) may go now. The free relay allows only a few hundred messages a day per internet
     * address: big things get only a part of them, so calls and messages always have some left.
     */
    default boolean bulkAllowed() { return !limited(); }

    /** Messages that wait anyway (sending again, the hourly "I am here") may go now. */
    default boolean chatAllowed() { return !limited(); }

    void close();

    /** ntfy.sh over HTTPS. */
    final class Ntfy implements Relay {
        private static final String BASE = "https://ntfy.sh/";
        /** Until when big things wait (see {@link Relay#limited}). */
        private static volatile long limitedUntil, loggedAt, usageLoggedAt;
        /** Of the free messages a day: big things only up to here, waiting messages up to here, the rest is for calls. */
        static final int BULK_MAX = 140, CHAT_MAX = 215;
        /** When this computer sent something over the relay (last 24 hours, shared by all accounts and games on it). */
        private static final java.util.TreeSet<Long> SENT = new java.util.TreeSet<>();
        private static volatile java.nio.file.Path useFile;
        private static long savedAt;
        private static boolean loaded;

        /** Where the count of the last 24 hours is kept (so a restart or a second game knows it too). */
        public static void useFile(java.nio.file.Path file) { useFile = file; }

        private static synchronized void prune(long now) {
            if (!loaded && useFile != null) {
                loaded = true;
                merge();
            }
            while (!SENT.isEmpty() && SENT.first() < now - 86_400_000L) SENT.pollFirst();
        }

        private static synchronized void merge() {
            try {
                java.nio.file.Path f = useFile;
                if (f == null || !java.nio.file.Files.isRegularFile(f)) return;
                for (String l : java.nio.file.Files.readAllLines(f)) {
                    try { SENT.add(Long.parseLong(l.trim())); } catch (NumberFormatException ignored) { }
                }
            } catch (Exception ignored) {
                // only a count
            }
        }

        private static synchronized void count() {
            long now = System.currentTimeMillis();
            prune(now);
            while (SENT.contains(now)) now++;
            SENT.add(now);
            java.nio.file.Path f = useFile;
            if (f != null && now - savedAt > 15_000L) {
                savedAt = now;
                merge(); // another game on this computer may have sent too
                prune(now);
                try {
                    StringBuilder b = new StringBuilder();
                    for (long t : SENT) b.append(t).append('\n');
                    java.nio.file.Files.writeString(f, b);
                } catch (Exception ignored) {
                    // only a count
                }
            }
            if (now - usageLoggedAt > 3_600_000L) {
                usageLoggedAt = now;
                PhoneLog.line("Relay: " + SENT.size() + " Nachrichten in 24 h gesendet");
            }
        }

        /** Messages this computer sent in the last 24 hours. */
        public static synchronized int used() {
            prune(System.currentTimeMillis());
            return SENT.size();
        }

        /** 429: too many (a day: wait longer), 413/507: no room for more files (they are kept 3 hours). */
        private static boolean ok(int status, String body) {
            if (status / 100 == 2) {
                count();
                return true;
            }
            if (status == 429 || status == 413 || status == 507) {
                long now = System.currentTimeMillis();
                String why = reason(body);
                boolean daily = why.contains("daily") || why.contains("quota");
                limitedUntil = now + (status == 429 ? (daily ? 120 : 20) : 40) * 60_000L;
                if (now - loggedAt > 10 * 60_000L) {
                    loggedAt = now;
                    PhoneLog.line("Relay-Limit erreicht (HTTP " + status + (why.isEmpty() ? "" : ": " + why) + "), große Uploads warten; "
                            + used() + " Nachrichten in 24 h gesendet");
                }
            }
            return false;
        }

        /** The relay's own short reason ("limit reached: daily message quota reached"), only plain letters. */
        static String reason(String body) {
            if (body == null) return "";
            try {
                String e = Json.str(Json.parseObject(body), "error");
                if (e == null) return "";
                e = e.replaceAll("[^A-Za-z0-9 :,._-]", "");
                return e.length() > 80 ? e.substring(0, 80) : e;
            } catch (RuntimeException ex) {
                return "";
            }
        }

        @Override
        public boolean limited() { return System.currentTimeMillis() < limitedUntil; }

        @Override
        public boolean bulkAllowed() { return !limited() && used() < BULK_MAX; }

        @Override
        public boolean chatAllowed() { return !limited() && used() < CHAT_MAX; }
        private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        private volatile boolean closed;
        private Thread thread;
        private volatile InputStream stream;
        private volatile String position;

        @Override
        public String position() { return position; }

        @Override
        public CompletableFuture<Boolean> publish(String topic, String body) {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(BASE + topic)).timeout(Duration.ofSeconds(30));
            // bigger than a normal message (a photo): ntfy keeps it as a file for 3 hours, the message links to it
            if (body.length() > 3800) b.header("Filename", "m.txt").PUT(HttpRequest.BodyPublishers.ofString(body));
            else b.POST(HttpRequest.BodyPublishers.ofString(body));
            return http.sendAsync(b.build(), HttpResponse.BodyHandlers.ofString())
                    .thenApply(r -> ok(r.statusCode(), r.body()))
                    .exceptionally(e -> false);
        }

        @Override
        public void subscribe(List<String> topics, String start, Consumer<String> onLine, Consumer<Boolean> onConnected) {
            String path = String.join(",", topics);
            thread = new Thread(() -> {
                String since = start != null && start.matches("[A-Za-z0-9]{6,20}") ? start : "12h";
                int fails = 0;
                while (!closed) {
                    try {
                        HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + path + "/json?since=" + URLEncoder.encode(since, StandardCharsets.UTF_8)))
                                .timeout(Duration.ofMinutes(10)).GET().build();
                        HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                        if (res.statusCode() != 200) throw new java.io.IOException("HTTP " + res.statusCode());
                        stream = res.body();
                        onConnected.accept(true);
                        fails = 0;
                        try (BufferedReader r = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                            String line;
                            while (!closed && (line = r.readLine()) != null) {
                                Map<String, Object> ev;
                                try {
                                    ev = Json.parseObject(line);
                                } catch (RuntimeException e) {
                                    continue;
                                }
                                if (!"message".equals(Json.str(ev, "event"))) continue;
                                String id = Json.str(ev, "id");
                                if (id != null) {
                                    since = id;
                                    position = id;
                                }
                                String text = Json.str(ev, "message");
                                Map<String, Object> att = Json.obj(ev, "attachment");
                                String url = Json.str(att, "url");
                                if (url != null) text = fetch(url);
                                if (text != null) {
                                    try {
                                        onLine.accept(text);
                                    } catch (RuntimeException ignored) {
                                        // one bad message must not stop the phone
                                    }
                                }
                            }
                        }
                    } catch (Exception e) {
                        if (closed) return;
                    }
                    onConnected.accept(false);
                    fails++;
                    try {
                        Thread.sleep(Math.min(60_000, 2000L * fails));
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }, "Testo-Phone-Relay");
            thread.setDaemon(true);
            thread.start();
        }

        @Override
        public CompletableFuture<String> store(byte[] data) {
            if (data == null || data.length > FILE_MAX) return CompletableFuture.completedFuture(null);
            // a topic nobody knows, only for this file (it is encrypted anyway); ntfy keeps it for 3 hours
            String topic = "testo-p-" + Crypto.hex(Crypto.random(12));
            HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + topic)).timeout(Duration.ofSeconds(60))
                    .header("Filename", "p.bin").PUT(HttpRequest.BodyPublishers.ofByteArray(data)).build();
            return http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
                if (!ok(r.statusCode(), r.body())) return null;
                String url = Json.str(Json.obj(Json.parseObject(r.body()), "attachment"), "url");
                return url != null && url.startsWith(BASE) ? url : null;
            }).exceptionally(e -> null);
        }

        @Override
        public CompletableFuture<byte[]> load(String link) {
            if (link == null || !link.startsWith(BASE)) return CompletableFuture.completedFuture(null); // only files on the relay itself
            HttpRequest req = HttpRequest.newBuilder(URI.create(link)).timeout(Duration.ofSeconds(60)).GET().build();
            return http.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray())
                    .thenApply(r -> r.statusCode() == 200 && r.body().length <= FILE_MAX + 4096 ? r.body() : null)
                    .exceptionally(e -> null);
        }

        private String fetch(String url) {
            try {
                if (!url.startsWith(BASE)) return null; // only files on the relay itself
                HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                return r.statusCode() == 200 ? r.body() : null;
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public void close() {
            closed = true;
            try {
                if (stream != null) stream.close();
            } catch (Exception ignored) {
            }
            if (thread != null) thread.interrupt();
        }
    }

    /** In memory, for tests: every subscriber of a topic gets what is published there. */
    final class Memory implements Relay {
        private static final Map<String, List<Consumer<String>>> TOPICS = new java.util.concurrent.ConcurrentHashMap<>();
        private static final Map<String, List<String>> HISTORY = new java.util.concurrent.ConcurrentHashMap<>();
        public static volatile boolean down;
        /** Tests: as if the relay had said its free limit is used up. */
        public static volatile boolean full;
        /** Tests: how many texts were published (all phones together). */
        public static final java.util.concurrent.atomic.AtomicInteger PUBLISHED = new java.util.concurrent.atomic.AtomicInteger();
        /** Tests: every n-th publish fails (0 = none), like a relay that is busy. */
        public static volatile int dropEvery;
        /** Tests: only the publish with this number fails (0 = none). */
        public static volatile int dropAt;
        /** Tests: how many more files the relay takes (-1 = no limit), like its storage running full. */
        public static volatile int storesLeft = -1;

        @Override
        public boolean limited() { return full; }

        /** Tests: as if the free messages for big things were used up today. */
        public static volatile boolean bulkFull;

        @Override
        public boolean bulkAllowed() { return !full && !bulkFull; }
        private static final Map<String, byte[]> FILES = new java.util.concurrent.ConcurrentHashMap<>();
        private final List<Runnable> unsub = new ArrayList<>();

        @Override
        public CompletableFuture<String> store(byte[] data) {
            if (down || data == null || data.length > FILE_MAX || storesLeft == 0) return CompletableFuture.completedFuture(null);
            if (storesLeft > 0) storesLeft--;
            String link = "memory:" + java.util.UUID.randomUUID();
            FILES.put(link, data.clone());
            return CompletableFuture.completedFuture(link);
        }

        @Override
        public CompletableFuture<byte[]> load(String link) {
            return CompletableFuture.completedFuture(down || link == null ? null : FILES.get(link));
        }

        /** Tests: how many files the relay keeps. */
        public static int files() { return FILES.size(); }

        @Override
        public CompletableFuture<Boolean> publish(String topic, String body) {
            if (down) return CompletableFuture.completedFuture(false);
            int n = PUBLISHED.incrementAndGet(), drop = dropEvery;
            if (drop > 0 && n % drop == 0 || n == dropAt) return CompletableFuture.completedFuture(false);
            HISTORY.computeIfAbsent(topic, k -> new CopyOnWriteArrayList<>()).add(body);
            for (Consumer<String> c : TOPICS.getOrDefault(topic, List.of())) CompletableFuture.runAsync(() -> c.accept(body));
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public synchronized void subscribe(List<String> topics, String since, Consumer<String> onLine, Consumer<Boolean> onConnected) {
            Consumer<String> safe = s -> {
                synchronized (Memory.this) {
                    onLine.accept(s);
                }
            };
            onConnected.accept(true); // Match the HTTP relay: connect before replaying history.
            for (String t : topics) {
                for (String old : HISTORY.getOrDefault(t, List.of())) safe.accept(old);
                TOPICS.computeIfAbsent(t, k -> new CopyOnWriteArrayList<>()).add(safe);
                unsub.add(() -> TOPICS.get(t).remove(safe));
            }
        }

        @Override
        public void close() {
            for (Runnable r : unsub) r.run();
        }

        public static void reset() {
            TOPICS.clear();
            HISTORY.clear();
            FILES.clear();
            down = false;
            full = false;
            bulkFull = false;
            dropEvery = 0;
            dropAt = 0;
            storesLeft = -1;
            PUBLISHED.set(0);
        }
    }
}
