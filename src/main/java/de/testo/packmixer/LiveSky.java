package de.testo.packmixer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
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
import java.util.Optional;

/**
 * The live skies of the Testo packs: drawn by a shader every frame (black hole, galaxy, northern lights ...) instead
 * of a turning picture. Every pack has its own night sky and its own day sky, both in its colours
 * (skies/live.json: name, kind, [deep, main, light], tint).
 * <p>
 * To keep the frame rate up, it is not drawn completely for every frame: see {@link SkyDome}. Only while you zoom in
 * (or on a graphics card that can't do that) every frame is drawn directly, a bit smaller than the screen. If anything
 * goes wrong the pack's normal sky pictures are used.
 */
public final class LiveSky {
	/** night / day: 16 numbers each (clouds, sun or moon, planet, lightning), every pack has its own. */
	record Spec(int index, String name, int[] colors, float[] night, float[] day) {
	}

	private static final long ORIGIN = System.nanoTime();
	private static final Map<String, Spec> SPECS = new HashMap<>();
	private static final Map<String, RenderPipeline> PIPELINES = new HashMap<>();
	/** Pipelines that were compiled: true = usable. */
	private static final Map<String, Boolean> READY = new HashMap<>();
	private static volatile Spec current;
	/** The pack the overworld sky comes from (also when it is not drawn live), or null. */
	private static volatile String selected;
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

	/** Tests: all live skies of the mod in their order (not the ones of your own packs). */
	static java.util.List<Spec> all() {
		return SPECS.values().stream().filter(s -> s.index() >= 0).sorted(java.util.Comparator.comparingInt(Spec::index)).toList();
	}

	/** The sky of one of your own packs (CustomPacks): known by its name like the skies of the mod. */
	static void putCustom(Spec s) {
		SPECS.put(s.name(), s);
		if (current != null && current.name().equals(s.name())) current = s; // changed while it is in the sky
	}

	static void removeCustom(String name) {
		Spec s = SPECS.get(name);
		if (s != null && s.index() < 0) SPECS.remove(name);
	}

	/** The sky editor: this sky is drawn instead of the chosen one while the editor is open (null = none). */
	static volatile Spec preview;
	/** The sky editor: 1 = its day sky, 0 = its night sky, below 0 = by the time of day. */
	static volatile float previewDay = -1;

	/** The sky that is drawn: the one of the sky editor, else the chosen one. */
	private static Spec shown() {
		Spec p = preview;
		return p != null ? p : current;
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
		selected = pack;
		broken = false;
		if (s != null && PackMixerConfig.settings().liveSky) { // compile now, not at the first dusk
			ready("night");
			ready("day");
		}
	}

	static String selectedPack() {
		return selected;
	}

	/** True while the sky is drawn live (then sun, moon and stars of the game are left out: the sky has its own). */
	static boolean active() {
		Spec s = shown();
		return s != null && !broken && PackMixerConfig.settings().liveSky && ready("night") && ready("day");
	}

