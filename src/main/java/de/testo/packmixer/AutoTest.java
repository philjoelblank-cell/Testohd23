package de.testo.packmixer;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Automatic screenshot test, only active with {@code -Dtestohd.autotest=true} (used by the GitHub build to check
 * the menus at every GUI scale and the packs / skies / cosmetics in a real world). Does nothing for players.
 */
final class AutoTest {
	static final boolean ENABLED = Boolean.getBoolean("testohd.autotest");
	/** Only the 3D cosmetics (fast check while building them). */
	static final boolean QUICK = Boolean.getBoolean("testohd.quick");

	private record Step(String name, BooleanSupplier ready, Runnable action, int delay) {
	}

	private static final Deque<Step> steps = new ArrayDeque<>();
	private static int waitTicks;
	private static int timeout;
	private static boolean started;

	private static void step(String name, int wait, Runnable action) {
		steps.add(new Step(name, () -> true, action, wait));
	}

	private static void when(String name, BooleanSupplier ready, Runnable action) {
		steps.add(new Step(name, () -> !PackBuilder.busy() && ready.getAsBoolean(), action, 5));
	}

	private static void shot(String name) {
		step("shot " + name, 3, () -> Screenshot.grab(Minecraft.getInstance().gameDirectory, name + ".png",
				Minecraft.getInstance().gameRenderer.mainRenderTarget(), 1, c -> { }));
	}

