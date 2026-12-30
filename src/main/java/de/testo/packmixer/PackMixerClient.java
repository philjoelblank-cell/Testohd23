package de.testo.packmixer;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class PackMixerClient implements ClientModInitializer {
	public static final String MOD_ID = "testohd_styles";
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
		CustomPacks.load(); // your own packs: their colours and skies
		DurabilityGuard.register();
		DropProtection.register();
		HitEffects.register();
		ClientTickEvents.START_CLIENT_TICK.register(DropProtection::tick);

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.packmixer.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));
		Features.zoomKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.packmixer.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category));
		Emotes.key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.packmixer.emotes", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, category));

		Cosmetics.init();
		de.testo.packmixer.phone.mc.PhoneClient.init();

		// create the built-in "Made by Testo" packs once the game has loaded its textures
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Updater.checkAsync());
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> ChangelogScreen.maybeShow(screen));
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> PackLibrary.warmUp()); // the menu opens without reading every pack first
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			QuickReload.started(client.getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME));
			PackBuilder.rebuildAfterUpdate();
		});
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> BuiltinPacks.generateIfNeeded(written -> {
			PackLibrary.warmUp();
			// new pack versions were written: re-apply your saved choices so nothing you picked gets lost
			java.util.Map<String, String> sel = PackMixerConfig.loadSelection();
			String full = sel.get(DefaultCategories.FULL_PACK);
			if (BuiltinPacks.isComplete(full)) { // a whole Testohd pack was chosen: categories it didn't have yet (new crystal, anchor ...) get it too
				boolean changed = false;
				for (Category c : PackMixerConfig.loadCategories()) if (!sel.containsKey(c.id)) {
					sel.put(c.id, full);
					changed = true;
				}
				if (changed) PackMixerConfig.saveSelection(sel);
			}
			// reload the game's textures only if a pack you actually use was written again
			boolean used = false;
			for (String name : sel.values()) if (written.contains(name)) used = true;
			if (used) PackBuilder.rebuildAndApply();
		}));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			PreviewCache.pump(6_000_000L); // finished menu pictures, at most 6 ms per tick
			JpgTexture.tick(client);
			long t0 = System.nanoTime();
			HitEffects.tick(client);
			Features.tick(client);
			Sight.tick(client);
			CosmeticEffects.tick(client);
			Pets.tick(client);
			if (AutoTest.ENABLED) AutoTest.tickNanos += System.nanoTime() - t0;
			QuickReload.tick(client);
			CosModels.tick(client);
			Capes.tick(client);
			Emotes.tick(client);
			Updater.tick(client);
			CosmeticSync.tick(client);
			AutoTest.tick(client);
			CrystalSound.tick(client);
			CrystalAnim.tick(client);
			HitCrosshair.tick(client);
			SkyWeather.tick(client); // after the skies: it needs to know which one is on
			while (Emotes.key.consumeClick()) {
				if (client.screen == null && client.player != null) client.setScreen(new EmoteWheelScreen());
			}
			while (openKey.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new HubScreen(null));
				}
			}
		});
	}
}
