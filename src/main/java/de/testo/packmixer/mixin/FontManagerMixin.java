package de.testo.packmixer.mixin;

import de.testo.packmixer.QuickReload;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Fonts are by far the slowest part of a reload; they stay as they are when this mod only puts in textures. */
@Mixin(FontManager.class)
public abstract class FontManagerMixin {
	@Inject(method = "reload", at = @At("HEAD"), cancellable = true)
	private void testohd$keepFonts(PreparableReloadListener.SharedState state, Executor prepare, PreparableReloadListener.PreparationBarrier barrier, Executor apply,
			CallbackInfoReturnable<CompletableFuture<Void>> cir) {
		if (QuickReload.keepFonts()) cir.setReturnValue(barrier.wait((Object) null).thenRunAsync(QuickReload::fontsKept, apply));
	}
}
