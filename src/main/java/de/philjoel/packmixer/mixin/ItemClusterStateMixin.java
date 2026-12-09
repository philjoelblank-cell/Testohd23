package de.philjoel.packmixer.mixin;

import de.philjoel.packmixer.LootStyle;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers which item a dropped item is (for "Dropped Items: only these items"). */
@Mixin(ItemClusterRenderState.class)
public abstract class ItemClusterStateMixin {
	@Inject(method = "extractItemGroupRenderState", at = @At("HEAD"))
	private void packmixer$rememberItem(Entity entity, ItemStack stack, ItemModelResolver resolver, CallbackInfo ci) {
		LootStyle.remember(this, stack);
	}
}
