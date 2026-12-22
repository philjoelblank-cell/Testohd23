package de.testo.packmixer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Finds out which players and pets are completely behind walls, so nothing has to be drawn for them. A wide screen of
 * rays (wider than wings and effects) goes from the camera to them: one free ray is enough to count as visible at
 * once, and only if all of them hit full blocks several times in a row it counts as hidden. Glass, leaves, slabs and
 * so on never hide anything.
 */
final class Sight {
	private static final class Entry {
		int blocked, seen;
		boolean hidden;
	}

	private static final Map<Object, Entry> ENTRIES = new HashMap<>();
	/** Farther away nothing is checked (and so nothing hidden): the rays would cost more than they save. */
	private static final double MAX = 96;
	private static int tick;

	/** True if this player or pet (see {@link #check}) can't be seen from the camera at all. */
	static boolean hidden(Object key) {
		Entry e = ENTRIES.get(key);
		return e != null && e.hidden;
	}

	static void tick(Minecraft mc) {
		tick++;
		if (mc.level == null || mc.player == null) {
			ENTRIES.clear();
			return;
		}
		for (AbstractClientPlayer p : mc.level.players())
			if (p != mc.player && !Cosmetics.of(p.getUUID()).isEmpty()) check(mc, p.getUUID(), p.getId(), p.position(), 2.2, 2.9);
		if (tick % 40 == 0) ENTRIES.values().removeIf(e -> tick - e.seen > 40);
	}

	/** Looks again whether the thing standing at feet is visible (not on every tick). */
	static void check(Minecraft mc, Object key, int spread, Vec3 feet, double half, double height) {
		Entry e = ENTRIES.computeIfAbsent(key, k -> new Entry());
		boolean first = e.seen == 0;
		e.seen = tick;
		if (!first && Math.floorMod(tick + spread, e.hidden ? 2 : 4) != 0) return;
		if (visible(mc.level, mc.gameRenderer.getMainCamera().position(), feet, half, height)) {
			e.blocked = 0;
			e.hidden = false;
		} else if (++e.blocked >= 3) {
			e.hidden = true;
		}
	}

	static boolean visible(ClientLevel level, Vec3 eye, Vec3 feet, double half, double height) {
		double dx = feet.x - eye.x, dz = feet.z - eye.z, d = Math.sqrt(dx * dx + dz * dz);
		if (feet.distanceToSqr(eye) > MAX * MAX || feet.distanceToSqr(eye) < 9) return true;
		if (solid(level, BlockPos.containing(eye))) return true; // looking out of a block (spectator)
		// a screen across the line of sight; seen from above or below it also has to have some depth
		double sx = d < 1e-3 ? 1 : -dz / d, sz = d < 1e-3 ? 0 : dx / d;
		int rows = Math.max(2, (int) Math.ceil(height / 0.55)), cols = Math.max(1, (int) Math.ceil(half / 0.55));
		for (int i = 0; i <= rows; i++) {
			double y = feet.y + 0.1 + (height - 0.1) * ((i + rows / 2) % (rows + 1)) / rows; // from the middle on
			for (int k = 0; k <= 2 * cols; k++) {
				double o = ((k & 1) == 0 ? k / 2 : -(k + 1) / 2) * half / cols;
				if (free(level, eye, new Vec3(feet.x + sx * o, y, feet.z + sz * o))) return true;
			}
		}
		if (Math.abs(feet.y - eye.y) > d * 0.5)
			for (int k = -cols; k <= cols; k++) {
				double o = k * half / cols;
				if (k != 0 && d > 1e-3 && free(level, eye, new Vec3(feet.x + dx / d * o, feet.y + 0.1, feet.z + dz / d * o))) return true;
			}
		return false;
	}

	private static boolean free(ClientLevel level, Vec3 from, Vec3 to) {
		return BlockGetter.traverseBlocks(from, to, level, (l, pos) -> solid(l, pos) ? Boolean.FALSE : null, l -> Boolean.TRUE);
	}

	private static boolean solid(ClientLevel level, BlockPos pos) {
		return level.getBlockState(pos).isSolidRender();
	}

	private Sight() {
	}
}
