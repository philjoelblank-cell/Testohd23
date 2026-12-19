package de.testo.packmixer.phone.audio;

/**
 * Bridge to Simple Voice Chat. The Fabric module provides the real implementation when the
 * voicechat mod is loaded; without it the phone uses its built-in audio path.
 */
public interface VoiceBackend {
    /** Simple Voice Chat is installed and its API is ready. */
    boolean isAvailable();

    /** Microphone frames only arrive while Simple Voice Chat is connected to a voice server. */
    boolean isMicrophoneActive();

    /** Whether the optional adapter can provide non-muted voice chat samples. */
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
