package de.testo.packmixer.mixin;

import de.testo.packmixer.Backdrop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The mod's menus: the blurred world behind them is a still picture. */
@Mixin(Screen.class)
public abstract class ScreenBackdropMixin {
	@Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
	private void testo$still(GuiGraphics g, CallbackInfo ci) {
		if (Backdrop.background((Screen) (Object) this, g, Minecraft.getInstance().options.getMenuBackgroundBlurriness() >= 1)) ci.cancel();
	}
}
