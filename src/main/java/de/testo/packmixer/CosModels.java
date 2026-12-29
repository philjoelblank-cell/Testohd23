package de.testo.packmixer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The 3D cosmetics: real models with bones (like Blockbench), HD textures and a glowing layer, animated per bone
 * (wings beat, ears and tassels sway, halos float and turn). Made by the generator into
 * assets/testohd_styles/cosmetics/&lt;id&gt;.json + textures/cosmetic/&lt;id&gt;.png (+ _glow.png).
 * <p>
 * Coordinates are skin pixels times "dens" in the space of the head or the body, so every piece is built to sit
 * right on the skin's outer layer.
 */
final class CosModels {
	private static final int BRIGHT = 15728880;
	private static final Map<String, Def> CACHE = new HashMap<>();

	/** What a model needs to move: time in ticks, how much it is flying (0..1) and crouching (0..1), its speed. */
	static final class State {
		float t;
		float flap;
		float crouch;
		float speed;
		/** How far back the legs swing (smoothed, never below the leg that is behind), for cloaks: see work/mantle/sim.py. */
		float leg;
		/** How far the left / right arm swings back (radians), for the cloak strips behind the arms. */
		float armL, armR;
		/** Pets: walk cycle (radians) and how far they sit down (0..1). */
		float walkPos, sit, hop, speech;
	}

	record Anim(int type, int axis, float amp, float amp2, float speed, float speed2, float phase, float open, float fold, float walk, float leg, float sideL, float sideR, float sideB,
			float gait, float gk, float gabs, float sit) {
		static final int ROT = 0, POS = 1, SPIN = 2;

		float value(State s) {
			float sp = speed + (speed2 - speed) * s.flap;
			if (type == SPIN) return s.t * sp;
			float a = amp + (amp2 - amp) * s.flap;
			// pets: legs, bounce and ears follow the walk cycle; sitting down
			float pet = 0.0F;
			if (gait != 0.0F || gabs != 0.0F) {
				float w = (float) Math.sin(s.walkPos * gk + phase);
				pet = (gait * w + gabs * Math.abs(w)) * s.speed;
			}
			pet += sit * s.sit;
			return pet + a * (float) Math.sin(s.t * sp + phase) + open * s.flap + fold * s.crouch + walk * s.speed + leg * s.leg
					+ sideL * Math.max(s.leg, 2.0F * s.armL) + sideR * Math.max(s.leg, 2.0F * s.armR)
					// one connected cape: lifted by the legs or by whichever arm swings back, so neither goes through it
					+ sideB * Math.max(s.leg, 2.0F * Math.max(s.armL, s.armR));
		}
	}

	static final class CosModel extends Model<State> {
		final Map<ModelPart, List<Anim>> anims;

		private final TungRig tung;

