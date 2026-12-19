package de.testo.packmixer.phone.audio;

/**
 * Bridge to Simple Voice Chat. The Fabric module provides the real implementation when the
 * voicechat mod is loaded; without it {@link #NONE} is used and calls are disabled.
 */
public interface VoiceBackend {
    /** Simple Voice Chat is installed and its API is ready. */
    boolean isAvailable();

    /** Microphone frames only arrive while Simple Voice Chat is connected to a voice server. */
    boolean isMicrophoneActive();

    /** Always refuse recording unless the active voice adapter can verify its state. */
    default boolean permitsSnapAudio() { return false; }

    /** Only true for a connected, locally muted client. */
    default boolean snapMuted() { return false; }

    /** Opus codec from Simple Voice Chat: 48 kHz mono, 960-sample (20 ms) frames. */
    Codec newCodec();

    interface Codec {
        byte[] encode(short[] pcm);
        short[] decode(byte[] opus);
        void close();
    }

    VoiceBackend NONE = new VoiceBackend() {
        @Override public boolean isAvailable() { return false; }
        @Override public boolean isMicrophoneActive() { return false; }
        @Override public Codec newCodec() { throw new IllegalStateException("Simple Voice Chat fehlt"); }
    };
}
