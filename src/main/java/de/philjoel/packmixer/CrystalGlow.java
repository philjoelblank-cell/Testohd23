package de.philjoel.packmixer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.crystal.EndCrystalModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EndCrystalRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * Crystal Glow (our own): the inner core of a placed end crystal glows in a colour you choose and its light
 * shines softly out through the glass (as far as the "Spread" slider says); the glass can be made see-through and get an enchantment shine. Everything is drawn with the
 * crystal's own moving parts, so it turns and bobs exactly like the crystal.
 */
public final class CrystalGlow {
	static final Identifier TEX = Identifier.withDefaultNamespace("textures/entity/end_crystal/end_crystal.png");
	static final Identifier GLOW = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/entity/crystal_glow.png");
	static final int[] COLORS = {0xFF5AE0, 0xC86BFF, 0x7A5CFF, 0x4FD8FF, 0x4F8CFF, 0x5CFF8A, 0xFFE05A, 0xFF8A3A, 0xFF4A4A, 0xFFFFFF};
	static final String[] NAMES = {"pink", "purple", "violet", "cyan", "blue", "green", "yellow", "orange", "red", "white"};
	private static final int BRIGHT = 15728880;
	/** A grey copy of the crystal texture of your packs: coloured in, it makes the core glow in exactly your colour. */
	private static final Identifier CORE = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "dynamic/crystal_core_glow");
	private static net.minecraft.client.renderer.texture.DynamicTexture coreTex;
	/** The game's crystal texture the grey copy was made from (after a pack change it is a new one). */
	private static Object coreSource;

	/** The grey core texture, made again when the crystal texture changed (other pack chosen, Studio, F3+T). */
	private static Identifier coreTexture() {
		Minecraft mc = Minecraft.getInstance();
		Object src = null;
		try {
			src = mc.getTextureManager().getTexture(TEX).getTexture();
		} catch (Throwable ignored) {
		}
		if (coreTex != null && src == coreSource) return CORE;
		com.mojang.blaze3d.platform.NativeImage img = null;
		try {
			var res = mc.getResourceManager().getResource(TEX);
			if (res.isPresent()) try (java.io.InputStream in = res.get().open()) {
				img = com.mojang.blaze3d.platform.NativeImage.read(in);
			}
		} catch (Exception ignored) {
		}
		if (img == null) img = BuiltinPacks.vanilla("entity/end_crystal/end_crystal.png");
		if (img == null) return GLOW;
		for (int y = 0; y < img.getHeight(); y++)
			for (int x = 0; x < img.getWidth(); x++) {
				int c = img.getPixel(x, y);
				int lum = Math.round(((c >> 16) & 255) * 0.3f + ((c >> 8) & 255) * 0.59f + (c & 255) * 0.11f);
				int v = Math.min(255, 70 + lum); // a little brighter, so dark cores glow too
				img.setPixel(x, y, (c & 0xFF000000) | v << 16 | v << 8 | v);
			}
		// a new texture under the same name (the texture manager closes the old one)
		coreTex = new net.minecraft.client.renderer.texture.DynamicTexture(() -> "crystal glow core", img);
		mc.getTextureManager().register(CORE, coreTex);
		coreSource = src;
		return CORE;
	}

	private static Part core, glass, glowCore;
	/** Soft light around the core, from small to big: the core shines out through the glass (added light, like a bloom). */
	private static final Part[] bloom = new Part[4];
	private static final float[] BLOOM_LIGHT = {0.55f, 0.4f, 0.27f, 0.16f};
	static final Identifier BLOOM = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/entity/crystal_bloom.png");

	/** How far the light reaches (core size = 1): set by the "Spread" slider. */
	static float bloomReach() {
		int sp = trailerColor >= 0 ? 55 : Math.max(0, Math.min(100, PackMixerConfig.settings().crystalGlowSpread));
		return 0.12f + 1.1f * sp / 100f;
	}

	/** One way of drawing the crystal: only some of its parts, the core maybe bigger. */
	static final class Part extends EndCrystalModel {
		/** 0 = core + base (no glass), 1 = only the glass, 2 = only the core (no base). */
		private final int mode;
		private final float scale;
		/** 1..4 = a bloom layer (its size follows the slider), 0 = none. */
		int layer;

		Part(ModelPart root, int mode, float scale) {
			super(root);
			this.mode = mode;
			this.scale = scale;
		}

		@Override
		public void setupAnim(EndCrystalRenderState state) {
			super.setupAnim(state);
			boolean glassOnly = mode == 1;
			this.outerGlass.skipDraw = !glassOnly;
			this.innerGlass.skipDraw = !glassOnly;
			this.cube.visible = !glassOnly;
			if (mode != 0) this.base.visible = false;
			float sc = layer > 0 ? 1f + bloomReach() * layer / 4f : scale;
			if (sc != 1f) {
				this.cube.xScale *= sc;
				this.cube.yScale *= sc;
				this.cube.zScale *= sc;
			}
		}
	}

	private static Part bake(int mode, float scale) {
		return new Part(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.END_CRYSTAL), mode, scale);
	}

	private static void ensure() {
		if (core != null) return;
		core = bake(0, 1f);
		glass = bake(1, 1f);
		glowCore = bake(2, 1f);
		for (int i = 0; i < bloom.length; i++) {
			bloom[i] = bake(2, 1f);
			bloom[i].layer = i + 1;
		}
	}

	/** True when Crystal Glow is on (then it draws the crystal instead of Minecraft). */
	public static boolean active() {
		return trailerColor >= 0 || PackMixerConfig.settings().crystalGlow;
	}

	/** The trailer shows Crystal Glow in changing colours (whatever your settings are); -1 = not in the trailer. */
	static int trailerColor = -1;

	static int color() {
		return trailerColor >= 0 ? trailerColor : PackMixerConfig.settings().crystalGlowColor & 0xFFFFFF;
	}

	private static int argb(float a, int rgb) {
		return Math.max(0, Math.min(255, Math.round(a * 255))) << 24 | (rgb & 0xFFFFFF);
	}

	/** Draws the crystal: core and base as normal, the glass (see-through if wanted), the glow and the shine. */
	public static void submit(EndCrystalRenderState st, PoseStack pose, SubmitNodeCollector c, RenderType normal, int light, int overlay, int outline) {
		ensure();
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		c.submitModel(core, st, pose, normal, light, overlay, -1, null, outline);
		float glassA = trailerColor >= 0 ? 0.55f : Math.max(0, Math.min(100, s.crystalGlassOpacity)) / 100f;
		if (glassA > 0.97f) c.submitModel(glass, st, pose, normal, light, overlay, -1, null, outline);
		else if (glassA > 0.02f) c.submitModel(glass, st, pose, RenderTypes.entityTranslucent(TEX), light, overlay, argb(glassA, 0xFFFFFF), null, outline);
		float k = trailerColor >= 0 ? 1f : Math.min(1f, Math.max(0, Math.min(100, s.crystalGlowStrength)) / 100f * 1.3f);
		if (k > 0.01f) {
			int rgb = color();
			// only the inner core lights up in the colour (no glow around the crystal, the glass stays as it is)
			c.submitModel(glowCore, st, pose, RenderTypes.entityTranslucentEmissive(coreTexture()), BRIGHT, overlay, argb(0.45f + 0.55f * k, rgb), null, 0);
			// the light shines out of the core: soft layers, each a bit bigger and fainter (added on top, like real light)
			float reach = bloomReach();
			if (reach > 0.13f) {
				for (int i = 0; i < bloom.length; i++) {
					float l = BLOOM_LIGHT[i] * k;
					int tint = 0xFF000000 | Math.round(((rgb >> 16) & 255) * l) << 16 | Math.round(((rgb >> 8) & 255) * l) << 8 | Math.round((rgb & 255) * l);
					c.submitModel(bloom[i], st, pose, RenderTypes.energySwirl(BLOOM, 0f, 0f), BRIGHT, overlay, tint, null, 0);
				}
			}
		}
		if (s.crystalGlint && trailerColor < 0) {
			// (here the shine comes with the texture, so only on glass that is not see-through)
			if (glassA > 0.97f) c.submitModel(glass, st, pose, RenderTypes.armorCutoutNoCullGlint(TEX), light, overlay, -1, null, 0);
			// (here the shine comes with a texture: with glow on the coloured core one, so the colour stays)
			if (k > 0.01f) c.submitModel(glowCore, st, pose, RenderTypes.armorCutoutNoCullGlint(coreTexture()), BRIGHT, overlay, argb(1f, color()), null, 0);
			else c.submitModel(glowCore, st, pose, RenderTypes.armorCutoutNoCullGlint(TEX), light, overlay, -1, null, 0);
		}
	}

	private CrystalGlow() {
	}
}
