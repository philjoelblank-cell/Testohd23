package de.testo.packmixer.phone.mc;

import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;

/**
 * Hides the HUD for a photo (like F1). Found by name at run time, because the field is called differently in the
 * Minecraft versions; if it cannot be found the photo simply keeps the HUD.
 */
public final class HudHide {
    private static Field field;
    private static Object owner;
    private static boolean searched;

    private HudHide() {}

    private static void find(Minecraft mc) {
        if (searched) return;
        searched = true;
        for (Object o : new Object[]{mc.options, mc.gui}) {
            if (o == null) continue;
            for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields()) {
                    String n = f.getName().toLowerCase(java.util.Locale.ROOT);
                    if (f.getType() == boolean.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())
                            && (n.equals("hidegui") || n.equals("hidehud") || n.equals("hidden") || n.equals("guihidden") || n.equals("hudhidden"))) {
                        try {
                            f.setAccessible(true);
                            field = f;
                            owner = o;
                            return;
                        } catch (RuntimeException ignored) {
                        }
                    }
                }
        }
    }

    static boolean hidden(Minecraft mc) {
        find(mc);
        try {
            return field != null && field.getBoolean(owner);
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    public static void set(Minecraft mc, boolean v) {
        find(mc);
        try {
            if (field != null) field.setBoolean(owner, v);
        } catch (IllegalAccessException ignored) {
        }
    }

    /** For the log: which field was found. */
    static String describe(Minecraft mc) {
        find(mc);
        return field == null ? "none" : field.getDeclaringClass().getSimpleName() + "." + field.getName();
    }
}
