package de.philjoel.packmixer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Pets: a little companion that follows you (and the pets of other mod users follow them). Each pet is simulated
 * here (it trots after you, turns where it goes, sits down when you stand still) and shown through an invisible
 * marker armor stand that exists only on your client: the game then draws the pet's name above it like any name
 * tag, and {@link PetLayer} draws the 3D model at the stand. The server never knows about it.
 */
final class Pets {
	static final List<String> IDS = List.of("pet_dog", "pet_cat", "pet_fox", "pet_wolf", "pet_dragon", "pet_rabbit");
	/** Size in the world and the model's height (pixels) for the name above it. */
	private static final Map<String, float[]> LOOK = Map.of(
			"pet_dog", new float[]{1.0F, 13.9F}, "pet_cat", new float[]{0.95F, 13.0F}, "pet_fox", new float[]{1.0F, 15.5F},
			"pet_wolf", new float[]{0.85F, 19.5F}, "pet_dragon", new float[]{1.0F, 13.2F}, "pet_rabbit", new float[]{0.9F, 15.4F});
	private static final int MAX_NAME = 16;

	static final class Pet {
		final UUID owner;
		String id = "", name = "";
		ArmorStand stand;
		ClientLevel level;
		double x, y, z, vx, vy, vz;
		float yaw, yawO, walk, walkO, speed, speedO, sit, sitO;
		int still;
		boolean placed;
		/** Which way the owner last walked (yaw, radians): the pet keeps to the left of that, so it does not run
		 * round you when you only look around, and you can turn and look at it. */
		double heading = Double.NaN;
		/** Running after the owner (only when it got too far away – like a real dog, not glued to you). */
		boolean chasing;
		/** Sniffing around while you stand: a spot near you it strolls to. */
		double roamX = Double.NaN, roamZ = Double.NaN;
		int roamWait = 40;
		final java.util.Random rnd;

		Pet(UUID owner) {
			this.rnd = new java.util.Random(owner.getLeastSignificantBits() ^ System.nanoTime());
			this.owner = owner;
		}

		boolean flies() {
			return id.equals("pet_dragon");
		}

		float scale() {
			float[] l = LOOK.get(id);
			return l == null ? 0.9F : l[0];
		}

		/** Where the stand (and so the name) is above the pet's feet: the name sits a bit above the model. */
		float lift() {
			float[] l = LOOK.get(id);
			float top = (l == null ? 14F : l[1]) / 16F * scale();
			return Math.max(0.1F, top - 0.2F);
		}

		CosModels.State anim(float pt, float age) {
			CosModels.State s = new CosModels.State();
			s.t = age;
			s.speed = speedO + (speed - speedO) * pt;
			s.flap = s.speed;
			s.walkPos = walkO + (walk - walkO) * pt;
			s.sit = sitO + (sit - sitO) * pt;
			return s;
		}
	}

	private static final Map<UUID, Pet> PETS = new HashMap<>();
	private static int nextId = -7_300_000;

	/** {id, name} of the pet a player has, or null. */
	static String[] of(UUID uuid) {
		Minecraft mc = Minecraft.getInstance();
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (mc.player != null && mc.player.getUUID().equals(uuid)) {
			if (!s.cosmeticsEnabled) return null;
			String id = Cosmetics.Slot.PET.get();
			return id.isEmpty() ? null : new String[]{id, name(id)};
		}
		if (!s.showOthersCosmetics) return null;
		return CosmeticSync.pet(uuid);
	}

	/** The name you gave this pet ("" = none yet). */
	static String name(String id) {
		java.util.Map<String, String> m = PackMixerConfig.settings().petNames;
		return m == null || id == null ? "" : clean(m.getOrDefault(id, ""));
	}

