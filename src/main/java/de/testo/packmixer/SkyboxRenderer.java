package de.testo.packmixer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Draws custom sky boxes in the OptiFine / MCPatcher format ({@code optifine/sky/world0/skyN.properties} + png),
 * so imported sky packs work and the built-in packs can bring their own skies.
 */
public final class SkyboxRenderer {
	record Layer(Identifier texture, int startFadeIn, int endFadeIn, int startFadeOut, int endFadeOut,
			boolean additive, boolean rotate, float speed, Vector3f axis) {
	}

	private static List<Layer> overworld = List.of();
	private static List<Layer> end = List.of();
	private static final List<Identifier> loadedTextures = new ArrayList<>();
	private static volatile boolean dirty = true;
	private static List<String> lastPacks;
	/** One box per texture size: the UVs stay half a pixel inside every face (no lines from the neighbouring face). */
	private static final java.util.Map<Long, GpuBuffer> boxes = new java.util.HashMap<>();

	/** Called after the resource packs were (re)applied. */
	public static void markDirty() {
		dirty = true;
	}

	// ======================================================================= loading

	private static void ensureLoaded(Minecraft mc) {
		List<String> packs = new ArrayList<>(mc.getResourcePackRepository().getSelectedIds());
		if (!dirty && packs.equals(lastPacks)) return;
		if (mc.gui.overlay() != null) return; // resources are still reloading
		dirty = false;
		lastPacks = packs;
		LiveSky.reset();
		FxParticle.reset();
		String skyPack = null; // the pack the overworld sky comes from
		for (Identifier id : loadedTextures) mc.getTextureManager().release(id);
		loadedTextures.clear(); DoomLightning.reset(); DoomAtmosphere.vortex=null;
		List<Layer> w0 = new ArrayList<>(), w1 = new ArrayList<>();
		try {
			// Only the highest pack that has a sky decides it (per world). Files of several sky packs are never mixed:
			// otherwise layers a lower pack has more of would stay in between the ones of the pack on top.
			List<String> order = new ArrayList<>();
			mc.getResourceManager().listPacks().forEach(p -> order.add(p.packId())); // lowest first
			for (int world = 0; world <= 1; world++) {
				String folder = "/world" + world + "/";
				Map<Identifier, List<Resource>> stacks = new java.util.HashMap<>();
				for (String root : new String[]{"optifine/sky", "mcpatcher/sky"})
					stacks.putAll(mc.getResourceManager().listResourceStacks(root, id -> id.getNamespace().equals("minecraft")
							&& id.getPath().contains(folder) && id.getPath().endsWith(".properties")
							&& id.getPath().substring(id.getPath().lastIndexOf('/') + 1).startsWith("sky")));
				String top = null;
				int topIndex = -1;
				for (List<Resource> stack : stacks.values())
					for (Resource r : stack) {
						int i = order.indexOf(r.sourcePackId());
						if (i > topIndex) { topIndex = i; top = r.sourcePackId(); }
					}
				if (top == null) continue;
				if (world == 0 && top.equals(PackMixerConfig.OUTPUT_PACK_ID)) skyPack = PackMixerConfig.loadSelection().get("sky");
				List<Identifier> ids = new ArrayList<>(stacks.keySet());
				// OptiFine folder first; the old MCPatcher folder only if the pack has nothing in the OptiFine one
				boolean hasOptifine = false;
				for (Identifier id : ids)
					if (id.getPath().startsWith("optifine/") && fromPack(stacks.get(id), top) != null) hasOptifine = true;
				ids.sort(Comparator.comparingInt(SkyboxRenderer::number));
				for (Identifier id : ids) {
					if (hasOptifine && id.getPath().startsWith("mcpatcher/")) continue;
					Resource res = fromPack(stacks.get(id), top);
					if (res == null) continue;
					Layer layer = parse(mc, id, res);
					if (layer != null) (world == 0 ? w0 : w1).add(layer);
				}
			}
			if(DoomAtmosphere.vortex!=null){
                for(Identifier id:List.of(DoomAtmosphere.VEIL,DoomAtmosphere.EYE)){
                    DoomAtmosphere.bake(mc,id);
                    loadedTextures.add(id);
                    w0.add(new Layer(id,-1,-1,-1,-1,false,false,0,new Vector3f(0,1,0)));
                }
            }
            // load the (often big) pictures now, not the first time they fade in (that would make the game stutter at dusk)
			LiveSky.select(skyPack);
			if (!LiveSky.active()) for (Layer l : w0) { // (drawn live: the pictures are not needed)
				var gt = mc.getTextureManager().getTexture(l.texture).getTexture();
				box(gt.getWidth(0), gt.getHeight(0));
			}
			for (Layer l : w1) mc.getTextureManager().getTexture(l.texture);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("Could not load custom skies: {}", e.toString());
		}
		overworld = w0;
		end = w1;
		if (!w0.isEmpty() || !w1.isEmpty()) PackMixerClient.LOGGER.info("Custom sky: {} overworld / {} end layers ({})", w0.size(), w1.size(),
				w0.isEmpty() ? w1.get(0).texture : w0.get(0).texture);
	}

