package de.testo.packmixer.mixin;

import de.testo.packmixer.phone.mc.PhoneClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class PhoneWorldMixin {
    @Inject(method="renderLevel", at=@At("RETURN"), require=1)
    private void testo$world(CallbackInfo ci) {
        PhoneClient.worldPass();
    }
}
