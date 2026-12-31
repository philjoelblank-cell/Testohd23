package de.testo.packmixer.mixin;

import de.testo.packmixer.GlintSize;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The glint on items (scale 8; armour and 3D models have other scales and stay as they are) in its normal size. */
@Mixin(TextureTransform.class)
public abstract class GlintSizeMixin {
	@Inject(method = "setupGlintTexturing", at = @At("RETURN"))
	private static void testohd$glintSize(float scale, CallbackInfoReturnable<Matrix4f> cir) {
		if (scale == 8.0F) GlintSize.fix(cir.getReturnValue());
	}
}
