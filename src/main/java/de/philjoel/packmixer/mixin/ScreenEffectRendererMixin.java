package de.philjoel.packmixer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.philjoel.packmixer.PackMixerConfig;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Low fire: moves the burning overlay down so you can see more. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
	@Inject(method = "renderFire", at = @At("HEAD"))
	private static void packmixer$lowFireStart(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
		pose.pushPose();
		if (PackMixerConfig.settings().lowFire) {
			pose.translate(0.0F, (float) -PackMixerConfig.settings().fireOffset, 0.0F);
		}
	}

	@Inject(method = "renderFire", at = @At("RETURN"))
	private static void packmixer$lowFireEnd(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
		pose.popPose();
	}

	/** Totem pop: size of the totem that flies over the screen (the three arguments of its scale call). */
	@ModifyArg(method = "renderItemActivationAnimation", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"), index = 0)
	private float packmixer$totemPopX(float v) {
		return v * (float) PackMixerConfig.settings().totemPopScale;
	}

	@ModifyArg(method = "renderItemActivationAnimation", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"), index = 1)
	private float packmixer$totemPopY(float v) {
		return v * (float) PackMixerConfig.settings().totemPopScale;
	}

	@ModifyArg(method = "renderItemActivationAnimation", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"), index = 2)
	private float packmixer$totemPopZ(float v) {
		return v * (float) PackMixerConfig.settings().totemPopScale;
	}
}
