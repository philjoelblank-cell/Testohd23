package de.testo.packmixer.mixin;

import de.testo.packmixer.StillFigures;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The figures on the menu cards: the same figure as last time is not drawn again, its picture is still there. */
@Mixin(PictureInPictureRenderer.class)
public abstract class MenuFigureMixin {
	@Unique
	private GuiEntityRenderState testo$last;

	@Inject(method = "textureIsReadyToBlit", at = @At("HEAD"), cancellable = true)
	private void testo$ready(PictureInPictureRenderState state, CallbackInfoReturnable<Boolean> cir) {
		if (testo$last != null && state instanceof GuiEntityRenderState s && StillFigures.same(testo$last, s)) cir.setReturnValue(true);
	}

	@Inject(method = "prepare", at = @At("TAIL"))
	private void testo$remember(PictureInPictureRenderState state, GuiRenderState gui, FeatureRenderDispatcher features, int scale, CallbackInfo ci) {
		testo$last = state instanceof GuiEntityRenderState s && StillFigures.kept(s) ? s : null;
	}
}
