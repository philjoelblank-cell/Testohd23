package de.testo.packmixer.phone.mc.voice;

import de.testo.packmixer.phone.FaceTimeService;
import de.testo.packmixer.phone.audio.VoiceBackend;
import de.testo.packmixer.phone.mc.PhoneClient;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;

/**
 * Simple Voice Chat plugin (entrypoint "voicechat" in fabric.mod.json). Only loaded by
 * Simple Voice Chat itself, so the mod starts fine without it.
 *
 * <p>The microphone is taken from Simple Voice Chat (same device, same settings, no second
 * microphone stream). During a call the frames also go to the FaceTime partner; nearby players
 * get silence instead, so nobody hears the same voice twice. The normal voice chat is
 * otherwise untouched.
 */
public final class PhoneVoicePlugin implements VoicechatPlugin {
    private volatile VoicechatApi api;
    private volatile boolean connected;
    private volatile de.maxhenkel.voicechat.api.VoicechatClientApi clientApi;

    @Override
    public String getPluginId() { return "testohd_styles_phone"; }

    @Override
    public void initialize(VoicechatApi api) {
        this.api = api;
        PhoneClient.setVoiceBackend(new VoiceBackend() {
            @Override public boolean isAvailable() { return PhoneVoicePlugin.this.api != null; }
            @Override public boolean isMicrophoneActive() { return connected; }
            @Override public boolean permitsSnapAudio() {
                var client = clientApi;
                try {
                    return connected && client != null && !client.isMuted() && !client.isDisabled() && !client.isDisconnected();
                } catch (RuntimeException | LinkageError incompatible) { return false; }
            }
            @Override public boolean snapMuted() {
                var client = clientApi;
                try {
                    return connected && client != null && client.isMuted() && !client.isDisabled() && !client.isDisconnected();
                } catch (RuntimeException | LinkageError incompatible) { return false; }
            }
            @Override public Codec newCodec() { return new SvcCodec(PhoneVoicePlugin.this.api); }
        });
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientSoundEvent.class, this::onMicrophone);
        registration.registerEvent(ClientVoicechatConnectionEvent.class, e -> {
            connected = false;
            clientApi = e.isConnected() ? e.getVoicechat() : null;
            connected = clientApi != null;
        });
    }

    private void onMicrophone(ClientSoundEvent event) {
        PhoneClient client = PhoneClient.get();
        if (client == null) return;
        FaceTimeService svc = client.service();
        if (svc == null) return;
        short[] pcm = event.getRawAudio();
        if (pcm == null) return;
        if (svc.snap != null && svc.snap.recorder.route(pcm, () -> {
            short[] zero = new short[pcm.length];
            event.setRawAudio(zero);
            if (event.isCancellable() && event.cancel()) return true;
            short[] sent = event.getRawAudio();
            if (sent == null || sent.length != zero.length) return false;
            for (short sample : sent) if (sample != 0) return false;
            return true;
        })) return;
        svc.onMicrophoneFrame(pcm.clone());
        if (svc.suppressProximityVoice()) event.setRawAudio(new short[pcm.length]);
    }

    /** Opus from Simple Voice Chat: 48 kHz mono, 20 ms frames. */
    private static final class SvcCodec implements VoiceBackend.Codec {
        private final OpusEncoder encoder;
        private final OpusDecoder decoder;

        SvcCodec(VoicechatApi api) {
            encoder = api.createEncoder();
            decoder = api.createDecoder();
        }

        @Override public byte[] encode(short[] pcm) { return encoder.encode(pcm); }
        @Override public short[] decode(byte[] opus) { return decoder.decode(opus); }

        @Override
        public void close() {
            encoder.close();
            decoder.close();
        }
    }
}
