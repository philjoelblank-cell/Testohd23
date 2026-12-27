package de.testo.mods;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class PackMixerClient implements ClientModInitializer {
	public static final String MOD_ID = "testo_mods";
	/** Testo Mods: only the features of the Mods area (no texture packs, cosmetics menu, phone, trailer, updates). */
	public static final boolean MODS_ONLY = true;
	public static final ModLog LOGGER = new ModLog();
	public static final String CREDIT = "Made by Testo";

	private static KeyMapping openKey;

	public static KeyMapping openKey() {
		return openKey;
	}

	@Override
	public void onInitializeClient() {
		InvSee.register();
		PackMixerConfig.ensureDirs();
		PackMixerConfig.loadCategories(); // writes categories.json on first start
		DurabilityGuard.register();
		DropProtection.register();
		HitEffects.register();
		ClientTickEvents.START_CLIENT_TICK.register(DropProtection::tick);

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.testomods.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));
		Features.zoomKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.testomods.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category));
		Cosmetics.init(); // nothing is chosen in Testo Mods: kept so every hook finds what it expects
		PackMixerConfig.settings().phone = false;

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			PreviewCache.pump(6_000_000L); // finished menu pictures, at most 6 ms per tick
			JpgTexture.tick(client);
			long t0 = System.nanoTime();
			HitEffects.tick(client);
			Features.tick(client);
			Sight.tick(client);
			if (AutoTest.ENABLED) AutoTest.tickNanos += System.nanoTime() - t0;
			AutoTest.tick(client);
			CrystalSound.tick(client);
			CrystalAnim.tick(client);
			HitCrosshair.tick(client);
			while (openKey.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new HubScreen(null));
				}
			}
		});
	}
}
