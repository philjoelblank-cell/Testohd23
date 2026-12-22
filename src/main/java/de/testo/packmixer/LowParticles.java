package de.testo.packmixer;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;

/** "Weniger Partikel": of totems, wind charges, crits and potions only a chosen part is shown, evenly spread. */
public final class LowParticles {
	static final int TOTEM = 0, WIND = 1, CRIT = 2, POTION = 3;
	private static final float[] turn = new float[4];
	/** Test only: particles that came by and that were left out, per kind. */
	static final int[] seen = new int[4], hidden = new int[4];

	private static int kind(ParticleType<?> t) {
		if (t == ParticleTypes.TOTEM_OF_UNDYING) return TOTEM;
		if (t == ParticleTypes.GUST || t == ParticleTypes.SMALL_GUST || t == ParticleTypes.GUST_EMITTER_LARGE || t == ParticleTypes.GUST_EMITTER_SMALL) return WIND;
		if (t == ParticleTypes.CRIT || t == ParticleTypes.ENCHANTED_HIT) return CRIT;
		if (t == ParticleTypes.ENTITY_EFFECT || t == ParticleTypes.EFFECT || t == ParticleTypes.INSTANT_EFFECT) return POTION;
		return -1;
	}

	static int percent(PackMixerConfig.Settings s, int kind) {
		return switch (kind) {
			case TOTEM -> s.lowTotemParticles;
			case WIND -> s.lowWindParticles;
			case CRIT -> s.lowCritParticles;
			default -> s.lowPotionParticles;
		};
	}

	public static boolean hide(ParticleOptions p) {
		int k = kind(p.getType());
		if (k < 0) return false;
		seen[k]++;
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (!s.lowParticles) return false;
		int percent = percent(s, k);
		// the invisible source of the gusts has to stay, or none at all would come
		boolean source = p.getType() == ParticleTypes.GUST_EMITTER_LARGE || p.getType() == ParticleTypes.GUST_EMITTER_SMALL;
		if (source ? percent > 0 : keep(k, percent)) return false;
		hidden[k]++;
		return true;
	}

	private static boolean keep(int k, int percent) {
		turn[k] += percent / 100f;
		if (turn[k] < 0.9999f) return false;
		turn[k] = Math.max(0, turn[k] - 1);
		return true;
	}

	private LowParticles() {
	}
}
