package de.testo.packmixer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerCapeModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/**
 * Client-side cosmetics. Your own come from the settings; other players who also use the mod are shown with
 * theirs (shared through {@link CosmeticSync}).
 * HEAD / FACE / BACK are 3D item models (assets/testohd_styles/items/hat_*.json),
 * EFFECT is a particle aura (see {@link CosmeticEffects}).
 */
public final class Cosmetics {
	public enum Rarity {
		COMMON(ChatFormatting.GRAY, 0xFFAAAAAA), RARE(ChatFormatting.AQUA, 0xFF55C8FF),
		EPIC(ChatFormatting.LIGHT_PURPLE, 0xFFC77DFF), LEGENDARY(ChatFormatting.GOLD, 0xFFFFC23A);

		public final ChatFormatting format;
		public final int color;

		Rarity(ChatFormatting format, int color) {
			this.format = format;
			this.color = color;
		}
	}

	private static final Map<String, Rarity> RARITY = Map.ofEntries(
			Map.entry("crown", Rarity.LEGENDARY), Map.entry("halo", Rarity.LEGENDARY), Map.entry("angel_wings", Rarity.LEGENDARY),
			Map.entry("devil_wings", Rarity.LEGENDARY),
			Map.entry("horns", Rarity.EPIC), Map.entry("top_hat", Rarity.EPIC), Map.entry("santa_hat", Rarity.EPIC),
			Map.entry("sunglasses", Rarity.EPIC),
			Map.entry("cat_ears", Rarity.RARE), Map.entry("straw_hat", Rarity.RARE), Map.entry("monocle", Rarity.RARE),
			Map.entry("backpack", Rarity.RARE),
			Map.entry("mask", Rarity.COMMON),
			Map.entry("wizard_hat", Rarity.EPIC), Map.entry("headphones", Rarity.RARE), Map.entry("viking_helmet", Rarity.EPIC),
			Map.entry("phoenix_wings", Rarity.LEGENDARY),
			Map.entry("plasma_wings", Rarity.LEGENDARY), Map.entry("inferno_wings", Rarity.LEGENDARY), Map.entry("void_wings", Rarity.LEGENDARY),
			Map.entry("energy_wings", Rarity.LEGENDARY), Map.entry("frost_wings", Rarity.LEGENDARY),
			Map.entry("inferno_crown", Rarity.LEGENDARY), Map.entry("plasma_crown", Rarity.LEGENDARY), Map.entry("frost_crown", Rarity.LEGENDARY),
			Map.entry("void_crown", Rarity.LEGENDARY), Map.entry("energy_halo", Rarity.LEGENDARY), Map.entry("void_halo", Rarity.LEGENDARY),
			Map.entry("divine_halo", Rarity.LEGENDARY),
			Map.entry("cape_plasma", Rarity.LEGENDARY), Map.entry("cape_inferno", Rarity.LEGENDARY), Map.entry("cape_void", Rarity.LEGENDARY),
			Map.entry("cape_galaxy", Rarity.LEGENDARY), Map.entry("cape_rainbow", Rarity.LEGENDARY), Map.entry("cape_thunder", Rarity.LEGENDARY),
			Map.entry("cape_holy", Rarity.EPIC), Map.entry("cape_energy", Rarity.EPIC), Map.entry("cape_frost", Rarity.EPIC),
			Map.entry("cape_testo", Rarity.LEGENDARY), Map.entry("cape_matrix", Rarity.EPIC), Map.entry("cape_sakura", Rarity.EPIC), Map.entry("cape_ocean", Rarity.EPIC),
			Map.entry("fx_thunder", Rarity.LEGENDARY),
			Map.entry("thunder_wings", Rarity.LEGENDARY), Map.entry("galaxy_wings", Rarity.LEGENDARY), Map.entry("holo_wings", Rarity.LEGENDARY),
			Map.entry("toxic_wings", Rarity.LEGENDARY),
			Map.entry("space_helmet", Rarity.LEGENDARY), Map.entry("dragon_horns", Rarity.LEGENDARY), Map.entry("fox_beanie", Rarity.EPIC),
			Map.entry("propeller_cap", Rarity.EPIC), Map.entry("cowboy_hat", Rarity.RARE), Map.entry("chef_hat", Rarity.RARE),
			Map.entry("neon_visor", Rarity.EPIC),
			Map.entry("doom_hood", Rarity.LEGENDARY),
			Map.entry("hat_darkhelm", Rarity.LEGENDARY), Map.entry("hat_knighthelm", Rarity.LEGENDARY), Map.entry("hat_emperorcrown", Rarity.LEGENDARY), Map.entry("hat_shadowcrown", Rarity.LEGENDARY), Map.entry("hat_demonhelm", Rarity.LEGENDARY), Map.entry("hat_wingcrown", Rarity.LEGENDARY), Map.entry("hat_bonecrown", Rarity.EPIC), Map.entry("hat_bloodcrown", Rarity.EPIC), Map.entry("hat_bandage", Rarity.RARE), Map.entry("hat_bandana", Rarity.RARE), Map.entry("hat_redribbon", Rarity.RARE), Map.entry("face_knightmask", Rarity.LEGENDARY), Map.entry("face_voidmask", Rarity.EPIC), Map.entry("face_cybervisor", Rarity.LEGENDARY), Map.entry("face_redvisor", Rarity.EPIC), Map.entry("face_wingmask", Rarity.EPIC), Map.entry("face_silvermask", Rarity.EPIC), Map.entry("face_crackedmask", Rarity.EPIC), Map.entry("face_onimask", Rarity.LEGENDARY), Map.entry("face_ninjawrap", Rarity.RARE), Map.entry("face_grinmask", Rarity.EPIC), Map.entry("face_eyes_white", Rarity.RARE), Map.entry("face_eyes_flame", Rarity.EPIC), Map.entry("face_eyes_purple", Rarity.RARE), Map.entry("face_eyes_blue", Rarity.RARE), Map.entry("face_eyes_red", Rarity.RARE),
			Map.entry("leg_katana", Rarity.LEGENDARY), Map.entry("leg_dagger", Rarity.EPIC), Map.entry("leg_sai", Rarity.EPIC), Map.entry("leg_kunai", Rarity.EPIC), Map.entry("leg_chain", Rarity.RARE), Map.entry("leg_shuriken", Rarity.EPIC), Map.entry("leg_scroll", Rarity.RARE), Map.entry("leg_pouch", Rarity.COMMON), Map.entry("leg_potion", Rarity.RARE), Map.entry("leg_lantern", Rarity.EPIC), Map.entry("leg_claws", Rarity.EPIC), Map.entry("leg_skull", Rarity.RARE), Map.entry("leg_cross", Rarity.RARE), Map.entry("leg_mask", Rarity.LEGENDARY), Map.entry("leg_flower", Rarity.RARE), Map.entry("leg_keys", Rarity.COMMON), Map.entry("leg_crystal", Rarity.EPIC), Map.entry("leg_shortsword", Rarity.LEGENDARY), Map.entry("leg_talisman", Rarity.RARE), Map.entry("leg_morningstar", Rarity.LEGENDARY),
			Map.entry("mantle_lava", Rarity.LEGENDARY), Map.entry("mantle_royal", Rarity.LEGENDARY), Map.entry("mantle_swirl", Rarity.LEGENDARY), Map.entry("mantle_bloodlord", Rarity.LEGENDARY), Map.entry("mantle_crystal", Rarity.LEGENDARY), Map.entry("mantle_voidking", Rarity.LEGENDARY), Map.entry("mantle_storm", Rarity.LEGENDARY), Map.entry("mantle_shadow", Rarity.EPIC), Map.entry("mantle_ghost", Rarity.EPIC), Map.entry("mantle_dragon", Rarity.LEGENDARY),
			Map.entry("fx_cursed_aura", Rarity.LEGENDARY), Map.entry("fx_domain", Rarity.LEGENDARY), Map.entry("fx_orbit_rings", Rarity.LEGENDARY), Map.entry("fx_red_rings", Rarity.LEGENDARY), Map.entry("fx_heavenly", Rarity.LEGENDARY), Map.entry("fx_thunder_aura", Rarity.LEGENDARY), Map.entry("fx_fire_aura", Rarity.LEGENDARY), Map.entry("fx_ice_aura", Rarity.LEGENDARY), Map.entry("fx_wind_aura", Rarity.EPIC), Map.entry("fx_blood_aura", Rarity.LEGENDARY), Map.entry("fx_gravity", Rarity.LEGENDARY), Map.entry("fx_void_aura", Rarity.LEGENDARY), Map.entry("fx_star_aura", Rarity.LEGENDARY), Map.entry("fx_waves", Rarity.LEGENDARY), Map.entry("fx_flame_pillars", Rarity.LEGENDARY), Map.entry("fx_sakura", Rarity.EPIC), Map.entry("fx_paper", Rarity.EPIC), Map.entry("fx_chains", Rarity.EPIC), Map.entry("fx_cursed_chains", Rarity.LEGENDARY), Map.entry("fx_demon", Rarity.LEGENDARY), Map.entry("fx_spirit", Rarity.LEGENDARY), Map.entry("fx_shadow", Rarity.LEGENDARY), Map.entry("fx_lightning_burst", Rarity.LEGENDARY), Map.entry("fx_energy_rings", Rarity.EPIC), Map.entry("fx_dragon_aura", Rarity.LEGENDARY), Map.entry("fx_rising_cubes", Rarity.EPIC),
			Map.entry("orb_ghosts", Rarity.LEGENDARY), Map.entry("fx_matrix", Rarity.EPIC),
			Map.entry("pet_dog", Rarity.EPIC), Map.entry("pet_cat", Rarity.EPIC), Map.entry("pet_fox", Rarity.EPIC), Map.entry("pet_wolf", Rarity.LEGENDARY),
			Map.entry("pet_dragon", Rarity.LEGENDARY), Map.entry("pet_rabbit", Rarity.RARE));

