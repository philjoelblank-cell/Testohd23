package de.testo.packmixer.mixin;

import de.testo.packmixer.LowParticles;
import de.testo.packmixer.NoExplosions;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Particles you don't want to see aren't made at all: explosions, a part of totems, wind charges ... */
@Mixin(ParticleEngine.class)
public abstract class ExplosionParticleMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void testohd$noExplosions(ParticleOptions options, double x, double y, double z, double dx, double dy, double dz, CallbackInfoReturnable<Particle> cir) {
		if (NoExplosions.hide(options) || LowParticles.hide(options)) cir.setReturnValue(null);
	}
}
