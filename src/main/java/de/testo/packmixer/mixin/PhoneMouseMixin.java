package de.testo.packmixer.mixin;

import de.testo.packmixer.phone.mc.PhoneClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class PhoneMouseMixin {
    @Inject(method = "onScroll", require = 0, at = @At("HEAD"), cancellable = true)
    private void testo$cameraZoom(long window,double x,double y,CallbackInfo ci){
        if(PhoneClient.cameraZoom(y))ci.cancel();
    }
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void testo$cameraButton(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (action != 1) return;
        if (button.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && PhoneClient.cameraInput(0)) ci.cancel();
        else if (button.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && PhoneClient.cameraInput(1)) ci.cancel();
    }
}
