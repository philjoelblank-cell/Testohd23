package de.philjoel.packmixer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;

/**
 * How dropped items look on the ground. Modes: VANILLA (bobbing and turning), STILL (no movement), FACE (turned
 * towards you), FACE_2D (a flat picture that always faces you), FLAT (lying flat on the ground). Plus a size.
 */
public final class LootStyle {
	private static ItemEntityRenderState state;
	private static CameraRenderState camera;

	private LootStyle() {
	}

	static boolean changed() {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		return !"VANILLA".equals(s.lootMode) || Math.abs(s.lootScale - 1) > 0.001;
	}

	/** Item of each dropped-item picture this frame (filled while the game collects what to draw). */
	private static final java.util.Map<Object, String> ITEM = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	public static void remember(Object state, net.minecraft.world.item.ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		ITEM.put(state, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
	}

	/** False when only some items should get the look and this is not one of them. */
	private static boolean chosen(Object state) {
		java.util.List<String> only = PackMixerConfig.settings().lootItems;
		if (only == null || only.isEmpty()) return true;
		return listed(state, only);
	}

	/** True when this dropped item is in the list (ids, * allowed). */
	private static boolean listed(Object state, java.util.List<String> only) {
		if (only == null || only.isEmpty()) return false;
		String id = ITEM.get(state);
		if (id == null) return only == PackMixerConfig.settings().lootItems; // unknown: the look yes, bigger no
		for (String raw : only) {
			String p = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
			if (p.isEmpty()) continue;
			if (!p.contains(":")) p = "minecraft:" + p;
			if (DurabilityGuard.matches(id, p)) return true;
		}
		return false;
	}

	public static void begin(ItemEntityRenderState s, CameraRenderState c) {
		state = s;
		camera = c;
	}

	/**
	 * Replaces the bob / spin that Minecraft has just put on the pose (only when something is changed).
	 * Called right before the item is drawn, inside Minecraft's own push / pop.
	 */
	public static void apply(PoseStack pose, AABB box) {
		if (state == null) return;
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		boolean look = changed() && chosen(state);
		boolean big = listed(state, s.lootBigItems); // items that are drawn bigger (an elytra, a totem ...)
		if (!look && !big) return;
		String mode = look ? s.lootMode : "VANILLA";
		float scale = (look ? (float) Mth.clamp(s.lootScale, 0.25, 3.0) : 1f) * (big ? (float) Mth.clamp(s.lootBigScale, 1.0, 4.0) : 1f);
		// the bottom of the (scaled) item stays on the ground; the bobbing is not made bigger
		float lift = -(float) box.minY * scale + 0.0625F;
		float bob = Mth.sin(state.ageInTicks / 10.0F + state.bobOffset) * 0.1F + 0.1F;
		boolean thin = box.maxZ - box.minZ < 0.2; // a normal item, not a block
		// back to where the entity is (Minecraft pushed once before moving it)
		pose.popPose();
		pose.pushPose();
		switch (mode) {
			case "STILL" -> {
				pose.translate(0.0F, lift, 0.0F);
				pose.mulPose(Axis.YP.rotation(state.bobOffset));
			}
			case "FACE" -> {
				pose.translate(0.0F, bob + lift, 0.0F);
				pose.mulPose(Axis.YP.rotation(towardsCamera()));
			}
			case "FACE_2D" -> {
				pose.translate(0.0F, 0.15F + lift, 0.0F);
				if (camera != null) pose.mulPose(new Quaternionf(camera.orientation));
				pose.mulPose(Axis.YP.rotationDegrees(180.0F));
				pose.scale(1.0F, 1.0F, 0.02F); // paper thin
			}
			case "FLAT" -> {
				if (thin) {
					pose.translate(0.0F, 0.02F * scale, 0.0F);
					pose.mulPose(Axis.YP.rotation(state.bobOffset));
					pose.mulPose(Axis.XP.rotationDegrees(90.0F));
				} else { // blocks stand on the ground, without bobbing
					pose.translate(0.0F, lift, 0.0F);
					pose.mulPose(Axis.YP.rotation(state.bobOffset));
				}
			}
			default -> { // vanilla movement, only the size changes
				pose.translate(0.0F, bob + lift, 0.0F);
				pose.mulPose(Axis.YP.rotation(net.minecraft.world.entity.item.ItemEntity.getSpin(state.ageInTicks, state.bobOffset)));
			}
		}
		pose.scale(scale, scale, scale);
	}

	/** Turn (around the up axis) that points the item's face at the camera. */
	private static float towardsCamera() {
		if (camera == null) return 0;
		double dx = camera.pos.x - state.x, dz = camera.pos.z - state.z;
		return (float) Math.atan2(dx, dz);
	}
}
