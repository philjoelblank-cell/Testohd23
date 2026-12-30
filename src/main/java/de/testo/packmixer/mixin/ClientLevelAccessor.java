package de.testo.packmixer.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The lightning flash of the sky (a few ticks after every lightning), for the weather of the Testo skies. */
@Mixin(ClientLevel.class)
public interface ClientLevelAccessor {
	@Accessor("skyFlashTime")
	int testo$skyFlashTime();
}
