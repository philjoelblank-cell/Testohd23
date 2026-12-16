package de.philjoel.packmixer;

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
			T = p.tickCount;
			RND = p.getRandom();
			try {
				aura(l.effect());
				head(l.head());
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
		T = tick;
		RND = PREVIEW_RND;
		FxParticle.PREVIEW = true;
		try {
			aura(l.effect());
			head(l.head());
			back(l.back());
		} catch (Exception ignored) {
		} finally {
			FxParticle.PREVIEW = false;
			P = null;
		}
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
			case "fx_sparkle" -> { // twinkling golden stars circling your shoulders + star dust rising around you
				for (int i = 0; i < 3; i++) {
					double a = t * 0.16 + i * Math.PI * 2 / 3, y = h * 0.78 + Math.sin(t * 0.1 + i * 2) * 0.12;
					double r = out(0.85, y, 0.12);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), i == 0 ? 0xFFFFFF : 0xFFE39A, 0.16f, 0.04f, 1f, 6, 0).turning(0.08f);
				}
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h, r = out(0.92 + rnd() * 0.25, y, 0.06);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), rnd() < 0.5 ? 0xFFF4C8 : 0xFFD35A, 0.02f, 0.11f, 1f, 14, 3)
							.velocity(0, 0.012, 0, 1f);
				}
			}
			case "fx_souls" -> { // two soul flames spiralling up around you, now and then a soul floats away
				for (int i = 0; i < 2; i++) {
					double a = t * 0.28 + i * Math.PI, y = (t * 0.05 + i * 0.5) % 1.0 * (h + 0.2);
					double r = out(0.7, y, 0.1);
					fx("soul", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0x6FE8FF, 0.15f, 0.05f, 0.9f, 10, 1);
					glow(cx(a, r), y, cz(a, r), 0x1FA8FF, 0.2f, 0.06f, 0.45f, 8);
				}
				if (t % 14 == 0) {
					double a = ra(), r = 1.08;
					fx("soul", FxParticle.Face.CAMERA, cx(a, r), h * 0.75, cz(a, r), 0xD8FAFF, 0.05f, 0.24f, 0.75f, 34, 6)
							.velocity(cx(a, 0.008), 0.035, cz(a, 0.008), 1f);
				}
			}
			case "fx_flames" -> { // a ring of real fire around your feet: flame tongues licking up, glowing embers
				for (int i = 0; i < 10; i++) {
					double a = i * Math.PI / 5 + t * 0.04 + Math.sin(t * 0.3 + i) * 0.05, r = 0.86;
					float f = 0.15f + 0.05f * (float) Math.sin(t * 0.7 + i * 2.3) + (float) rnd() * 0.03f;
					// outer red-orange tongue rising and shrinking, yellow core, white-hot base
					fx("flame", FxParticle.Face.CAMERA, cx(a, r), f * 0.7, cz(a, r), 0xFF5410, f, f * 0.25f, 0.9f, 7, 0)
							.velocity(0, 0.035 + rnd() * 0.02, 0, 0.96f);
					fx("flame", FxParticle.Face.CAMERA, cx(a, r), f * 0.5, cz(a, r), 0xFFC04A, f * 0.6f, f * 0.15f, 1f, 5, 0)
							.velocity(0, 0.03, 0, 0.96f);
					if (i % 2 == 0) glow(cx(a, r), 0.05, cz(a, r), 0xFFF0C0, 0.1f, 0.08f, 0.8f, 2);
				}
				if (t % 4 == 0) ring("ring_glow", 0.03, 0.86, 0xFF5A10, 0.6f, 6);
				if (t % 2 == 0) {
					double a = ra(), r = 0.9 + rnd() * 0.15;
					fx("ember", FxParticle.Face.CAMERA, cx(a, r), 0.25, cz(a, r), 0xFFB040, 0.045f, 0.01f, 1f, 22, 0)
							.velocity((rnd() - 0.5) * 0.012, 0.04 + rnd() * 0.02, (rnd() - 0.5) * 0.012, 0.98f);
				}
			}
			case "fx_snow" -> { // a soft little cloud above your head, snowflakes falling around you
				for (int i = 0; i < 2; i++) {
					double a = ra(), d = rnd() * 0.38;
					fx("smoke", FxParticle.Face.CAMERA, cx(a, d), h + 0.62 + rnd() * 0.08, cz(a, d), 0xF6F9FF, 0.22f, 0.3f, 0.75f, 14, 4);
				}
				if (t % 2 == 0) {
					double a = ra(), r = 0.92 + rnd() * 0.25;
					fx("snowflake", FxParticle.Face.CAMERA, cx(a, r), h + 0.5, cz(a, r), 0xEAF6FF, 0.07f, 0.06f, 1f, 40, 3)
							.velocity(0, -0.05, 0, 1f).turning((float) (rnd() - 0.5) * 0.1f);
				}
			}
			case "fx_cherry" -> { // cherry blossom petals tumbling down around you
				if (t % 2 == 0) {
					double a = ra(), r = 0.95 + rnd() * 0.3;
					fx("petal", FxParticle.Face.CAMERA, cx(a, r), h + 0.45, cz(a, r), rnd() < 0.3 ? 0xFFE6F0 : 0xFFA9CF, 0.07f, 0.06f, 1f, 50, 4)
							.velocity(Math.cos(a + 1.4) * 0.015, -0.035, Math.sin(a + 1.4) * 0.015, 1f).turning((float) (rnd() - 0.5) * 0.25f);
				}
				double a = t * 0.12, y = h * 0.86, r = out(0.75, y, 0.12);
				glow(cx(a, r), y, cz(a, r), 0xFF8FC4, 0.14f, 0.02f, 0.7f, 12);
			}
			case "fx_enchant" -> { // runes circling you, glyph lights flying in and dissolving before they reach you
				for (int i = 0; i < 3; i++) {
					double a = t * 0.07 + i * Math.PI * 2 / 3, y = h * 0.55 + Math.sin(t * 0.08 + i) * 0.25;
					double r = out(0.9, y, 0.14);
					fx("rune", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xC59BFF, 0.14f, 0.14f, 0.9f, 2, 0).turning(0.05f);
				}
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * h;
					double r = out(1.5, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xE3D0FF, 0.08f, 0.02f, 0.95f, 12, 2)
							.velocity(-Math.cos(a) * 0.05, 0, -Math.sin(a) * 0.05, 0.95f);
				}
			}
			case "fx_hearts" -> { // soft glowing hearts floating up around you
				if (t % 6 == 0) {
					double a = ra(), y = h * 0.3 + rnd() * h * 0.5, r = out(0.95, y, 0.12);
					fx("heart", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), rnd() < 0.5 ? 0xFF4F86 : 0xFF8FB0, 0.03f, 0.12f, 0.95f, 30, 5)
							.velocity(0, 0.022, 0, 1f);
				}
			}
			case "fx_notes" -> { // colourful music notes spiralling up around your head
				if (t % 4 == 0) {
					double a = t * 0.3;
					fx("note", FxParticle.Face.CAMERA, cx(a, 0.62), h + 0.05, cz(a, 0.62), hsv(t * 0.013), 0.05f, 0.11f, 1f, 30, 4)
							.velocity(cx(a + 1.2, 0.01), 0.03, cz(a + 1.2, 0.01), 1f);
				}
			}
			case "fx_rainbow" -> { // a rainbow comet circling your waist
				double a = t * 0.24, y = h * 0.5 + Math.sin(t * 0.12) * 0.1;
				comet(a, y, 0.9, 0.24, 0, hsv(t * 0.02), hsv(t * 0.02 + 0.1), 0.12f, 14);
			}
			case "fx_galaxy" -> { // two tilted orbits with glowing planets, stars twinkling around you
				for (int k = 0; k < 2; k++) {
					double a = t * (k == 0 ? 0.13 : -0.1) + k;
					double r = 1.0, tilt = k == 0 ? 0.35 : -0.35;
					double y = h * 0.55 + Math.cos(a) * r * tilt;
					double rr = out(r, y, 0.16);
					fx("orb", FxParticle.Face.CAMERA, cx(a, rr), y, cz(a, rr), k == 0 ? 0x8A6CFF : 0x5CF0FF, 0.16f, 0.16f, 1f, 2, 0);
					glow(cx(a, rr), y, cz(a, rr), k == 0 ? 0x5B3CFF : 0x2CB8FF, 0.12f, 0.02f, 0.6f, 14);
				}
				if (t % 2 == 0) {
					double a = ra(), y = rnd() * (h + 0.3), r = out(0.8 + rnd() * 0.5, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), rnd() < 0.5 ? 0xFFFFFF : 0xB9A8FF, 0.0f, 0.08f, 1f, 16, 6);
				}
			}
			case "fx_totem" -> { // green and gold tornado growing wider towards the top
				for (int i = 0; i < 3; i++) {
					double ry = (t * 0.045 + i / 3.0) % 1.0, a = t * 0.33 + i * Math.PI * 2 / 3;
					double y = ry * (h + 0.35), r = out(0.62 + ry * 0.45, y, 0.08);
					glow(cx(a, r), y, cz(a, r), i == 0 ? 0xFFE45A : 0x5BFF6A, 0.1f, 0.02f, 0.95f, 12);
				}
				if (t % 5 == 0) {
					double a = ra(), y = h + 0.2, r = 0.9;
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFFF3A0, 0.12f, 0.02f, 1f, 10, 0);
				}
			}
			case "fx_lightning" -> { // little lightning bolts crackling around you, a flickering electric ring
				if (t % 7 == 0) {
					double a = ra(), r = 1.1;
					fx("bolt", FxParticle.Face.UPRIGHT, cx(a, r), h * 0.5, cz(a, r), 0xAFF4FF, 0.42f, 0.4f, 1f, 5, 0).flickering();
					glow(cx(a, r), h * 0.5, cz(a, r), 0x45D8FF, 0.45f, 0.2f, 0.5f, 5);
				}
				if (t % 20 < 5) ring("ring_core", 0.05, 0.78, 0x7DF9FF, 0.9f, 2).flickering();
				if (t % 3 == 0) {
					double a = ra(), y = rnd() * h, r = out(0.85, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xE8FDFF, 0.09f, 0.0f, 1f, 4, 0);
				}
			}
			case "fx_void" -> { // a dark void ring at your feet, purple light sinking into it
				if (t % 3 == 0) ring("ring_glow", 0.03, 0.78, 0x6A1FC0, 0.8f, 5).turning(-0.05f);
				if (t % 3 == 0) ring("ring_core", 0.04, 0.78, 0x2A0A40, 0.9f, 5);
				if (t % 2 == 0) {
					double a = ra(), r = 0.92;
					glow(cx(a, r), 0.9, cz(a, r), rnd() < 0.5 ? 0x9B30FF : 0x3A0D66, 0.08f, 0.02f, 0.95f, 16).velocity(0, -0.055, 0, 1f);
				}
			}
			case "fx_lightwings" -> lightWings();
			case "fx_inferno" -> { // red fire tornado: flame tongues spinning up around you
				for (int i = 0; i < 4; i++) {
					double ry = (t * 0.05 + i / 4.0) % 1.0, a = t * 0.32 + i * Math.PI / 2;
					double y = ry * h, r = Math.max(out(0.95 - ry * 0.1, y, 0.16), out(0, y + 0.22, 0.16)); // also where it rises to
					fx("flame", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), i % 2 == 0 ? 0xFF3A12 : 0xFF7A1E, 0.16f, 0.05f, 0.95f, 8, 0)
							.velocity(0, 0.025, 0, 0.95f);
					fx("flame", FxParticle.Face.CAMERA, cx(a, r), y - 0.03, cz(a, r), 0xFFD070, 0.08f, 0.02f, 1f, 5, 0);
				}
				if (t % 2 == 0) {
					double a = ra(), r = 0.92 + rnd() * 0.15;
					fx("ember", FxParticle.Face.CAMERA, cx(a, r), 0.1, cz(a, r), 0xFF5A1A, 0.05f, 0.01f, 1f, 26, 0)
							.velocity(0, 0.06, 0, 0.97f);
				}
				if (t % 4 == 0) ring("ring_glow", 0.03, 0.85, 0xFF2A0A, 0.55f, 6);
			}
			case "fx_plasma" -> { // three pink plasma orbs circling you, sparks jumping between them
				for (int i = 0; i < 3; i++) {
					double a = t * 0.2 + i * Math.PI * 2 / 3, y = h * 0.5 + Math.sin(t * 0.13 + i * 2) * 0.35;
					double r = out(1.0, y, 0.17);
					fx("orb", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), i == 1 ? 0xB02CFF : 0xFF4FD8, 0.17f, 0.17f, 1f, 2, 0);
					glow(cx(a, r), y, cz(a, r), 0xFF7AE6, 0.1f, 0.01f, 0.55f, 10);
				}
				if (t % 9 == 0) {
					double a = ra(), r = 1.0;
					fx("bolt", FxParticle.Face.UPRIGHT, cx(a, r), h * 0.5, cz(a, r), 0xFFB8F2, 0.3f, 0.28f, 0.9f, 3, 0).flickering();
				}
			}
			case "fx_frost" -> { // icy ring at your feet, ice crystals and snowflakes around you
				if (t % 4 == 0) ring("ring_core", 0.03, 0.75, 0xBFF6FF, 0.85f, 6);
				if (t % 6 == 0) {
					double a = ra(), r = 0.75 + rnd() * 0.1;
					fx("shard", FxParticle.Face.UPRIGHT, cx(a, r), 0.14, cz(a, r), 0xC8F4FF, 0.05f, 0.15f, 0.9f, 14, 3);
				}
				if (t % 3 == 0) {
					double a = ra(), r = 0.92 + rnd() * 0.3;
					fx("snowflake", FxParticle.Face.CAMERA, cx(a, r), h + 0.3, cz(a, r), 0xEAF8FF, 0.06f, 0.05f, 1f, 44, 3)
							.velocity(0, -0.045, 0, 1f).turning(0.04f);
				}
			}
			case "fx_energy" -> { // two clean turquoise energy rings moving up and down around you
				for (int i = 0; i < 2; i++) {
					double y = (Math.sin(t * 0.08 + i * Math.PI) * 0.5 + 0.5) * (h - 0.1) + 0.05;
					ring("ring_core", y, 0.9, i == 0 ? 0x35F2DD : 0xBFFFF6, 0.9f, 2);
				}
			}
			case "trail_plasma", "trail_inferno", "trail_frost", "trail_void" -> {
				int[] c = switch (fx) {
					case "trail_plasma" -> new int[]{0xFF6FE0, 0xB02CFF};
					case "trail_inferno" -> new int[]{0xFFB040, 0xFF2A10};
					case "trail_frost" -> new int[]{0xDFFBFF, 0x52C8FF};
					default -> new int[]{0xC890FF, 0x3A0D66};
				};
				for (int k = 0; k < 2; k++) { // two comets spiralling up and down around you, opposite each other
					double a = t * 0.19 + k * Math.PI;
					double y = 0.95 + Math.sin(t * 0.06 + k * Math.PI) * 0.8;
					double dy = Math.cos(t * 0.06 + k * Math.PI) * 0.8 * 0.06;
					comet(a, y, 0.95, 0.19, dy, c[0], c[1], 0.11f, 16);
				}
			}
			case "trail_yinyang" -> { // a white and a black comet chasing each other around your waist
				for (int k = 0; k < 2; k++) {
					double a = t * 0.17 + k * Math.PI, y = h * 0.5 + Math.sin(a * 2) * 0.12;
					comet(a, y, 0.95, 0.17, 0, k == 0 ? 0xFFFFFF : 0x15151C, k == 0 ? 0xDDEBFF : 0x2A2A3A, 0.12f, 16);
				}
			}
			case "trail_rainbow" -> { // rainbow ring turning over your head and one around your feet
				for (int k = 0; k < 2; k++) {
					double y = k == 0 ? h + 0.45 : 0.08, r = k == 0 ? 0.42 : 0.8;
					double a = t * (k == 0 ? 0.2 : -0.14);
					for (int j = 0; j < 3; j++) {
						double aa = a + j * Math.PI * 2 / 3;
						double rr = out(r, y, 0.08);
						glow(cx(aa, rr), y, cz(aa, rr), hsv(aa / (Math.PI * 2)), 0.09f, 0.03f, 0.95f, 18);
					}
				}
			}
			case "orb_ghosts", "orb_crystals", "orb_wisps", "orb_hearts" -> { // glowing trails behind the flying models (Auras3D)
				int n = Auras3D.count(fx);
				int c = switch (fx) {
					case "orb_ghosts" -> 0xD8F4FF;
					case "orb_crystals" -> 0xFF6FE0;
					case "orb_wisps" -> 0x6FD8FF;
					default -> 0xFF5A8F;
				};
				for (int i = 0; i < n; i++) {
					for (int k = 0; k < 2; k++) {
						double[] q = Auras3D.orbit(fx, i, t - k * 0.5);
						glow(q[0], q[1], q[2], c, 0.09f, 0.01f, 0.6f, 14);
					}
				}
			}
			case "orb_rings" -> { // three golden rings floating up and down around you
				for (int i = 0; i < 3; i++) {
					double y = 0.08 + (Math.sin(t * 0.05 + i * 2.1) * 0.5 + 0.5) * (h - 0.1);
					ring("ring_core", y, 0.88 + i * 0.06, i == 1 ? 0xFFF2B0 : 0xFFC93A, 0.95f, 2);
				}
				if (t % 4 == 0) {
					double a = ra(), y = rnd() * h, r = out(0.9, y, 0.05);
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, r), y, cz(a, r), 0xFFE9A0, 0.09f, 0.0f, 1f, 8, 0);
				}
			}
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
			case "fx_toxic" -> { // acid bubbles rising from a green puddle ring
				if (t % 4 == 0) ring("ring_glow", 0.03, 0.72, 0x45FF2A, 0.6f, 6);
				if (t % 3 == 0) {
					double a = ra(), r = 0.92 + rnd() * 0.15;
					fx("bubble", FxParticle.Face.CAMERA, cx(a, r), 0.08, cz(a, r), rnd() < 0.3 ? 0xD8FFB0 : 0x6CFF3A, 0.03f, 0.09f, 0.95f, 22, 2)
							.velocity(0, 0.035, 0, 1f);
				}
			}
			case "fx_matrix" -> { // green code falling around you
				for (int i = 0; i < 3; i++) {
					int col = RND.nextInt(12);
					double a = col * Math.PI * 2 / 12, r = 0.95;
					fx("code" + RND.nextInt(4), FxParticle.Face.UPRIGHT, cx(a, r), h + 0.35, cz(a, r), i == 0 ? 0x22FF77 : 0xC8FFD8,
							0.09f, 0.09f, 1f, 16, 0).velocity(0, -0.13, 0, 1f);
				}
			}
			case "fx_heartbeat" -> { // a pink ring pulses out from your feet ("ba-dum")
				int beat = t % 30;
				if (beat == 0 || beat == 7) {
					float s = (float) (0.62 / 0.63);
					fx("ring_core", FxParticle.Face.FLAT, 0, 0.04, 0, beat == 0 ? 0xFF1F5A : 0xFFB0C8, s, s * 2.4f, 1f, 14, 0);
					fx("ring_glow", FxParticle.Face.FLAT, 0, 0.03, 0, 0xFF1F5A, s, s * 2.2f, 0.6f, 14, 0);
					fx("heart", FxParticle.Face.CAMERA, 0, h + 0.45, 0, 0xFF2A64, beat == 0 ? 0.16f : 0.12f, 0.1f, 1f, 7, 0);
				}
			}
			case "fx_holo" -> { // rainbow hologram ring scanning up and down
				double y = (Math.sin(t * 0.07) * 0.5 + 0.5) * (h - 0.1) + 0.05;
				ring("ring_core", y, 0.9, hsv(t * 0.01), 0.9f, 2);
				ring("ring_glow", y, 0.95, hsv(t * 0.01 + 0.3), 0.35f, 2);
			}
			case "fx_blackhole" -> { // a dark vortex above your head pulling light into it
				double y = h + 0.65;
				fx("swirl", FxParticle.Face.CAMERA, 0, y, 0, 0x6A2BB8, 0.4f, 0.4f, 0.9f, 2, 0).turning(0.25f);
				fx("orb", FxParticle.Face.CAMERA, 0, y, 0, 0x0A0010, 0.14f, 0.14f, 1f, 2, 0);
				for (int i = 0; i < 2; i++) {
					double ph = (t * 0.03 + i * 0.5) % 1.0, a = t * 0.35 + i * Math.PI;
					double rad = 0.7 * (1 - ph);
					glow(cx(a, rad), y - rad * 0.25, cz(a, rad), i == 0 ? 0xB45CFF : 0xFFFFFF, 0.06f, 0.02f, 0.9f, 4);
				}
			}
			// ---- anime-style effects after the effect sheet (3D parts: designs7.py, drawn by Cosmetics) ----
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

	/** Glowing wings of light behind your back, slowly beating (always behind the arms). */
	private static void lightWings() {
		double flap = 0.35 + 0.25 * Math.sin(T * 0.12);
		// Minecraft: forward = (-sin yaw, cos yaw) -> back = (sin yaw, -cos yaw), sideways = (cos yaw, sin yaw)
		double rx = Math.cos(YAW), rz = Math.sin(YAW), bx = Math.sin(YAW), bz = -Math.cos(YAW);
		double baseY = H * 0.74;
		for (int side = -1; side <= 1; side += 2) {
			for (int i = 0; i <= 9; i++) {
				double s = i / 9.0;
				double o = 0.12 + s * 1.05;
				double up = Math.sin(s * Math.PI) * 0.5 - s * 0.2;
				double back = 0.48 + o * flap * 0.55;
				int col = PackExtras.mix(0xFFF6D0, 0x7FDBFF, s);
				double ox = rx * o * side + bx * back, oz = rz * o * side + bz * back;
				glow(ox, baseY + up, oz, col, 0.09f, 0.05f, 0.9f, 3);
				if (i > 1 && i % 2 == 0) { // feathers hanging down from the top edge
					double len = 0.25 + s * 0.3;
					fx("feather", FxParticle.Face.CAMERA, ox, baseY + up - len * 0.5, oz, col, (float) len * 0.5f, (float) len * 0.5f, 0.75f, 3, 0);
				}
			}
		}
	}

	/** Extras for hats and crowns (all above the head). */
	private static void head(String id) {
		double y = H + 0.2;
		int t = T;
		switch (id) {
			case "halo", "divine_halo" -> {
				if (t % 4 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.3), H + 0.5, cz(a, 0.3), 0xFFF2B0, 0.07f, 0.0f, 1f, 8, 0);
				}
			}
			case "crown" -> {
				if (t % 9 == 0) {
					double a = ra();
					fx("twinkle", FxParticle.Face.CAMERA, cx(a, 0.27), y + 0.12, cz(a, 0.27), 0xFFFFFF, 0.09f, 0.0f, 1f, 7, 0).turning(0.1f);
				}
			}
			case "santa_hat" -> {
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
			case "wizard_hat" -> {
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
