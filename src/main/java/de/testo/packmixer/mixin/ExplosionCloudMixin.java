package de.testo.packmixer.mixin;

import de.testo.packmixer.NoExplosions;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The smoke that follows an explosion. */
@Mixin(ClientLevel.class)
public abstract class ExplosionCloudMixin {
	@Inject(method = "trackExplosionEffects", at = @At("HEAD"), cancellable = true)
	private void testohd$noExplosionCloud(CallbackInfo ci) {
		if (NoExplosions.hideCloud()) ci.cancel();
	}
}