		CosModel(ModelPart root, Map<ModelPart, List<Anim>> anims, String id) {
			super(root, RenderTypes::entityTranslucent);
			this.anims = anims;
			tung = "pet_tung".equals(id) ? new TungRig(root) : null;
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s); // back to the rest pose
			if (tung != null) tung.apply(s);
			for (Map.Entry<ModelPart, List<Anim>> e : anims.entrySet()) {
				ModelPart p = e.getKey();
				for (Anim a : e.getValue()) {
					float v = a.value(s);
					if (a.type == Anim.POS) {
						if (a.axis == 0) p.x += v;
						else if (a.axis == 1) p.y += v;
						else p.z += v;
					} else {
						if (a.axis == 0) p.xRot += v;
						else if (a.axis == 1) p.yRot += v;
						else p.zRot += v;
					}
				}
			}
		}
	}

	static final class Def {
		final String attach;
		final float dens;
		final CosModel model;
		final Identifier tex, glow;
		/** The pictures, unpacked but not on the graphics card yet. */
		private com.mojang.blaze3d.platform.NativeImage texImage, glowImage;
		private long used = System.nanoTime();

		Def(String attach, float dens, CosModel model, Identifier tex, Identifier glow) {
			this.attach = attach;
			this.dens = dens;
			this.model = model;
			this.tex = tex;
			this.glow = glow;
		}
	}

	/** Cosmetics of players this near (blocks) are loaded, so they are there when you turn around. */
	static final double NEAR = 72;
	/** What nobody needed for this long (nanoseconds) is let go again. */
	static final long KEEP = 30_000_000_000L;
	/** Reads and unpacks models, capes and pets in the background. */
	static final java.util.concurrent.Executor LOADER = java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "Testo cosmetics loader");
		t.setDaemon(true);
		t.setPriority(Thread.NORM_PRIORITY - 1);
		return t;
	});
	private static final Map<String, Boolean> EXISTS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Map<String, java.util.concurrent.CompletableFuture<Def>> LOADING = new HashMap<>();

	/** True if this cosmetic has a 3D model (without loading it). */
	static boolean has(String id) {
		return EXISTS.computeIfAbsent(id, k -> CosModels.class.getResource("/assets/" + PackMixerClient.MOD_ID + "/cosmetics/" + k + ".json") != null);
	}

	/** The model for a cosmetic, loaded at once if needed (menus); null if it has none (then the old item model is used). */
	static Def get(String id) {
		Def d = CACHE.get(id);
		if (d == null) {
			if (!has(id)) return null;
			var job = LOADING.remove(id);
			d = finish(id, job != null ? job.join() : read(id));
		}
		if (d != null) d.used = System.nanoTime();
		return d;
	}

	/** The model if it is there; otherwise it starts loading in the background and null is returned until then. */
	static Def ready(String id) {
		Def d = CACHE.get(id);
		if (d != null) d.used = System.nanoTime();
		else if (has(id) && !LOADING.containsKey(id))
			LOADING.put(id, java.util.concurrent.CompletableFuture.supplyAsync(() -> read(id), LOADER));
		return d;
	}

	/** Models in the world come from the background; menu figures need them at once. */
	static Def forFigure(String id, boolean menu) {
		return menu ? get(id) : ready(id);
	}

	/** Once per tick, outside of rendering: loads what players near you wear, lets go of what nobody wears any more. */
	static void tick(net.minecraft.client.Minecraft mc) {
		if (mc.level != null && mc.player != null)
			for (var p : mc.level.players()) {
				if (p != mc.player && p.distanceToSqr(mc.player) > NEAR * NEAR) continue;
				Cosmetics.Loadout l = Cosmetics.of(p.getUUID());
				if (!l.isEmpty()) for (Cosmetics.Slot s : Cosmetics.Slot.values()) if (s != Cosmetics.Slot.CAPE && s != Cosmetics.Slot.PET && !l.get(s).isEmpty()) ready(l.get(s));
				String[] pet = Pets.of(p.getUUID());
				if (pet != null) ready(pet[0]);
			}
		// one finished model per tick goes to the graphics card
		for (var it = LOADING.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			if (!e.getValue().isDone()) continue;
			it.remove();
			finish(e.getKey(), e.getValue().join());
			break;
		}
		long now = System.nanoTime();
		CACHE.entrySet().removeIf(e -> {
			Def d = e.getValue();
			if (d == null || now - d.used < KEEP) return false;
			mc.getTextureManager().release(d.tex);
			if (d.glow != null) mc.getTextureManager().release(d.glow);
			return true;
		});
	}

	/** Test: models that are in memory right now. */
	static java.util.Set<String> loaded() {
		return CACHE.keySet();
	}

	private static Def finish(String id, Def d) {
		if (d == null) {
			EXISTS.put(id, false);
			return null;
		}
		var tm = net.minecraft.client.Minecraft.getInstance().getTextureManager();
		tm.register(d.tex, new net.minecraft.client.renderer.texture.DynamicTexture(d.tex::toString, d.texImage));
		if (d.glow != null) tm.register(d.glow, new net.minecraft.client.renderer.texture.DynamicTexture(d.glow::toString, d.glowImage));
		d.texImage = d.glowImage = null; // the textures own them now
		d.used = System.nanoTime();
		CACHE.put(id, d);
		return d;
	}

	/** Reads model and pictures; works on any thread. */
	private static Def read(String id) {
		Def d = null;
		try (InputStream in = CosModels.class.getResourceAsStream("/assets/" + PackMixerClient.MOD_ID + "/cosmetics/" + id + ".json")) {
			if (in == null) return null;
			d = load(id, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
			d.texImage = image(d.tex);
			if (d.glow != null) d.glowImage = image(d.glow);
		} catch (Exception e) {
			PackMixerClient.LOGGER.warn("cosmetic model {} could not be loaded", id, e);
			return null;
		}
		return d;
	}

	private static com.mojang.blaze3d.platform.NativeImage image(Identifier id) throws java.io.IOException {
		try (InputStream in = CosModels.class.getResourceAsStream("/assets/" + id.getNamespace() + "/" + id.getPath())) {
			if (in == null) throw new java.io.FileNotFoundException(id.toString());
			return com.mojang.blaze3d.platform.NativeImage.read(in);
		}
	}

	private static Def load(String id, JsonObject j) {
		JsonArray texSize = j.getAsJsonArray("tex");
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		Map<String, List<Anim>> byName = new HashMap<>();
		for (JsonElement b : j.getAsJsonArray("bones")) addBone(root, b.getAsJsonObject(), byName);
		ModelPart baked = LayerDefinition.create(mesh, texSize.get(0).getAsInt(), texSize.get(1).getAsInt()).bakeRoot();
		Map<ModelPart, List<Anim>> anims = new HashMap<>();
		collect(baked, byName, anims);
		CosModel model = new CosModel(baked, anims, id);
		Identifier tex = Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/cosmetic/" + id + ".png");
		Identifier glow = j.has("glow") && j.get("glow").getAsBoolean()
				? Identifier.fromNamespaceAndPath(PackMixerClient.MOD_ID, "textures/cosmetic/" + id + "_glow.png") : null;
		return new Def(j.get("attach").getAsString(), j.get("dens").getAsFloat(), model, tex, glow);
	}

	private static void addBone(PartDefinition parent, JsonObject b, Map<String, List<Anim>> anims) {
		// Recess the collar-facing ends of the pauldrons so they cannot reach the cheeks.
		String name = b.get("name").getAsString();
		boolean shoulder = name.equals("shcap") || name.equals("shcap_1");
		CubeListBuilder cubes = CubeListBuilder.create();
		for (JsonElement ce : b.getAsJsonArray("cubes")) {
			JsonObject c = ce.getAsJsonObject();
			JsonArray o = c.getAsJsonArray("o"), s = c.getAsJsonArray("s"), uv = c.getAsJsonArray("uv");
			cubes.texOffs(uv.get(0).getAsInt(), uv.get(1).getAsInt());
			cubes.mirror(c.get("mirror").getAsBoolean());
			float x = o.get(0).getAsFloat(), width = s.get(0).getAsFloat();
			if (shoulder && width > 20) {
				if (x >= -1) x += 7;
				width -= 7;
			}
			cubes.addBox(x, o.get(1).getAsFloat(), o.get(2).getAsFloat(),
					width, s.get(1).getAsFloat(), s.get(2).getAsFloat(), new CubeDeformation(c.get("inf").getAsFloat()));
		}
		JsonArray p = b.getAsJsonArray("pivot"), r = b.getAsJsonArray("rot");
		PartDefinition part = parent.addOrReplaceChild(name, cubes, PartPose.offsetAndRotation(
				p.get(0).getAsFloat(), p.get(1).getAsFloat(), p.get(2).getAsFloat(), r.get(0).getAsFloat(), r.get(1).getAsFloat(), r.get(2).getAsFloat()));
		JsonArray an = b.getAsJsonArray("anim");
		if (an != null && !an.isEmpty()) {
			List<Anim> list = new ArrayList<>();
			for (JsonElement ae : an) {
				JsonObject a = ae.getAsJsonObject();
				String type = a.get("type").getAsString();
				float amp = f(a, "amp", 0);
				float speed = f(a, "speed", 0);
				list.add(new Anim(type.equals("spin") ? Anim.SPIN : type.equals("pos") ? Anim.POS : Anim.ROT,
						a.has("axis") ? a.get("axis").getAsInt() : 1, amp, f(a, "amp2", amp), speed, f(a, "speed2", speed),
						f(a, "phase", 0), f(a, "open", 0), f(a, "fold", 0), f(a, "walk", 0), f(a, "leg", 0), f(a, "sidel", 0), f(a, "sider", 0), f(a, "sideb", 0),
							f(a, "gait", 0), f(a, "gk", 1), f(a, "gabs", 0), f(a, "sit", 0)));
			}
			anims.put(name, list);
		}
		for (JsonElement ch : b.getAsJsonArray("children")) addBone(part, ch.getAsJsonObject(), anims);
	}

	private static float f(JsonObject o, String k, float def) {
		return o.has(k) ? o.get(k).getAsFloat() : def;
	}

	/** Bone names are unique in a model, so the animations can be found again on the baked parts. */
	private static void collect(ModelPart root, Map<String, List<Anim>> byName, Map<ModelPart, List<Anim>> out) {
		java.util.function.Function<String, ModelPart> lookup = root.createPartLookup();
		for (Map.Entry<String, List<Anim>> e : byName.entrySet()) {
			ModelPart p = lookup.apply(e.getKey());
			if (p != null) out.put(p, e.getValue());
		}
	}

	/** Draws the model at the current pose (already in the head's / body's space), plus its glowing layer. */
	static void submit(Def d, PoseStack pose, SubmitNodeCollector collector, int light, int outline, State s) {
		pose.pushPose();
		float k = 1.0F / d.dens;
		pose.scale(k, k, k);
		collector.submitModel(d.model, s, pose, RenderTypes.entityTranslucent(d.tex), light, OverlayTexture.NO_OVERLAY, outline, null);
		if (d.glow != null) {
			collector.submitModel(d.model, s, pose, d.attach.equals("aura") ? RenderTypes.energySwirl(d.glow, 0F, 0F) : RenderTypes.entityTranslucentEmissive(d.glow), BRIGHT, OverlayTexture.NO_OVERLAY, outline, null);
		}
		pose.popPose();
	}

	private CosModels() {
	}
}
