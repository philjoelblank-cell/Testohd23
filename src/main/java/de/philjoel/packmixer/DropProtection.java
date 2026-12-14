package de.philjoel.packmixer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Drop protection: valuable items are not thrown away by accident. The drop key needs a second press within a second
 * ("confirm" mode) or does nothing at all for them ("block" mode). Works in the hotbar and in inventories (Q over a slot).
 */
public final class DropProtection {
	private static long armedAt;
	private static ItemStack armedFor = ItemStack.EMPTY;
	private static long lastNotice;

	private DropProtection() {
	}

	private static boolean releasedSinceArm = true;

	/** Start of every client tick, before Minecraft handles the drop key (hotbar, no screen open). */
	private static long lastNoDropHint;

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.gui.screen() != null) return;
		if (!mc.options.keyDrop.isDown()) releasedSinceArm = true;
		var key = (de.philjoel.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop;
		if (key.packmixer$getClickCount() <= 0) return;
		if (PackMixerConfig.settings().noHotbarDrop) { // No Hotbar Dropping: Q does nothing here, the inventory still can
			key.packmixer$setClickCount(0);
			long now = System.currentTimeMillis();
			if (now - lastNoDropHint > 3000 && !mc.player.getMainHandItem().isEmpty()) {
				lastNoDropHint = now;
				mc.player.displayClientMessage(Component.translatable("packmixer.no_hotbar_drop.blocked").withStyle(ChatFormatting.GRAY), true);
			}
			return;
		}
		if (allow(mc.player.getMainHandItem())) return;
		key.packmixer$setClickCount(0); // swallowed: the item stays in the hand
	}

	/** Inventories: the drop key over a slot, and clicking outside the window with an item on the cursor. */
	public static void register() {
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs)) return;
			var acc = (de.philjoel.packmixer.mixin.ContainerScreenAccessor) cs;
			net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.allowKeyPress(screen).register((sc, event) -> {
				if (!PackMixerConfig.settings().dropInventory) return true; // switched off: only the hotbar is protected
				// closing the inventory with a protected item on the cursor would throw it out: not allowed
				boolean closing = event.isEscape() || client.options.keyInventory.matches(event);
				if (closing && isProtectedForInventory(cs.getMenu().getCarried())) {
					Ui.actionBar(Component.translatable("packmixer.drop.put_down", cs.getMenu().getCarried().getHoverName()).withStyle(ChatFormatting.GOLD));
					return false;
				}
				if (!client.options.keyDrop.matches(event)) return true;
				var slot = acc.packmixer$hoveredSlot();
				return slot == null || !slot.hasItem() || allow(slot.getItem());
			});
			net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.afterKeyRelease(screen).register((sc, event) -> {
				if (client.options.keyDrop.matches(event)) releasedSinceArm = true;
			});
			net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register((sc, event) -> {
				ItemStack carried = cs.getMenu().getCarried();
				if (carried.isEmpty() || !PackMixerConfig.settings().dropInventory) return true;
				int l = acc.packmixer$leftPos(), t = acc.packmixer$topPos();
				boolean outside = event.x() < l || event.y() < t || event.x() >= l + acc.packmixer$imageWidth() || event.y() >= t + acc.packmixer$imageHeight();
				if (!outside) return true;
				releasedSinceArm = true; // every click is a new press
				return allow(carried);
			});
		});
	}

	/**
	 * Decides one drop attempt of this item.
	 * @return true if it may be dropped now
	 */
	public static boolean allow(ItemStack stack) {
		if (!isProtected(stack)) return true;
		Minecraft mc = Minecraft.getInstance();
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		long now = System.currentTimeMillis();
		// items you picked yourself can't be dropped at all; the valuable / enchanted ones follow the mode
		boolean block = "BLOCK".equals(s.dropMode) || DurabilityGuard.listed(stack, s.dropProtectedItems);
		if (!block && releasedSinceArm && now - armedAt < 1000 && ItemStack.isSameItemSameComponents(armedFor, stack)) {
			armedAt = 0;
			armedFor = ItemStack.EMPTY;
			return true;
		}
		armedAt = now;
		armedFor = stack.copy();
		releasedSinceArm = false;
		if (now - lastNotice > 400 && mc.player != null) {
			lastNotice = now;
			String key = block ? "packmixer.drop.blocked" : "packmixer.drop.confirm";
			Ui.actionBar(Component.translatable(key, stack.getHoverName(),
					mc.options.keyDrop.getTranslatedKeyMessage()).withStyle(ChatFormatting.GOLD));
		}
		return false;
	}

	/** True for items that may not leave your inventory by throwing (chests, ender chests and shulkers are fine). */
	static boolean isProtectedForInventory(ItemStack stack) {
		return stack != null && !stack.isEmpty() && isProtected(stack);
	}

	/** Lock icon on the item: kept by Drop Protection (only where you could drop it, not in creative). */
	public static boolean showLock(ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && PackMixerConfig.settings().dropLockIcon && isProtected(stack);
	}

	public static boolean isProtected(ItemStack stack) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (!s.dropProtection || stack == null || stack.isEmpty()) return false;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.isCreative()) return false;
		if (DurabilityGuard.listed(stack, s.dropProtectedItems)) return true;
		if (s.dropProtectEnchanted && stack.isEnchanted()) return true;
		if (s.dropProtectValuable) {
			String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
			if (id.startsWith("netherite_") || id.startsWith("diamond_") && !id.equals("diamond_horse_armor")) return true;
			if (id.endsWith("shulker_box")) return true;
			if (stack.is(Items.TOTEM_OF_UNDYING) || stack.is(Items.MACE) || stack.is(Items.ELYTRA) || stack.is(Items.TRIDENT)
					|| stack.is(Items.ENCHANTED_GOLDEN_APPLE) || stack.is(Items.NETHER_STAR) || stack.is(Items.BEACON)
					|| stack.is(Items.HEAVY_CORE) || stack.is(Items.DRAGON_EGG) || stack.is(Items.END_CRYSTAL) && stack.getCount() > 16)
				return true;
		}
		return false;
	}
}
