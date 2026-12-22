package de.testo.packmixer.phone.mc;

/**
 * Whether the phone is in the player's left hand, and its animations.
 *
 * <ul>
 *   <li>away – nothing on screen</li>
 *   <li>in hand – phone visible while playing; mouse controls the camera as usual (PvP etc.)</li>
 *   <li>in use – {@link PhoneScreen} is open, mouse cursor is free to tap the phone</li>
 * </ul>
 */
public final class PhoneHolder {
    private static final long TAKE_OUT_MS = 260, PUT_AWAY_MS = 200, FOCUS_MS = 140;

    private boolean out;
    private boolean puttingAway;
    private long changedAt;
    private boolean focused;
    private long focusChangedAt;

    public boolean isOut() { return out; }
    public boolean isPuttingAway() { return puttingAway; }

    public void takeOut() {
        if (out && !puttingAway) return;
        out = true;
        puttingAway = false;
        changedAt = System.currentTimeMillis();
    }

    public void putAway() {
        if (!out || puttingAway) return;
        puttingAway = true;
        changedAt = System.currentTimeMillis();
    }

    /** Sliding in, out, up or down right now (with a little reserve). */
    boolean moving(long now) {
        return now - changedAt < TAKE_OUT_MS + 60 || now - focusChangedAt < FOCUS_MS + 60;
    }

    /** Immediately gone, e.g. on disconnect. */
    public void reset() {
        out = false;
        puttingAway = false;
    }

    public void setFocused(boolean f) {
        if (f == focused) return;
        focused = f;
        focusChangedAt = System.currentTimeMillis();
    }

    /** 0 = hidden below the screen, 1 = fully in hand. Finishes the put-away animation. */
    public float progress(long now) {
        if (!out) return 0f;
        if (puttingAway) {
            float t = 1f - Math.min(1f, (now - changedAt) / (float) PUT_AWAY_MS);
            if (t <= 0f) { out = false; puttingAway = false; }
            return t;
        }
        return Math.min(1f, (now - changedAt) / (float) TAKE_OUT_MS);
    }

    /** 0 = resting in hand, 1 = lifted up because it is being used. */
    public float focus(long now) {
        float t = Math.min(1f, (now - focusChangedAt) / (float) FOCUS_MS);
        return focused ? t : 1f - t;
    }
}
