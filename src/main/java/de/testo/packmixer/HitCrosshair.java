package de.testo.packmixer;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/**
 * The crosshair turns red while a click would hit an enemy. Who that is comes from the game's own pick,
 * so the reach is always the real one (weapon, attributes, walls in between).
 */
public final class HitCrosshair {
	private static final Identifier SPRITE = Identifier.withDefaultNamespace("textures/gui/sprites/hud/crosshair.png");
	private static final Identifier TEX = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "dynamic/hit_crosshair");
	static final int RED = 0xFFFF2626;

	private static boolean needReload = true;
	private static DynamicTexture tex;
	private static int size;

	/** Resources are being reloaded: the crosshair may come from another pack afterwards. */
	static void tick(Minecraft mc) {
		if (mc.gui.overlay() != null) needReload = true;
	}

	/** Would a click hit an enemy right now? */
	public static boolean target(Minecraft mc) {
		PackMixerConfig.Settings s = PackMixerConfig.settings();
		if (!s.hitCrosshair || mc.player == null || mc.player.isSpectator()) return false;
		if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity e) || !e.isAlive()) return false;
		if (e instanceof Player p ? p.isCreative() : s.hitCrosshairPlayers || !(e instanceof Enemy)) return false;
		// never gives away someone you can't see; team mates are no enemies
		if (e.isInvisibleTo(mc.player) || mc.player.isAlliedTo(e)) return false;
		var range = mc.player.getActiveItem().get(DataComponents.ATTACK_RANGE);
		return range == null || range.isInRange(mc.player, hit.getLocation());
	}

	/** Draws the crosshair of your pack in red; false = the normal one has to be drawn. */
	public static boolean draw(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (!target(mc)) return false;
		if (needReload) {
			needReload = false;
			load(mc);
		}
		if (tex == null) return false;
		g.blit(RenderPipelines.GUI_TEXTURED, TEX, x, y, 0f, 0f, w, h, size, size, size, size, RED);
		return true;
	}

	/** The shape of the crosshair in white, so that a coloured one gets a clean red too. */
	private static void load(Minecraft mc) {
		if (tex != null) mc.getTextureManager().release(TEX);
		tex = null;
		var res = mc.getResourceManager().getResource(SPRITE);
		if (res.isEmpty()) return;
		try (InputStream in = res.get().open(); NativeImage src = NativeImage.read(in)) {
			size = Math.min(src.getWidth(), src.getHeight()); // the first picture of an animated one
			NativeImage img = new NativeImage(size, size, true);
			for (int y = 0; y < size; y++)
				for (int x = 0; x < size; x++) {
					int c = src.getPixel(x, y);
					// black is invisible in the game's crosshair, so it stays invisible here
					int light = Math.max(c >> 16 & 0xFF, Math.max(c >> 8 & 0xFF, c & 0xFF));
					img.setPixel(x, y, (c >>> 24) * light / 255 << 24 | 0xFFFFFF);
				}
			tex = new DynamicTexture(() -> "testohd hit crosshair", img);
			mc.getTextureManager().register(TEX, tex);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Hit crosshair: {}", e.toString());
		}
	}

	private HitCrosshair() {
	}
}
