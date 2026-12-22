package de.testo.packmixer.mixin;

import de.testo.packmixer.Backdrop;
import de.testo.packmixer.Features;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import de.testo.packmixer.phone.mc.PhoneClient;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom: divides the field of view while the zoom key is held. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void packmixer$zoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
		float factor = Features.zoomFactor(partialTick);
		if (factor != 1f) {
			cir.setReturnValue(cir.getReturnValue() / factor);
		}
	}

	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void testo$beforeWorld(DeltaTracker delta, CallbackInfo ci) { PhoneClient.worldPass(delta, true); }

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void testo$afterWorld(DeltaTracker delta, CallbackInfo ci) { PhoneClient.worldPass(delta, false); }

	/** Behind the mod's menus the world is a still picture (see Backdrop). */
	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
	private boolean testo$stillWorld(boolean world) { return Backdrop.world(world); }

	@Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
	private void testo$noBlur(CallbackInfo ci) {
		if (!Backdrop.skipBlur()) return;
		Backdrop.capture();
		ci.cancel();
	}

	@Inject(method = "processBlurEffect", at = @At("TAIL"))
	private void testo$keepBackground(CallbackInfo ci) { Backdrop.capture(); }
}
