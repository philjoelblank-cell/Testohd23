package de.testo.packmixer;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

/** "Keine Explosions-Partikel": crystals, TNT, anchors, beds and creepers explode without anything in your view. Sound and damage stay. */
public final class NoExplosions {
	/** Test only: explosion pictures / clouds of smoke that came by and those that were hidden. */
	static int seen, hidden, cloudsSeen, cloudsHidden;

	public static boolean hide(ParticleOptions p) {
		if (p.getType() != ParticleTypes.EXPLOSION && p.getType() != ParticleTypes.EXPLOSION_EMITTER) return false;
		seen++;
		if (!PackMixerConfig.settings().noExplosions) return false;
		hidden++;
		return true;
	}

	/** The smoke and dust that fly around after the bang. */
	public static boolean hideCloud() {
		cloudsSeen++;
		if (!PackMixerConfig.settings().noExplosions) return false;
		cloudsHidden++;
		return true;
	}

	private NoExplosions() {
	}
}
