package de.testo.packmixer.mixin;

import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** When the loading screen started to appear and to fade out (-1 = not yet). */
@Mixin(LoadingOverlay.class)
public interface LoadingOverlayAccessor {
	@Accessor("fadeInStart")
	long testohd$fadeInStart();

	@Accessor("fadeInStart")
	void testohd$fadeInStart(long time);

	@Accessor("fadeOutStart")
	long testohd$fadeOutStart();

	@Accessor("fadeOutStart")
	void testohd$fadeOutStart(long time);
}
