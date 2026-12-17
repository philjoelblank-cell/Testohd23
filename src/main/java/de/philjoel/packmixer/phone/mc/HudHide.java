package de.philjoel.packmixer.phone.mc;

import net.minecraft.client.Minecraft;

/** Hides the HUD for a photo (like F1). */
final class HudHide {
    private HudHide() {}

    static boolean hidden(Minecraft mc) {
        return mc.options.hideGui;
    }

    static void set(Minecraft mc, boolean v) {
        mc.options.hideGui = v;
    }

    static String describe(Minecraft mc) {
        return "Options.hideGui";
    }
}
