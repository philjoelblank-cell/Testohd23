package de.philjoel.packmixer.phone.store;

import de.philjoel.packmixer.phone.net.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/** Phone settings, saved in config/testo-phone/config.json. */
public final class Settings {
    private final Store store;
    /** While in a call, don't also send the microphone to nearby players. Prevents double audio. */
    public boolean muteProximityDuringCall = true;
    /** 0..200 percent. */
    public int callVolume = 100;
    /** The phone opened by itself once on first start. */
    public boolean setupShown;

    public Settings(Store store) {
        this.store = store;
        Map<String, Object> m = store.read("config.json");
        if (m.containsKey("muteProximityDuringCall")) muteProximityDuringCall = Json.bool(m, "muteProximityDuringCall");
        setupShown = Json.bool(m, "setupShown");
        if (m.containsKey("callVolume")) callVolume = (int) Math.max(0, Math.min(200, Json.num(m, "callVolume")));
    }

    public void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("muteProximityDuringCall", muteProximityDuringCall);
        m.put("callVolume", callVolume);
        m.put("setupShown", setupShown);
        store.write("config.json", m, false);
    }
}
