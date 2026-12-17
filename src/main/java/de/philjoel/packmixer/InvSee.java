package de.philjoel.packmixer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * /invsee Name: look into another player's inventory.
 * <ul>
 * <li>Players with Testo Styles who turned on "share my inventory" answer with their inventory (sent through the same
 * channel as the cosmetics, only to players on the same server, only when someone asks) - this works on every server.</li>
 * <li>Everyone else: the command goes to the server as usual, so servers with their own /invsee (like HugoSMP) keep
 * working exactly as before.</li>
 * </ul>
 */
final class InvSee {
	/** 0-35 inventory (0-8 hotbar), 36 feet, 37 legs, 38 chest, 39 head, 40 offhand. */
	static final int SLOTS = 41;

	record Snap(long at, ItemStack[] items, int selected) {
	}

	private static final Map<UUID, Snap> SNAPS = new ConcurrentHashMap<>();
	private static long lastAnswer;

	static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
				ClientCommands.literal("invsee").then(ClientCommands.argument("name", StringArgumentType.word())
						.suggests((c, b) -> {
							ClientPacketListener conn = Minecraft.getInstance().getConnection();
							if (conn != null) for (PlayerInfo pi : conn.getOnlinePlayers()) {
								String n = pi.getProfile().name();
								if (n.toLowerCase(Locale.ROOT).startsWith(b.getRemaining().toLowerCase(Locale.ROOT))) b.suggest(n);
							}
							return b.buildFuture();
						})
						.executes(c -> {
							String name = StringArgumentType.getString(c, "name");
							Minecraft mc = Minecraft.getInstance();
							mc.execute(() -> open(name));
							return 1;
						}))));
	}

	/** What /invsee does. */
	static void open(String name) {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener conn = mc.getConnection();
		if (mc.player == null || conn == null) return;
		PlayerInfo info = null;
		for (PlayerInfo pi : conn.getOnlinePlayers()) if (pi.getProfile().name().equalsIgnoreCase(name)) info = pi;
		if (info == null) { // not online here: maybe the server knows them
			toServer(name);
			return;
		}
		UUID id = info.getProfile().id();
		String shown = info.getProfile().name();
		if (id.equals(mc.player.getUUID())) {
			SNAPS.put(id, capture(mc.player));
			mc.gui.setScreen(new InvSeeScreen(id, shown, true));
			return;
		}
		if (!CosmeticSync.usesMod(id)) {
			toServer(shown);
			return;
		}
		ask(id);
		mc.gui.setScreen(new InvSeeScreen(id, shown, false));
	}

	/** Lets the server answer it (its own /invsee, if it has one). */
	static void toServer(String name) {
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		if (conn != null) conn.send(new ServerboundChatCommandPacket("invsee " + name));
	}

	static void ask(UUID target) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		CosmeticSync.send("tq1;" + target + ";" + mc.player.getUUID());
	}

	static Snap snap(UUID id) {
		return SNAPS.get(id);
	}

	static void chat(Component text) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.hud.getChat().addClientSystemMessage(Component.literal("[Testo] ").withStyle(ChatFormatting.LIGHT_PURPLE).append(text));
	}

	// ------------------------------------------------------------------ the one asked
	/** Someone asked for an inventory: answer if it is ours, sharing is on and they are on our server. */
	static void onRequest(UUID target, UUID requester) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			LocalPlayer p = mc.player;
			ClientPacketListener conn = mc.getConnection();
			if (p == null || conn == null || !p.getUUID().equals(target)) return;
			if (!PackMixerConfig.settings().shareInventory) return;
			if (conn.getPlayerInfo(requester) == null) return; // only players on the same server
			long now = System.currentTimeMillis();
			if (now - lastAnswer < 2000) return;
			lastAnswer = now;
			String payload = encode(p);
			if (payload != null) CosmeticSync.send("ti1;" + target + ";" + requester + ";" + payload);
		});
	}

	static void onAnswer(UUID target, String payload) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (mc.player == null) return;
			Snap s = decode(payload, mc.player);
			if (s != null) SNAPS.put(target, s);
		});
	}

	// ------------------------------------------------------------------ packing
	static ItemStack slot(Player p, int i) {
		if (i < 36) return p.getInventory().getItem(i);
		return p.getItemBySlot(switch (i) {
			case 36 -> EquipmentSlot.FEET;
			case 37 -> EquipmentSlot.LEGS;
			case 38 -> EquipmentSlot.CHEST;
			case 39 -> EquipmentSlot.HEAD;
			default -> EquipmentSlot.OFFHAND;
		});
	}

	static Snap capture(Player p) {
		ItemStack[] items = new ItemStack[SLOTS];
		for (int i = 0; i < SLOTS; i++) items[i] = slot(p, i).copy();
		return new Snap(System.currentTimeMillis(), items, p.getInventory().getSelectedSlot());
	}

	/** The inventory as text: the game's own item format (enchantments, potions, names ...), zipped. Contents of shulker
	 * boxes, books and the like are left out so it stays small. */
	static String encode(Player p) {
		try {
			RegistryOps<JsonElement> ops = p.registryAccess().createSerializationContext(JsonOps.INSTANCE);
			for (int pass = 0; pass < 2; pass++) {
				JsonArray arr = new JsonArray();
				for (int i = 0; i < SLOTS; i++) {
					ItemStack st = slot(p, i);
					if (st.isEmpty()) continue;
					ItemStack c = st.copy();
					c.remove(DataComponents.CONTAINER);
					c.remove(DataComponents.BUNDLE_CONTENTS);
					c.remove(DataComponents.WRITABLE_BOOK_CONTENT);
					c.remove(DataComponents.WRITTEN_BOOK_CONTENT);
					c.remove(DataComponents.CUSTOM_DATA);
					c.remove(DataComponents.BLOCK_ENTITY_DATA);
					c.remove(DataComponents.LORE);
					JsonElement e = ItemStack.CODEC.encodeStart(ops, c).result().orElse(null);
					if (e == null) continue;
					if (pass == 1 && e.isJsonObject()) { // too big: only what the item is, how many, how worn
						JsonObject o = e.getAsJsonObject();
						JsonObject comps = o.has("components") && o.get("components").isJsonObject() ? o.getAsJsonObject("components") : null;
						o.remove("components");
						if (comps != null && comps.has("minecraft:damage")) {
							JsonObject keep = new JsonObject();
							keep.add("minecraft:damage", comps.get("minecraft:damage"));
							o.add("components", keep);
						}
					}
					JsonObject o = new JsonObject();
					o.addProperty("s", i);
					o.add("i", e);
					arr.add(o);
				}
				JsonObject root = new JsonObject();
				root.addProperty("v", 1);
				root.addProperty("sel", p.getInventory().getSelectedSlot());
				root.add("items", arr);
				String out = zip(root.toString());
				if (out.length() < 3600 || pass == 1) return out.length() < 3900 ? out : null;
			}
		} catch (Exception e) {
			PackMixerClient.LOGGER.debug("invsee encode: {}", e.toString());
		}
		return null;
	}

	static Snap decode(String payload, Player viewer) {
		try {
			JsonObject root = JsonParser.parseString(unzip(payload)).getAsJsonObject();
			RegistryOps<JsonElement> ops = viewer.registryAccess().createSerializationContext(JsonOps.INSTANCE);
			ItemStack[] items = new ItemStack[SLOTS];
			for (int i = 0; i < SLOTS; i++) items[i] = ItemStack.EMPTY;
			for (JsonElement el : root.getAsJsonArray("items")) {
				JsonObject o = el.getAsJsonObject();
				int s = o.get("s").getAsInt();
				if (s < 0 || s >= SLOTS) continue;
				JsonElement item = o.get("i");
				ItemStack st = ItemStack.CODEC.parse(ops, item).result().orElse(null);
				if (st == null && item.isJsonObject()) { // unknown parts (other version): just the item
					JsonObject bare = item.getAsJsonObject().deepCopy();
					bare.remove("components");
					st = ItemStack.CODEC.parse(ops, bare).result().orElse(ItemStack.EMPTY);
				}
				items[s] = st == null ? ItemStack.EMPTY : st;
			}
			int sel = root.has("sel") ? Math.max(0, Math.min(8, root.get("sel").getAsInt())) : 0;
			return new Snap(System.currentTimeMillis(), items, sel);
		} catch (Exception e) {
			PackMixerClient.LOGGER.debug("invsee decode: {}", e.toString());
			return null;
		}
	}

	private static String zip(String s) throws java.io.IOException {
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		try (GZIPOutputStream gz = new GZIPOutputStream(bo)) {
			gz.write(s.getBytes(StandardCharsets.UTF_8));
		}
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bo.toByteArray());
	}

	private static String unzip(String s) throws java.io.IOException {
		byte[] raw = Base64.getUrlDecoder().decode(s);
		if (raw.length > 64_000) throw new java.io.IOException("too big");
		try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(raw))) {
			byte[] out = gz.readNBytes(400_000);
			return new String(out, StandardCharsets.UTF_8);
		}
	}

	/** Autotest: a snapshot of a player we can see (for the screen without asking anyone). */
	static void testPut(UUID id, Player p) {
		SNAPS.put(id, capture(p));
	}

	static void testClear(UUID id) {
		SNAPS.remove(id);
	}

	/** Autotest: pack and unpack our own inventory the way it goes over the network. */
	static String testRoundTrip(Player p) {
		String enc = encode(p);
		if (enc == null) return "encode failed";
		Snap s = decode(enc, p);
		if (s == null) return "decode failed";
		int n = 0, same = 0, got = 0;
		String first = "";
		for (int i = 0; i < SLOTS; i++) {
			ItemStack a = slot(p, i), b = s.items()[i];
			if (!b.isEmpty()) got++;
			if (a.isEmpty() && b.isEmpty()) continue;
			n++;
			if (ItemStack.isSameItemSameComponents(a, b) && a.getCount() == b.getCount()) same++;
			else if (first.isEmpty()) first = " first difference in slot " + i + ": " + a + " " + a.getComponentsPatch() + " / " + b + " " + b.getComponentsPatch();
		}
		return "chars " + enc.length() + ", items " + n + ", unpacked " + got + ", identical " + same + first;
	}

	/** Icons for the counts under the inventory: totems, pearls, golden apples, potions, crystals. */
	static final ItemStack[] COUNT_ICONS = {new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING), new ItemStack(net.minecraft.world.item.Items.ENDER_PEARL),
			new ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE), new ItemStack(net.minecraft.world.item.Items.SPLASH_POTION), new ItemStack(net.minecraft.world.item.Items.END_CRYSTAL)};

	static int[] counts(Snap s) {
		int[] n = new int[5];
		for (ItemStack st : s.items()) {
			if (st == null || st.isEmpty()) continue;
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
			switch (id) {
				case "totem_of_undying" -> n[0] += st.getCount();
				case "ender_pearl" -> n[1] += st.getCount();
				case "golden_apple", "enchanted_golden_apple" -> n[2] += st.getCount();
				case "potion", "splash_potion", "lingering_potion" -> n[3] += st.getCount();
				case "end_crystal" -> n[4] += st.getCount();
				default -> {
				}
			}
		}
		return n;
	}

	private InvSee() {
	}
}
