package de.philjoel.packmixer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.client.renderer.entity.state.EndCrystalRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Crystal Glow: the placed end crystal is drawn by CrystalGlow when it is on. */
@Mixin(EndCrystalRenderer.class)
public abstract class EndCrystalRendererMixin {
	@SuppressWarnings({"rawtypes", "unchecked"})
	@Redirect(method = "submit", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
	private void testo$crystalGlow(SubmitNodeCollector c, Model model, Object state, PoseStack pose, RenderType type, int light, int overlay,
			int outline, ModelFeatureRenderer.CrumblingOverlay crumbling) {
		if (state instanceof EndCrystalRenderState s && de.philjoel.packmixer.CrystalGlow.active()) {
			de.philjoel.packmixer.CrystalGlow.submit(s, pose, c, type, light, overlay, outline);
			return;
		}
		c.submitModel(model, state, pose, type, light, overlay, outline, crumbling);
	}
}