	/** Textured, glowing cosmetics: no enchantment shimmer on top. */
	static final java.util.Set<String> TEXTURED = java.util.Set.of("inferno_crown", "plasma_crown", "frost_crown", "void_crown",
			"energy_halo", "void_halo", "divine_halo");

	/** Big textured wings (left + right model, beating for real). */
	static final java.util.Set<String> WINGS = java.util.Set.of("angel_wings", "devil_wings", "phoenix_wings", "plasma_wings",
			"inferno_wings", "void_wings", "energy_wings", "frost_wings", "thunder_wings", "galaxy_wings", "toxic_wings", "holo_wings");

	/**
	 * Fit of every head / face item around the skin's outer layer (the hat layer is half a pixel bigger than the
	 * head): {width scale, height scale, lift} in item units. Worked out from the models so that no face of a
	 * cosmetic lies inside the skin: nothing clips into the hat layer or the face.
	 */
	private static final Map<String, float[]> FIT = Map.ofEntries(
			Map.entry("space_helmet", new float[]{1.05F, 1.0F, 0.0F}),
			Map.entry("dragon_horns", new float[]{1.0F, 1.0F, 0.07F}),
			Map.entry("fox_beanie", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("propeller_cap", new float[]{1.11F, 1.03F, 0.0F}),
			Map.entry("cowboy_hat", new float[]{1.0F, 1.0F, 0.06F}),
			Map.entry("chef_hat", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("inferno_crown", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("plasma_crown", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("frost_crown", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("void_crown", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("crown", new float[]{1.0F, 1.0F, 0.07F}),
			Map.entry("wizard_hat", new float[]{1.0F, 1.0F, 0.02F}),
			Map.entry("viking_helmet", new float[]{1.11F, 1.0F, 0.0F}),
			Map.entry("top_hat", new float[]{1.0F, 1.0F, 0.01F}),
			Map.entry("santa_hat", new float[]{1.08F, 1.0F, 0.0F}),
			Map.entry("horns", new float[]{1.0F, 1.0F, 0.07F}),
			Map.entry("headphones", new float[]{1.18F, 1.0F, 0.06F}),
			Map.entry("straw_hat", new float[]{1.0F, 1.0F, 0.02F}),
			Map.entry("cat_ears", new float[]{1.0F, 1.0F, 0.07F}),
			Map.entry("neon_visor", new float[]{1.14F, 1.0F, 0.0F}),
			Map.entry("sunglasses", new float[]{1.18F, 1.0F, 0.0F}),
			Map.entry("monocle", new float[]{1.14F, 1.0F, 0.0F}),
			Map.entry("mask", new float[]{1.18F, 1.0F, 0.0F}));

	public static Rarity rarity(String id) {
		return RARITY.getOrDefault(id, Rarity.COMMON);
	}

	public enum Slot {
		HEAD(List.of("doom_hood", "hat_darkhelm", "hat_knighthelm", "hat_emperorcrown", "hat_shadowcrown", "hat_demonhelm", "hat_wingcrown", "hat_bonecrown", "hat_bloodcrown", "hat_bandage", "hat_bandana", "hat_redribbon", "space_helmet", "dragon_horns", "fox_beanie", "propeller_cap", "cowboy_hat", "chef_hat", "inferno_crown", "plasma_crown", "frost_crown", "void_crown", "energy_halo", "void_halo", "divine_halo", "crown", "halo", "wizard_hat", "viking_helmet", "top_hat", "santa_hat", "horns", "headphones", "straw_hat", "cat_ears")),
		FACE(List.of("face_knightmask", "face_voidmask", "face_cybervisor", "face_redvisor", "face_wingmask", "face_silvermask", "face_crackedmask", "face_onimask", "face_ninjawrap", "face_grinmask", "face_eyes_white", "face_eyes_flame", "face_eyes_purple", "face_eyes_blue", "face_eyes_red", "neon_visor", "sunglasses", "monocle", "mask")),
		BACK(List.of("thunder_wings", "galaxy_wings", "holo_wings", "toxic_wings", "plasma_wings", "inferno_wings", "void_wings", "energy_wings", "frost_wings", "phoenix_wings", "angel_wings",
				"devil_wings", "backpack")),
		EFFECT(List.of("fx_cursed_aura", "fx_domain", "fx_orbit_rings", "fx_red_rings", "fx_heavenly", "fx_thunder_aura", "fx_fire_aura", "fx_ice_aura", "fx_wind_aura", "fx_blood_aura", "fx_gravity", "fx_void_aura", "fx_star_aura", "fx_waves", "fx_flame_pillars", "fx_sakura", "fx_paper", "fx_chains", "fx_cursed_chains", "fx_demon", "fx_spirit", "fx_shadow", "fx_lightning_burst", "fx_energy_rings", "fx_dragon_aura", "fx_rising_cubes", "orb_ghosts", "fx_thunder", "fx_matrix")),
		CAPE(List.of("cape_testo", "cape_plasma", "cape_inferno", "cape_void", "cape_energy", "cape_frost", "cape_holy", "cape_galaxy", "cape_rainbow", "cape_thunder", "cape_matrix", "cape_sakura", "cape_ocean")),
		MANTLE(List.of("doom_mantle", "mantle_lava", "mantle_royal", "mantle_swirl", "mantle_bloodlord", "mantle_crystal", "mantle_voidking", "mantle_storm", "mantle_shadow", "mantle_ghost", "mantle_dragon")),
		LEG(List.of("leg_katana", "leg_dagger", "leg_sai", "leg_kunai", "leg_chain", "leg_shuriken", "leg_scroll", "leg_pouch", "leg_potion", "leg_lantern", "leg_claws", "leg_skull", "leg_cross", "leg_mask", "leg_flower", "leg_keys", "leg_crystal", "leg_shortsword", "leg_talisman", "leg_morningstar")),
		PET(Pets.IDS);

		public final List<String> items;

		Slot(List<String> items) {
			this.items = items;
		}

		public String get() {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			String v = switch (this) {
				case HEAD -> s.hat;
				case FACE -> s.face;
				case BACK -> s.back;
				case EFFECT -> s.effect;
				case CAPE -> s.cape;
				case MANTLE -> s.mantle;
				case LEG -> s.leg;
				case PET -> s.pet;
			};
			if (v == null) return "";
			// effects that were taken out of the mod: worn as none
			return this == EFFECT && !v.isEmpty() && !items.contains(v) ? "" : v;
		}

		public void set(String id) {
			PackMixerConfig.Settings s = PackMixerConfig.settings();
			switch (this) {
				case HEAD -> s.hat = id;
				case FACE -> s.face = id;
				case BACK -> s.back = id;
				case EFFECT -> s.effect = id;
				case CAPE -> s.cape = id;
				case MANTLE -> s.mantle = id;
				case LEG -> s.leg = id;
				case PET -> s.pet = id;
			}
			PackMixerConfig.saveSettings();
			CosmeticSync.publishSoon();
		}
	}

	/** What one player wears. */
	public record Loadout(String head, String face, String back, String effect, String cape, String mantle, String leg, String pet) {
		public static final Loadout NONE = new Loadout("", "", "", "", "", "", "", "");

		public String get(Slot slot) {
			return switch (slot) {
				case HEAD -> head;
				case FACE -> face;
				case BACK -> back;
				case EFFECT -> effect;
				case CAPE -> cape;
				case MANTLE -> mantle;
				case LEG -> leg;
				case PET -> pet;
			};
		}

		public boolean isEmpty() {
			return head.isEmpty() && face.isEmpty() && back.isEmpty() && effect.isEmpty() && cape.isEmpty() && mantle.isEmpty() && leg.isEmpty() && pet.isEmpty();
		}
	}

	/** Your own cosmetics. */
	public static Loadout own() {
		if (!PackMixerConfig.settings().cosmeticsEnabled) return Loadout.NONE;
		return new Loadout(Slot.HEAD.get(), Slot.FACE.get(), Slot.BACK.get(), Slot.EFFECT.get(), Slot.CAPE.get(), Slot.MANTLE.get(), Slot.LEG.get(), Slot.PET.get());
	}

	/** Cosmetics of any player: yours from the settings, other mod users' from {@link CosmeticSync}. */
	public static Loadout of(java.util.UUID uuid) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.getUUID().equals(uuid)) return own();
		if (!PackMixerConfig.settings().showOthersCosmetics) return Loadout.NONE;
		return CosmeticSync.get(uuid);
	}

	public static boolean valid(Slot slot, String id) {
		return id.isEmpty() || slot.items.contains(id);
	}

	/** Slim (Alex) skin: arms 3 px wide instead of 4. */
	static boolean slim(AvatarRenderState state) {
		return state.skin != null && String.valueOf(state.skin.model()).toUpperCase(java.util.Locale.ROOT).contains("SLIM");
	}

	/** Kept for older code: the head items. */
	public static final List<String> HATS = Slot.HEAD.items;

	/** Item used to render a cosmetic; legendary ones get the enchantment shimmer. */
	public static ItemStack hatStack(String id) {
		if (id.startsWith("cape_")) return ItemStack.EMPTY; // capes: texture on the player, picture in menus
		ItemStack stack = Ui.stack(Items.PAPER);
		if (stack.isEmpty()) return stack;
		stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "hat_" + id));
		if (rarity(id) == Rarity.LEGENDARY && !TEXTURED.contains(id) && !WINGS.contains(id.replace("_l", "").replace("_r", "")))
			stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	/** Card preview: the item on a small dark bust (models/item/card_*.json). */
	public static ItemStack cardStack(String id) {
		if (id.startsWith("cape_")) return ItemStack.EMPTY;
		ItemStack stack = Ui.stack(Items.PAPER);
		if (stack.isEmpty()) return stack;
		stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "card_" + id));
		return stack;
	}

	static void init() {
		LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new CosmeticLayer(avatar, context.getModelSet()));
			} else if (entityType == net.minecraft.world.entity.EntityType.ARMOR_STAND) { // pets are drawn at invisible stands
				registerRaw(helper, new Pets.PetLayer((RenderLayerParent) entityRenderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void registerRaw(Object helper, RenderLayer layer) {
		((LivingEntityFeatureRendererRegistrationCallback.RegistrationHelper) helper).register(layer);
	}

	static final class CosmeticLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final PlayerCapeModel capeModel;

		CosmeticLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models) {
			super(parent);
			this.capeModel = new PlayerCapeModel(models.bakeLayer(ModelLayers.PLAYER_CAPE));
		}

		@Override
		public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
			if (state.isInvisible) return;
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) return;
			java.util.UUID uuid;
			if (Emotes.preview(state.id) != null) { // doll in the emote wheel = you
				if (mc.player == null) return;
				uuid = mc.player.getUUID();
			} else {
				net.minecraft.world.entity.Entity entity = mc.level.getEntity(state.id);
				if (!(entity instanceof net.minecraft.world.entity.player.Player player)) return;
				uuid = player.getUUID();
			}
			PlayerModel model = this.getParentModel();
			float[] ball = Emotes.ball(state.id, uuid);
			if (ball != null) { // football / basketball emote: a big ball
				ItemStackRenderState item = prop(mc, ball[3] == 0 ? "ball_football" : "ball_basketball");
				if (item != null) {
					pose.pushPose();
					model.root().translateAndRotate(pose);
					pose.translate(ball[0], ball[1], ball[2]);
					pose.mulPose(Axis.XP.rotationDegrees(state.ageInTicks * 25));
					pose.scale(1.4F, 1.4F, 1.4F);
					item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
					pose.popPose();
				}
			}
			String held = Emotes.prop(state.id, uuid);
			if (held != null) { // referee card in the right hand
				ItemStackRenderState item = prop(mc, held);
				if (item != null) {
					pose.pushPose();
					model.root().translateAndRotate(pose);
					model.rightArm.translateAndRotate(pose);
					pose.translate(-0.0625F, 0.72F, -0.02F);
					pose.scale(0.9F, 0.9F, 0.9F);
					item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
					pose.popPose();
				}
			}
			Loadout loadout = of(uuid);
			if (Pets.isGui(state)) Pets.renderPreview(pose, collector, light, state.outlineColor, state.ageInTicks); // your pet next to the menu figure
			if (loadout.isEmpty()) return;
			float t = state.ageInTicks;
			if (Auras3D.handles(loadout.effect())) Auras3D.render(pose, collector, state, model, mc, loadout.effect(), t);

			// The cape is drawn by this layer itself (not by the vanilla cape layer), so other clients
			// that replace or hide vanilla capes (NoRisk, Lunar ...) can't make it disappear.
			String capeId = loadout.cape();
			boolean capeOn = false;
			if (!capeId.isEmpty() && loadout.mantle().isEmpty() && Capes.ready(capeId) && !state.chestEquipment.has(DataComponents.GLIDER) && !Emotes.hidesCape(state.id, uuid)) {
				capeOn = true;
				if (WINGS.contains(loadout.back())) { // with wings the cape only swings a little, so it stays in front of them
					state.capeFlap = Math.min(state.capeFlap, 3.0F);
					state.capeLean = Math.max(-6.0F, Math.min(state.capeLean, 6.0F));
				}
				pose.pushPose();
				if (!state.chestEquipment.isEmpty()) pose.translate(0.0F, -0.053125F, 0.06875F); // over a chestplate
				collector.submitModel(capeModel, state, pose, RenderTypes.entitySolid(capeTexture(capeId, mc.level.getGameTime())),
						light, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
				pose.popPose();
			}
			// with a helmet on, hats and glasses sit on the helmet instead of inside it
			float overHelmet = state.headEquipment.isEmpty() ? 1.0F : 1.25F;

			String back = loadout.back();
			CosModels.State cs = new CosModels.State();
			cs.t = t;
			cs.flap = state.isFallFlying ? 1.0F : Math.min(1.0F, state.swimAmount);
			cs.crouch = state.isCrouching ? 1.0F : 0.0F;
			cs.speed = Math.min(1.0F, state.walkAnimationSpeed);
			// Use a steady walking envelope for cloth instead of kicking it up twice per step.
			float stride = (float) Math.cos(state.walkAnimationPos * 0.6662F);
			cs.leg = cs.speed * (1.23F + 0.09F * stride * stride);
			cs.armL = cs.speed * (0.62F + 0.04F * stride);
			cs.armR = cs.speed * (0.62F - 0.04F * stride);
			if (WINGS.contains(back)) {
				CosModels.Def wd = CosModels.get(back);
				if (wd != null) wings3d(pose, collector, light, state, model, wd, cs, capeOn);
				else wings(pose, collector, light, state, model, mc, back, t, capeOn);
			}
			CosModels.Def aura = loadout.effect().isEmpty() ? null : CosModels.get(loadout.effect());
			if (aura != null && aura.attach.equals("aura")) { // effects with 3D parts around you (flames, rings, chains ...)
				pose.pushPose();
				model.root().translateAndRotate(pose);
				CosModels.submit(aura, pose, collector, 15728880, state.outlineColor, cs);
				pose.popPose();
			}
			for (Slot slot : new Slot[]{Slot.HEAD, Slot.FACE, Slot.BACK, Slot.MANTLE, Slot.LEG}) {
				String id = loadout.get(slot);
				if (id.isEmpty() || WINGS.contains(id)) continue;
				CosModels.Def def = CosModels.get(id);
				if (def != null) { // the new 3D cosmetics: built to sit right on the skin's outer layer
					pose.pushPose();
					model.root().translateAndRotate(pose);
					if (def.attach.equals("head")) {
						model.getHead().translateAndRotate(pose);
						// Eye row of an 8px head is centred 3.5 pixels above its base.
						if (slot == Slot.FACE) {
							float down = switch (id) {
								case "mask", "face_ninjawrap", "face_grinmask" -> .4F;
								case "monocle" -> -.6F;
								case "sunglasses" -> -.4F;
								case "neon_visor" -> -.55F;
								case "face_cybervisor", "face_redvisor" -> 1.1F;
								default -> id.startsWith("face_eyes_") ? .48F : 1.0F;
							};
							pose.translate(0, down / 16F, 0);
						}
						if (overHelmet != 1.0F) { // over a helmet: a bit bigger, around the middle of the head
							pose.translate(0.0F, -0.25F, 0.0F);
							pose.scale(1.15F, slot == Slot.FACE ? 1.0F : 1.15F, 1.15F);
							pose.translate(0.0F, 0.25F, 0.0F);
						}
					} else if (def.attach.equals("leg")) { // leg accessories: on the right thigh, moving with the leg
						model.rightLeg.translateAndRotate(pose);
						if (!state.legsEquipment.isEmpty()) pose.scale(1.12F, 1.0F, 1.12F); // over leggings
					} else {
						model.body.translateAndRotate(pose);
						if (slot == Slot.MANTLE && state.chestEquipment.has(DataComponents.GLIDER)) {
							pose.popPose();
							continue;
						}
						if (slot == Slot.MANTLE) {
							boolean armor = !state.chestEquipment.isEmpty();
							if (armor) {
								pose.translate(0, -0.008F, 0.025F);
								pose.scale(slim(state) ? 1.05F : 1.15F, 1.0F, 1.23F);
							} else if (slim(state)) pose.scale(0.90F, 1.0F, 1.0F);
						} else if (!state.chestEquipment.isEmpty()) { // around a chestplate: a bit wider and deeper
							pose.translate(0.0F, 0.375F, 0.0F);
							pose.scale(1.14F, 1.06F, 1.38F);
							pose.translate(0.0F, -0.375F, 0.0F);
						}
					}
					CosModels.State one = new CosModels.State();
					one.t = cs.t;
					one.flap = cs.flap;
					one.crouch = cs.crouch;
					one.speed = cs.speed;
					one.leg = cs.leg;
					one.armL = cs.armL;
					one.armR = cs.armR;
					CosModels.submit(def, pose, collector, light, state.outlineColor, one);
					pose.popPose();
					continue;
				}
				ItemStackRenderState item = new ItemStackRenderState();
				mc.getItemModelResolver().updateForTopItem(item, hatStack(id), ItemDisplayContext.HEAD, mc.level, null, 0);
				if (item.isEmpty()) continue;

				pose.pushPose();
				model.root().translateAndRotate(pose);
				if (slot == Slot.BACK) {
					model.body.translateAndRotate(pose);
					// just behind the jacket layer of the skin (and behind a chestplate if you wear one)
					pose.translate(0.0F, 0.375F, id.endsWith("wings") ? 0.11F : state.chestEquipment.isEmpty() ? 0.035F : 0.085F);
					pose.mulPose(Axis.YP.rotationDegrees(180.0F));
					pose.scale(0.625F, -0.625F, -0.625F);
					if (id.endsWith("wings")) {
						// wing flap (phoenix wings beat faster)
						float speed = id.equals("phoenix_wings") ? 0.4F : 0.25F;
						float flap = 0.86F + 0.14F * (float) Math.sin(t * speed);
						pose.scale(flap, 1.0F, 1.0F);
					}
				} else {
					model.getHead().translateAndRotate(pose);
					CustomHeadLayer.translateToHead(pose, CustomHeadLayer.Transforms.DEFAULT);
					if (overHelmet != 1.0F) pose.scale(overHelmet, overHelmet, overHelmet);
					if (id.endsWith("_halo")) { // V1 halos: float higher and turn faster
						pose.translate(0.0F, (float) Math.sin(t * 0.14F) * 0.04F + 0.03F, 0.0F);
						pose.mulPose(Axis.YP.rotationDegrees(t * 4.5F));
					} else if (id.endsWith("_crown")) {
						pose.translate(0.0F, (float) Math.sin(t * 0.1F) * 0.012F, 0.0F);
					} else if (id.equals("halo")) {
						// floating, slowly spinning halo
						pose.translate(0.0F, (float) Math.sin(t * 0.12F) * 0.03F, 0.0F);
						pose.mulPose(Axis.YP.rotationDegrees(t * 3.0F));
					} else if (id.equals("crown")) {
						pose.translate(0.0F, (float) Math.sin(t * 0.1F) * 0.008F, 0.0F);
					} else if (id.equals("wizard_hat")) {
						pose.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(t * 0.08F) * 2.5F));
					}
					float[] fit = FIT.get(id);
					if (fit != null) { // sit on / around the skin's outer layer, never inside it
						pose.translate(0.0F, fit[2], 0.0F);
						pose.scale(fit[0], fit[1], fit[0]);
					}
				}
				item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
				pose.popPose();
			}
		}
	}

	/** Item model of a prop (ball, card), or null. */
	private static ItemStackRenderState prop(Minecraft mc, String model) {
		ItemStack bs = Ui.stack(Items.PAPER);
		if (bs.isEmpty()) return null;
		bs.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, model));
		ItemStackRenderState item = new ItemStackRenderState();
		mc.getItemModelResolver().updateForTopItem(item, bs, ItemDisplayContext.FIXED, mc.level, null, 0);
		return item.isEmpty() ? null : item;
	}

	/** Left and right wing, each turning around the spine: they beat open and closed. */
	private static void wings(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel model,
			Minecraft mc, String id, float t, boolean cape) {
		float speed = id.equals("phoenix_wings") || id.equals("inferno_wings") || id.equals("plasma_wings") ? 0.32F : 0.22F;
		float beat = (float) Math.sin(t * speed);
		boolean flying = state.isFallFlying || state.isCrouching;
		float open = flying ? 8F : 24F + 16F * beat;   // degrees backwards from flat
		// how far behind the back the roots sit: behind the jacket layer / a chestplate / the cape, and always
		// behind the arms (they swing far back while sprinting), so the wings never cut through the skin
		boolean chest = !state.chestEquipment.isEmpty();
		float depth = cape ? (chest ? 0.43F : 0.36F) : (chest ? 0.24F : 0.2F);
		depth = Math.max(depth, armReach(model, (float) Math.tan(Math.toRadians(open))) + 0.035F);
		for (int side = -1; side <= 1; side += 2) {
			ItemStackRenderState item = new ItemStackRenderState();
			mc.getItemModelResolver().updateForTopItem(item, hatStack(id + (side < 0 ? "_l" : "_r")), ItemDisplayContext.HEAD, mc.level, null, 0);
			if (item.isEmpty()) continue;
			pose.pushPose();
			model.root().translateAndRotate(pose);
			model.body.translateAndRotate(pose);
			// wing roots on the shoulder blades, just behind the back (also behind a chestplate)
			pose.translate(0.0F, 0.6F, depth);
			pose.mulPose(Axis.YP.rotationDegrees(180.0F));
			pose.scale(0.62F, -0.62F, -0.62F);
			// open backwards (away from the body): with the flips above the angle has to be negative,
			// otherwise the wings fold forward through the body
			pose.mulPose(Axis.YP.rotationDegrees(-side * open));
			item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
			pose.popPose();
		}
	}

	/** The new 3D wings: roots just behind the back (and the cape), always behind the swinging arms. */
	private static void wings3d(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel model,
			CosModels.Def def, CosModels.State cs, boolean cape) {
		boolean chest = !state.chestEquipment.isEmpty();
		float depth = cape ? (chest ? 0.43F : 0.36F) : (chest ? 0.24F : 0.2F);
		depth = Math.max(depth, armReach(model, (float) Math.tan(Math.toRadians(20))) + 0.035F);
		pose.pushPose();
		model.root().translateAndRotate(pose);
		model.body.translateAndRotate(pose);
		pose.translate(0.0F, 0.0F, depth);
		CosModels.submit(def, pose, collector, light, state.outlineColor, cs);
		pose.popPose();
	}

	/**
	 * How far back (body space, blocks) the arms reach compared to wings opened by the given angle: the largest
	 * "z - |x| * tan(open)" over the corners of both arms (with the sleeve layer). Wing roots further back than this
	 * never touch an arm.
	 */
	private static float armReach(PlayerModel model, float tanOpen) {
		PoseStack b = new PoseStack();
		model.body.translateAndRotate(b);
		org.joml.Matrix4f inv = new org.joml.Matrix4f(b.last().pose()).invert();
		float need = -1F;
		for (net.minecraft.client.model.geom.ModelPart arm : new net.minecraft.client.model.geom.ModelPart[]{model.leftArm, model.rightArm}) {
			if (!arm.visible) continue;
			PoseStack a = new PoseStack();
			arm.translateAndRotate(a);
			org.joml.Matrix4f m = new org.joml.Matrix4f(inv).mul(a.last().pose());
			for (int i = 0; i < 8; i++) {
				float x = ((i & 1) == 0 ? -3.25F : 3.25F) / 16F, y = ((i & 2) == 0 ? -2.25F : 10.25F) / 16F, z = ((i & 4) == 0 ? -2.25F : 2.25F) / 16F;
				org.joml.Vector4f v = m.transform(new org.joml.Vector4f(x, y, z, 1F));
				need = Math.max(need, v.z - Math.abs(v.x) * tanOpen);
			}
		}
		return need;
	}

	/** Animated HD capes: 32 frames (textures/cape/<name>_<frame>.png), one per tick. */
	static final int CAPE_FRAMES = 32;

	public static Identifier capeTexture(String id, long gameTime) {
		int frame = (int) Math.floorMod(gameTime, CAPE_FRAMES);
		return Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/cape/" + id.substring(5) + "_" + frame + ".png");
	}

	private Cosmetics() {
	}
}
