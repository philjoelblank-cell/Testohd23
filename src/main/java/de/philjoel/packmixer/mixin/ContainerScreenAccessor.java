package de.philjoel.packmixer.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Drop protection in inventories: the slot under the mouse and the window's area. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("hoveredSlot")
	Slot packmixer$hoveredSlot();

	@Accessor("leftPos")
	int packmixer$leftPos();

	@Accessor("topPos")
	int packmixer$topPos();

	@Accessor("imageWidth")
	int packmixer$imageWidth();

	@Accessor("imageHeight")
	int packmixer$imageHeight();
}
