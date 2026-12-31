package de.testo.packmixer;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Our own effect pieces: a picture (ring, glow, star, beam) from the mod's textures that grows and fades, lying flat
 * on the ground, standing upright or facing the camera. Always fully lit, no Minecraft particle textures.
 */
final class FxParticle extends SingleQuadParticle {
	enum Face { FLAT, CAMERA, UPRIGHT, LINE }

	private static final SingleQuadParticle.Layer LAYER = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_ITEMS, RenderPipelines.TRANSLUCENT_PARTICLE, RenderPipelines.OIT_PARTICLE);
	/**
	 * Our own shader for the pieces: the game's particle shader throws away everything under 10 % (that gave the
	 * rings hard, stepped edges, and they shrank to a thin band while fading out), and it writes depth (so a big glow
	 * cut square holes into the pieces behind it). The game's layer is used if the shader doesn't work here or a
	 * shader pack is on. With "Improved Transparency" the game draws all see-through things its own way (OIT): then
	 * its particle pipelines are used, a layer without them would stop the game.
	 */
	private static com.mojang.renderpearl.api.pipeline.RenderPipeline softPipeline;
	private static SingleQuadParticle.Layer softLayer;
	private static int softState; // 0 = not checked yet, 1 = works, -1 = doesn't
	private static long shaderPackCheck;
	private static boolean shaderPack;
	private static final Quaternionf FLAT_UP = new Quaternionf().rotationX((float) Math.toRadians(-90));
	private static final Quaternionf FLAT_DOWN = new Quaternionf().rotationX((float) Math.toRadians(90));

	private final Face face;
	/** LINE: the direction the line runs in (the picture's line lies along it and turns to face you around it). */
	private org.joml.Vector3f axis;
	private final float size0, size1, peak;
	private boolean wave;
	private final int fadeIn;
	private float turn;
	private boolean flicker;
	/** For a soft halo: the piece it shines around (same place every frame). */
	private FxParticle parent;
	/** Entity the piece moves along with (cosmetics), or null. */
	private net.minecraft.world.entity.Entity anchor;
	private double ax, ay, az;

	private FxParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, Face face,
			float size0, float size1, float peak, int life, int fadeIn) {
		super(level, x, y, z, sprite);
		this.face = face;
		this.size0 = size0;
		this.size1 = size1;
		this.peak = peak;
		this.fadeIn = Math.max(0, fadeIn);
		this.lifetime = Math.max(2, life);
		this.hasPhysics = false;
		this.gravity = 0;
		this.friction = 0.9F;
		this.xd = 0;
		this.yd = 0;
		this.zd = 0;
		this.quadSize = size0;
		this.alpha = fadeIn > 0 ? 0 : peak;
	}

	/** Picture from assets/testohd_styles/textures/item/fx/&lt;name&gt;.png (items atlas). */
	static TextureAtlasSprite sprite(String name) {
		var tex = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_ITEMS);
		if (!(tex instanceof TextureAtlas atlas)) return null;
		return atlas.getSprite(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "item/fx/" + name));
	}

	/** Adds one piece; returns it so speed / turning can be set. */
	static FxParticle spawn(String texture, Face face, double x, double y, double z, int rgb, float size0, float size1,
			float peak, int life, int fadeIn) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		TextureAtlasSprite sp = sprite(texture);
		if (sp == null) return null;
		boolean drop = false;
		if (!PREVIEW && face != Face.LINE && mc.player != null) {
			double d = Math.sqrt(mc.gameRenderer.mainCamera().position().distanceToSqr(x, y, z));
			if (halo) drop = d > 24; // the faint light around a piece can't be told apart any more
			else if (Math.max(size0, size1) < 0.6F) { // rings and other big shapes always stay whole
				float keep = keep(d);
				if (keep < 1) {
					drop = (turnOf += 0.618034F) % 1F >= keep; // evenly spread, not in lumps
					turnOf %= 1F;
					float grow = Math.min(1.35F, 1F / (float) Math.sqrt(keep)); // the others fill the gaps
					size0 *= grow;
					size1 *= grow;
				}
			}
		}
		FxParticle p = new FxParticle(mc.level, x, y, z, sp, face, size0, size1, peak, life, fadeIn);
		if (face != Face.FLAT) p.fadeAt = groundNow;
		p.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
		p.sprite0 = sp;
		if (PREVIEW) { // the cosmetics menu: the same pieces, but only for its preview (not in the world)
			p.inPreview = true;
			PREVIEW_LIST.add(p);
			return p;
		}
		if (drop) thinned++;
		else shown++;
		if (drop) { // never gets into the world
			p.dropped = true;
			return p;
		}
		mc.particleEngine.add(p);
		if (collect != null) collect.add(p);
		if (FOLLOW != null) p.followGround(FOLLOW);
		return p;
	}

	private boolean dropped;
	/** Test only: pieces that were added / left out because of the distance. */
	static int shown, thinned;
	/** True while the light around a piece is made. */
	private static boolean halo;
	private static float turnOf;

	/** How many of the small pieces are shown at this distance: all of them up to 16 blocks, a quarter from 48 on. */
	static float keep(double distance) {
		return (float) Math.max(0.25, Math.min(1, 1 - 0.75 * (distance - 16) / 32));
	}

	/** A piece of a glowing line from the middle (x, y, z) along {@code dir}, {@code half} long to each side. */
	static FxParticle line(String texture, double x, double y, double z, org.joml.Vector3f dir, int rgb, float half, float peak, int life, int fadeIn) {
		FxParticle p = spawn(texture, Face.LINE, x, y, z, rgb, half, half, peak, life, fadeIn);
		if (p != null) p.axis = new org.joml.Vector3f(dir).normalize();
		return p;
	}

	// ---------------------------------------------------------------- preview in the cosmetics menu

	/** While true, new pieces go into the menu preview instead of the world. */
	static boolean PREVIEW;
	static final java.util.List<FxParticle> PREVIEW_LIST = new java.util.ArrayList<>();
	private boolean inPreview;
	private TextureAtlasSprite sprite0;

	/** Moves the preview pieces on by one tick (same rules as in the world). */
	static void tickPreview() {
		tickPreview(PREVIEW_LIST);
	}

	static void tickPreview(java.util.List<FxParticle> list) {
		for (java.util.Iterator<FxParticle> it = list.iterator(); it.hasNext(); ) {
			FxParticle p = it.next();
			try {
				p.tick();
			} catch (RuntimeException e) {
				p.remove();
			}
			if (!p.isAlive() || (p.parent != null && !p.parent.isAlive())) it.remove();
		}
		if (list.size() > 4000) list.subList(0, list.size() - 4000).clear();
	}

	/** Position (relative to the preview origin) between the last and this tick. */
	double[] previewPos(float partial) {
		FxParticle src = parent != null ? parent : this;
		return new double[]{src.xo + (src.x - src.xo) * partial, src.yo + (src.y - src.yo) * partial, src.zo + (src.z - src.zo) * partial};
	}

	/** Colour with the current fade as alpha (ARGB). */
	int previewColor(float partial) {
		if (parent != null) this.flicker = parent.flicker;
		updateAlpha(partial);
		int a = Math.max(0, Math.min(255, Math.round(this.alpha * 255)));
		return a << 24 | Math.round(this.rCol * 255) << 16 | Math.round(this.gCol * 255) << 8 | Math.round(this.bCol * 255);
	}

	float previewRoll(float partial) {
		return this.oRoll + (this.roll - this.oRoll) * partial;
	}

	Face previewFace() {
		return face;
	}

	TextureAtlasSprite previewSprite() {
		return sprite0;
	}

	/** While set, new pieces move along with this entity on the ground under it (mace hit target). */
	static net.minecraft.world.entity.Entity FOLLOW;
	/** Follows the ground under the anchor (not the anchor itself, which may fly up). */
	private boolean ground;

	/**
	 * Moves along with an entity over the ground: sideways exactly like it, up and down with the ground under it.
	 * So a mace effect stays under the target when Wind Burst or knockback carries it away.
	 */
	FxParticle followGround(net.minecraft.world.entity.Entity e) {
		if (inPreview || dropped) return this;
		this.anchor = e;
		this.ground = true;
		this.ax = e.getX();
		this.az = e.getZ();
		this.ay = HitEffects.onGround(Minecraft.getInstance(), e.position()).y;
		return this;
	}

	/**
	 * While set (by the hit effects): new pieces that stand up or face you fade out just above this ground height,
	 * so they no longer end in a hard straight edge where they go into the ground.
	 */
	static double groundNow = Double.NaN;
	/** Marks light numbers that carry the ground height for our shader instead of light (see {@link #lightNumbers}). */
	static final int GROUND_MARK = 4321;
	private double fadeAt = Double.NaN;

	/** While set, every new particle is also put here (so a whole effect can be taken away again). */
	static java.util.List<FxParticle> collect;

	FxParticle velocity(double vx, double vy, double vz, float friction) {
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.friction = friction;
		return this;
	}

	/** Pulled down like a falling piece (0.5 = light, 1 = normal). */
	FxParticle falling(float g) {
		this.gravity = g;
		return this;
	}

	/**
	 * Moves along with an entity (cosmetic auras): every tick the piece is shifted by exactly as much as the entity
	 * moved, so the shape stays around the player while walking, sprinting or flying and never lags into the body.
	 */
	FxParticle follow(net.minecraft.world.entity.Entity e) {
		if (inPreview) return this; // the preview figure stands still
		this.anchor = e;
		this.ax = e.getX();
		this.ay = e.getY();
		this.az = e.getZ();
		// same in-between position as the player while it is drawn (no lead of one tick)
		this.xo -= e.getX() - e.xo;
		this.yo -= e.getY() - e.yo;
		this.zo -= e.getZ() - e.zo;
		return this;
	}

	/**
	 * Soft light around this piece (like the glow around the mace shockwave): a bigger, faint glow in the same
	 * colour that stays exactly on the piece.
	 */
	FxParticle halo(float scale, float alpha) {
		if (dropped) return this;
		halo = true;
		FxParticle h = spawn("glow", Face.CAMERA, this.x, this.y, this.z, 0, size0 * scale, size1 * scale, Math.min(1F, peak * alpha * 1.4F), this.lifetime, fadeIn);
		halo = false;
		if (h != null) {
			h.setColor(this.rCol, this.gCol, this.bCol);
			h.parent = this;
		}
		return this;
	}

	/** Flashes on and off (lightning). */
	FxParticle flickering() {
		this.flicker = true;
		return this;
	}

	/** A wave running outwards: grows almost evenly and stays bright for a long time, then fades out. */
	FxParticle wave() {
		this.wave = true;
		return this;
	}

	/** Size of a wave (0..1) at this part of its life. */
	static float waveSize(float p) {
		return 1 - (float) Math.pow(1 - p, 1.6);
	}

	/** Brightness of a wave (0..1) at this part of its life. */
	static float waveAlpha(float p) {
		float f = Math.max(0, Math.min(1, (p - 0.58f) / 0.42f));
		return 1 - f * f * (3 - 2 * f);
	}

	FxParticle turning(float perTick) {
		this.turn = perTick;
		return this;
	}

	private float progress(float partial) {
		return Math.min(1f, (this.age + partial) / (float) this.lifetime);
	}

	@Override
	public void tick() {
		super.tick();
		this.oRoll = this.roll;
		this.roll += turn;
		if (anchor != null) {
			if (anchor.isRemoved()) {
				if (ground) { // the target is gone (died): the effect simply stays where it is
					anchor = null;
					return;
				}
				this.remove();
				return;
			}
			double ny = anchor.getY();
			if (ground) { // the ground under the target; high up in the air (no ground near): stay at the same height
				Vec3 g = HitEffects.onGround(Minecraft.getInstance(), anchor.position());
				ny = g.y == anchor.getY() && !anchor.onGround() ? ay : g.y;
			}
			double dx = anchor.getX() - ax, dy = ny - ay, dz = anchor.getZ() - az;
			ax = anchor.getX();
			ay = ny;
			az = anchor.getZ();
			if (dx * dx + dy * dy + dz * dz > 64) { // teleported: don't streak across the world
				this.remove();
				return;
			}
			if (!Double.isNaN(fadeAt)) fadeAt += dy;
			this.move(dx, dy, dz);
		}
	}

	@Override
	public float getQuadSize(float partial) {
		float p = progress(partial);
		float e = wave ? waveSize(p) : 1 - (1 - p) * (1 - p) * (1 - p); // fast at first, then slower
		return size0 + (size1 - size0) * e;
	}

	private void updateAlpha(float partial) {
		float t = this.age + partial;
		float a;
		if (fadeIn > 0 && t < fadeIn) a = t / fadeIn;
		else {
			float p = (t - fadeIn) / Math.max(1f, this.lifetime - fadeIn);
			a = wave ? waveAlpha(p) : 1 - p * p; // stays bright, then fades out
		}
		if (flicker && (this.age % 3 == 1)) a *= 0.35f;
		this.alpha = Math.max(0, Math.min(1, a)) * peak;
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partial) {
		if (parent != null) {
			if (!parent.isAlive()) return;
			this.x = parent.x;
			this.y = parent.y;
			this.z = parent.z;
			this.xo = parent.xo;
			this.yo = parent.yo;
			this.zo = parent.zo;
			this.flicker = parent.flicker;
		}
		updateAlpha(partial);
		if (this.alpha <= 0.003f) return;
		Quaternionf q = new Quaternionf();
		float r = this.oRoll + (this.roll - this.oRoll) * partial;
		switch (face) {
			case FLAT -> {
				// both sides, so it shows from above and below whatever the culling does
				this.extractRotatedQuad(state, camera, new Quaternionf().rotationY(r).mul(FLAT_UP), partial);
				this.extractRotatedQuad(state, camera, new Quaternionf().rotationY(r).mul(FLAT_DOWN), partial);
				return;
			}
			case LINE -> {
				if (axis == null) return;
				// the quad's x runs along the line, its front turns to the camera around the line
				org.joml.Vector3f toCam = new org.joml.Vector3f(0, 0, 1).rotate(camera.rotation());
				org.joml.Vector3f n = new org.joml.Vector3f(toCam).sub(new org.joml.Vector3f(axis).mul(toCam.dot(axis)));
				if (n.lengthSquared() < 1e-6f) n.set(Math.abs(axis.y) < 0.9f ? 0 : 1, Math.abs(axis.y) < 0.9f ? 1 : 0, 0)
						.sub(new org.joml.Vector3f(axis).mul(Math.abs(axis.y) < 0.9f ? axis.y : axis.x));
				n.normalize();
				org.joml.Vector3f up = new org.joml.Vector3f(n).cross(axis).normalize();
				q.setFromNormalized(new org.joml.Matrix3f(axis, up, n));
				this.extractRotatedQuad(state, camera, q, partial);
				return;
			}
			case UPRIGHT -> {
				// standing upright like a column; looking down from high above (after a mace jump) it would be
				// seen edge-on and vanish, so then it faces the camera fully
				org.joml.Vector3f look = new org.joml.Vector3f(0, 0, -1).rotate(camera.rotation());
				if (Math.abs(look.y) > 0.7f) SingleQuadParticle.FacingCameraMode.LOOKAT_XYZ.setRotation(q, camera, partial);
				else SingleQuadParticle.FacingCameraMode.LOOKAT_Y.setRotation(q, camera, partial);
			}
			default -> {
				SingleQuadParticle.FacingCameraMode.LOOKAT_XYZ.setRotation(q, camera, partial);
				if (r != 0) q.rotateZ(r);
			}
		}
		this.extractRotatedQuad(state, camera, q, partial);
	}

	@Override
	protected int getLightCoords(float partial) {
		return lightNumbers();
	}

	/**
	 * Full bright. With our soft shader a piece that fades out towards the ground gets the height of the ground
	 * under the camera instead (it needs no light numbers, it is always fully lit): the shader fades it out there.
	 */
	private int lightNumbers() {
		// with "Improved Transparency" the game draws all pieces with its own shader, which needs real light numbers
		if (!Double.isNaN(fadeAt) && softLayer != null && layer() == softLayer && !Minecraft.getInstance().options.improvedTransparency().get()) {
			double d = fadeAt - Minecraft.getInstance().gameRenderer.mainCamera().position().y;
			int u = 8192 + (int) Math.round(Math.max(-22000, Math.min(22000, d * 32)));
			return (GROUND_MARK << 16) | u;
		}
		return 15728880;
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return layer();
	}

	/** For the test: true when the pieces are drawn with our soft shader. */
	static boolean soft() {
		return layer() == softLayer && softLayer != null;
	}

	/** Shaders are compiled again after the resources were loaded again. */
	static void reset() {
		softState = 0;
	}

	static SingleQuadParticle.Layer layer() {
		if (softState == 0) {
			softState = -1;
			try {
				if (softPipeline == null) softPipeline = com.mojang.renderpearl.api.pipeline.RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
						.withLocation(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "pipeline/soft_fx"))
						.withVertexShader(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "core/soft_fx"))
						.withFragmentShader(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "core/soft_fx"))
						.withColorTargetState(new com.mojang.renderpearl.api.pipeline.ColorTargetState(com.mojang.renderpearl.api.pipeline.BlendFunction.TRANSLUCENT))
						.withDepthStencilState(new com.mojang.renderpearl.api.pipeline.DepthStencilState(com.mojang.renderpearl.api.pipeline.DepthStencilState.DEFAULT.depthTest(), false))
						.build();
				if (com.mojang.blaze3d.systems.RenderSystem.getCompiledPipelineNullable(softPipeline) != null) {
					if (softLayer == null) softLayer = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_ITEMS, softPipeline, RenderPipelines.OIT_PARTICLE);
					softState = 1;
				} else PackMixerClient.LOGGER.warn("Soft effect shader does not work on this graphics card, using the normal one");
			} catch (Throwable e) {
				PackMixerClient.LOGGER.warn("Soft effect shader failed: {}", e.toString());
			}
		}
		return softState == 1 && !shaderPack() ? softLayer : LAYER;
	}

	/** Iris with a shader pack draws particles its own way: then the game's layer. Checked every 2 seconds. */
	private static boolean shaderPack() {
		long now = System.currentTimeMillis();
		if (now - shaderPackCheck > 2000) {
			shaderPackCheck = now;
			boolean on = false;
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					Object api = c.getMethod("getInstance").invoke(null);
					on = Boolean.TRUE.equals(c.getMethod("isShaderPackInUse").invoke(api));
				} catch (Throwable e) {
					on = true; // can't tell: better the game's layer
				}
			}
			shaderPack = on;
		}
		return shaderPack;
	}

	@Override
	public ParticleRenderType getGroup() {
		return ParticleRenderType.SINGLE_QUADS;
	}
}
