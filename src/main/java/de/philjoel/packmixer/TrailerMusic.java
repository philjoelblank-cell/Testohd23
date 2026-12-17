package de.philjoel.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * The chill music under the trailer (our own track, made for the mod). Plays on the "UI" sound channel, so it is
 * heard even with game music off and keeps playing while the game is paused; fades in and out with the trailer.
 */
final class TrailerMusic extends AbstractTickableSoundInstance {
	static final SoundEvent EVENT = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "trailer_music"));
	/** How loud it should be now (0..1 of the full volume). */
	private float target;

	private TrailerMusic() {
		super(EVENT, SoundSource.UI, RandomSource.create());
		this.looping = true; // plays on while a point waits for "Next"
		this.attenuation = SoundInstance.Attenuation.NONE;
		this.relative = true;
		this.volume = 0.001f;
	}

	/** Starts the music (the game's own music stops for the trailer); null if it can't play. */
	static TrailerMusic start() {
		try {
			Minecraft mc = Minecraft.getInstance();
			mc.getMusicManager().stopPlaying();
			TrailerMusic m = new TrailerMusic();
			mc.getSoundManager().play(m);
			return m;
		} catch (Throwable e) {
			PackMixerClient.LOGGER.warn("Trailer music could not play", e);
			return null;
		}
	}

	/** Fade: 0 = silent, 1 = full. */
	void volume(float v) {
		target = Math.max(0, Math.min(1, v)) * 0.75f;
	}

	void end() {
		try {
			Minecraft.getInstance().getSoundManager().stop(this);
		} catch (Throwable ignored) {
		}
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		volume += (target - volume) * 0.4f;
		if (volume < 0.001f) volume = 0.001f;
	}
}
