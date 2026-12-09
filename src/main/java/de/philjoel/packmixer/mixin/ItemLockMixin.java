package de.philjoel.packmixer.mixin;

import de.philjoel.packmixer.DropProtection;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A small lock in the bottom right corner of items that Drop Protection keeps (hotbar and inventories). */
@Mixin(GuiGraphicsExtractor.class)
public abstract class ItemLockMixin {
	@Inject(method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At("TAIL"))
	private void packmixer$lock(Font font, ItemStack stack, int x, int y, String text, CallbackInfo ci) {
		if (!DropProtection.showLock(stack)) return;
		GuiGraphicsExtractor g = (GuiGraphicsExtractor) (Object) this;
		g.nextStratum(); // over the item
		int lx = x + 11, ly = y + 9;
		// shackle
		g.fill(lx + 1, ly, lx + 5, ly + 1, 0xFF2A2638);
		g.fill(lx, ly + 1, lx + 1, ly + 3, 0xFF2A2638);
		g.fill(lx + 5, ly + 1, lx + 6, ly + 3, 0xFF2A2638);
		g.fill(lx + 1, ly + 1, lx + 2, ly + 3, 0xFFE8E8F0);
		g.fill(lx + 4, ly + 1, lx + 5, ly + 3, 0xFFE8E8F0);
		g.fill(lx + 2, ly + 1, lx + 4, ly + 2, 0xFFE8E8F0);
		// body
		g.fill(lx - 1, ly + 3, lx + 7, ly + 8, 0xFF2A2638);
		g.fill(lx, ly + 4, lx + 6, ly + 7, 0xFFFFD25A);
		g.fill(lx, ly + 4, lx + 6, ly + 5, 0xFFFFE89A);
		g.fill(lx + 2, ly + 5, lx + 4, ly + 7, 0xFF6B4A10);
	}
}
