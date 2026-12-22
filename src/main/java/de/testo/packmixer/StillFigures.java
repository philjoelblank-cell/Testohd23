package de.testo.packmixer;

import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Small figures on the menu cards keep their picture for a moment instead of being drawn in 3D again every frame. */
public final class StillFigures {
	private static final Map<Object, Boolean> KEPT = Collections.synchronizedMap(new WeakHashMap<>());

	/** This render state does not change any more: as long as it is shown again, its picture can stay. */
	static void keep(Object renderState) {
		KEPT.put(renderState, Boolean.TRUE);
	}

	public static boolean kept(GuiEntityRenderState s) {
		return KEPT.containsKey(s.renderState());
	}

	public static boolean same(GuiEntityRenderState a, GuiEntityRenderState b) {
		return a.renderState() == b.renderState() && a.scale() == b.scale() && a.rotation().equals(b.rotation()) && a.translation().equals(b.translation());
	}

	private StillFigures() {
	}
}
