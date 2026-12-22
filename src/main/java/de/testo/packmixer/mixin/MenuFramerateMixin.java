package de.testo.packmixer.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import de.testo.packmixer.Backdrop;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Without a world Minecraft holds every menu at 60 fps; the mod's menus use the limit from your video settings. */
@Mixin(FramerateLimitTracker.class)
public abstract class MenuFramerateMixin {
	@Shadow
	private int framerateLimit;

	@Shadow
	public abstract FramerateLimitTracker.FramerateThrottleReason getThrottleReason();

	@Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
	private void testo$menuLimit(CallbackInfoReturnable<Integer> cir) {
		if (Minecraft.getInstance().gui.screen() instanceof Backdrop.Still && getThrottleReason() == FramerateLimitTracker.FramerateThrottleReason.OUT_OF_LEVEL_MENU)
			cir.setReturnValue(framerateLimit);
	}
}
