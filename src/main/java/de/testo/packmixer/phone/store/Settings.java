package de.testo.packmixer.phone.store;

import de.testo.packmixer.phone.net.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/** Phone settings, saved in config/testo-phone/config.json. */
public final class Settings {
    private final Store store;
    /** While in a call, don't also send the microphone to nearby players. Prevents double audio. */
    public boolean muteProximityDuringCall = true;
    /** 0..200 percent. */
    public boolean autoVideo = true, frontCamera = false;
    public boolean smoothCalls = true;
    public int callVolume = 100;
    /** The phone opened by itself once on first start. */
    public boolean setupShown;

    public Settings(Store store) {
        this.store = store;
        Map<String, Object> m = store.read("config.json");
        if (m.containsKey("muteProximityDuringCall")) muteProximityDuringCall = Json.bool(m, "muteProximityDuringCall");
        if (m.containsKey("autoVideo")) autoVideo = Json.bool(m, "autoVideo");
        if (m.containsKey("frontCamera")) frontCamera = Json.bool(m, "frontCamera");
        if(m.containsKey("smoothCalls")) smoothCalls=Json.bool(m,"smoothCalls");
        setupShown = Json.bool(m, "setupShown");
        if (m.containsKey("callVolume")) callVolume = (int) Math.max(0, Math.min(200, Json.num(m, "callVolume")));
    }

    public void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("muteProximityDuringCall", muteProximityDuringCall);
        m.put("smoothCalls",smoothCalls);
        m.put("callVolume", callVolume);
        m.put("autoVideo", autoVideo);
        m.put("frontCamera", frontCamera);
        m.put("setupShown", setupShown);
        store.write("config.json", m, false);
    }
}