	private static boolean ready(String kind) {
		return READY.computeIfAbsent(kind, k -> {
			try {
				boolean ok = RenderSystem.getCompiledPipelineNullable(pipeline(k)) != null;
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

	static RenderPipeline pipeline(String kind) {
		return PIPELINES.computeIfAbsent(kind, k -> {
			boolean dome = k.startsWith("dome_"), toWorld = k.equals("night") || k.equals("day") || dome;
			boolean flat = k.startsWith("base_") || k.startsWith("cloud_") || k.equals("smooth");
			RenderPipeline.Builder b = RenderPipeline.builder()
					.withBindGroupLayout(BindGroupLayouts.PROJECTION)
					.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
					.withLocation(id("pipeline/live_sky_" + k))
					.withVertexShader(id(flat ? "core/testo_sky_flat" : "core/testo_sky"))
					.withFragmentShader(id("core/testo_sky_" + k))
					.withCull(false)
					.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
					.withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS)
					.withColorTargetState(new ColorTargetState(flat ? Optional.empty() : Optional.of(BlendFunction.TRANSLUCENT), com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL));
			// depth goes from 1 (near) to 0 (far) here
			if (toWorld) b.withDepthStencilState(new DepthStencilState(com.mojang.renderpearl.api.pipeline.CompareOp.GREATER_THAN_OR_EQUAL, false));
			int samplers = dome ? 4 : k.equals("show") || k.equals("smooth") ? 1 : 0;
			if (samplers > 0) {
				BindGroupLayout.Builder l = BindGroupLayout.builder();
				for (int i = 0; i < samplers; i++) l.withUniform("Sampler" + i, com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER);
				b.withBindGroupLayout(l.build());
			}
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

	private static boolean direct;

	/** Before the world is drawn: here nothing else is being drawn yet, so the pictures of the dome can be made. */
	public static void prepare(Minecraft mc) {
		if (mc.level == null || !active() || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
		try {
			direct = !domes(mc);
			if (direct) return;
			double seconds = seconds();
			float day = previewDay >= 0 ? previewDay : day(mc.level.getOverworldClockTime());
			// as fine as the screen (60 % as always counts as full quality)
			double q = Math.max(0.25, Math.min(1.0, PackMixerConfig.settings().liveSkyQuality / 100.0));
			int size = Math.max(512, Math.min(2816, (int) Math.round(mc.gameRenderer.mainRenderTarget().height * 2.85 * q / 128) * 128 + 128));
			if (day < 1f) NIGHT.update(shown(), seconds, size, testSeconds >= 0);
			if (day > 0f) DAY.update(shown(), seconds, size, testSeconds >= 0);
			SkyboxRenderer.box(1024, 1024);
			frameSeconds = seconds;
			// the one that is not in the sky right now gives its memory back
			long now = System.nanoTime();
			for (SkyDome d : new SkyDome[]{NIGHT, DAY}) if (d.used != 0 && now - d.used > 20_000_000_000L) {
				d.close();
				d.used = 0;
			}
		} catch (Throwable e) {
			broken = true;
			PackMixerClient.LOGGER.warn("Live sky failed, using the normal one: {}", e.toString());
		}
	}

	private static double frameSeconds;

	private static double seconds() {
		return testSeconds >= 0 ? testSeconds : (System.nanoTime() - ORIGIN) / 1e9 % 3600.0;
	}

	/** Draws the sky behind the world. False: use the normal sky pictures. */
	static boolean render(Minecraft mc, RenderPass pass, float rain) {
		if (mc.level == null || !active()) return false;
		Matrix4fStack mv = RenderSystem.getModelViewStack();
		mv.pushMatrix();
		try {
			mv.scale(SkyboxRenderer.boxDistance(mc) / 100f);
			Vector3f mood = SkyWeather.mood(mc, rain);
			float alpha = alpha(rain);
			float day = previewDay >= 0 ? previewDay : day(mc.level.getOverworldClockTime());
			Spec s = shown();
			if (direct || preview != null) {
				if (day < 1f) draw(pass, mv, "night", s.colors, s.night, (float) seconds(), alpha, mood);
				if (day > 0f) draw(pass, mv, "day", s.colors, s.day, (float) seconds(), alpha * day, mood);
			} else {
				if (day < 1f && NIGHT.used == 0 || day > 0f && DAY.used == 0) return false; // not made yet
				if (day < 1f) NIGHT.show(pass, mv, frameSeconds, alpha, mood);
				if (day > 0f) DAY.show(pass, mv, frameSeconds, alpha * day, mood);
			}
			return true;
		} catch (Throwable e) {
			broken = true;
			PackMixerClient.LOGGER.warn("Live sky failed, using the normal one: {}", e.toString());
			return false;
		} finally {
			mv.popMatrix();
		}
	}

	/** Tests: always draw every frame completely, as before. */
	static boolean testDirect;
	private static final SkyDome NIGHT = new SkyDome("night"), DAY = new SkyDome("day");

	private static boolean domes(Minecraft mc) {
		if (preview != null) return false; // the sky editor: every change is seen at once
		if (testDirect || Features.zoomFactor(1f) > 1.3f || mc.player != null && mc.player.isScoping()) return false; // zoomed in: every detail counts
		for (String k : new String[]{"smooth", "base_night", "cloud_night", "dome_night", "base_day", "cloud_day", "dome_day"}) if (!ready(k)) return false;
		return true;
	}

	/**
	 * How much of the sky stays in front of the game's grey rain sky. With the weather to the sky it stays (it gets the
	 * mood of the rain in its own colours instead), otherwise the grey shines through as before.
	 */
	private static float alpha(float rain) {
		if (SkyWeather.colors() != null) return 1f - (1f - Math.max(0f, Math.min(1f, rain))) * 0.12f;
		return Math.max(0.35f, Math.min(1f, rain));
	}

	/** Rain, snow and lightning for the shaders (ColorModulator y and w, see {@link SkyWeather#mood}). */
	static Vector4f modulator(float seconds, float alpha, Vector3f mood) {
		return new Vector4f(seconds, Math.min(1f, mood.x), alpha, Math.min(0.99f, mood.y) + (float) Math.floor(Math.min(1f, mood.z) * 63f + 0.5f));
	}

	/**
	 * How long the clouds may be drawn out at most. Some skies (V4 Pfirsich, V2 Sand, V1 White ...) had up to 3.2: overhead
	 * their clouds became smeared brush strokes with jagged edges. Up to here they still look like long streaks.
	 */
	static final float STRETCH_MAX = 2.0f;

	/** The numbers of a sky as the shaders expect them. */
	static Matrix4f numbers(int[] colors, float[] v) {
		Matrix4f m = new Matrix4f();
		m.setColumn(0, new Vector4f(colors[0], colors[1], colors[2], v[14])); // 24 bit colours fit exactly into a float
		m.setColumn(1, new Vector4f(v[0], v[1], Math.min(v[2], STRETCH_MAX), v[3]));
		m.setColumn(2, new Vector4f(v[4], v[5], v[6], v[7]));
		m.setColumn(3, new Vector4f(v[8], v[9], v[10], v[11]));
		return m;
	}

	static Vector3f rest(float[] v) {
		return new Vector3f(v[12], v[13], v[15]);
	}

	private static void draw(RenderPass pass, Matrix4fStack mv, String kind, int[] colors, float[] v, float seconds, float alpha, Vector3f mood) {
		GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(mv), modulator(seconds, alpha, mood), rest(v), numbers(colors, v));
		RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS);
		GpuBuffer indices = quads.getBuffer(36);
		pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline(kind)));
		RenderSystem.bindDefaultUniforms(pass);
		pass.setUniform("DynamicTransforms", transform);
		pass.setVertexBuffer(0, SkyboxRenderer.box(1024, 1024).slice());
		pass.setIndexBuffer(indices, quads.type());
		pass.drawIndexed(36, 1, 0, 0, 0);
	}

	// ======================================================================= menu

	/** Picture of a pack's live sky for the menu (left half night, right half day), or null. */
	static Identifier picture(String pack) {
		Spec s = PackMixerConfig.settings().liveSky ? of(pack) : null;
		return s == null || s.index < 0 ? null : JpgTexture.of("gui/sky/" + s.index);
	}

	private LiveSky() {
	}
}
