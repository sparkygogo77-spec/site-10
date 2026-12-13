package com.sparky.lanternring.test;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.mixin.ModelPartAccessor;
import com.sparky.lanternring.client.wound.Carved;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🩹 WOUNDSALL, a maker and not a test: draws every creature once, standing, notes every box of its model where it is (feet at
 * 0, facing -z, right +x), and writes them down for the server, which has no models of its own. Run it again when a model
 * changes: node agents/testview/clientshot.mjs --test BodyTableMaker, then copy run/bodies.json to
 * src/main/resources/lanternring/bodies.json (tools/bodies.mjs does it and checks it).
 */
public class BodyTableMaker implements FabricClientGameTest {
	private record Seen(Model<?> model, Object state, Matrix4f at) {
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext game = ctx.worldBuilder().create()) {
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				JsonObject root = new JsonObject();
				TreeMap<String, EntityType<?>> types = new TreeMap<>();
				for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) types.put(BuiltInRegistries.ENTITY_TYPE.getKey(t).toString(), t);
				types.forEach((key, t) -> {
					for (boolean baby : new boolean[] {false, true}) {
						try {
							Entity e = key.equals("minecraft:player") ? mc.player : t.create(mc.level, EntitySpawnReason.COMMAND);
							if (e == null || !(e instanceof LivingEntity) && !key.equals("lanternring:hope_carriage")) return;
							if (baby) {
								if (!(e instanceof AgeableMob a)) return;
								a.setBaby(true);
								e.refreshDimensions();
							}
							JsonObject o = body(mc, e);
							if (o != null) root.add(key + (baby ? "#baby" : ""), o);
							else LanternRing.LOGGER.info("BODY nothing for {}", key);
						} catch (Throwable x) {
							LanternRing.LOGGER.warn("BODY {} failed", key, x);
						}
					}
				});
				try {
					Path to = Path.of("bodies.json").toAbsolutePath();
					Files.writeString(to, new Gson().toJson(root));
					LanternRing.LOGGER.info("BODY {} written to {}", root.size(), to);
				} catch (java.io.IOException x) {
					throw new RuntimeException(x);
				}
			});
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static JsonObject body(Minecraft mc, Entity e) {
		if (e != mc.player) e.setId(-7000 - BuiltInRegistries.ENTITY_TYPE.getId(e.getType()));
		e.setYRot(180);
		e.yRotO = 180;
		e.setXRot(0);
		e.xRotO = 0;
		if (e instanceof LivingEntity l) l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = 180;
		EntityRenderer r = mc.getEntityRenderDispatcher().getRenderer(e);
		EntityRenderState state = r.createRenderState(e, 1f);
		JsonArray parts = new JsonArray();
		if (r instanceof Carved c) {
			LanternRing.LOGGER.info("BODY {} has {} of its own", e.getType(), c.placed(state).size());
			for (Carved.Placed p : c.placed(state)) {
				List<float[]> s = slices(p.skin().polys(), p.skin().box());
				for (int i = 0; i < s.size(); i++) add(parts, p.name() + (i == 0 ? "" : "#" + i), s.get(i), p.at());
			}
		} else {
			List<Seen> seen = new ArrayList<>();
			InvocationHandler h = new InvocationHandler() {
				@Override
				public Object invoke(Object proxy, Method m, Object[] a) throws Throwable {
					if (m.getName().equals("order")) return proxy;
					if (m.getName().equals("submitModel") && a[0] instanceof Model<?> model && a[2] instanceof PoseStack s) {
						seen.add(new Seen(model, a[1], new Matrix4f(s.last().pose())));
						return null;
					}
					if (m.getDeclaringClass() == Object.class) return m.getName().equals("hashCode") ? 1 : m.getName().equals("equals") ? proxy == a[0] : "recorder";
					return null;
				}
			};
			SubmitNodeCollector rec = (SubmitNodeCollector) Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class}, h);
			r.submit(state, new PoseStack(), rec, new CameraRenderState());
			// One that is still forming hands nothing in yet: its model as the game stands it.
			if (seen.isEmpty() && r instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer l)
				seen.add(new Seen(l.getModel(), state, new Matrix4f().scale(-1, -1, 1).translate(0, -1.501f, 0)));
			if (seen.isEmpty()) return null;
			Seen s = seen.get(0);
			for (Seen o : seen) if (o.model.root().getAllParts().size() > s.model.root().getAllParts().size() * 2) s = o;
			((Model) s.model).setupAnim(s.state);
			walk(parts, s.model.root(), "", new Matrix4f(s.at));
		}
		if (parts.isEmpty()) return null;
		JsonObject o = new JsonObject();
		o.addProperty("h", round(e.getBbHeight()));
		o.addProperty("w", round(e.getBbWidth()));
		o.add("parts", parts);
		return o;
	}

	private static void walk(JsonArray out, ModelPart p, String path, Matrix4f at) {
		if (!p.visible) return;
		PoseStack s = new PoseStack();
		s.mulPose(at);
		p.translateAndRotate(s);
		Matrix4f m = new Matrix4f(s.last().pose());
		List<ModelPart.Cube> cubes = new ArrayList<>(((ModelPartAccessor) (Object) p).lanternring$cubes());
		cubes.sort((a, b) -> Float.compare(size(b), size(a)));
		if (!p.skipDraw) for (int i = 0; i < cubes.size(); i++) {
			ModelPart.Cube c = cubes.get(i);
			// The game's models hang upside down: turned the right way up in their own space.
			add(out, path + (i == 0 ? "" : "#" + i), new float[] {-c.maxX / 16, -c.maxY / 16, c.minZ / 16, -c.minX / 16, -c.minY / 16, c.maxZ / 16}, new Matrix4f(m).scale(-1, -1, 1));
		}
		((ModelPartAccessor) (Object) p).lanternring$children().forEach((n, c) -> walk(out, c, path.isEmpty() ? n : path + "/" + n, m));
	}

	private static float room(float[] b) {
		return (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]);
	}

	/** A bent or ragged part (a tusk) as a row of boxes along it, when that leaves out a good share of the air; biggest first. */
	private static List<float[]> slices(List<float[]> polys, float[] box) {
		int k = 0;
		for (int i = 1; i < 3; i++) if (box[3 + i] - box[i] > box[3 + k] - box[k]) k = i;
		List<float[]> best = List.of(box);
		float least = room(box) * 0.8f;
		for (int n = 2; n <= 7; n++) {
			float[][] s = new float[n][];
			for (float[] p : polys) {
				float mid = 0;
				for (int i = 0; i < p.length; i += 8) mid += p[i + k] / (p.length / 8);
				int at = Math.clamp((int) ((mid - box[k]) / (box[3 + k] - box[k]) * n), 0, n - 1);
				if (s[at] == null) s[at] = new float[] {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f};
				for (int i = 0; i < p.length; i += 8) for (int a = 0; a < 3; a++) {
					s[at][a] = Math.min(s[at][a], p[i + a]);
					s[at][3 + a] = Math.max(s[at][3 + a], p[i + a]);
				}
			}
			float sum = 0;
			List<float[]> l = new ArrayList<>();
			for (float[] b : s) if (b != null) {
				sum += room(b);
				l.add(b);
			}
			if (sum > least) continue;
			least = sum * 0.9f;
			l.sort((a, b) -> Float.compare(room(b), room(a)));
			best = l;
		}
		return best;
	}

	private static float size(ModelPart.Cube c) {
		return (c.maxX - c.minX) * (c.maxY - c.minY) * (c.maxZ - c.minZ);
	}

	private static double round(double v) {
		return Math.round(v * 10000) / 10000.0;
	}

	/** Writes a box down with its axes the nearest to the body's own (right, up, back) and its size taken out of the matrix. */
	private static void add(JsonArray out, String name, float[] box, Matrix4f at) {
		Vector3f sc = at.getScale(new Vector3f());
		if (sc.x * sc.y * sc.z < 1e-20f || (box[3] - box[0]) * sc.x + (box[4] - box[1]) * sc.y + (box[5] - box[2]) * sc.z < 0.01f) return;
		float[] b = box.clone();
		for (int i = 0; i < 6; i++) b[i] *= sc.get(i % 3);
		Matrix4f rigid = new Matrix4f(at).scale(1 / sc.x, 1 / sc.y, 1 / sc.z);
		Matrix3f r = rigid.get3x3(new Matrix3f());
		// Which of its axes lies nearest to each of the body's.
		Matrix3f best = null;
		double most = -9;
		int[][] perms = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
		for (int[] p : perms) for (int sg = 0; sg < 8; sg++) {
			Matrix3f q = new Matrix3f().zero();
			for (int k = 0; k < 3; k++) q.set(k, p[k], (sg >> k & 1) == 0 ? 1 : -1);
			if (q.determinant() < 0) continue;
			// q takes the body's way to the box's own; r·q should be nearly no turn at all.
			Matrix3f rq = new Matrix3f(r).mul(q);
			double t = rq.m00 + rq.m11 + rq.m22;
			if (t > most) {
				most = t;
				best = q;
			}
		}
		Matrix3f back = new Matrix3f(best).transpose();
		Vector3f lo = back.transform(new Vector3f(b[0], b[1], b[2])), hi = back.transform(new Vector3f(b[3], b[4], b[5]));
		float[] nb = {Math.min(lo.x, hi.x), Math.min(lo.y, hi.y), Math.min(lo.z, hi.z), Math.max(lo.x, hi.x), Math.max(lo.y, hi.y), Math.max(lo.z, hi.z)};
		Matrix4f to = new Matrix4f(rigid).mul(new Matrix4f().set(best));
		Vector3f t = to.getTranslation(new Vector3f());
		Quaternionf q = to.getNormalizedRotation(new Quaternionf());
		JsonArray ba = new JsonArray(), qa = new JsonArray();
		for (float v : nb) ba.add(round(v));
		for (float v : new float[] {t.x, t.y, t.z, q.x, q.y, q.z, q.w}) qa.add(round(v));
		JsonObject o = new JsonObject();
		o.addProperty("n", name);
		o.add("b", ba);
		o.add("at", qa);
		out.add(o);
	}
}
