package de.philjoel.packmixer.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Drop protection: pending presses of the drop key. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
	@Accessor("clickCount")
	int packmixer$getClickCount();

	@Accessor("clickCount")
	void packmixer$setClickCount(int count);
}