	private static void command(String cmd) {
		step("cmd " + cmd, 2, () -> {
			MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
			if (server != null) server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
					// run at the player, so ~ and ^ mean "here" and commands without a target hit the player
					cmd.startsWith("execute ") || server.getPlayerList().getPlayers().isEmpty() ? cmd : "execute as @p at @p run " + cmd));
		});
	}

	/** Moves the real mouse cursor (GUI coordinates). */
	private static void cursor(Minecraft mc, double guiX, double guiY) {
		try {
			long handle = 0;
			for (var m : mc.getWindow().getClass().getMethods())
				if (m.getParameterCount() == 0 && m.getReturnType() == long.class && (m.getName().equals("handle") || m.getName().equals("getWindow")))
					handle = (long) m.invoke(mc.getWindow());
			double s = mc.getWindow().getGuiScale();
			Class.forName("org.lwjgl.glfw.GLFW").getMethod("glfwSetCursorPos", long.class, double.class, double.class).invoke(null, handle, guiX * s, guiY * s);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("autotest: cursor", e);
		}
	}

	/** Writes a sky pack like many OptiFine sky packs (TXN style) into the resourcepacks folder. */
	private static void writeTestSkyPack() throws Exception {
		java.nio.file.Path root = mc().gameDirectory.toPath().resolve("resourcepacks/testohd_testsky");
		java.nio.file.Path sky = root.resolve("assets/minecraft/optifine/sky");
		java.nio.file.Files.createDirectories(sky.resolve("world0"));
		java.nio.file.Files.createDirectories(sky.resolve("world1"));
		java.nio.file.Files.writeString(root.resolve("pack.mcmeta"),
				"{\"pack\":{\"pack_format\":46,\"supported_formats\":[1,999],\"min_format\":1,\"max_format\":999,\"description\":\"Testohd sky test\"}}");
		// day: light blue with a white grid; night: dark violet with dots; dawn / dusk: orange / pink, half see-through
		box(sky.resolve("world0/day.png"), 0xFF4FA8FF, 0xFFFFFFFF, true);
		box(sky.resolve("world0/night.png"), 0xFF120A2A, 0xFFE0D0FF, false);
		box(sky.resolve("world0/dawn.png"), 0x90FF8A2A, 0xC0FFE0A0, true);
		box(sky.resolve("world0/dusk.png"), 0x90FF3A9A, 0xC0FFC0E0, true);
		box(sky.resolve("world1/1.png"), 0xFF0A3A2A, 0xFF7AFFB0, false);
		String[][] w0 = {
				{"5:00", "5:00", "19:00", "19:00", "replace", "axis=0 -1 0\n", "./day.png"},
				{"19:00", "19:00", "5:00", "5:00", "replace", "axis=0 -1 0\n", "./night.png"},
				{"4:00", "4:50", "5:10", "6:30", "alpha", "rotate=false\n", "./dawn.png"},
				{"17:45", "18:35", "19:10", "20:00", "alpha", "rotate=false\n", "./dusk.png"}};
		for (int i = 0; i < w0.length; i++) {
			String[] l = w0[i];
			java.nio.file.Files.writeString(sky.resolve("world0/sky" + (i + 1) + ".properties"), "startFadeIn=" + l[0] + "\nendFadeIn=" + l[1]
					+ "\nstartFadeOut=" + l[2] + "\nendFadeOut=" + l[3] + "\nblend=" + l[4] + "\n" + l[5] + "source=" + l[6] + "\n");
		}
		java.nio.file.Files.writeString(sky.resolve("world1/sky1.properties"), "blend=replace\naxis=0 -1 0\nsource=./1.png\n");
	}

	/** Bright orange with a dark frame: easy to see on the body and in the inventory. */
	private static void testPicture(java.nio.file.Path file, int w, int h) throws Exception {
		try (com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(w, h, true)) {
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++)
					img.setPixel(x, y, (x % 8 == 0 || y % 8 == 0) ? 0xFF5A1E00 : 0xFFFF7A00);
			img.writeToFile(file);
		}
	}

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	/** A 3x2 sky picture: one colour, with grid lines or dots in a second colour, each face numbered by its brightness. */
	private static void box(java.nio.file.Path file, int bg, int fg, boolean grid) throws Exception {
		int w = 768, h = 512, face = 256;
		try (com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(w, h, true)) {
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) {
					boolean line = grid ? (x % 32 < 2 || y % 32 < 2) : ((x * 7 + y * 13) % 97 == 0);
					int f = (y / face) * 3 + x / face; // face number: a band at the top of each face, 1 to 6 marks long
					boolean mark = y % face < 12 && x % face < 20 * (f + 1) && x % 20 < 14;
					int c = line || mark ? fg : bg;
					img.setPixel(x, y, c);
				}
			img.writeToFile(file);
		}
	}

	/**
	 * Custom skies from the resourcepacks folder: a TXN-like pack on top of a Testohd sky chosen in the menu.
	 * The pack on top must win completely (no layers of the other mixed in), at day, night, dawn and dusk.
	 */
	private static void skyPackTest(Minecraft mc) {
		step("sky pack write", 2, () -> {
			try {
				writeTestSkyPack();
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("autotest: SKY could not write the test pack", e);
			}
		});
		// a Testohd sky chosen in the menu
		step("sky testohd", 5, () -> {
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.put("sky", "Testo V1 Purple");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		step("sky testohd wait", 40, () -> { });
		when("sky testohd reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("time set 6000");
		step("sky look", 20, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(45);
			mc.player.setXRot(-40);
		});
		shot("skypack_0_testohd_only");
		// the Testohd sky over the whole day, looking east (sunrise side) and west (sunset side)
		for (int time : new int[]{6000, 11600, 12300, 12900, 13600, 18000, 22700, 23400}) {
			command("time set " + time);
			for (int side = 0; side < 2; side++) {
				final int sd = side;
				step("tsky " + time + " " + side, 12, () -> {
					mc.player.setYRot(sd == 0 ? -90 : 90);
					mc.player.setXRot(-12);
				});
				shot("tsky_" + time + "_" + (side == 0 ? "east" : "west"));
			}
		}
		command("time set 18000");
		step("tsky night up", 12, () -> mc.player.setXRot(-75));
		shot("tsky_18000_up");
		command("time set 6000");
		step("tsky back", 10, () -> {
			mc.player.setYRot(45);
			mc.player.setXRot(-40);
		});
		// the other pack in the resourcepacks folder, switched on on top
		step("sky enable pack", 5, () -> {
			var repo = mc.getResourcePackRepository();
			repo.reload();
			String id = null;
			for (String i : repo.getAvailableIds()) if (i.contains("testohd_testsky")) id = i;
			PackMixerClient.LOGGER.info("autotest: SKY test pack id={}", id);
			if (id == null) return;
			java.util.List<String> on = new java.util.ArrayList<>(repo.getSelectedIds());
			on.remove(id);
			on.add(id); // on top
			repo.setSelected(on);
			mc.reloadResourcePacks();
		});
		step("sky enable wait", 40, () -> { });
		when("sky enable reloaded", () -> mc.gui.overlay() == null, () -> { });
		step("sky settle", 20, () -> { });
		for (Object[] t : new Object[][]{{6000, "day"}, {18000, "night"}, {23300, "dawn"}, {12600, "dusk"}, {13500, "evening"}}) {
			command("time set " + t[0]);
			step("sky wait " + t[1], 10, () -> { });
			shot("skypack_" + t[1]);
		}
		command("time set 6000");
		step("sky up", 10, () -> mc.player.setXRot(-89));
		shot("skypack_day_up");
		// switched off again: the Testohd sky is back
		step("sky disable pack", 5, () -> {
			var repo = mc.getResourcePackRepository();
			java.util.List<String> on = new java.util.ArrayList<>(repo.getSelectedIds());
			on.removeIf(i -> i.contains("testohd_testsky"));
			repo.setSelected(on);
			mc.reloadResourcePacks();
		});
		step("sky disable wait", 40, () -> { });
		when("sky disable reloaded", () -> mc.gui.overlay() == null, () -> { });
		step("sky look again", 20, () -> mc.player.setXRot(-40));
		shot("skypack_9_testohd_again");
		step("sky reset", 5, () -> {
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.remove("sky");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		step("sky reset wait", 40, () -> { });
		when("sky reset reloaded", () -> mc.gui.overlay() == null, () -> { });
	}

	/** 1.13: drop protection, dropped item styles, hit effects, totem pop size. */
	private static void newFeatures(Minecraft mc) {
		// --- drop protection: first press keeps the sword, the second (after letting go) drops it
		command("gamemode survival");
		command("item replace entity @p weapon.mainhand with netherite_sword");
		// No Hotbar Dropping: Q (even twice) never drops anything from the hotbar
		step("nohot on", 2, () -> PackMixerConfig.settings().noHotbarDrop = true);
		command("item replace entity @p weapon.mainhand with stone 5");
		for (int i = 0; i < 2; i++) {
			step("nohot press " + i, 5, () -> ((de.testo.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop).packmixer$setClickCount(1));
		}
		step("nohot check", 2, () -> {
			PackMixerClient.LOGGER.info("autotest: NOHOTBAR kept={} (want true)", mc.player.getMainHandItem().is(net.minecraft.world.item.Items.STONE)
					&& mc.player.getMainHandItem().getCount() == 5);
			PackMixerConfig.settings().noHotbarDrop = false;
		});
		command("item replace entity @p weapon.mainhand with netherite_sword");
		step("drop 1", 5, () -> ((de.testo.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop).packmixer$setClickCount(1));
		step("drop 1 check", 2, () -> PackMixerClient.LOGGER.info("autotest: DROP first press kept={}", mc.player.getMainHandItem().is(net.minecraft.world.item.Items.NETHERITE_SWORD)));
		shot("drop_protect_message");
		step("drop 2", 5, () -> ((de.testo.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop).packmixer$setClickCount(1));
		step("drop 2 check", 2, () -> PackMixerClient.LOGGER.info("autotest: DROP second press dropped={}", mc.player.getMainHandItem().isEmpty()));
		command("item replace entity @p weapon.mainhand with dirt");
		step("drop dirt", 5, () -> ((de.testo.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop).packmixer$setClickCount(1));
		step("drop dirt check", 2, () -> PackMixerClient.LOGGER.info("autotest: DROP unprotected dropped at once={}", mc.player.getMainHandItem().isEmpty()));
		// a picked item can't be dropped at all, not even with a second press
		step("drop pick dirt", 2, () -> PackMixerConfig.settings().dropProtectedItems = new java.util.ArrayList<>(java.util.List.of("dirt")));
		command("item replace entity @s weapon.mainhand with dirt");
		step("drop picked 1", 5, () -> ((de.testo.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop).packmixer$setClickCount(1));
		step("drop picked 2", 5, () -> ((de.testo.packmixer.mixin.KeyMappingAccessor) mc.options.keyDrop).packmixer$setClickCount(1));
		step("drop picked check", 2, () -> {
			PackMixerClient.LOGGER.info("autotest: DROP picked item kept after two presses={}", !mc.player.getMainHandItem().isEmpty());
			PackMixerConfig.settings().dropProtectedItems = new java.util.ArrayList<>();
		});
		// protected items can still go into an ender chest (only throwing them out is blocked)
		command("item replace entity @s weapon.mainhand with netherite_sword");
		command("setblock ~ ~ ~2 ender_chest");
		step("ender open", 10, () -> {
			net.minecraft.core.BlockPos pos = mc.player.blockPosition().offset(0, 0, 2);
			mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
					new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
		});
		step("ender store", 10, () -> {
			if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs) {
				var menu = cs.getMenu();
				int hotbar0 = menu.slots.size() - 9 + mc.player.getInventory().getSelectedSlot();
				mc.gameMode.handleContainerInput(menu.containerId, hotbar0, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, mc.player);
			}
		});
		step("ender check", 5, () -> {
			boolean stored = false;
			if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs)
				for (int i = 0; i < 27; i++) if (cs.getMenu().slots.get(i).getItem().is(net.minecraft.world.item.Items.NETHERITE_SWORD)) stored = true;
			PackMixerClient.LOGGER.info("autotest: DROP protected item stored in ender chest={}", stored);
			mc.gui.setScreen(null);
		});
		command("setblock ~ ~ ~2 air");
		command("gamemode creative");
		command("kill @e[type=item]");
		// --- dropped items: a row of items in front of the player, one shot per style
		step("loot look", 10, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(35);
		});
		command("fill ~-4 ~ ~1 ~4 ~4 ~7 air");
		String[] loot = {"netherite_sword", "totem_of_undying", "ender_pearl", "obsidian", "golden_apple"};
		for (int i = 0; i < loot.length; i++)
			command("summon item ~" + (i - 2) * 0.8 + " ~ ~3 {Item:{id:\"minecraft:" + loot[i] + "\",count:1},PickupDelay:32767s}");
		for (String mode : new String[]{"VANILLA", "STILL", "FACE", "FACE_2D", "FLAT"}) {
			step("loot " + mode, 30, () -> {
				PackMixerConfig.settings().lootMode = mode;
				PackMixerConfig.settings().lootScale = mode.equals("FLAT") ? 1.6 : 1.0;
			});
			shot("loot_" + mode.toLowerCase());
		}
		step("loot only sword", 30, () -> {
			PackMixerConfig.settings().lootMode = "FLAT";
			PackMixerConfig.settings().lootScale = 1.6;
			PackMixerConfig.settings().lootItems = new java.util.ArrayList<>(java.util.List.of("netherite_sword"));
		});
		shot("loot_only_sword");
		step("loot big totem", 30, () -> {
			PackMixerConfig.settings().lootItems = new java.util.ArrayList<>();
			PackMixerConfig.settings().lootMode = "VANILLA";
			PackMixerConfig.settings().lootScale = 1.0;
			PackMixerConfig.settings().lootBigItems = new java.util.ArrayList<>(java.util.List.of("totem_of_undying"));
		});
		shot("loot_big_totem");
		step("loot big reset", 2, () -> PackMixerConfig.settings().lootBigItems = new java.util.ArrayList<>());
		step("loot reset", 2, () -> {
			PackMixerConfig.settings().lootItems = new java.util.ArrayList<>();
			PackMixerConfig.settings().lootMode = "VANILLA";
			PackMixerConfig.settings().lootScale = 1.0;
		});
		command("kill @e[type=item]");
		// --- hit effects: every shape, in front of the player
		step("fx look", 10, () -> mc.player.setXRot(20));
		for (String type : HitEffects.TYPES) {
			step("fx " + type, 1, () -> {
				PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();
				fx.type = type;
				fx.color = 0xB48CFF;
				HitEffects.play(fx, mc.player.position().add(0, 0, 5), 1.0);
			});
			step("fx wait " + type, 7, () -> { });
			shot("fx_" + type.toLowerCase());
			step("fx settle " + type, 30, () -> { });
		}
		// --- kill effect: a zombie with half a heart, hit once
		command("fill ~-4 ~ ~1 ~4 ~4 ~7 air");
		command("summon zombie ~ ~ ~2.2 {Health:0.5f,NoAI:1b,PersistenceRequired:1b}");
		step("kill aim", 15, () -> {
			PackMixerConfig.settings().killFxMobs = true;
			mc.player.setXRot(25);
		});
		step("kill hit", 4, () -> {
			for (var e : mc.level.entitiesForRendering())
				if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("zombie") && e.distanceTo(mc.player) < 5) {
					mc.gameMode.attack(mc.player, e);
					break;
				}
		});
		shot("fx_kill_zombie");
		step("kill reset", 30, () -> PackMixerConfig.settings().killFxMobs = false);
		// --- mace: the effect only for a smash that really does damage
		for (String tag : new String[]{"real", "blocked", "kill", "swap"}) { // kill: the smash kills it -> only the kill effect
			boolean invulnerable = tag.equals("blocked");
			command("kill @e[type=zombie]");
			command("fill ~-4 ~ ~1 ~4 ~4 ~7 air");
			if (tag.equals("kill")) step("mace kill fx on", 1, () -> PackMixerConfig.settings().killFxMobs = true);
			command("summon zombie ~ ~ ~2 {NoAI:1b,PersistenceRequired:1b,Health:" + (tag.equals("kill") ? "2f" : "200f")
					+ ",Attributes:[{id:\"minecraft:max_health\",base:200}]"
					+ (invulnerable ? ",Invulnerable:1b" : "") + ",Tags:[\"macetest\"]}");
			command("item replace entity @s weapon.mainhand with mace");
			if (tag.equals("swap")) { // hit with the sword, switch to the mace right after the click
				command("item replace entity @s hotbar.0 with netherite_sword");
				command("item replace entity @s hotbar.1 with mace");
				step("swap select sword", 2, () -> mc.player.getInventory().setSelectedSlot(0));
			}
			command("gamemode survival");
			command("tp @s ~ ~7 ~");
			step("mace fall " + tag, 2, () -> mc.player.setXRot(70));
			// hit when the zombie is in reach while still falling
			when("mace hit " + tag, () -> mc.player.onGround() || nearestZombie(mc) != null && mc.player.getY() - nearestZombie(mc).getY() < 2.6, () -> {
				var z = nearestZombie(mc);
				PackMixerClient.LOGGER.info("autotest: MACE {} attack fall={} onGround={}", tag, mc.player.fallDistance, mc.player.onGround());
				if (z != null) mc.gameMode.attack(mc.player, z);
				if (tag.equals("swap")) mc.player.getInventory().setSelectedSlot(1);
			});
			if (tag.equals("real")) { // the effect moves along when the target is carried away (Wind Burst, knockback)
				final double[] fx0 = new double[1];
				step("mace follow a", 1, () -> fx0[0] = HitEffects.testMaceX());
				command("execute as @e[tag=macetest] at @s run tp @s ~3 ~ ~");
				step("mace follow b", 3, () -> { });
				step("mace follow c", 1, () -> PackMixerClient.LOGGER.info("autotest: MACE follow moved={} (want about 3)",
						HitEffects.testMaceX() - fx0[0]));
			}
			step("mace wait " + tag, 15, () -> { });
			step("mace health " + tag, 2, () -> {
				var z = nearestZombie(mc);
				PackMixerClient.LOGGER.info("autotest: MACE {} zombie health after={}", tag,
						z instanceof net.minecraft.world.entity.LivingEntity le ? le.getHealth() : -1);
			});
			command("kill @e[tag=macetest]");
			command("kill @e[type=zombie]");
			command("gamemode creative");
		}
		command("item replace entity @s weapon.mainhand with air");
		// --- never on yourself: your own totem pop / death shows no effect, someone else's does
		command("summon zombie ~ ~ ~3 {NoAI:1b,PersistenceRequired:1b,Tags:[\"selftest\"]}");
		step("self fx", 3, () -> {
			int before = HitEffects.started;
			HitEffects.onEntityEvent(mc.player, (byte) 35);
			HitEffects.onEntityEvent(mc.player, (byte) 3);
			int self = HitEffects.started - before;
			var z = nearestZombie(mc);
			int other = 0;
			if (z != null) {
				before = HitEffects.started;
				HitEffects.onEntityEvent(z, (byte) 35);
				other = HitEffects.started - before;
			}
			PackMixerClient.LOGGER.info("autotest: SELF fx on me={} (want 0) on other={} (want 1)", self, other);
		});
		command("kill @e[tag=selftest]");
		// --- totem pop size: small and big
		for (double size : new double[]{0.5, 2.0}) {
			step("totem " + size, 1, () -> {
				PackMixerConfig.settings().totemPopScale = size;
				mc.gameRenderer.displayItemActivation(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
			});
			step("totem wait " + size, 9, () -> { });
			shot("totem_pop_" + (int) (size * 100));
			step("totem settle " + size, 40, () -> { });
		}
		step("totem reset", 2, () -> PackMixerConfig.settings().totemPopScale = 1.0);
		// --- settings pages with their previews, all tabs
		for (String entry : new String[]{"hit_effects", "dropped_loot", "totem_pop", "drop_protection", "low_shield"}) {
			step("page " + entry, 25, () -> {
				PackMixerSettingsScreen.lastSelected = entry;
				mc.gui.setScreen(new PackMixerSettingsScreen(null));
			});
			shot("page_" + entry);
		}
		// every effect shape in the settings preview (two moments each)
		for (String type : HitEffects.TYPES) {
			step("preview " + type, 12, () -> {
				PackMixerConfig.settings().killFx.type = type;
				PackMixerSettingsScreen.lastSelected = "hit_effects";
				mc.gui.setScreen(new PackMixerSettingsScreen(null));
			});
			shot("preview_" + type.toLowerCase() + "_a");
			step("preview b " + type, 3, () -> { });
			shot("preview_" + type.toLowerCase() + "_b");
		}
		step("preview reset", 2, () -> PackMixerConfig.settings().killFx.type = "SHOCKWAVE");
		// the item picker (Drop Protection)
		step("picker open", 25, () -> mc.gui.setScreen(new ItemPickerScreen(null, net.minecraft.network.chat.Component.translatable("packmixer.feature.drop_protection"),
				java.util.List.of("golden_apple", "totem_of_undying", "*_sword"), list -> PackMixerClient.LOGGER.info("autotest: PICKER {}", list))));
		shot("picker");
		step("close pages", 5, () -> mc.gui.setScreen(null));
	}

	private static net.minecraft.world.entity.Entity nearestZombie(Minecraft mc) {
		for (var e : mc.level.entitiesForRendering()) // the test zombie first (night zombies may be around too)
			if (e instanceof net.minecraft.world.entity.LivingEntity le && le.getMaxHealth() > 100) return e;
		for (var e : mc.level.entitiesForRendering())
			if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("zombie") && e.distanceTo(mc.player) < 12)
				return e;
		return null;
	}

	/** "Reset textures" button: choose something, then reset with two clicks; afterwards nothing is chosen. */
	private static void resetTest(Minecraft mc) {
		// the menus stay open for a while: nothing may hurt the test player meanwhile (fire from earlier tests)
		command("effect give @s minecraft:fire_resistance infinite 0 true");
		command("effect give @s minecraft:resistance infinite 4 true");
		command("effect give @s minecraft:instant_health 1 5 true");
		step("reset open", 30, () -> mc.gui.setScreen(new PackMixerScreen(null)));
		step("reset choose", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) {
				s.testSelect(0);
				PackMixerClient.LOGGER.info("autotest: RESET choose {}", s.testClick(1, 0));
			}
		});
		// whole packs -> "Default": every category back to default
		step("fulldefault click", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) {
				int before = s.testSelected();
				String r = s.testClick(0, 0);
				PackMixerClient.LOGGER.info("autotest: FULLDEFAULT before={} after={} (want >1 / 0) {}", before, s.testSelected(), r);
			}
		});
		shot("fulldefault");
		step("reset choose again", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) PackMixerClient.LOGGER.info("autotest: RESET choose again {}", s.testClick(1, 0));
		});
		step("reset apply", 5, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testApply();
		});
		step("reset before", 60, () -> {
			PackMixerClient.LOGGER.info("autotest: RESET before selected={}", PackMixerConfig.loadSelection().size());
			mc.gui.setScreen(new PackMixerScreen(null));
		});
		step("reset arm", 20, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testReset();
		});
		shot("reset_confirm");
		step("reset confirm", 5, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testReset();
		});
		step("reset stays", 10, () -> PackMixerClient.LOGGER.info("autotest: RESET stays screen={} chosen={} saved={} (want PackMixerScreen / 0 / still saved)",
				mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(),
				mc.gui.screen() instanceof PackMixerScreen s ? s.testSelected() : -1, PackMixerConfig.loadSelection().size()));
		shot("reset_done");
		step("reset choose new", 5, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) PackMixerClient.LOGGER.info("autotest: RESET choose new {}", s.testClick(2, 0));
		});
		step("reset done", 5, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testApply();
		});
		step("reset after", 60, () -> PackMixerClient.LOGGER.info("autotest: RESET after selected={} screen={} (want >0 / none)",
				PackMixerConfig.loadSelection().size(), mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()));
	}

	/** The cosmetics menu in the icy Mods look, in the world (your figure on the left), two tabs. */
	private static void cosMenu(Minecraft mc) {
		when("cos menu reloaded", () -> mc.gui.overlay() == null, () -> { });
		for (Cosmetics.Slot sl : new Cosmetics.Slot[]{Cosmetics.Slot.FACE, Cosmetics.Slot.EFFECT}) {
			step("cos menu " + sl, 25, () -> {
				CosmeticsScreen.lastSlot = sl;
				mc.gui.setScreen(new CosmeticsScreen(null));
			});
			shot("cos_menu_" + sl.name().toLowerCase());
		}
		// how fast the menu draws (the Effects tab with the figure and its effect)
		step("cos perf start", 1, () -> {
			FrameStats.start("cosmetics menu effects tab");
			CosmeticsScreen.perfReport();
		});
		step("cos perf", 60, () -> { });
		step("cos perf stop", 1, () -> {
			FrameStats.stop();
			PackMixerClient.LOGGER.info("autotest: PERF cosmetics parts {}", CosmeticsScreen.perfReport());
		});
		// Effects has many items: the grid scrolls (smoothly) instead of squeezing the cards
		step("cos menu scroll", 5, () -> {
			if (mc.gui.screen() instanceof CosmeticsScreen c) c.testScroll(2);
		});
		shot("cos_menu_effect_glide");
		step("cos menu scrolled", 12, () -> { });
		shot("cos_menu_effect_scrolled");
		// effects in the preview: the real pieces around the figure (a few kinds)
		for (String fx : new String[]{"fx_fire_aura", "fx_ice_aura", "fx_dragon_aura", "fx_star_aura", "orb_ghosts"}) {
			step("cos prev " + fx, 45, () -> {
				Cosmetics.Slot.EFFECT.set(fx);
				CosmeticsScreen.lastSlot = Cosmetics.Slot.EFFECT;
				mc.gui.setScreen(new CosmeticsScreen(null));
			});
			shot("cos_prev_" + fx);
		}
		step("cos prev back", 2, () -> Cosmetics.Slot.EFFECT.set("fx_heavenly"));
		step("page packmixer", 20, () -> {
			PackMixerSettingsScreen.lastSelected = "packmixer";
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		shot("page_packmixer");
		step("cos menu close", 5, () -> mc.gui.setScreen(null));
	}

	/** Hover zoom: the mouse over a Mods card and over a pack card (cards zoom in a little). */
	private static void hoverZoom(Minecraft mc) {
		step("hover mods", 25, () -> {
			PackMixerSettingsScreen.openDetail = false; // the cards, not a page
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		step("hover mods move", 15, () -> {
			if (mc.gui.screen() instanceof PackMixerSettingsScreen sc) {
				int[] c = sc.testCardCenter(1);
				if (c != null) cursor(mc, c[0], c[1]);
			}
		});
		shot("hover_mods");
		step("hover mods done", 2, () -> PackMixerSettingsScreen.openDetail = true);
		step("hover packs", 25, () -> mc.gui.setScreen(new PackMixerScreen(null)));
		step("hover packs move", 15, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen ps) {
				int[] c = ps.testCardCenter(2);
				if (c != null) cursor(mc, c[0], c[1]);
			}
		});
		shot("hover_packs");
		step("hover close", 5, () -> {
			cursor(mc, 2, 2);
			mc.gui.setScreen(null);
		});
	}

	/** Crystal Glow: a placed end crystal without and with the glow (colours, see-through glass, shine). */
	private static void crystalGlowTest(Minecraft mc) {
		command("kill @e[type=minecraft:end_crystal]");
		step("cg look", 5, () -> {
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(8);
		});
		command("summon minecraft:end_crystal ~ ~ ~4 {ShowBottom:1b}");
		step("cg off", 30, () -> PackMixerConfig.settings().crystalGlow = false);
		shot("cglow_off");
		step("cg pink", 30, () -> {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			s.crystalGlow = true;
			s.crystalGlowColor = 0xFF5AE0;
			s.crystalGlowStrength = 70;
			s.crystalGlassOpacity = 100;
			s.crystalGlint = false;
		});
		shot("cglow_pink");
		step("cg cyan glass", 30, () -> {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			s.crystalGlowColor = 0x4FD8FF;
			s.crystalGlowStrength = 100;
			s.crystalGlassOpacity = 30;
			s.crystalGlint = true;
		});
		shot("cglow_cyan_glass_shine");
		command("time set midnight");
		step("cg night", 30, () -> PackMixerConfig.settings().crystalGlowColor = 0xFF4A4A);
		shot("cglow_red_night");
		command("time set noon");
		step("cg page", 25, () -> {
			PackMixerSettingsScreen.lastSelected = "crystal_glow";
			PackMixerSettingsScreen.openDetail = true;
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		shot("page_crystal_glow");
		step("cg reset", 5, () -> {
			mc.gui.setScreen(null);
			PackMixerConfig.settings().crystalGlow = false;
		});
		command("kill @e[type=minecraft:end_crystal]");
	}

	/** Pop Chams (neon outline at a totem pop) and the christmas totem with its 8 eye colours. */
	private static void popChamsXmasTest(Minecraft mc) {
		command("kill @e[type=zombie]");
		step("chams look", 5, () -> {
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(10);
		});
		command("summon zombie ~ ~ ~4 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"chamstest\"],Rotation:[180f,0f]}");
		step("chams pop", 4, () -> {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			s.popChams = true;
			s.popChamsColor = PopChams.COLORS[0];
			s.popChamsSeconds = 3;
			var z = nearestZombie(mc);
			PopChams.lastCount = 0;
			if (z != null) HitEffects.onEntityEvent(z, (byte) 35); // the real totem pop path
			PackMixerClient.LOGGER.info("autotest: CHAMS pop pieces={} (want 256)", PopChams.lastCount);
		});
		command("kill @e[tag=chamstest]");
		step("chams show", 4, () -> { });
		shot("chams_purple");
		step("chams fading", 36, () -> { });
		shot("chams_fading");
		command("time set midnight");
		step("chams night", 6, () -> PopChams.spawn(mc.player.getX() + 1.2, mc.player.getY(), mc.player.getZ() + 3.5, 200, 1f, PopChams.COLORS[4], 3));
		shot("chams_green_night");
		command("time set noon");
		step("chams page", 25, () -> {
			PackMixerSettingsScreen.lastSelected = "pop_chams";
			PackMixerSettingsScreen.openDetail = true;
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		shot("page_pop_chams");
		step("chams off", 3, () -> {
			mc.gui.setScreen(null);
			PackMixerConfig.settings().popChams = false;
		});
		// --- christmas totem: the 8 packs, then one of them in the hand
		step("xmas packs", 3, () -> {
			BuiltinPacks.christmasTotems();
			int n = 0;
			for (String c : BuiltinPacks.XMAS_TOTEM_NAMES)
				if (java.nio.file.Files.exists(PackMixerConfig.packsDir().resolve(BuiltinPacks.XMAS_TOTEM + c + "/assets/minecraft/textures/item/totem_of_undying.png"))) n++;
			PackMixerClient.LOGGER.info("autotest: XMAS totem packs={} (want 8)", n);
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.put("totem", BuiltinPacks.XMAS_TOTEM + "Rot");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		step("xmas wait", 40, () -> { });
		when("xmas reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("item replace entity @p hotbar.0 with totem_of_undying");
		command("item replace entity @p hotbar.1 with totem_of_undying");
		step("xmas hand", 15, () -> {
			mc.player.getInventory().setSelectedSlot(0);
			mc.player.setXRot(20);
		});
		shot("xmas_totem_hand");
		step("xmas grid", 10, () -> mc.gui.setScreen(new XmasGrid()));
		shot("xmas_totem_all");
		step("xmas back", 5, () -> {
			mc.gui.setScreen(null);
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.remove("totem");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		step("xmas back wait", 30, () -> { });
		when("xmas back reloaded", () -> mc.gui.overlay() == null, () -> { });
	}

	/** Test picture: the 8 christmas totems big, with their names. */
	static final class XmasGrid extends net.minecraft.client.gui.screens.Screen {
		private final java.util.List<net.minecraft.resources.Identifier> ids = new java.util.ArrayList<>();

		XmasGrid() {
			super(net.minecraft.network.chat.Component.literal("xmas"));
			for (int i = 0; i < BuiltinPacks.XMAS_TOTEM_NAMES.length; i++) {
				try (java.io.InputStream in = java.nio.file.Files.newInputStream(PackMixerConfig.packsDir().resolve(BuiltinPacks.XMAS_TOTEM + BuiltinPacks.XMAS_TOTEM_NAMES[i] + "/pack.png"))) {
					var img = com.mojang.blaze3d.platform.NativeImage.read(in);
					var id = net.minecraft.resources.Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "test/xmas" + i);
					Minecraft.getInstance().getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(() -> "xmas", img));
					ids.add(id);
				} catch (Exception e) {
					ids.add(null);
				}
			}
		}

		@Override
		public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			g.fill(0, 0, this.width, this.height, 0xFF160C2A);
			int n = ids.size(), size = Math.min(this.width / (n + 1), this.height / 3);
			int x0 = this.width / 2 - n * size / 2, y0 = this.height / 2 - size / 2;
			for (int i = 0; i < n; i++) {
				if (ids.get(i) == null) continue;
				g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, ids.get(i), x0 + i * size + 2, y0, 0f, 0f, size - 4, size - 4, 16, 16, 16, 16, -1);
				String name = BuiltinPacks.XMAS_TOTEM_NAMES[i];
				g.text(this.font, name, x0 + i * size + size / 2 - this.font.width(name) / 2, y0 + size + 2, 0xFFFFFFFF, true);
			}
		}
	}

	/** Studio: paint a totem and a placed crystal, save; the totem is then used in the game. */
	private static void studioTest(Minecraft mc) {
		step("studio open", 25, () -> mc.gui.setScreen(new StudioScreen(null)));
		step("studio totem", 10, () -> {
			if (mc.gui.screen() instanceof StudioScreen st) {
				st.testSelect(0);
				st.testPaint();
				PackMixerClient.LOGGER.info("autotest: STUDIO painted {}", st.testInfo());
			}
		});
		shot("studio_totem");
		step("studio save", 5, () -> {
			if (mc.gui.screen() instanceof StudioScreen st) st.testSave();
		});
		when("studio reloaded", () -> mc.gui.overlay() == null, () -> { });
		step("studio check", 20, () -> PackMixerClient.LOGGER.info("autotest: STUDIO saved file={} chosen={} (want true / Testo Studio)",
				java.nio.file.Files.exists(PackMixerConfig.packsDir().resolve("Testo Studio/assets/minecraft/textures/item/totem_of_undying.png")),
				PackMixerConfig.loadSelection().get("totem")));
		shot("studio_saved");
		step("studio crystal", 15, () -> {
			if (mc.gui.screen() instanceof StudioScreen st) {
				st.testSelect(2);
				PackMixerClient.LOGGER.info("autotest: STUDIO crystal {}", st.testInfo());
			}
		});
		shot("studio_crystal");
		// the item table ("+"): every item of the game, pick one -> it is in the Studio table and opens
		step("studio table", 15, () -> {
			if (mc.gui.screen() instanceof StudioScreen st) mc.gui.setScreen(ItemPickerScreen.single(st, net.minecraft.network.chat.Component.translatable("packmixer.studio.table"), null, id -> { }));
		});
		shot("studio_table");
		step("studio add", 15, () -> {
			StudioScreen st = new StudioScreen(null);
			mc.gui.setScreen(st);
			st.testAdd("blaze_rod");
			st.testPaint();
			PackMixerClient.LOGGER.info("autotest: STUDIO added {} targets={}", st.testInfo(), st.testTargets());
			st.testSave();
		});
		when("studio add reloaded", () -> mc.gui.overlay() == null, () -> { });
		step("studio add check", 15, () -> PackMixerClient.LOGGER.info("autotest: STUDIO blaze file={} from={} (want true / the Testo Styles pack)",
				java.nio.file.Files.exists(PackMixerConfig.packsDir().resolve("Testo Studio/assets/minecraft/textures/item/blaze_rod.png")),
				mc.getResourceManager().getResource(net.minecraft.resources.Identifier.withDefaultNamespace("textures/item/blaze_rod.png"))
						.map(r -> r.sourcePackId()).orElse("none")));
		shot("studio_blaze");
		step("studio close", 5, () -> mc.gui.setScreen(null));
		command("item replace entity @p weapon.offhand with blaze_rod");
		command("item replace entity @p weapon.mainhand with totem_of_undying");
		step("studio hand", 20, () -> {
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			mc.player.setXRot(10);
		});
		shot("studio_totem_in_hand");
	}

	/** Cobweb outline: the settings page with its preview, then real cobwebs in the world as frames (red, 3 px). */
	private static void cobwebTest(Minecraft mc) {
		step("cobweb page", 25, () -> {
			PackMixerConfig.settings().cobwebOutline = true;
			PackMixerConfig.settings().cobwebWidth = 3;
			PackMixerConfig.settings().cobwebColor = 0xFF3A3A;
			PackMixerSettingsScreen.lastSelected = "cobweb";
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		shot("page_cobweb");
		step("cobweb apply", 5, () -> {
			mc.gui.setScreen(null);
			PackBuilder.rebuildAndApply();
		});
		when("cobweb reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("fill ~-2 ~ ~3 ~2 ~2 ~3 cobweb");
		command("setblock ~ ~ ~5 cobweb");
		step("cobweb look", 30, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(15);
		});
		shot("cobweb_world");
		// like the player's picture: default white thin frame, web inside, one cobweb up close
		step("cobweb white", 5, () -> {
			PackMixerConfig.settings().cobwebWidth = 2;
			PackMixerConfig.settings().cobwebColor = 0xFFFFFF;
			PackMixerConfig.settings().cobwebShowWeb = true;
			PackBuilder.rebuildAndApply();
		});
		when("cobweb white reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("fill ~-2 ~ ~3 ~2 ~2 ~3 air");
		step("cobweb close", 30, () -> mc.player.setXRot(20));
		shot("cobweb_white");
		step("cobweb off", 5, () -> {
			PackMixerConfig.settings().cobwebOutline = false;
			PackMixerConfig.settings().cobwebWidth = 2;
			PackMixerConfig.settings().cobwebColor = 0xFFFFFF;
			PackMixerConfig.saveSettings();
			PackBuilder.rebuildAndApply();
		});
		when("cobweb off reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("fill ~-2 ~ ~3 ~2 ~2 ~5 air");
	}

	/** Every V pack has its Basic totem (no animation, only the eye colour). */
	private static void basicTotems() {
		step("basic totems", 2, () -> {
			int n = 0, ok = 0;
			for (String name : new String[]{"Testo V1 Purple", "Testo V1 Orange", "Testo V1 Black", "Testo V1 Turquoise", "Testo V1 White",
					"Testo V2 Mono", "Testo V2 Navy", "Testo V3 Aurora", "Testo V3 Ember", "Testo V3 Warp"}) {
				n++;
				java.nio.file.Path tex = PackMixerConfig.packsDir().resolve(name + " Basic/assets/minecraft/textures/item/totem_of_undying.png");
				java.nio.file.Path meta = PackMixerConfig.packsDir().resolve(name + " Basic/assets/minecraft/textures/item/totem_of_undying.png.mcmeta");
				if (java.nio.file.Files.exists(tex) && !java.nio.file.Files.exists(meta)) ok++;
			}
			PackMixerClient.LOGGER.info("autotest: BASIC totems ok={} of {}", ok, n);
			basicTotemSheet();
		});
	}

	/** Picture of all basic totems side by side (8x scaled), saved next to the screenshots. */
	private static void basicTotemSheet() {
		try {
			java.util.List<java.nio.file.Path> list = new java.util.ArrayList<>();
			try (var dirs = java.nio.file.Files.list(PackMixerConfig.packsDir())) {
				dirs.filter(d -> d.getFileName().toString().endsWith(" Basic")).sorted().forEach(d ->
						list.add(d.resolve("assets/minecraft/textures/item/totem_of_undying.png")));
			}
			int s = 8, cell = 16 * s + 16, cols = Math.min(10, Math.max(1, list.size()));
			int rows = (list.size() + cols - 1) / cols;
			var out = new java.awt.image.BufferedImage(cols * cell + 16, Math.max(1, rows) * cell + 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++) out.setRGB(x, y, 0xFF2A2440);
			for (int i = 0; i < list.size(); i++) {
				if (!java.nio.file.Files.exists(list.get(i))) continue;
				var img = javax.imageio.ImageIO.read(list.get(i).toFile());
				if (img == null) continue;
				int ox = 16 + (i % cols) * cell, oy = 16 + (i / cols) * cell, w = Math.min(16, img.getWidth()), h = Math.min(16, img.getHeight());
				for (int y = 0; y < h * s; y++) for (int x = 0; x < w * s; x++) {
					int p = img.getRGB(x / s, y / s);
					if ((p >>> 24) > 10) out.setRGB(ox + x, oy + y, p);
				}
			}
			java.nio.file.Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots");
			java.nio.file.Files.createDirectories(dir);
			javax.imageio.ImageIO.write(out, "png", dir.resolve("basic_totems.png").toFile());
			PackMixerClient.LOGGER.info("autotest: BASIC sheet {} totems", list.size());
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("autotest: BASIC sheet failed", e);
		}
	}

	/** Smooth scrolling: the pack cards glide to their new place (one shot in the middle of the movement). */
	private static void glideTest(Minecraft mc) {
		step("glide open", 30, () -> mc.gui.setScreen(new PackMixerScreen(null)));
		step("glide cat", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect(2);
		});
		step("glide scroll", 2, () -> {
			if (mc.gui.screen() != null) mc.gui.screen().mouseScrolled(mc.gui.screen().width / 2.0, mc.gui.screen().height / 2.0, 0, -1);
		});
		shot("glide_mid");
		step("glide end", 10, () -> { });
		shot("glide_end");
		step("glide close", 5, () -> mc.gui.setScreen(null));
	}

	/**
	 * Like a player: on the title screen (no world) the intro starts. Esc does nothing, "Next" (bottom right) only comes
	 * when a clip is through, and a real click on it goes on; clicking through every point ends at the changelog.
	 */
	private static void titleSteps(Minecraft mc) {
		step("steps open", 20, () -> mc.gui.setScreen(new TrailerScreen(new ChangelogScreen(new net.minecraft.client.gui.screens.TitleScreen(), "1.2"), "1.2", "1.1.8")));
		step("steps esc", 4, () -> {
			if (mc.gui.screen() != null) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 27, 0));
		});
		step("steps after esc", 1, () -> {
			var scr = mc.gui.screen();
			PackMixerClient.LOGGER.info("autotest: STEPS esc screen={} ready={} button={}", scr == null ? "none" : scr.getClass().getSimpleName(),
					scr instanceof TrailerScreen t && t.testReady(), scr instanceof TrailerScreen t2 ? t2.testButton()[2] : -1);
		});
		shot("steps_early");
		for (int i = 0; i < 18; i++) {
			final int n = i;
			if (n > 1 && n < 13) {
				step("steps half " + n, 30, () -> { });
				shot("half_" + (n < 10 ? "0" : "") + n);
			}
			when("steps ready " + n, () -> !(mc.gui.screen() instanceof TrailerScreen t) || t.testReady(), () -> {
				if (mc.gui.screen() instanceof TrailerScreen t) {
					int[] b = t.testButton();
					PackMixerClient.LOGGER.info("autotest: STEPS ready {} scene={}/{} button={},{} {}x{}", n, t.testScene() + 1, t.testScenes(), b[0], b[1], b[2], b[3]);
				}
			});
			step("steps wait " + n, 6, () -> { });
			if (n < 16) shot("steps_" + (n < 10 ? "0" : "") + n);
			step("steps click " + n, 14, () -> {
				if (!(mc.gui.screen() instanceof TrailerScreen t)) return;
				int[] b = t.testButton();
				var ev = new net.minecraft.client.input.MouseButtonEvent(b[0] + b[2] / 2.0, b[1] + b[3] / 2.0, new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
				t.mouseClicked(ev, false);
				t.mouseReleased(ev);
			});
			step("steps next " + n, 2, () -> {
				if (mc.gui.screen() instanceof TrailerScreen t)
					PackMixerClient.LOGGER.info("autotest: STEPS after click {} scene={} ready={}", n, t.testScene() + 1, t.testReady());
			});
		}
		step("steps end", 10, () -> PackMixerClient.LOGGER.info("autotest: STEPS end screen={}", mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()));
		shot("steps_end");
		step("steps news scroll", 5, () -> {
			if (mc.gui.screen() instanceof ChangelogScreen c) c.testScroll();
		});
		shot("steps_end2");
		step("steps close", 20, () -> {
			if (mc.gui.screen() instanceof ChangelogScreen c) c.onClose();
		});
		step("steps back", 10, () -> PackMixerClient.LOGGER.info("autotest: STEPS back screen={}", mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()));
	}

	/** Skipping the intro trailer (early, in the middle) must go on to the changelog and back without a crash. */
	private static void trailerSkip(Minecraft mc) {
		for (int at : new int[]{10, 120}) {
			step("skip open " + at, at, () -> mc.gui.setScreen(new TrailerScreen(new ChangelogScreen(new net.minecraft.client.gui.screens.TitleScreen(), "1.16.0"), "1.16.0", "1.15.1")));
			step("skip press " + at, 20, () -> {
				PackMixerClient.LOGGER.info("autotest: SKIP at {} screen={}", at, mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName());
				if (mc.gui.screen() instanceof TrailerScreen t) t.onClose();
			});
			shot("skip_changelog_" + at);
			step("skip changelog close " + at, 20, () -> {
				PackMixerClient.LOGGER.info("autotest: SKIP after at {} screen={}", at, mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName());
				if (mc.gui.screen() != null) mc.gui.screen().onClose();
			});
			step("skip back " + at, 10, () -> {
				PackMixerClient.LOGGER.info("autotest: SKIP back at {} screen={}", at, mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName());
				mc.gui.setScreen(null);
			});
		}
	}

	/** The 3D cosmetics: every hat / face piece close up, wings and back pieces around, in the world standing, crouching and running. */
	private static void cosmetics3d(Minecraft mc) {
		// a test before can leave the player dead (fire, a fall): respawn first, or every picture shows a corpse
		step("cos3d alive", 30, () -> {
			if (mc.player != null && !mc.player.isAlive()) {
				PackMixerClient.LOGGER.info("autotest: COS3D player was dead, respawning");
				mc.player.respawn();
			}
			mc.gui.setScreen(null);
		});
		command("gamemode creative");
		command("time set 6000");
		command("weather clear");
		command("tp @p ~ 150 ~ 180 10");
		command("fill ~-9 ~-1 ~-9 ~9 ~-1 ~9 smooth_quartz");
		step("cos3d setup", 20, () -> {
			Cosmetics.Slot.EFFECT.set("");
			Cosmetics.Slot.BACK.set("");
			Cosmetics.Slot.CAPE.set("");
			Cosmetics.Slot.FACE.set("");
		});
		for (String id : Cosmetics.Slot.HEAD.items) {
			if (!CosModels.has(id)) continue;
			step("c3 " + id, 6, () -> {
				Cosmetics.Slot.HEAD.set(id);
				mc.gui.setScreen(new TestViewScreen(true, 0, 40, 90, 180));
			});
			shot("c3_" + id);
		}
		step("c3 head off", 2, () -> Cosmetics.Slot.HEAD.set(""));
		for (String id : Cosmetics.Slot.FACE.items) {
			if (!CosModels.has(id)) continue;
			step("c3 " + id, 6, () -> {
				Cosmetics.Slot.FACE.set(id);
				mc.gui.setScreen(new TestViewScreen(true, 0, 35, 90, 145));
			});
			shot("c3_" + id);
		}
		step("c3 face off", 2, () -> Cosmetics.Slot.FACE.set(""));
		for (String id : Cosmetics.Slot.BACK.items) {
			if (!CosModels.has(id)) continue;
			step("c3 " + id, 6, () -> {
				Cosmetics.Slot.BACK.set(id);
				mc.gui.setScreen(new TestViewScreen(0, 100, 150, 180));
			});
			shot("c3_" + id);
		}
		step("c3 back off", 2, () -> Cosmetics.Slot.BACK.set(""));
		for (String cape : Cosmetics.Slot.CAPE.items) {
			step("c3 " + cape, 12, () -> {
				Cosmetics.Slot.CAPE.set(cape);
				mc.gui.setScreen(new TestViewScreen(180, 150, 120, 30));
			});
			shot("c3_" + cape);
		}
		step("doom set", 12, () -> { // helmet + cape that go with the Doom pack
			Cosmetics.Slot.HEAD.set("doom_hood");
			Cosmetics.Slot.MANTLE.set("doom_mantle");
			Cosmetics.Slot.CAPE.set("");
			mc.gui.setScreen(new TestViewScreen(0, 35, 150, 200));
		});
		shot("doom_set");
		step("doom set off", 2, () -> { Cosmetics.Slot.HEAD.set(""); Cosmetics.Slot.MANTLE.set(""); });
		step("c3 cape off", 2, () -> Cosmetics.Slot.CAPE.set(""));
		// in the world: standing, crouching and running with wings + crown
		step("c3 world", 20, () -> {
			mc.gui.setScreen(null);
			Cosmetics.Slot.HEAD.set("crown");
			Cosmetics.Slot.BACK.set(Cosmetics.Slot.BACK.items.stream().filter(i -> i.endsWith("wings") && CosModels.has(i)).findFirst().orElse("angel_wings"));
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		shot("c3w_stand_back");
		step("c3 front", 8, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		shot("c3w_stand_front");
		step("c3 crouch", 10, () -> mc.options.keyShift.setDown(true));
		shot("c3w_crouch");
		step("c3 crouch off", 6, () -> {
			mc.options.keyShift.setDown(false);
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		step("c3 run", 8, () -> {
			mc.options.keyUp.setDown(true);
			mc.options.keySprint.setDown(true);
		});
		shot("c3w_run_back");
		step("c3 run front", 2, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		shot("c3w_run_front");
		step("c3 stop", 6, () -> {
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
		});
		// Doom mask + mantle in the world: does the mantle hang right, swing back when running, stay out of the legs?
		step("doom world", 20, () -> {
			mc.gui.setScreen(null);
			Cosmetics.Slot.HEAD.set("");
			Cosmetics.Slot.HEAD.set("doom_hood");
			Cosmetics.Slot.MANTLE.set("doom_mantle");
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		shot("doomw_stand_back");
		step("doom front", 8, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		shot("doomw_stand_front");
		step("doom crouch", 10, () -> mc.options.keyShift.setDown(true));
		shot("doomw_crouch");
		step("doom crouch off", 6, () -> {
			mc.options.keyShift.setDown(false);
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		step("doom run", 8, () -> {
			mc.options.keyUp.setDown(true);
			mc.options.keySprint.setDown(true);
		});
		shot("doomw_run_back");
		step("doom run front", 2, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		shot("doomw_run_front");
		step("doom stop", 6, () -> {
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
		});
		step("doom off", 2, () -> {
			Cosmetics.Slot.HEAD.set("");
			Cosmetics.Slot.MANTLE.set("");
		});
		mantleTest(mc);
	}

	/** The Doom pack's own sky: storm by day, the vortex above, the eclipsed moon at night. */
	/** The hit effects (also the mace one) in a strong colour each, in front of the player: are the colours strong? */
	private static void hitColorsTest(Minecraft mc) {
		command("tp @p 50.5 200 5.5 0 10");
		step("hit colors look", 10, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(20);
		});
		int[] colors = {0xB48CFF, 0xFF3030, 0x30C8FF, 0xFFC020};
		int i = 0;
		for (String type : HitEffects.TYPES) {
			int c = colors[i++ % colors.length];
			step("hit color " + type, 1, () -> {
				PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();
				fx.type = type;
				fx.color = c;
				HitEffects.play(fx, mc.player.position().add(0, 0, 5), 1.0);
			});
			step("hit color wait " + type, 7, () -> { });
			shot("hitc_" + type.toLowerCase());
			step("hit color settle " + type, 30, () -> { });
		}
	}

	private static void doomSkyTest(Minecraft mc) {
		Map<String, String> before = new LinkedHashMap<>();
		step("doom sky pack", 2, () -> {
			before.putAll(PackMixerConfig.loadSelection());
			Map<String, String> sel = new LinkedHashMap<>();
			for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, "Testo Doom");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		when("doom sky reload", () -> mc.gui.overlay() == null, () -> { });
		command("gamemode creative");
		command("weather clear");
		command("tp @p ~ 220 ~");
		command("time set 6000");
		step("doom sky day", 30, () -> {
			mc.gui.setScreen(null);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(-12);
		});
		step("storm capture", 35, () -> {
            startVideo(mc,"Doom-Storm");
        });
        shot("doomsky_day");
        step("doom same view", 9, () -> { });
        shot("doomsky_day_motion");
		step("doom sky up", 10, () -> mc.player.setXRot(-88));
		shot("doomsky_up");
        step("vortex motion", 65, () -> {});
        shot("doomsky_up_motion");
		command("time set 18000");
		for (int yaw : new int[]{0, 90, 180, 270}) {
			step("doom sky night " + yaw, 24, () -> {
				mc.player.setYRot(yaw);
				mc.player.setXRot(-22);
			});
			shot("doomsky_night_" + yaw);
            // Stay on the eclipse and stars through a complete lightning pulse cycle.
            if (yaw == 0) {
                for (int k = 1; k <= 6; k++) {
                    step("night fixed camera " + k, 20, () -> {});
                    shot("doomsky_night_hold_" + k);
                }
            }
		}
		step("doom sky night up", 10, () -> mc.player.setXRot(-88));
		shot("doomsky_night_up");
        step("night rotation", 50, () -> {});
        shot("doomsky_night_motion");
        step("end storm capture", 3, () -> {stopVideo();});
		command("time set 6000");
		step("doom sky back", 2, () -> {
			PackMixerConfig.saveSelection(before);
			PackBuilder.rebuildAndApply();
		});
		when("doom sky back reload", () -> mc.gui.overlay() == null, () -> { });
	}

	/**
	 * Every mantle close up, then in the world: standing, sprinting, sneaking, jumping, swimming and gliding with an
	 * elytra (the cloth must stay behind the legs and on the back, nothing may go through the body).
	 */
	private static void mantleTest(Minecraft mc) {
		command("gamemode creative");
		// go there first: fill only works where the chunks are loaded
		command("tp @p 50.5 220 5.5");
		step("mantle arena load", 60, () -> { });
		command("fill 39 196 -2 61 215 56 air");
		command("fill 39 199 -2 61 199 56 smooth_quartz");
		command("fill 39 200 31 61 204 53 glass");
		command("fill 40 201 32 60 204 52 water");
		step("mantle clean", 4, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
		});
		for (String id : Cosmetics.Slot.MANTLE.items) {
			if (!CosModels.has(id)) continue;
			step("mantle " + id, 12, () -> {
				Cosmetics.Slot.MANTLE.set(id);
				mc.gui.setScreen(new TestViewScreen(30, 120, 180, 250));
			});
			shot("mt_" + id);
			command("tp @p 50.5 200 5.5 0 10");
			step("mantle stand " + id, 14, () -> {
				mc.gui.setScreen(null);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			shot("mtw_" + id + "_stand");
			step("mantle hold stand " + id, 14, () -> { });
			step("mantle run " + id, 10, () -> {
				mc.options.keyUp.setDown(true);
				mc.options.keySprint.setDown(true);
			});
			shot("mtw_" + id + "_run");
			step("mantle hold run " + id, 14, () -> { });
			step("mantle stop " + id, 6, () -> {
				mc.options.keyUp.setDown(false);
				mc.options.keySprint.setDown(false);
			});
			step("mantle sneak " + id, 10, () -> mc.options.keyShift.setDown(true));
			shot("mtw_" + id + "_sneak");
			step("mantle hold sneak " + id, 14, () -> { });
			step("mantle sneak off " + id, 4, () -> mc.options.keyShift.setDown(false));
			step("mantle jump " + id, 2, () -> mc.options.keyJump.setDown(true));
			step("mantle jump up " + id, 4, () -> mc.options.keyJump.setDown(false));
			shot("mtw_" + id + "_jump");
			step("mantle hold jump " + id, 14, () -> { });
			command("tp @p 50.5 202 36.5 0 10");
			step("mantle in water " + id, 12, () -> { });
			step("mantle swim " + id, 20, () -> {
				mc.options.keyUp.setDown(true);
				mc.options.keySprint.setDown(true);
			});
			shot("mtw_" + id + "_swim");
			step("mantle hold swim " + id, 14, () -> { });
			step("mantle swim stop " + id, 4, () -> {
				mc.options.keyUp.setDown(false);
				mc.options.keySprint.setDown(false);
			});
			command("item replace entity @p armor.chest with elytra");
			command("tp @p 50.5 245 5.5 0 10");
			step("mantle fall " + id, 6, () -> { });
			step("mantle glide " + id, 2, () -> mc.options.keyJump.setDown(true));
			step("mantle glide on " + id, 14, () -> mc.options.keyJump.setDown(false));
			shot("mtw_" + id + "_glide");
			step("mantle hold glide " + id, 14, () -> { });
			step("mantle log " + id, 1, () -> PackMixerClient.LOGGER.info("autotest: MANTLE {} gliding={}", id, mc.player != null && mc.player.isFallFlying()));
			command("item replace entity @p armor.chest with air");
			command("tp @p 50.5 200 5.5 0 10");
			step("mantle land " + id, 6, () -> { });
		}
		step("mantle off", 2, () -> Cosmetics.Slot.MANTLE.set(""));
		animeFxTest(mc);
		legTest(mc);
		petTest(mc);
	}

	/** Groups: two more phones in the same game, a group chat, its info, a group FaceTime (screen and HUD). */
	private static void groupRegression(Minecraft mc) {
		var phone = de.testo.packmixer.phone.mc.PhoneClient.get();
		var crowd = new de.testo.packmixer.phone.TestCrowd[1];
		var group = new de.testo.packmixer.phone.FaceTimeService.Group[1];
		step("group phones", 10, () -> {
			try { crowd[0] = new de.testo.packmixer.phone.TestCrowd(phone.service(), mc::execute, "Lukas_PvP", "Mia2011"); }
			catch (java.io.IOException e) { throw new IllegalStateException(e); }
		});
		when("group directory", () -> crowd[0].ready(), () -> crowd[0].befriend());
		when("group contacts", () -> crowd[0].ids().stream().allMatch(phone.service()::isContact), () ->
				phone.service().createGroup("PvP Clan", crowd[0].ids(), r -> {
					if (r instanceof de.testo.packmixer.phone.FaceTimeService.Group g) group[0] = g;
					else throw new AssertionError("group " + r);
				}));
		when("group reached", () -> group[0] != null && crowd[0].phones.stream().allMatch(p -> p.group(group[0].id) != null),
				() -> phone.service().sendMessage(group[0].id, "Heute 20 Uhr Clan-Training?"));
		step("group answer 1", 12, () -> crowd[0].phones.get(0).sendMessage(group[0].id, "Bin dabei, bring Totems mit"));
		step("group answer 2", 12, () -> crowd[0].phones.get(1).sendMessage(group[0].id, "Ich auch!"));
		step("group photos", 12, () -> {
			int w = 640, h = 360;
			int[] a = new int[w * h], b = new int[w * h];
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) {
					a[y * w + x] = 0xFF000000 | (x * 255 / w) << 16 | (y * 255 / h) << 8 | 180; // a colourful test picture
					b[y * w + x] = ((x / 40 + y / 40) % 2 == 0) ? 0xFF8B6CFF : 0xFF1C1430; // a violet chessboard
				}
			crowd[0].phones.get(1).sendPhoto(group[0].id, de.testo.packmixer.phone.ui.Photo.encode(a, w, h, w, h, .92f), "Meine Base");
			phone.service().sendPhoto(group[0].id, de.testo.packmixer.phone.ui.Photo.encode(b, w, h, w, h, .92f), "");
		});
		when("group photos arrived", () -> {
			var host = phone.service();
			boolean in = host.messages(group[0].id).stream().anyMatch(m -> m.from != host.me().id && m.hasPhoto() && host.messageThumb(m) != null);
			boolean out = crowd[0].phones.stream().allMatch(p -> p.messages(group[0].id).stream()
					.anyMatch(m -> m.from == host.me().id && m.hasPhoto() && p.messageThumb(m) != null));
			return in && out;
		}, () -> PackMixerClient.LOGGER.info("autotest: GROUP PHOTO PASS shown on all phones"));
		when("group answers", () -> phone.service().messages(group[0].id).stream().filter(m -> m.from != 0).count() >= 3, () -> {
			phone.open();
			phone.ui().home();
			phone.ui().open(de.testo.packmixer.phone.ui.Apps.messages(phone.ui()));
		});
		step("group list", 14, () -> PackMixerClient.LOGGER.info("autotest: GROUP CHAT PASS {} messages, members {}",
				phone.service().messages(group[0].id).size(), group[0].members.size()));
		shot("g1_nachrichten");
		step("group chat", 14, () -> phone.ui().open(de.testo.packmixer.phone.ui.Apps.chat(phone.ui(), group[0].id)));
		shot("g2_gruppenchat");
		step("group info", 14, () -> phone.ui().open(de.testo.packmixer.phone.ui.Apps.groupInfo(phone.ui(), group[0].id)));
		shot("g3_gruppeninfo");
		step("group new", 14, () -> { phone.ui().home(); phone.ui().open(de.testo.packmixer.phone.ui.Apps.newGroup(phone.ui())); });
		shot("g4_neue_gruppe");
		step("group call", 10, () -> {
			phone.ui().home();
			crowd[0].online();
			phone.service().startGroupCall(group[0].id, e -> PackMixerClient.LOGGER.error("autotest: GROUP CALL FAIL {}", e));
		});
		when("group call joined", () -> phone.service().callPeople().size() == 2, () -> { });
		when("group call pictures", () -> phone.service().remoteFrames().size() == 2
				&& phone.service().remoteFrames().stream().allMatch(e -> e.getValue() != null), () -> { });
		step("group call screen", 40, phone::open);
		shot("g5_gruppen_facetime");
		step("group call log", 2, () -> {
			PackMixerClient.LOGGER.info("autotest: GROUP CALL PASS {} people, title {}, tiles {}",
					phone.service().callPeople().size() + 1, phone.service().callTitle(), phone.service().remoteFrames().size());
			String slots = de.testo.packmixer.phone.mc.McGfx.videoSlots();
			long people = java.util.Arrays.stream(slots.split(",")).filter(x -> x.startsWith("live-r-")).count();
			PackMixerClient.LOGGER.info("autotest: GROUP TILES {} {} (want 2 own pictures)", people == 2 ? "PASS" : "FAIL", slots);
		});
		step("group call hud", 40, () -> { mc.gui.setScreen(null); phone.putAway(); });
		shot("g6_gruppen_hud");
		step("group end", 25, () -> { phone.service().endCall(); crowd[0].stop(); });
	}

	/** /invsee: a chest window like the one HugoSMP opens (totems, crystals, apples, barriers as filler), right after
	 * the command -> the list on the left; a normal chest later -> no list; the settings page. */
	/** The phone: take it out, its apps, in the hand while playing, put away. */
	private static void phoneRegression(Minecraft mc) {
		var phone = de.testo.packmixer.phone.mc.PhoneClient.get();
		step("language", 10, () -> {
			mc.options.guiScale().set(3);
			mc.resizeGui();
			mc.getLanguageManager().setSelected("de_de");
			mc.options.languageCode = "de_de";
			mc.reloadResourcePacks();
		});
		when("ready", () -> mc.gui.overlay() == null, () -> { });
		step("world", 30, () -> CreateWorldScreen.openFresh(mc, () -> { }));
		when("create", () -> mc.gui.screen() instanceof CreateWorldScreen, () -> {
			try {
				var method = CreateWorldScreen.class.getDeclaredMethod("onCreate");
				method.setAccessible(true);
				method.invoke(mc.gui.screen());
			} catch (Exception e) { throw new IllegalStateException(e); }
		});
		when("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null, () -> mc.options.renderDistance().set(4));
		step("settle", 55, () -> { });
		command("time set noon");
		command("weather clear");
		command("gamerule send_command_feedback false");
		command("item replace entity @p weapon.offhand with totem_of_undying");
		command("item replace entity @p weapon.mainhand with diamond_sword");
		command("give @p end_crystal 32");
		command("give @p enchanted_golden_apple 4");
		command("fill ~-5 ~ ~-5 ~5 ~4 ~5 air replace short_grass");
		command("fill ~-5 ~ ~-5 ~5 ~4 ~5 air replace tall_grass");
		command("item replace entity @p armor.chest with diamond_chestplate");
		inventoryRegression(mc);
		step("home", 25, () -> {
			mc.player.setXRot(0);
			clearToasts(mc);
			phone.open();
		});
		shot("01_handy");
        step("check phone inbox",36,()->{
            if(!(phone.service().snap.link instanceof de.testo.packmixer.phone.snap.SnapDirect)) throw new AssertionError("Phone inbox unavailable");
            phone.service().snapContact(java.util.UUID.randomUUID(),"Mira");
            phone.service().snapContact(java.util.UUID.randomUUID(),"Noah");
            phone.ui().openSnap().go(de.testo.packmixer.phone.ui.SnapApp.Page.FRIENDS);
        });
        shot("snap_phone_contacts");
        step("close phone inbox",4,()->phone.ui().home());
		snapRegression(mc);
		step("monitor", 52, () -> {phone.service().testMonitor(true);phone.service().hd=true;});
		shot("02_frontkamera");
		step("monitor controls", 22, phone::open);
		shot("03_videomenue");
		step("switch", 28, () -> { mc.gui.setScreen(null); phone.putAway(); phone.service().changeCamera(true, false); });
		shot("04_spielansicht");
        var priorCallFrame=new de.testo.packmixer.phone.ui.Photo[1];
        step("check gameplay preview",18,()->{
            var svc=phone.service();
            var remote=svc.remoteFrame();
            if(mc.gui.screen()!=null||remote==null||svc.localFrame()==null||remote.width<=remote.height)
                throw new AssertionError("Missing landscape gameplay");
            priorCallFrame[0]=remote;
            mc.player.setYRot(mc.player.getYRot()+65);
        });
        step("check fresh gameplay",4,()->{
            var frame=phone.service().remoteFrame();
            if(frame==null||priorCallFrame[0]==frame||java.util.Arrays.equals(frame.argb,priorCallFrame[0].argb))
                throw new AssertionError("Frozen gameplay");
            PackMixerClient.LOGGER.info("autotest: CALL HUD PASS {}x{}",frame.width,frame.height);
        });
        shot("04_live_gameplay");
        step("call runs", 100, () -> mc.player.setYRot(mc.player.getYRot() + 40));
        step("call video log", 2, () -> {
            var svc = phone.service();
            PackMixerClient.LOGGER.info("autotest: CALL VIDEO {} received={} fps path={} game fps={}", svc.live.label(), svc.remoteFps(),
                    de.testo.packmixer.phone.mc.PhoneClient.videoPath(), mc.getFps());
        });
        shot("04e_live_gameplay_later");
		step("close monitor", 15, () -> { phone.service().testMonitor(false); phone.service().hd=false; phone.putAway(); });
		step("camera app", 18, () -> {
			phone.open();
			phone.ui().home();
			phone.ui().open(de.testo.packmixer.phone.ui.Apps.camera(phone.ui(), 0));
		});
		shot("04a_kamera");
		step("start viewfinder", 6, () -> phone.ui().click(84, 146, 170, 340));
		step("aim camera", 9, () -> { mc.player.setYRot(60); mc.player.setXRot(-12); });
		shot("04b_sucher");
		step("shutter", 25, () -> de.testo.packmixer.phone.mc.PhoneClient.cameraInput(0));
		shot("04c_foto");
		step("gallery", 15, () -> {
			phone.ui().home();
			phone.ui().open(de.testo.packmixer.phone.ui.Apps.gallery(phone.ui()));
		});
		shot("04d_galerie");
		step("photo log", 2, () -> {
			var svc = phone.service();
			var items = svc.gallery();
			var p = items.isEmpty() ? null : svc.galleryPhoto(items.get(0));
			PackMixerClient.LOGGER.info("autotest: PHOTO {} window {}x{}", p == null ? "missing" : p.width + "x" + p.height,
					mc.getWindow().getWidth(), mc.getWindow().getHeight());
		});
		groupRegression(mc);
		step("close phone", 12, () -> { phone.putAway(); mc.gui.setScreen(null); });
		step("inventory", 12, () -> {
			InvSee.onCommand("invsee Example");
			PackMixerConfig.settings().invseeOwn = true;
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		shot("05_inventar");
		command("give @p end_crystal 16");
		step("moved", 15, () -> { PackMixerConfig.settings().invseeX = .96; PackMixerConfig.settings().invseeY = .18; });
		shot("06_verschoben");
		step("off", 8, () -> PackMixerConfig.settings().invseeOwn = false);
		shot("07_aus");
		step("close inventory", 5, () -> mc.gui.setScreen(null));
		command("gamemode creative");
		command("tp @p ~ 180 ~ 0 0");
		step("wait", 20, () -> { });
		command("fill ~-10 177 ~-10 ~10 177 ~25 smooth_quartz");
		command("tp @p ~ 178 ~ 0 7");
		// a pack with only diamond armor (bright orange): netherite armor must wear it too, on the body and as icons
		step("armor pack", 5, () -> {
			try {
				java.nio.file.Path root = PackMixerConfig.packsDir().resolve("Testo Test Diamantruestung");
				java.nio.file.Path tex = root.resolve("assets/minecraft/textures");
				java.nio.file.Files.createDirectories(tex.resolve("item"));
				java.nio.file.Files.createDirectories(tex.resolve("entity/equipment/humanoid"));
				java.nio.file.Files.createDirectories(tex.resolve("entity/equipment/humanoid_leggings"));
				java.nio.file.Files.writeString(root.resolve("pack.mcmeta"),
						"{\"pack\":{\"pack_format\":46,\"supported_formats\":[1,999],\"min_format\":1,\"max_format\":999,\"description\":\"armor test\"}}");
				for (String piece : new String[]{"helmet", "chestplate", "leggings", "boots"})
					testPicture(tex.resolve("item/diamond_" + piece + ".png"), 16, 16);
				testPicture(tex.resolve("entity/equipment/humanoid/diamond.png"), 64, 32);
				testPicture(tex.resolve("entity/equipment/humanoid_leggings/diamond.png"), 64, 32);
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("autotest: ARMOR could not write the test pack", e);
			}
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.put("armor", "Testo Test Diamantruestung");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		step("armor wait", 40, () -> { });
		when("armor reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("item replace entity @p armor.head with netherite_helmet");
		command("item replace entity @p armor.chest with netherite_chestplate");
		command("item replace entity @p armor.legs with netherite_leggings");
		command("item replace entity @p armor.feet with netherite_boots");
		step("armor f5", 25, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		step("armor log", 2, () -> {
			java.nio.file.Path out = mc.gameDirectory.toPath().resolve("resourcepacks/Testo Styles Output/assets/minecraft/textures");
			int n = 0;
			for (String f : new String[]{"item/netherite_helmet.png", "item/netherite_chestplate.png", "item/netherite_leggings.png",
					"item/netherite_boots.png", "entity/equipment/humanoid/netherite.png", "entity/equipment/humanoid_leggings/netherite.png"})
				if (java.nio.file.Files.exists(out.resolve(f))) n++;
			PackMixerClient.LOGGER.info("autotest: ARMOR netherite from diamond pack files={} (want 6)", n);
		});
		shot("armor_netherite_f5");
		step("armor inventory", 15, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
		shot("armor_netherite_inventar");
		step("armor back", 5, () -> {
			mc.gui.setScreen(null);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			Map<String, String> sel = new LinkedHashMap<>(PackMixerConfig.loadSelection());
			sel.remove("armor");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		step("armor back wait", 30, () -> { });
		when("armor back reloaded", () -> mc.gui.overlay() == null, () -> { });
		command("item replace entity @p armor.head with air");
		command("item replace entity @p armor.legs with air");
		command("item replace entity @p armor.feet with air");
		command("item replace entity @p armor.chest with diamond_chestplate");
		step("cloak", 36, () -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			Cosmetics.Slot.FACE.set("face_eyes_blue");
			Cosmetics.Slot.MANTLE.set("doom_mantle");
			Cosmetics.Slot.PET.set("pet_fox");
		});
		shot("08_mantel");
		step("walking", 19, () -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			mc.player.setXRot(23);
			mc.options.keyUp.setDown(true);
		});
		shot("09_pet");
		step("stop", 12, () -> {
			mc.options.keyUp.setDown(false);
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			mc.player.setXRot(5);
			Cosmetics.Slot.EFFECT.set("fx_dragon_aura");
		});
		shot("10_drache");
		step("turn", 22, () -> { });
		shot("11_drache");
		step("face", 18, () -> {
			Cosmetics.Slot.EFFECT.set("");
			mc.gui.setScreen(new TestViewScreen(20, 70, 145, 220));
		});
		shot("12_augen");
		step("visor", 9, () -> {
			Cosmetics.Slot.MANTLE.set("");
			Cosmetics.Slot.FACE.set("face_cybervisor");
			mc.gui.setScreen(new TestViewScreen(true, 0, 35, 285));
		});
		shot("13_visier");
		step("eyes", 9, () -> Cosmetics.Slot.FACE.set("face_eyes_blue"));
		shot("14_augen_detail");
		step("close", 5, () -> mc.gui.setScreen(null));
		doomSkyTest(mc);
		step("quit", 12, mc::stop);
	}

	/** The 30 colour packs in the game: completeness, saved choices of older versions, a picture of everything (commit message with [packs]). */
	private static void packTest(Minecraft mc) {
		step("packs check", 5, () -> {
			for (String p : PackCheck.run()) PackMixerClient.LOGGER.error("autotest: PACKS problem {}", p);
			try { // an imported pack that has the name of an old built-in one must stay exactly as it is
				java.nio.file.Path own = PackMixerConfig.packsDir().resolve("Lava");
				java.nio.file.Files.createDirectories(own);
				java.nio.file.Files.writeString(own.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"mine\",\"min_format\":75,\"max_format\":75}}");
				PackMixerClient.LOGGER.info("autotest: PACKS names {} {} {} {} (want Testo Amethyst, Testo Golden Party, Lava, Testo V1 Purple)", PackMixerConfig.newName("Neon Lila"),
						PackMixerConfig.newName("Duo Schwarz Gold"), PackMixerConfig.newName("Lava"), PackMixerConfig.newName("Testohd23 V1 Purple"));
				// a complete update from an older version
				java.nio.file.Path old = PackMixerConfig.packsDir().resolve("Neon Lila");
				java.nio.file.Files.createDirectories(old);
				java.nio.file.Files.writeString(old.resolve("pack.mcmeta"), "{\"pack\":{\"description\":{\"translate\":\"packmixer.pack.desc.neon\"}}}");
				Map<String, String> sel = new LinkedHashMap<>();
				sel.put("swords", "Neon Lila");
				sel.put("totem", "Lava");
				sel.put("sky", "Testo V3 Tide");
				PackMixerConfig.saveSelection(sel);
				PackMixerConfig.settings().favorites.add("Verlauf Eis");
				PackMixerConfig.settings().builtinPacksVersion = 25;
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
			BuiltinPacks.generateIfNeeded(w -> { });
		});
		step("packs migrated", 40, () -> { });
		when("packs migrated done", () -> !BuiltinPacks.generating, () -> {
			PackMixerClient.LOGGER.info("autotest: PACKS migrated {} favs={} own Lava={} old Neon Lila={} (want Testo Amethyst / Lava / Testo V3 Tide, Testo Frostbite, true, false)", PackMixerConfig.loadSelection(),
					PackMixerConfig.settings().favorites, java.nio.file.Files.isDirectory(PackMixerConfig.packsDir().resolve("Lava")), java.nio.file.Files.isDirectory(PackMixerConfig.packsDir().resolve("Neon Lila")));
			PackMixerConfig.settings().favorites.clear();
		});
		step("packs language", 10, () -> {
			mc.options.guiScale().set(3);
			mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
			mc.resizeGui();
			mc.getLanguageManager().setSelected("de_de");
			mc.options.languageCode = "de_de";
			mc.reloadResourcePacks();
		});
		when("packs ready", () -> mc.gui.overlay() == null, () -> { });
		step("packs world", 30, () -> CreateWorldScreen.openFresh(mc, () -> { }));
		when("packs create", () -> mc.gui.screen() instanceof CreateWorldScreen, () -> {
			try {
				var method = CreateWorldScreen.class.getDeclaredMethod("onCreate");
				method.setAccessible(true);
				method.invoke(mc.gui.screen());
			} catch (Exception e) { throw new IllegalStateException(e); }
		});
		when("packs in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null, () -> mc.options.renderDistance().set(6));
		step("packs settle", 60, () -> { });
		for (String c : new String[]{"gamemode creative", "gamerule advance_time false", "gamerule advance_weather false", "gamerule spawn_mobs false", "time set 6000", "weather clear",
				"tp @p 0.5 220 0.5 0 0"}) command(c);
		step("packs load", 60, () -> { });
		for (String c : new String[]{"fill -12 199 -6 12 199 18 smooth_quartz", "tp @p 0.5 200 0.5 0 8", "clear @p",
				"setblock -4 200 6 obsidian", "setblock -3 200 6 grass_block", "setblock -2 200 6 respawn_anchor[charges=4]", "setblock -1 200 6 glowstone", "setblock 0 200 6 respawn_anchor[charges=1]",
				"setblock 1 200 6 cobweb", "setblock 2 200 6 chest[facing=north]", "setblock 3 200 6 ender_chest[facing=north]", "setblock 4 200 6 dirt", "setblock -4 201 6 glowstone",
				"summon end_crystal -2.5 201 6.5 {ShowBottom:0b}", "summon end_crystal 1.5 201 7.5 {ShowBottom:1b}",
				"summon armor_stand -3.2 200 4.2 {ShowArms:1b,NoBasePlate:1b,Rotation:[180f,0f],equipment:{head:{id:diamond_helmet},chest:{id:diamond_chestplate},legs:{id:diamond_leggings},feet:{id:diamond_boots},mainhand:{id:trident},offhand:{id:shield}}}",
				"summon armor_stand 3.8 200 4.2 {ShowArms:1b,NoBasePlate:1b,Rotation:[180f,0f],equipment:{head:{id:netherite_helmet},chest:{id:netherite_chestplate},legs:{id:netherite_leggings},feet:{id:netherite_boots},mainhand:{id:netherite_axe},offhand:{id:shield}}}",
				"summon armor_stand 2.3 200 4.4 {NoBasePlate:1b,Rotation:[0f,0f],equipment:{chest:{id:elytra},legs:{id:iron_leggings}}}",
				"item replace entity @p hotbar.0 with diamond_sword", "item replace entity @p hotbar.1 with netherite_axe", "item replace entity @p hotbar.2 with ender_pearl", "item replace entity @p hotbar.3 with golden_apple",
				"item replace entity @p hotbar.4 with enchanted_golden_apple", "item replace entity @p hotbar.5 with end_crystal", "item replace entity @p hotbar.6 with experience_bottle", "item replace entity @p hotbar.7 with mace",
				"item replace entity @p hotbar.8 with bow", "item replace entity @p weapon.offhand with totem_of_undying"}) command(c);
		String[] inv = {"netherite_sword", "iron_sword", "golden_sword", "stone_sword", "wooden_sword", "copper_sword", "diamond_axe", "diamond_pickaxe", "diamond_shovel",
				"diamond_spear", "netherite_spear", "trident", "crossbow", "wind_charge", "snowball", "cobweb", "obsidian", "respawn_anchor",
				"splash_potion[potion_contents={potion:strength}]", "potion[potion_contents={potion:swiftness}]", "lingering_potion", "shield", "elytra", "glowstone", "netherite_chestplate", "chest", "netherite_pickaxe"};
		for (int k = 0; k < inv.length; k++) command("item replace entity @p inventory." + k + " with " + inv[k]);
		command("item replace entity @p armor.chest with diamond_chestplate");
		command("item replace entity @p armor.head with diamond_helmet");
		command("item replace entity @p armor.legs with diamond_leggings");
		command("item replace entity @p armor.feet with diamond_boots");
		boolean previews = "previews".equals(System.getProperty("testohd.look")); // two preview pictures of every V and style pack
		boolean vOnly = previews || "vpacks".equals(System.getProperty("testohd.look")); // only the V packs, without the skies
		java.util.List<String> names = new java.util.ArrayList<>(vOnly ? java.util.List.of() : ColorPacks.ALL.keySet());
		names.addAll(ColorPacks.CLEAN.keySet());
		names.addAll(ColorPacks.STYLED.keySet());
		if (previews) {
			previewTest(mc, names);
			return;
		}
		for (String name : names) {
			String tag = name.toLowerCase().replace("testo ", "").replace("ä", "ae").replace("ü", "ue").replace(' ', '_');
			step("packs use " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, name);
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("packs reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			step("packs look " + tag, 20, () -> {
				LiveSky.testSeconds = 17.2;
				mc.gui.hud.getChat().clearMessages(true);
				mc.gui.setScreen(null);
				mc.player.getInventory().setSelectedSlot(0);
			});
			shot("p_" + tag + "_welt");
			command("gamemode survival");
			step("packs inventory " + tag, 8, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
			shot("p_" + tag + "_inventar");
			step("packs close " + tag, 2, () -> mc.gui.setScreen(null));
			command("gamemode creative");
		}
		if (vOnly) { // maces and spears still move: a few pictures of them in the hand
			for (String[] w : new String[][]{{"Testo V1 Purple", "mace"}, {"Testo V3 Ember", "mace"}, {"Testo V4 Meer", "netherite_spear"}}) {
				String tag = w[0].toLowerCase().replace("testo ", "").replace(' ', '_') + "_" + w[1];
				step("weapon pack " + tag, 2, () -> {
					Map<String, String> sel = new LinkedHashMap<>();
					for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, w[0]);
					PackMixerConfig.saveSelection(sel);
					PackBuilder.rebuildAndApply();
				});
				when("weapon reload " + tag, () -> mc.gui.overlay() == null, () -> { });
				command("item replace entity @p weapon.mainhand with " + w[1]);
				step("weapon hold " + tag, 30, () -> mc.gui.setScreen(null));
				for (int i = 1; i <= 4; i++) {
					step("weapon frame " + tag + " " + i, 5, () -> { });
					shot("p_waffe_" + tag + "_" + i);
				}
			}
			step("packs end", 1, () -> PackMixerClient.LOGGER.info("autotest: PACKS finished"));
			step("packs quit", 20, mc::stop);
			return;
		}
		// ---- every sky of every pack: none may look like another one, all shaders must work
		for (String c : new String[]{"kill @e[type=!player]", "fill -12 200 -6 12 206 18 air", "item replace entity @p armor.head with air", "tp @p 0.5 200 0.5 0 -26"}) command(c);
		step("skies start", 5, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
			java.util.Set<String> seen = new java.util.HashSet<>();
			for (LiveSky.Spec k : LiveSky.all()) {
				if (!LiveSky.works(k)) PackMixerClient.LOGGER.error("autotest: PACKS sky broken {}", k.name());
				if (!seen.add("n" + java.util.Arrays.toString(k.night())) || !seen.add("d" + java.util.Arrays.toString(k.day()))) PackMixerClient.LOGGER.error("autotest: PACKS sky used twice {}", k.name());
			}
			PackMixerClient.LOGGER.info("autotest: PACKS {} different skies", seen.size());
		});
		for (int part = 0; part < 2; part++) {
			boolean night = part == 0;
			command("time set " + (night ? 18000 : 6000));
			for (LiveSky.Spec k : LiveSky.all()) {
				String tag = k.name().toLowerCase().replace(' ', '_').replace('ä', 'a') + (night ? "_nacht" : "_tag");
				step("sky " + tag, 6, () -> LiveSky.select("Testo " + k.name()));
				shot("s_" + tag);
			}
		}
		for (double at : new double[]{17.2, 21.2, 25.2, 29.2}) { // the clouds have to move
			step("skies move " + at, 6, () -> {
				LiveSky.select("Testo V4 Meer");
				LiveSky.testSeconds = at;
			});
			shot("t_bewegung_" + (int) at);
		}
		step("skies fps", 160, () -> LiveSky.testSeconds = -1);
		step("skies done", 2, () -> {
			PackMixerClient.LOGGER.info("autotest: PACKS sky fps (software) {} active={}", mc.getFps(), LiveSky.active());
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
		});
		step("packs menu", 40, () -> mc.gui.setScreen(new PackMixerScreen(null)));
		shot("p__menue");
		// the potions in the menu: animated bottles were squeezed into one picture (a tall red bar over the bottle)
		step("packs potions", 80, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect("potions");
		});
		shot("p__traenke");
		step("packs explosions", 80, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect("explosion");
		});
		shot("p__explosionen");
		step("packs end", 1, () -> PackMixerClient.LOGGER.info("autotest: PACKS finished"));
		step("packs quit", 20, mc::stop);
	}

	/** Item frame with an item (enchant glint on tools and weapons) on the north side of a wall. */
	private static String frame(int x, int y, int z, String item) {
		boolean glint = item.matches(".*(sword|axe|pickaxe|shovel|mace|trident|bow|crossbow|spear)");
		return "summon item_frame " + x + " " + y + " " + z + " {Facing:2b,Fixed:1b,Invulnerable:1b,Item:{id:\"minecraft:" + item + "\",count:1"
				+ (glint ? ",components:{\"minecraft:enchantment_glint_override\":true}" : "") + "}}";
	}

	/**
	 * Two preview pictures of every pack, like for sharing a pack: 1. a wall of item frames with the pack's items, the
	 * sword in the hand and the totem in the other one; 2. end crystals on obsidian with anchors, cobwebs and fire. Real
	 * pictures from the game with the pack's live sky, the bars and the hotbar. Tools, weapons and armour glint.
	 */
	private static void previewTest(Minecraft mc, java.util.List<String> names) {
		String g = "[enchantment_glint_override=true]";
		java.util.List<String> build = new java.util.ArrayList<>(java.util.List.of("kill @e[type=!player]", "fill 80 199 80 150 199 150 grass_block",
				"fill 80 198 80 150 198 150 dirt", "fillbiome 80 180 80 150 240 150 minecraft:plains", "gamerule spawn_mobs false",
				// 1: the wall with the frames
				"fill 95 200 105 105 204 105 polished_blackstone_bricks", "fill 95 205 105 105 205 105 polished_blackstone_brick_slab",
				"setblock 96 200 104 cobweb", "setblock 104 199 104 netherrack", "setblock 104 200 104 fire", "setblock 94 200 104 respawn_anchor[charges=4]",
				"setblock 106 200 104 glowstone", "setblock 93 200 103 obsidian",
				// 2: the crystals
				"fill 127 199 132 134 199 136 obsidian", "setblock 126 200 133 respawn_anchor[charges=4]", "setblock 135 200 133 respawn_anchor[charges=3]",
				"setblock 126 200 135 glowstone", "setblock 135 200 135 glowstone", "setblock 128 200 137 cobweb", "setblock 133 200 137 cobweb",
				"setblock 127 199 132 netherrack", "setblock 127 200 132 fire", "setblock 134 199 132 netherrack", "setblock 134 200 132 fire",
				"summon end_crystal 128.5 200 134.5 {ShowBottom:0b}", "summon end_crystal 131 200 134.5 {ShowBottom:0b}", "summon end_crystal 133.5 200 134.5 {ShowBottom:0b}",
				"place feature minecraft:oak 90 200 110", "place feature minecraft:oak 110 200 111", "place feature minecraft:birch 100 200 116",
				"place feature minecraft:oak 123 200 142", "place feature minecraft:birch 138 200 143", "place feature minecraft:oak 131 200 147"));
		String[][] items = {{"netherite_sword", "diamond_sword", "mace", "trident", "netherite_pickaxe", "bow", "elytra"},
				{"totem_of_undying", "end_crystal", "ender_pearl", "golden_apple", "enchanted_golden_apple", "experience_bottle", "wind_charge"}};
		for (int r = 0; r < 2; r++) for (int i = 0; i < 7; i++) build.add(frame(97 + i, 203 - r, 104, items[r][i])); // above the hands
		for (String c : new String[]{"clear @p", "item replace entity @p hotbar.0 with netherite_sword" + g, "item replace entity @p hotbar.1 with netherite_axe" + g,
				"item replace entity @p hotbar.2 with ender_pearl 16", "item replace entity @p hotbar.3 with golden_apple 64", "item replace entity @p hotbar.4 with enchanted_golden_apple 8",
				"item replace entity @p hotbar.5 with end_crystal 64", "item replace entity @p hotbar.6 with obsidian 64", "item replace entity @p hotbar.7 with respawn_anchor 64",
				"item replace entity @p hotbar.8 with glowstone 64", "item replace entity @p weapon.offhand with totem_of_undying",
				"item replace entity @p armor.head with netherite_helmet" + g, "item replace entity @p armor.chest with netherite_chestplate" + g,
				"item replace entity @p armor.legs with netherite_leggings" + g, "item replace entity @p armor.feet with netherite_boots" + g,
				"xp set @p 30 levels", "effect clear @p", "time set 6000", "weather clear"}) build.add(c);
		command("tp @p 112.5 200 116.5 0 0"); // first go there: commands only work where the world is loaded
		step("preview go", 80, () -> { });
		for (String c : build) command(c);
		step("preview setup", 60, () -> {
			PackMixerConfig.settings().dropLockIcon = false; // no locks on the items in the pictures
			mc.options.particles().set(net.minecraft.server.level.ParticleStatus.MINIMAL); // no smoke of the fire in the pictures
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			LiveSky.testSeconds = 17.2;
		});
		for (int n = 0; n < names.size(); n++) {
			String name = names.get(n), num = String.format("%02d", n + 1);
			String tag = name.toLowerCase().replace("testo ", "").replace("ä", "ae").replace("ü", "ue").replace(' ', '_');
			step("preview pack " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, name);
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("preview reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			command("gamemode survival @p");
			command("tp @p 100.5 200 100.2 0 -10"); // close enough for the glint on the frames, a bit of sky above the wall
			step("preview frames " + tag, 80, () -> { // long enough for the item name over the hotbar to be gone
				mc.gui.hud.getChat().clearMessages(true);
				mc.gui.setScreen(null);
				mc.player.getInventory().setSelectedSlot(0);
			});
			shot("q_" + num + "_" + tag + "_1");
			step("preview slot " + tag, 1, () -> mc.player.getInventory().setSelectedSlot(5));
			command("tp @p 130.5 200 129.2 0 22");
			step("preview crystals " + tag, 80, () -> { });
			shot("q_" + num + "_" + tag + "_2");
		}
		step("preview end", 2, () -> {
			PackMixerConfig.settings().dropLockIcon = true;
			int frames = 0;
			for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.decoration.ItemFrame) frames++;
			PackMixerClient.LOGGER.info("autotest: PREVIEW finished, {} item frames", frames);
		});
		step("preview quit", 20, mc::stop);
	}

	/** The new look: every new cosmetic, the live skies and the V5 packs (commit message with [look]). */
	private static int fpsSum, fpsCount;

	private static void hub(Minecraft mc, String name, int wait, java.util.function.Consumer<HubScreen> act) {
		step("hub " + name, wait, () -> {
			if (mc.gui.screen() instanceof HubScreen h) act.accept(h);
			else PackMixerClient.LOGGER.warn("autotest: HUB {}: menu not open but {}", name, mc.gui.screen());
		});
	}

	private static final String[][] PROMO = { // head, face, back, cape, mantle, effect, pet, accent colour, sky, time, turn
			{"hd_dragonhelm", "", "crystal_wings", "", "", "fx_star_aura", "pet_fox", "9855FF", "V5 Nebula", "18000"},
			{"hd_ironcrown", "", "phoenix_wings", "", "", "fx_fire_aura", "pet_dog", "FF5A3C", "V5 Magma", "6000"},
			{"hd_hood", "", "", "", "doom_mantle", "fx_spirit", "pet_dragon", "2FD08A", "V5 Polar", "18000"},
			{"hd_sunhalo", "", "angel_wings", "", "", "fx_heavenly", "pet_rabbit", "FFB23C", "Royal", "6000"},
			{"hd_crescent", "face_kitsune", "frost_wings", "", "", "fx_ice_aura", "pet_wolf", "2EA8FF", "Frostbite", "6000"},
			{"hc_straw", "", "", "", "mantle_royal", "fx_sakura", "pet_cat", "FF5FA8", "Sakura", "6000"}};

	private static void wear(String[] p) {
		Cosmetics.Slot[] slots = {Cosmetics.Slot.HEAD, Cosmetics.Slot.FACE, Cosmetics.Slot.BACK, Cosmetics.Slot.CAPE, Cosmetics.Slot.MANTLE, Cosmetics.Slot.EFFECT, Cosmetics.Slot.PET};
		for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
		for (int i = 0; i < slots.length; i++) slots[i].set(p[i]);
		PackMixerConfig.settings().uiAccent = Integer.parseInt(p[7], 16);
	}

	/** Pictures for the trailer: the menu in several colours, and the player under the skies. */
	private static void promo(Minecraft mc) {
		for (int i = 0; i < PROMO.length; i++) {
			String[] p = PROMO[i];
			step("promo home " + i, 45, () -> {
				wear(p);
				mc.gui.setScreen(HubScreen.at(HubScreen.Page.HOME));
			});
			shot("home" + i);
		}
		step("promo purple", 5, () -> wear(PROMO[0]));
		String[] chips = {"EFFECT", "HEAD", "FACE", "PET", "BACK", "MANTLE"};
		for (String c : chips) {
			step("promo " + c, 40, () -> mc.gui.setScreen(HubScreen.cosmetics(Cosmetics.Slot.valueOf(c))));
			shot("cos_" + c.toLowerCase());
		}
		hub(mc, "promo emotes", 30, h -> h.testPress("chipEmotes"));
		shot("cos_emotes");
		step("promo outfits open", 10, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.COSMETICS)));
		hub(mc, "promo outfits", 5, h -> {
			h.testPress("chipOutfits");
			for (String[] p : PROMO) {
				wear(p);
				h.testPress("saveOutfit");
			}
			wear(PROMO[0]);
		});
		step("promo wait", 40, () -> { });
		shot("cos_outfits");
		step("promo mods", 30, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.MODS)));
		shot("mods");
		step("promo settings", 30, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.SETTINGS)));
		shot("settings");
		step("promo textures", 60, () -> {
			PackMixerScreen m = new PackMixerScreen(null);
			mc.gui.setScreen(m);
			m.testSelect(2);
		});
		shot("textures");
		command("gamerule advance_time false");
		command("gamemode creative");
		command("tp @p 0.5 230 0.5 0 0");
		step("promo world", 200, () -> {
			mc.gui.setScreen(null);
			mc.player.getAbilities().flying = true;
		});
		command("fill -14 199 -14 14 199 14 smooth_quartz");
		command("fill -14 199 -14 14 199 -14 quartz_block");
		command("tp @p 0.5 200 0.5 0 0");
		for (int i = 0; i < PROMO.length; i++) {
			String[] p = PROMO[i];
			command("time set " + p[9]);
			step("promo look " + i, 60, () -> {
				wear(p);
				de.testo.packmixer.phone.mc.HudHide.set(mc, true);
				LiveSky.Spec s = LiveSky.of("Testo " + p[8]);
				LiveSky.testSeconds = 17.2;
				LiveSky.select("Testo " + p[8]);
				float[] v = p[9].equals("6000") ? s.day() : s.night();
				float yaw = (float) -Math.toDegrees(v[6]);
				mc.player.setYRot(yaw + 14);
				mc.player.setYHeadRot(yaw + 14);
				mc.player.setYBodyRot(yaw + 14);
				mc.player.setXRot(-7);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			shot("w_back" + i);
			step("promo front " + i, 30, () -> {
				mc.player.setYRot(mc.player.getYRot() + 180);
				mc.player.setYHeadRot(mc.player.getYRot());
				mc.player.setYBodyRot(mc.player.getYRot() - 25);
				mc.player.setXRot(4);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			shot("w_front" + i);
		}
		step("promo quit", 5, mc::stop);
	}

	/** The new menu: every page at every GUI scale, and the things you can click. */
	private static net.minecraft.client.player.RemotePlayer friend;

	/** What the last ticks did with the friend: drawn or left out, effect pieces, what is loaded. */
	private static void optLog(String name, int wait, String want) {
		step("opt " + name + " settle", 40, () -> { });
		step("opt " + name + " reset", 1, () -> Cosmetics.drawn = Cosmetics.skipped = FxParticle.shown = FxParticle.thinned = 0);
		step("opt " + name + " wait", wait, () -> { });
		step("opt " + name, 1, () -> PackMixerClient.LOGGER.info("autotest: OPT {}: drawn={} skipped={} pieces={} thinned={} hidden={} models={} capes={} | {} (want {})", name, Cosmetics.drawn,
				Cosmetics.skipped, FxParticle.shown, FxParticle.thinned, friend != null && Sight.hidden(friend.getUUID()), CosModels.loaded(), Capes.loaded(), Pets.debug(), want));
		shot("opt_" + name);
	}

	private static void friendAt(double z) {
		step("opt friend at " + z, 5, () -> {
			friend.setPos(0.5, 200, z);
			friend.setOldPosAndRot();
		});
	}

	private static void put(Path root, String path, String text) throws java.io.IOException {
		Path f = root.resolve("assets/minecraft").resolve(path);
		Files.createDirectories(f.getParent());
		Files.writeString(f, text);
	}

	private static void time(String what, java.util.concurrent.Callable<Object> c) {
		long t = System.nanoTime();
		Object r;
		try {
			r = c.call();
		} catch (Exception e) {
			r = e;
		}
		PackMixerClient.LOGGER.info("autotest: SPEED {}: {} ms ({})", what, (System.nanoTime() - t) / 1_000_000, r);
	}

	private static long sum(Path dir) throws java.io.IOException {
		java.util.zip.CRC32 crc = new java.util.zip.CRC32();
		try (var walk = Files.walk(dir)) {
			for (Path p : walk.filter(Files::isRegularFile).sorted().toList()) {
				crc.update(dir.relativize(p).toString().getBytes());
				crc.update(Files.readAllBytes(p));
			}
		}
		return crc.getValue();
	}

	/** How long it takes to add a pack and to put packs into the game (the parts of this mod, not Minecraft's own reload). */
	private static void speedTest(Minecraft mc) {
		when("speed packs there", () -> !BuiltinPacks.generating, () -> { });
		step("speed", 20, () -> {
			var cats = PackMixerConfig.loadCategories();
			Path zip = mc.gameDirectory.toPath().resolve("Speed Zip.zip"), dir = PackMixerConfig.packsDir().resolve("Testo Onyx"), out = mc.getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME);
			time("make zip", () -> {
				try (var z = new java.util.zip.ZipOutputStream(Files.newOutputStream(zip)); var walk = Files.walk(dir)) {
					for (Path p : walk.filter(Files::isRegularFile).toList()) {
						z.putNextEntry(new java.util.zip.ZipEntry(dir.relativize(p).toString().replace('\\', '/')));
						z.write(Files.readAllBytes(p));
					}
				}
				return Files.size(zip);
			});
			for (Category c : cats) PackLibrary.scan().packsFor(c);
			time("import a zip", () -> PackImporter.importPacks(java.util.List.of(zip)));
			time("menu after import, all categories", () -> {
				int n = 0;
				for (Category c : cats) n += PackLibrary.scan().packsFor(c).size();
				return n;
			});
			Map<String, String> onyx = new LinkedHashMap<>(), zipped = new LinkedHashMap<>();
			for (Category c : cats) {
				onyx.put(c.id, "Testo Onyx");
				zipped.put(c.id, "Speed Zip");
			}
			PackLibrary lib = PackLibrary.scan();
			time("build folder pack", () -> PackBuilder.build(cats, onyx, lib));
			time("sum", () -> sum(out));
			time("build zip pack", () -> PackBuilder.build(cats, zipped, lib));
			time("sum", () -> sum(out));
			zipped.put("totem", "Testo Onyx");
			time("build zip pack, one thing changed", () -> PackBuilder.build(cats, zipped, lib));
			time("sum", () -> sum(out));
			time("build empty", () -> PackBuilder.build(cats, new LinkedHashMap<>(), lib));
			time("sum", () -> sum(out));
		});
	}

	/** The whole way until you can play on, with Minecraft's own loading screen and with the short one; which part of the reload takes how long. */
	private static void reloadTest(Minecraft mc) {
		org.apache.logging.log4j.core.config.Configurator.setLevel("net.minecraft.server.packs.resources.ReloadableResourceManager", org.apache.logging.log4j.Level.DEBUG);
		String glyphs = "title @p actionbar [\"Schrift ÄÖÜ 123 \",{\"object\":\"atlas\",\"atlas\":\"minecraft:items\",\"sprite\":\"minecraft:item/totem_of_undying\"},{\"object\":\"atlas\",\"atlas\":\"minecraft:blocks\",\"sprite\":\"minecraft:block/obsidian\"}]";
		step("reload hud", 2, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
		});
		command(glyphs);
		step("reload glyphs", 10, () -> { });
		shot("reload_text_before");
		for (boolean quick : new boolean[]{false, true, false, true}) {
			step("reload quick " + quick, 5, () -> {
				PackMixerClient.LOGGER.info("autotest: RELOAD quick {}", quick);
				QuickReload.enabled = quick;
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, "Testo Onyx");
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("reload quick done " + quick, () -> mc.gui.overlay() == null, () -> { });
			step("reload rest", 30, () -> { });
		}
		command(glyphs);
		step("reload glyphs", 10, () -> { });
		shot("reload_onyx");
		step("reload chat", 10, () -> mc.gui.setScreen(new HubScreen(null)));
		shot("reload_hub");
		step("reload hud", 2, () -> {
			mc.gui.setScreen(null);
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
		});
		step("reload end", 2, () -> {
			PackMixerConfig.saveSelection(new LinkedHashMap<>());
			PackBuilder.rebuildAndApply();
		});
		when("reload ended", () -> mc.gui.overlay() == null, () -> { });
		step("reload hud", 2, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
		});
		command(glyphs);
		step("reload glyphs", 10, () -> { });
		shot("reload_text_after");
		step("reload hud", 2, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
		});
	}

	/** Crystal and TNT with the switch off and on: with it on nothing of the explosion may be seen. */
	private static void explosionTest(Minecraft mc) {
		for (boolean on : new boolean[]{false, true}) {
			String tag = on ? "on" : "off";
			step("boom set " + tag, 60, () -> {
				PackMixerConfig.settings().noExplosions = on;
				NoExplosions.seen = NoExplosions.hidden = NoExplosions.cloudsSeen = NoExplosions.cloudsHidden = 0;
			});
			for (String what : new String[]{"crystal", "tnt"}) {
				command("fill -8 199 -6 8 199 58 obsidian");
				if (what.equals("crystal")) {
					command("summon end_crystal 0.5 200 8.5");
					step("boom look " + tag, 20, () -> { });
					command("damage @e[type=end_crystal,limit=1,sort=nearest] 5 minecraft:player_attack by @p");
				} else command("summon tnt 0.5 200 8.5 {fuse:2}");
				step("boom wait " + what + tag, 3, () -> { });
				shot("boom_" + what + "_" + tag);
				step("boom rest " + what + tag, 60, () -> { });
			}
			step("boom log " + tag, 1, () -> PackMixerClient.LOGGER.info("autotest: BOOM switch {}: flashes {} hidden {}, clouds {} hidden {} (want {})", tag, NoExplosions.seen, NoExplosions.hidden,
					NoExplosions.cloudsSeen, NoExplosions.cloudsHidden, on ? "all hidden" : "some, none hidden"));
			step("boom page " + tag, 4, () -> {
				mc.gui.setScreen(PackMixerSettingsScreen.page(null, "no_explosions"));
			});
			when("boom page time " + tag, () -> { float p = (System.currentTimeMillis() % 100000) / 1000f % 2.6f; return p > 1.35f && p < 1.6f; }, () -> { });
			shot("boom_page_" + tag);
			step("boom close " + tag, 2, () -> mc.gui.setScreen(null));
		}
		for (boolean on : new boolean[]{false, true}) {
			String tag = on ? "on" : "off";
			step("few set " + tag, 40, () -> {
				PackMixerConfig.settings().lowParticles = on;
				java.util.Arrays.fill(LowParticles.seen, 0);
				java.util.Arrays.fill(LowParticles.hidden, 0);
			});
			command("summon zombie 0.5 200 6.5 {NoAI:1b,Silent:1b,Health:1f,equipment:{offhand:{id:\"minecraft:totem_of_undying\"}}}");
			step("few look " + tag, 20, () -> { });
			command("damage @e[type=zombie,limit=1,sort=nearest] 5 minecraft:player_attack by @p");
			step("few wait " + tag, 12, () -> { });
			shot("few_totem_" + tag);
			step("few rest " + tag, 50, () -> { });
			command("kill @e[type=zombie]");
			step("few rest2 " + tag, 60, () -> { });
			command("summon wind_charge 0.5 202 7.5 {Motion:[0.0d,-0.8d,0.0d]}");
			step("few wind " + tag, 4, () -> { });
			shot("few_wind_" + tag);
			step("few wind rest " + tag, 40, () -> { });
			command("particle crit 0.5 201 6.5 0.4 0.4 0.4 0.1 100 force");
			step("few crit " + tag, 10, () -> { });
			step("few log " + tag, 1, () -> PackMixerClient.LOGGER.info("autotest: FEW switch {}: came {} left out {} (totem, wind, crit, potion; want {})", tag,
					java.util.Arrays.toString(LowParticles.seen), java.util.Arrays.toString(LowParticles.hidden), on ? "85% of totems, 80% of gusts, no crits" : "none left out"));
			step("few page " + tag, 4, () -> mc.gui.setScreen(PackMixerSettingsScreen.page(null, "low_particles")));
			when("few page time " + tag, () -> { float p = (System.currentTimeMillis() % 100000) / 1000f % 4.8f; return p > 0.7f && p < 1.0f; }, () -> { });
			shot("few_page_" + tag);
			when("few page time2 " + tag, () -> { float p = (System.currentTimeMillis() % 100000) / 1000f % 4.8f; return p > 3.0f && p < 3.3f; }, () -> { });
			shot("few_page2_" + tag);
			step("few close " + tag, 2, () -> mc.gui.setScreen(null));
		}
		int[] oldColors = {PackMixerConfig.settings().crystalGlowColor, PackMixerConfig.settings().popChamsColor, PackMixerConfig.settings().cobwebColor};
		for (String page : new String[]{"crystal_glow", "pop_chams", "cobweb"}) {
			step("colour page " + page, 25, () -> {
				PackMixerConfig.settings().crystalGlow = PackMixerConfig.settings().popChams = true;
				mc.gui.setScreen(PackMixerSettingsScreen.page(null, page));
			});
			shot("colour_" + page);
			step("colour type " + page, 25, () -> {
				for (var w : mc.gui.screen().children()) if (w instanceof net.minecraft.client.gui.components.EditBox b) b.setValue("#12ABCD");
			});
			step("colour log " + page, 1, () -> {
				PackMixerConfig.Settings s = PackMixerConfig.settings();
				int c = page.equals("crystal_glow") ? s.crystalGlowColor : page.equals("pop_chams") ? s.popChamsColor : s.cobwebColor;
				int cells = 0, over = 0;
				for (var w : mc.gui.screen().children()) if (w instanceof net.minecraft.client.gui.components.AbstractWidget a) {
					if (a.getMessage().getString().startsWith("#")) cells++;
					if (a.getY() + a.getHeight() > mc.gui.screen().height) over++;
				}
				PackMixerClient.LOGGER.info("autotest: COLOUR {}: typed code gives {} (want 12ABCD), {} colours in the palette, {} below the edge", page, String.format("%06X", c), cells, over);
			});
			shot("colour_typed_" + page);
			step("colour click " + page, 25, () -> {
				for (var w : new java.util.ArrayList<>(mc.gui.screen().children()))
					if (w instanceof net.minecraft.client.gui.components.AbstractWidget a && a.getMessage().getString().equals("#8CFF8C")) {
						a.onClick(new net.minecraft.client.input.MouseButtonEvent(a.getX() + 2, a.getY() + 2, new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
						break;
					}
			});
			step("colour clicked " + page, 1, () -> PackMixerClient.LOGGER.info("autotest: COLOUR {} after a click in the palette: {}", page, String.format("%06X",
					page.equals("crystal_glow") ? PackMixerConfig.settings().crystalGlowColor : page.equals("pop_chams") ? PackMixerConfig.settings().popChamsColor : PackMixerConfig.settings().cobwebColor)));
		}
		step("colour in the world", 2, () -> {
			mc.gui.setScreen(null);
			PackMixerConfig.settings().crystalGlowColor = 0x12ABCD;
		});
		command("summon end_crystal 0.5 200 5.5");
		step("colour world wait", 30, () -> { });
		shot("colour_world");
		for (String look : new String[]{"mix", "blend0", "blend1", "blend2", "rainbow", "pulse0", "pulse1", "small", "big"}) {
			step("glow " + look, 12, () -> {
				PackMixerConfig.Settings s = PackMixerConfig.settings();
				s.crystalGlowMode = look.startsWith("blend") ? "BLEND" : look.equals("rainbow") ? "RAINBOW" : "SOLID";
				s.crystalGlowColor = 0xFF2020;
				s.crystalGlowColor2 = 0x2040FF;
				s.crystalBloomColor = look.equals("mix") ? 0xFFE000 : -1;
				s.crystalGlassColor = look.equals("mix") ? 0x40FF80 : -1;
				s.crystalBloomStrength = look.equals("big") ? 200 : 100;
				s.crystalGlowSpread = 70;
				s.crystalPulse = look.startsWith("pulse") ? 90 : 0;
				s.crystalColorSpeed = s.crystalPulseSpeed = 0; // one turn in 12 s
				s.crystalCoreSize = look.equals("small") ? 60 : look.equals("big") ? 130 : 100;
				CrystalGlow.testTime = look.endsWith("1") ? 3f : look.endsWith("2") ? 6f : look.equals("rainbow") ? 4f : 0f;
				if (look.equals("pulse1")) CrystalGlow.testTime = 6f;
				PackMixerClient.LOGGER.info("autotest: GLOW {} core colour {}", look, String.format("%06X", CrystalGlow.color()));
			});
			shot("glow_" + look);
		}
		for (String view : new String[]{"SOLID", "BLEND", "RAINBOW", "light"}) {
			step("glow page " + view, 20, () -> {
				PackMixerConfig.Settings s = PackMixerConfig.settings();
				CrystalGlow.testTime = -1;
				if (!view.equals("light")) s.crystalGlowMode = view;
				PackMixerSettingsScreen.testGlow(view.equals("light") ? "light" : "colors");
				mc.gui.setScreen(PackMixerSettingsScreen.page(null, "crystal_glow"));
			});
			step("glow page log " + view, 1, () -> {
				int low = 0;
				for (var w : mc.gui.screen().children()) if (w instanceof net.minecraft.client.gui.components.AbstractWidget a && a.getHeight() < 15 && !a.getMessage().getString().equals("")) low = Math.max(low, a.getY() + a.getHeight());
				PackMixerClient.LOGGER.info("autotest: GLOW page {} lowest control ends at {} of {}", view, low, mc.gui.screen().height);
			});
			shot("glow_page_" + view);
		}
		for (int scale : new int[]{4, 2}) {
			step("glow scale " + scale, 20, () -> {
				mc.gui.setScreen(null);
				mc.options.guiScale().set(scale);
				mc.resizeGui();
				PackMixerConfig.settings().crystalGlowMode = "BLEND";
				PackMixerSettingsScreen.testGlow("colors");
				mc.gui.setScreen(PackMixerSettingsScreen.page(null, "crystal_glow"));
			});
			shot("glow_scale" + scale);
			step("glow scale pop " + scale, 20, () -> mc.gui.setScreen(PackMixerSettingsScreen.page(null, "pop_chams")));
			shot("pop_scale" + scale);
		}
		step("glow pages end", 10, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		command("kill @e[type=end_crystal]");
		step("colour back", 2, () -> {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			PackMixerConfig.Settings d = new PackMixerConfig.Settings();
			s.crystalGlow = s.popChams = false;
			s.crystalGlowMode = d.crystalGlowMode;
			s.crystalBloomColor = s.crystalGlassColor = -1;
			s.crystalBloomStrength = s.crystalCoreSize = 100;
			s.crystalGlowSpread = d.crystalGlowSpread;
			s.crystalPulse = 0;
			s.crystalColorSpeed = s.crystalPulseSpeed = d.crystalPulseSpeed;
			s.crystalGlowColor = oldColors[0];
			s.popChamsColor = oldColors[1];
			s.cobwebColor = oldColors[2];
		});
		when("colour ready", () -> mc.gui.overlay() == null, () -> { });
		step("few end", 2, () -> PackMixerConfig.settings().lowParticles = false);
		step("boom end", 2, () -> PackMixerConfig.settings().noExplosions = false);
	}

	/** A low totem whose pack also shrinks the base model of all items: only the totem may get small. */
	private static void mixTest(Minecraft mc) {
		String[] bar = {"diamond", "totem_of_undying", "ender_pearl", "golden_apple", "experience_bottle", "netherite_sword", "apple", "gold_ingot", "bow"};
		for (int k = 0; k < bar.length; k++) command("item replace entity @p hotbar." + k + " with " + bar[k]);
		step("mix hold", 30, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		shot("mix_before");
		step("mix pack", 10, () -> {
			try {
				Path root = PackMixerConfig.packsDir().resolve("Low Totem Test");
				Files.createDirectories(root);
				Files.writeString(root.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"test\",\"min_format\":75,\"max_format\":75}}");
				String small = "{\"rotation\":[0,0,0],\"translation\":[0,-4,0],\"scale\":[0.4,0.4,0.4]}";
				put(root, "models/item/generated.json", "{\"parent\":\"builtin/generated\",\"gui_light\":\"front\",\"display\":{\"gui\":" + small + ",\"firstperson_righthand\":" + small + "}}");
				put(root, "models/item/totem_of_undying.json", "{\"parent\":\"item/generated\",\"textures\":{\"layer0\":\"minecraft:item/totem_of_undying\",\"layer1\":\"item/gold_ingot\"}}");
				Files.createDirectories(root.resolve("assets/minecraft/textures/item"));
				Files.write(root.resolve("assets/minecraft/textures/item/totem_of_undying.png"), PreviewCache.readVanilla("textures/item/totem_of_undying.png"));
				Files.write(root.resolve("assets/minecraft/textures/item/gold_ingot.png"), PreviewCache.readVanilla("textures/item/emerald.png"));
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("autotest: MIX test pack failed", e);
			}
			PackMixerConfig.saveSelection(new LinkedHashMap<>(Map.of("totem", "Low Totem Test")));
			PackBuilder.rebuildAndApply();
		});
		when("mix reload", () -> mc.gui.overlay() == null, () -> { });
		step("mix check", 40, () -> {
			Path out = mc.getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME).resolve("assets/minecraft");
			String model = "?";
			try {
				model = Files.readString(out.resolve("models/item/totem_of_undying.json"));
			} catch (Exception ignored) {
			}
			PackMixerClient.LOGGER.info("autotest: MIX shared model {} (want false), shared texture {} (want false), own model {} (want true), own texture {} (want true), totem {}",
					Files.exists(out.resolve("models/item/generated.json")), Files.exists(out.resolve("textures/item/gold_ingot.png")),
					Files.exists(out.resolve("models/item/testo_totem/generated.json")), Files.exists(out.resolve("textures/item/testo_totem/gold_ingot.png")), model);
		});
		shot("mix_after");
		step("mix end", 2, () -> {
			mc.gui.setScreen(null);
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
			PackMixerConfig.saveSelection(new LinkedHashMap<>());
			PackBuilder.rebuildAndApply();
		});
		when("mix end reload", () -> mc.gui.overlay() == null, () -> { });
		command("clear @p");
	}

	private static void optTest(Minecraft mc) {
		step("opt clean", 5, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
		});
		command("time set noon");
		command("gamemode creative @p");
		command("tp @p 0.5 200 0.5 0 5"); // the ground can only be built once the area is loaded
		step("opt area", 100, () -> { });
		command("fill -8 199 -6 8 199 58 stone");
		command("tp @p 0.5 200 0.5 0 5");
		speedTest(mc);
		reloadTest(mc);
		mixTest(mc);
		explosionTest(mc);
		optLog("empty", 700, "no models, no capes");
		step("opt friend", 1, () -> {
			friend = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(new java.util.UUID(23, 23), "Freund"));
			friend.setId(-8_000_000);
			friend.setPos(0.5, 200, 8.5);
			friend.setOldPosAndRot();
			mc.level.addEntity(friend);
			CosmeticSync.testWear(friend.getUUID(), new Cosmetics.Loadout("hd_ironcrown", "", "crystal_wings", "fx_star_aura", "cape_galaxy", "", "", "pet_fox"), "pet_fox");
		});
		for (int i = 1; i <= 12; i++) {
			int n = i;
			step("opt load " + n, 1, () -> PackMixerClient.LOGGER.info("autotest: OPT load tick {}: models={} capes={} ready={}", n, CosModels.loaded(), Capes.loaded(), Capes.frame("cape_galaxy", 0) != null));
		}
		optLog("near", 40, "drawn, nothing thinned");
		command("fill -8 200 5 8 209 5 glass");
		optLog("glass", 40, "drawn");
		command("fill -8 200 5 8 209 5 stone");
		optLog("wall", 40, "skipped, no pieces, hidden");
		command("fill 0 201 5 0 201 5 air");
		optLog("hole", 40, "drawn");
		command("fill -8 200 5 8 209 5 air");
		optLog("free", 40, "drawn");
		for (int z : new int[]{20, 32, 48}) {
			friendAt(z + 0.5);
			optLog("distance" + z, 40, "fewer pieces");
		}
		friendAt(8.5);
		step("opt invisible", 1, () -> friend.setInvisible(true));
		optLog("invisible", 40, "not drawn, no pieces, no pet");
		step("opt visible", 1, () -> friend.setInvisible(false));
		optLog("again", 40, "drawn");
		step("opt undress", 1, () -> CosmeticSync.testWear(friend.getUUID(), null, null));
		optLog("undressed", 40, "still loaded");
		step("opt wait", 640, () -> { });
		optLog("unloaded", 5, "no models, no capes");
		// back again after it was let go
		step("opt dress", 1, () -> CosmeticSync.testWear(friend.getUUID(), new Cosmetics.Loadout("hd_ironcrown", "", "crystal_wings", "fx_star_aura", "cape_testo", "", "", "pet_dragon"), "pet_dragon"));
		optLog("reloaded", 40, "drawn, loaded again");
		step("opt you", 5, () -> {
			CosmeticSync.testWear(friend.getUUID(), null, null);
			friend.setPos(0.5, 200, 40.5);
			Cosmetics.Slot.CAPE.set("cape_plasma");
			Cosmetics.Slot.HEAD.set("hd_ironcrown");
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		optLog("you", 20, "your own: drawn");
		step("opt capes", 5, () -> {
			Cosmetics.Slot.HEAD.set("");
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		step("opt cape menu", 1, () -> {
			CosmeticsScreen.lastSlot = Cosmetics.Slot.CAPE;
			mc.gui.setScreen(new CosmeticsScreen(null));
		});
		for (int i = 1; i <= 15; i++) {
			int n = i;
			step("opt cape cards " + n, 1, () -> PackMixerClient.LOGGER.info("autotest: OPT cards tick {}: {} of {} capes shown", n,
					Capes.loaded().stream().filter(c -> Capes.frame(c, 0) != null).count(), Capes.loaded().size()));
		}
		for (Cosmetics.Slot slot : new Cosmetics.Slot[]{Cosmetics.Slot.CAPE, Cosmetics.Slot.HEAD, Cosmetics.Slot.BACK, Cosmetics.Slot.PET}) {
			step("opt menu " + slot, 80, () -> {
				CosmeticsScreen.lastSlot = slot;
				mc.gui.setScreen(new CosmeticsScreen(null));
			});
			shot("opt_menu_" + slot);
		}
		step("opt quit", 5, mc::stop);
	}

	private static void hubTest(Minecraft mc) {
		step("hub language", 10, () -> {
			mc.options.guiScale().set(3);
			mc.resizeGui();
			mc.getLanguageManager().setSelected("de_de");
			mc.options.languageCode = "de_de";
			mc.reloadResourcePacks();
		});
		when("hub ready", () -> mc.gui.overlay() == null, () -> { });
		step("hub world", 30, () -> CreateWorldScreen.openFresh(mc, () -> { }));
		when("hub create", () -> mc.gui.screen() instanceof CreateWorldScreen, () -> {
			try {
				var method = CreateWorldScreen.class.getDeclaredMethod("onCreate");
				method.setAccessible(true);
				method.invoke(mc.gui.screen());
			} catch (Exception e) { throw new IllegalStateException(e); }
		});
		when("hub in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null, () -> mc.options.renderDistance().set(6));
		step("hub settle", 80, () -> {
			mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
			mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
			Cosmetics.Slot.HEAD.set("hd_ironcrown");
			Cosmetics.Slot.BACK.set("crystal_wings");
			Cosmetics.Slot.PET.set("pet_fox");
			Cosmetics.Slot.EFFECT.set("fx_star_aura");
		});
		if ("crosshair".equals(System.getProperty("testohd.look"))) {
			crosshairTest(mc);
			return;
		}
		if ("fps".equals(System.getProperty("testohd.look"))) {
			menuFps(mc);
			return;
		}
		if ("promo".equals(System.getProperty("testohd.look"))) { // pictures for the trailer
			promo(mc);
			return;
		}
		if ("opt".equals(System.getProperty("testohd.look"))) { // loading, unloading, walls and distance
			optTest(mc);
			return;
		}
		if ("zenith".equals(System.getProperty("testohd.look"))) { // live skies looked at straight up
			zenithTest(mc);
			return;
		}
		if ("skypics".equals(System.getProperty("testohd.look"))) { // the small sky pictures of the menu, made from the real skies
			skyPicsTest(mc);
			return;
		}
		if ("own".equals(System.getProperty("testohd.look"))) { // your own pack in your colours and the sky editor
			ownTest(mc);
			return;
		}
		if ("effects".equals(System.getProperty("testohd.look"))) { // only a big picture of every effect
			if (!Boolean.getBoolean("testohd.skyonly")) for (String id : java.util.List.of("fx_fire_aura")) {
				step("effect " + id, 45, () -> {
					for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
					Cosmetics.Slot.EFFECT.set(id);
					HubScreen h = HubScreen.at(HubScreen.Page.COSMETICS);
					mc.gui.setScreen(h);
					h.testTurn(-20, 1.0f);
				});
				shot("e_" + id);
			}
			step("old effects", 5, () -> {
				String[] old = {"fx_" + "domain", "fx_" + "thunder_aura", "fx_" + "thunder", "fx_" + "lightning_burst", "fx_" + "flame_pillars", "fx_" + "demon", "fx_" + "cursed_aura", "fx_" + "void_aura", "fx_" + "orbit_rings", "fx_" + "paper"};
				StringBuilder b = new StringBuilder();
				for (String o : old) {
					Cosmetics.Slot.EFFECT.set(o);
					b.append(o).append("->").append(Cosmetics.Slot.EFFECT.get()).append(' ');
				}
				PackMixerClient.LOGGER.info("autotest: HUB {} effects left, replaced: {}", Cosmetics.Slot.EFFECT.items.size(), b);
				Cosmetics.Slot.EFFECT.set("");
				mc.gui.setScreen(null);
				mc.options.framerateLimit().set(260);
				mc.options.enableVsync().set(false);
				LiveSky.select("Testo V4 Meer");
				LiveSky.testSeconds = 17.2; // always the full picture size of the setting
			});
			command("gamerule advance_time false");
			command("gamemode spectator"); // floats, so every picture is taken from the same place
			command("tp @p 0.5 220 0.5 0 0");
			step("sky world", 160, () -> { });
			// the same moment, drawn completely and from the dome: they have to look the same
			String[][] looks = {{"V4 Meer", "6000", "0", "-25"}, {"V4 Meer", "18000", "0", "-25"}, {"Royal", "6000", "20", "-30"}, {"V5 Nebula", "18000", "10", "-30"},
					{"V2 Graphite", "18000", "0", "-20"}, {"Holy Night", "18000", "120", "-60"}, {"Sakura", "6000", "200", "-15"}, {"V5 Polar", "12700", "0", "-25"}};
			for (String[] l : looks) {
				command("time set " + l[1]);
				for (boolean direct : new boolean[]{true, false}) {
					step("sky same " + l[0], 14, () -> {
						de.testo.packmixer.phone.mc.HudHide.set(mc, true);
						mc.player.setYRot(Float.parseFloat(l[2]));
						mc.player.setXRot(Float.parseFloat(l[3]));
						LiveSky.testDirect = direct;
						LiveSky.testSeconds = 17.2;
						LiveSky.select("Testo " + l[0]);
					});
					shot("s_" + l[0].replace(" ", "") + l[1] + (direct ? "_a_direct" : "_b_dome"));
				}
			}
			// moving: a few moments one after the other
			command("time set 6000");
			step("sky moving", 60, () -> {
				LiveSky.testSeconds = -1;
				LiveSky.select("Testo Royal");
			});
			for (int i = 0; i < 4; i++) shot("t_move" + i);
			for (String time : new String[]{"6000", "18000"}) {
				command("time set " + time);
				for (int pitch : new int[]{-60, -10, 80})
					for (int mode : new int[]{0, 1, 2, 3, 0, 1, 2, 3}) { // 0 = off, 1 = as before, 2 = dome, 3 = dome that stands still (only the looking up)
						step("sky cost set", 60, () -> {
							mc.player.setXRot(pitch);
							PackMixerConfig.settings().liveSky = mode > 0;
							LiveSky.testDirect = mode == 1;
							LiveSky.testSeconds = mode == 2 ? -1 : 17.2;
							LiveSky.select("Testo V4 Meer");
							fpsSum = fpsCount = 0;
						});
						for (int i = 0; i < 6; i++) step("sky cost sample", 20, () -> {
							fpsSum += mc.getFps();
							fpsCount++;
						});
						step("sky cost", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB SKY time {} pitch {} {}: {} fps, active {}", time, pitch,
								mode == 0 ? "off" : mode == 1 ? "before" : mode == 2 ? "dome" : "dome still", fpsSum / (double) fpsCount, LiveSky.active()));
					}
			}
			step("effect quit", 5, mc::stop);
			return;
		}
		for (int scale : new int[]{3, 2, 4}) {
			step("hub scale " + scale, 10, () -> {
				mc.gui.setScreen(null);
				mc.options.guiScale().set(scale);
				mc.resizeGui();
			});
			for (HubScreen.Page p : HubScreen.Page.values()) {
				if (p == HubScreen.Page.TEXTURES || p == HubScreen.Page.PHONE) continue;
				step("hub open " + p, 25, () -> mc.gui.setScreen(HubScreen.at(p)));
				shot("h" + scale + "_" + p.icon);
				hub(mc, "layout " + p, 1, h -> h.testLayout(p.icon + " scale " + scale));
			}
		}
		step("hub back to 3", 10, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		step("hub clicks", 20, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.COSMETICS)));
		hub(mc, "wear", 5, h -> {
			h.testPress("cardhd_legion");
			PackMixerClient.LOGGER.info("autotest: HUB head {} (want hd_legion)", Cosmetics.Slot.HEAD.get());
			h.testPress("cardhd_legion");
			PackMixerClient.LOGGER.info("autotest: HUB head '{}' (want empty)", Cosmetics.Slot.HEAD.get());
			h.testPress("cardhd_dragonhelm");
			h.testTurn(150, 1.3f);
			h.testPress("filter");
		});
		step("hub wait", 20, () -> { });
		shot("i_filter_back");
		hub(mc, "outfit", 5, h -> {
			h.testPress("menu0");
			h.testTurn(-20, 1);
			h.testPress("saveOutfit");
			h.testPress("oren0");
			h.testType(" Drache");
			h.testPress("oren0");
			h.testPress("none");
			PackMixerClient.LOGGER.info("autotest: HUB all off head '{}'", Cosmetics.Slot.HEAD.get());
			h.testPress("outfit0");
			PackMixerClient.LOGGER.info("autotest: HUB outfit '{}' head {} pet {} (want Outfit 1 Drache, hd_dragonhelm, pet_fox)",
					PackMixerConfig.settings().outfits.get(0).name, Cosmetics.Slot.HEAD.get(), Cosmetics.Slot.PET.get());
		});
		step("hub wait", 20, () -> { });
		shot("i_outfits");
		hub(mc, "outfit delete", 3, h -> {
			h.testPress("odel0");
			h.testPress("odel0");
			PackMixerClient.LOGGER.info("autotest: HUB outfits left {} (want 0)", PackMixerConfig.settings().outfits.size());
			h.testPress("chipnull");
			h.testPress("fieldsearch");
			h.testType("drach");
		});
		step("hub wait", 20, () -> { });
		shot("i_search");
		hub(mc, "search off", 3, h -> h.testPress("fieldsearch"));
		step("hub scroll open", 10, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.COSMETICS)));
		hub(mc, "scroll", 25, h -> h.testScroll(700));
		shot("i_scroll");
		for (Cosmetics.Slot sl : Cosmetics.Slot.values()) {
			step("hub slot " + sl, 25, () -> mc.gui.setScreen(HubScreen.cosmetics(sl)));
			shot("j_" + sl.name().toLowerCase());
		}
		hub(mc, "emotes", 25, h -> h.testPress("chipEmotes"));
		shot("j_emotes");
		hub(mc, "emotes scroll", 25, h -> h.testScroll(260));
		shot("j_emotes2");
		for (int part = 0; part < 4; part++) {
			int px = part * 270;
			step("hub effects " + part, 5, () -> mc.gui.setScreen(HubScreen.cosmetics(Cosmetics.Slot.EFFECT)));
			hub(mc, "effects scroll " + part, 40, h -> h.testScroll(px));
			shot("m_effects" + part);
		}
		step("hub effects time", 60, () -> {
			HubScreen.testNanos = HubScreen.testFrames = 0;
		});
		step("hub effects time log", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB effect page fps {}, own code {} ms per picture", mc.getFps(), HubScreen.testNanos / 1e6 / Math.max(1, HubScreen.testFrames)));
		step("hub mods", 10, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.MODS)));
		hub(mc, "mods pvp", 25, h -> h.testPress("modtabpvp"));
		shot("j_mods_pvp");
		hub(mc, "mod page", 15, h -> h.testPress("modcobweb"));
		shot("j_mod_page");
		step("hub mod back", 5, () -> mc.gui.screen().onClose());
		step("hub mod back log", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB back from a mod page to {}", mc.gui.screen()));
		step("hub pets", 10, () -> mc.gui.setScreen(HubScreen.cosmetics(Cosmetics.Slot.PET)));
		for (int m = 0; m < 5; m++) {
			int k = m;
			hub(mc, "pet move " + m, 13, h -> h.testPress("move" + k));
			shot("i_pet_move" + m);
		}
		hub(mc, "pet name", 5, h -> {
			h.testPress("move0");
			h.testPress("fieldpetname");
			h.testType("Rocky");
			PackMixerClient.LOGGER.info("autotest: HUB pet name '{}' (want Rocky)", Pets.name("pet_fox"));
		});
		shot("i_pet_name");
		step("hub settings", 10, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.SETTINGS)));
		hub(mc, "settings", 20, h -> {
			h.testPress("sw2");
			h.testPress("set.blur");
			PackMixerClient.LOGGER.info("autotest: HUB accent {} blur {} (want 2ec5e0 false)", Integer.toHexString(PackMixerConfig.settings().uiAccent), PackMixerConfig.settings().uiBlur);
		});
		shot("i_settings_blue");
		hub(mc, "settings reset", 10, h -> {
			h.testPress("others");
			PackMixerClient.LOGGER.info("autotest: HUB accent {} blur {} (want 9855ff true)", Integer.toHexString(PackMixerConfig.settings().uiAccent), PackMixerConfig.settings().uiBlur);
			h.testPress("navTEXTURES");
		});
		step("hub textures", 20, () -> PackMixerClient.LOGGER.info("autotest: HUB textures opens {}", mc.gui.screen()));
		step("hub textures back", 10, () -> mc.gui.screen().onClose());
		hub(mc, "phone", 10, h -> h.testPress("navPHONE"));
		step("hub phone", 10, () -> PackMixerClient.LOGGER.info("autotest: HUB phone opens {}", mc.gui.screen()));
		shot("i_phone");
		step("hub friend", 10, () -> {
			var svc = de.testo.packmixer.phone.mc.PhoneClient.get().service();
			svc.snapContact(java.util.UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), "TestFreund");
			PackMixerClient.LOGGER.info("autotest: HUB contacts {}", svc.contacts().size());
			mc.gui.setScreen(HubScreen.at(HubScreen.Page.FRIENDS));
		});
		step("hub wait", 20, () -> { });
		shot("i_friend");
		step("hub order", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB order {}", PackLibrary.scan().packsFor(PackMixerConfig.loadCategories().get(2)).stream().map(p -> p.name.replace("Testo ", "")).toList()));
		step("hub old menu", 60, () -> mc.gui.setScreen(new CosmeticsScreen(null)));
		shot("i_old");
		String[] shots = {"textures", "mypacks", "preview", "studio", "zoom", "hit_effects", "crystal_glow", "news", "invsee", "sounds"};
		for (int i = 0; i < shots.length; i++) {
			int k = i;
			step("hub other " + shots[i], 45, () -> {
				PackMixerScreen m = new PackMixerScreen(null);
				mc.gui.setScreen(m);
				if (k == 0) m.testSelect(2);
				if (k == 1) mc.gui.setScreen(new MyPacksScreen(m, new java.util.LinkedHashMap<>(PackMixerConfig.loadSelection()), PackLibrary.scan()));
				if (k == 2) m.testPreview();
				if (k == 3) mc.gui.setScreen(new StudioScreen(m));
				if (k == 9) {
					HubScreen h = HubScreen.at(HubScreen.Page.MODS);
					mc.gui.setScreen(h);
					h.testPress("modtabsounds");
				}
				if (k >= 4 && k < 7 || k == 8) mc.gui.setScreen(PackMixerSettingsScreen.page(m, shots[k]));
				if (k == 7) mc.gui.setScreen(new ChangelogScreen(null, ChangelogScreen.modVersion()));
			});
			shot("k_" + shots[i]);
		}
		step("hub shell mod", 10, () -> mc.gui.setScreen(PackMixerSettingsScreen.page(HubScreen.at(HubScreen.Page.MODS), "zoom")));
		step("hub shell click", 20, () -> {
			int[] p = HubScreen.testNav(mc.gui.screen(), HubScreen.Page.FRIENDS);
			mc.gui.screen().mouseClicked(new net.minecraft.client.input.MouseButtonEvent(p[0], p[1], new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
			PackMixerClient.LOGGER.info("autotest: HUB sidebar on a mod page leads to {} {} (want HubScreen FRIENDS)", mc.gui.screen(), HubScreen.page);
		});
		step("hub badge", 20, () -> {
			mc.gui.setScreen(null);
			mc.gui.hud.getChat().addClientSystemMessage(Badge.prefix(net.minecraft.network.chat.Component.literal("TestoSpieler")));
		});
		shot("k_badge");
		for (int sc : new int[]{2, 4}) {
			step("hub other scale " + sc, 40, () -> {
				mc.options.guiScale().set(sc);
				mc.resizeGui();
				PackMixerScreen m = new PackMixerScreen(null);
				mc.gui.setScreen(m);
				m.testSelect(2);
			});
			shot("l" + sc + "_textures");
			for (String id : new String[]{"hit_effects", "cobweb", "durability", "packmixer", "live_sky"}) {
				step("hub other " + id + sc, 30, () -> mc.gui.setScreen(PackMixerSettingsScreen.page(null, id)));
				shot("l" + sc + "_" + id);
			}
		}
		step("hub scale back", 10, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		step("hub fps old open", 60, () -> mc.gui.setScreen(new CosmeticsScreen(null)));
		step("hub fps old", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB fps old menu {}", mc.getFps()));
		step("hub fps new", 80, () -> {
			HubScreen.testNanos = HubScreen.testFrames = 0;
			mc.gui.setScreen(HubScreen.at(HubScreen.Page.COSMETICS));
		});
		step("hub fps new log", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB fps new menu {}, own code {} ms per picture ({} pictures)", mc.getFps(),
				HubScreen.testNanos / 1e6 / Math.max(1, HubScreen.testFrames), HubScreen.testFrames));
		step("hub fps none", 60, () -> mc.gui.setScreen(null));
		step("hub end", 1, () -> PackMixerClient.LOGGER.info("autotest: HUB finished, fps without menu {}", mc.getFps()));
		step("hub quit", 5, mc::stop);
	}

	/** How fast every page of the menu is drawn (commit message with [fps]). */
	private static void menuFps(Minecraft mc) {
		step("fps free", 20, () -> {
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
			mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED); // nobody moves the mouse here
		});
		command("time set 6000");
		command("difficulty peaceful"); // no skeleton ends the test early
		command("gamerule advance_time false");
		measure("no menu", () -> mc.gui.setScreen(null));
		measure("home", () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.HOME)));
		measure("cosmetics", () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.COSMETICS)));
		measure("effects", () -> mc.gui.setScreen(HubScreen.cosmetics(Cosmetics.Slot.EFFECT)));
		measure("emotes", () -> {
			HubScreen h = HubScreen.at(HubScreen.Page.COSMETICS);
			mc.gui.setScreen(h);
			h.testPress("chipEmotes");
		});
		measure("mods", () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.MODS)));
		measure("settings", () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.SETTINGS)));
		measure("textures", () -> mc.gui.setScreen(new PackMixerScreen(null)));
		measure("mod page", () -> mc.gui.setScreen(PackMixerSettingsScreen.page(null, "hit_effects")));
		step("fps freeze off", 5, () -> PackMixerConfig.settings().uiFreeze = false);
		measure("home freeze off", () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.HOME)));
		step("fps freeze on", 5, () -> PackMixerConfig.settings().uiFreeze = true);
		// what moves on the game screen must not freeze into the background
		live("quiet", 40, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.HOME)));
		step("fps phone in hand", 30, () -> {
			mc.gui.setScreen(null);
			de.testo.packmixer.phone.mc.PhoneClient.get().testInHand();
		});
		shot("f_phone_in_hand");
		live("phone put away", 40, () -> {
			de.testo.packmixer.phone.mc.PhoneClient.get().putAway();
			mc.gui.setScreen(HubScreen.at(HubScreen.Page.HOME));
		});
		shot("f_phone_gone");
		live("banner", 40, () -> de.testo.packmixer.phone.mc.PhoneClient.get().testBanner());
		shot("f_banner");
		live("banner over", 100, () -> { });
		live("after the banner", 40, () -> { });
		shot("f_banner_gone");
		command("damage @p 1");
		live("hit", 40, () -> { });
		live("after the hit", 40, () -> { });
		step("fps switch", 1, () -> FrameStats.start("switching pages"));
		for (int r = 0; r < 2; r++)
			for (HubScreen.Page p : HubScreen.Page.values()) {
				if (p == HubScreen.Page.TEXTURES || p == HubScreen.Page.PHONE) continue;
				step("fps switch " + p, 6, () -> mc.gui.setScreen(HubScreen.at(p)));
			}
		step("fps switch end", 1, FrameStats::stop);
		step("fps close", 20, () -> mc.gui.setScreen(null));
		shot("f_closed");
		step("fps quit", 5, mc::stop);
	}

	/** Red crosshair: who counts as an enemy in reach, and how it looks. */
	private static void crosshairTest(Minecraft mc) {
		command("difficulty easy");
		command("time set 6000");
		command("gamemode creative @p");
		command("tp @p 0.5 200 0.5 0 5");
		step("cross area", 100, () -> { });
		command("fill -8 199 -6 8 199 30 stone");
		command("tp @p 0.5 200 0.5 0 5");
		command("gamemode survival @p");
		step("cross on", 40, () -> {
			mc.gui.setScreen(null);
			PackMixerConfig.settings().hitCrosshair = true;
		});
		crossAt(mc, "nobody", "", false);
		crossAt(mc, "husk near", "summon husk 0.5 200 2.9 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}", true);
		step("cross players only", 2, () -> PackMixerConfig.settings().hitCrosshairPlayers = true);
		crossAt(mc, "husk near, players only", "summon husk 0.5 200 2.9 {NoAI:1b,Silent:1b}", false);
		step("cross everyone", 2, () -> PackMixerConfig.settings().hitCrosshairPlayers = false);
		crossAt(mc, "husk too far", "summon husk 0.5 200 4.6 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}", false);
		crossAt(mc, "husk invisible", "summon husk 0.5 200 2.9 {NoAI:1b,Silent:1b,active_effects:[{id:invisibility,duration:9999}]}", false);
		crossAt(mc, "cow", "summon cow 0.5 200 2.9 {NoAI:1b,Silent:1b}", false);
		command("fill 0 200 2 0 202 2 glass");
		crossAt(mc, "husk behind glass", "summon husk 0.5 200 3.3 {NoAI:1b,Silent:1b}", false);
		command("fill 0 200 2 0 202 2 air");
		step("cross player", 10, () -> {
			friend = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(new java.util.UUID(23, 23), "Freund"));
			friend.setId(-8_000_000);
			friend.setPos(0.5, 200, 2.9);
			friend.setOldPosAndRot();
			mc.level.addEntity(friend);
		});
		crossAt(mc, "player near", "", true);
		step("cross player invisible", 5, () -> friend.setInvisible(true));
		crossAt(mc, "player invisible", "", false);
		step("cross player far", 5, () -> {
			friend.setInvisible(false);
			friend.setPos(0.5, 200, 4.6);
			friend.setOldPosAndRot();
		});
		crossAt(mc, "player too far", "", false);
		step("cross off", 5, () -> {
			friend.setPos(0.5, 200, 2.9);
			friend.setOldPosAndRot();
			PackMixerConfig.settings().hitCrosshair = false;
		});
		crossAt(mc, "switched off", "", false);
		step("cross page", 10, () -> {
			PackMixerConfig.settings().hitCrosshair = true;
			mc.gui.setScreen(PackMixerSettingsScreen.page(null, "hit_crosshair"));
		});
		for (int i = 0; i < 4; i++) {
			step("cross page wait", 20, () -> { });
			shot("x_page_" + i);
		}
		step("cross mods", 30, () -> mc.gui.setScreen(HubScreen.at(HubScreen.Page.MODS)));
		shot("x_mods");
		step("cross quit", 5, mc::stop);
	}

	private static void crossAt(Minecraft mc, String name, String summon, boolean want) {
		if (!summon.isEmpty()) command(summon);
		step("cross " + name, 25, () -> { });
		step("cross log " + name, 1, () -> {
			boolean red = HitCrosshair.target(mc);
			PackMixerClient.LOGGER.info("autotest: CROSS {}: red={} (want {}) {} at={}", name, red, want, red == want ? "ok" : "WRONG", mc.hitResult == null ? null : mc.hitResult.getType());
		});
		shot("x_" + name.replaceAll("[ ,]+", "_"));
		if (!summon.isEmpty()) {
			command("tp @e[type=!player] 0.5 -200 0.5");
			step("cross clear", 10, () -> { });
		}
	}

	private static void live(String name, int ticks, Runnable action) {
		step("fps live " + name, ticks, () -> {
			Backdrop.testStill = Backdrop.testLive = 0;
			action.run();
		});
		step("fps live end", 1, () -> PackMixerClient.LOGGER.info("autotest: LIVE {}: still={} live={}", name, Backdrop.testStill, Backdrop.testLive));
	}

	private static void measure(String name, Runnable open) {
		step("fps open " + name, 40, open);
		step("fps start " + name, 100, () -> {
			HubScreen.testNanos = HubScreen.testFrames = 0;
			FrameStats.start(name);
		});
		step("fps stop " + name, 1, () -> {
			FrameStats.stop();
			PackMixerClient.LOGGER.info("autotest: PERF {} own code {} ms", name, Math.round(HubScreen.testNanos / 1e4 / Math.max(1, HubScreen.testFrames)) / 100.0);
			PackMixerClient.LOGGER.info("autotest: PERF {} still={} live={}", name, Backdrop.testStill, Backdrop.testLive);
			Backdrop.testStill = Backdrop.testLive = 0;
		});
		shot("f_" + name.replace(' ', '_'));
	}

	private static void lookTest(Minecraft mc) {
		step("look language", 10, () -> {
			mc.options.guiScale().set(3);
			mc.resizeGui();
			mc.getLanguageManager().setSelected("de_de");
			mc.options.languageCode = "de_de";
			mc.reloadResourcePacks();
		});
		when("look ready", () -> mc.gui.overlay() == null, () -> { });
		step("look world", 30, () -> CreateWorldScreen.openFresh(mc, () -> { }));
		when("look create", () -> mc.gui.screen() instanceof CreateWorldScreen, () -> {
			try {
				var method = CreateWorldScreen.class.getDeclaredMethod("onCreate");
				method.setAccessible(true);
				method.invoke(mc.gui.screen());
			} catch (Exception e) { throw new IllegalStateException(e); }
		});
		when("look in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null, () -> mc.options.renderDistance().set(6));
		step("look settle", 60, () -> { });
		command("gamemode creative");
		command("gamerule advance_time false");
		command("gamerule advance_weather false");
		command("gamerule spawn_mobs false");
		command("time set 6000");
		command("weather clear");
		command("tp @p 0.5 220 0.5 0 0");
		step("look load", 60, () -> { });
		command("fill -12 199 -6 12 199 18 smooth_quartz");
		command("tp @p 0.5 200 0.5 0 0");
		step("look clean", 10, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
		});
		if ("weather".equals(System.getProperty("testohd.look"))) { // only rain, snow and lightning with the skies
			weatherTest(mc);
			return;
		}
		if ("anchor".equals(System.getProperty("testohd.look"))) { // respawn anchors looked at from above: nothing below may show through
			anchorTest(mc);
			return;
		}
		if ("glint".equals(System.getProperty("testohd.look"))) { // the chosen enchantment glint on tools, before and after
			glintTest(mc);
			return;
		}
		if ("rings".equals(System.getProperty("testohd.look"))) { // the mace effects at three moments each, also close up
			ringsTest(mc);
			return;
		}
		if ("shock".equals(System.getProperty("testohd.look"))) { // the shockwave frame by frame, before and after
			shockTest(mc);
			return;
		}
		// old names from a saved config must turn into the new pieces
		step("look old names", 2, () -> {
			Cosmetics.Slot.HEAD.set("straw_hat");
			Cosmetics.Slot.FACE.set("face_onimask");
			PackMixerClient.LOGGER.info("autotest: LOOK renamed {} {} (want hc_straw face_dragonjaw)", Cosmetics.Slot.HEAD.get(), Cosmetics.Slot.FACE.get());
			Cosmetics.Slot.HEAD.set("");
			Cosmetics.Slot.FACE.set("");
		});
		for (Cosmetics.Slot slot : new Cosmetics.Slot[]{Cosmetics.Slot.HEAD, Cosmetics.Slot.FACE, Cosmetics.Slot.BACK, Cosmetics.Slot.CAPE, Cosmetics.Slot.MANTLE, Cosmetics.Slot.LEG, Cosmetics.Slot.EFFECT}) {
			for (String id : slot.items) {
				step("look " + id, 7, () -> {
					if (slot != Cosmetics.Slot.CAPE && !CosModels.has(id)) PackMixerClient.LOGGER.warn("autotest: LOOK no model for {}", id);
					slot.set(id);
					mc.gui.setScreen(switch (slot) {
						case HEAD, FACE -> new TestViewScreen(true, 0, 40, 180);
						case LEG -> new TestViewScreen(20, 80, 300);
						case EFFECT -> new TestViewScreen(20, 200);
						default -> new TestViewScreen(180, 140, 20);
					});
				});
				shot("a_" + slot.name().toLowerCase() + "_" + id);
			}
			step("look off " + slot, 2, () -> slot.set(""));
		}
		for (Cosmetics.Slot slot : Cosmetics.Slot.values()) {
			step("look menu " + slot, 25, () -> {
				CosmeticsScreen.lastSlot = slot;
				mc.gui.setScreen(new CosmeticsScreen(null));
			});
			shot("b_menu_" + slot.name().toLowerCase());
		}
		step("look sky menu", 40, () -> {
			PackMixerScreen m = new PackMixerScreen(null);
			mc.gui.setScreen(m);
			java.util.List<Category> cats = PackMixerConfig.loadCategories();
			for (int i = 0; i < cats.size(); i++) if (cats.get(i).id.equals("sky")) m.testSelect(i);
		});
		shot("b_menu_himmel");
		step("look setting", 20, () -> {
			PackMixerSettingsScreen.openDetail = true;
			PackMixerSettingsScreen.lastSelected = "live_sky";
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		shot("b_live_himmel");
		step("look menu close", 5, () -> mc.gui.setScreen(null));
		// ---- in the world: standing and running with the new pieces
		String[][] outfits = {{"hd_obsidiancrown", "face_obsidian", "blade_wings", "", ""}, {"hc_straw", "", "", "cape_ocean", "leg_katana"},
				{"hd_legion", "", "", "cape_inferno", ""}, {"", "face_kitsune", "fox_tails", "", ""}, {"hd_sunhalo", "", "angel_wings", "", ""}};
		for (int i = 0; i < outfits.length; i++) {
			String[] o = outfits[i];
			int n = i;
			command("tp @p 0.5 200 0.5 0 8");
			step("look outfit " + i, 20, () -> {
				Cosmetics.Slot.HEAD.set(o[0]);
				Cosmetics.Slot.FACE.set(o[1]);
				Cosmetics.Slot.BACK.set(o[2]);
				Cosmetics.Slot.CAPE.set(o[3]);
				Cosmetics.Slot.LEG.set(o[4]);
				de.testo.packmixer.phone.mc.HudHide.set(mc, true);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			shot("c_welt_" + n + "_vorne");
			step("look run " + i, 9, () -> {
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				mc.options.keyUp.setDown(true);
				mc.options.keySprint.setDown(true);
			});
			shot("c_welt_" + n + "_rennen");
			step("look stop " + i, 5, () -> {
				mc.options.keyUp.setDown(false);
				mc.options.keySprint.setDown(false);
			});
		}
		step("look outfits off", 5, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
		});
		// ---- the V5 packs: everything from the pack, night and day
		for (V1Packs.V1 v : V1Packs.PACKS) {
			if (!BuiltinPacks.isV5(v.name())) continue;
			String tag = v.crystal().substring(3);
			step("look v5 " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, v.name());
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("look v5 reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			command("kill @e[type=end_crystal]");
			command("fill -12 200 -6 12 214 18 air");
			command("tp @p 0.5 200 0.5 0 -4");
			command("clear @p");
			String[] bar = {"diamond_sword", "totem_of_undying", "ender_pearl", "golden_apple", "end_crystal", "obsidian", "respawn_anchor", "diamond_pickaxe", "experience_bottle"};
			for (int k = 0; k < bar.length; k++) command("item replace entity @p hotbar." + k + " with " + bar[k]);
			command("item replace entity @p weapon.offhand with totem_of_undying");
			command("setblock 0 199 5 obsidian");
			command("summon end_crystal 0.5 200 5.5 {ShowBottom:0b}");
			command("time set 18000");
			step("look v5 night " + tag, 30, () -> {
				mc.gui.setScreen(null);
				LiveSky.testSeconds = 17.2;
				PackMixerClient.LOGGER.info("autotest: LOOK live sky {} active={}", v.name(), LiveSky.active());
			});
			shot("d_v5_" + tag + "_nacht");
			step("look v5 moves " + tag, 10, () -> LiveSky.testSeconds = 19.0);
			shot("d_v5_" + tag + "_nacht2");
			command("time set 6000");
			step("look v5 day " + tag, 15, () -> LiveSky.testSeconds = 17.2);
			shot("d_v5_" + tag + "_tag");
		}
		// ---- live skies of the other packs: night, day, dusk
		command("kill @e[type=end_crystal]");
		command("setblock 0 199 5 smooth_quartz");
		for (String name : new String[]{"Testo Amethyst", "Testo Christmas", "Testo Pearl", "Testo Golden Party", "Testo V2 Mono", "Testo V3 Tide", "Testo Sakura", "Testo Sunset", "Testo Doom"}) {
			String tag = name.toLowerCase().replace("testo ", "").replace(' ', '_');
			step("look sky " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				sel.put("sky", name);
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("look sky reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			command("time set 18000");
			step("look sky night " + tag, 25, () -> {
				de.testo.packmixer.phone.mc.HudHide.set(mc, true);
				mc.player.setYRot(0);
				mc.player.setXRot(-24);
				PackMixerClient.LOGGER.info("autotest: LOOK live sky {} active={}", name, LiveSky.active());
			});
			shot("e_himmel_" + tag + "_nacht");
			command("time set 6000");
			step("look sky day " + tag, 15, () -> { });
			shot("e_himmel_" + tag + "_tag");
		}
		step("look dusk pack", 2, () -> {
			Map<String, String> sel = new LinkedHashMap<>();
			sel.put("sky", "Testo V5 Singularität");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		when("look dusk reload", () -> mc.gui.overlay() == null, () -> { });
		command("time set 6000");
		step("look day right", 20, () -> mc.player.setYRot(-32));
		shot("f_tag_planet");
		step("look day up", 15, () -> mc.player.setXRot(-88));
		shot("f_tag_oben");
		step("look day back", 15, () -> {
			mc.player.setYRot(180);
			mc.player.setXRot(-14);
		});
		shot("f_tag_hinten");
		step("look day front", 5, () -> {
			mc.player.setYRot(0);
			mc.player.setXRot(-24);
		});
		command("time set 12700");
		step("look dusk", 25, () -> { });
		shot("f_daemmerung");
		command("time set 18000");
		step("look up", 15, () -> mc.player.setXRot(-88));
		shot("f_oben");
		step("look back side", 15, () -> {
			mc.player.setYRot(180);
			mc.player.setXRot(-10);
		});
		shot("f_hinten");
		command("weather rain");
		step("look rain", 60, () -> {
			mc.player.setYRot(0);
			mc.player.setXRot(-20);
		});
		shot("f_regen");
		command("weather clear");
		// ---- frames with the live sky, with the pictures and after switching (software drawing here: only the difference counts)
		step("look fps live", 200, () -> LiveSky.testSeconds = -1);
		step("look fps live log", 1, () -> PackMixerClient.LOGGER.info("autotest: LOOK FPS live={}", mc.getFps()));
		step("look fps off", 200, () -> {
			PackMixerConfig.settings().liveSky = false;
			SkyboxRenderer.markDirty();
		});
		step("look fps off log", 1, () -> PackMixerClient.LOGGER.info("autotest: LOOK FPS pictures={}", mc.getFps()));
		shot("f_ohne_live");
		step("look live again", 20, () -> {
			PackMixerConfig.settings().liveSky = true;
			SkyboxRenderer.markDirty();
		});
		step("look end", 1, () -> PackMixerClient.LOGGER.info("autotest: LOOK finished, live={}", LiveSky.active()));
		step("look quit", 20, mc::stop);
	}

	private static int flashSeen;

	/** Is the game's rain / snow picture ours right now (the one in the colours of the sky)? */
	private static boolean ourTexture(Minecraft mc, net.minecraft.resources.Identifier id) {
		return mc.getTextureManager().getTexture(id).getClass().getName().contains("SkyWeather");
	}

	/** Rain, snow and lightning with a few skies, at day and at night, and the normal weather as before. */
	/**
	 * Anchors in a stone floor over a bright cave (gold, glowstone, lava): looked at from above, standing on them, from
	 * the side and in third person, with no pack, with the mix of a player and with every V pack. If anything of the cave
	 * shows up in an anchor, it is see-through (x-ray). Every picture is also checked by its colours (log line ANCHOR).
	 */
	/**
	 * The menu's sky pictures: every live sky drawn completely, at night looking at the moon and by day at the sun.
	 * The workflow puts each pair together (256x128, night left, day right) into gui_sky/<number>.jpg.
	 */
	/** Logs what an own pack's folder holds (file count, picture, pack info, crystal, totem, sky). */
	private static void ownFolder(String tag, String fullName) {
		java.nio.file.Path dir = PackMixerConfig.packsDir().resolve(fullName);
		long files = 0, sky = 0;
		if (java.nio.file.Files.isDirectory(dir)) try (var w = java.nio.file.Files.walk(dir)) {
			for (java.nio.file.Path f : w.filter(java.nio.file.Files::isRegularFile).toList()) {
				files++;
				String r = dir.relativize(f).toString().replace('\\', '/');
				if (r.contains("sky")) sky++;
			}
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("autotest: OWN {} walk failed {}", tag, e.toString());
		}
		boolean png = java.nio.file.Files.isRegularFile(dir.resolve("pack.png")), meta = java.nio.file.Files.isRegularFile(dir.resolve("pack.mcmeta"));
		boolean totem = java.nio.file.Files.isRegularFile(dir.resolve("assets/minecraft/textures/item/totem_of_undying.png"));
		boolean crystal = java.nio.file.Files.isRegularFile(dir.resolve("assets/minecraft/textures/entity/end_crystal/end_crystal.png"));
		boolean ok = files > 100 && png && meta && totem && crystal && sky > 0;
		PackMixerClient.LOGGER.info("autotest: OWN {} {} folder files={} png={} meta={} totem={} crystal={} sky={} ours={} live={} styled={} complete={}",
				ok ? "PASS" : "FAIL", tag, files, png, meta, totem, crystal, sky, BuiltinPacks.isOurs(dir), LiveSky.of(fullName) != null,
				ColorPacks.styled(fullName) != null, BuiltinPacks.isComplete(fullName));
	}

	private static void ownLog(String tag, boolean pass, String what) {
		PackMixerClient.LOGGER.info("autotest: OWN {} {} {}", pass ? "PASS" : "FAIL", tag, what);
	}

	private static void ownTest(Minecraft mc) {
		PackMixerScreen[] mixer = new PackMixerScreen[1];
		CustomPackScreen[] own = new CustomPackScreen[1];
		SkyEditorScreen[] editor = new SkyEditorScreen[1];
		float[] look = new float[2];
		float[] before = new float[3];
		step("own setup", 5, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			mc.gui.setScreen(null);
			PackMixerConfig.settings().liveSky = true;
			PackMixerConfig.settings().liveSkyQuality = 100;
			mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
			LiveSky.testDirect = true;
			LiveSky.testSeconds = 17.2;
			// names and their checks
			ownLog("check empty", "packmixer.custom.err.empty".equals(CustomPacks.check("  ", null)), String.valueOf(CustomPacks.check("  ", null)));
			ownLog("check long", "packmixer.custom.err.long".equals(CustomPacks.check("abcdefghijklmnopqrstu", null)), String.valueOf(CustomPacks.check("abcdefghijklmnopqrstu", null)));
			ownLog("check chars", "packmixer.custom.err.chars".equals(CustomPacks.check("a/b", null)), String.valueOf(CustomPacks.check("a/b", null)));
			ownLog("check taken", "packmixer.custom.err.taken".equals(CustomPacks.check("Weihnachten V4 Beere", null)), String.valueOf(CustomPacks.check("Weihnachten V4 Beere", null)));
			ownLog("check ok", CustomPacks.check("Test Rot", null) == null, String.valueOf(CustomPacks.check("Test Rot", null)));
			ownLog("start", CustomPacks.all().isEmpty(), "packs " + CustomPacks.all().size());
		});
		command("gamerule advance_time false");
		command("weather clear");
		command("time set 6000");
		command("gamemode spectator");
		command("tp @p 0.5 200 0.5 0 0");
		when("own packs ready", () -> !BuiltinPacks.generating, () -> { });
		step("own mixer", 40, () -> {
			mixer[0] = new PackMixerScreen(null);
			mc.gui.setScreen(mixer[0]);
		});
		step("own open", 20, () -> {
			mixer[0].testOwn();
			own[0] = (CustomPackScreen) mc.gui.screen();
		});
		shot("own_new");
		// three packs, one of every style
		String[][] packs = {{"Test Rot", "nacht", "C0182A", "FF6A5A"}, {"Test Mint", "eis", "38C9A0", "B8FFF0"}, {"Test Gold", "v", "E0A420", "FFE27A"}};
		for (String[] pk : packs) {
			String full = "Testo " + pk[0];
			step("own make " + pk[0], 5, () -> own[0].testMake(pk[0], pk[1], Integer.parseInt(pk[2], 16), Integer.parseInt(pk[3], 16)));
			when("own built " + pk[0], () -> !own[0].testBusy() && !BuiltinPacks.buildingCustom, () -> {
				ownLog("build " + pk[0], BuiltinPacks.lastCustomOk, "status ok=" + BuiltinPacks.lastCustomOk);
				ownFolder(pk[0], full);
			});
			step("own settle " + pk[0], 20, () -> { });
			shot("own_" + pk[1]);
		}
		step("own list", 2, () -> ownLog("list", CustomPacks.all().size() == 3, "packs " + CustomPacks.all().size()));
		// the sky editor: day, changed, night
		step("own sky open", 40, () -> {
			look[0] = mc.player.getYRot();
			look[1] = mc.player.getXRot();
			CustomPacks.Pack p = own[0].testEdit();
			before[0] = p.day[3];
			before[1] = p.day[9];
			editor[0] = new SkyEditorScreen(own[0], p, () -> { });
			mc.gui.setScreen(editor[0]);
		});
		step("own sky preview", 2, () -> ownLog("preview on", LiveSky.preview != null && LiveSky.active(), "preview=" + (LiveSky.preview != null) + " active=" + LiveSky.active()));
		shot("own_sky_day");
		step("own sky change", 40, () -> {
			editor[0].testSet("clouds", 0.85f);
			editor[0].testSet("size", 0.3f);
			editor[0].testSet("planet", 1f);
			editor[0].testSet("planet_size", 0.55f);
			editor[0].testSet("planet_height", 0.5f);
			editor[0].testSet("sun_size", 0.8f);
			editor[0].testColor(1, 0xFF3060);
		});
		shot("own_sky_day_changed");
		step("own sky night", 40, () -> {
			editor[0].testNight(true);
			editor[0].testSet("lightning", 1f);
			editor[0].testSet("planet", 4f);
		});
		shot("own_sky_night");
		step("own sky done", 20, () -> {
			editor[0].onClose();
			CustomPacks.Pack p = own[0].testEdit();
			ownLog("sky closed", LiveSky.preview == null && LiveSky.previewDay < 0 && mc.gui.screen() == own[0], "preview=" + (LiveSky.preview != null) + " screen=" + mc.gui.screen());
			ownLog("look back", Math.abs(mc.player.getYRot() - look[0]) < 0.01f && Math.abs(mc.player.getXRot() - look[1]) < 0.01f, mc.player.getYRot() + "/" + mc.player.getXRot());
			ownLog("sky edited", p.day[3] != before[0] && p.day[9] == 1f && p.night[14] == 1f && p.night[9] == 4f, p.day[3] + " " + p.day[9] + " " + p.night[14] + " " + p.night[9]);
			own[0].testSave();
		});
		when("own sky saved", () -> !own[0].testBusy() && !BuiltinPacks.buildingCustom, () -> {
			LiveSky.Spec s = LiveSky.of("Testo Test Gold");
			ownLog("sky stored", s != null && s.day()[9] == 1f && s.colors()[1] == 0xFF3060, s == null ? "none" : s.day()[9] + " " + Integer.toHexString(s.colors()[1]));
			ownFolder("Gold after sky", "Testo Test Gold");
		});
		shot("own_saved");
		// back to the mixer: the pack is chosen as whole pack
		step("own back", 40, () -> own[0].onClose());
		step("own chosen", 5, () -> ownLog("chosen", mc.gui.screen() == mixer[0] && "Testo Test Gold".equals(mixer[0].testFull()) && mixer[0].testDirty(),
				"screen=" + (mc.gui.screen() == mixer[0]) + " full=" + mixer[0].testFull() + " dirty=" + mixer[0].testDirty()));
		shot("own_mixer");
		step("own apply", 5, () -> mixer[0].onClose());
		when("own applied", () -> mc.gui.overlay() == null && !PackBuilder.busy(), () -> { });
		step("own world", 80, () -> {
			mc.gui.setScreen(null);
			mc.player.setYRot((float) Math.toDegrees(LiveSky.of("Testo Test Gold").day()[6]));
			mc.player.setXRot(-20f);
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
		});
		step("own world check", 2, () -> ownLog("world sky", "Testo Test Gold".equals(LiveSky.selectedPack()) && LiveSky.active(), "selected=" + LiveSky.selectedPack() + " active=" + LiveSky.active()));
		shot("own_world_sky");
		command("time set 18000");
		step("own world night", 60, () -> { });
		shot("own_world_night");
		step("own hud", 5, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
			mc.player.setXRot(10f);
		});
		command("gamemode creative");
		command("item replace entity @p hotbar.0 with totem_of_undying");
		command("item replace entity @p hotbar.1 with end_crystal");
		command("item replace entity @p hotbar.2 with obsidian");
		command("item replace entity @p hotbar.3 with enchanted_golden_apple");
		command("item replace entity @p hotbar.4 with diamond_sword");
		command("item replace entity @p weapon.offhand with totem_of_undying");
		command("setblock ~2 ~ ~3 obsidian");
		command("summon end_crystal ~2 ~1 ~3");
		step("own items", 60, () -> mc.player.getInventory().setSelectedSlot(1));
		shot("own_world_items");
		// load again from the file (like after a restart), rename, delete
		step("own reload", 5, () -> {
			int n = CustomPacks.all().size();
			CustomPacks.load();
			ownLog("reload", CustomPacks.all().size() == n && LiveSky.of("Testo Test Rot") != null, "packs " + CustomPacks.all().size() + "/" + n);
		});
		step("own rename open", 20, () -> {
			own[0] = new CustomPackScreen(null);
			mc.gui.setScreen(own[0]);
			own[0].testOpen("Testo Test Gold");
			own[0].testRename("Test Sonne");
			own[0].testSave();
		});
		when("own renamed", () -> !own[0].testBusy() && !BuiltinPacks.buildingCustom, () -> {
			boolean oldGone = !java.nio.file.Files.exists(PackMixerConfig.packsDir().resolve("Testo Test Gold"));
			String sel = PackMixerConfig.loadSelection().get(DefaultCategories.FULL_PACK);
			ownLog("rename", oldGone && "Testo Test Sonne".equals(sel) && LiveSky.of("Testo Test Gold") == null && LiveSky.of("Testo Test Sonne") != null,
					"oldGone=" + oldGone + " selection=" + sel);
			ownFolder("Sonne", "Testo Test Sonne");
		});
		step("own delete", 20, () -> {
			own[0].testOpen("Testo Test Mint");
			own[0].testDelete();
		});
		step("own deleted", 5, () -> {
			boolean gone = !java.nio.file.Files.exists(PackMixerConfig.packsDir().resolve("Testo Test Mint"));
			ownLog("delete", gone && CustomPacks.get("Testo Test Mint") == null && LiveSky.of("Testo Test Mint") == null && CustomPacks.all().size() == 2,
					"gone=" + gone + " packs " + CustomPacks.all().size());
		});
		shot("own_after_delete");
		step("own done", 2, () -> PackMixerClient.LOGGER.info("autotest: OWN finished, packs {}", CustomPacks.all().size()));
		step("quit", 40, mc::stop);
	}

	private static void skyPicsTest(Minecraft mc) {
		step("skypics setup", 5, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			mc.gui.setScreen(null);
			PackMixerConfig.settings().liveSky = true;
			PackMixerConfig.settings().liveSkyQuality = 100;
			mc.options.fov().set(70);
			mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
			mc.options.renderDistance().set(2);
			LiveSky.testDirect = true;
			LiveSky.testSeconds = 17.2;
		});
		command("gamerule advance_time false");
		command("weather clear");
		command("gamemode spectator");
		command("tp @p 0.5 300 0.5 0 0");
		step("skypics world", 120, () -> de.testo.packmixer.phone.mc.HudHide.set(mc, true));
		for (LiveSky.Spec sp : LiveSky.all()) {
			for (int k = 0; k < 2; k++) {
				boolean night = k == 0;
				float[] v = night ? sp.night() : sp.day();
				float yaw = (float) Math.toDegrees(v[6]), el = (float) Math.toDegrees(v[7]);
				command("time set " + (night ? 18000 : 6000));
				step("skypic " + sp.index() + " " + k, 30, () -> {
					mc.player.setYRot(yaw);
					mc.player.setXRot(-Math.max(5f, el * 0.55f));
					LiveSky.testDirect = true;
					LiveSky.testSeconds = 17.2;
					LiveSky.select(sp.name());
				});
				shot("skypic_" + sp.index() + (night ? "_a_night" : "_b_day"));
			}
		}
		step("skypics done", 2, () -> PackMixerClient.LOGGER.info("autotest: SKYPICS {} skies, live sky active {}", LiveSky.all().size(), LiveSky.active()));
		step("quit", 40, mc::stop);
	}

	private static void zenithTest(Minecraft mc) {
		step("zenith setup", 5, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			mc.gui.setScreen(null);
			PackMixerConfig.settings().liveSky = true;
			PackMixerConfig.settings().liveSkyQuality = 60;
			mc.options.fov().set(90);
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
			LiveSky.testSeconds = 17.2;
			LiveSky.select("Testo Weihnachten V4 Beere");
		});
		command("gamerule advance_time false");
		command("weather clear");
		command("gamemode spectator");
		command("time set 6000");
		command("tp @p 0.5 220 0.5 0 -90");
		step("zenith world", 160, () -> de.testo.packmixer.phone.mc.HudHide.set(mc, true));
		String[] skies = {"Weihnachten V4 Beere", "V4 Meer", "Royal", "V4 Pfirsich", "V5 Nebula", "Sakura", "Eis Rosa", "Nacht Rot"};
		for (String sky : skies) {
			for (String time : sky.equals(skies[0]) ? new String[]{"6000", "18000"} : new String[]{"6000"}) {
				command("time set " + time);
				// 0 = drawn completely every frame, 1 = dome picture standing still, 2 = dome picture moving (as in the game)
				for (int mode = 0; mode < 3; mode++) {
					final int m = mode;
					step("zenith " + sky + " " + time + " " + mode, 60, () -> {
						mc.player.setYRot(0);
						mc.player.setXRot(-90);
						LiveSky.testDirect = m == 0;
						LiveSky.testSeconds = m == 2 ? -1 : 17.2;
						LiveSky.select("Testo " + sky);
					});
					String tag = "z_" + sky.replace(" ", "") + "_" + time + "_" + (m == 0 ? "a_direct" : m == 1 ? "b_dome" : "c_moving");
					if (m < 2) shot(tag);
					else for (int i = 0; i < 3; i++) {
						shot(tag + i);
						step("zenith wait", 25, () -> { });
					}
				}
			}
		}
		// the user's sky: a bit beside straight up, turned, and at full quality
		for (int q : new int[]{60, 100}) {
			for (int[] look : new int[][]{{0, -75}, {37, -88}, {90, -60}}) {
				step("zenith beere look", 60, () -> {
					PackMixerConfig.settings().liveSkyQuality = q;
					mc.player.setYRot(look[0]);
					mc.player.setXRot(look[1]);
					LiveSky.testDirect = false;
					LiveSky.testSeconds = -1;
					LiveSky.select("Testo Weihnachten V4 Beere");
				});
				shot("z_beere_q" + q + "_y" + look[0] + "_p" + (-look[1]));
			}
		}
		// towards the horizon: this has to stay as it was
		PackMixerConfig.settings().liveSkyQuality = 60;
		for (String sky : new String[]{"Weihnachten V4 Beere", "V4 Meer", "Royal", "V4 Pfirsich", "Nacht Rot"}) {
			for (int pitch : new int[]{-15, -40}) {
				step("zenith side " + sky + pitch, 60, () -> {
					PackMixerConfig.settings().liveSkyQuality = 60;
					mc.player.setYRot(20);
					mc.player.setXRot(pitch);
					LiveSky.testDirect = false;
					LiveSky.testSeconds = 17.2;
					LiveSky.select("Testo " + sky);
				});
				shot("z_side_" + sky.replace(" ", "") + "_p" + (-pitch));
			}
		}
		step("zenith done", 2, () -> PackMixerClient.LOGGER.info("autotest: ZENITH done, live sky active {}", LiveSky.active()));
		step("quit", 40, mc::stop);
	}

	/** The shockwave seen from above like in a mace fight: one picture every 2 ticks, the old and the new one. */
	private static void shockTest(Minecraft mc) {
		for (String c : new String[]{"kill @e[type=!player]", "fill -12 199 -6 12 199 18 deepslate_tiles",
				"fill -12 200 -6 12 215 18 air", "time set 6000", "gamerule advance_time false", "weather clear",
				"summon armor_stand 0.5 200 5.5 {NoGravity:1b,ShowArms:1b,Rotation:[180f,0f]}"}) command(c);
		command("gamemode spectator"); // stays up in the air, like after a mace smash
		step("shock hud", 20, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
			mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
			PackMixerClient.LOGGER.info("autotest: SHOCK soft shader {}", FxParticle.soft());
		});
		command("tp @p 0.5 207 2.8 0 72");
		step("shock look", 10, () -> PackMixerClient.LOGGER.info("autotest: SHOCK camera {} {} {} pitch {}", mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(), mc.player.getXRot()));
		for (int k = 1; k <= 22; k++) {
			step("shock play " + k, k, () -> {
				PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();
				fx.type = "SHOCKWAVE";
				fx.color = 0xB48CFF;
				fx.size = 2.0;
				HitEffects.play(fx, new net.minecraft.world.phys.Vec3(0.5, 200, 5.5), 1.0);
			});
			shot("shock_new_" + (k < 10 ? "0" : "") + k);
			step("shock settle " + k, 30, () -> { });
		}
		step("shock done", 2, () -> {
			PackMixerClient.LOGGER.info("autotest: SHOCK done, effects started {}", HitEffects.started);
		});
		step("quit", 40, mc::stop);
	}

	/** Enchanted tools with chosen glints: in the hand and in the hotbar, the old and the new glint size. */
	private static void glintTest(Minecraft mc) {
		String g = "[enchantment_glint_override=true]";
		for (String c : new String[]{"kill @e[type=!player]", "gamerule advance_time false", "time set 6000", "weather clear", "gamemode survival @p", "clear @p",
				"fill -8 199 -4 8 199 12 deepslate_tiles", "fill -8 200 6 8 206 6 gray_concrete", "tp @p 0.5 200 0.5 0 0",
				"item replace entity @p hotbar.0 with netherite_sword" + g, "item replace entity @p hotbar.1 with netherite_pickaxe" + g,
				"item replace entity @p hotbar.2 with netherite_axe" + g, "item replace entity @p hotbar.3 with diamond_sword" + g,
				"item replace entity @p hotbar.4 with diamond_pickaxe" + g, "item replace entity @p hotbar.5 with netherite_shovel" + g,
				"item replace entity @p hotbar.6 with iron_sword" + g, "item replace entity @p hotbar.7 with mace" + g,
				"item replace entity @p hotbar.8 with netherite_sword"}) command(c);
		String[] glints = {"", "Testo Christmas V1 Turquoise", "Testo Weihnachten V4 Beere", "Testo Onyx"};
		for (int n = 0; n < glints.length; n++) {
			String glint = glints[n];
			final int num = n;
			step("glint pack " + n, 5, () -> {
				PackMixerConfig.settings().dropLockIcon = false;
				mc.options.glintStrength().set(0.49);
				Map<String, String> sel = new LinkedHashMap<>();
				for (String c : new String[]{"swords", "axes", "pickaxes"}) sel.put(c, "Testo Weihnachten V4 Beere");
				if (!glint.isEmpty()) sel.put("enchant_glint", glint);
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("glint reload " + n, () -> mc.gui.overlay() == null, () -> { });
			for (int k = 0; k < 2; k++) {
				final boolean on = k == 1;
				step("glint show " + n + k, 70, () -> {
					mc.gui.setScreen(null);
					GlintSize.on = on;
					mc.player.getInventory().setSelectedSlot(0);
				});
				shot("glint_" + num + (on ? "_new" : "_old"));
			}
			step("glint menu " + n, 60, () -> {
				PackMixerScreen m = new PackMixerScreen(null);
				mc.gui.setScreen(m);
				m.testPreview();
			});
			step("glint menu wait " + n, 60, () -> { });
			shot("glint_menu_" + n);
			step("glint log " + n, 1, () -> PackMixerClient.LOGGER.info("autotest: GLINT {} factors {} {}", num, GlintSize.lastX, GlintSize.lastY));
		}
		for (int k = 0; k < 4; k++) { // the shockwave in the menu
			step("glint fx " + k, 13, () -> {
				PackMixerSettingsScreen.openDetail = true;
				PackMixerSettingsScreen.lastSelected = "hit_effects";
				if (!(mc.gui.screen() instanceof PackMixerSettingsScreen)) mc.gui.setScreen(new PackMixerSettingsScreen(null));
			});
			shot("glint_fx_" + k);
		}
		step("quit", 40, mc::stop);
	}

	private static void ringsTest(Minecraft mc) {
		for (String c : new String[]{"kill @e[type=!player]", "fill -12 199 -6 12 199 18 smooth_quartz", "fill 0 199 -6 12 199 18 deepslate_tiles",
				"fill -12 200 -6 12 215 18 air", "time set 6000", "gamerule advance_time false", "weather clear"}) command(c);
		step("rings hud", 20, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			PackMixerClient.LOGGER.info("autotest: RINGS soft shader {}", FxParticle.soft());
		});
		// normal view: 5 blocks in front, half on light and half on dark ground
		command("tp @p 0.5 200 0.5 0 25");
		int[] colors = {0xB48CFF, 0xFF3030, 0x30C8FF};
		int i = 0;
		for (String type : HitEffects.TYPES) {
			int c = colors[i++ % colors.length];
			step("rings " + type, 1, () -> {
				PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();
				fx.type = type;
				fx.color = c;
				HitEffects.play(fx, new net.minecraft.world.phys.Vec3(0.5, 200, 5.5), 1.0);
			});
			int[] waits = {2, 4, 4};
			for (int k = 0; k < waits.length; k++) {
				step("rings wait " + type + k, waits[k], () -> { });
				shot("r_" + type.toLowerCase() + "_" + (k + 1));
			}
			step("rings settle " + type, 30, () -> { });
		}
		// close up, looking down at the ground: here every step in the picture would show
		command("tp @p 0.5 202 3.5 0 60");
		for (String type : new String[]{"SHOCKWAVE", "NOVA", "SUPERNOVA", "LIGHTNING"}) {
			step("rings close " + type, 1, () -> {
				PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();
				fx.type = type;
				fx.color = 0xB48CFF;
				HitEffects.play(fx, new net.minecraft.world.phys.Vec3(0.5, 200, 5.5), 1.0);
			});
			step("rings close wait " + type, 4, () -> { });
			shot("r_close_" + type.toLowerCase() + "_1");
			step("rings close wait2 " + type, 6, () -> { });
			shot("r_close_" + type.toLowerCase() + "_2");
			step("rings close settle " + type, 30, () -> { });
		}
		// at night, where glows stand out most
		command("time set 18000");
		command("tp @p 0.5 200 0.5 0 25");
		for (String type : new String[]{"SHOCKWAVE", "SUPERNOVA"}) {
			step("rings night " + type, 1, () -> {
				PackMixerConfig.HitFx fx = new PackMixerConfig.HitFx();
				fx.type = type;
				fx.color = 0xB48CFF;
				HitEffects.play(fx, new net.minecraft.world.phys.Vec3(0.5, 200, 5.5), 1.0);
			});
			step("rings night wait " + type, 5, () -> { });
			shot("r_night_" + type.toLowerCase());
			step("rings night settle " + type, 30, () -> { });
		}
		step("quit", 40, mc::stop);
	}

	private static void anchorTest(Minecraft mc) {
		for (String c : new String[]{"kill @e[type=!player]", "fill -12 186 -6 12 199 18 air", "fill -8 186 -2 8 186 14 gold_block", "fill -8 187 -2 8 187 14 lava",
				"fill -8 186 -2 -8 194 14 glowstone", "fill 8 186 -2 8 194 14 glowstone", "fill -8 186 -2 8 194 -2 glowstone", "fill -8 186 14 8 194 14 glowstone",
				"fill -8 195 -2 8 198 14 stone", "fill -12 199 -6 12 199 18 air",
				"setblock 0 198 6 respawn_anchor[charges=4]", "setblock -3 198 6 respawn_anchor[charges=0]", "setblock 3 198 6 respawn_anchor[charges=2]",
				"setblock -3 198 9 obsidian", "setblock 3 198 9 glowstone", "setblock 0 199 10 respawn_anchor[charges=4]", "setblock 1 199 10 obsidian",
				"fillbiome -11 180 -11 11 235 20 minecraft:plains"}) command(c);
		step("anchor hud", 20, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		step("anchor glass pack", 2, () -> { // somebody's pack with a see-through anchor top (made for glass anchors)
			try {
				java.nio.file.Path root = PackMixerConfig.packsDir().resolve("Anker Glas Test"), tex = root.resolve("assets/minecraft/textures/block");
				java.nio.file.Files.createDirectories(tex);
				java.nio.file.Files.writeString(root.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"test\",\"min_format\":75,\"max_format\":75}}");
				for (String f : new String[]{"respawn_anchor_top", "respawn_anchor_top_off", "respawn_anchor_side4"}) {
					java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
					for (int y = 0; y < 16; y++)
						for (int x = 0; x < 16; x++) {
							boolean edge = x < 2 || y < 2 || x > 13 || y > 13;
							img.setRGB(x, y, edge ? 0xFF3A1A5A : f.endsWith("side4") ? 0xFF6A2AB0 : (x + y) % 4 == 0 ? 0x60D070FF : 0x00000000);
						}
					javax.imageio.ImageIO.write(img, "png", tex.resolve(f + ".png").toFile());
				}
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		String[][] mixes = {
				{"glas", "respawn_anchor=Anker Glas Test"},
				{"vanilla"},
				{"spieler", "respawn_anchor=Testo Christmas V1 Turquoise", "glowstone=Testo Christmas V1 Turquoise", "obsidian=Testo V1 Black"},
				{"v1_purple", "*=Testo V1 Purple"}, {"v2_mono", "*=Testo V2 Mono"}, {"v3_tide", "*=Testo V3 Tide"}, {"v4_meer", "*=Testo V4 Meer"},
				{"v5_nebula", "*=Testo V5 Nebula"}, {"x_beere", "*=Testo Weihnachten V4 Beere"}, {"doom", "*=Testo Doom"}, {"frostbite", "*=Testo Frostbite"}};
		for (String[] mix : mixes) {
			String tag = mix[0];
			step("anchor pack " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (int i = 1; i < mix.length; i++) {
					String[] kv = mix[i].split("=", 2);
					if (kv[0].equals("*")) for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, kv[1]);
					else sel.put(kv[0], kv[1]);
				}
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("anchor reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			step("anchor settle " + tag, 40, () -> { });
			step("anchor solid " + tag, 1, () -> { // every anchor texture in the mixed pack must be solid
				java.nio.file.Path tex = mc.getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME).resolve("assets/minecraft/textures/block");
				java.util.List<String> holes = new java.util.ArrayList<>();
				int n = 0;
				for (String f : new String[]{"respawn_anchor_top", "respawn_anchor_top_off", "respawn_anchor_bottom", "respawn_anchor_side0", "respawn_anchor_side4", "obsidian", "glowstone"}) {
					java.nio.file.Path file = tex.resolve(f + ".png");
					if (!java.nio.file.Files.isRegularFile(file)) continue;
					n++;
					try {
						if (!SolidTextures.opaque(java.nio.file.Files.readAllBytes(file))) holes.add(f);
					} catch (Exception e) {
						holes.add(f + " " + e);
					}
				}
				PackMixerClient.LOGGER.info("autotest: ANCHOR {} {} {} textures in the mix, see-through: {}", holes.isEmpty() ? "PASS" : "FAIL", tag, n, holes);
			});
			// {x, y, z, yaw, pitch, name}: straight down onto the anchor in the floor (close, standing on it, higher), at an angle, from the side
			double[][] views = {{0.5, 199.0, 6.5, 0, 90}, {0.5, 201.0, 6.5, 0, 90}, {0.5, 199.0, 4.2, 0, 62}, {-3.5, 199.0, 6.5, 0, 90}, {3.5, 199.4, 6.5, 0, 90},
					{0.5, 200.0, 7.0, 0, 75}, {0.5, 199.0, 13.5, 180, 30}};
			String[] names = {"oben_drauf", "oben_hoch", "schraeg", "leer_oben", "halb_oben", "frei_oben", "seite"};
			for (int v = 0; v < views.length; v++) {
				double[] w = views[v];
				String shotName = "a_" + tag + "_" + names[v];
				command(String.format(java.util.Locale.ROOT, "tp @p %.2f %.2f %.2f %.0f %.0f", w[0], w[1], w[2], w[3], w[4]));
				step("anchor view " + shotName, 14, () -> { });
				shot(shotName);
			}
			step("anchor third " + tag, 4, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			command("tp @p 0.5 199.0 8.6 180 70");
			step("anchor third view " + tag, 14, () -> { });
			shot("a_" + tag + "_f5");
			step("anchor first " + tag, 2, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
		step("anchor end", 2, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, false);
			PackMixerClient.LOGGER.info("autotest: ANCHOR finished");
		});
		step("anchor quit", 20, mc::stop);
	}

	private static void weatherTest(Minecraft mc) {
		command("kill @e[type=end_crystal]");
		command("fill -12 199 -6 12 199 18 grass_block");
		command("fill -4 200 9 -4 204 9 oak_log");
		command("fill -6 205 7 -2 207 11 oak_leaves");
		command("fill 5 200 12 5 202 12 oak_log");
		command("fill 4 203 11 6 204 13 oak_leaves");
		command("fillbiome -11 196 -11 11 235 13 minecraft:plains"); // rain, whatever the world has here
		// every live sky as you see it in the game (the domes): night, dusk and day, for faults (black or empty spots, edges, too bright)
		step("skies prepare", 2, () -> {
			de.testo.packmixer.phone.mc.HudHide.set(mc, true);
			mc.player.setYRot(0);
			mc.player.setXRot(-24);
			LiveSky.testSeconds = 17.2;
		});
		for (LiveSky.Spec sp : LiveSky.all()) {
			String tag = String.format("%02d", sp.index()) + "_" + sp.name().toLowerCase(java.util.Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replaceAll("[^a-z0-9]+", "_");
			command("time set 18000");
			step("sky " + tag + " night", 14, () -> LiveSky.select("Testo " + sp.name()));
			step("sky " + tag + " check", 1, () -> PackMixerClient.LOGGER.info("autotest: SKY {} {} active={}", LiveSky.active() ? "PASS" : "FAIL", sp.name(), LiveSky.active()));
			shot("s_" + tag + "_1nacht");
			command("time set 12900");
			step("sky " + tag + " dusk", 12, () -> { });
			shot("s_" + tag + "_2daemmerung");
			command("time set 6000");
			step("sky " + tag + " day", 12, () -> { });
			shot("s_" + tag + "_3tag");
			step("sky " + tag + " up", 8, () -> mc.player.setXRot(-80));
			shot("s_" + tag + "_4oben");
			step("sky " + tag + " back", 2, () -> mc.player.setXRot(-24));
		}
		step("skies done", 2, () -> LiveSky.testSeconds = -1);
		// a sky in motion (the clouds must glide, nothing may jump or flicker): V4 Pfirsich, ahead and overhead
		command("time set 6000");
		step("motion pfirsich", 40, () -> {
			LiveSky.select("Testo V4 Pfirsich");
			mc.player.setXRot(-24);
		});
		for (int i = 1; i <= 6; i++) {
			step("motion pfirsich ahead " + i, 8, () -> { });
			shot("m_pfirsich_vorne_" + i);
		}
		step("motion pfirsich up", 20, () -> mc.player.setXRot(-80));
		for (int i = 1; i <= 6; i++) {
			step("motion pfirsich up " + i, 8, () -> { });
			shot("m_pfirsich_oben_" + i);
		}
		step("motion done", 2, () -> mc.player.setXRot(-24));
		String[][] skies = {{"Testo V5 Singularität", "v5"}, {"Testo Sakura", "sakura"}, {"Testo Christmas", "christmas"},
				{"Testo Sunset", "sunset"}, {"Testo V3 Tide", "tide"}, {"Testo Doom", "doom"}};
		for (String[] sky : skies) {
			String name = sky[0], tag = sky[1];
			step("weather sky " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				sel.put("sky", name);
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("weather reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			command("weather rain");
			command("time set 6000");
			step("weather rain day " + tag, 140, () -> {
				de.testo.packmixer.phone.mc.HudHide.set(mc, true);
				mc.player.setYRot(0);
				mc.player.setXRot(-12);
			});
			step("weather check " + tag, 1, () -> {
				boolean rain = ourTexture(mc, SkyWeather.RAIN), snow = ourTexture(mc, SkyWeather.SNOW);
				PackMixerClient.LOGGER.info("autotest: WEATHER {} {} rain={} snow={} live={} mood={}", rain && snow ? "PASS" : "FAIL", tag, rain, snow,
						LiveSky.active(), SkyWeather.mood(mc, 1f - mc.level.getRainLevel(1f)));
			});
			shot("w_" + tag + "_regen_tag");
			command("time set 18000");
			step("weather rain night " + tag, 60, () -> { });
			shot("w_" + tag + "_regen_nacht");
			if (tag.equals("v5") || tag.equals("doom")) {
				command("weather thunder");
				step("weather thunder " + tag, 60, () -> SkyWeather.testMood = new org.joml.Vector3f(0.95f, 0f, 1f));
				shot("w_" + tag + "_blitz");
				step("weather real flash " + tag, 2, () -> {
					SkyWeather.testMood = null;
					flashSeen = 0;
				});
				command("summon lightning_bolt ~6 ~ ~14");
				for (int i = 0; i < 14; i++)
					step("weather flash poll " + tag + " " + i, 1, () -> {
						if (mc.level instanceof de.testo.packmixer.mixin.ClientLevelAccessor a) flashSeen = Math.max(flashSeen, a.testo$skyFlashTime());
					});
				step("weather flash log " + tag, 1, () -> PackMixerClient.LOGGER.info("autotest: WEATHER FLASH {} {} sky flash {}",
						flashSeen > 0 ? "PASS" : "FAIL", tag, flashSeen));
				command("weather rain");
			}
			// snow: the ground around you becomes a snowy biome
			command("fillbiome -11 196 -11 11 235 13 minecraft:snowy_plains");
			command("time set 6000");
			step("weather snow day " + tag, 100, () -> { });
			step("weather snow check " + tag, 1, () -> PackMixerClient.LOGGER.info("autotest: WEATHER SNOW {} {} mood={}",
					SkyWeather.mood(mc, 1f - mc.level.getRainLevel(1f)).y > 0.5f ? "PASS" : "FAIL", tag, SkyWeather.mood(mc, 1f - mc.level.getRainLevel(1f))));
			shot("w_" + tag + "_schnee_tag");
			command("time set 18000");
			step("weather snow night " + tag, 60, () -> { });
			shot("w_" + tag + "_schnee_nacht");
			command("fillbiome -11 196 -11 11 235 13 minecraft:plains");
			command("weather clear");
			step("weather clear " + tag, 20, () -> { });
		}
		// the same as before this version: normal rain, grey sky
		step("weather old way", 2, () -> {
			PackMixerConfig.settings().skyWeather = false;
			SkyWeather.markDirty();
		});
		command("weather rain");
		command("time set 6000");
		step("weather old rain", 140, () -> { });
		step("weather old check", 1, () -> PackMixerClient.LOGGER.info("autotest: WEATHER {} off: normal rain={}",
				!ourTexture(mc, SkyWeather.RAIN) && !SkyWeather.ours() ? "PASS" : "FAIL", !ourTexture(mc, SkyWeather.RAIN)));
		shot("w_vorher_regen_tag");
		step("weather on again", 30, () -> {
			PackMixerConfig.settings().skyWeather = true;
			SkyWeather.markDirty();
		});
		step("weather on check", 1, () -> PackMixerClient.LOGGER.info("autotest: WEATHER {} on again: ours={}",
				ourTexture(mc, SkyWeather.RAIN) ? "PASS" : "FAIL", ourTexture(mc, SkyWeather.RAIN)));
		// a sky that is not one of ours: the normal rain again
		step("weather no testo sky", 2, () -> {
			PackMixerConfig.saveSelection(new LinkedHashMap<>());
			PackBuilder.rebuildAndApply();
		});
		when("weather no testo reload", () -> mc.gui.overlay() == null, () -> { });
		step("weather no testo wait", 40, () -> { });
		step("weather no testo check", 1, () -> PackMixerClient.LOGGER.info("autotest: WEATHER {} no Testo sky: normal rain={}",
				!ourTexture(mc, SkyWeather.RAIN) ? "PASS" : "FAIL", !ourTexture(mc, SkyWeather.RAIN)));
		shot("w_ohne_testo_himmel_regen");
		command("weather clear");
		step("weather end", 1, () -> PackMixerClient.LOGGER.info("autotest: WEATHER finished"));
		step("weather quit", 20, mc::stop);
	}

	private static void snapRegression(Minecraft mc) {
		var phone = de.testo.packmixer.phone.mc.PhoneClient.get();
		var test = new de.testo.packmixer.phone.snap.SnapRun();
		step("snap server", 45, () -> test.start(phone.ui(), phone.service().snap));
		shot("snap_01_home");
		step("snap rear", 38, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CAMERA));
		shot("snap_02_rear");
		step("snap front", 34, () -> test.app.flip());
		shot("snap_03_front");
		double[] snapPos = new double[2];
        step("snap photo movement key", 13, () -> {
            snapPos[0]=mc.player.getX();snapPos[1]=mc.player.getZ();
            mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_W, 0, 0));
        });
        step("snap photo", 10, () -> {
            mc.options.keyUp.setDown(false);
            double distance=Math.hypot(mc.player.getX()-snapPos[0],mc.player.getZ()-snapPos[1]);
            if(mc.gui.screen()!=null||distance<.1||!test.session.free)throw new AssertionError("Snap photo movement "+distance);
            PackMixerClient.LOGGER.info("autotest: SNAP PHOTO MOVE PASS {}", distance);
            de.testo.packmixer.phone.mc.PhoneClient.cameraInput(0);
        });
		step("snap editor", 12, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.EDIT));
		shot("snap_04_editor");
		step("snap send photo", 40, () -> test.saveSend("Hier bin ich!"));
		step("snap verify photo", 2, () -> {
			if(!"photo".equals(test.status))throw new AssertionError("photo "+test.status);
		});
		step("snap back to world", 30, () -> {test.session.wide=true;test.session.resolution=1080;test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CAMERA);test.app.flip();});
		step("snap check landscape", 2, () -> {
            var photo=de.testo.packmixer.phone.ui.Photo.decode("qa",test.session.jpeg);
            if(photo==null||photo.width!=1920||photo.height!=1080)throw new IllegalStateException("Full HD");
            PackMixerClient.LOGGER.info("autotest: 1920x1080 capture PASS");
        });
        step("snap cancel", 8, () -> test.app.video(false));
        step("snap close", 4, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.HOME));
        step("snap reopen", 26, () -> {
            if(test.session.recorder.recording() || test.session.camera || test.session.jpeg!=null)throw new IllegalStateException("cancel");
            test.session.wide=false;test.session.resolution=720;
            test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CAMERA);
        });
        step("snap record", 22, () -> {test.app.selectVideo();test.app.cameraButton();});
		shot("snap_05_record");
		step("snap walk", 5, () -> {snapPos[0]=mc.player.getX();snapPos[1]=mc.player.getZ();});
        step("snap look", 12, () -> {
            if(mc.gui.screen()!=null||!test.session.recorder.recording())throw new IllegalStateException("Snap walk blocked");
            mc.player.setYRot(120);mc.options.keyUp.setDown(true);
        });
        shot("snap_05_walk");
		step("snap finish", 12, () -> {
            mc.options.keyUp.setDown(false);
            double distance=Math.hypot(mc.player.getX()-snapPos[0],mc.player.getZ()-snapPos[1]);
            if(distance<.1||!test.session.recorder.recording())throw new AssertionError("Snap video movement "+distance);
            PackMixerClient.LOGGER.info("autotest: SNAP VIDEO MOVE PASS {}", distance);
            de.testo.packmixer.phone.mc.PhoneClient.cameraInput(0);
        });
		step("snap play", 12, () -> test.app.play());
		shot("snap_06_play");
		step("snap send video", 40, () -> test.saveSend("Blick in die Welt"));
		step("snap verify video", 3, () -> {
			if(!"video".equals(test.status)||test.app.media.frames().size()<2 || test.session.library.size()!=2)
				{
                    PackMixerClient.LOGGER.error("Snap verification failed, status="+test.status+" frames="+test.app.media.frames().size()+" gallery="+test.session.library.size()+" transfer="+test.session.link.error);
                    throw new AssertionError("video");
                }
			PackMixerClient.LOGGER.info("autotest: SNAP PASS photo, video {} frames, two unique media",test.app.media.frames().size());
		});
		step("snap friends", 15, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.FRIENDS));
		shot("snap_07_friends");
		step("snap group", 15, () -> {
			var svc = phone.service();
			var luna = test.peerId();
			svc.snapContact(luna, "Luna");
			var user = svc.contacts().stream().filter(u -> u.uuid.equals(luna)).findFirst().orElseThrow();
			svc.createGroup("Snap Crew", java.util.List.of(user.id), r -> { });
			test.app.pickRecipients();
		});
		shot("snap_07b_gruppe");
		step("snap group pick", 8, () -> phone.ui().click(84, 94, 170, 340));
		step("snap group check", 2, () -> {
			if (!test.app.chosen().contains(test.peerId().toString())) throw new AssertionError("snap group " + test.app.chosen());
			PackMixerClient.LOGGER.info("autotest: SNAP GROUP PASS {} chosen", test.app.chosen().size());
		});
		shot("snap_07c_gruppe_gewaehlt");
		step("snap group done", 6, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.HOME));
		step("snap chat", 15, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.CHAT));
		shot("snap_08_chat");
		step("snap library", 18, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.GALLERY));
		shot("snap_09_gallery");
		step("snap settings", 13, () -> test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.SETTINGS));
		shot("snap_10_settings");
		for(int size:new int[]{1,2,4,0,3}){
			step("snap scale "+size,15,()->{mc.options.guiScale().set(size);mc.resizeGui();});
			shot("snap_scale_"+size);
		}
		step("snap light", 15, () -> {test.session.light=true;test.app.go(de.testo.packmixer.phone.ui.SnapApp.Page.HOME);});
        shot("snap_11_light");
        step("snap stop", 8, () -> {phone.ui().home();test.close();});
	}

	private static void phoneTest(Minecraft mc) {
		var pc = de.testo.packmixer.phone.mc.PhoneClient.get();
		step("phone cam", 5, () -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
		step("phone open", 40, pc::open);
		shot("phone_home");
		step("phone log", 2, () -> PackMixerClient.LOGGER.info("autotest: PHONE screen={} status={} number={}",
				mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(), pc.service().status(),
				pc.service().me() == null ? "-" : pc.service().me().formattedId()));
		String[] apps = {"contacts", "messages", "calls", "camera", "gallery", "settings"};
		for (String a : apps) {
			step("phone " + a, 15, () -> {
				var ui = pc.ui();
				ui.home();
				ui.open(switch (a) {
					case "contacts" -> de.testo.packmixer.phone.ui.Apps.contacts(ui);
					case "messages" -> de.testo.packmixer.phone.ui.Apps.messages(ui);
					case "calls" -> de.testo.packmixer.phone.ui.Apps.calls(ui);
					case "camera" -> de.testo.packmixer.phone.ui.Apps.camera(ui, 0);
					case "gallery" -> de.testo.packmixer.phone.ui.Apps.gallery(ui);
					default -> de.testo.packmixer.phone.ui.Apps.settings(ui);
				});
			});
			shot("phone_" + a);
		}
		step("phone home again", 10, () -> pc.ui().home());
		step("phone to game", 30, () -> mc.gui.setScreen(null)); // like a click next to the phone: it stays in the hand
		step("phone hand pose", 20, pc::testInHand);
		shot("phone_in_hand");
		step("phone banner", 12, pc::testBanner);
		shot("phone_banner");
		step("phone away", 30, pc::putAway);
		shot("phone_away");
		step("phone log2", 2, () -> PackMixerClient.LOGGER.info("autotest: PHONE after status={}", pc.service().status()));
	}

	record InvFrame(Screen screen, String name, java.util.List<InvSee.Row> rows, InvSeeLayout box) {}
	static InvFrame invFrame;

	private static void verifyInv(Minecraft mc, boolean own, int totems, int crystals, int apples) {
		String name = own ? mc.player.getGameProfile().name() : "TestPlayer";
		var frame = invFrame;
		var expected = java.util.List.of(totems, crystals, apples);
		if (frame == null || frame.screen != mc.gui.screen() || !name.equals(frame.name)
				|| !frame.rows.stream().map(InvSee.Row::count).toList().equals(expected)
				|| frame.box.x() < 0 || frame.box.y() < 0 || frame.box.x() + frame.box.pixelsWide() > mc.gui.screen().width
				|| frame.box.y() + frame.box.pixelsHigh() > mc.gui.screen().height)
			throw new AssertionError("Expected " + name + " " + expected + ", got " + frame);
		PackMixerClient.LOGGER.info("autotest: INV PASS gui={} name={} counts={} box={}",
				mc.getWindow().getGuiScale(), name, expected, frame.box);
	}

	private static net.minecraft.world.SimpleContainer invSeeFixture() {
		net.minecraft.world.SimpleContainer c = new net.minecraft.world.SimpleContainer(54);
		net.minecraft.world.item.Item[] row = {net.minecraft.world.item.Items.NETHERITE_SWORD, net.minecraft.world.item.Items.TOTEM_OF_UNDYING,
				net.minecraft.world.item.Items.NETHERITE_AXE, net.minecraft.world.item.Items.OBSIDIAN, net.minecraft.world.item.Items.END_CRYSTAL,
				net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE, net.minecraft.world.item.Items.ENDER_PEARL, net.minecraft.world.item.Items.COBWEB,
				net.minecraft.world.item.Items.EXPERIENCE_BOTTLE};
		int[] counts = {1, 1, 1, 63, 12, 16, 16, 64, 64};
		for (int i = 0; i < 9; i++) c.setItem(i, new net.minecraft.world.item.ItemStack(row[i], counts[i]));
		for (int i = 9; i < 36; i++) c.setItem(i, i % 3 == 0 ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) : net.minecraft.world.item.ItemStack.EMPTY);
		c.setItem(36, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_HELMET));
		c.setItem(37, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_CHESTPLATE));
		c.setItem(38, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_LEGGINGS));
		c.setItem(39, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_BOOTS));
		for (int i = 40; i < 54; i++) c.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BARRIER));
		return c;
	}

	private static void inventoryRegression(Minecraft mc) {
		step("inv defaults", 5, () -> {
			var cfg = PackMixerConfig.settings();
			cfg.invseeOverlay = cfg.invseeOwn = true;
			cfg.invseeScale = 1;
			cfg.invseeX = cfg.invseeY = -1;
			clearToasts(mc);
		});
		for (int scale : new int[]{1, 2, 3, 4, 0}) {
			step("gui " + scale, 4, () -> {
				mc.gui.setScreen(null);
				mc.options.guiScale().set(scale);
				mc.resizeGui();
			});
			step("server menu " + scale, 12, () -> {
				InvSee.onCommand("invsee TestPlayer");
				var menu = net.minecraft.world.inventory.ChestMenu.sixRows(99, mc.player.getInventory(), invSeeFixture());
				mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, mc.player.getInventory(),
						net.minecraft.network.chat.Component.literal("TestPlayer")));
			});
			step("check target", 1, () -> verifyInv(mc, false, 10, 12, 16));
			shot("inv_" + scale + "_1_fremd");
			step("close target", 2, () -> mc.gui.setScreen(null));
			step("own " + scale, 12, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
			step("check own", 1, () -> verifyInv(mc, true, 1, 32, 4));
			shot("inv_" + scale + "_2_eigen");
		}
		command("give @p end_crystal 16");
		command("item replace entity @p weapon.offhand with air");
		step("live changes", 18, () -> {});
		step("check live", 1, () -> verifyInv(mc, true, 0, 48, 4));
		shot("inv_0_3_live");
		step("reopen", 3, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(2);
			mc.resizeGui();
		});
		step("own after pending request", 12, () -> {
			InvSee.onCommand("invsee Missing");
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		step("check reopened", 2, () -> verifyInv(mc, true, 0, 48, 4));
		for (int direction : new int[]{1, -1}) {
			step("scroll over name", 6, () -> {
				var box = invFrame.box;
				var scroll = net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseScroll(mc.gui.screen()).invoker();
				if (!scroll.allowMouseScroll(mc.gui.screen(), box.x() + 2, box.y() + box.pixelsHigh(), 0, direction)
						|| scroll.allowMouseScroll(mc.gui.screen(), box.x() + 2, box.y() + 3, 0, direction))
					throw new AssertionError("wheel hit box");
			});
			step("verify scale", 1, () -> {
				float expected = direction == 1 ? 1.1f : 1f;
				if (Math.abs(invFrame.box.scale() - expected) > 0.001f) throw new AssertionError("wheel scaling");
				PackMixerClient.LOGGER.info("autotest: WHEEL PASS {}", expected);
			});
		}
		for (int size : new int[]{50, 100, 150, 200}) {
			step("list scale " + size, 10, () -> PackMixerConfig.settings().invseeScale = size / 100.0);
			step("check resized", 1, () -> verifyInv(mc, true, 0, 48, 4));
			shot("inv_groesse_" + size);
		}
		step("book", 12, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(4);
			mc.resizeGui();
			PackMixerConfig.settings().invseeScale = 1;
			mc.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, true);
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		step("check book", 1, () -> {
			verifyInv(mc, true, 0, 48, 4);
			var area = (de.testo.packmixer.mixin.ContainerScreenAccessor) mc.gui.screen();
			var box = invFrame.box;
			if (box.x() < area.packmixer$leftPos() + area.packmixer$imageWidth()
					&& box.x() + box.pixelsWide() > area.packmixer$leftPos() - 184)
				throw new AssertionError("recipe tabs overlap");
		});
		shot("inv_rezeptbuch");
		step("off", 8, () -> PackMixerConfig.settings().invseeOwn = false);
		step("check hidden", 1, () -> { if (invFrame != null) throw new AssertionError("still visible"); });
		shot("inv_eigen_aus");
		step("plain chest", 10, () -> {
			mc.gui.setScreen(null);
			mc.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
			PackMixerConfig.settings().invseeOwn = true;
			invFrame = null;
			var menu = net.minecraft.world.inventory.ChestMenu.sixRows(98, mc.player.getInventory(), invSeeFixture());
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, mc.player.getInventory(),
					net.minecraft.network.chat.Component.literal("Truhe")));
		});
		step("check ordinary chest", 1, () -> { if (invFrame != null) throw new AssertionError("chest overlay"); });
		shot("inv_truhe");
		step("settings list", 14, () -> {
			mc.gui.setScreen(null);
			PackMixerSettingsScreen.lastSelected = "invsee";
			PackMixerSettingsScreen.openDetail = true;
			try {
				mc.gui.setScreen(new PackMixerSettingsScreen(null));
			} finally {
				PackMixerSettingsScreen.openDetail = false;
			}
		});
		shot("inv_regler");
		for (int percent : new int[]{50, 150, 200, 100}) {
			step("preview slider " + percent, 8, () -> {
				var slider = mc.gui.screen().children().stream()
						.filter(net.minecraft.client.gui.components.AbstractSliderButton.class::isInstance)
						.map(net.minecraft.client.gui.components.AbstractSliderButton.class::cast).findFirst().orElseThrow();
				double x = slider.getX() + 4 + (slider.getWidth() - 8) * (percent - 50) / 150.0;
				var event = new net.minecraft.client.input.MouseButtonEvent(x, slider.getY() + 6, new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
				slider.mouseClicked(event, false);
				slider.mouseReleased(event);
				if (Math.round(PackMixerConfig.settings().invseeScale * 100) != percent)
					throw new AssertionError("InvSee preview slider " + percent);
			});
			shot("preview_" + percent);
		}
		step("version notes", 10, () -> mc.gui.setScreen(new ChangelogScreen(null, ChangelogScreen.modVersion())));
		shot("update_111");
		step("inv restore", 6, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		command("clear @p end_crystal 16");
		command("item replace entity @p weapon.offhand with totem_of_undying");
	}

	private static void invseeTest(Minecraft mc) {
		for (int scale : new int[]{2, 3, 0}) { // the list at the usual GUI sizes (0 = auto, here the biggest)
			step("invsee scale " + scale, 5, () -> {
				mc.options.guiScale().set(scale);
				mc.resizeGui();
			});
			step("invsee open " + scale, 25, () -> {
				InvSee.onCommand("invsee xyzoom");
				net.minecraft.world.inventory.ChestMenu menu = net.minecraft.world.inventory.ChestMenu.sixRows(99, mc.player.getInventory(), invSeeFixture());
				mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, mc.player.getInventory(), net.minecraft.network.chat.Component.literal("")));
			});
			shot("invsee_overlay_g" + scale);
		}
		step("invsee log", 1, () -> {
			if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs)
				for (InvSee.Row r : InvSee.rows(cs.getMenu())) PackMixerClient.LOGGER.info("autotest: INVSEE {} x{}", r.name().getString(), r.count());
		});
		step("invsee close", 140, () -> mc.gui.setScreen(null));
		step("invsee plain chest", 20, () -> {
			net.minecraft.world.inventory.ChestMenu menu = net.minecraft.world.inventory.ChestMenu.sixRows(98, mc.player.getInventory(), invSeeFixture());
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, mc.player.getInventory(), net.minecraft.network.chat.Component.literal("Truhe")));
		});
		shot("invsee_plain_chest");
		step("invsee page", 25, () -> {
			PackMixerSettingsScreen.lastSelected = "invsee";
			mc.gui.setScreen(new PackMixerSettingsScreen(null));
		});
		shot("page_invsee");
		step("invsee off", 2, () -> mc.gui.setScreen(null));
	}

	/** The V4 and Christmas V4 packs: sword in the hand, totem in the other, the hotbar, a crystal and a charged anchor. */
	private static void v4PackTest(Minecraft mc) {
		for (V1Packs.V1 v : V1Packs.PACKS) {
			if (!v.name().contains(" V4 ")) continue;
			String tag = v.name().replace("Testo Weihnachten V4 ", "x4_").replace("Testo V4 ", "v4_").toLowerCase().replace(' ', '_');
			step("v4 " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, v.name());
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("v4 reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			command("kill @e[type=end_crystal]");
			command("fill -12 199 -4 12 199 18 smooth_quartz");
			command("fill -12 200 -4 12 214 18 air");
			command("tp @p 0.5 200 0.5 0 0");
			command("clear @p");
			String[] bar = {"netherite_sword", "totem_of_undying", "ender_pearl", "golden_apple", "end_crystal", "obsidian", "respawn_anchor", "netherite_pickaxe", "bow"};
			for (int k = 0; k < bar.length; k++) command("item replace entity @p hotbar." + k + " with " + bar[k]);
			command("item replace entity @p weapon.offhand with totem_of_undying");
			command("setblock 0 200 4 obsidian");
			command("summon end_crystal 0.5 201 4.5 {ShowBottom:0b}");
			command("setblock 2 200 4 respawn_anchor[charges=4]");
			step("v4 look " + tag, 30, () -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.setYRot(8);
				mc.player.setXRot(18);
			});
			shot("v4_" + tag);
		}
		step("v4 back", 2, () -> {
			PackMixerConfig.saveSelection(new LinkedHashMap<>());
			PackBuilder.rebuildAndApply();
		});
		when("v4 back reload", () -> mc.gui.overlay() == null, () -> { });
		command("kill @e[type=end_crystal]");
	}

	/** Pets: each one next to you (its name above it), trotting after you, sitting when you stand still; the menu tab. */
	private static void petTest(Minecraft mc) {
		command("tp @p 50.5 200 5.5 0 10");
		step("pet clean", 4, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
			PackMixerConfig.settings().petNames.clear();
		});
		for (String id : Cosmetics.Slot.PET.items) {
			step("pet " + id, 30, () -> {
				mc.gui.setScreen(null);
				if (id.equals("pet_dog")) Pets.setName(id, "Bello");
				if (id.equals("pet_wolf")) Pets.setName(id, "Frosty");
				Cosmetics.Slot.PET.set(id);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			shot("pt_" + id);
			step("pet log " + id, 1, () -> PackMixerClient.LOGGER.info("autotest: PET {} {}", id, Pets.debug()));
			step("pet back " + id, 4, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			step("pet walk " + id, 16, () -> mc.options.keyUp.setDown(true));
			shot("ptw_" + id + "_walk");
			step("pet stop " + id, 2, () -> mc.options.keyUp.setDown(false));
			step("pet sit " + id, 75, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			shot("pts_" + id + "_sit");
			if (id.equals("pet_dog")) { // first person: turn and look at it (it stays where it is)
				step("pet look " + id, 12, () -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					double[] pp = Pets.ownPos();
					if (pp != null && mc.player != null) {
						double dx = pp[0] - mc.player.getX(), dz = pp[2] - mc.player.getZ();
						mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
						mc.player.setXRot(38.0F);
					}
				});
				shot("ptf_" + id);
			}
			command("tp @p 50.5 200 5.5 0 10");
		}
		step("pet menu", 30, () -> {
			Cosmetics.Slot.PET.set("pet_fox");
			Pets.setName("pet_fox", "Rusty");
			CosmeticsScreen.lastSlot = Cosmetics.Slot.PET;
			mc.gui.setScreen(new CosmeticsScreen(null));
		});
		shot("cos_menu_pet");
		step("pet off", 2, () -> {
			mc.gui.setScreen(null);
			Cosmetics.Slot.PET.set("");
			PackMixerConfig.settings().petNames.clear();
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	/** Leg accessories: each on the right thigh, close up, then walking and sneaking (must stay on the leg). */
	private static void legTest(Minecraft mc) {
		command("tp @p 50.5 200 5.5 0 10");
		step("leg clean", 4, () -> {
			for (Cosmetics.Slot sl : Cosmetics.Slot.values()) sl.set("");
		});
		for (String id : Cosmetics.Slot.LEG.items) {
			if (!CosModels.has(id)) continue;
			step("leg " + id, 12, () -> {
				Cosmetics.Slot.LEG.set(id);
				mc.gui.setScreen(new TestViewScreen(0, 90, 180, 270));
			});
			shot("lg_" + id);
			step("leg hold " + id, 14, () -> { });
			step("leg walk " + id, 10, () -> {
				mc.gui.setScreen(null);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				mc.options.keyUp.setDown(true);
			});
			shot("lgw_" + id + "_walk");
			step("leg hold walk " + id, 14, () -> { });
			step("leg stop " + id, 6, () -> mc.options.keyUp.setDown(false));
			command("tp @p 50.5 200 5.5 0 10");
		}
		// the new hats and face pieces in the world, with their particles (front view)
		command("tp @p 50.5 200 5.5 180 10");
		for (String id : new java.util.ArrayList<String>() {{
			for (String h : Cosmetics.Slot.HEAD.items) if (h.startsWith("hat_")) add(h);
			for (String f : Cosmetics.Slot.FACE.items) if (f.startsWith("face_")) add(f);
		}}) {
			step("hw " + id, 16, () -> {
				mc.gui.setScreen(null);
				Cosmetics.Slot.LEG.set("");
				Cosmetics.Slot.HEAD.set(id.startsWith("hat_") ? id : "");
				Cosmetics.Slot.FACE.set(id.startsWith("face_") ? id : "");
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			shot("hw_" + id);
		}
		step("hw off", 2, () -> {
			Cosmetics.Slot.HEAD.set("");
			Cosmetics.Slot.FACE.set("");
		});
		step("leg off", 2, () -> {
			Cosmetics.Slot.LEG.set("");
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	/** The anime-inspired effects: standing (from behind and in front) and sprinting, so they stay around you. */
	private static void animeFxTest(Minecraft mc) {
		for (String fx : new String[]{"fx_red_rings", "fx_heavenly", "fx_fire_aura", "fx_ice_aura", "fx_wind_aura", "fx_blood_aura", "fx_gravity", "fx_star_aura", "fx_waves", "fx_sakura", "fx_chains", "fx_cursed_chains", "fx_spirit", "fx_shadow", "fx_energy_rings", "fx_dragon_aura", "fx_rising_cubes"}) {
			command("tp @p 50.5 200 5.5 0 15");
			step("afx " + fx, 40, () -> {
				mc.gui.setScreen(null);
				Cosmetics.Slot.EFFECT.set(fx);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			shot("afx_" + fx);
			command("time set 18000");
			step("afx night " + fx, 12, () -> { });
			shot("afx_" + fx + "_night");
			command("time set 6000");
			step("afx hold " + fx, 10, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			step("afx run " + fx, 14, () -> {
				mc.options.keyUp.setDown(true);
				mc.options.keySprint.setDown(true);
			});
			shot("afx_" + fx + "_run");
			step("afx stop " + fx, 10, () -> {
				mc.options.keyUp.setDown(false);
				mc.options.keySprint.setDown(false);
			});
		}
		step("afx off", 2, () -> Cosmetics.Slot.EFFECT.set(""));
	}

	/** Menu performance: frame times while switching, scrolling and moving the mouse fast. */
	private static void perfTour(Minecraft mc) {
		step("perf open", 60, () -> mc.gui.setScreen(new PackMixerScreen(null)));
		step("perf idle", 1, () -> FrameStats.start("pack menu idle"));
		step("perf idle end", 60, () -> { });
		step("perf idle stop", 1, FrameStats::stop);
		step("perf cats start", 1, () -> FrameStats.start("pack menu fast category switching"));
		for (int r = 0; r < 3; r++)
			for (int i = 0; i < 26; i++) {
				int index = i;
				step("perf cat " + i, 2, () -> {
					if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect(index % s.categoryCount());
				});
			}
		step("perf cats stop", 1, FrameStats::stop);
		step("perf scroll start", 1, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect(1);
			FrameStats.start("pack menu fast scrolling");
		});
		for (int i = 0; i < 80; i++) {
			int k = i;
			step("perf scroll " + i, 1, () -> {
				if (mc.gui.screen() != null) mc.gui.screen().mouseScrolled(mc.gui.screen().width / 2.0, mc.gui.screen().height / 2.0, 0, (k / 10) % 2 == 0 ? -1 : 1);
			});
		}
		step("perf scroll stop", 1, FrameStats::stop);
		step("perf mouse start", 1, () -> FrameStats.start("pack menu fast mouse movement"));
		for (int i = 0; i < 100; i++) {
			int k = i;
			step("perf mouse " + i, 1, () -> {
				if (mc.gui.screen() == null) return;
				double w = mc.gui.screen().width, h = mc.gui.screen().height;
				double t = k * 0.37;
				cursor(mc, w / 2 + Math.cos(t) * w * 0.4, h / 2 + Math.sin(t * 1.3) * h * 0.35);
			});
		}
		step("perf mouse stop", 1, FrameStats::stop);
		step("perf settings start", 1, () -> FrameStats.start("settings fast switching"));
		String[] entries = {"item_position", "glint", "durability", "zoom", "fullbright", "weather", "particles", "low_fire", "badges",
				"low_shield", "crystal_fx", "tt", "packmixer", "background", "profiles"};
		for (int r = 0; r < 3; r++)
			for (String e : entries)
				step("perf settings " + e, 2, () -> {
					PackMixerSettingsScreen.lastSelected = e;
					mc.gui.setScreen(new PackMixerSettingsScreen(null));
				});
		step("perf settings stop", 1, FrameStats::stop);
		step("perf cosm start", 1, () -> FrameStats.start("cosmetics fast tab switching"));
		for (int r = 0; r < 4; r++)
			for (Cosmetics.Slot slot : Cosmetics.Slot.values())
				step("perf cosm " + slot, 3, () -> {
					CosmeticsScreen.lastSlot = slot;
					mc.gui.setScreen(new CosmeticsScreen(null));
				});
		step("perf cosm stop", 1, FrameStats::stop);
		step("perf close", 10, () -> mc.gui.setScreen(null));
	}

	private static void plan(Minecraft mc) {
		when("game ready", () -> mc.gui.overlay() == null && mc.gui.screen() != null
				&& PackMixerConfig.settings().builtinPacksVersion >= BuiltinPacks.VERSION, () -> { });
		if ("packs".equals(System.getProperty("testohd.look")) || "vpacks".equals(System.getProperty("testohd.look")) || "previews".equals(System.getProperty("testohd.look"))) {
			when("packs generated", () -> !BuiltinPacks.generating, () -> packTest(mc));
			return;
		}
		if ("trailer".equals(System.getProperty("testohd.look"))) { // only the trailer and the news, in German, then in a small window
			step("trailer language", 10, () -> {
				mc.options.guiScale().set(3);
				mc.resizeGui();
				mc.getLanguageManager().setSelected("de_de");
				mc.options.languageCode = "de_de";
				mc.reloadResourcePacks();
			});
			when("trailer ready", () -> mc.gui.overlay() == null, () -> { });
			titleSteps(mc);
			for (int sc : new int[]{2, 4}) {
				step("news scale " + sc, 20, () -> {
					mc.options.guiScale().set(sc);
					mc.resizeGui();
					mc.gui.setScreen(new ChangelogScreen(null, "1.2"));
				});
				shot("news_scale" + sc);
			}
			step("small version", 5, () -> {
				PackMixerClient.LOGGER.info("autotest: NEWS 1.2 to 1.2.1: {} (want 0), 1.1.8 to 1.2.1: {} (want 9), fresh 1.2.1: {} (want 9)", TrailerScreen.news("1.2.1", "1.2").size(),
						TrailerScreen.news("1.2.1", "1.1.8").size(), TrailerScreen.news("1.2.1", null).size());
				mc.gui.setScreen(new ChangelogScreen(null, "1.2.1"));
			});
			shot("news_121");
			step("news end", 20, () -> {
				if (mc.gui.screen() instanceof ChangelogScreen c) c.testScroll();
			});
			shot("news_121_end");
			step("trailer quit", 5, mc::stop);
			return;
		}
		if ("promo".equals(System.getProperty("testohd.look")) || "fps".equals(System.getProperty("testohd.look")) || "hub".equals(System.getProperty("testohd.look")) || "effects".equals(System.getProperty("testohd.look")) || "crosshair".equals(System.getProperty("testohd.look")) || "opt".equals(System.getProperty("testohd.look")) || "zenith".equals(System.getProperty("testohd.look")) || "skypics".equals(System.getProperty("testohd.look")) || "own".equals(System.getProperty("testohd.look"))) {
			step("letters", 1, () -> { // characters that the menu's font does not have, and colour codes
				StringBuilder b = new StringBuilder(), all = new StringBuilder();
				Component c = UiKit.styled(Component.literal("\u00a7cRot \u2605 \u4f60\u597d \u00a7r\u00c4pfel \u2192 ok").append(Component.literal(" Ende\u2713").withStyle(net.minecraft.ChatFormatting.GOLD)));
				c.visit((st, t) -> {
					all.append(t);
					b.append('[').append(t).append('|').append(net.minecraft.network.chat.FontDescription.DEFAULT.equals(st.getFont()) ? "minecraft" : "menu").append('|').append(st.getColor()).append(']');
					return java.util.Optional.empty();
				}, net.minecraft.network.chat.Style.EMPTY);
				PackMixerClient.LOGGER.info("autotest: LETTERS {} width {} text kept {}", b, Minecraft.getInstance().font.width(c), all.toString().equals("Rot \u2605 \u4f60\u597d \u00c4pfel \u2192 ok Ende\u2713"));
			});
			hubTest(mc);
			return;
		}
		if (Boolean.getBoolean("testohd.look") || "weather".equals(System.getProperty("testohd.look")) || "anchor".equals(System.getProperty("testohd.look")) || "rings".equals(System.getProperty("testohd.look")) || "glint".equals(System.getProperty("testohd.look")) || "shock".equals(System.getProperty("testohd.look"))) {
			lookTest(mc);
			return;
		}
		if (QUICK && (Boolean.getBoolean("testohd.phoneTest") || String.valueOf(System.getenv("GITHUB_REF_NAME")).startsWith("test/handy"))) {
			phoneRegression(mc);
			return;
		}
		titleSteps(mc);
		PackMixerSettingsScreen.openDetail = true; // the tests open the mods' pages directly
		// the new Mods start page: every tab as a grid of cards, then one mod page with the icy look
		for (String t : new String[]{"items", "pvp", "screen", "menu"}) {
			step("mods grid " + t, 20, () -> {
				PackMixerSettingsScreen.openDetail = false;
				PackMixerSettingsScreen.lastTabForTest(t);
				mc.gui.setScreen(new PackMixerSettingsScreen(null));
			});
			shot("mods_grid_" + t);
		}
		// the trailer, at a few moments
		step("trailer open", 10, () -> {
			TrailerScreen.testTime = 0.5f;
			mc.gui.setScreen(new TrailerScreen(null, "1.16.5", "1.16.3"));
		});
		for (float tt : new float[]{1.6f, 4.4f, 8.6f, 12.0f, 16.4f, 18.6f, 21.0f, 24.8f, 32.0f}) {
			step("trailer " + tt, 8, () -> TrailerScreen.testTime = tt);
			shot("trailer_" + String.format(java.util.Locale.ROOT, "%04.1f", tt));
		}
		step("trailer music", 8, () -> { // the 1.16.6 trailer: its scene for the new trailer
			TrailerScreen.testTime = 8.0f;
			mc.gui.setScreen(new TrailerScreen(null, "1.16.6", "1.16.5"));
		});
		shot("trailer_music");
		step("trailer done", 2, () -> TrailerScreen.testTime = -1);
		step("mods grid done", 2, () -> {
			PackMixerSettingsScreen.openDetail = true;
			mc.gui.setScreen(null);
		});
		for (int scale : new int[]{2, 3, 4}) {
			step("gui scale " + scale, 5, () -> {
				mc.options.guiScale().set(scale);
				mc.resizeGui();
			});
			step("open menu", 30, () -> mc.gui.setScreen(new PackMixerScreen(null)));
			int n = PackMixerConfig.loadCategories().size();
			for (int i = 0; i < n; i++) {
				int index = i;
				step("category " + i, 25, () -> {
					if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect(index);
				});
				shot("menu_s" + scale + "_" + String.format("%02d", i));
				if (scale != 3) break; // all categories once, the other scales only the first one
			}
			for (String entry : new String[]{"item_position", "durability", "dropped_loot", "drop_protection", "hit_effects", "totem_pop", "low_shield", "zoom", "packmixer", "background"}) {
				step("settings " + entry, 20, () -> {
					PackMixerSettingsScreen.lastSelected = entry;
					mc.gui.setScreen(new PackMixerSettingsScreen(null));
				});
				shot("settings_s" + scale + "_" + entry);
				if (entry.equals("background") && scale == 3) {
					step("bg sunset", 10, () -> {
						PackMixerConfig.settings().menuBackground = "aurora";
						mc.gui.setScreen(new PackMixerScreen(null));
					});
					shot("bg_aurora_menu");
					step("bg back", 2, () -> PackMixerConfig.settings().menuBackground = "purple");
				}
				if (scale != 3) break;
			}
			if (scale == 3) {
				step("changelog", 20, () -> mc.gui.setScreen(new ChangelogScreen(null, "1.6.0")));
				shot("changelog_s3");
			}
			for (Cosmetics.Slot slot : Cosmetics.Slot.values()) {
				step("cosmetics " + slot, 20, () -> {
					CosmeticsScreen.lastSlot = slot;
					mc.gui.setScreen(new CosmeticsScreen(null));
				});
				shot("cosmetics_s" + scale + "_" + slot.name().toLowerCase());
				if (scale != 3) break;
			}
		}
		// ---- in a world: one built-in pack for everything + cosmetics
		step("gui scale back", 5, () -> {
			mc.options.guiScale().set(0);
			mc.resizeGui();
			mc.gui.setScreen(null);
		});
		step("select pack", 5, () -> {
			Map<String, String> sel = new LinkedHashMap<>();
			for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, c.id.equals("sky") ? "Testo Sunset"
					: c.id.equals("mace") || c.id.equals("spear") || c.id.equals("armor") ? "Testo Onyx" : "Testo Midnight");
			PackMixerConfig.saveSelection(sel);
			PackBuilder.rebuildAndApply();
		});
		when("reload done", () -> mc.gui.overlay() == null, () -> { });
		step("create world", 40, () -> CreateWorldScreen.openFresh(mc, () -> { }));
		when("create screen", () -> mc.gui.screen() instanceof CreateWorldScreen, () -> {
			try {
				var m = CreateWorldScreen.class.getDeclaredMethod("onCreate");
				m.setAccessible(true);
				m.invoke(mc.gui.screen());
			} catch (Exception e) {
				PackMixerClient.LOGGER.error("autotest: could not create world", e);
			}
		});
		when("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null, () -> {
			mc.options.renderDistance().set(4);
			Cosmetics.Slot.HEAD.set("crown");
			Cosmetics.Slot.BACK.set("phoenix_wings");
			Cosmetics.Slot.EFFECT.set("fx_heavenly");
		});
		step("settle", QUICK ? 60 : 200, () -> { });
		if (QUICK) {
			basicTotems();
			glideTest(mc);
			resetTest(mc);
			cosMenu(mc);
			hoverZoom(mc);
			trailerSkip(mc);
			cosmetics3d(mc);
			cobwebTest(mc);
			crystalGlowTest(mc);
			popChamsXmasTest(mc);
			doomSkyTest(mc);
			studioTest(mc);
			v4PackTest(mc);
			invseeTest(mc);
			phoneTest(mc);
			hitColorsTest(mc);
			step("quit", 40, mc::stop);
			return;
		}
		perfTour(mc);
		// regression: left click on a pack card must choose it (a player could only add favourites)
		step("click test open", 20, () -> {
			mc.gui.setScreen(new PackMixerScreen(null));
		});
		step("click test cat", 20, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testSelect(2);
		});
		step("click left", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) PackMixerClient.LOGGER.info("autotest: LEFT {}", s.testClick(2, 0));
		});
		step("click right", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) PackMixerClient.LOGGER.info("autotest: RIGHT {}", s.testClick(3, 1));
		});
		shot("click_test");
		step("click close", 5, () -> mc.gui.setScreen(null));
		// regression: switching whole packs (White -> Purple crashed for a player)
		for (String pk : new String[]{"Testo V1 White", "Testo V1 Purple", "Testo V1 White", "Testo V1 Purple"}) {
			step("switch " + pk, 5, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, pk);
				PackMixerConfig.saveSelection(sel);
				mc.gui.setScreen(new PackMixerScreen(null));
			});
			step("close " + pk, 10, () -> {
				if (mc.gui.screen() instanceof PackMixerScreen s) s.testApply();
			});
			when("reloaded " + pk, () -> mc.gui.overlay() == null, () -> { });
			step("look " + pk, 60, () -> { });
			shot("switch_" + pk.replace(" ", "_"));
		}
		// ---- new cosmetics: wings from fixed angles (with chestplate), capes, emotes, auras, low shield
		command("item replace entity @p armor.chest with netherite_chestplate");
		for (String wing : new String[]{"thunder_wings", "galaxy_wings", "toxic_wings", "holo_wings", "angel_wings"}) {
			step("wear " + wing, 10, () -> {
				Cosmetics.Slot.HEAD.set("");
				Cosmetics.Slot.CAPE.set("");
				Cosmetics.Slot.EFFECT.set("");
				Cosmetics.Slot.BACK.set(wing);
				mc.gui.setScreen(new TestViewScreen(0, 60, 120, 180));
			});
			shot("views_" + wing);
		}
		for (String cape : Cosmetics.Slot.CAPE.items) {
			step("wear " + cape, 10, () -> {
				Cosmetics.Slot.BACK.set("");
				Cosmetics.Slot.CAPE.set(cape);
				mc.gui.setScreen(new TestViewScreen(0, 60, 120, 180));
			});
			step("cape load " + cape, 10, () -> { });
			shot("views_" + cape);
		}
		for (String hat : new String[]{"space_helmet", "dragon_horns", "fox_beanie", "propeller_cap", "cowboy_hat", "chef_hat"}) {
			step("wear " + hat, 10, () -> {
				Cosmetics.Slot.CAPE.set("");
				Cosmetics.Slot.HEAD.set(hat);
				Cosmetics.Slot.FACE.set(hat.equals("space_helmet") ? "" : "neon_visor");
				mc.gui.setScreen(new TestViewScreen(0, 45, 90, 180));
			});
			shot("views_" + hat);
		}
		step("hats off", 2, () -> {
			Cosmetics.Slot.HEAD.set("");
			Cosmetics.Slot.FACE.set("");
		});
		step("cape + wings", 10, () -> {
			Cosmetics.Slot.CAPE.set("cape_galaxy");
			Cosmetics.Slot.BACK.set("galaxy_wings");
			mc.gui.setScreen(new TestViewScreen(0, 60, 120, 180));
		});
		shot("views_cape_wings");
		command("item replace entity @p armor.head with diamond_helmet");
		for (String hat : new String[]{"cowboy_hat", "crown", "cat_ears"}) {
			step("helmet + " + hat, 10, () -> {
				Cosmetics.Slot.BACK.set("");
				Cosmetics.Slot.HEAD.set(hat);
				Cosmetics.Slot.FACE.set("neon_visor");
				mc.gui.setScreen(new TestViewScreen(0, 45, 90, 180));
			});
			shot("views_helmet_" + hat);
		}
		command("item replace entity @p armor.head with air");
		step("helmet hats off", 2, () -> {
			Cosmetics.Slot.HEAD.set("");
			Cosmetics.Slot.FACE.set("");
		});
		step("emotes start", 5, () -> {
			Cosmetics.Slot.BACK.set("");
			Cosmetics.Slot.CAPE.set("cape_rainbow");
			mc.gui.setScreen(new EmoteWheelScreen());
		});
		shot("emote_wheel");
		for (int pg = 1; pg < 4; pg++) {
			int page = pg;
			step("emote wheel page " + page, 30, () -> {
				EmoteWheelScreen.testPage(page);
				mc.gui.setScreen(new EmoteWheelScreen());
			});
			shot("emote_wheel_" + (page + 1));
		}
		for (Emotes.Emote e : Emotes.ALL) {
			step("emote " + e.id(), 2, () -> {
				mc.gui.setScreen(null);
				Emotes.play(e.id());
			});
			step("emote view " + e.id(), e.id().equals("basketball") ? 12 : e.id().equals("faint") || e.id().equals("ascend") ? 40 : 14, () -> mc.gui.setScreen(new TestViewScreen(0, 30, 90)));
			shot("emote_" + e.id());
			if (e.id().equals("basketball")) {
				step("basketball throw", 24, () -> { });
				shot("emote_basketball_throw");
			}
		}
		step("tab list", 10, () -> {
			mc.gui.setScreen(null);
			mc.options.keyPlayerList.setDown(true);
		});
		shot("badge_tab");
		step("tab list off", 2, () -> mc.options.keyPlayerList.setDown(false));
		step("emote football ingame", 5, () -> {
			mc.gui.setScreen(null);
			Emotes.play("football");
		});
		step("emote football wait", 25, () -> { });
		shot("emote_ingame_football");
		step("emote ingame", 5, () -> {
			mc.gui.setScreen(null);
			Emotes.play("dance");
		});
		step("emote ingame wait", 30, () -> { });
		shot("emote_ingame_dance");
		// open platform high up, so the effects are not hidden by trees / grass
		command("fill ~-8 199 ~-8 ~8 199 ~8 white_concrete");
		command("tp @p ~ 200 ~");
		step("aura void", 60, () -> {
			mc.gui.setScreen(null);
			Cosmetics.Slot.EFFECT.set("fx_shadow");
			Cosmetics.Slot.CAPE.set("");
			mc.player.setXRot(15);
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		shot("aura_void");
		// every effect (custom glowing pieces, never inside the body)
		for (String fx : Cosmetics.Slot.EFFECT.items) {
			if (fx.equals("fx_shadow")) continue;
			step("aura " + fx, 50, () -> Cosmetics.Slot.EFFECT.set(fx));
			shot("aura_" + fx);
		}
		step("aura front", 30, () -> {
			Cosmetics.Slot.EFFECT.set("fx_fire_aura");
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		});
		shot("aura_front_flames");
		step("aura front dragon", 40, () -> Cosmetics.Slot.EFFECT.set("fx_dragon_aura"));
		shot("aura_front_dragon");
		// sprinting: the effects and the wings must move along with you and stay clear of the swinging arms
		command("tp @p ~ ~ ~7 180 10");
		step("run setup", 10, () -> {
			Cosmetics.Slot.EFFECT.set("fx_fire_aura");
			Cosmetics.Slot.BACK.set("angel_wings");
			Cosmetics.Slot.HEAD.set("crown");
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		step("run", 9, () -> {
			mc.options.keyUp.setDown(true);
			mc.options.keySprint.setDown(true);
		});
		shot("run_back");
		step("run front", 2, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		shot("run_front");
		step("run stop", 10, () -> {
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			Cosmetics.Slot.BACK.set("");
			Cosmetics.Slot.HEAD.set("");
		});
		// hats and glasses close up: sitting on the skin's outer layer, never inside it
		for (String hat : Cosmetics.Slot.HEAD.items) {
			step("close " + hat, 6, () -> {
				Cosmetics.Slot.EFFECT.set("");
				Cosmetics.Slot.FACE.set("");
				Cosmetics.Slot.HEAD.set(hat);
				mc.gui.setScreen(new TestViewScreen(true, 0, 45, 90, 180));
			});
			shot("head_" + hat);
		}
		for (String face : Cosmetics.Slot.FACE.items) {
			step("close " + face, 6, () -> {
				Cosmetics.Slot.HEAD.set("");
				Cosmetics.Slot.FACE.set(face);
				mc.gui.setScreen(new TestViewScreen(true, 0, 35, 90, 145));
			});
			shot("head_" + face);
		}
		step("close backpack", 6, () -> {
			Cosmetics.Slot.FACE.set("");
			Cosmetics.Slot.BACK.set("backpack");
			mc.gui.setScreen(new TestViewScreen(0, 90, 135, 180));
		});
		shot("views_backpack");
		step("close done", 2, () -> {
			Cosmetics.Slot.BACK.set("");
			mc.gui.setScreen(null);
		});
		command("item replace entity @p weapon.offhand with shield");
		step("low shield off", 20, () -> {
			Cosmetics.Slot.EFFECT.set("");
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setXRot(0);
			PackMixerConfig.settings().lowShield = false;
		});
		shot("lowshield_off");
		step("low shield on", 10, () -> PackMixerConfig.settings().lowShield = true);
		shot("lowshield_on");
		step("low shield reset", 2, () -> {
			PackMixerConfig.settings().lowShield = false;
			Cosmetics.Slot.CAPE.set("");
		});
		// ---- durability protection: rules, then really mining with an almost broken pickaxe
		step("durability rules", 2, () -> {
			PackMixerConfig.Settings st = PackMixerConfig.settings();
			net.minecraft.world.item.ItemStack p = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
			int max = p.getMaxDamage();
			StringBuilder r = new StringBuilder();
			java.util.function.BiConsumer<String, Boolean> ok = (name, cond) -> r.append(name).append(cond ? "=ok " : "=FAIL ");
			st.durabilityActive = true; st.durabilityLimitType = "PERCENTAGE"; st.durabilityMinPercent = 10; st.durabilityMinDurability = 30;
			st.durabilityIgnoreUnenchanted = false; st.durabilityWhitelist = false; st.durabilityIgnoredItems = new java.util.ArrayList<>();
			p.setDamageValue(max - 11);
			ok.accept("pct_low", DurabilityGuard.blocked(p));
			p.setDamageValue(max / 2);
			ok.accept("pct_high", !DurabilityGuard.blocked(p));
			st.durabilityLimitType = "DURABILITY";
			p.setDamageValue(max - 20);
			ok.accept("dur_low", DurabilityGuard.blocked(p));
			p.setDamageValue(max - 100);
			ok.accept("dur_high", !DurabilityGuard.blocked(p));
			st.durabilityLimitType = "BOTH";
			st.durabilityMinDurability = 200;
			ok.accept("both", DurabilityGuard.blocked(p)); // 100 left: % fine, durability too low
			st.durabilityMinDurability = 30;
			st.durabilityLimitType = "PERCENTAGE";
			p.setDamageValue(max - 11);
			st.durabilityIgnoredItems = java.util.List.of("minecraft:diamond_*");
			ok.accept("ignored_wildcard", !DurabilityGuard.blocked(p));
			st.durabilityWhitelist = true;
			ok.accept("whitelist_listed", DurabilityGuard.blocked(p));
			st.durabilityIgnoredItems = java.util.List.of("netherite_*");
			ok.accept("whitelist_unlisted", !DurabilityGuard.blocked(p));
			st.durabilityWhitelist = false;
			st.durabilityIgnoredItems = new java.util.ArrayList<>();
			st.durabilityIgnoreUnenchanted = true;
			ok.accept("ignore_unenchanted", !DurabilityGuard.blocked(p));
			st.durabilityIgnoreUnenchanted = false;
			st.durabilityActive = false;
			ok.accept("inactive", !DurabilityGuard.blocked(p));
			st.durabilityActive = true;
			ok.accept("not_damageable", !DurabilityGuard.blocked(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE)));
			PackMixerClient.LOGGER.info("autotest: DURA rules {}", r);
		});
		command("gamemode survival");
		command("setblock ~ ~ ~2 stone");
		command("item replace entity @p weapon.mainhand with diamond_pickaxe[damage=1550]");
		step("dura aim", 20, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(0);
			mc.player.setXRot(24);
		});
		step("dura mine worn", 60, () -> mc.options.keyAttack.setDown(true));
		step("dura check worn", 2, () -> {
			mc.options.keyAttack.setDown(false);
			var pos = mc.player.blockPosition().offset(0, 0, 2);
			PackMixerClient.LOGGER.info("autotest: DURA worn pickaxe: block still there={} damage={}",
					!mc.level.getBlockState(pos).isAir(), mc.player.getMainHandItem().getDamageValue());
		});
		shot("durability_blocked");
		command("item replace entity @p weapon.mainhand with diamond_pickaxe");
		step("dura mine new", 60, () -> mc.options.keyAttack.setDown(true));
		step("dura check new", 2, () -> {
			mc.options.keyAttack.setDown(false);
			var pos = mc.player.blockPosition().offset(0, 0, 2);
			PackMixerClient.LOGGER.info("autotest: DURA new pickaxe: block broken={}", mc.level.getBlockState(pos).isAir());
		});
		command("gamemode creative");
		command("item replace entity @p weapon.mainhand with air");
		newFeatures(mc);
		skyPackTest(mc);
		// sky by day, looking at a corner of the sky box (seams between the faces)
		command("time set 6000");
		command("weather clear");
		step("sky corner", 40, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setYRot(45);
			mc.player.setXRot(-35);
		});
		shot("sky_day_corner");
		step("sky up", 20, () -> mc.player.setXRot(-89));
		shot("sky_day_up");
		// live cosmetics: a line sent by "another player" must arrive without relog
		final java.util.UUID fake = java.util.UUID.randomUUID();
		final long[] sentAt = {0};
		step("cosm live send", 200, () -> {
			sentAt[0] = System.currentTimeMillis();
			new Thread(() -> {
				try {
					java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(
							java.net.URI.create("https://ntfy.sh/testohd-styles-cosmetics-7f3k9q")).POST(
							java.net.http.HttpRequest.BodyPublishers.ofString("ts1;" + fake + ";crown;;;")).build(),
							java.net.http.HttpResponse.BodyHandlers.discarding());
				} catch (Exception e) {
					PackMixerClient.LOGGER.info("autotest: COSMLIVE send failed {}", e.toString());
				}
			}).start();
		});
		step("cosm live check", 5, () -> {
			PackMixerClient.LOGGER.info("autotest: COSMLIVE received={} after<={}ms", CosmeticSync.get(fake).head(),
					System.currentTimeMillis() - sentAt[0]);
			new Thread(() -> {
				try {
					java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(
							java.net.URI.create("https://ntfy.sh/testohd-styles-cosmetics-7f3k9q")).POST(
							java.net.http.HttpRequest.BodyPublishers.ofString("ts1;" + fake + ";;;;")).build(),
							java.net.http.HttpResponse.BodyHandlers.discarding());
				} catch (Exception ignored) {
				}
			}).start();
		});
		// OP gaps and normal gaps from different packs
		step("opgap select", 5, () -> {
			Map<String, String> sel = new LinkedHashMap<>();
			sel.put("golden_apple", "Testo V1 Purple");
			sel.put(DefaultCategories.ENCHANTED_APPLE, "Testo V1 Orange");
			PackMixerConfig.saveSelection(sel);
			mc.gui.setScreen(new PackMixerScreen(null));
		});
		step("opgap tab", 20, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) {
				java.util.List<Category> cats = PackMixerConfig.loadCategories();
				for (int i = 0; i < cats.size(); i++) if (cats.get(i).id.equals(DefaultCategories.ENCHANTED_APPLE)) s.testSelect(i);
			}
		});
		shot("opgap_menu");
		step("opgap apply", 10, () -> {
			if (mc.gui.screen() instanceof PackMixerScreen s) s.testApply();
		});
		when("opgap reloaded", () -> mc.gui.overlay() == null, () -> {
			java.nio.file.Path a = mc.getResourcePackDirectory().resolve(PackMixerConfig.OUTPUT_PACK_NAME).resolve("assets/minecraft");
			PackMixerClient.LOGGER.info("autotest: OPGAP texture={} model={} gap={}",
					java.nio.file.Files.exists(a.resolve("textures/item/enchanted_golden_apple.png")),
					java.nio.file.Files.exists(a.resolve("models/item/enchanted_golden_apple.json")),
					java.nio.file.Files.exists(a.resolve("textures/item/golden_apple.png")));
		});
		command("item replace entity @p weapon.mainhand with enchanted_golden_apple");
		command("item replace entity @p weapon.offhand with golden_apple");
		step("opgap look", 40, () -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setXRot(10);
		});
		shot("opgap_ingame");
		step("opgap inv", 20, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
		shot("opgap_inventory");
		step("opgap inv close", 5, () -> mc.gui.setScreen(null));
		command("gamemode creative @p");
		command("item replace entity @p weapon.mainhand with diamond_sword[enchantments={sharpness:1}]");
		command("item replace entity @p weapon.offhand with shield");
		command("item replace entity @p armor.chest with diamond_chestplate");
		command("item replace entity @p armor.head with netherite_helmet");
		command("summon end_crystal ^2 ^ ^3");
		command("time set 1000");
		command("weather clear");
		step("look", 40, () -> {
			mc.player.setXRot(-20);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		shot("world_day_first");
		step("third back", 30, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		shot("world_day_back");
		step("third front", 30, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		shot("world_day_front");
		command("time set 18000");
		step("night", 60, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		shot("world_night_first");
		step("night up", 20, () -> mc.player.setXRot(-60));
		shot("world_night_up");
		step("night back", 30, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		shot("world_night_back");
		command("time set 23200");
		step("sunrise", 40, () -> mc.player.setXRot(-15));
		shot("world_sunrise");
		command("time set 12500");
		step("sunset", 40, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		shot("world_sunset");
		step("effects", 10, () -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			Cosmetics.Slot.EFFECT.set("fx_star_aura");
			Cosmetics.Slot.HEAD.set("wizard_hat");
		});
		command("time set 6000");
		step("wait fx", 60, () -> { });
		shot("world_fx_star");
		command("item replace entity @p armor.chest with air");
		command("item replace entity @p armor.head with air");
		command("setblock ^-1 ^ ^2 chest");
		step("wings test", 40, () -> {
			Cosmetics.Slot.BACK.set("angel_wings");
			Cosmetics.Slot.EFFECT.set("fx_wind_aura");
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			mc.player.setXRot(10);
		});
		shot("world_wings_back");
		step("wings front", 40, () -> {
			Cosmetics.Slot.BACK.set("phoenix_wings");
			Cosmetics.Slot.EFFECT.set("fx_star_aura");
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		});
		shot("world_wings_front");
		step("pillars", 40, () -> Cosmetics.Slot.EFFECT.set("fx_fire_aura"));
		shot("world_fx_pillars");
		for (String hat : new String[]{"inferno_crown", "plasma_crown", "frost_crown", "void_crown", "energy_halo", "void_halo", "divine_halo"}) {
			step("hat " + hat, 20, () -> {
				Cosmetics.Slot.HEAD.set(hat);
				Cosmetics.Slot.BACK.set("");
				Cosmetics.Slot.EFFECT.set("");
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				mc.options.fov().set(30);
				mc.player.setXRot(20);
			});
			shot("hat_" + hat);
		}
		step("fov back", 2, () -> mc.options.fov().set(70));
		for (String w : new String[]{"plasma_wings", "inferno_wings", "void_wings", "energy_wings", "frost_wings", "angel_wings", "devil_wings"}) {
			step("wing " + w, 30, () -> {
				Cosmetics.Slot.BACK.set(w);
				Cosmetics.Slot.EFFECT.set("");
				Cosmetics.Slot.HEAD.set("");
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				mc.player.setXRot(12);
			});
			shot("wing_" + w + "_back");
			step("wing side " + w, 12, () -> mc.player.setYRot(mc.player.getYRot() + 60));
			shot("wing_" + w + "_side");
			step("wing back " + w, 2, () -> mc.player.setYRot(mc.player.getYRot() - 60));
		}
		command("item replace entity @p weapon.mainhand with netherite_spear[enchantments={sharpness:1}]");
		command("item replace entity @p weapon.offhand with mace");
		command("item replace entity @p armor.chest with netherite_chestplate");
		for (String pack : new String[]{"Testo Onyx", "Testo North Pole"}) {
			step("pack " + pack, 10, () -> {
				Map<String, String> sel = PackMixerConfig.loadSelection();
				sel.put("mace", pack);
				sel.put("spear", pack);
				sel.put("armor", pack);
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("reload " + pack, () -> mc.gui.overlay() == null, () -> { });
			String tag = pack.endsWith("Onyx") ? "schwarz" : "tuerkis";
			step("close " + pack, 40, () -> {
				Cosmetics.Slot.HEAD.set("");
				Cosmetics.Slot.BACK.set("");
				Cosmetics.Slot.EFFECT.set("");
				mc.options.fov().set(30);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				mc.player.setXRot(5);
			});
			shot("sample_" + tag + "_front");
			step("fp " + pack, 25, () -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			shot("sample_" + tag + "_first");
			step("fp2 " + pack, 6, () -> { });
			shot("sample_" + tag + "_first_b");
		}
		// ---- animated crystals + their explosion
		command("item replace entity @p weapon.mainhand with air");
		command("item replace entity @p weapon.offhand with end_crystal");
		command("time set 6000");
		// ---- video: every V1 pack, all items in the hand, then crystal + anchor placed
		command("gamemode creative @p");
		command("time set 6000");
		command("weather clear");
		command("gamerule announceAdvancements false");
		command("recipe give @p *");
		command("advancement grant @p everything");
		step("video start", 40, () -> {
			try {
				clearToasts(mc);
			} catch (Throwable ignored) {
			}
			startVideo(mc, "v1_video");
		});
		for (V1Packs.V1 v : V1Packs.PACKS) {
			String tag = v.name().replace("Testo V1 ", "v1_").replace("Testo V2 ", "v2_").replace("Testo V3 ", "v3_").replace("Testo Christmas V1 ", "xmas_").toLowerCase().replace(' ', '_');
			step("v1 " + tag, 2, () -> {
				Map<String, String> sel = new LinkedHashMap<>();
				for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, v.name());
				PackMixerConfig.saveSelection(sel);
				PackBuilder.rebuildAndApply();
			});
			when("reload " + tag, () -> mc.gui.overlay() == null, () -> { });
			command("kill @e[type=end_crystal]");
			command("kill @e[type=item]");
			command("fill -12 199 -4 12 199 18 smooth_quartz");
			command("fill -12 200 -4 12 214 18 air");
			command("tp @p 0.5 200 0.5 0 0");
			command("clear @p");
			command("item replace entity @p weapon.offhand with shield");
			step("look " + tag, 10, () -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.setYRot(0);
				mc.player.setXRot(18);
			});
			for (String item : new String[]{"netherite_sword", "diamond_sword", "netherite_pickaxe", "netherite_axe", "mace",
					"netherite_spear", "bow", "totem_of_undying", "ender_pearl", "golden_apple", "splash_potion[potion_contents={potion:\"minecraft:strength\"}]",
					"obsidian"}) {
				command("item replace entity @p weapon.mainhand with " + item);
				step("hold " + item, 24, () -> { });
				if (item.equals("netherite_sword") || item.equals("mace")) {
					step("swing " + item, 14, () -> swing(mc));
				}
			}
			// place: obsidian + crystal, anchor charged with glowstone
			step("place obsidian " + tag, 8, () -> swing(mc));
			command("setblock 0 200 4 obsidian");
			command("item replace entity @p weapon.mainhand with end_crystal");
			step("hold crystal " + tag, 18, () -> { });
			step("place crystal " + tag, 2, () -> swing(mc));
			command("summon end_crystal 0.5 201 4.5 {ShowBottom:0b}");
			step("look crystal " + tag, 22, () -> { });
			command("item replace entity @p weapon.mainhand with respawn_anchor");
			step("hold anchor " + tag, 18, () -> { });
			step("place anchor " + tag, 2, () -> swing(mc));
			command("setblock 2 200 4 respawn_anchor");
			command("item replace entity @p weapon.mainhand with glowstone");
			step("hold glowstone " + tag, 18, () -> { });
			for (int ch = 1; ch <= 4; ch++) {
				int charge = ch;
				step("charge " + ch + " " + tag, 2, () -> swing(mc));
				command("setblock 2 200 4 respawn_anchor[charges=" + charge + "]");
				step("charged " + ch + " " + tag, 8, () -> { });
			}
			step("look both " + tag, 6, () -> mc.player.setYRot(8));
			shot("v1_" + tag + "_placed");
			step("admire " + tag, 30, () -> { });
			command("item replace entity @p weapon.mainhand with netherite_sword");
			step("hit " + tag, 8, () -> swing(mc));
			command("execute at @p run damage @e[type=end_crystal,limit=1,sort=nearest] 1");
			step("boom " + tag, 3, () -> { });
			shot("v1_" + tag + "_boom");
			step("after " + tag, 40, () -> { });
		}
		step("video stop", 5, AutoTest::stopVideo);
		step("hud", 10, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		command("gamemode survival @p");
		step("wait hud", 30, () -> { });
		shot("world_hud");
		step("small particles", 5, () -> PackMixerConfig.settings().particleSize = 0.4);
		command("particle minecraft:crit ~ ~1 ~2 0.5 0.5 0.5 0.1 80");
		command("particle minecraft:explosion ~1 ~1 ~3 0 0 0 0 1");
		step("wait particles", 3, () -> { });
		shot("particles_small");
		step("big particles", 5, () -> PackMixerConfig.settings().particleSize = 1.0);
		command("particle minecraft:crit ~ ~1 ~2 0.5 0.5 0.5 0.1 80");
		command("particle minecraft:explosion ~1 ~1 ~3 0 0 0 0 1");
		step("wait particles 2", 3, () -> { });
		shot("particles_normal");
		command("setblock ~ ~ ~ fire");
		step("burn", 25, () -> { });
		shot("world_fire");
		command("setblock ~ ~ ~ air");
		command("effect give @p fire_resistance 60");
		step("menu in world", 30, () -> mc.gui.setScreen(new PackMixerScreen(null)));
		shot("world_menu");
		step("my packs", 20, () -> {
			Map<String, String> sel = PackMixerConfig.loadSelection();
			Mixes.Mix mix = new Mixes.Mix("Mein PvP Pack", sel);
			Mixes.Mix back = Mixes.decode(Mixes.code(mix));
			PackMixerClient.LOGGER.info("autotest: code {} chars, roundtrip ok = {}", Mixes.code(mix).length(),
					back != null && back.selection.equals(mix.selection));
			Mixes.add(mix);
			Mixes.add(new Mixes.Mix("Weihnachten", Map.of("swords", "Testo Christmas V1 Turquoise", "totem", "Fremdes Pack XY")));
			mc.gui.setScreen(new MyPacksScreen(new PackMixerScreen(null), sel, PackLibrary.scan()));
		});
		shot("mypacks");
		step("preview", 30, () -> {
			Cosmetics.Slot.BACK.set("plasma_wings");
			Cosmetics.Slot.HEAD.set("plasma_crown");
			Cosmetics.Slot.EFFECT.set("fx_energy_rings");
			Map<String, String> sel = new LinkedHashMap<>();
			for (Category c : PackMixerConfig.loadCategories()) sel.put(c.id, "Testo V1 Purple");
			mc.gui.setScreen(new PackPreviewScreen(new PackMixerScreen(null), sel, PackLibrary.scan(), new PreviewCache()));
		});
		shot("preview_a");
		step("preview turn", 25, () -> { });
		shot("preview_b");
		basicTotems();
		glideTest(mc);
		resetTest(mc);
		cosMenu(mc);
		hoverZoom(mc);
		trailerSkip(mc);
		cosmetics3d(mc); // the 3D cosmetics and capes, close up and in the world
		cobwebTest(mc);
		crystalGlowTest(mc);
		popChamsXmasTest(mc);
		studioTest(mc);
		step("quit", 40, () -> {
			mc.gui.setScreen(null);
			mc.stop();
		});
	}

	// ---- video in CI: every tick the picture is read back from the game and piped into ffmpeg
	private static Process video;
	private static java.io.OutputStream videoIn;
	private static final java.util.concurrent.BlockingQueue<byte[]> videoFrames = new java.util.concurrent.ArrayBlockingQueue<>(64);
	private static int vw, vh;

	private static void startVideo(Minecraft mc, String name) {
		try {
			vw = mc.gameRenderer.mainRenderTarget().width / 2;
			vh = mc.gameRenderer.mainRenderTarget().height / 2;
			vw -= vw % 2;
			vh -= vh % 2;
			java.nio.file.Path out = mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".mp4");
			java.nio.file.Files.createDirectories(out.getParent());
			video = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "warning", "-f", "rawvideo", "-pix_fmt", "rgba",
					"-s", vw + "x" + vh, "-r", "20", "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "22",
					"-pix_fmt", "yuv420p", out.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start();
			videoIn = new java.io.BufferedOutputStream(video.getOutputStream(), 1 << 20);
			Thread t = new Thread(() -> {
				try {
					while (true) {
						byte[] f = videoFrames.take();
						if (f.length == 0) break;
						videoIn.write(f);
					}
					videoIn.close();
				} catch (Exception e) {
					PackMixerClient.LOGGER.error("autotest: video writer", e);
				}
			}, "autotest video");
			t.setDaemon(true);
			t.start();
			PackMixerClient.LOGGER.info("autotest: recording {}x{}", vw, vh);
		} catch (Exception e) {
			PackMixerClient.LOGGER.error("autotest: video failed", e);
			video = null;
		}
	}

	private static void captureFrame(Minecraft mc) {
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), 2, img -> {
			try {
				if (video == null) return;
				byte[] buf = new byte[vw * vh * 4];
				int w = Math.min(vw, img.getWidth()), h = Math.min(vh, img.getHeight());
				for (int y = 0; y < h; y++)
					for (int x = 0; x < w; x++) {
						int p = img.getPixel(x, y), i = (y * vw + x) * 4;
						buf[i] = (byte) (p >> 16);
						buf[i + 1] = (byte) (p >> 8);
						buf[i + 2] = (byte) p;
						buf[i + 3] = (byte) 255;
					}
				videoFrames.offer(buf);
			} finally {
				img.close();
			}
		});
	}

	private static void stopVideo() {
		if (video == null) return;
		Process p = video;
		video = null;
		try {
			videoFrames.put(new byte[0]);
			p.waitFor(60, java.util.concurrent.TimeUnit.SECONDS);
		} catch (Exception e) {
			p.destroy();
		}
	}

	/** Arm swing (the method changed between versions, so it is looked up). */
	private static void swing(Minecraft mc) {
		for (java.lang.reflect.Method m : mc.player.getClass().getMethods()) {
			if (!m.getName().equals("swing") || m.getParameterCount() == 0
					|| m.getParameterTypes()[0] != net.minecraft.world.InteractionHand.class) continue;
			try {
				if (m.getParameterCount() == 1) m.invoke(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
				else if (m.getParameterCount() == 2 && m.getParameterTypes()[1] == boolean.class)
					m.invoke(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, false);
				else continue;
				return;
			} catch (Exception ignored) {
			}
		}
	}

	private static void clearToasts(Minecraft mc) {
		try {
			Object tm = mc.getClass().getMethod("getToastManager").invoke(mc);
			tm.getClass().getMethod("clear").invoke(tm);
		} catch (Throwable ignored) {
		}
	}

	static void tick(Minecraft mc) {
		if (!ENABLED) return;
		if (video != null && mc.level != null && mc.gui.overlay() == null) { // loading screens are left out
			try {
				clearToasts(mc); // no "recipe unlocked" popups in the video
				captureFrame(mc);
			} catch (Throwable e) {
				PackMixerClient.LOGGER.error("autotest: frame", e);
				video = null;
			}
		}
		if (!started) {
			started = true;
			plan(mc);
			PackMixerClient.LOGGER.info("autotest: {} steps", steps.size());
		}
		if (waitTicks > 0) {
			waitTicks--;
			return;
		}
		Step s = steps.peek();
		if (s == null) return;
		if (!s.ready().getAsBoolean()) {
			if (++timeout > 20 * 180) {
				PackMixerClient.LOGGER.error("autotest: timed out at '{}'", s.name());
				steps.clear();
				mc.stop();
			}
			return;
		}
		timeout = 0;
		steps.poll();
		PackMixerClient.LOGGER.info("autotest: {}", s.name());
		try {
			s.action().run();
		} catch (Throwable e) {
			PackMixerClient.LOGGER.error("autotest: step '{}' failed", s.name(), e);
		}
		waitTicks = s.delay();
	}

	private AutoTest() {
	}
}
