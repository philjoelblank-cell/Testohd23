package de.philjoel.packmixer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Little 3D models (ghosts, crystals, wisps, hearts) flying around you. Their path is in world space (the same one
 * {@link CosmeticEffects} uses for the glowing trail behind them), always far enough from the body that they never
 * touch the skin, even with swinging arms.
 */
final class Auras3D {
	private static final int BRIGHT = 15728880;

	static boolean handles(String id) {
		return id.equals("orb_ghosts") || id.equals("orb_crystals") || id.equals("orb_wisps") || id.equals("orb_hearts");
	}

	static int count(String id) {
		return id.equals("orb_hearts") ? 5 : 4;
	}

	/** Offset of model i from the feet (world axes) at time t (ticks). */
	static double[] orbit(String id, int i, double t) {
		int n = count(id);
		double a = t * 0.06 + i * Math.PI * 2 / n;
		double y = 0.95 + Math.sin(a * 2 + i) * 0.35;
		double r = 1.12;
		return new double[]{Math.cos(a) * r, y, Math.sin(a) * r, a};
	}

	private static ItemStackRenderState model(Minecraft mc, String name) {
		ItemStack st = Ui.stack(Items.PAPER);
		if (st.isEmpty()) return null;
		st.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, name));
		ItemStackRenderState item = new ItemStackRenderState();
		mc.getItemModelResolver().updateForTopItem(item, st, ItemDisplayContext.FIXED, mc.level, null, 0);
		return item.isEmpty() ? null : item;
	}

	/**
	 * World offset from the feet -> the player's model space (as set up by the living entity renderer: turned by
	 * 180 - body yaw, mirrored on x and y, scaled by 15/16 and moved up 1.501).
	 */
	static float[] toModel(double wx, double wy, double wz, float bodyRot) {
		double th = Math.toRadians(-(180.0 - bodyRot));
		double c = Math.cos(th), s = Math.sin(th);
		double x = c * wx + s * wz, z = -s * wx + c * wz;
		double k = 0.9375;
		return new float[]{(float) (-x / k), (float) (-wy / k + 1.501), (float) (z / k)};
	}

	static void render(PoseStack pose, SubmitNodeCollector collector, AvatarRenderState state, PlayerModel model, Minecraft mc, String id, float t) {
		ItemStackRenderState item = model(mc, switch (id) {
			case "orb_ghosts" -> "orb_ghost";
			case "orb_crystals" -> "orb_crystal";
			case "orb_wisps" -> "orb_wisp";
			default -> "orb_heart";
		});
		if (item == null) return;
		for (int i = 0; i < count(id); i++) {
			double[] q = orbit(id, i, t);
			float[] m = toModel(q[0], q[1], q[2], state.bodyRot);
			pose.pushPose();
			pose.translate(m[0], m[1], m[2]);
			// world yaw a -> model yaw -a (the model space is mirrored); ghosts look where they fly
			float worldYaw = id.equals("orb_ghosts") ? (float) Math.toDegrees(q[3]) : t * 5F + i * 60F;
			pose.mulPose(Axis.YP.rotationDegrees(-worldYaw + (180F - state.bodyRot)));
			if (id.equals("orb_crystals")) pose.mulPose(Axis.XP.rotationDegrees(45F + t * 4F));
			pose.mulPose(Axis.XP.rotationDegrees(180F)); // models are upright in item space, the model space has y down
			float sc = id.equals("orb_ghosts") ? 0.8F : 0.65F;
			pose.scale(sc, sc, sc);
			item.submit(pose, collector, BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor);
			pose.popPose();
		}
	}

	private Auras3D() {
	}
}
