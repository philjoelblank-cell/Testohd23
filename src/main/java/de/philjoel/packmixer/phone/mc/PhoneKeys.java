package de.philjoel.packmixer.phone.mc;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** The phone's keys; each one can be changed under Options › Controls › Testo Handy. */
public final class PhoneKeys {
    public static PhoneKeys INSTANCE;

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("testohd_styles", "phone"));

    public final KeyMapping open = register("open", 72);
    public final KeyMapping close = register("close", InputConstants.UNKNOWN.getValue());
    public final KeyMapping up = register("up", 265);
    public final KeyMapping down = register("down", 264);
    public final KeyMapping back = register("back", 263);
    public final KeyMapping next = register("next", 262);
    public final KeyMapping select = register("select", 257);

    private static KeyMapping register(String name, int key) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.testohd_styles.phone." + name, InputConstants.Type.KEYBOARD, key, CATEGORY));
    }

    public String openKeyName() {
        return open.getTranslatedKeyMessage().getString();
    }
}
