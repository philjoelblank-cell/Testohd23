package de.testo.packmixer;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Effects for kills, mace smashes and totem pops, made of coloured particles (client side only, nobody else sees them).
 * Shapes: SHOCKWAVE (rings running outwards over the ground), BURST (a ball that bursts), PILLAR (light rising up),
 * NOVA (a ring that rises and opens like a cone).
 */
public final class HitEffects {
	public static final String[] TYPES = {"SHOCKWAVE", "BURST", "PILLAR", "NOVA", "VORTEX", "HALO",
			"PORTAL", "LIGHTNING", "SOULS", "SHATTER", "GALAXY", "SUPERNOVA"};

	/** Entities you hit, and when: a death within a few seconds counts as your kill. */
	private static final Map<Integer, Long> HIT = new HashMap<>();
	/** Parts of an effect that start a few ticks later (waves, spirals). */
	private static final List<Object[]> LATER = new ArrayList<>();

	private HitEffects() {
	}

	public static void register() {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() && player == Minecraft.getInstance().player) onAttack(player, entity);
			return InteractionResult.PASS;
		});
	}

	private static void onAttack(Player player, Entity target) {
		HIT.put(target.getId(), System.currentTimeMillis());
		// how hard the mace smash will look (from how far you fell); the smash itself is confirmed by the server
		MACE_POWER.put(target.getId(), Math.min(2.0, 1.0 + Math.max(0, player.fallDistance) / 10.0));
		// A smash right after another hit (sword / axe first, then the mace: "stun slam", swaps) still does damage,
		// but the server sends no damage message for it (the target is still in its hit cooldown). So such hits are
		// also watched: falling + mace in the hand around the click + the target really loses health.
		boolean falling = player.fallDistance > 1.5 && !player.onGround();
		boolean mace = player.getMainHandItem().is(Items.MACE) || ticks - lastMaceTick <= 3;
		if (falling && target instanceof LivingEntity le)
			WATCH.put(target.getId(), new double[]{30, le.getHealth(), mace ? 1 : 0, ticks});
		// remembered per target, so the server's answer still counts when it comes late (ping)
		if (falling) ATTACK.put(target.getId(), new int[]{ticks, mace ? 1 : 0});
		if (falling || mace)
			if (AutoTest.ENABLED) PackMixerClient.LOGGER.info("Testo Styles mace: hit {} falling={} ({}) mace={}", target.getId(), falling, Math.round(player.fallDistance * 10) / 10.0, mace);
	}

	/** Falling hits by you: target id -> {tick of the click, mace in the hand around the click (1/0)}. */
	private static final Map<Integer, int[]> ATTACK = new HashMap<>();

	/** The mace came into the hand right after a falling hit (swap after the click): still counts. */
	private static void checkAttacks(Minecraft mc) {
		boolean maceNow = mc.player != null && mc.player.getMainHandItem().is(Items.MACE);
		for (Iterator<Map.Entry<Integer, int[]>> it = ATTACK.entrySet().iterator(); it.hasNext(); ) {
			int[] a = it.next().getValue();
			if (ticks - a[0] > 40) it.remove();
			else if (a[1] == 0 && maceNow && ticks - a[0] <= 3) a[1] = 1;
		}
	}

	/** Falling hits waiting to see the health go down: id -> {ticks left, health before, mace seen (1/0), tick of the hit}. */
	private static final Map<Integer, double[]> WATCH = new HashMap<>();
	/** When the mace effect last started per target (so one smash never shows twice). */
	private static final Map<Integer, Integer> SHOWN = new HashMap<>();

	private static void checkWatch(Minecraft mc) {
		for (Iterator<Map.Entry<Integer, double[]>> it = WATCH.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Integer, double[]> e = it.next();
			double[] w = e.getValue();
			if (!(mc.level.getEntity(e.getKey()) instanceof LivingEntity le)) {
				it.remove();
				continue;
			}
			if (w[2] == 0 && mc.player != null && mc.player.getMainHandItem().is(Items.MACE) && ticks - w[3] <= 3) w[2] = 1; // swapped right after
			if (le.getHealth() < w[1] - 0.5 || le.isDeadOrDying()) { // it really lost health
				it.remove();
				if (w[2] == 1) queueMace(e.getKey(), "health");
				continue;
			}
			if (--w[0] <= 0) it.remove();
		}
	}

	/** Starts the mace effect for a target (once per smash; it waits a moment for a totem pop or kill). */
	private static void queueMace(int id, String why) {
		Integer last = SHOWN.get(id);
		if (last != null && ticks - last < 3) return; // the same hit seen twice (damage message + health); a new hit always counts
		SHOWN.put(id, ticks);
		WATCH.remove(id);
		if (AutoTest.ENABLED) PackMixerClient.LOGGER.info("autotest: MACE smash confirmed ({})", why);
		Double power = MACE_POWER.get(id);
		MACE.put(id, new double[]{3, power == null ? 1.0 : power});
	}

	/** Ticks since start, and the last tick a mace was in the main hand. */
	private static int ticks, lastMaceTick = -100, lastFallTick = -100;


	/** Power of the last hit per target (from the fall), for the mace effect. */
	private static final Map<Integer, Double> MACE_POWER = new HashMap<>();

	/**
	 * From the server's damage message: only a real mace smash by you (damage type "mace_smash", so it really hit
	 * and did damage, also with a swap to the mace) gives the mace effect. It waits 3 ticks: if the target pops a
	 * totem or dies in that time, only that effect is shown (kill > totem pop > mace, never two at once).
	 */
	public static void onDamage(int entityId, net.minecraft.core.Holder<net.minecraft.world.damagesource.DamageType> type, int causeId) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || causeId != mc.player.getId()) return;
		boolean smash = type.is(net.minecraft.world.damagesource.DamageTypes.MACE_SMASH);
		int[] click = ATTACK.get(entityId);
		if (!smash) {
			// a swap (sword / axe and mace switched around the click): the server may count it as a normal hit.
			// It still counts when you were falling, the hit did damage, and the mace was in your hand around the click
			// (from the click itself, so a late answer from the server with ping still works) ...
			boolean byClick = click != null && click[1] == 1 && ticks - click[0] <= 40;
			// ... or, if the click was not seen, around the moment the damage came in
			boolean byTime = ticks - lastFallTick <= 6 && (mc.player.getMainHandItem().is(Items.MACE) || ticks - lastMaceTick <= 4);
			if (AutoTest.ENABLED) PackMixerClient.LOGGER.info("Testo Styles mace: damage on {} type={} click={} time={}", entityId,
					type.getRegisteredName(), byClick, byTime);
			if (!byClick && !byTime) return;
		}
		ATTACK.remove(entityId);
		queueMace(entityId, smash ? "mace_smash" : "swap");
	}

	/** Confirmed mace smashes waiting a moment (a totem pop or kill wins): id -> {ticks left, power}. */
	private static final Map<Integer, double[]> MACE = new HashMap<>();

	private static void checkMace(Minecraft mc) {
		for (Iterator<Map.Entry<Integer, double[]>> it = MACE.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Integer, double[]> e = it.next();
			double[] m = e.getValue();
			Entity en = mc.level.getEntity(e.getKey());
			if (!(en instanceof LivingEntity le) || isMe(le)) {
				it.remove();
				continue;
			}
			if (le.isDeadOrDying()) { // dying: the kill effect shows instead - unless kill effects are off, then the mace one
				it.remove();
				PackMixerConfig.Settings s = PackMixerConfig.settings();
				if (s.maceFx.enabled && !killShows(le)) playMace(s.maceFx, le, m[1]);
				continue;
			}
			if (--m[0] > 0) continue;
			it.remove();
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			if (s.maceFx.enabled) playMace(s.maceFx, le, m[1]);
		}
	}

	/** True for your own player: the kill, mace and totem effects are only shown on others. */
	private static boolean isMe(Entity e) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && e != null && e.getId() == mc.player.getId();
	}

	/** From the entity event packet: 3 = death, 35 = totem pop. */
	public static void onEntityEvent(Entity entity, byte event) {
		if (isMe(entity)) return; // never on yourself (your own totem pop or death)
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (event == 35) PopChams.pop(entity);
		if (event == 35 && s.totemFx.enabled) { // the totem pop is shown, not the mace hit
			MACE.remove(entity.getId()); // (totem effect off: the mace effect still comes)
			play(s.totemFx, entity.position(), 1.0);
		}
		if (event == 3 && entity instanceof LivingEntity) killed(entity);
	}

	/** True if a kill effect will show for this entity (switched on, for players / mobs, and you hit it just now). */
	private static boolean killShows(Entity entity) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (!s.killFx.enabled) return false;
		Long at = HIT.get(entity.getId());
		if (at == null || System.currentTimeMillis() - at > 5000) return false;
		return entity instanceof Player ? s.killFxPlayers : s.killFxMobs;
	}

	/** Something you hit died: the kill effect (once). */
	private static void killed(Entity entity) {
		if (isMe(entity)) return;
		if (killShows(entity)) MACE.remove(entity.getId()); // only the kill is shown (kill effect off: the mace one stays)
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		Long at = HIT.remove(entity.getId());
		if (at == null || System.currentTimeMillis() - at > 5000 || !s.killFx.enabled) return;
		boolean isPlayer = entity instanceof Player;
		if (isPlayer ? s.killFxPlayers : s.killFxMobs) play(s.killFx, entity.position(), 1.0);
	}

	/** Also catches deaths without the death message from the server: whatever you hit that is now dying. */
	private static void checkKills(Minecraft mc) {
		if (HIT.isEmpty()) return;
		for (Integer id : new ArrayList<>(HIT.keySet())) {
			Entity e = mc.level.getEntity(id);
			if (e instanceof LivingEntity le && le.isDeadOrDying()) killed(e);
		}
	}

	public static void tick(Minecraft mc) {
		long now = System.currentTimeMillis();
		HIT.values().removeIf(t -> now - t > 10000);
		if (mc.level == null) {
			LATER.clear();
			MACE.clear();
			WATCH.clear();
			ATTACK.clear();
			return;
		}
		ticks++;
		if (mc.player != null && mc.player.getMainHandItem().is(Items.MACE)) lastMaceTick = ticks;
		if (mc.player != null && mc.player.fallDistance > 1.5 && !mc.player.onGround()) lastFallTick = ticks;
		MACE_POWER.keySet().retainAll(HIT.keySet());
		SHOWN.values().removeIf(t -> ticks - t > 40);
		checkAttacks(mc);
		checkWatch(mc);
		checkMace(mc);
		checkKills(mc);
		List<Object[]> due = new ArrayList<>();
		for (Iterator<Object[]> it = LATER.iterator(); it.hasNext(); ) {
			Object[] l = it.next();
			int left = (int) l[0] - 1;
			if (left <= 0) {
				it.remove();
				due.add(l);
			} else l[0] = left;
		}
		for (Object[] l : due) {
			int g = l.length > 2 ? (int) l[2] : 0;
			// parts of the running mace effect are remembered too (a new smash takes them away)
			FxParticle.collect = g != 0 && g == maceGroup ? maceParts : null;
			FxParticle.FOLLOW = g != 0 && g == maceGroup ? maceTarget : null;
			FxParticle.groundNow = l.length > 3 ? (Double) l[3] : Double.NaN;
			try {
				((Runnable) l[1]).run();
			} catch (RuntimeException ignored) { // world gone in between
			} finally {
				FxParticle.collect = null;
				FxParticle.FOLLOW = null;
				FxParticle.groundNow = Double.NaN;
			}
		}
	}

	/** The ground under a point (up to 10 blocks down); the point itself if there is none (over the void, far up). */
	static Vec3 onGround(Minecraft mc, Vec3 at) {
		if (mc.level == null) return at;
		net.minecraft.core.BlockPos.MutableBlockPos bp = new net.minecraft.core.BlockPos.MutableBlockPos();
		int x = Mth.floor(at.x), z = Mth.floor(at.z), y0 = Mth.floor(at.y + 0.01);
		for (int y = y0; y >= y0 - 10; y--) {
			bp.set(x, y, z);
			var state = mc.level.getBlockState(bp);
			var shape = state.getCollisionShape(mc.level, bp);
			if (shape.isEmpty()) continue;
			double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
			if (top <= at.y + 0.01) return new Vec3(at.x, top, at.z);
		}
		return at;
	}

	private static void later(double ticks, Runnable r) {
		int t = (int) Math.round(ticks);
		if (t <= 0) r.run();
		else LATER.add(new Object[]{t, r, group, FxParticle.groundNow});
	}

	/** Effect group being started right now (0 = none) and the parts of the last mace effect. */
	private static int group, groupCounter, maceGroup;
	private static List<FxParticle> maceParts = new ArrayList<>();

	/**
	 * Mace effect: a new smash replaces the one still playing (fast hits, e.g. with an elytra, each get their own
	 * effect right away instead of being swallowed while the old one is still on screen).
	 */
	/** Autotest: middle (x) of the running mace effect, NaN if none. */
	static double testMaceX() {
		double sum = 0;
		int n = 0;
		for (FxParticle p : maceParts)
			if (p.isAlive()) {
				sum += p.previewPos(1f)[0];
				n++;
			}
		return n == 0 ? Double.NaN : sum / n;
	}

	/** The one who got hit by the mace: the effect moves along with him (e.g. pulled away by Wind Burst). */
	private static Entity maceTarget;

	private static void playMace(PackMixerConfig.HitFx fx, LivingEntity target, double power) {
		Vec3 at = target.position();
		maceTarget = target;
		for (FxParticle p : maceParts) p.remove();
		final int old = maceGroup;
		LATER.removeIf(l -> l.length > 2 && (int) l[2] == old && old != 0);
		List<FxParticle> parts = new ArrayList<>();
		group = ++groupCounter;
		maceGroup = group;
		maceParts = parts;
		FxParticle.collect = parts;
		FxParticle.FOLLOW = target;
		try {
			play(fx, at, power);
		} finally {
			FxParticle.collect = null;
			FxParticle.FOLLOW = null;
			group = 0;
		}
	}

	/** Colour of one particle (rainbow: every particle a bit further around the colour wheel). */
	static int color(PackMixerConfig.HitFx fx, double along) {
		if (fx.rainbow) return Mth.hsvToRgb((float) ((along + (System.currentTimeMillis() % 4000) / 4000.0) % 1.0), 0.92F, 1.0F);
		return vivid(fx.color & 0xFFFFFF);
	}

	/** Stronger, glowing colours: more saturated and as bright as the colour allows (white, grey, black stay as chosen). */
	static int vivid(int rgb) {
		float[] hsv = java.awt.Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
		if (hsv[1] < 0.08F) return rgb;
		float s = Math.min(1F, hsv[1] * 1.3F + 0.08F), v = Math.min(1F, Math.max(hsv[2], 0.55F) * 1.25F);
		return Mth.hsvToRgb(hsv[0], s, v) & 0xFFFFFF;
	}

	/** The second colour of an effect (its own, or a light version of the first). */
	static int second(PackMixerConfig.HitFx fx) {
		if (fx.color2 >= 0 && !fx.rainbow) return vivid(fx.color2 & 0xFFFFFF);
		return light(color(fx, 0), 0.35); // a brighter version of the colour, not washed out to white
	}

	/** The colour mixed towards white (k = 0..1). */
	static int light(int rgb, double k) {
		int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
		return (int) (r + (255 - r) * k) << 16 | (int) (g + (255 - g) * k) << 8 | (int) (b + (255 - b) * k);
	}

	/** The colour darker (k = 0..1). */
	static int dark(int rgb, double k) {
		int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
		return (int) (r * (1 - k)) << 16 | (int) (g * (1 - k)) << 8 | (int) (b * (1 - k));
	}

	/** Small, stable variation per particle so nothing looks like a flat copy. */
	private static double jitter(int i, int salt) {
		int h = (i * 73856093) ^ (salt * 19349663);
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65535.0;
	}

	/** Shows an effect at a position (feet of the entity). @param power 1 = normal, bigger for heavy mace hits */
	/** How many effects were started (for the automatic test). */
	static int started;

	public static void play(PackMixerConfig.HitFx fx, Vec3 at0, double power) {
		started++;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.player.position().distanceToSqr(at0) > 64 * 64) return;
		if (FxParticle.sprite("glow") == null) return;
		final Vec3 at = onGround(mc, at0); // the rings and waves belong on the ground, also when the target is in the air
		if (AutoTest.ENABLED) PackMixerClient.LOGGER.info("autotest: FX {} at {}", fx.type, at);
		float s = (float) (Mth.clamp(fx.size, 0.25, 2.0) * power);
		double speed = Mth.clamp(fx.speed, 0.25, 2.0);
		double dens = Mth.clamp(fx.density, 0.25, 2.0);
		int c = color(fx, 0), hot = second(fx);
		double x = at.x, y = at.y, z = at.z;
		FxParticle.groundNow = y; // pieces that stand up fade out just above the ground
		try {
			switch (fx.type) {
				case "BURST" -> { // a flash in the chest, a ring that opens towards you, stars flying out
					double cy = y + 1.0;
					glow(x, cy, z, hot, 0.5f * s, 1.9f * s, 0.9f, life(9, speed));
					face("ring_glow", x, cy, z, c, 0.3f * s, 2.3f * s, 0.85f, life(13, speed));
					face("ring_core", x, cy, z, hot, 0.3f * s, 2.1f * s, 1f, life(11, speed));
					int n = (int) Math.round(14 * dens);
					for (int i = 0; i < n; i++) {
						double u = (i + 0.5) / n, yy = 1 - 2 * u, r = Math.sqrt(1 - yy * yy), a = i * 2.399963;
						double v = (0.22 + 0.12 * jitter(i, 1)) * s * speed;
						star(x, cy, z, color(fx, u), (0.22f + 0.12f * (float) jitter(i, 2)) * s, life(16 + 6 * jitter(i, 3), speed))
								.velocity(Math.cos(a) * r * v, yy * v, Math.sin(a) * r * v, 0.82F);
					}
				}
				case "PILLAR" -> { // a beam of light shooting up, a ring on the ground, stars rising
					FxParticle beam = FxParticle.spawn("beam", FxParticle.Face.UPRIGHT, x, y + 1.7 * s, z, c, 0.6f * s, 1.9f * s, 0.95f, life(18, speed), 2);
					FxParticle core = FxParticle.spawn("beam", FxParticle.Face.UPRIGHT, x, y + 1.5 * s, z, hot, 0.4f * s, 1.6f * s, 1f, life(14, speed), 1);
					flat("ring_glow", x, y, z, c, 0.6f * s, 1.6f * s, 0.9f, life(16, speed), 0);
					flat("ring_core", x, y, z, hot, 0.6f * s, 1.5f * s, 1f, life(14, speed), 0);
					int n = (int) Math.round(10 * dens);
					for (int i = 0; i < n; i++) {
						double a = i * 2.399963, r = 0.5 * s * Math.sqrt(jitter(i, 4));
						star(x + Math.cos(a) * r, y + 0.2 + jitter(i, 5) * 1.5 * s, z + Math.sin(a) * r, color(fx, i / (double) n),
								0.16f * s, life(20 + 8 * jitter(i, 6), speed)).velocity(0, (0.06 + 0.05 * jitter(i, 7)) * speed, 0, 0.96F);
					}
				}
				case "NOVA" -> { // rings that rise and open one after the other, like a cone of light
					glow(x, y + 0.3, z, hot, 0.6f * s, 1.6f * s, 0.6f, life(8, speed));
					for (int k = 0; k < 3; k++) {
						final int kk = k;
						later(kk * 3 / speed, () -> {
							double h = y + (0.15 + 0.75 * kk) * s;
							int col = color(fx, kk / 3.0);
							flat("ring_glow", x, h, z, col, (0.5f + 0.35f * kk) * s, (1.7f + 0.5f * kk) * s, 0.85f, life(14, speed), 0);
							flat("ring_core", x, h, z, light(col, 0.5), (0.5f + 0.35f * kk) * s, (1.6f + 0.45f * kk) * s, 1f, life(12, speed), 0);
						});
					}
				}
				case "VORTEX" -> { // stars spiralling up around the body, then a flash on top
					flat("ring_glow", x, y, z, c, 1.4f * s, 1.1f * s, 0.75f, life(24, speed), 3);
					int steps = (int) Math.round(18 * dens);
					for (int k = 0; k < steps; k++) {
						final int kk = k;
						later(kk * 0.6 / speed, () -> {
							double h = kk / (double) steps;
							for (int strand = 0; strand < 2; strand++) {
								double a = h * Math.PI * 4 + strand * Math.PI;
								double r = (1.0 - 0.55 * h) * s;
								star(x + Math.cos(a) * r, y + 0.1 + h * 2.6 * s, z + Math.sin(a) * r, color(fx, (h + strand * 0.5) % 1),
										(0.2f - 0.06f * (float) h) * s, life(12, speed)).turning(0.25f);
							}
						});
					}
					later(steps * 0.6 / speed, () -> {
						glow(x, y + 2.7 * s, z, hot, 0.4f * s, 1.3f * s, 0.85f, life(10, speed));
						face("ring_core", x, y + 2.7 * s, z, hot, 0.2f * s, 1.2f * s, 1f, life(10, speed));
					});
				}
				case "HALO" -> { // a glowing halo above the head, sparks falling down, a soft ring on the ground
					double hy = y + 2.25 * s;
					flat("ring_glow", x, hy, z, c, 0.9f * s, 1.0f * s, 0.9f, life(28, speed), 4).turning(0.04f);
					flat("ring_core", x, hy, z, hot, 0.75f * s, 0.8f * s, 1f, life(26, speed), 4).turning(0.04f);
					glow(x, hy, z, hot, 0.6f * s, 1.1f * s, 0.45f, life(16, speed));
					int n = (int) Math.round(10 * dens);
					for (int i = 0; i < n; i++) {
						final int ii = i;
						later(4 + jitter(i, 8) * 10 / speed, () -> {
							double a = ii * 2.399963, r = 0.62 * s;
							star(x + Math.cos(a) * r, hy, z + Math.sin(a) * r, color(fx, ii / (double) n), 0.14f * s, life(18, speed))
									.velocity(0, -0.07 * speed, 0, 0.98F);
						});
					}
					later(6 / speed, () -> flat("ring_glow", x, y, z, c, 0.4f * s, 1.6f * s, 0.6f, life(16, speed), 0));
				}
				case "PORTAL" -> { // a magic circle opens on the ground and turns, light rises out of it
					flat("rune", x, y, z, c, 0.4f * s, 2.0f * s, 1f, life(30, speed), 4).turning(0.09f);
					flat("rune", x, y + 0.02, z, hot, 0.3f * s, 1.25f * s, 0.8f, life(26, speed), 6).turning(-0.14f);
					flat("glow", x, y, z, c, 1.2f * s, 2.2f * s, 0.55f, life(24, speed), 4);
					later(5 / speed, () -> {
						FxParticle.spawn("beam", FxParticle.Face.UPRIGHT, x, y + 1.5 * s, z, c, 1.0f * s, 1.6f * s, 0.7f, life(18, speed), 3);
						int n = (int) Math.round(12 * dens);
						for (int i = 0; i < n; i++) {
							double a = i * 2.399963, r = 1.4 * s * Math.sqrt(jitter(i, 30));
							star(x + Math.cos(a) * r, y + 0.1, z + Math.sin(a) * r, color(fx, i / (double) n), 0.15f * s, life(22 + 8 * jitter(i, 31), speed))
									.velocity(0, (0.05 + 0.06 * jitter(i, 32)) * speed, 0, 0.97F);
						}
					});
				}
				case "LIGHTNING" -> { // a lightning bolt strikes down, flash, a ring on the ground and sparks
					glow(x, y + 1.0, z, light(c, 0.8), 1.4f * s, 3.0f * s, 0.9f, life(6, speed));
					for (int k = 0; k < 3; k++) {
						final int kk = k;
						later(kk * 2 / speed, () -> FxParticle.spawn("bolt", FxParticle.Face.UPRIGHT, x + (kk - 1) * 0.15 * s, y + 2.6 * s, z,
								kk == 1 ? light(c, 0.7) : c, 2.6f * s, 2.6f * s, 1f, life(7, speed), 0).flickering());
					}
					flat("ring_core", x, y, z, hot, 0.3f * s, 2.0f * s, 1f, life(12, speed), 0);
					flat("ring_glow", x, y, z, c, 0.3f * s, 2.2f * s, 0.9f, life(14, speed), 0);
					int n = (int) Math.round(12 * dens);
					for (int i = 0; i < n; i++) {
						double a = i * 2.399963, v = (0.18 + 0.12 * jitter(i, 33)) * s * speed;
						star(x, y + 0.2, z, hot, (0.14f + 0.08f * (float) jitter(i, 34)) * s, life(14, speed))
								.velocity(Math.cos(a) * v, (0.12 + 0.12 * jitter(i, 35)) * speed, Math.sin(a) * v, 0.9F).falling(0.6f);
					}
				}
				case "SOULS" -> { // ghostly lights leave the body and spiral upwards
					flat("glow", x, y, z, c, 0.8f * s, 1.6f * s, 0.5f, life(20, speed), 3);
					int n = (int) Math.round(9 * dens);
					for (int i = 0; i < n; i++) {
						final int ii = i;
						later(jitter(i, 36) * 8 / speed, () -> {
							double a = ii * 2.399963, r = 0.35 * s;
							FxParticle.spawn("wisp", FxParticle.Face.CAMERA, x + Math.cos(a) * r, y + 0.6 + jitter(ii, 37) * 0.8, z + Math.sin(a) * r,
									ii % 3 == 0 ? hot : color(fx, ii / (double) n), 0.35f * s, 0.15f * s, 0.95f, life(30, speed), 3)
									.velocity(Math.cos(a + 1.4) * 0.05 * speed, (0.07 + 0.04 * jitter(ii, 38)) * speed, Math.sin(a + 1.4) * 0.05 * speed, 0.99F);
						});
					}
				}
				case "SHATTER" -> { // the body bursts into glowing crystal shards
					glow(x, y + 1.0, z, hot, 0.6f * s, 1.8f * s, 0.85f, life(7, speed));
					face("ring_core", x, y + 1.0, z, hot, 0.3f * s, 1.6f * s, 1f, life(9, speed));
					int n = (int) Math.round(16 * dens);
					for (int i = 0; i < n; i++) {
						double u = (i + 0.5) / n, yy = 0.2 + 0.8 * (1 - u), r = Math.sqrt(1 - yy * yy), a = i * 2.399963;
						double v = (0.2 + 0.14 * jitter(i, 39)) * s * speed;
						FxParticle.spawn("shard", FxParticle.Face.CAMERA, x, y + 1.0, z, jitter(i, 40) < 0.35 ? hot : color(fx, u),
								(0.22f + 0.14f * (float) jitter(i, 41)) * s, 0.12f * s, 1f, life(22 + 8 * jitter(i, 42), speed), 0)
								.velocity(Math.cos(a) * r * v, yy * v * 1.2, Math.sin(a) * r * v, 0.94F).falling(0.9f)
								.turning((float) ((jitter(i, 43) - 0.5) * 0.6));
					}
				}
				case "GALAXY" -> { // a spinning galaxy opens on the ground, stars circle around it
					flat("swirl", x, y, z, c, 0.4f * s, 2.4f * s, 1f, life(30, speed), 4).turning(0.22f);
					flat("swirl", x, y + 0.02, z, hot, 0.3f * s, 1.4f * s, 0.7f, life(26, speed), 6).turning(0.3f);
					glow(x, y + 0.4, z, hot, 0.5f * s, 1.2f * s, 0.6f, life(16, speed));
					int n = (int) Math.round(14 * dens);
					for (int i = 0; i < n; i++) {
						double a = i * 2.399963, r = (0.6 + 1.4 * jitter(i, 44)) * s;
						star(x + Math.cos(a) * r, y + 0.15 + jitter(i, 45) * 0.4, z + Math.sin(a) * r, color(fx, i / (double) n), 0.14f * s, life(24, speed))
								.velocity(-Math.sin(a) * 0.08 * speed, 0.01, Math.cos(a) * 0.08 * speed, 0.96F);
					}
				}
				case "SUPERNOVA" -> { // a huge star bursts: rays, a flash, two rings and a wave on the ground
					glow(x, y + 1.0, z, light(c, 0.85), 0.8f * s, 3.2f * s, 1f, life(9, speed));
					face("rays", x, y + 1.0, z, hot, 0.6f * s, 3.4f * s, 1f, life(14, speed)).turning(0.05f);
					face("rays", x, y + 1.0, z, c, 0.4f * s, 2.6f * s, 0.8f, life(16, speed)).turning(-0.07f);
					face("ring_glow", x, y + 1.0, z, c, 0.3f * s, 3.0f * s, 0.9f, life(14, speed));
					later(2 / speed, () -> {
						flat("ring_glow", x, y, z, c, 0.6f * s, 3.0f * s, 0.95f, life(18, speed), 0);
						flat("ring_core", x, y, z, hot, 0.6f * s, 2.8f * s, 1f, life(16, speed), 0);
					});
				}
				default -> { // SHOCKWAVE: two glowing rings on the ground (like in the video), the inner one follows
					if (!oldShockwave) {
						shockwave(fx, x, y, z, s, speed);
						return;
					}
					glow(x, y + 0.05, z, hot, 0.8f * s, 1.6f * s, 0.55f, life(7, speed), true);
					flat("ring_glow", x, y, z, c, 1.25f * s, 1.75f * s, 0.95f, life(18, speed), 0);
					flat("ring_core", x, y, z, hot, 1.25f * s, 1.6f * s, 1f, life(15, speed), 0);
					later(2 / speed, () -> {
						flat("ring_glow", x, y, z, c, 0.55f * s, 1.45f * s, 0.95f, life(20, speed), 0);
						flat("ring_core", x, y, z, hot, 0.55f * s, 1.35f * s, 1f, life(17, speed), 0);
					});
				}
			}
		} finally {
			FxParticle.groundNow = Double.NaN;
		}
	}

	/** Tests: the shockwave as it was before 1.2.14 (for pictures before / after). */
	static boolean oldShockwave;

	/**
	 * The shockwave like in the video: a wide, bright ring opens at the target and runs out over the ground (fast at
	 * first, then slower), a bit later a thinner one follows inside it. The outer ring is a band with two bright lines
	 * and a strong glow in the chosen colour; towards the end its glow spreads and gets softer, then both fade out.
	 */
	private static void shockwave(PackMixerConfig.HitFx fx, double x, double y, double z, float s, double speed) {
		int c = fx.rainbow ? color(fx, 0) : fx.color & 0xFFFFFF; // the colour as chosen, like in the video (light, glowing)
		int line = light(c, 0.42), edge = light(c, 0.3);
		float big = 1.75f * s;
		int life = life(14, speed);
		// outer ring: glow, two lines (inner and outer edge of the band), a soft halo that spreads later
		flat("ring_glow", x, y, z, c, 0.24f * big, 1.07f * big, 1f, life + 1, 0);
		flat("ring_core", x, y, z, line, 0.22f * big, 0.97f * big, 1f, life, 0);
		flat("ring_core", x, y, z, edge, 0.25f * big, 1.1f * big, 0.85f, life - 1, 0);
		flat("ring_glow", x, y, z, c, 0.26f * big, 1.16f * big, 0.42f, life + 2, life / 3);
		// inner ring, a moment later: thinner, less glow, ends at about three quarters of the outer one
		later(5 / speed, () -> {
			int c2 = fx.rainbow ? color(fx, 0.5) : c;
			flat("ring_glow", x, y, z, c2, 0.3f * big, 0.8f * big, 0.95f, life(15, speed), 0);
			flat("ring_core", x, y, z, line, 0.28f * big, 0.75f * big, 1f, life(14, speed), 0);
			flat("ring_glow", x, y, z, c2, 0.32f * big, 0.9f * big, 0.3f, life(16, speed), life(5, speed));
		});
	}

	private static int life(double ticks, double speed) {
		return Math.max(3, (int) Math.round(ticks / speed));
	}

	/** Picture lying flat (a hair above y so it doesn't flicker with the ground). */
	private static FxParticle flat(String tex, double x, double y, double z, int rgb, float from, float to, float alpha, int life, int fadeIn) {
		FxParticle p = FxParticle.spawn(tex, FxParticle.Face.FLAT, x, y + 0.04, z, rgb, from, to, alpha, life, fadeIn);
		return p != null ? p : dummy();
	}

	private static FxParticle face(String tex, double x, double y, double z, int rgb, float from, float to, float alpha, int life) {
		FxParticle p = FxParticle.spawn(tex, FxParticle.Face.CAMERA, x, y, z, rgb, from, to, alpha, life, 0);
		return p != null ? p : dummy();
	}

	private static void glow(double x, double y, double z, int rgb, float from, float to, float alpha, int life) {
		glow(x, y, z, rgb, from, to, alpha, life, false);
	}

	private static void glow(double x, double y, double z, int rgb, float from, float to, float alpha, int life, boolean ground) {
		if (ground) flat("glow", x, y, z, rgb, from, to, alpha, life, 0);
		else face("glow", x, y, z, rgb, from, to, alpha, life);
	}

	private static FxParticle star(double x, double y, double z, int rgb, float size, int life) {
		FxParticle p = FxParticle.spawn("star", FxParticle.Face.CAMERA, x, y, z, rgb, size, size * 0.2f, 1f, life, 0);
		return p != null ? p : dummy();
	}

	/** Only reached without a world; play() checks that first. */
	private static FxParticle dummy() {
		throw new IllegalStateException("no world for effects");
	}

	/** Hue, saturation, brightness (0..1) of an RGB colour. */
	public static float[] toHsv(int rgb) {
		float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		float h = 0;
		if (d > 0) {
			if (max == r) h = ((g - b) / d) % 6;
			else if (max == g) h = (b - r) / d + 2;
			else h = (r - g) / d + 4;
			h /= 6;
			if (h < 0) h += 1;
		}
		return new float[]{h, max == 0 ? 0 : d / max, max};
	}

	public static int fromHsv(float h, float s, float v) {
		return Mth.hsvToRgb(((h % 1) + 1) % 1, Mth.clamp(s, 0, 1), Mth.clamp(v, 0, 1)) & 0xFFFFFF;
	}
}
