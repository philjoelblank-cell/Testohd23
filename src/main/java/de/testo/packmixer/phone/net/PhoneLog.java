package de.testo.packmixer.phone.net;

import java.util.function.Consumer;

/**
 * Short lines for the game log (the game sets where they go). Only states and reasons: never names, numbers, keys,
 * addresses or what was written.
 */
public final class PhoneLog {
    private PhoneLog() {}

    public static volatile Consumer<String> sink = s -> {};

    public static void line(String s) {
        try {
            sink.accept(s);
        } catch (RuntimeException ignored) {
            // logging must never break the phone
        }
    }
}