	private static Resource fromPack(List<Resource> stack, String pack) {
		if (stack == null) return null;
		for (Resource r : stack) if (r.sourcePackId().equals(pack)) return r;
		return null;
	}

	private static int number(Identifier id) {
		String p = id.getPath();
		String digits = p.substring(p.lastIndexOf('/') + 1).replaceAll("\\D", "");
		try {
			return digits.isEmpty() ? 0 : Integer.parseInt(digits);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static Layer parse(Minecraft mc, Identifier id, Resource res) {
		Properties p = new Properties();
		try (InputStream in = res.open()) {
			String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			p.load(new java.io.StringReader(raw));
			if(raw.contains("Doom: green vortex"))p.setProperty("testo.vortex","true");
            if(raw.contains("Doom: green storm")||raw.contains("Doom: eclipsed green moon"))p.setProperty("testo.storm","true");
		} catch (Exception e) {
			return null;
		}
		String path = id.getPath();
		String folder = path.substring(0, path.lastIndexOf('/') + 1);
		String source = p.getProperty("source", "./" + path.substring(folder.length()).replace(".properties", ".png")).trim();
		Identifier tex;
		if (source.startsWith("./")) tex = Identifier.withDefaultNamespace(folder + source.substring(2));
		else if (source.contains(":")) tex = Identifier.tryParse(source);
		else if (source.startsWith("assets/minecraft/")) tex = Identifier.withDefaultNamespace(source.substring("assets/minecraft/".length()));
		else if (source.startsWith("~/")) tex = Identifier.withDefaultNamespace("optifine/" + source.substring(2));
		else tex = Identifier.withDefaultNamespace(source.startsWith("/") ? source.substring(1) : source);
		if (tex == null || mc.getResourceManager().getResource(tex).isEmpty()) return null;
		if("true".equals(p.getProperty("testo.vortex")))DoomAtmosphere.vortex=tex;
            if("true".equals(p.getProperty("testo.storm")))tex=DoomLightning.load(mc,tex);
		loadedTextures.add(tex);
		mc.getTextureManager().getTexture(tex); // upload now: 26.x can't upload textures while the sky is being drawn
		String blend = p.getProperty("blend", "add").trim().toLowerCase(java.util.Locale.ROOT);
		boolean additive = blend.equals("add") || blend.equals("screen") || blend.equals("dodge");
		float speed = parseFloat(p.getProperty("speed"), 1f);
		Vector3f axis = new Vector3f(0, 0, 1);
		String ax = p.getProperty("axis");
		if (ax != null) {
			String[] parts = ax.trim().split("\\s+");
			if (parts.length == 3) {
				axis = new Vector3f(parseFloat(parts[0], 0), parseFloat(parts[1], 0), parseFloat(parts[2], 1));
				if (axis.lengthSquared() < 1e-6f) axis.set(0, 0, 1);
				axis.normalize();
			}
		}
		int sIn = time(p.getProperty("startFadeIn")), eIn = time(p.getProperty("endFadeIn"));
		int sOut = time(p.getProperty("startFadeOut")), eOut = time(p.getProperty("endFadeOut"));
		if (sOut < 0 && sIn >= 0 && eIn >= 0 && eOut >= 0) sOut = norm(eOut - (eIn - sIn));
		return new Layer(tex, sIn, eIn, sOut, eOut, additive, !"false".equalsIgnoreCase(p.getProperty("rotate", "true").trim()), speed, axis);
	}

	private static float parseFloat(String s, float def) {
		try {
			return s == null ? def : Float.parseFloat(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	/** "hh:mm" -> world ticks (06:00 = 0). */
	private static int time(String s) {
		if (s == null) return -1;
		String[] t = s.trim().split(":");
		if (t.length != 2) return -1;
		try {
			int h = Integer.parseInt(t[0].trim()), m = Integer.parseInt(t[1].trim());
			return norm((h - 6) * 1000 + m * 1000 / 60);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static int norm(int t) {
		return Math.floorMod(t, 24000);
	}

	private static boolean between(int t, int a, int b) {
		return a <= b ? t >= a && t <= b : t >= a || t <= b;
	}

	static float fade(Layer l, int t) {
		if (l.startFadeIn < 0 || l.endFadeIn < 0 || l.endFadeOut < 0) return 1f;
		if (between(t, l.startFadeIn, l.endFadeIn)) return norm(t - l.startFadeIn) / (float) Math.max(1, norm(l.endFadeIn - l.startFadeIn));
		if (between(t, l.endFadeIn, l.startFadeOut)) return 1f;
		if (between(t, l.startFadeOut, l.endFadeOut)) return 1f - norm(t - l.startFadeOut) / (float) Math.max(1, norm(l.endFadeOut - l.startFadeOut));
		return 0f;
	}

	// ======================================================================= drawing

	/** Overworld: after the sky colour, before sun / moon / stars (inside the vanilla sky render pass). */
	public static boolean renderOverworld(RenderPass pass, float sunAngle, float rainBrightness) {
		if (LiveSky.render(Minecraft.getInstance(), pass, rainBrightness)) return true; // brings its own sun, moon and stars
		render(pass, overworldLayers(), sunAngle, rainBrightness);
		return false;
	}

	/** The End: on top of the vanilla end sky. */
	public static void renderEnd(RenderPass pass) {
		render(pass, end, 0f, 1f);
	}

	private static List<Layer> overworldLayers() {
		return overworld;
	}

	/** Every client tick (outside of rendering): (re)load the sky layers and their textures. */
	public static void tick(Minecraft mc) {
		try {
			ensureLoaded(mc);
            // RenderPearl must receive uploads outside the open sky render pass.
            if(mc.level!=null && mc.gui.overlay()==null && !overworld.isEmpty()){
                int time=(int)Math.floorMod(mc.level.getOverworldClockTime(),24000L);
                for(Layer l:overworld)if(fade(l,time)>0)DoomLightning.update(l.texture);
            }
		} catch (Throwable e) {
			PackMixerClient.LOGGER.warn("Custom sky could not be loaded", e);
		}
	}

	private static com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline;
	private static boolean pipelineFailed;

	/**
	 * Like the end sky, but it checks the depth and never writes it: the sky box sits behind everything (further than
	 * the render distance), so it only shows where nothing else is - also when Sodium / Iris draw the sky after the
	 * world (then a sky without depth check would cover the whole world).
	 */
	private static com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline() {
		if (pipeline != null) return pipeline;
		if (!pipelineFailed) {
			try {
				pipeline = com.mojang.renderpearl.api.pipeline.RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
						.withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.PROJECTION)
						.withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.DYNAMIC_TRANSFORMS)
						.withLocation(Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "pipeline/custom_sky"))
						.withVertexShader("core/position_tex_color")
						.withFragmentShader("core/position_tex_color")
						.withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.SAMPLER0)
						.withColorTargetState(new com.mojang.renderpearl.api.pipeline.ColorTargetState(com.mojang.renderpearl.api.pipeline.BlendFunction.TRANSLUCENT))
						.withDepthStencilState(new com.mojang.renderpearl.api.pipeline.DepthStencilState(com.mojang.renderpearl.api.pipeline.CompareOp.GREATER_THAN_OR_EQUAL, false))
						.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
						.withPrimitiveTopology(PrimitiveTopology.QUADS)
						.build();
				return pipeline;
			} catch (Throwable e) {
				pipelineFailed = true;
				PackMixerClient.LOGGER.warn("Custom sky pipeline could not be made, using the end sky one", e);
			}
		}
		return RenderPipelines.END_SKY;
	}

	/** How far away the sky box is: behind the furthest chunks, but in front of the far plane (4 x render distance). */
	static float boxDistance(Minecraft mc) {
		return Math.max(160f, mc.options.getEffectiveRenderDistance() * 16f * 1.6f);
	}

	private static void render(RenderPass pass, List<Layer> layers, float sunAngle, float rain) {
		if (layers.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		try {
			int time = (int) Math.floorMod(mc.level.getOverworldClockTime(), 24000L);
			RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
			GpuBuffer indices = quads.getBuffer(36);
			for (Layer l : layers) {
				double stormTime=DoomAtmosphere.seconds();
                // our skies stay in the rain (Doom is a storm anyway), other skies fade into the grey rain sky as before
                float wet = SkyWeather.colors() != null ? 1f - (1f - Math.max(0f, Math.min(1f, rain))) * 0.3f : rain;
                float b = Math.max(0f, Math.min(1f, fade(l, time) * wet))*DoomAtmosphere.opacity(l.texture,stormTime);
				if (b < 1e-4f) continue;
				AbstractTexture tex = mc.getTextureManager().getTexture(l.texture);
				var gt = tex.getTexture();
				GpuBuffer box = box(gt.getWidth(0), gt.getHeight(0));
				Matrix4fStack mv = RenderSystem.getModelViewStack();
				mv.pushMatrix();
				try {
				if(l.texture.equals(DoomAtmosphere.vortex)||l.texture.equals(DoomAtmosphere.EYE)||l.texture.equals(DoomAtmosphere.VEIL))
                    mv.rotateY(DoomAtmosphere.angle(l.texture,stormTime));
                else if (l.rotate) mv.rotate(sunAngle * l.speed, l.axis);
				mv.rotateY((float) Math.toRadians(-90));
				mv.scale(boxDistance(mc) / 100f); // the box is 100 big: move it behind the world
				GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(mv), new Vector4f(1f, 1f, 1f, b));
				pass.pushDebugGroup(() -> "Testohd sky");
				pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline()));
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("DynamicTransforms", transform);
				pass.setUniform("Sampler0", tex.getTextureView(), tex.getSampler());
				pass.setVertexBuffer(0, box.slice());
				pass.setIndexBuffer(indices, quads.type());
				pass.drawIndexed(36, 1, 0, 0, 0);
				pass.popDebugGroup();
				} finally { mv.popMatrix(); }
			}
		} catch (Throwable e) {
			PackMixerClient.LOGGER.warn("Custom sky failed, turning it off: {}", e.toString());
			overworld = List.of();
			end = List.of();
		}
	}

	/** The 6 faces exactly like OptiFine lays them out in the 3x2 image. */
	static GpuBuffer box(int w, int h) {
		return boxes.computeIfAbsent(((long) w << 32) | h, k -> buildBox(0.5f / Math.max(1, w), 0.5f / Math.max(1, h)));
	}

	private static GpuBuffer buildBox(float du, float dv) {
		VertexFormat format = DefaultVertexFormat.POSITION_TEX_COLOR;
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(24 * format.getVertexSize())) {
			BufferBuilder b = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
			for (int side : new int[]{4, 1, 0, 5, 2, 3}) {
				float tx = (side % 3) / 3f, ty = (side / 3) / 2f;
				vertex(b, side, -1, -1, tx + du, ty + dv);
				vertex(b, side, -1, 1, tx + du, ty + 0.5f - dv);
				vertex(b, side, 1, 1, tx + 1 / 3f - du, ty + 0.5f - dv);
				vertex(b, side, 1, -1, tx + 1 / 3f - du, ty + dv);
			}
			try (MeshData mesh = b.buildOrThrow()) {
				return RenderSystem.getDevice().createBuffer(() -> "Testohd sky box", 40, mesh.vertexBuffer());
			}
		}
	}

	private static void vertex(BufferBuilder b, int side, int x, int z, float u, float v) {
		double[] p = PackExtras.faceToBox(side, x * 100.0, -100.0, z * 100.0);
		b.addVertex((float) p[0], (float) p[1], (float) p[2]).setUv(u, v).setColor(-1);
	}

	private SkyboxRenderer() {
	}
}
