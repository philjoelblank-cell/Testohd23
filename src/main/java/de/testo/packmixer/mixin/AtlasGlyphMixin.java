package de.testo.packmixer.mixin;

import de.testo.packmixer.QuickReload;
import net.minecraft.client.gui.font.AtlasGlyphProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Pictures of items inside a text: remembered with their place in the atlas, which is another one after a reload. */
@Mixin(AtlasGlyphProvider.class)
public abstract class AtlasGlyphMixin {
	@Shadow
	@Final
	private Map<?, ?> wrapperCache;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void testohd$remember(CallbackInfo ci) {
		QuickReload.onFontsKept(this, () -> this.wrapperCache.clear());
	}
}
