package de.philjoel.packmixer.phone.store;

import de.philjoel.packmixer.phone.net.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small local files in config/testo-phone: settings, your key, your contacts, chats and photos. There is no server
 * that keeps them, so they live only here (the key file is readable only by you where the system allows it).
 */
public final class Store {
    private final Path dir;

    public Store(Path dir) { this.dir = dir; }

    public Map<String, Object> read(String name) {
        Path p = dir.resolve(name);
        try {
            if (!Files.exists(p)) return new LinkedHashMap<>();
            return new LinkedHashMap<>(Json.parseObject(Files.readString(p, StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException e) {
            return new LinkedHashMap<>();
        }
    }

    public synchronized void write(String name, Map<String, Object> data, boolean secret) {
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(name);
            Path tmp = dir.resolve(name + ".tmp");
            Files.writeString(tmp, Json.write(data), StandardCharsets.UTF_8);
            if (secret) {
                try { Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------")); }
                catch (UnsupportedOperationException | IOException ignored) { /* Windows: user profile folder */ }
            }
            try { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException ignored) {
            // best effort
        }
    }

    public Path dir() { return dir; }

    public byte[] readBytes(String name) {
        try {
            Path p = dir.resolve(name).normalize();
            return p.startsWith(dir) && Files.isRegularFile(p) ? Files.readAllBytes(p) : null;
        } catch (IOException e) {
            return null;
        }
    }

    public void writeBytes(String name, byte[] data) {
        try {
            Path p = dir.resolve(name).normalize();
            if (!p.startsWith(dir)) return;
            Files.createDirectories(p.getParent());
            Files.write(p, data);
        } catch (IOException ignored) {
        }
    }

    /** Names of the files in a sub folder (e.g. "gallery"), or an empty list. */
    public java.util.List<String> list(String sub) {
        Path d = dir.resolve(sub).normalize();
        if (!d.startsWith(dir) || !Files.isDirectory(d)) return java.util.List.of();
        try (var s = Files.list(d)) {
            return s.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            return java.util.List.of();
        }
    }

    public void delete(String name) {
        try { Files.deleteIfExists(dir.resolve(name)); } catch (IOException ignored) {}
    }
}