	static void setName(String id, String name) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (s.petNames == null) s.petNames = new java.util.HashMap<>();
		String n = clean(name);
		if (n.isEmpty()) s.petNames.remove(id);
		else s.petNames.put(id, n);
		PackMixerConfig.saveSettings();
	}

	/** Names: printable characters only, no formatting codes, at most 16. */
	static String clean(String name) {
		if (name == null) return "";
		StringBuilder b = new StringBuilder();
		name.codePoints().filter(c -> c >= 32 && c != 127 && c != '§' && c != ';' && !Character.isISOControl(c)).limit(MAX_NAME).forEach(b::appendCodePoint);
		return b.toString().trim();
	}

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			PETS.clear();
			return;
		}
		Set<UUID> seen = new HashSet<>();
		for (AbstractClientPlayer p : level.players()) {
			if (p.isSpectator()) continue;
			String[] info = of(p.getUUID());
			if (info == null || !IDS.contains(info[0])) continue;
			seen.add(p.getUUID());
			Pet pet = PETS.computeIfAbsent(p.getUUID(), Pet::new);
			if (!pet.id.equals(info[0])) {
				pet.id = info[0];
				pet.placed = false;
			}
			pet.name = info[1].isEmpty() ? Component.translatable("packmixer.hat." + info[0]).getString() : info[1];
			try {
				step(pet, p, level);
				show(pet, level);
			} catch (Throwable e) {
				PackMixerClient.LOGGER.warn("pet failed", e);
				seen.remove(p.getUUID());
			}
		}
		for (Iterator<Map.Entry<UUID, Pet>> it = PETS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Pet> e = it.next();
			if (!seen.contains(e.getKey())) {
				remove(e.getValue());
				it.remove();
			}
		}
	}

	/** Following like a real pet: stays a few blocks away, only runs after you when you get too far, catches up
	 * faster the farther you are, strolls around and sits down when you stand still. */
	private static final double NEAR = 1.3, COMFY = 2.4, FAR = 3.8;

	private static void step(Pet pet, AbstractClientPlayer owner, ClientLevel level) {
		pet.yawO = pet.yaw;
		pet.walkO = pet.walk;
		pet.speedO = pet.speed;
		pet.sitO = pet.sit;
		double mdx = owner.getX() - owner.xo, mdz = owner.getZ() - owner.zo;
		double ownerSpeed = Math.hypot(mdx, mdz);
		if (ownerSpeed > 0.03) pet.heading = Math.atan2(-mdx, mdz);
		else if (Double.isNaN(pet.heading) || !pet.placed) pet.heading = Math.toRadians(owner.getYRot());
		double yr = pet.heading;
		double fx = -Math.sin(yr), fz = Math.cos(yr);    // where the owner walks
		double lx = fz, lz = -fx;                        // the owner's left
		double ox = owner.getX(), oz = owner.getZ();
		double ty = pet.flies() ? owner.getY() + 1.4 : owner.getY();
		if (!pet.placed || pet.level != level || dist2(pet.x, pet.z, ox, oz) > 20 * 20 || Math.abs(pet.y - ty) > 10) {
			double px = ox + lx * 1.6 - fx * 1.4, pz = oz + lz * 1.6 - fz * 1.4; // behind you, on the left
			pet.x = px;
			pet.z = pz;
			pet.y = pet.flies() ? ty : ground(level, px, pz, owner.getY());
			pet.vx = pet.vy = pet.vz = 0;
			pet.yaw = pet.yawO = owner.getYRot();
			pet.placed = true;
			pet.still = 0;
			pet.chasing = false;
			pet.roamX = Double.NaN;
			if (pet.stand != null) remove(pet);
			return;
		}
		double rx = pet.x - ox, rz = pet.z - oz, r = Math.sqrt(rx * rx + rz * rz);
		double ux = r > 1e-3 ? rx / r : -fx, uz = r > 1e-3 ? rz / r : -fz; // from you to the pet
		if (r > FAR) pet.chasing = true;
		else if (r < COMFY) pet.chasing = false;

		double tx = pet.x, tz = pet.z, max = 0;
		if (pet.chasing) {
			// a spot a little behind you on its side – it comes after you, it does not run in front of your feet
			double bx = ux * 0.65 - fx * 0.35, bz = uz * 0.65 - fz * 0.35, bl = Math.hypot(bx, bz);
			if (bl > 1e-3) { bx /= bl; bz /= bl; } else { bx = -fx; bz = -fz; }
			tx = ox + bx * (COMFY - 0.5);
			tz = oz + bz * (COMFY - 0.5);
			max = Math.min(0.62, Math.max(0.2, ownerSpeed * 1.2) + (r - FAR) * 0.035); // far behind: sprints
			pet.roamX = Double.NaN;
		} else if (r < NEAR) {
			tx = ox + ux * (NEAR + 0.6); // too close: steps aside
			tz = oz + uz * (NEAR + 0.6);
			max = 0.12;
			pet.roamX = Double.NaN;
		} else if (ownerSpeed < 0.02) {
			// you stand: now and then it strolls to another spot near you, then sits down
			if (Double.isNaN(pet.roamX)) {
				if (--pet.roamWait <= 0 && pet.sit < 0.5F) {
					double a = Math.atan2(uz, ux) + (pet.rnd.nextDouble() - 0.5) * 2.2;
					double rr = NEAR + 0.4 + pet.rnd.nextDouble() * (COMFY - NEAR);
					pet.roamX = ox + Math.cos(a) * rr;
					pet.roamZ = oz + Math.sin(a) * rr;
				}
			} else {
				tx = pet.roamX;
				tz = pet.roamZ;
				max = 0.07;
				if (dist2(pet.x, pet.z, tx, tz) < 0.15 * 0.15) {
					pet.roamX = Double.NaN;
					pet.roamWait = 60 + pet.rnd.nextInt(140);
				}
			}
		} else {
			pet.roamX = Double.NaN; // you walk slowly within its range: it just watches and waits
		}
		double dx = tx - pet.x, dz = tz - pet.z, d = Math.sqrt(dx * dx + dz * dz);
		double want = d < 0.08 ? 0 : Math.min(max, d * 0.35);
		double wx = d > 1e-4 ? dx / d * want : 0, wz = d > 1e-4 ? dz / d * want : 0;
		pet.vx = pet.vx * 0.72 + wx * 0.28; // a little inertia: starts and stops softly
		pet.vz = pet.vz * 0.72 + wz * 0.28;
		pet.x += pet.vx;
		pet.z += pet.vz;
		if (pet.flies()) {
			double bob = Math.sin((pet.walk + owner.tickCount) * 0.08) * 0.15;
			pet.vy = pet.vy * 0.7 + (ty + bob - pet.y) * 0.08;
			pet.y += pet.vy;
		} else {
			double g = ground(level, pet.x, pet.z, Math.max(pet.y, owner.getY()));
			pet.y = g > pet.y ? pet.y + (g - pet.y) * 0.6 : pet.y + Math.max(g - pet.y, -0.45);
		}
		double hs = Math.hypot(pet.vx, pet.vz);
		float targetYaw;
		if (hs > 0.02) targetYaw = (float) Math.toDegrees(Math.atan2(-pet.vx, pet.vz));
		else targetYaw = (float) Math.toDegrees(Math.atan2(-(ox - pet.x), oz - pet.z)); // standing: looks at you
		float diff = wrap(targetYaw - pet.yaw);
		pet.yaw += Math.max(-14F, Math.min(14F, diff * 0.35F));
		pet.walk += (float) (hs * 15.0);
		pet.speed = (float) Math.min(1.0, hs / 0.22);
		pet.still = hs < 0.01 ? pet.still + 1 : 0;
		float sitTarget = !pet.flies() && pet.still > 70 ? 1F : 0F;
		pet.sit += (sitTarget - pet.sit) * 0.12F;
	}

	/** Top of the ground under (x, z), looking down from a little above y; y itself if there is none (flying). */
	private static double ground(ClientLevel level, double x, double z, double y) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y + 1.0);
		for (int by = top; by >= top - 6; by--) {
			BlockPos pos = new BlockPos(bx, by, bz);
			BlockState st = level.getBlockState(pos);
			VoxelShape sh = st.getCollisionShape(level, pos);
			if (!sh.isEmpty()) {
				double t = by + sh.max(Direction.Axis.Y);
				if (t <= y + 1.05) return t;
			}
		}
		return y;
	}

	/** Moves the pet's invisible stand (with the name) to the pet; makes it if needed. */
	private static void show(Pet pet, ClientLevel level) {
		double sy = pet.y + pet.lift();
		if (pet.stand == null || pet.stand.isRemoved() || pet.level != level) {
			ArmorStand st = new ArmorStand(EntityType.ARMOR_STAND, level);
			st.setId(nextId--);
			st.setInvisible(true);
			st.setNoGravity(true);
			st.setSilent(true);
			st.getEntityData().set(ArmorStand.DATA_CLIENT_FLAGS, (byte) (ArmorStand.CLIENT_FLAG_MARKER | ArmorStand.CLIENT_FLAG_NO_BASEPLATE));
			st.setPos(pet.x, sy, pet.z);
			st.xo = st.xOld = pet.x;
			st.yo = st.yOld = sy;
			st.zo = st.zOld = pet.z;
			level.addEntity(st);
			pet.stand = st;
			pet.level = level;
		} else {
			ArmorStand st = pet.stand;
			st.xo = st.xOld = st.getX();
			st.yo = st.yOld = st.getY();
			st.zo = st.zOld = st.getZ();
			st.setPos(pet.x, sy, pet.z);
		}
		ArmorStand st = pet.stand;
		st.yRotO = pet.yawO;
		st.setYRot(pet.yaw);
		st.yBodyRotO = pet.yawO;
		st.setYBodyRot(pet.yaw);
		st.yHeadRotO = pet.yawO;
		st.setYHeadRot(pet.yaw);
		st.setCustomNameVisible(false); // the name is drawn by PetLayer: just the letters, no dark box behind them
	}

	private static void remove(Pet pet) {
		if (pet.stand != null && pet.level != null) {
			try {
				pet.level.removeEntity(pet.stand.getId(), Entity.RemovalReason.DISCARDED);
			} catch (Throwable ignored) {
			}
		}
		pet.stand = null;
	}

	/** The pet that belongs to a stand being drawn: found by where it is (the stands exist only for this). */
	private static Pet byState(EntityRenderState state, float pt) {
		Pet best = null;
		double bestD = 0.04;
		for (Pet p : PETS.values()) {
			ArmorStand st = p.stand;
			if (st == null) continue;
			double x = st.xOld + (st.getX() - st.xOld) * pt, y = st.yOld + (st.getY() - st.yOld) * pt, z = st.zOld + (st.getZ() - st.zOld) * pt;
			double d = (x - state.x) * (x - state.x) + (y - state.y) * (y - state.y) + (z - state.z) * (z - state.z);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	/** Draws the pet model at its stand (the stand's model space: y down, the stand's feet 1.501 below). */
	@SuppressWarnings({"rawtypes"})
	static final class PetLayer extends RenderLayer {
		@SuppressWarnings("unchecked")
		PetLayer(RenderLayerParent parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector collector, int light, EntityRenderState state, float yRot, float xRot) {
			if (PETS.isEmpty()) return;
			Minecraft mc = Minecraft.getInstance();
			float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			Pet pet = byState(state, pt);
			if (pet == null) return;
			CosModels.Def def = CosModels.get(pet.id);
			if (def == null) return;
			float sc = pet.scale();
			pose.pushPose();
			pose.translate(0.0F, 1.501F + pet.lift(), 0.0F);
			pose.scale(sc, sc, sc);
			CosModels.submit(def, pose, collector, light, state.outlineColor, pet.anim(pt, state.ageInTicks));
			pose.popPose();
			if (!pet.name.isEmpty() && state.distanceToCameraSq < 40 * 40) {
				// back from the stand's model space to the world at the stand, then face the camera like a name tag
				float body = state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState ls ? ls.bodyRot : 0.0F;
				pose.pushPose();
				pose.translate(0.0F, 1.501F, 0.0F);
				pose.scale(-1.0F, -1.0F, 1.0F);
				pose.mulPose(Axis.YP.rotationDegrees(body - 180.0F));
				pose.translate(0.0F, 0.5F, 0.0F);
				pose.mulPose(mc.gameRenderer.getMainCamera().rotation());
				pose.scale(0.025F, -0.025F, 0.025F);
				net.minecraft.util.FormattedCharSequence text = Component.literal(pet.name).getVisualOrderText();
				float w = mc.font.width(text);
				collector.submitText(pose, -w / 2.0F, 0.0F, text, true, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 15728880, 0xFFFFFFFF, 0, 0);
				pose.popPose();
			}
		}
	}

	// ------------------------------------------------------------------ menu preview
	private static final Set<Object> GUI = Collections.newSetFromMap(new WeakHashMap<>());

	/** The cosmetics menu marks its figure, so the pet is drawn standing next to it. */
	static void markGui(Object state) {
		GUI.add(state);
	}

	static boolean isGui(Object state) {
		return GUI.contains(state);
	}

	/** Your pet next to the menu figure (in the figure's model space: y down, feet at 1.5, front -z). */
	static void renderPreview(PoseStack pose, SubmitNodeCollector collector, int light, int outline, float age) {
		if (!PackMixerConfig.settings().cosmeticsEnabled) return;
		String id = Cosmetics.Slot.PET.get();
		if (id.isEmpty()) return;
		CosModels.Def def = CosModels.get(id);
		if (def == null) return;
		Pet look = new Pet(new UUID(0, 0));
		look.id = id;
		float sc = look.scale() * 0.9F;
		pose.pushPose();
		pose.translate(0.78F, 1.5F - (look.flies() ? 0.75F : 0.0F), -0.25F);
		pose.mulPose(Axis.YP.rotationDegrees(-28.0F));
		pose.scale(sc, sc, sc);
		CosModels.State s = new CosModels.State();
		s.t = age;
		CosModels.submit(def, pose, collector, light, outline, s);
		pose.popPose();
	}

	/** Autotest: where your pet is (x, y, z), or null. */
	static double[] ownPos() {
		Minecraft mc = Minecraft.getInstance();
		Pet p = mc.player == null ? null : PETS.get(mc.player.getUUID());
		return p == null ? null : new double[]{p.x, p.y, p.z};
	}

	/** Autotest: where the pets and their stands are. */
	static String debug() {
		StringBuilder b = new StringBuilder();
		for (Pet p : PETS.values()) {
			b.append(String.format(java.util.Locale.ROOT, "[%s '%s' at %.2f %.2f %.2f yaw %.0f speed %.2f sit %.2f stand %s]", p.id, p.name, p.x, p.y, p.z, p.yaw, p.speed, p.sit,
					p.stand == null ? "none" : (p.stand.getId() + (p.level != null && p.level.getEntity(p.stand.getId()) == p.stand ? " in level" : " NOT in level"))));
		}
		return b.length() == 0 ? "no pets" : b.toString();
	}

	private static double dist2(double ax, double az, double bx, double bz) {
		return (ax - bx) * (ax - bx) + (az - bz) * (az - bz);
	}

	private static float wrap(float a) {
		a %= 360F;
		if (a >= 180F) a -= 360F;
		if (a < -180F) a += 360F;
		return a;
	}

	private Pets() {
	}
}
