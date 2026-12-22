package de.testo.packmixer.mixin;

import de.testo.packmixer.Backdrop;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Behind the mod's menus the world is a still picture (see Backdrop): it is neither collected nor drawn. */
@Mixin(GameRenderer.class)
public abstract class StillWorldMixin {
	@ModifyVariable(method = "extract", at = @At("STORE"), ordinal = 2)
	private boolean testo$collectWorld(boolean world) { return Backdrop.world(world); }

	@ModifyVariable(method = "render", at = @At("STORE"), ordinal = 2)
	private boolean testo$drawWorld(boolean world) { return world && !Backdrop.isShown(); }

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlobalSettingsUniform;update*"))
	private void testo$picture(CallbackInfo ci) { Backdrop.paint(); }

	@Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
	private void testo$noBlur(CallbackInfo ci) {
		if (!Backdrop.skipBlur()) return;
		Backdrop.capture();
		ci.cancel();
	}

	@Inject(method = "processBlurEffect", at = @At("TAIL"))
	private void testo$keepBackground(CallbackInfo ci) { Backdrop.capture(); }
}
