package com.sparky.lanternring.client.moon;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.moon.MoonPath;
import com.sparky.lanternring.moon.MoonSettings;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Random;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Draws a {@link SpaceView} where the game draws its sky: behind everything, with no depth, so nothing in it is ever
 * nearer than the farthest block. Back to front: the dark and the sun, three layers of stars, the globes, the dust.
 */
public final class SpaceSky {
	private static final RenderPipeline SPACE = pipeline("space", "space", "space", DefaultVertexFormat.POSITION, false, BlendFunction.TRANSLUCENT);
	private static final RenderPipeline PLANET = pipeline("planet", "space", "planet", DefaultVertexFormat.POSITION, true, BlendFunction.TRANSLUCENT);
	private static final RenderPipeline STAR = pipeline("star", "star", "star", DefaultVertexFormat.POSITION_TEX_COLOR, false, BlendFunction.LIGHTNING);

	private static final int FAR_STARS = 2600, MID_STARS = 900, NEAR_STARS = 420, DUST = 260;

	static final SpaceView VIEW = new SpaceView();
	static PlanetMap earthMap, moonMap;
	/** How far the near star layers have slid, in their own turned frame. */
	static final Vector3f slide = new Vector3f();
	/** The way he flies in the void, as the sky sees it, and how fast (0-1). */
	static final Vector3f stream = new Vector3f(0, 0, 1);
	static float streamSpeed;
	/** Haze colours this frame. */
	static final Vector3f airHaze = new Vector3f(0.72f, 0.82f, 0.96f), dustHaze = new Vector3f(0.5f, 0.5f, 0.49f);
	/** Where he stands on each map, in blocks. */
	static double onEarthX, onEarthZ, onMoonX, onMoonZ;
	static float clouds;

	private static GpuBuffer box, far, mid, near, dust;

	private SpaceSky() {
	}

	private static RenderPipeline pipeline(String name, String vertex, String fragment, VertexFormat format, boolean textured, BlendFunction blend) {
		RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
				.withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
				.withLocation(LanternRing.id("pipeline/" + name)).withVertexShader(LanternRing.id("core/" + vertex)).withFragmentShader(LanternRing.id("core/" + fragment))
				.withColorTargetState(new ColorTargetState(blend)).withVertexBinding(0, format).withPrimitiveTopology(PrimitiveTopology.QUADS).withCull(false);
		if (textured) b.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
		return RenderPipelines.register(b.build());
	}

	/** Loads the class early, so the pipelines are there when the game compiles them. */
	static void init() {
	}

	// ---- shapes ----

	private static GpuBuffer upload(String name, VertexFormat format, int vertices, java.util.function.Consumer<BufferBuilder> fill) {
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(vertices * format.getVertexSize())) {
			BufferBuilder b = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
			fill.accept(b);
			try (MeshData mesh = b.buildOrThrow()) {
				return RenderSystem.getDevice().createBuffer(() -> "Lantern Ring " + name, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
			}
		}
	}

	private static void shapes() {
		if (box != null) return;
		box = upload("space box", DefaultVertexFormat.POSITION, 24, b -> {
			float s = 50;
			float[][] f = {{-1, -1, -1, 1, -1, -1, 1, 1, -1, -1, 1, -1}, {-1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1}, {-1, -1, -1, -1, 1, -1, -1, 1, 1, -1, -1, 1},
					{1, -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1}, {-1, -1, -1, 1, -1, -1, 1, -1, 1, -1, -1, 1}, {-1, 1, -1, 1, 1, -1, 1, 1, 1, -1, 1, 1}};
			for (float[] q : f) for (int i = 0; i < 12; i += 3) b.addVertex(q[i] * s, q[i + 1] * s, q[i + 2] * s);
		});
		far = stars("far stars", FAR_STARS, 11, true);
		mid = stars("middle stars", MID_STARS, 12, false);
		near = stars("near stars", NEAR_STARS, 13, false);
		dust = stars("dust", DUST, 14, false);
	}

	private static GpuBuffer stars(String name, int count, long seed, boolean dome) {
		Random r = new Random(seed);
		return upload(name, DefaultVertexFormat.POSITION_TEX_COLOR, count * 4, b -> {
			for (int i = 0; i < count; i++) {
				float x, y, z;
				do {
					x = r.nextFloat() * 2 - 1;
					y = r.nextFloat() * 2 - 1;
					z = r.nextFloat() * 2 - 1;
				} while (dome && (x * x + y * y + z * z > 1 || x * x + y * y + z * z < 0.05f));
				// Mostly faint, a few bright; most white, some blue, some warm.
				float m = r.nextFloat();
				int a = (int) (255 * (0.18 + 0.82 * Math.pow(m, dome ? 7 : 2.5)));
				float t = r.nextFloat();
				int rgb = t < 0.62f ? 0xFFFFFF : t < 0.82f ? 0xBFD4FF : t < 0.94f ? 0xFFE9C8 : 0xFFC29A;
				for (int c = 0; c < 4; c++) b.addVertex(x, y, z).setUv(c == 0 || c == 3 ? 0 : 1, c < 2 ? 0 : 1).setColor(a << 24 | rgb);
			}
		});
	}

	// ---- drawing ----

