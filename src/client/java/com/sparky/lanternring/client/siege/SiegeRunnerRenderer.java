package com.sparky.lanternring.client.siege;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ally.DreadRunner;
import com.sparky.lanternring.ally.RunnerKills;
import com.sparky.lanternring.client.BbRig;
import com.sparky.lanternring.siege.SiegeRunner;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🏰 SIEGENIGHT: a Dread Runner of the horde, drawn from the same rig as the Yellow Lantern's (bbmodel/dread_runner_*, its
 * 12-frame sprint and its kill clips) but lit by the world, not glowing: a dark shape coming out of the night. Its stride
 * follows the ground it really covers; crouched (the tell) it holds the gather of a kill clip, low and shaking; bursting
 * and pouncing it plays a kill clip through.
 */
public class SiegeRunnerRenderer extends EntityRenderer<SiegeRunner, SiegeRunnerRenderer.State> {
	public static class State extends EntityRenderState {
		float yaw, frame, clipFrame, size = 0.72f, shiver;
		int clip = -1;
		boolean hurt;
	}

	private record Part(String name, int parent, float[] pivot, ModelPart model, Identifier texture, List<Integer> children) {
	}

	private final List<Part> parts = new ArrayList<>();
	private final List<float[][]> frames = new ArrayList<>();
	private final List<Float> drops = new ArrayList<>();
	private final List<List<float[][]>> clipFrames = new ArrayList<>();
	private final List<List<Float>> clipDrops = new ArrayList<>();
	/** Blocks run in one stride of the sprint, at the runner's own size. */
	private static final float STRIDE = 3.2f;

