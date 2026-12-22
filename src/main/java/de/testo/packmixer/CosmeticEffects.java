package de.testo.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

/**
 * The effect cosmetics, for you and for other players using the mod. Built like the mace shockwave: our own glowing
 * pictures (glow, flame, snowflake, petal, heart, note, orb ...) instead of Minecraft particles, fully lit and
 * soft, every piece moving along with its player.
 * <p>
 * Nothing ever touches the skin: every piece keeps a minimum distance from the body that depends on the height
 * (legs and swinging arms reach further out than the head), or sits above the head.
 */
public final class CosmeticEffects {
	// the player being worked on (set per player in tick)
	private static Player P;
	private static double X, Y, Z, H, YAW;
	private static int T;
	private static RandomSource RND;

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		if (FxParticle.sprite("glow") == null) return;
		for (Player p : mc.level.players()) {
			if (p.isInvisible() || p.isSpectator() || p.distanceToSqr(mc.player) > 48 * 48) continue;
			boolean self = p == mc.player;
			if (self && mc.options.getCameraType().isFirstPerson() && !PackMixerConfig.settings().effectsFirstPerson) continue;
			Cosmetics.Loadout l = Cosmetics.of(p.getUUID());
			if (l.isEmpty()) continue;
			P = p;
			X = p.getX();
			Y = p.getY();
			Z = p.getZ();
			H = p.getBbHeight();
			YAW = Math.toRadians(p.yBodyRot);
			HYAW = Math.toRadians(p.getYHeadRot());
			T = p.tickCount;
			RND = p.getRandom();
			try {
				aura(l.effect());
				head(l.head());
				face(l.face());
				mantle(l.mantle());
				leg(l.leg());
				back(l.back());
			} catch (Exception ignored) {
				// an effect must never crash the game
			}
		}
		P = null;
	}

	private static final RandomSource PREVIEW_RND = RandomSource.create();

	/**
	 * One tick of your effects for the cosmetics menu preview: exactly the same code as in the world, around a
	 * figure standing at 0,0,0 and turned like the figure in the menu. The pieces go into FxParticle.PREVIEW_LIST.
	 */
	static void previewTick(Minecraft mc, int tick, double bodyYawDeg) {
		if (mc.player == null || FxParticle.sprite("glow") == null) return;
		Cosmetics.Loadout l = Cosmetics.of(mc.player.getUUID());
		if (l.isEmpty() || !PackMixerConfig.settings().cosmeticsEnabled) return;
		P = mc.player;
		X = 0;
		Y = 0;
		Z = 0;
		H = 1.8;
		YAW = Math.toRadians(bodyYawDeg);
		HYAW = YAW;
		T = tick;
		RND = PREVIEW_RND;
		FxParticle.PREVIEW = true;
		try {
			aura(l.effect());
			head(l.head());
			face(l.face());
			mantle(l.mantle());
			leg(l.leg());
			back(l.back());
		} catch (Exception ignored) {
		} finally {
			FxParticle.PREVIEW = false;
			P = null;
		}
	}

	/** One tick of a single effect for its card in the menu; its pieces go into the card's own list. */
	static void previewEffect(Minecraft mc, int tick, double bodyYawDeg, String id, java.util.List<FxParticle> into) {
		if (mc.player == null || FxParticle.sprite("glow") == null) return;
		P = mc.player;
		X = Y = Z = 0;
		H = 1.8;
		YAW = HYAW = Math.toRadians(bodyYawDeg);
		T = tick;
		RND = PREVIEW_RND;
		FxParticle.PREVIEW = true;
		int before = FxParticle.PREVIEW_LIST.size();
		try {
			aura(id);
		} catch (Exception ignored) {
		} finally {
			FxParticle.PREVIEW = false;
			P = null;
			var made = FxParticle.PREVIEW_LIST.subList(before, FxParticle.PREVIEW_LIST.size());
			into.addAll(made);
			made.clear();
		}
		FxParticle.tickPreview(into);
	}

	// ---------------------------------------------------------------- distance from the body

	/**
	 * Smallest distance from the middle of the player at height y (above the feet) that is always outside the skin:
	 * legs swing out to ~0.55, hands to ~0.72 while sprinting, the head is narrow, above it everything is free.
	 */
	static double clear(double y) {
		double h = H / 1.8; // crouching / small players
		if (y < 0.0) return 0.45;
		if (y < 0.62 * h) return 0.62;
		if (y < 1.45 * h) return 0.82;
		if (y < H + 0.12) return 0.5;
		return 0.0;
	}

	/** Radius r pushed outside the body at height y for a piece of half size s. */
	static double out(double r, double y, double s) {
		return Math.max(r, clear(y) + s);
	}

	// ---------------------------------------------------------------- building blocks

	/** One piece at an offset from the feet, moving along with the player. */
	private static FxParticle fx(String tex, FxParticle.Face face, double ox, double oy, double oz, int rgb,
			float s0, float s1, float alpha, int life, int fadeIn) {
		if (tex.equals("twinkle")) { // thin rays: bigger, so they read from a distance
			s0 *= 1.45F;
			s1 *= 1.45F;
		}
		FxParticle q = FxParticle.spawn(tex, face, X + ox, Y + oy, Z + oz, rgb, s0, s1, alpha, life, fadeIn);
		if (q != null) {
			q.follow(P);
			// soft light around the bright pieces, like around the shockwave
			switch (tex) {
				case "flame", "orb", "bolt", "ember", "soul" -> q.halo(2.2F, 0.35F);
				case "heart", "note", "twinkle", "rune", "snowflake", "shard", "code0", "code1", "code2", "code3" -> q.halo(1.9F, 0.25F);
				default -> {
				}
			}
		}
		return q;
	}

	/** Soft glow (camera facing). */
	private static FxParticle glow(double ox, double oy, double oz, int rgb, float s0, float s1, float alpha, int life) {
		return fx("glow", FxParticle.Face.CAMERA, ox, oy, oz, rgb, s0, s1, alpha, life, 1);
	}

	/** Point on a circle of radius r around the player at height y, angle a. */
	private static double cx(double a, double r) {
		return Math.cos(a) * r;
	}

	private static double cz(double a, double r) {
		return Math.sin(a) * r;
	}

	/** A glowing comet head with a short soft tail of fading glows behind it (on a circle around you). */
	private static void comet(double a, double y, double r, double da, double dy, int head, int tail, float size, int life) {
		for (int k = 0; k < 3; k++) { // three steps per tick, so the tail is smooth
			double aa = a - da * k / 3.0, yy = y - dy * k / 3.0;
			double rr = out(r, yy, size);
			glow(cx(aa, rr), yy, cz(aa, rr), k == 0 ? head : tail, size, size * 0.15f, 0.95f, life);
		}
		double rr = out(r, y, size);
		glow(cx(a, rr), y, cz(a, rr), 0xFFFFFF, size * 0.45f, size * 0.1f, 1f, 3);
	}

	/** Flat glowing ring around you at height y (seen from everywhere, open in the middle). */
	private static FxParticle ring(String tex, double y, double radius, int rgb, float alpha, int life) {
		// ring_glow is visible from 0.63 of its size outwards, ring_core from 0.77
		double inner = tex.equals("ring_core") ? 0.77 : 0.63;
		double peak = tex.equals("ring_core") ? 0.81 : 0.8;
		float s = (float) Math.max(radius / peak, clear(y) / inner);
		return fx(tex, FxParticle.Face.FLAT, 0, y, 0, rgb, s, s, alpha, life, 0);
	}

	private static int hsv(double h) {
		return BuiltinPacks.hsv((float) (h - Math.floor(h)), 0.8f, 1f);
	}

	private static double rnd() {
		return RND.nextDouble();
	}

	/** Random angle. */
	private static double ra() {
		return RND.nextDouble() * Math.PI * 2;
	}

	// ---------------------------------------------------------------- effects

	private static void aura(String fx) {
		if (fx.isEmpty()) return;
		double h = H;
		int t = T;
		switch (fx) {
			case "fx_thunder" -> { // golden sparks around you, now and then a lightning strike next to you
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(0.85, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), rnd() < 0.5 ? 0xFFB800 : 0xFFF7C2, 0.09f, 0.01f, 1f, 6, 0);
				}
				if (t % 40 == 0) {
					double a = ra(), r = 1.5;
					fx("bolt", FxParticle.Face.UPRIGHT, cx(a, r), 1.6, cz(a, r), 0xFFF2A0, 1.6f, 1.5f, 1f, 7, 0).flickering();
					glow(cx(a, r), 0.3, cz(a, r), 0xFFD24A, 0.7f, 1.0f, 0.7f, 8);
					fx("ring_glow", FxParticle.Face.FLAT, cx(a, r), 0.04, cz(a, r), 0xFFD24A, 0.2f, 0.9f, 0.9f, 10, 0);
				}
			}
			case "fx_cursed_aura", "fx_fire_aura", "fx_shadow", "fx_demon" -> { // flames climbing around you, embers, smoke
				int c1, c2, sm;
				switch (fx) {
					case "fx_fire_aura" -> { c1 = 0xFF5A12; c2 = 0xFFE27A; sm = 0x2A1A14; }
					case "fx_shadow" -> { c1 = 0x34125E; c2 = 0xB888FF; sm = 0x0A0610; }
					case "fx_demon" -> { c1 = 0xE0120E; c2 = 0xFF9A3A; sm = 0x2A0406; }
					default -> { c1 = 0x8A3CFF; c2 = 0xE0CCFF; sm = 0x14081E; }
				}
				tongues(18, 0.86, fx.equals("fx_shadow") ? 1.3 : 1.85, c1, c2, 0.38f, 0.012);
				tongues(10, 1.0, 0.7, c1, c2, 0.26f, -0.01);
				if (t % 2 == 0) {
					double a = ra(), y = h * (0.4 + rnd() * 0.7), r = out(0.95, y, 0.2);
					fx("smoke", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), sm, 0.2f, 0.42f, 0.7f, 18, 4).velocity(0, 0.04, 0, 0.97f);
				}
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(1.0, y, 0.05);
					fx("ember", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), c2, 0.07f, 0.0f, 1f, 16, 0).velocity(0, 0.05, 0, 1f);
				}
				if (fx.equals("fx_shadow") && t % 2 == 1) {
					double a = ra(), y = rnd() * h, r = out(1.0, y, 0.05);
					fx("ember", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xD0A8FF, 0.07f, 0.0f, 1f, 16, 0).velocity(0, 0.05, 0, 1f);
				}
				glow(0, h * 0.45, 0, fx.equals("fx_shadow") ? 0x7A3CFF : c1, 1.3f, 1.3f, 0.14f, 2);
			}
			case "fx_domain" -> {
				if (t % 2 == 0) {
					double a = ra(), r = 1.2 + rnd() * 0.3;
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), 0.1, cz(a, r), 0xD8C0FF, 0.1f, 0.02f, 1f, 22, 0).velocity(0, 0.06, 0, 1f);
				}
				glow(0, 0.05, 0, 0x7A3CFF, 2.6f, 2.6f, 0.12f, 2);
			}
			case "fx_orbit_rings", "fx_red_rings" -> {
				int c = fx.equals("fx_red_rings") ? 0xFF2A3A : 0xB070FF;
				if (fx.equals("fx_red_rings")) tongues(10, 0.88, 0.6, 0x8A0010, 0xFF5A5A, 0.24f, 0.02);
				if (t % 2 == 0) {
					double a = ra(), y = h * (0.2 + rnd() * 0.7), r = out(1.0, y, 0.06);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), c, 0.1f, 0.0f, 1f, 10, 0);
				}
				glow(0, h * 0.55, 0, c, 1.4f, 1.4f, 0.12f, 2);
			}
			case "fx_heavenly" -> {
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h * 0.5, r = out(1.0 + rnd() * 0.2, y, 0.3);
					fx("smoke", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFFE8B8, 0.22f, 0.38f, 0.45f, 24, 6).velocity(cx(a + 1.57, 0.02), 0.01, cz(a + 1.57, 0.02), 0.98f);
				}
				if (t % 3 == 0) {
					double a = ra(), y = rnd() * h, r = out(1.05, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFFE89A, 0.1f, 0.0f, 1f, 12, 0).velocity(0, 0.03, 0, 1f);
				}
				glow(0, h * 0.5, 0, 0xFFC84A, 1.4f, 1.4f, 0.12f, 2);
			}
			case "fx_thunder_aura", "fx_lightning_burst" -> {
				boolean blue = fx.equals("fx_lightning_burst");
				int c = blue ? 0x8FE8FF : 0xFFE84A;
				if (t % 2 == 0) { // small bolts crackling close around you
					double a = ra(), r = out(0.92, h * 0.5, 0.06);
					fx("bolt", FxParticle.Face.UPRIGHT, cx(a, r), h * (0.25 + rnd() * 0.5), cz(a, r), c, 0.26f, 0.24f, 1f, 3, 0).flickering();
				}
				if (t % 3 == 0) {
					double a = ra(), y = rnd() * h, r = out(0.95, y, 0.04);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFFFFFF, 0.08f, 0.0f, 1f, 4, 0);
				}
				glow(0, h * 0.5, 0, c, 1.0f, 1.0f, 0.1f, 2);
			}
			case "fx_ice_aura" -> {
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(1.0, y, 0.08);
					fx("snowflake", FxParticle.Face.CAMERA, cx(a, r), y + 0.4, cz(a, r), 0xE8FBFF, 0.1f, 0.06f, 1f, 24, 2).falling(0.3f).turning(0.1f);
				}
				if (t % 3 == 0) {
					double a = ra(), r = 0.95;
					fx("shard", FxParticle.Face.CAMERA, cx(a, r), 0.1, cz(a, r), 0x9FE8FF, 0.1f, 0.02f, 1f, 16, 0).velocity(0, 0.06, 0, 1f).turning(0.2f);
				}
				glow(0, 0.4, 0, 0x6FD8FF, 1.6f, 1.6f, 0.14f, 2);
			}
			case "fx_wind_aura" -> {
				for (int i = 0; i < 2; i++) {
					double a = t * 0.3 + i * Math.PI + rnd() * 0.3, y = rnd() * h, r = out(1.0, y, 0.15);
					fx("wisp", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xF0F4FF, 0.24f, 0.1f, 0.6f, 8, 1);
				}
			}
			case "fx_blood_aura" -> {
				tongues(12, 0.88, 0.85, 0x6A0008, 0xE01A2A, 0.28f, 0.01);
				if (t % 2 == 0) {
					double a = ra(), y = h * (0.4 + rnd() * 0.6), r = out(0.95, y, 0.06);
					fx("orb", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xC0081A, 0.06f, 0.05f, 1f, 18, 0).falling(0.8f);
				}
				if (t % 3 == 0) {
					double a = ra(), r = 1.0;
					fx("smoke", FxParticle.Face.CAMERA, cx(a, r), 0.2, cz(a, r), 0x5A0008, 0.3f, 0.5f, 0.6f, 20, 5).velocity(0, 0.015, 0, 0.98f);
				}
				glow(0, h * 0.4, 0, 0xD0101E, 1.3f, 1.3f, 0.13f, 2);
			}
			case "fx_gravity", "fx_void_aura", "fx_rising_cubes" -> {
				if (t % 2 == 0) {
					double a = ra(), r = 1.6, y = rnd() * h;
					fx("shard", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), rnd() < 0.5 ? 0x0A0410 : 0x7A3CFF, 0.12f, 0.03f, 1f, 18, 2)
							.velocity(cx(a, -0.04), fx.equals("fx_rising_cubes") ? 0.04 : -0.005, cz(a, -0.04), 1f).turning(0.2f);
				}
				if (fx.equals("fx_void_aura")) tongues(16, 0.88, 1.3, 0x3A1670, 0xC09AFF, 0.36f, 0.01);
				if (!fx.equals("fx_gravity") && t % 2 == 0) {
					double a = ra(), y = rnd() * h * 0.6, r = out(1.0, y, 0.2);
					fx("smoke", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0x0E0618, 0.25f, 0.5f, 0.7f, 20, 4).velocity(0, 0.02, 0, 0.98f);
				}
				glow(0, h * 0.5, 0, 0x6A1FD0, 1.4f, 1.4f, 0.14f, 2);
			}
			case "fx_star_aura" -> {
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(1.05, y, 0.05);
					fx("star", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFFE07A, 0.1f, 0.02f, 1f, 14, 0).turning(0.15f);
				}
			}
			case "fx_waves" -> {
				if (t % 2 == 0) {
					double a = ra(), r = 1.0, y = h * rnd() * 0.7;
					fx("bubble", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xBFEFFF, 0.07f, 0.05f, 0.9f, 18, 0).velocity(cx(a, 0.02), 0.04, cz(a, 0.02), 0.97f).falling(0.5f);
				}
				if (t % 3 == 0) ring("ring_glow", 0.04, 0.95, 0x2A9AFF, 0.55f, 6).turning(0.06f);
			}
			case "fx_flame_pillars" -> {
				for (int i = 0; i < 7; i++) {
					double a = i / 7.0 * Math.PI * 2, r = 1.06;
					for (int k = 0; k < 2; k++) {
						double ox = (rnd() - 0.5) * 0.12, oz = (rnd() - 0.5) * 0.12;
						fx("flame", FxParticle.Face.CAMERA, cx(a, r) + ox, 0.02, cz(a, r) + oz, k == 0 ? 0xFF5A12 : 0xFFE27A, k == 0 ? 0.5f : 0.3f, 0.06f, 0.95f, 22, 1)
								.velocity(0, 0.11, 0, 0.995f);
					}
				}
			}
			case "fx_sakura" -> {
				if (t % 2 == 0) {
					double a = ra(), r = 0.6 + rnd() * 0.8;
					fx("petal", FxParticle.Face.CAMERA, cx(a, r), h + 0.3, cz(a, r), rnd() < 0.5 ? 0xFFB8D8 : 0xFF8AC0, 0.08f, 0.07f, 1f, 40, 2).falling(0.15f).turning(0.12f);
				}
			}
			case "fx_paper" -> {
				if (t % 4 == 0) {
					double a = ra(), y = rnd() * h, r = out(1.0, y, 0.05);
					fx("rune", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFF3A2A, 0.1f, 0.04f, 1f, 14, 0).velocity(0, 0.02, 0, 1f);
				}
			}
			case "fx_chains", "fx_cursed_chains" -> {
				if (fx.equals("fx_cursed_chains") && t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(1.0, y, 0.15);
					fx("smoke", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0x2A0A40, 0.2f, 0.36f, 0.6f, 16, 4).velocity(0, 0.03, 0, 0.98f);
				}
				if (t % 5 == 0) {
					double a = ra(), y = h * (0.3 + rnd() * 0.5), r = 0.9;
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), fx.equals("fx_chains") ? 0xFFE8B0 : 0xC8A8FF, 0.1f, 0.0f, 1f, 6, 0);
				}
			}
			case "fx_spirit" -> {
				tongues(12, 0.9, 0.8, 0x2A7AFF, 0xA8E8FF, 0.28f, 0.015);
				if (t % 2 == 0) {
					double a = ra(), r = 0.95;
					fx("soul", FxParticle.Face.CAMERA, cx(a, r), 0.2, cz(a, r), 0x8FE8FF, 0.14f, 0.05f, 0.9f, 20, 2).velocity(0, 0.04, 0, 1f);
				}
				glow(0, 0.3, 0, 0x2A7AFF, 1.4f, 1.4f, 0.14f, 2);
			}
			case "fx_energy_rings" -> {
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(0.95, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0x9FFFF0, 0.09f, 0.0f, 1f, 8, 0);
				}
			}
			case "fx_dragon_aura" -> {
				if (t % 2 == 0) {
					double a = ra(), y = h * (0.2 + rnd() * 0.8), r = out(1.0, y, 0.08);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xC8A8FF, 0.1f, 0.0f, 1f, 12, 0).velocity(0, 0.02, 0, 1f);
				}
				glow(0, h * 0.55, 0, 0x7A2CE0, 1.3f, 1.3f, 0.12f, 2);
			}
			default -> {
			}
		}
	}

	/**
	 * Flame tongues around you (the effect sheet look): n columns of soft flames rising from the ground, each with
	 * its own height that slowly changes; the columns slowly go round. Outer layer c1, a smaller brighter core c2.
	 */
	private static void tongues(int n, double r, double hMax, int c1, int c2, float size, double turn) {
		for (int i = 0; i < n; i++) {
			double a = T * turn + i * Math.PI * 2 / n + Math.sin(i * 7.3) * 0.18;
			double rr = Math.max(r + Math.sin(i * 3.1 + T * 0.05) * 0.05, 0.82);
			double ht = hMax * (0.5 + 0.5 * Math.abs(Math.sin(i * 2.7 + T * 0.035)));
			int life = (int) Math.max(6, ht / 0.1);
			float s = size * (0.85f + 0.3f * (float) Math.abs(Math.sin(i * 1.9)));
			fx("flame", FxParticle.Face.CAMERA, cx(a, rr), 0.02, cz(a, rr), c1, s, s * 0.12f, 0.9f, life, 1).velocity(0, 0.1, 0, 0.995f);
			if ((T + i) % 2 == 0)
				fx("flame", FxParticle.Face.CAMERA, cx(a, rr - 0.03), 0.02, cz(a, rr - 0.03), c2, s * 0.6f, s * 0.08f, 1f, (int) (life * 0.7), 1).velocity(0, 0.1, 0, 0.995f);
		}
	}

	private static void head(String id) {
		double y = H + 0.2;
		int t = T;
		switch (id) {
			case "hat_emperorcrown", "hat_wingcrown" -> { // gold sparkles round the crown, now and then a golden feather
				if (t % 4 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.33), y + 0.15 + rnd() * 0.25, cz(a, 0.33), 0xFFE89A, 0.08f, 0.0f, 1f, 9, 0);
				}
				if (id.equals("hat_wingcrown") && t % 14 == 0) {
					double s = RND.nextBoolean() ? 1 : -1;
					fx("feather", FxParticle.Face.CAMERA, Math.cos(HYAW) * s * 0.42, H + 0.05, Math.sin(HYAW) * s * 0.42, 0xFFE8A0, 0.06f, 0.05f, 0.9f, 30, 4)
							.velocity(0, -0.02, 0, 1f).turning((float) (rnd() - 0.5) * 0.1f);
				}
			}
			case "hat_shadowcrown" -> { // violet wisps and dark smoke rising from the spikes
				if (t % 3 == 0) {
					double a = ra();
					fx("wisp", FxParticle.Face.CAMERA, cx(a, 0.26), y + 0.1, cz(a, 0.26), 0x8A3CFF, 0.06f, 0.1f, 0.85f, 18, 3).velocity(0, 0.025, 0, 0.98f);
				}
				if (t % 5 == 0) {
					double a = ra();
					fx("smoke", FxParticle.Face.CAMERA, cx(a, 0.2), y + 0.15, cz(a, 0.2), 0x140A20, 0.06f, 0.14f, 0.6f, 20, 4).velocity(0, 0.02, 0, 0.97f);
				}
			}
			case "hat_demonhelm" -> { // fire burning on the horn tips, sparks flying up
				double s = (t % 2 == 0) ? 1 : -1;
				double lx = Math.cos(HYAW) * s * 0.55, lz = Math.sin(HYAW) * s * 0.55;
				fx("flame", FxParticle.Face.UPRIGHT, lx, H + 0.32, lz, 0xFF5A14, 0.06f, 0.02f, 0.9f, 8, 0).velocity(0, 0.025, 0, 1f);
				if (t % 4 == 0)
					fx("ember", FxParticle.Face.CAMERA, lx, H + 0.38, lz, 0xFFA040, 0.035f, 0.0f, 1f, 16, 0).velocity((rnd() - 0.5) * 0.01, 0.035, (rnd() - 0.5) * 0.01, 1f);
			}
			case "hat_darkhelm" -> { // red sparks from the eye slits, dark smoke from the top
				if (t % 3 == 0) {
					double[] o = onFace((RND.nextBoolean() ? 1 : -1) * 0.12, H * 0.89, 0.33);
					fx("ember", FxParticle.Face.CAMERA, o[0], o[1], o[2], 0xFF2A2A, 0.03f, 0.0f, 1f, 12, 0).velocity(0, 0.015, 0, 1f);
				}
				if (t % 6 == 0) {
					double a = ra();
					fx("smoke", FxParticle.Face.CAMERA, cx(a, 0.12), y + 0.05, cz(a, 0.12), 0x1A1A20, 0.05f, 0.12f, 0.5f, 18, 4).velocity(0, 0.02, 0, 0.97f);
				}
			}
			case "hat_bloodcrown" -> { // blood dripping from the spikes, a red glow
				if (t % 4 == 0) {
					double a = ra();
					glow(cx(a, 0.3), y + 0.05, cz(a, 0.3), 0xC0101E, 0.035f, 0.02f, 0.95f, 16).velocity(0, -0.025, 0, 1f);
				}
				if (t % 6 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.3), y + 0.2, cz(a, 0.3), 0xFF4A5A, 0.06f, 0.0f, 1f, 8, 0);
				}
			}
			case "hat_bonecrown" -> {
				if (t % 8 == 0) {
					double a = ra();
					fx("smoke", FxParticle.Face.CAMERA, cx(a, 0.3), y + 0.1, cz(a, 0.3), 0xD8CCB0, 0.03f, 0.08f, 0.45f, 18, 3).velocity(0, 0.01, 0, 0.98f);
				}
			}
			case "hat_knighthelm" -> {
				if (t % 7 == 0) {
					double[] o = onFace((rnd() - 0.5) * 0.4, H * 0.9, 0.33);
					fx("twinkle", FxParticle.Face.CAMERA, o[0], o[1], o[2], 0x8FE8FF, 0.05f, 0.0f, 1f, 6, 0);
				}
			}
			case "hd_sunhalo" -> {
				if (t % 4 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.3), H + 0.5, cz(a, 0.3), 0xFFF2B0, 0.07f, 0.0f, 1f, 8, 0);
				}
			}
			case "hd_ironcrown", "hd_laurel" -> {
				if (t % 9 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.27), y + 0.12, cz(a, 0.27), 0xFFFFFF, 0.09f, 0.0f, 1f, 7, 0).turning(0.1f);
				}
			}
			case "hc_santa" -> {
				if (t % 7 == 0) {
					double a = ra(), r = 0.92 + rnd() * 0.15;
					fx("snowflake", FxParticle.Face.CAMERA, cx(a, r), H + 0.45, cz(a, r), 0xFFFFFF, 0.05f, 0.04f, 1f, 30, 3)
							.velocity(0, -0.04, 0, 1f);
				}
			}
			case "horns", "dragon_horns" -> {
				if (t % 6 == 0) {
					double a = ra();
					fx("ember", FxParticle.Face.CAMERA, cx(a, 0.25), y + 0.2, cz(a, 0.25), 0xFF6A20, 0.04f, 0.01f, 1f, 16, 0).velocity(0, 0.03, 0, 1f);
				}
			}
			case "hc_wizard" -> {
				if (t % 3 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.15), H + 0.85, cz(a, 0.15), RND.nextBoolean() ? 0xC59BFF : 0x7FD8FF, 0.07f, 0.0f, 1f, 14, 0)
							.velocity(cx(a, 0.01), 0.01, cz(a, 0.01), 1f);
				}
			}
			case "inferno_crown" -> {
				if (t % 2 == 0) {
					double a = ra();
					fx("flame", FxParticle.Face.UPRIGHT, cx(a, 0.26), y + 0.25, cz(a, 0.26), 0xFF5A14, 0.07f, 0.02f, 0.9f, 7, 0).velocity(0, 0.02, 0, 1f);
				}
			}
			case "plasma_crown" -> {
				if (t % 5 == 0) {
					double a = ra();
					fx("bolt", FxParticle.Face.UPRIGHT, cx(a, 0.27), y + 0.28, cz(a, 0.27), 0xFFA8F0, 0.12f, 0.1f, 1f, 3, 0).flickering();
				}
			}
			case "frost_crown" -> {
				if (t % 5 == 0) {
					double a = ra(), r = 0.55 + rnd() * 0.15;
					fx("snowflake", FxParticle.Face.CAMERA, cx(a, r), y + 0.25, cz(a, r), 0xDDF6FF, 0.045f, 0.035f, 1f, 24, 3)
							.velocity(0, -0.03, 0, 1f);
				}
			}
			case "void_crown", "void_halo" -> {
				if (t % 3 == 0) {
					double a = ra();
					glow(cx(a, 0.32), H + 0.55, cz(a, 0.32), 0x9B30FF, 0.06f, 0.01f, 0.9f, 12).velocity(-cx(a, 0.02), -0.01, -cz(a, 0.02), 1f);
				}
			}
			case "energy_halo" -> {
				double a = t * 0.25;
				glow(cx(a, 0.36), H + 0.48, cz(a, 0.36), 0x35F2DD, 0.06f, 0.01f, 0.9f, 8);
			}
			case "headphones" -> {
				if (t % 14 == 0) {
					double a = ra();
					fx("note", FxParticle.Face.CAMERA, cx(a, 0.55), H + 0.05, cz(a, 0.55), hsv(rnd()), 0.04f, 0.08f, 1f, 22, 3).velocity(0, 0.025, 0, 1f);
				}
			}
			default -> {
			}
		}
	}

	/** Extras for wings: a few pieces drifting off the wing tips, behind your back. */
	/** Where the head looks (face pieces follow the head, not the body). */
	private static double HYAW;

	/** Offset from the feet to a point at the face: side (+ = the player's left), height, forward. */
	private static double[] onFace(double side, double up, double fwd) {
		double fx = -Math.sin(HYAW), fz = Math.cos(HYAW), lx = Math.cos(HYAW), lz = Math.sin(HYAW);
		return new double[]{fx * fwd + lx * side, up, fz * fwd + lz * side};
	}

	/** Face pieces: glowing eyes leave light trails, masks smoke, burn or spark. */
	private static void face(String id) {
		if (id.isEmpty()) return;
		int t = T;
		double e = H * 0.895, f = 0.29;
		switch (id) {
			case "face_eyes_white", "face_eyes_purple", "face_eyes_blue", "face_eyes_red", "face_knightmask", "face_silvermask", "face_voidmask" -> {
				int c = switch (id) {
					case "face_eyes_white" -> 0xE8F0FF;
					case "face_eyes_purple", "face_voidmask" -> 0xB060FF;
					case "face_eyes_blue", "face_silvermask" -> 0x3AA8FF;
					default -> 0xFF2A2A;
				};
				if (t % 2 == 0) { // light drifting back from the eyes
					double s = RND.nextBoolean() ? 1 : -1;
					double[] o = onFace(s * 0.19, e, f);
					glow(o[0], o[1], o[2], c, 0.045f, 0.0f, 0.95f, 10)
							.velocity(Math.sin(HYAW) * 0.012 + Math.cos(HYAW) * s * 0.008, 0.004, -Math.cos(HYAW) * 0.012 + Math.sin(HYAW) * s * 0.008, 0.95f);
				}
				if (id.equals("face_voidmask") && t % 3 == 0) {
					double[] o = onFace((rnd() - 0.5) * 0.5, H * 0.95, f - 0.02);
					fx("wisp", FxParticle.Face.CAMERA, o[0], o[1], o[2], 0x8A3CFF, 0.06f, 0.1f, 0.8f, 18, 3).velocity(0, 0.02, 0, 0.98f);
				}
			}
			case "face_eyes_flame" -> { // flames rising from the eyes
				double s = (t % 2 == 0) ? 1 : -1;
				double[] o = onFace(s * 0.24, e + 0.02, f);
				fx("flame", FxParticle.Face.UPRIGHT, o[0], o[1], o[2], RND.nextBoolean() ? 0xFF3A14 : 0xFF8A2A, 0.05f, 0.015f, 0.95f, 9, 0).velocity(0, 0.025, 0, 1f);
			}
			case "face_cybervisor", "face_redvisor" -> { // digital sparks at the sides of the visor
				int c = id.equals("face_cybervisor") ? 0x5ADCFF : 0xFF3A3A;
				if (t % 3 == 0) {
					double s = RND.nextBoolean() ? 1 : -1;
					double[] o = onFace(s * (0.3 + rnd() * 0.05), e + (rnd() - 0.5) * 0.08, f - 0.05);
					fx(id.equals("face_cybervisor") ? "code" + RND.nextInt(4) : "twinkle", FxParticle.Face.CAMERA, o[0], o[1], o[2], c, 0.04f, 0.0f, 1f, 8, 0)
							.velocity(Math.cos(HYAW) * s * 0.01, 0.0, Math.sin(HYAW) * s * 0.01, 1f);
				}
			}
			case "face_onimask", "face_grinmask" -> {
				if (t % 3 == 0) {
					double[] o = onFace((rnd() - 0.5) * 0.4, H * (0.82 + rnd() * 0.15), f);
					fx("ember", FxParticle.Face.CAMERA, o[0], o[1], o[2], id.equals("face_onimask") ? 0xFF3A20 : 0xB060FF, 0.035f, 0.0f, 1f, 14, 0).velocity(0, 0.03, 0, 1f);
				}
			}
			case "face_wingmask" -> {
				if (t % 3 == 0) {
					double s = RND.nextBoolean() ? 1 : -1;
					double[] o = onFace(s * 0.45, e + 0.12, f - 0.1);
					fx("twinkle", FxParticle.Face.CAMERA, o[0], o[1], o[2], 0xD8B0FF, 0.06f, 0.0f, 1f, 10, 0).velocity(0, 0.01, 0, 1f);
				}
			}
			case "face_crackedmask" -> { // little pieces breaking off
				if (t % 12 == 0) {
					double[] o = onFace(0.05, H * 0.98, f);
					fx("shard", FxParticle.Face.CAMERA, o[0], o[1], o[2], 0xF2F0EC, 0.03f, 0.02f, 1f, 22, 0).velocity(0, -0.03, 0, 1f).turning(0.2f);
				}
			}
			default -> {
			}
		}
	}

	/** Mantles: sparks, snow, flames or smoke coming off the cape behind you. */
	private static void mantle(String id) {
		if (id.isEmpty()) return;
		int t = T;
		double bxx = Math.sin(YAW), bzz = -Math.cos(YAW), lx = Math.cos(YAW), lz = Math.sin(YAW);
		double side = (rnd() - 0.5) * 0.8, back = 0.3 + rnd() * 0.08;
		double ox = bxx * back + lx * side, oz = bzz * back + lz * side;
		switch (id) {
			case "mantle_lava" -> {
				if (t % 2 == 0)
					fx("ember", FxParticle.Face.CAMERA, ox, 0.1 + rnd() * 0.3, oz, RND.nextBoolean() ? 0xFF6A14 : 0xFFB040, 0.04f, 0.0f, 1f, 18, 0).velocity(bxx * 0.01, 0.04, bzz * 0.01, 1f);
				if (t % 3 == 0) fx("flame", FxParticle.Face.UPRIGHT, ox, 0.05, oz, 0xFF5A14, 0.06f, 0.02f, 0.9f, 8, 0).velocity(0, 0.02, 0, 1f);
			}
			case "mantle_royal" -> {
				if (t % 3 == 0) fx("twinkle", FxParticle.Face.CAMERA, ox, 0.2 + rnd() * 1.0, oz, 0xFFE08A, 0.06f, 0.0f, 1f, 10, 0);
			}
			case "mantle_swirl" -> {
				if (t % 2 == 0) glow(ox, 0.2 + rnd() * 1.0, oz, 0xB070FF, 0.05f, 0.01f, 0.9f, 14).velocity(lx * 0.01, 0.015, lz * 0.01, 1f);
			}
			case "mantle_bloodlord" -> {
				if (t % 4 == 0) glow(ox, 0.15 + rnd() * 0.3, oz, 0xC0101E, 0.04f, 0.01f, 0.95f, 16).velocity(0, -0.02, 0, 1f);
			}
			case "mantle_crystal" -> {
				if (t % 3 == 0) fx("snowflake", FxParticle.Face.CAMERA, ox, 0.3 + rnd() * 0.9, oz, 0xE0F6FF, 0.045f, 0.035f, 1f, 24, 3).velocity(0, -0.02, 0, 1f);
			}
			case "mantle_voidking" -> {
				if (t % 2 == 0) fx("flame", FxParticle.Face.UPRIGHT, ox, 0.05, oz, 0x9A4CFF, 0.06f, 0.02f, 0.9f, 9, 0).velocity(0, 0.025, 0, 1f);
				if (t % 4 == 0) fx("wisp", FxParticle.Face.CAMERA, ox, 0.3 + rnd() * 0.6, oz, 0x6A1AD0, 0.06f, 0.1f, 0.8f, 18, 3).velocity(0, 0.02, 0, 0.98f);
			}
			case "mantle_storm" -> {
				if (t % 4 == 0) fx("bolt", FxParticle.Face.UPRIGHT, ox, 0.2 + rnd() * 0.8, oz, 0xA8F0FF, 0.1f, 0.08f, 1f, 3, 0).flickering();
				if (t % 3 == 0) fx("twinkle", FxParticle.Face.CAMERA, ox, 0.1 + rnd() * 1.0, oz, 0xCFF8FF, 0.05f, 0.0f, 1f, 6, 0);
			}
			case "mantle_shadow" -> {
				if (t % 3 == 0) fx("smoke", FxParticle.Face.CAMERA, ox, 0.05 + rnd() * 0.2, oz, 0x1A0E24, 0.08f, 0.18f, 0.6f, 22, 4).velocity(0, 0.015, 0, 0.97f);
				if (t % 4 == 0) glow(ox, 0.1 + rnd() * 0.8, oz, 0x9A5CFF, 0.04f, 0.01f, 0.9f, 12);
			}
			case "mantle_ghost" -> {
				if (t % 3 == 0) fx("soul", FxParticle.Face.CAMERA, ox, 0.1 + rnd() * 0.4, oz, 0x8FE0FF, 0.06f, 0.03f, 0.85f, 20, 2).velocity(0, 0.03, 0, 1f);
			}
			case "mantle_dragon" -> {
				if (t % 3 == 0) fx("twinkle", FxParticle.Face.CAMERA, ox, 0.3 + rnd() * 1.0, oz, 0xC8A8FF, 0.06f, 0.0f, 1f, 10, 0);
			}
			case "doom_mantle" -> {
				if (t % 3 == 0) glow(ox, 0.1 + rnd() * 0.8, oz, 0x6CFF5A, 0.04f, 0.01f, 0.9f, 14).velocity(0, 0.02, 0, 1f);
			}
			default -> {
			}
		}
	}

	/** Leg accessories: the magic ones sparkle, the lantern glows, the potion bubbles. */
	private static void leg(String id) {
		if (id.isEmpty()) return;
		int t = T;
		double ox = -Math.cos(YAW) * 0.3, oz = -Math.sin(YAW) * 0.3, y = 0.45 + rnd() * 0.2;
		switch (id) {
			case "leg_lantern" -> {
				if (t % 4 == 0) glow(ox, 0.6, oz, 0xFFB040, 0.07f, 0.03f, 0.6f, 6);
				if (t % 6 == 0) fx("ember", FxParticle.Face.CAMERA, ox, 0.6, oz, 0xFFD070, 0.03f, 0.0f, 1f, 14, 0).velocity(0, 0.02, 0, 1f);
			}
			case "leg_potion" -> {
				if (t % 5 == 0) fx("bubble", FxParticle.Face.CAMERA, ox, 0.55, oz, 0xC080FF, 0.025f, 0.04f, 0.9f, 14, 2).velocity(0, 0.02, 0, 1f);
			}
			case "leg_crystal", "leg_chain", "leg_flower", "leg_shuriken", "leg_cross" -> {
				if (t % 5 == 0) fx("twinkle", FxParticle.Face.CAMERA, ox, y, oz, 0xC890FF, 0.045f, 0.0f, 1f, 8, 0);
			}
			case "leg_mask" -> {
				if (t % 6 == 0) fx("ember", FxParticle.Face.CAMERA, ox, 0.7, oz, 0xFF3A20, 0.03f, 0.0f, 1f, 14, 0).velocity(0, 0.02, 0, 1f);
			}
			case "leg_talisman" -> {
				if (t % 8 == 0) fx("rune", FxParticle.Face.CAMERA, ox, 0.65, oz, 0xFF4A3A, 0.04f, 0.0f, 0.9f, 14, 2).velocity(0, 0.015, 0, 1f);
			}
			default -> {
			}
		}
	}

	private static void back(String id) {
		if (!id.endsWith("_wings")) return;
		int t = T;
		if (t % 3 != 0) return;
		double rx = Math.cos(YAW), rz = Math.sin(YAW), bx = Math.sin(YAW), bz = -Math.cos(YAW);
		double side = RND.nextBoolean() ? 1 : -1, o = 0.55 + rnd() * 0.6, back = 0.6 + rnd() * 0.25;
		double ox = rx * o * side + bx * back, oz = rz * o * side + bz * back, y = H * (0.5 + rnd() * 0.5);
		switch (id) {
			case "angel_wings" -> fx("feather", FxParticle.Face.CAMERA, ox, y, oz, 0xFFFFFF, 0.07f, 0.06f, 0.9f, 30, 4)
					.velocity(0, -0.02, 0, 1f).turning((float) (rnd() - 0.5) * 0.1f);
			case "devil_wings", "inferno_wings", "phoenix_wings" -> fx("ember", FxParticle.Face.CAMERA, ox, y, oz,
					id.equals("devil_wings") ? 0xFF3A20 : 0xFF9A30, 0.05f, 0.01f, 1f, 18, 0).velocity(0, 0.03, 0, 1f);
			case "plasma_wings" -> fx("twinkle", FxParticle.Face.CAMERA, ox, y, oz, 0xFF6FE0, 0.08f, 0.0f, 1f, 6, 0);
			case "void_wings" -> glow(ox, y, oz, 0x8A2BE2, 0.07f, 0.01f, 0.9f, 14).velocity(0, -0.02, 0, 1f);
			case "energy_wings", "holo_wings" -> glow(ox, y, oz, id.equals("holo_wings") ? hsv(rnd()) : 0x35F2DD, 0.06f, 0.01f, 0.9f, 12);
			case "frost_wings" -> fx("snowflake", FxParticle.Face.CAMERA, ox, y, oz, 0xEAF8FF, 0.05f, 0.04f, 1f, 26, 3).velocity(0, -0.03, 0, 1f);
			case "thunder_wings" -> fx("twinkle", FxParticle.Face.CAMERA, ox, y, oz, 0xFFE45A, 0.08f, 0.0f, 1f, 5, 0);
			case "galaxy_wings" -> fx("twinkle", FxParticle.Face.CAMERA, ox, y, oz, 0xB9A8FF, 0.07f, 0.0f, 1f, 10, 4);
			case "toxic_wings" -> fx("bubble", FxParticle.Face.CAMERA, ox, y, oz, 0x6CFF3A, 0.03f, 0.06f, 0.9f, 14, 2).velocity(0, 0.02, 0, 1f);
			default -> {
			}
		}
	}

	private CosmeticEffects() {
	}
}
