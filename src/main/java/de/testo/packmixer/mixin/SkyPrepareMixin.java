package de.testo.packmixer.mixin;

import de.testo.packmixer.LiveSky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The live sky makes its pictures before the world is drawn (26.3: not possible while the sky itself is drawn). */
@Mixin(GameRenderer.class)
public abstract class SkyPrepareMixin {
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void testohd$sky(CallbackInfo ci) {
		LiveSky.prepare(Minecraft.getInstance());
	}
}
