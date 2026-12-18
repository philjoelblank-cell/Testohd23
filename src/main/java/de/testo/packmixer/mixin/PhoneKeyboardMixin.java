package de.testo.packmixer.mixin;

import de.testo.packmixer.phone.mc.PhoneClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class PhoneKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void testo$cameraKey(long window, int action, KeyEvent key, CallbackInfo ci) {
        if (action == 1 && key.isEscape() && PhoneClient.cameraInput(1)) ci.cancel();
    }
}
