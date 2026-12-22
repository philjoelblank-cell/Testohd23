package de.testo.packmixer.mixin;

import de.testo.packmixer.QuickReload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The last used font (or item picture) is remembered too. */
@Mixin(targets = "net.minecraft.client.gui.font.FontManager$CachedFontProvider")
public abstract class CachedFontMixin {
	@Shadow
	public abstract void invalidate();

	@Inject(method = "<init>", at = @At("TAIL"))
	private void testohd$remember(CallbackInfo ci) {
		QuickReload.onFontsKept(this, this::invalidate);
	}
}
