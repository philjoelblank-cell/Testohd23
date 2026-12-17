package de.philjoel.packmixer.phone.mc;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** The phone's keys; each one can be changed under Options › Controls › Testo Handy. */
public final class PhoneKeys {
    public static PhoneKeys INSTANCE;

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("testohd_styles", "phone"));

    public final KeyMapping open = register("open", GLFW.GLFW_KEY_H);
    public final KeyMapping close = register("close", InputConstants.UNKNOWN.getValue());
    public final KeyMapping up = register("up", GLFW.GLFW_KEY_UP);
    public final KeyMapping down = register("down", GLFW.GLFW_KEY_DOWN);
    public final KeyMapping back = register("back", GLFW.GLFW_KEY_LEFT);
    public final KeyMapping next = register("next", GLFW.GLFW_KEY_RIGHT);
    public final KeyMapping select = register("select", GLFW.GLFW_KEY_ENTER);

    private static KeyMapping register(String name, int key) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.testohd_styles.phone." + name, InputConstants.Type.KEYBOARD, key, CATEGORY));
    }

    public String openKeyName() {
        return open.getTranslatedKeyMessage().getString();
    }
}
