package de.philjoel.packmixer;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleTypes;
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
	public static final String[] TYPES = {"SHOCKWAVE", "BURST", "PILLAR", "NOVA", "VORTEX", "HALO"};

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
		if (mc.level == null) {
			LATER.clear();
			return;
		}
		List<Runnable> due = new ArrayList<>();
		for (Iterator<Object[]> it = LATER.iterator(); it.hasNext(); ) {
			Object[] l = it.next();
			int left = (int) l[0] - 1;
			if (left <= 0) {
				it.remove();
				due.add((Runnable) l[1]);
			} else l[0] = left;
		}
		due.forEach(Runnable::run);
	}

	private static void later(double ticks, Runnable r) {
		int t = (int) Math.round(ticks);
		if (t <= 0) r.run();
		else LATER.add(new Object[]{t, r});
	}

	/** Colour of one particle (rainbow: every particle a bit further around the colour wheel). */
	static int color(PackMixerConfig.HitFx fx, double along) {
		if (fx.rainbow) return Mth.hsvToRgb((float) ((along + (System.currentTimeMillis() % 4000) / 4000.0) % 1.0), 0.65F, 1.0F);
		return fx.color & 0xFFFFFF;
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
	public static void play(PackMixerConfig.HitFx fx, Vec3 at, double power) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.player.position().distanceToSqr(at) > 64 * 64) return;
		if (AutoTest.ENABLED) PackMixerClient.LOGGER.info("autotest: FX {} at {}", fx.type, at);
		double size = Mth.clamp(fx.size, 0.25, 2.0) * power;
		double speed = Mth.clamp(fx.speed, 0.25, 2.0);
		double dens = Mth.clamp(fx.density, 0.25, 2.0);
		int n = (int) Math.round(40 * dens);
		Vec3 chest = at.add(0, 1.0, 0);
		switch (fx.type) {
			case "BURST" -> {
				flash(fx, chest, size, dens);
				for (int i = 0; i < n * 2; i++) {
					double u = i / (double) (n * 2);
					// directions evenly over a ball (golden spiral), every ray a bit different in length
					double y = 1 - 2 * u, r = Math.sqrt(1 - y * y), a = i * 2.399963;
					Vec3 dir = new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
					double len = (1.6 + 0.8 * jitter(i, 1)) * size;
					int c = color(fx, u);
					trail(chest.add(dir.scale(0.15)), chest.add(dir.scale(len)), jitter(i, 2) < 0.3 ? light(c, 0.5) : c, speed, 9 + (int) (4 * jitter(i, 3)));
				}
				// inner bright shell, faster
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, y = 1 - 2 * u, r = Math.sqrt(1 - y * y), a = i * 2.399963 + 0.7;
					Vec3 dir = new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
					trail(chest, chest.add(dir.scale(0.9 * size)), light(color(fx, u), 0.7), speed, 6);
				}
				sparks(fx, chest, 1.3 * size, n / 2, speed);
				later(5 / speed, () -> embers(fx, chest, 1.4 * size, n / 3, speed));
			}
			case "PILLAR" -> {
				ground(fx, at, 1.3 * size, n, speed);
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					double rr = 0.7 * size;
					Vec3 base = at.add(Math.cos(a) * rr, 0.05, Math.sin(a) * rr);
					double h = (2.6 + 1.6 * jitter(i, 4)) * size, twist = 0.6;
					Vec3 top = at.add(Math.cos(a + twist) * rr * 0.55, h, Math.sin(a + twist) * rr * 0.55);
					int c = color(fx, u);
					trail(base, top, (i & 1) == 0 ? c : light(c, 0.45), speed, 13 + (int) (5 * jitter(i, 5)));
				}
				// a bright beam in the middle
				for (int i = 0; i < Math.max(6, n / 3); i++) {
					double j = jitter(i, 6);
					spark(ParticleTypes.END_ROD, at.add((j - 0.5) * 0.3 * size, 0.1 + j * 0.6, (jitter(i, 7) - 0.5) * 0.3 * size),
							0, (0.18 + 0.22 * jitter(i, 8)) * size * speed, 0);
				}
				later(9 / speed, () -> crown(fx, at.add(0, 3.2 * size, 0), 0.9 * size, n / 2, speed));
			}
			case "NOVA" -> {
				flash(fx, at.add(0, 0.3, 0), size * 0.8, dens);
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					Vec3 from = at.add(Math.cos(a) * 0.4, 0.2, Math.sin(a) * 0.4);
					Vec3 to = at.add(Math.cos(a) * 2.3 * size, 2.1 * size, Math.sin(a) * 2.3 * size);
					trail(from, to, color(fx, u), speed, 12);
					Vec3 to2 = at.add(Math.cos(a + 0.2) * 1.4 * size, 2.7 * size, Math.sin(a + 0.2) * 1.4 * size);
					if ((i & 1) == 0) trail(from, to2, light(color(fx, u), 0.55), speed, 14);
				}
				later(3 / speed, () -> ring(fx, at, 2.2 * size, speed, 0.1));
				sparks(fx, chest, 0.9 * size, n / 3, speed);
				later(6 / speed, () -> embers(fx, at.add(0, 1.8 * size, 0), 1.6 * size, n / 3, speed));
			}
			case "VORTEX" -> {
				ground(fx, at, 1.6 * size, n, speed);
				int steps = 14;
				for (int k = 0; k < steps; k++) {
					final int kk = k;
					later(k * 0.7 / speed, () -> {
						double hgt = kk / (double) steps;
						for (int strand = 0; strand < 3; strand++) {
							double a = hgt * Math.PI * 4 + strand * Math.PI * 2 / 3;
							double r = (1.1 - 0.6 * hgt) * size;
							Vec3 p = at.add(Math.cos(a) * r, 0.1 + hgt * 3.0 * size, Math.sin(a) * r);
							Vec3 q = at.add(Math.cos(a + 0.5) * r * 0.9, 0.1 + (hgt + 0.06) * 3.0 * size, Math.sin(a + 0.5) * r * 0.9);
							int c = color(fx, (hgt + strand / 3.0) % 1);
							trail(p, q, strand == 0 ? light(c, 0.5) : c, speed, 8);
							dust(p, c, light(c, 0.6), 1.1f * (float) Math.max(0.6, size));
						}
					});
				}
				later(steps * 0.7 / speed, () -> crown(fx, at.add(0, 3.1 * size, 0), 0.6 * size, n / 2, speed));
			}
			case "HALO" -> {
				Vec3 top = at.add(0, 2.4 * size, 0);
				// light falling into the halo, then the halo opens and rains down sparks
				for (int i = 0; i < n; i++) {
					double u = i / (double) n, a = u * Math.PI * 2;
					Vec3 from = at.add(Math.cos(a) * 1.8 * size, 0.1, Math.sin(a) * 1.8 * size);
					Vec3 to = top.add(Math.cos(a) * 0.7 * size, 0, Math.sin(a) * 0.7 * size);
					trail(from, to, color(fx, u), speed, 10);
				}
				later(8 / speed, () -> {
					for (int w = 0; w < 2; w++) {
						double r = (0.7 + w * 0.25) * size;
						int m = (int) (n * (1 + w * 0.4));
						for (int i = 0; i < m; i++) {
							double u = i / (double) m, a = u * Math.PI * 2;
							Vec3 p = top.add(Math.cos(a) * r, w * 0.08, Math.sin(a) * r);
							int c = color(fx, u);
							dust(p, w == 0 ? light(c, 0.6) : c, c, 1.3f);
						}
					}
					for (int i = 0; i < n / 2; i++) {
						double a = i * 2.399963, r = (0.3 + 0.6 * jitter(i, 9)) * size;
						spark(ParticleTypes.END_ROD, top.x + Math.cos(a) * r, top.y, top.z + Math.sin(a) * r, 0, -0.06 * speed, 0);
					}
					ring(fx, at, 2.0 * size, speed, 0.1);
				});
			}
			default -> { // SHOCKWAVE: three rings over the ground, one after the other, with sparks at the edge
				flash(fx, at.add(0, 0.4, 0), size * 0.7, dens);
				ring(fx, at, size * 3.2, speed, 0.1);
				later(3 / speed, () -> ring(fx, at, size * 2.3, speed, 0.18));
				later(6 / speed, () -> ring(fx, at, size * 1.5, speed, 0.26));
				int m = Math.max(8, n / 2);
				for (int i = 0; i < m; i++) {
					double a = i * Math.PI * 2 / m + jitter(i, 10) * 0.3, r = (2.6 + 0.6 * jitter(i, 11)) * size;
					final double fa = a, fr = r;
					later(5 / speed, () -> spark(ParticleTypes.ELECTRIC_SPARK, at.x + Math.cos(fa) * fr, at.y + 0.15, at.z + Math.sin(fa) * fr,
							0, 0.12 + 0.1 * jitter((int) (fa * 100), 12), 0));
				}
				later(4 / speed, () -> ground(fx, at, 3.2 * size, (int) (n * 1.5), speed));
			}
		}
	}

	/** A ring of light running outwards over the ground. */
	private static void ring(PackMixerConfig.HitFx fx, Vec3 at, double radius, double speed, double lift) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		int n = (int) Math.round(56 * Mth.clamp(fx.density, 0.25, 2.0) * Math.max(0.6, radius / 3.0));
		Vec3 c = at.add(0, lift, 0);
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2;
			Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
			int col = color(fx, u);
			trail(c.add(dir.scale(0.25)), c.add(dir.scale(radius * (0.94 + 0.06 * jitter(i, 13)))), (i % 3 == 0) ? light(col, 0.55) : col, speed, 12);
		}
	}

	/** A glowing outline on the ground that stays for a moment and fades from the colour to dark. */
	private static void ground(PackMixerConfig.HitFx fx, Vec3 at, double radius, int n, double speed) {
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2;
			int c = color(fx, u);
			dust(at.add(Math.cos(a) * radius, 0.08, Math.sin(a) * radius), light(c, 0.3), dark(c, 0.55), 0.9f);
		}
	}

	/** Short bright flash in the middle: big soft dots and white sparks flying out. */
	private static void flash(PackMixerConfig.HitFx fx, Vec3 c, double size, double dens) {
		int col = color(fx, 0);
		for (int i = 0; i < 5; i++) {
			double j = jitter(i, 14) - 0.5, k = jitter(i, 15) - 0.5;
			dust(c.add(j * 0.4 * size, k * 0.4 * size, (j * k) * 0.8 * size), light(col, 0.85), col, (float) Mth.clamp(2.6 * size, 1.0, 4.0));
		}
		int m = (int) Math.round(12 * dens);
		for (int i = 0; i < m; i++) {
			double u = (i + 0.5) / m, y = 1 - 2 * u, r = Math.sqrt(1 - y * y), a = i * 2.399963;
			double v = (0.18 + 0.12 * jitter(i, 16)) * size;
			spark(ParticleTypes.END_ROD, c.x, c.y, c.z, Math.cos(a) * r * v, y * v, Math.sin(a) * r * v);
		}
	}

	/** Bigger glowing dots that hang in the air and change from light to the colour. */
	private static void sparks(PackMixerConfig.HitFx fx, Vec3 c, double radius, int n, double speed) {
		for (int i = 0; i < n; i++) {
			double u = i / (double) Math.max(1, n);
			double a = i * 2.399963, y = Math.sin(i * 1.7) * radius;
			double rr = radius * (0.8 + 0.4 * jitter(i, 17));
			Vec3 p = c.add(Math.cos(a) * rr, y, Math.sin(a) * rr);
			int col = color(fx, u);
			dust(p, light(col, 0.7), col, (float) (1.0 + 0.8 * jitter(i, 18)));
		}
	}

	/** Small lights that drift up slowly after the hit. */
	private static void embers(PackMixerConfig.HitFx fx, Vec3 c, double radius, int n, double speed) {
		for (int i = 0; i < n; i++) {
			double a = i * 2.399963, r = radius * Math.sqrt(jitter(i, 19));
			spark(ParticleTypes.END_ROD, c.x + Math.cos(a) * r, c.y + (jitter(i, 20) - 0.5) * radius, c.z + Math.sin(a) * r,
					0, (0.02 + 0.04 * jitter(i, 21)) * speed, 0);
		}
	}

	/** Small burst on top (end of a pillar / vortex). */
	private static void crown(PackMixerConfig.HitFx fx, Vec3 c, double radius, int n, double speed) {
		for (int i = 0; i < n; i++) {
			double u = i / (double) n, a = u * Math.PI * 2, up = 0.3 + 0.5 * jitter(i, 22);
			Vec3 to = c.add(Math.cos(a) * radius * 1.6, up * radius, Math.sin(a) * radius * 1.6);
			int col = color(fx, u);
			trail(c, to, (i & 1) == 0 ? light(col, 0.5) : col, speed, 8);
		}
		embers(fx, c, radius, Math.max(4, n / 3), speed);
	}

	private static void dust(Vec3 p, int from, int to, float scale) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		mc.level.addParticle(new DustColorTransitionOptions(from, to, Mth.clamp(scale, 0.1F, 4.0F)), p.x, p.y, p.z, 0, 0, 0);
	}

	private static void spark(net.minecraft.core.particles.SimpleParticleType type, Vec3 p, double vx, double vy, double vz) {
		spark(type, p.x, p.y, p.z, vx, vy, vz);
	}

	private static void spark(net.minecraft.core.particles.SimpleParticleType type, double x, double y, double z, double vx, double vy, double vz) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) mc.level.addParticle(type, x, y, z, vx, vy, vz);
	}

	private static void trail(Vec3 from, Vec3 to, int rgb, double speed, int ticks) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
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