	/** After the game's own sky (or instead of it, when space covers all of it). */
	public static void render(RenderTarget target) {
		SpaceView v = VIEW;
		if (!v.on) return;
		shapes();
		if (earthMap == null) {
			earthMap = new PlanetMap("earth");
			moonMap = new PlanetMap("moon");
		}
		Matrix4f view = RenderSystem.getModelViewMatrixCopy();
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Lantern Ring space", target.getColorTextureView(), Optional.empty(),
				target.getDepthTextureView(), OptionalDouble.empty())) {
			RenderSystem.bindDefaultUniforms(pass);
			float s = v.space;
			Vector3f band = v.stars.transform(new Vector3f(0.35f, 0.42f, 0.84f).normalize());
			Matrix4f m = new Matrix4f().zero();
			column(m, 0, v.sun, v.sunlight);
			column(m, 1, band, v.starlight);
			// 🌙 MOONFLIGHT2: the sun far, far away (J 15 Dec): its disc and glare at this share of the old size.
			column(m, 2, new Vector3f((float) MoonSettings.SUN.get(), 0, 0), 0);
			// Blue goes to deep blue goes to black.
			float deep = (1 - s) * (1 - s);
			draw(pass, SPACE, box, 6, view, new Vector4f(0.10f * deep, 0.24f * deep, 0.62f * deep, (float) MoonPath.smooth(0, 0.85, s)), new Vector3f(), m);

			if (v.starlight > 0.01f) {
				float depth = (float) MoonSettings.LAYERS.get();
				Quaternionf back = new Quaternionf(v.stars).conjugate();
				Vector3f way = back.transform(new Vector3f(stream));
				Matrix4f turned = new Matrix4f(view).rotate(v.stars);
				star(pass, far, FAR_STARS, turned, 0, 0.0034f, 0, way, 1.5f * v.starlight);
				star(pass, mid, MID_STARS, turned, 0.12f * depth, 0.0042f, 0, way, 1.2f * v.starlight * Math.min(1, depth * 2));
				star(pass, near, NEAR_STARS, turned, 0.55f * depth, 0.0050f, 0.0015f * streamSpeed * depth, way, 1.1f * v.starlight * Math.min(1, depth * 2));
			}
			// The farther globe first.
			boolean leftFirst = v.left.altitude * v.left.radius() > v.ahead.altitude * v.ahead.radius();
			planet(pass, view, leftFirst ? v.left : v.ahead);
			planet(pass, view, leftFirst ? v.ahead : v.left);

			float specks = (float) MoonSettings.DUST.get() * streamSpeed * v.starlight;
			if (specks > 0.01f) {
				Vector3f way = new Quaternionf(v.stars).conjugate().transform(new Vector3f(stream));
				star(pass, dust, DUST, new Matrix4f(view).rotate(v.stars), 3.2f, 0.0012f, 0.05f * streamSpeed, way, 0.34f * Math.min(1.6f, specks));
			}
		}
	}

	private static void column(Matrix4f m, int c, Vector3f v, float w) {
		m.setColumn(c, new Vector4f(v, w));
	}

	private static void star(RenderPass pass, GpuBuffer buffer, int count, Matrix4f turned, float rate, float size, float streak, Vector3f way, float light) {
		Matrix4f m = new Matrix4f().zero();
		column(m, 0, new Vector3f(slide).mul(rate), rate > 0 ? 1 : 0);
		column(m, 1, way, streak);
		column(m, 2, new Vector3f(size, 0, 0), 0);
		draw(pass, STAR, buffer, count, turned, new Vector4f(1, 1, 1, light), new Vector3f(), m);
	}

	private static void planet(RenderPass pass, Matrix4f view, SpaceView.Globe g) {
		if (g.alpha <= 0.003f) return;
		PlanetMap map = g.moon ? moonMap : earthMap;
		Matrix4f m = new Matrix4f().zero();
		column(m, 0, g.dir, g.altitude);
		column(m, 1, VIEW.sun, map.ready ? g.haze : 1);
		column(m, 2, g.east, g.moon ? 1 : 0);
		column(m, 3, g.moon ? dustHaze : airHaze, g.moon ? 0.16f : 0.07f);
		double ox = ((g.moon ? onMoonX : onEarthX) - map.x) / g.radius(), oz = ((g.moon ? onMoonZ : onEarthZ) - map.z) / g.radius();
		var compiled = RenderSystem.getCompiledPipeline(PLANET);
		pass.setPipeline(compiled);
		RenderSystem.bindDefaultUniforms(pass);
		pass.setUniform("Sampler0", map.texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
		draw(pass, null, box, 6, view, new Vector4f(1, 1, 1, g.alpha), new Vector3f((float) ox, (float) oz, clouds), m);
	}

	private static void draw(RenderPass pass, RenderPipeline pipeline, GpuBuffer buffer, int quads, Matrix4f view, Vector4f color, Vector3f offset, Matrix4f more) {
		GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(view, color, offset, more);
		if (pipeline != null) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
			RenderSystem.bindDefaultUniforms(pass);
		}
		pass.setUniform("DynamicTransforms", transform);
		pass.setVertexBuffer(0, buffer.slice());
		var index = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		pass.setIndexBuffer(index.getBuffer(quads * 6), index.type());
		pass.drawIndexed(quads * 6, 1, 0, 0, 0);
	}
}