	public SiegeRunnerRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0.7f;
		try {
			load();
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't load the Dread Runner rig for the horde", e);
			parts.clear();
			frames.clear();
		}
	}

	private void load() throws Exception {
		JsonObject rig;
		String path = "/assets/" + LanternRing.MOD_ID + "/bbmodel/dread_runner_rig.json";
		try (InputStream in = SiegeRunnerRenderer.class.getResourceAsStream(path)) {
			if (in == null) throw new IllegalStateException("missing " + path);
			rig = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
		for (JsonElement e : rig.getAsJsonArray("parts")) {
			JsonObject p = e.getAsJsonObject();
			String name = p.get("name").getAsString();
			ModelPart root = BbRig.load("dread_runner_" + name).solid().bakeRoot();
			root.getChild("rig").y = 0;
			parts.add(new Part(name, p.get("parent").getAsInt(), vec(p.getAsJsonArray("pivot_bb")), root, LanternRing.id("textures/entity/bb/dread_runner_" + name + ".png"), new ArrayList<>()));
		}
		for (int i = 0; i < parts.size(); i++) if (parts.get(i).parent >= 0) parts.get(parts.get(i).parent).children.add(i);
		float[][] shins = new float[parts.size()][];
		for (int i = 0; i < parts.size(); i++) if (parts.get(i).name.startsWith("shin")) shins[i] = bounds("dread_runner_" + parts.get(i).name);
		for (JsonElement f : rig.getAsJsonArray("frames")) {
			float[][] a = angles(f.getAsJsonObject());
			frames.add(a);
			float bob = f.getAsJsonObject().has("bob") ? f.getAsJsonObject().get("bob").getAsFloat() : 0f;
			drops.add(bob - lowest(a, shins));
		}
		for (RunnerKills.Clip clip : RunnerKills.clips()) {
			List<float[][]> cf = new ArrayList<>();
			List<Float> cd = new ArrayList<>();
			for (int f = 0; f < clip.length(); f++) {
				float[][] a = angles(clip.frames().get(f));
				cf.add(a);
				cd.add(-lowest(a, shins) + Math.max(0f, clip.root()[f][2]));
			}
			clipFrames.add(cf);
			clipDrops.add(cd);
		}
	}

	private float[][] angles(JsonObject frame) {
		float[][] a = new float[parts.size()][];
		for (int i = 0; i < parts.size(); i++) {
			JsonArray v = frame.getAsJsonArray(parts.get(i).name);
			a[i] = v == null ? new float[3] : vec(v);
		}
		return a;
	}

	private float lowest(float[][] angles, float[][] shins) {
		Matrix4f[] world = new Matrix4f[parts.size()];
		float low = Float.MAX_VALUE;
		for (int i = 0; i < parts.size(); i++) {
			Part p = parts.get(i);
			Matrix4f m = p.parent < 0 ? new Matrix4f().translate(p.pivot[0], p.pivot[1], p.pivot[2])
					: new Matrix4f(world[p.parent]).translate(p.pivot[0] - parts.get(p.parent).pivot[0], p.pivot[1] - parts.get(p.parent).pivot[1], p.pivot[2] - parts.get(p.parent).pivot[2]);
			m.rotateY(angles[i][2] * Mth.DEG_TO_RAD).rotateZ(angles[i][1] * Mth.DEG_TO_RAD).rotateX(-angles[i][0] * Mth.DEG_TO_RAD);
			world[i] = m;
			float[] b = shins[i];
			if (b == null) continue;
			for (int c = 0; c < 8; c++) low = Math.min(low, m.transformPosition(new Vector3f((c & 1) == 0 ? b[0] : b[3], (c & 2) == 0 ? b[1] : b[4], (c & 4) == 0 ? b[2] : b[5])).y);
		}
		return low == Float.MAX_VALUE ? 0f : low;
	}

	private static float[] bounds(String name) throws Exception {
		float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		try (InputStream in = SiegeRunnerRenderer.class.getResourceAsStream("/assets/" + LanternRing.MOD_ID + "/bbmodel/" + name + ".bbmodel")) {
			if (in == null) throw new IllegalStateException("missing " + name);
			for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("elements")) {
				JsonObject el = e.getAsJsonObject();
				if (!el.has("from")) continue;
				float[] from = vec(el.getAsJsonArray("from")), to = vec(el.getAsJsonArray("to"));
				for (int k = 0; k < 3; k++) {
					b[k] = Math.min(b[k], Math.min(from[k], to[k]));
					b[k + 3] = Math.max(b[k + 3], Math.max(from[k], to[k]));
				}
			}
		}
		return b;
	}

	private static float[] vec(JsonArray a) {
		float[] out = new float[a.size()];
		for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
		return out;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SiegeRunner e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		s.yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
		s.size = e.size();
		s.hurt = e.hurtTime > 0;
		int n = Math.max(1, frames.size());
		float ran = Mth.lerp(partial, e.ranO, e.ran);
		s.frame = (((ran / (STRIDE * s.size / 0.72f) * n) % n) + n) % n;
		s.clip = -1;
		s.shiver = 0;
		float age = Math.max(0, e.tickCount - e.modeAt() + partial);   // the mode can land a tick ahead of the age
		int clips = clipFrames.size();
		if (clips == 0 || e.deathTime > 0) return;
		switch (e.mode()) {
			case SiegeRunner.CROUCH -> {
				// The gather before the leap: low, and holding there, shaking.
				s.clip = 0;
				s.clipFrame = Math.min(age / 22f, 1f) * Math.max(1, clipFrames.get(0).size() * 0.3f);
				s.shiver = 1;
			}
			case SiegeRunner.BURST -> {
				s.clip = 0;
				s.clipFrame = Mth.clamp(clipFrames.get(0).size() * 0.3f + age * RunnerKills.FPS / 20f, 0, clipFrames.get(0).size() - 1);
			}
			case SiegeRunner.POUNCE -> {
				s.clip = Math.floorMod(e.clip(), clips);
				s.clipFrame = Mth.clamp(age * RunnerKills.FPS / 20f * 1.4f, 0, clipFrames.get(s.clip).size() - 1);
			}
			default -> {
			}
		}
	}

	@Override
	public void submit(State s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (parts.isEmpty() || frames.isEmpty() || s.isInvisible) {
			super.submit(s, stack, collector, camera);
			return;
		}
		boolean kill = s.clip >= 0 && s.clip < clipFrames.size();
		List<float[][]> fs = kill ? clipFrames.get(s.clip) : frames;
		List<Float> ds = kill ? clipDrops.get(s.clip) : drops;
		int n = fs.size();
		float at = kill ? Mth.clamp(s.clipFrame, 0, n - 1) : s.frame;
		int f0 = Math.floorMod(Mth.floor(at), n), f1 = kill ? Math.min(f0 + 1, n - 1) : (f0 + 1) % n;
		int fp = kill ? Math.max(f0 - 1, 0) : (f0 + n - 1) % n, fn = kill ? Math.min(f1 + 1, n - 1) : (f1 + 1) % n;
		float t = at - Mth.floor(at);
		float[][] a = smooth(fs.get(fp), fs.get(f0), fs.get(f1), fs.get(fn), t);
		float drop = catmull(ds.get(fp), ds.get(f0), ds.get(f1), ds.get(fn), t);
		int overlay = OverlayTexture.pack(OverlayTexture.u(0), OverlayTexture.v(s.hurt));
		float scale = DreadRunner.SCALE * s.size / 1f;
		stack.pushPose();
		stack.rotateDegrees(Axis.YP, -s.yaw);
		if (s.shiver > 0) stack.translate(Math.sin(s.ageInTicks * 2.7) * 0.025, 0, Math.cos(s.ageInTicks * 3.1) * 0.025);
		stack.scale(scale, scale, scale);
		for (int i = 0; i < parts.size(); i++) if (parts.get(i).parent < 0) draw(i, null, a, drop, stack, collector, s.lightCoords, overlay);
		stack.popPose();
		super.submit(s, stack, collector, camera);
	}

	private void draw(int i, Part parent, float[][] a, float drop, PoseStack stack, SubmitNodeCollector collector, int light, int overlay) {
		Part p = parts.get(i);
		stack.pushPose();
		if (parent == null) stack.translate(p.pivot[0] / 16f, (p.pivot[1] + drop) / 16f, p.pivot[2] / 16f);
		else stack.translate((p.pivot[0] - parent.pivot[0]) / 16f, (p.pivot[1] - parent.pivot[1]) / 16f, (p.pivot[2] - parent.pivot[2]) / 16f);
		stack.rotateDegrees(Axis.YP, a[i][2]);
		stack.rotateDegrees(Axis.ZP, a[i][1]);
		stack.rotateDegrees(Axis.XP, -a[i][0]);
		stack.pushPose();
		stack.scale(-1f, -1f, 1f);
		// Lit by the night, a little darker than the Yellow Lantern's: a shape, not a light.
		collector.submitModelPart(p.model, stack, RenderTypes.entityTranslucent(p.texture), light, overlay, null, 0xFFB8B0A0);
		stack.popPose();
		for (int c : p.children) draw(c, p, a, drop, stack, collector, light, overlay);
		stack.popPose();
	}

	private static float catmull(float p0, float p1, float p2, float p3, float t) {
		float t2 = t * t, t3 = t2 * t;
		return 0.5f * (2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (3 * p1 - p0 - 3 * p2 + p3) * t3);
	}

	private static float[][] smooth(float[][] p0, float[][] p1, float[][] p2, float[][] p3, float t) {
		float[][] out = new float[p1.length][3];
		for (int i = 0; i < p1.length; i++) for (int k = 0; k < 3; k++) out[i][k] = catmull(p0[i][k], p1[i][k], p2[i][k], p3[i][k], t);
		return out;
	}
}
