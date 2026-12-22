package de.testo.packmixer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * The live skies of the Testo packs: drawn by a shader every frame (black hole, galaxy, northern lights ...) instead
 * of a turning picture. Every pack has its own night sky and its own day sky, both in its colours
 * (skies/live.json: name, kind, [deep, main, light], tint).
 * <p>
 * To keep the frame rate up, the sky is drawn a bit smaller than the screen and then put behind the world. If
 * anything goes wrong the pack's normal sky pictures are used.
 */
final class LiveSky {
	/** night / day: 16 numbers each (clouds, sun or moon, planet, lightning), every pack has its own. */
	record Spec(int index, String name, int[] colors, float[] night, float[] day) {
	}

	private static final long ORIGIN = System.nanoTime();
	private static final Map<String, Spec> SPECS = new HashMap<>();
	private static final Map<String, RenderPipeline> PIPELINES = new HashMap<>();
	/** Pipelines that were compiled: true = usable. */
	private static final Map<String, Boolean> READY = new HashMap<>();
	private static RenderPipeline show;
	private static TextureTarget target;
	private static volatile Spec current;
	private static boolean broken;
	/** Tests: a fixed moment of the animation (seconds), or below 0. */
	static double testSeconds = -1;

	static {
		try (InputStream in = LiveSky.class.getResourceAsStream("/assets/" + PackMixerClient.MOD_ID + "/skies/live.json")) {
			int i = 0;
			for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray()) {
				JsonArray a = e.getAsJsonArray(), c = a.get(1).getAsJsonArray();
				Spec s = new Spec(i++, a.get(0).getAsString(), new int[]{c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt()},
						floats(a.get(2).getAsJsonArray()), floats(a.get(3).getAsJsonArray()));
				SPECS.put(s.name, s);
			}
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Live skies could not be read: {}", e.toString());
		}
	}

	/** Tests: all live skies in their order. */
	static java.util.List<Spec> all() {
		return SPECS.values().stream().sorted(java.util.Comparator.comparingInt(Spec::index)).toList();
	}

	/** Tests: do both skies of a pack work on this graphics card? */
	static boolean works(Spec s) {
		return ready("night") && ready("day");
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[16];
		for (int i = 0; i < 16; i++) f[i] = a.get(i).getAsFloat();
		return f;
	}

	/** The live sky of a pack, or null (packs of others, Doom with its own storm). */
	static Spec of(String pack) {
		if (pack == null) return null;
		return SPECS.get(pack.startsWith("Testo ") ? pack.substring(6) : pack);
	}

	/** Called when the skies were loaded again: which pack the overworld sky comes from (null = no Testo pack). */
	static void select(String pack) {
		Spec s = of(pack);
		current = s;
		broken = false;
		if (s != null && PackMixerConfig.settings().liveSky) { // compile now, not at the first dusk
			ready("night");
			ready("day");
			ready("show");
		}
	}

	/** True while the sky is drawn live (then sun, moon and stars of the game are left out: the sky has its own). */
	static boolean active() {
		Spec s = current;
		return s != null && !broken && PackMixerConfig.settings().liveSky && ready("night") && ready("day") && ready("show");
	}

	private static boolean ready(String kind) {
		return READY.computeIfAbsent(kind, k -> {
			try {
				boolean ok = RenderSystem.getDevice().precompilePipeline(pipeline(k)).isValid();
				if (!ok) PackMixerClient.LOGGER.warn("Live sky shader {} does not work on this graphics card", k);
				return ok;
			} catch (Throwable e) {
				PackMixerClient.LOGGER.warn("Live sky shader {} failed: {}", k, e.toString());
				return false;
			}
		});
	}

	/** Compiled shaders are thrown away when resources reload. */
	static void reset() {
		READY.clear();
	}

	private static RenderPipeline pipeline(String kind) {
		return PIPELINES.computeIfAbsent(kind, k -> {
			boolean toWorld = k.equals("show");
			RenderPipeline.Builder b = RenderPipeline.builder()
					.withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
					.withUniform("Projection", UniformType.UNIFORM_BUFFER)
					.withLocation(id("pipeline/live_sky_" + k))
					.withVertexShader(id("core/testo_sky"))
					.withFragmentShader(id("core/testo_sky_" + k))
					.withBlend(BlendFunction.TRANSLUCENT)
					.withDepthTestFunction(toWorld ? DepthTestFunction.LEQUAL_DEPTH_TEST : DepthTestFunction.NO_DEPTH_TEST)
					.withDepthWrite(false)
					.withCull(false)
					.withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS);
			if (toWorld) b.withSampler("Sampler0");
			return b.build();
		});
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, path);
	}

	/** 1 = day sky, 0 = night sky, in between at dusk and dawn. */
	static float day(long time) {
		int t = (int) Math.floorMod(time, 24000L);
		if (t < 12000) return 1f;
		if (t < 13400) return 1f - smooth((t - 12000) / 1400f);
		if (t < 22600) return 0f;
		return smooth((t - 22600) / 1400f);
	}

	private static float smooth(float x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}

	private static double auto = 1;
	private static long nextCheck;

	/** Slow computers: the sky picture gets smaller by itself until the game runs well again (checked twice a second). */
	private static double adapt(Minecraft mc) {
		long now = System.nanoTime();
		if (testSeconds >= 0 || now < nextCheck) return testSeconds >= 0 ? 1 : auto;
		nextCheck = now + 500_000_000L;
		int limit = mc.options.framerateLimit().get(), fps = mc.getFps();
		double low = Math.min(75, limit * 0.8);
		if (fps > 0 && fps < low) auto = Math.max(0.45, auto - 0.1);
		else if (fps > low * 1.6) auto = Math.min(1, auto + 0.05);
		return auto;
	}

	/** Draws the sky behind the world. False: use the normal sky pictures. */
	static boolean render(Minecraft mc, float rain) {
		if (mc.level == null || !active()) return false;
		Spec s = current;
		try {
			int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
			double q = Math.max(0.25, Math.min(1.0, PackMixerConfig.settings().liveSkyQuality / 100.0 * adapt(mc)));
			int tw = Math.max(16, (int) Math.round(w * q)), th = Math.max(16, (int) Math.round(h * q));
			if (target == null) target = new TextureTarget("Testo live sky", tw, th, false);
			else if (target.width != tw || target.height != th) target.resize(tw, th);
			float seconds = testSeconds >= 0 ? (float) testSeconds : (float) ((System.nanoTime() - ORIGIN) / 1e9 % 3600.0);
			float day = day(mc.level.getDayTime());
			GpuTextureView small = target.getColorTextureView();
			if (day < 1f) draw("night", s.colors, s.night, seconds, 1f, small, true);
			if (day > 0f) draw("day", s.colors, s.day, seconds, day, small, day >= 1f);

			// into the world: only where nothing else is
			Matrix4fStack mv = RenderSystem.getModelViewStack();
			mv.pushMatrix();
			try {
				mv.scale(SkyboxRenderer.boxDistance(mc) / 100f);
				float alpha = Math.max(0.35f, Math.min(1f, rain)); // rain: the grey of the game shines through
				GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(mv,
						new Vector4f(1f / w, 1f / h, alpha, 1f), new Vector3f(), new Matrix4f());
				RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
				GpuBuffer indices = quads.getBuffer(36);
				try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Testo live sky",
						mc.getMainRenderTarget().getColorTextureView(), OptionalInt.empty(),
						mc.getMainRenderTarget().getDepthTextureView(), OptionalDouble.empty())) {
					pass.setPipeline(pipeline("show"));
					RenderSystem.bindDefaultUniforms(pass);
					pass.setUniform("DynamicTransforms", transform);
					pass.bindTexture("Sampler0", small, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
					pass.setVertexBuffer(0, SkyboxRenderer.box(1024, 1024));
					pass.setIndexBuffer(indices, quads.type());
					pass.drawIndexed(0, 0, 36, 1);
				}
			} finally {
				mv.popMatrix();
			}
			return true;
		} catch (Throwable e) {
			broken = true;
			PackMixerClient.LOGGER.warn("Live sky failed, using the normal one: {}", e.toString());
			return false;
		}
	}

	private static void draw(String kind, int[] colors, float[] v, float seconds, float alpha, GpuTextureView to, boolean clear) {
		Matrix4f m = new Matrix4f();
		m.setColumn(0, new Vector4f(colors[0], colors[1], colors[2], v[14])); // 24 bit colours fit exactly into a float
		m.setColumn(1, new Vector4f(v[0], v[1], v[2], v[3]));
		m.setColumn(2, new Vector4f(v[4], v[5], v[6], v[7]));
		m.setColumn(3, new Vector4f(v[8], v[9], v[10], v[11]));
		GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrix(),
				new Vector4f(seconds, 0f, alpha, 0f), new Vector3f(v[12], v[13], v[15]), m);
		RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		GpuBuffer indices = quads.getBuffer(36);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Testo live sky " + kind,
				to, clear ? OptionalInt.of(0xFF000000) : OptionalInt.empty())) {
			pass.setPipeline(pipeline(kind));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transform);
			pass.setVertexBuffer(0, SkyboxRenderer.box(1024, 1024));
			pass.setIndexBuffer(indices, quads.type());
			pass.drawIndexed(0, 0, 36, 1);
		}
	}

	// ======================================================================= menu

	/** Picture of a pack's live sky for the menu (left half night, right half day), or null. */
	static Identifier picture(String pack) {
		Spec s = PackMixerConfig.settings().liveSky ? of(pack) : null;
		return s == null ? null : id("textures/gui/sky/" + s.index + ".png");
	}

	private LiveSky() {
	}
}
