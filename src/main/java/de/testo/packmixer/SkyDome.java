package de.testo.packmixer;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.OptionalDouble;
import java.util.Optional;

/**
 * One live sky (day or night) as a round picture of the whole dome above you. The expensive part, the clouds, is not
 * drawn again for every frame: the next picture is made in thin strips over many frames, a little ahead of time.
 * On the screen the two newest pictures are looked up, with the clouds of both moved along to where they are right
 * now, so everything glides as smoothly as if it was drawn completely every time.
 */
final class SkyDome {
	/** Seconds between two pictures (longer when the game runs slowly). */
	private static final double STEP = 0.4;
	/** At most this many points of a new picture per frame. */
	private static final int BUDGET = 130_000;

	private final String kind;
	private final float light; // brightness scale of the clouds in the picture (see the shaders)
	private LiveSky.Spec spec;
	private int size;
	private final TextureTarget[] sky = new TextureTarget[3], clouds = new TextureTarget[3];
	private final double[] time = new double[3];
	private TextureTarget raw;
	private int a, b, c; // older and newer picture on the screen (b = -1: only one yet), picture in work
	private int rows; // finished rows of the picture in work
	private boolean done, odd;
	private double last;
	private double frame = 1 / 60.0;
	long used;

	SkyDome(String kind) {
		this.kind = kind;
		light = kind.equals("day") ? 0.5f : 0.8f;
	}

	private float[] numbers() {
		return kind.equals("day") ? spec.day() : spec.night();
	}

	/** Gets the pictures ready for this moment. */
	void update(LiveSky.Spec s, double now, int wanted, boolean still) {
		used = System.nanoTime();
		boolean fresh = s != spec || wanted != size || still && now != time[a] || !still && (now < last || now > last + 3);
		frame += (Math.max(0.001, Math.min(0.25, now - last)) - frame) * 0.1;
		last = now;
		if (fresh) {
			if (wanted != size) allocate(wanted);
			spec = s;
			a = 0;
			b = -1;
			time[0] = now;
			strip(0, now, 0, size);
			begin(1, now + step());
			return;
		}
		if (still) return;
		if (!done) {
			int n = (int) Math.ceil(Math.min(size * Math.max(0.001, frame) / (STEP * 0.75), Math.max(8.0, (double) BUDGET / size)));
			int to = Math.min(size, rows + n);
			strip(c, time[c], rows, to);
			rows = to;
			done = rows >= size;
		}
		if (done && (b < 0 || now >= time[b])) {
			if (b < 0) {
				b = c;
				begin(3 - a - b, time[b] + step());
			} else {
				int old = a;
				a = b;
				b = c;
				begin(old, Math.max(time[b], now) + step());
			}
		}
	}

	private double step() {
		return Math.max(STEP, (double) size * size / BUDGET * frame * 1.3);
	}

	private void begin(int slot, double at) {
		c = slot;
		time[slot] = at;
		odd = !odd; // every other picture has the opposite grain, together they are smooth
		rows = 0;
		done = false;
	}

	private void allocate(int s) {
		close();
		size = s;
		for (int i = 0; i < 3; i++) {
			sky[i] = new TextureTarget("Testo sky " + kind + i, s, s, false, com.mojang.blaze3d.GpuFormat.RGBA8_UNORM);
			clouds[i] = new TextureTarget("Testo clouds " + kind + i, s, s, false, com.mojang.blaze3d.GpuFormat.RGBA8_UNORM);
		}
		raw = new TextureTarget("Testo clouds raw " + kind, s, s, false, com.mojang.blaze3d.GpuFormat.RGBA8_UNORM);
	}

	void close() {
		for (TextureTarget[] list : new TextureTarget[][]{sky, clouds})
			for (int i = 0; i < 3; i++) {
				if (list[i] != null) list[i].destroyBuffers();
				list[i] = null;
			}
		if (raw != null) raw.destroyBuffers();
		raw = null;
		size = 0;
		spec = null;
	}

	/** Draws the rows from..to of a picture. The smoothing needs the row above, so it follows one row behind. */
	private void strip(int slot, double at, int from, int to) {
		float px = 1f / size;
		Vector4f mod = new Vector4f((float) at, px, odd ? 0.5f : 0, 0);
		Matrix4f m = LiveSky.numbers(spec.colors(), numbers());
		Vector3f rest = LiveSky.rest(numbers());
		flat("base_" + kind, sky[slot], null, mod, rest, m, from, to);
		flat("cloud_" + kind, raw, null, mod, rest, m, from, to);
		flat("smooth", clouds[slot], raw.getColorTextureView(), new Vector4f(0, px, light, 0), rest, m, Math.max(0, from - 1), to == size ? size : to - 1);
	}

	private static void flat(String pipeline, TextureTarget to, GpuTextureView from, Vector4f mod, Vector3f rest, Matrix4f m, int y0, int y1) {
		if (y1 <= y0) return;
		GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(), mod, rest, m);
		RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(com.mojang.blaze3d.PrimitiveTopology.QUADS);
		GpuBuffer indices = quads.getBuffer(36);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Testo sky " + pipeline, to.getColorTextureView(), Optional.empty())) {
			pass.setPipeline(LiveSky.pipeline(pipeline));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transform);
			if (from != null) pass.bindTexture("Sampler0", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.enableScissor(0, y0, to.width, y1 - y0);
			pass.setVertexBuffer(0, SkyboxRenderer.box(1024, 1024).slice());
			pass.setIndexBuffer(indices, quads.type());
			pass.drawIndexed(6, 1, 0, 0, 0);
		}
	}

	/** Behind the world, with the clouds where they are at this moment. */
	/** mood: rain, snow, lightning (see {@link SkyWeather#mood}). */
	void show(Minecraft mc, Matrix4fc view, double now, float alpha, org.joml.Vector3f mood) {
		int second = b < 0 ? a : b;
		float[] v = numbers().clone();
		v[9] = (float) (now - time[a]);
		v[10] = (float) (now - time[second]);
		v[11] = b < 0 ? 0 : (float) Math.max(0, Math.min(1, (now - time[a]) / Math.max(0.001, time[b] - time[a])));
		GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(view), new Vector4f((float) now, Math.min(1f, mood.x), alpha,
				Math.min(0.99f, mood.y) + (float) Math.floor(Math.min(1f, mood.z) * 63f + 0.5f)), LiveSky.rest(v), LiveSky.numbers(spec.colors(), v));
		RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(com.mojang.blaze3d.PrimitiveTopology.QUADS);
		GpuBuffer indices = quads.getBuffer(36);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Testo live sky", mc.gameRenderer.mainRenderTarget().getColorTextureView(),
				Optional.empty(), mc.gameRenderer.mainRenderTarget().getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(LiveSky.pipeline("dome_" + kind));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transform);
			TextureTarget[] t = {sky[a], clouds[a], sky[second], clouds[second]};
			for (int i = 0; i < 4; i++) pass.bindTexture("Sampler" + i, t[i].getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			pass.setVertexBuffer(0, SkyboxRenderer.box(1024, 1024).slice());
			pass.setIndexBuffer(indices, quads.type());
			pass.drawIndexed(36, 1, 0, 0, 0);
		}
	}
}
