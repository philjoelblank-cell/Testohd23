package de.testo.packmixer;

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
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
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
	static final List<String> IDS = List.of("pet_dog", "pet_cat", "pet_fox", "pet_wolf", "pet_dragon", "pet_rabbit", "pet_tung");
	/** Size in the world and the model's height (pixels) for the name above it. */
	private static final Map<String, float[]> LOOK = Map.of(
			"pet_dog", new float[]{1.0F, 13.9F}, "pet_cat", new float[]{0.95F, 13.0F}, "pet_fox", new float[]{1.0F, 15.5F},
			"pet_wolf", new float[]{0.85F, 19.5F}, "pet_dragon", new float[]{1.0F, 13.2F}, "pet_rabbit", new float[]{0.9F, 15.4F},
			"pet_tung", new float[]{1F, 15F});
	private static final SoundEvent TUNG = SoundEvent.createVariableRangeEvent(
			Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "pet_tung"));
	private static final int MAX_NAME = 16;

	static final class Pet {
		final UUID owner;
		String id = "", name = "";
		ArmorStand stand;
		ClientLevel level;
		double x, y, z, vx, vy, vz;
		float yaw, yawO, walk, walkO, speed, speedO, sit, sitO;
		int still;
		int callTicks, speechTicks;
		int airTicks;
		boolean following;
		double renderY;
		boolean placed;
		/** Which way the owner last walked (yaw, radians): the pet keeps to the left of that, so it does not run
		 * round you when you only look around, and you can turn and look at it. */
		double heading = Double.NaN;
		double prevX, prevZ;

		Pet(UUID owner) {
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
			if (speechTicks > 0) {
				float t = 32 - speechTicks + pt;
				s.speech = Math.max(0, 1 - Math.min(Math.abs(t - 4), Math.abs(t - 16)) / 5);
			}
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
			// not the pet of somebody invisible (it would give them away) or far out of sight
			if (p != mc.player && (p.isInvisible() || p.distanceToSqr(mc.player) > 128 * 128)) continue;
			String[] info = of(p.getUUID());
			if (info == null || !IDS.contains(info[0])) continue;
			seen.add(p.getUUID());
			Pet pet = PETS.computeIfAbsent(p.getUUID(), Pet::new);
			if (!pet.id.equals(info[0])) {
				pet.id = info[0];
				pet.callTicks = 60;
				pet.speechTicks = 0;
				pet.placed = false;
			}
			pet.name = info[1].isEmpty() ? Component.translatable("packmixer.hat." + info[0]).getString() : info[1];
			try {
				step(pet, p, level);
				if (pet.placed) {
					show(pet, level);
					if (pet.speechTicks > 0) pet.speechTicks--;
					if (p == mc.player && "pet_tung".equals(pet.id) && !mc.isPaused() && --pet.callTicks <= 0) {
						pet.speechTicks = 32;
						pet.callTicks = 20 * (45 + level.getRandom().nextInt(46));
						level.playLocalSound(pet.x, pet.y + 0.6, pet.z, TUNG, SoundSource.NEUTRAL,
								0.65F, 0.96F + level.getRandom().nextFloat() * 0.08F, false);
					}
					Sight.check(mc, pet, pet.stand.getId(), new net.minecraft.world.phys.Vec3(pet.x, pet.y, pet.z), 1.0, 1.6);
				}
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

	/** One tick of following: trot to a spot beside and a little behind the owner, sit when it is still. */
	private static void step(Pet pet, AbstractClientPlayer owner, ClientLevel level) {
		pet.yawO = pet.yaw;
		pet.walkO = pet.walk;
		pet.speedO = pet.speed;
		pet.sitO = pet.sit;
		double mdx = owner.getX() - pet.prevX, mdz = owner.getZ() - pet.prevZ;
		pet.prevX = owner.getX();
		pet.prevZ = owner.getZ();
		boolean tung = "pet_tung".equals(pet.id);
		pet.airTicks = owner.onGround() ? 0 : pet.airTicks + 1;
		// During a normal jump keep walking on the terrain below the owner.
		boolean waiting = !pet.flies() && (owner.getAbilities().flying || pet.airTicks > (tung ? 16 : 0));
		if (waiting && pet.placed && pet.level == level) {
			// Keep the last foothold even if the owner flies beyond the normal teleport range.
			double floor = ground(level, pet.x, pet.z, pet.y, 0.05, 6);
			if (!Double.isFinite(floor)) {
				pet.placed = false;
				remove(pet);
				return;
			}
			pet.y = floor;
			pet.vx = pet.vy = pet.vz = 0;
			animate(pet, 0, true);
			return;
		}
		double ownerSpeed = Math.hypot(mdx, mdz);
		if (!pet.placed || pet.level != level || ownerSpeed > 8 || Double.isNaN(pet.heading))
			pet.heading = Math.toRadians(owner.getYRot());
		else if (ownerSpeed > 0.025) {
			double turn = Math.atan2(-mdx, mdz) - pet.heading;
			pet.heading += Math.atan2(Math.sin(turn), Math.cos(turn)) * 0.22;
		}
		double fx = -Math.sin(pet.heading), fz = Math.cos(pet.heading);
		// Follow the path rather than rotating a fixed offset with the camera.
		double tx = owner.getX() + fz * 1.05 - fx * 1.42;
		double tz = owner.getZ() - fx * 1.05 - fz * 1.42;
		double ty = pet.flies() ? owner.getY() + 1.05 : owner.getY();
		if (!pet.placed || pet.level != level || dist2(pet.x, pet.z, tx, tz) > 12 * 12 || Math.abs(pet.y - ty) > 10) {
			double floor = pet.flies() ? ty : ground(level, tx, tz, ty, waiting ? 0.05 : 1.05, waiting ? 64 : 6);
			if (!Double.isFinite(floor)) {
				tx = owner.getX();
				tz = owner.getZ();
				floor = waiting ? ground(level, tx, tz, ty, 0.05, 64) : ty;
			}
			if (!Double.isFinite(floor)) {
				remove(pet);
				pet.placed = false;
				return;
			}
			pet.x = tx;
			pet.z = tz;
			pet.renderY = pet.y = floor;
			pet.following = false;
			pet.walk = pet.walkO = pet.speed = pet.speedO = pet.sit = pet.sitO = 0;
			pet.vx = pet.vy = pet.vz = 0;
			pet.yaw = pet.yawO = owner.getYRot();
			pet.placed = true;
			pet.still = 0;
			if (pet.stand != null) remove(pet);
			return;
		}
		if (tung) {
			followTung(pet, owner, level);
			return;
		}
		double dx = tx - pet.x, dz = tz - pet.z, d = Math.sqrt(dx * dx + dz * dz);
		double want = d < 0.28 ? 0 : Math.min(0.65, (d - 0.24) * (d > 3 ? 0.42 : 0.24));
		double wx = d > 1e-4 ? dx / d * want : 0, wz = d > 1e-4 ? dz / d * want : 0;
		double awayX = pet.x - owner.getX(), awayZ = pet.z - owner.getZ();
		double gap = Math.hypot(awayX, awayZ);
		if (gap < 1.25 && gap > 0.001) {
			double push = (1.25 - gap) * 0.55 / gap;
			wx += awayX * push;
			wz += awayZ * push;
		}
		pet.vx += (wx - pet.vx) * 0.34;
		pet.vz += (wz - pet.vz) * 0.34;
		pet.x += pet.vx;
		pet.z += pet.vz;
		if (pet.flies()) {
			pet.vy = pet.vy * 0.6 + (ty - pet.y) * 0.12;
			pet.y += pet.vy;
		} else {
			double g = ground(level, pet.x, pet.z, pet.y, 1.05, 6);
			if (!Double.isFinite(g)) {
				// Don't run out over a cliff when the follow offset is over empty space.
				pet.x -= pet.vx;
				pet.z -= pet.vz;
				pet.vx = pet.vz = 0;
			} else {
				pet.y = g;
			}
		}
		double hs = Math.hypot(pet.vx, pet.vz);
		float targetYaw;
		if (hs > 0.02) targetYaw = (float) Math.toDegrees(Math.atan2(-pet.vx, pet.vz));
		else targetYaw = (float) Math.toDegrees(Math.atan2(-(owner.getX() - pet.x), owner.getZ() - pet.z)); // standing: looks at you
		float diff = wrap(targetYaw - pet.yaw);
		pet.yaw += Math.max(-18F, Math.min(18F, diff * 0.5F));
		animate(pet, hs, false);
	}

	/** Follow the owner directly with a resting band, avoiding orbits on reversals. */
	private static void followTung(Pet pet, AbstractClientPlayer owner, ClientLevel level) {
		double dx = owner.getX() - pet.x, dz = owner.getZ() - pet.z;
		double gap = Math.hypot(dx, dz);
		if (gap > 1.85) pet.following = true;
		else if (gap < 1.52) pet.following = false;
		// Start unfolding before translating the seated model.
		if (pet.sit > 0.5F && (pet.following || gap < 0.85)) {
			pet.still = 0;
			pet.sit = Math.max(0, pet.sit - 0.14F);
			return;
		}
		double speed = pet.following ? Math.min(0.52, (gap - 1.42) * 0.32)
				: gap < 0.85 ? (gap - 0.85) * 0.23 : 0;
		double scale = gap > 0.001 ? speed / gap : 0;
		// Brake before changing direction. Clamp acceleration, including diagonals.
		double ax = dx * scale - pet.vx, az = dz * scale - pet.vz;
		double blend = Math.min(0.52, 0.095 / Math.max(0.001, Math.hypot(ax, az)));
		pet.vx += ax * blend;
		pet.vz += az * blend;
		if (Math.hypot(pet.vx, pet.vz) < 0.008) pet.vx = pet.vz = 0;
		double nx = pet.x + pet.vx, nz = pet.z + pet.vz;
		double floor = ground(level, nx, nz, pet.y, 1.05, 6);
		if (Double.isFinite(floor) && floor >= Math.min(owner.getY(), pet.y) - 1.25) {
			pet.x = nx;
			pet.z = nz;
			pet.y = floor;
		} else {
			pet.vx = pet.vz = 0;
		}
		double distance = Math.hypot(pet.vx, pet.vz);
		if (gap > 0.35) {
			float target = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float turn = wrap(target - pet.yaw);
			pet.yaw += Math.max(-14F, Math.min(14F, turn * 0.32F));
		}
		animate(pet, distance, false);
	}

	private static void animate(Pet pet, double distance, boolean waiting) {
		boolean moving = distance > 0.012;
		pet.still = moving ? 0 : pet.still + 1;
		boolean tung = "pet_tung".equals(pet.id);
		float sitTarget = !pet.flies() && pet.still > (waiting && !tung ? 6 : 50) ? 1F : 0F;
		if (tung) pet.sit = Math.max(0, Math.min(1, pet.sit + (sitTarget > 0 ? 0.075F : -0.14F)));
		else pet.sit += (sitTarget - pet.sit) * (moving ? 0.5F : 0.16F);
		float intensity = moving ? (float) Math.min(1, distance / 0.24) : 0;
		pet.speed += (intensity * (1 - pet.sit) - pet.speed) * (moving ? 0.38F : 0.55F);
		if (!moving && pet.speed < 0.005F) pet.speed = 0;
		// Distance-driven trot, capped at about 3 cycles/s even while catching up.
		if (moving) pet.walk += (float) (tung ? Math.min(0.92, distance * 5.2) : Math.min(0.94, distance * 3.65));
		if (pet.walkO >= 2 * Math.PI) {
			pet.walkO -= (float) (2 * Math.PI);
			pet.walk -= (float) (2 * Math.PI);
		}
	}

	/** Return only a real collision surface. Missing ground is not the owner's altitude. */
	private static double ground(ClientLevel level, double x, double z, double y, double rise, int depth) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y + rise);
		for (int by = top; by >= top - depth; by--) {
			BlockPos pos = new BlockPos(bx, by, bz);
			BlockState st = level.getBlockState(pos);
			VoxelShape sh = st.getCollisionShape(level, pos);
			if (!sh.isEmpty()) {
				double t = by + sh.max(Direction.Axis.Y);
				if (t <= y + rise) return t;
			}
		}
		return Double.NaN;
	}

	/** Moves the pet's invisible stand (with the name) to the pet; makes it if needed. */
	private static void show(Pet pet, ClientLevel level) {
		// Keep collision height exact while easing the visible step over several ticks.
		if ("pet_tung".equals(pet.id))
			pet.renderY += Math.max(-0.34, Math.min(0.28, pet.y - pet.renderY));
		else pet.renderY = pet.y;
		double sy = pet.renderY + pet.lift();
		if (pet.stand == null || pet.stand.isRemoved() || pet.level != level) {
			ArmorStand st = new ArmorStand(net.minecraft.world.entity.EntityTypes.ARMOR_STAND, level);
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
			if (pet == null || state.outlineColor == 0 && Sight.hidden(pet)) return;
			CosModels.Def def = CosModels.ready(pet.id);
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
				// turn to the camera: the pose here is the world around the camera, so where we are tells where it is
				org.joml.Matrix4f m = pose.last().pose();
				float cx = -m.m30(), cy = -m.m31(), cz = -m.m32();
				float yaw = (float) Math.atan2(cx, cz), pitch = (float) Math.atan2(cy, Math.sqrt(cx * cx + cz * cz));
				pose.mulPose(Axis.YP.rotation(yaw));
				pose.mulPose(Axis.XP.rotation(-pitch));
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

	/** Menu: only this pet is drawn (no figure), and how it moves: 0 stands, 1 walks, 2 runs, 3 jumps, 4 sits. */
	private static final java.util.Map<Object, String> SOLO = new WeakHashMap<>();
	static int menuMove;

	static void markSolo(Object state, String id) {
		SOLO.put(state, id);
	}

	static String solo(Object state) {
		return SOLO.get(state);
	}

	private static CosModels.State menuState(float age) {
		CosModels.State s = new CosModels.State();
		s.t = age;
		s.speed = menuMove == 1 ? 0.5F : menuMove == 2 ? 1F : menuMove == 3 ? 0.35F : 0F;
		s.flap = s.speed;
		s.walkPos = menuMove == 1 ? age * 0.42F : menuMove == 2 ? age * 0.8F : 0F;
		s.hop = menuMove == 3 ? Math.min(1, menuHop(age) * 2) : 0;
		s.sit = menuMove == 4 ? 1F : 0F;
		return s;
	}

	/** Height of the jump in blocks: a hop, a short rest, again. */
	private static float menuHop(float age) {
		if (menuMove != 3) return 0F;
		float p = (age % 18F) / 12F;
		return p >= 1F ? 0F : 4F * p * (1F - p) * 0.55F;
	}

	static void renderSolo(String id, PoseStack pose, SubmitNodeCollector collector, int light, int outline, float age) {
		CosModels.Def def = CosModels.get(id);
		if (def == null) return;
		Pet look = new Pet(new UUID(0, 0));
		look.id = id;
		float sc = look.scale() * 1.5F;
		pose.pushPose();
		pose.translate(0F, 1.25F - (look.flies() ? 0.4F : 0F) - menuHop(age), 0F);
		pose.scale(sc, sc, sc);
		CosModels.submit(def, pose, collector, light, outline, menuState(age));
		pose.popPose();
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
		pose.translate(0.78F, 1.5F - (look.flies() ? 0.75F : 0.0F) - menuHop(age), -0.25F);
		pose.mulPose(Axis.YP.rotationDegrees(-28.0F));
		pose.scale(sc, sc, sc);
		CosModels.submit(def, pose, collector, light, outline, menuState(age));
		pose.popPose();
	}

	/** Autotest: where your pet is (x, y, z), or null. */
	static double[] ownPos() {
		Minecraft mc = Minecraft.getInstance();
		Pet p = mc.player == null ? null : PETS.get(mc.player.getUUID());
		return p == null || !p.placed ? null : new double[]{p.x, p.y, p.z};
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
