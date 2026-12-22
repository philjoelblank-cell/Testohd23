package de.testo.packmixer.mixin;

import de.testo.packmixer.QuickReload;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Minecraft 26.3 builds all shaders again on every reload; they stay as they are when only textures change (older versions: nothing to do here). */
@Mixin(ShaderManager.class)
public abstract class ShaderManagerMixin {
	@Inject(method = "reload", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void testohd$keepShaders(PreparableReloadListener.SharedState state, Executor prepare, PreparableReloadListener.PreparationBarrier barrier, Executor apply,
			CallbackInfoReturnable<CompletableFuture<Void>> cir) {
		if (QuickReload.keepShaders()) cir.setReturnValue(barrier.wait((Object) null).thenRun(() -> { }));
	}
}
