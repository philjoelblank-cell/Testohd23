package de.philjoel.packmixer;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.TrailParticleOption;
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
	public static final String[] TYPES = {"SHOCKWAVE", "BURST", "PILLAR", "NOVA"};

	/** Entities you hit, and when: a death within a few seconds counts as your kill. */
	private static final Map<Integer, Long> HIT = new HashMap<>();
	/** Rings that start a little later (second wave). */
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
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		// mace smash: falling far enough with a mace in the hand
		if (s.maceFx.enabled && player.getMainHandItem().is(Items.MACE) && player.fallDistance > 1.5 && !player.onGround())
			play(s.maceFx, target.position(), Math.min(2.0, 1.0 + player.fallDistance / 10.0));
	}

	/** From the entity event packet: 3 = death, 35 = totem pop. */
	public static void onEntityEvent(Entity entity, byte event) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (event == 35 && s.totemFx.enabled) play(s.totemFx, entity.position(), 1.0);
		if (event == 3 && s.killFx.enabled && entity instanceof LivingEntity) {
			Long at = HIT.remove(entity.getId());
			if (at == null || System.currentTimeMillis() - at > 5000) return;
			boolean isPlayer = entity instanceof Player;
			if (isPlayer ? s.killFxPlayers : s.killFxMobs) play(s.killFx, entity.position(), 1.0);
		}
	}

	public static void tick(Minecraft mc) {
		long now = System.currentTimeMillis();
		HIT.values().removeIf(t -> now - t > 10000);
		for (Iterator<Object[]> it = LATER.iterator(); it.hasNext(); ) {
			Object[] l = it.next();
			int left = (int) l[0] - 1;
			if (left <= 0) {
				it.remove();
				ring((PackMixerConfig.HitFx) l[1], (Vec3) l[2], (double) l[3], (double) l[4]);
			} else l[0] = left;
		}
	}

	/** Colour of one particle (rainbow: every particle a bit further around the colour wheel). */
	static int color(PackMixerConfig.HitFx fx, double along) {
		if (fx.rainbow) return Mth.hsvToRgb((float) ((along + (System.currentTimeMillis() % 4000) / 4000.0) % 1.0), 0.65F, 1.0F);
		return fx.color & 0xFFFFFF;
	}

	/** Shows an effect at a position (feet of the entity). @param power 1 = normal, bigger for heavy mace hits */
	public static void play(PackMixerConfig.HitFx fx, Vec3 at, double power) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.player.position().distanceToSqr(at) > 64 * 64) return;
		if (AutoTest.ENABLED) PackMixerClient.LOGGER.info("autotest: FX {} at {}", fx.type, at);
		double size = Mth.clamp(fx.size, 0.25, 2.0) * power;
		double speed = Mth.clamp(fx.speed, 0.25, 2.0);
		int n = (int) Math.round(40 * Mth.clamp(fx.density, 0.25, 2.0));
		switch (fx.type) {
			case "BURST" -> {
				Vec3 c = at.add(0, 1.0, 0);
				for (int i = 0; i < n * 2; i++) {
					double u = i / (double) (n * 2);
					// directions evenly over a ball (golden spiral)
					double y = 1 - 2 * u, r = Math.sqrt(1 - y * y), a = i * 2.399963;
					Vec3 dir = new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
					trail(c, c.add(dir.scale(2.0 * size)), color(fx, u), speed, 10);
				}
				sparks(fx, c, 1.2 * size, n / 2);
			}
			case "PILLAR" -> {
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					Vec3 base = at.add(Math.cos(a) * 0.7 * size, 0.05, Math.sin(a) * 0.7 * size);
					trail(base, base.add(0, (2.5 + 1.5 * ((i * 7) % 5) / 5.0) * size, 0), color(fx, u), speed, 14);
				}
				ring(fx, at, size * 1.2, speed);
			}
			case "NOVA" -> {
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					Vec3 from = at.add(Math.cos(a) * 0.4, 0.2, Math.sin(a) * 0.4);
					Vec3 to = at.add(Math.cos(a) * 2.2 * size, 2.0 * size, Math.sin(a) * 2.2 * size);
					trail(from, to, color(fx, u), speed, 12);
				}
				sparks(fx, at.add(0, 1.0, 0), 0.8 * size, n / 3);
			}
			default -> { // SHOCKWAVE: two rings over the ground, the second a moment later
				ring(fx, at, size * 3.0, speed);
				LATER.add(new Object[]{Math.max(1, (int) Math.round(4 / speed)), fx, at, size * 2.0, speed});
			}
		}
	}

	private static void ring(PackMixerConfig.HitFx fx, Vec3 at, double radius, double speed) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		int n = (int) Math.round(48 * Mth.clamp(fx.density, 0.25, 2.0) * Math.max(0.6, radius / 3.0));
		Vec3 c = at.add(0, 0.1, 0);
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2;
			Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
			trail(c.add(dir.scale(0.3)), c.add(dir.scale(radius)), color(fx, u), speed, 12);
		}
	}

	/** Bigger glowing dots that hang in the air for a moment. */
	private static void sparks(PackMixerConfig.HitFx fx, Vec3 c, double radius, int n) {
		Minecraft mc = Minecraft.getInstance();
		for (int i = 0; i < n; i++) {
			double u = i / (double) Math.max(1, n);
			double a = i * 2.399963, y = Math.sin(i * 1.7) * radius;
			Vec3 p = c.add(Math.cos(a) * radius, y, Math.sin(a) * radius);
			mc.level.addParticle(new DustParticleOptions(color(fx, u), 1.4F), p.x, p.y, p.z, 0, 0, 0);
		}
	}

	private static void trail(Vec3 from, Vec3 to, int rgb, double speed, int ticks) {
		Minecraft mc = Minecraft.getInstance();
		int duration = Math.max(3, (int) Math.round(ticks / speed));
		mc.level.addParticle(new TrailParticleOption(to, rgb, duration), from.x, from.y, from.z, 0, 0, 0);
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
