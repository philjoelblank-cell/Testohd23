package de.testo.packmixer.mixin;

import de.testo.packmixer.Backdrop;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.objectweb.asm.Opcodes;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Behind the mod's menus the world is a still picture (see Backdrop): it is neither collected nor drawn. */
@Mixin(GameRenderer.class)
public abstract class StillWorldMixin {
	@Shadow
	@Final
	private GameRenderState gameRenderState;

	@Inject(method = "extract", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/state/GameRenderState;shouldRenderLevel:Z", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
	private void testo$collectWorld(CallbackInfo ci) { gameRenderState.shouldRenderLevel = Backdrop.world(gameRenderState.shouldRenderLevel); }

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
