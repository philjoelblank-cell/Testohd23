package de.testo.packmixer;

import net.minecraft.client.model.geom.ModelPart;

/** Model coordinates are 64 units per block, positive Y down, negative Z forward. */
final class TungRig {
	private final ModelPart hip, trunk, eyes, mouth, grip, bat;
	private final Limb left, right;

	private record Limb(ModelPart thigh, ModelPart shin, ModelPart foot, ModelPart arm, ModelPart elbow) {
		Limb(ModelPart hip, ModelPart trunk, String side) {
			this(hip.getChild("leg" + side), hip.getChild("leg" + side).getChild("shin" + side),
					hip.getChild("leg" + side).getChild("shin" + side).getChild("foot" + side),
					trunk.getChild("arm" + side), trunk.getChild("arm" + side).getChild("elbow" + side));
		}

		void pose(float height, float stride, float swing, float speed, float sit, float hop) {
			// Solve two equal segments for the ankle. Keep the sole horizontal through the whole stride.
			float lift = swing * swing * (3.4F + 2.4F * speed) * speed + hop * 3;
			float down = height - 3 - lift;
			float forward = stride * 9 * speed + sit * 20.6F;
			float bend = (float) Math.acos(Math.min(1, Math.hypot(down, forward) / 21));
			thigh.xRot = -(float) Math.atan2(forward, down) - bend;
			shin.xRot = 2 * bend;
			foot.xRot = -thigh.xRot - shin.xRot;
			arm.xRot = 0.11F + stride * speed * 0.50F - sit * 0.38F - hop * 0.35F;
			elbow.xRot = -0.29F - speed * 0.29F - sit * 0.92F;
		}
	}

	TungRig(ModelPart root) {
		hip = root.getChild("pet");
		trunk = hip.getChild("trunk");
		eyes = trunk.getChild("eyes");
		mouth = trunk.getChild("mouth");
		left = new Limb(hip, trunk, "L");
		right = new Limb(hip, trunk, "R");
		grip = left.elbow.getChild("grip");
		bat = grip.getChild("bat");
	}

	void apply(CosModels.State s) {
		float sit = s.sit * s.sit * (3 - 2 * s.sit);
		float speed = s.speed * (1 - sit);
		float wave = (float) Math.sin(s.walkPos);
		float stride = (float) Math.cos(s.walkPos);
		float breath = (float) Math.sin(s.t * 0.105F);
		float height = 23.78F + 0.12F * breath * (1 - speed) + speed * (1.35F * wave * wave - 2.45F);
		height += (2.8F - height) * sit;
		hip.y = -height;
		trunk.xRot = speed * 0.09F + (breath * 0.012F - sit * 0.12F) * (1 - sit);
		trunk.zRot = wave * speed * 0.033F;
		left.pose(height, stride, Math.max(0, -wave), speed, sit, s.hop);
		right.pose(height, -stride, Math.max(0, wave), speed, sit, s.hop);
		// Hold the club outward and lift it clear of the floor when resting.
		grip.xRot = -left.arm.xRot - left.elbow.xRot - trunk.xRot;
		bat.zRot = 0.58F + 0.24F * speed;
		bat.xRot = -0.62F - 0.77F * sit - 0.24F * speed + 0.055F * wave * speed;
		float blink = Math.max(0, 1 - Math.abs(s.t % 87 - 42) / 2.2F);
		eyes.yScale = 1 - 0.91F * blink;
		mouth.yScale = 1 + 2.2F * s.speech;
	}
}
