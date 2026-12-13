package com.sparky.lanternring.test;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.BbModel;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * JARLEAN: weighs everything the mod draws, in the real game: every mob (faces, the box of what is drawn beside its
 * hitbox, the time to draw one), every item and block (faces), every held model (faces, load time), and the frame time
 * with a crowd of each mob in view. Writes weigh.json into the run folder; run it before and after a change.
 */
public class WeighTest implements FabricClientGameTest {
	/** Counts what is written and keeps its outer box. */
	static final class Scale implements VertexConsumer {
		int vertices;
		boolean solid;
		/** When set, every corner written (x, y, z). */
		List<float[]> corners;
		final float[] box = {1e9f, 1e9f, 1e9f, -1e9f, -1e9f, -1e9f};

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			vertices++;
			if (corners != null) corners.add(new float[] {x, y, z});
			if (solid) {
				box[0] = Math.min(box[0], x);
				box[1] = Math.min(box[1], y);
				box[2] = Math.min(box[2], z);
				box[3] = Math.max(box[3], x);
				box[4] = Math.max(box[4], y);
				box[5] = Math.max(box[5], z);
			}
			return this;
		}

		@Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
		@Override public VertexConsumer setColor(int c) { return this; }
		@Override public VertexConsumer setUv(float u, float v) { return this; }
		@Override public VertexConsumer setUv1(int u, int v) { return this; }
		@Override public VertexConsumer setUv2(int u, int v) { return this; }
		@Override public VertexConsumer setUv3(float u, float v) { return this; }
		@Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
		@Override public VertexConsumer setLineWidth(float w) { return this; }
	}

	/** A stand-in for the game's draw list that writes everything straight into the scale. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	static SubmitNodeCollector collector(Scale s) {
		return (SubmitNodeCollector) Proxy.newProxyInstance(WeighTest.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class}, (proxy, m, a) -> {
			if (m.isDefault()) return InvocationHandler.invokeDefault(proxy, m, a);
			switch (m.getName()) {
				case "order" -> {
					return proxy;
				}
				case "submitModel" -> {
					s.solid = isSolid(a[3]);
					((Model) a[0]).setupAnim(a[1]);
					((Model) a[0]).renderToBuffer((PoseStack) a[2], s, 0, 0, -1);
				}
				case "submitCustomGeometry" -> {
					s.solid = isSolid(a[1]);
					((SubmitNodeCollector.CustomGeometryRenderer) a[2]).render(((PoseStack) a[0]).last(), s);
				}
				case "submitItem" -> {
					for (BakedQuad q : ((ItemQuads) a[6]).all()) s.vertices += 4;
				}
				case "hashCode" -> {
					return 0;
				}
				case "toString" -> {
					return "scale";
				}
				default -> {
				}
			}
			return null;
		});
	}

	private static boolean isSolid(Object renderType) {
		String n = String.valueOf(renderType).toLowerCase();
		return n.contains("cutout") || n.contains("solid");
	}

	private static double round(double v) {
		return Math.round(v * 100) / 100.0;
	}

	private static JsonArray size(double x, double y, double z) {
		JsonArray a = new JsonArray();
		a.add(round(x));
		a.add(round(y));
		a.add(round(z));
		return a;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		JsonObject out = new JsonObject();
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			for (String c : new String[] {"gamemode creative @a", "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
					"time set 6000", "weather clear"}) world.getServer().runCommand(c);
			ctx.waitTicks(60);
			ctx.runOnClient(mc -> {
				out.add("mobs", mobs(mc));
				out.add("items", items(mc));
				out.add("blocks", blocks(mc));
				out.add("held", held());
			});
			write(out);
			frames(ctx, world, out);
			write(out);
		}
	}

	private static void write(JsonObject out) {
		try {
			Files.writeString(FabricLoader.getInstance().getGameDir().resolve("weigh.json"), new GsonBuilder().setPrettyPrinting().create().toJson(out));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static JsonArray mobs(Minecraft mc) {
		JsonArray list = new JsonArray();
		for (var type : BuiltInRegistries.ENTITY_TYPE) {
			var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
			if (!id.getNamespace().equals(LanternRing.MOD_ID)) continue;
			JsonObject o = new JsonObject();
			list.add(o);
			o.addProperty("id", id.getPath());
			try {
				Entity e = type.create(mc.level, EntitySpawnReason.COMMAND);
				if (e == null) continue;
				e.setId(1_000_000 + list.size());
				e.refreshDimensions(); // a scale attribute (the golem is 1.5 times) reaches the box only here
				e.setPos(mc.player.position());
				AABB hit = e.getBoundingBox();
				o.add("hitbox", size(hit.getXsize(), hit.getYsize(), hit.getZsize()));
				var dispatcher = mc.getEntityRenderDispatcher();
				CameraRenderState camera = new CameraRenderState();
				camera.pos = mc.player.position();
				Scale s = new Scale();
				s.corners = new ArrayList<>();
				SubmitNodeCollector c = collector(s);
				dispatcher.submit(dispatcher.extractEntity(e, 1f), camera, 0, 0, 0, new PoseStack(), c);
				o.addProperty("faces", s.vertices / 4);
				if (!s.corners.isEmpty()) {
					// The whole of what is drawn, and its body: the middle 90% of its corners on each axis, so wings and tails do not count.
					JsonArray all = new JsonArray(), body = new JsonArray();
					for (int k = 0; k < 3; k++) {
						int axis = k;
						var sorted = s.corners.stream().map(v -> v[axis]).sorted().toList();
						int n = sorted.size();
						all.add(round(sorted.get(0)) + " to " + round(sorted.get(n - 1)));
						body.add(round(sorted.get(n / 20)) + " to " + round(sorted.get(n - 1 - n / 20)));
					}
					o.add("all", all);
					o.add("body", body);
				}
				s.corners = null;
				if (s.box[0] < 1e8f) {
					o.add("drawn", size(s.box[3] - s.box[0], s.box[4] - s.box[1], s.box[5] - s.box[2]));
					o.add("drawnFrom", size(s.box[0], s.box[1], s.box[2]));
					o.add("drawnTo", size(s.box[3], s.box[4], s.box[5]));
				}
				int n = 400;
				for (int i = 0; i < n; i++) dispatcher.submit(dispatcher.extractEntity(e, 1f), camera, 0, 0, 0, new PoseStack(), c);
				long t = System.nanoTime();
				for (int i = 0; i < n; i++) dispatcher.submit(dispatcher.extractEntity(e, 1f), camera, 0, 0, 0, new PoseStack(), c);
				o.addProperty("drawMicros", round((System.nanoTime() - t) / 1000.0 / n));
			} catch (Throwable e) {
				Throwable root = e;
				while (root.getCause() != null) root = root.getCause();
				o.addProperty("error", root + " at " + root.getStackTrace()[0] + " < " + root.getStackTrace()[Math.min(1, root.getStackTrace().length - 1)]);
			}
		}
		return list;
	}

	private static JsonArray items(Minecraft mc) {
		JsonArray list = new JsonArray();
		for (var item : BuiltInRegistries.ITEM) {
			var id = BuiltInRegistries.ITEM.getKey(item);
			if (!id.getNamespace().equals(LanternRing.MOD_ID)) continue;
			JsonObject o = new JsonObject();
			list.add(o);
			o.addProperty("id", id.getPath());
			try {
				ItemStackRenderState state = new ItemStackRenderState();
				mc.getItemModelResolver().updateForTopItem(state, new ItemStack(item), ItemDisplayContext.GROUND, mc.level, null, 0);
				Scale s = new Scale();
				state.submit(new PoseStack(), collector(s), 0, 0, 0);
				o.addProperty("faces", s.vertices / 4);
			} catch (Throwable e) {
				o.addProperty("error", e.toString());
			}
		}
		return list;
	}

	private static JsonArray blocks(Minecraft mc) {
		JsonArray list = new JsonArray();
		for (var block : BuiltInRegistries.BLOCK) {
			var id = BuiltInRegistries.BLOCK.getKey(block);
			if (!id.getNamespace().equals(LanternRing.MOD_ID)) continue;
			int most = 0;
			for (var state : block.getStateDefinition().getPossibleStates()) {
				List<BlockStateModelPart> parts = new ArrayList<>();
				mc.getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(1), parts);
				int q = 0;
				for (BlockStateModelPart p : parts) {
					q += p.getQuads(null).size();
					for (Direction d : Direction.values()) q += p.getQuads(d).size();
				}
				most = Math.max(most, q);
			}
			JsonObject o = new JsonObject();
			o.addProperty("id", id.getPath());
			o.addProperty("faces", most);
			var shape = block.defaultBlockState().getShape(mc.level, BlockPos.ZERO);
			o.addProperty("hitboxParts", shape.toAabbs().size());
			list.add(o);
		}
		return list;
	}

	private static List<float[]> corners(BbModel m) {
		Scale s = new Scale();
		s.corners = new ArrayList<>();
		m.render(new PoseStack(), collector(s), 0, -1);
		return s.corners;
	}

	/** How many of 300 rays from all round reach less of the lean model than of the full one: a dropped face was in sight. */
	private static int wrongRays(List<float[]> full, List<float[]> lean) {
		var random = new java.util.Random(7);
		int bad = 0;
		for (int i = 0; i < 300; i++) {
			float[] aim = full.get(random.nextInt(full.size()));
			org.joml.Vector3f d = new org.joml.Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize();
			org.joml.Vector3f o = new org.joml.Vector3f(aim[0] + random.nextFloat() * 0.06f - 0.03f, aim[1] + random.nextFloat() * 0.06f - 0.03f, aim[2] + random.nextFloat() * 0.06f - 0.03f)
					.sub(new org.joml.Vector3f(d).mul(60));
			if (nearest(full, o, d) < nearest(lean, o, d) - 0.002f) bad++;
		}
		return bad;
	}

	private static float nearest(List<float[]> q, org.joml.Vector3f o, org.joml.Vector3f d) {
		float best = Float.MAX_VALUE;
		for (int i = 0; i < q.size(); i += 4) {
			for (int t = 1; t < 3; t++) {
				float[] a = q.get(i), b = q.get(i + t), c = q.get(i + t + 1);
				float hit = org.joml.Intersectionf.intersectRayTriangle(o.x, o.y, o.z, d.x, d.y, d.z, a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], 1e-9f);
				if (hit > 0) best = Math.min(best, hit);
			}
		}
		return best;
	}

	private static JsonArray held() {
		JsonArray list = new JsonArray();
		int wrong = 0;
		Path dir = FabricLoader.getInstance().getModContainer(LanternRing.MOD_ID).orElseThrow().findPath("assets/lanternring/bbmodel").orElseThrow();
		try (var files = Files.list(dir)) {
			for (String name : files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".bbmodel")).map(f -> f.substring(0, f.length() - 8)).sorted().toList()) {
				JsonObject o = new JsonObject();
				list.add(o);
				o.addProperty("id", name);
				try {
					long t = System.nanoTime();
					BbModel m = BbModel.load(name);
					o.addProperty("loadMs", round((System.nanoTime() - t) / 1e6));
					Scale s = new Scale();
					m.render(new PoseStack(), collector(s), 0, -1);
					o.addProperty("faces", s.vertices / 4);
					var build = BbModel.class.getDeclaredMethod("build", String.class, java.util.function.IntPredicate.class, boolean.class);
					build.setAccessible(true);
					java.util.function.IntPredicate all = i -> true;
					List<float[]> full = corners((BbModel) build.invoke(null, name, all, false)), lean = corners(m);
					o.addProperty("fullFaces", full.size() / 4);
					int bad = wrongRays(full, lean);
					o.addProperty("raysWrong", bad);
					wrong += bad;
				} catch (Throwable e) {
					o.addProperty("error", e.toString());
				}
			}
			if (wrong > 0) throw new AssertionError(wrong + " rays meet a face the lean model left out (see weigh.json)");
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
		return list;
	}

	/** Frame time with 25 of each mob in view, and with a wall of the heaviest lantern blocks. */
	private static void frames(ClientGameTestContext ctx, TestSingleplayerContext world, JsonObject out) {
		BlockPos[] at = new BlockPos[1];
		ctx.runOnClient(mc -> {
			at[0] = mc.player.blockPosition();
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
		});
		BlockPos o = at[0];
		world.getServer().runCommand("fill " + (o.getX() - 30) + " " + o.getY() + " " + (o.getZ() - 2) + " " + (o.getX() + 30) + " " + (o.getY() + 8) + " " + (o.getZ() + 50) + " air");
		world.getServer().runCommand("fill " + (o.getX() - 30) + " " + (o.getY() - 1) + " " + (o.getZ() - 2) + " " + (o.getX() + 30) + " " + (o.getY() - 1) + " " + (o.getZ() + 50) + " smooth_stone");
		world.getServer().runCommand("tp @p " + o.getX() + " " + (o.getY() + 6) + " " + (o.getZ() - 1) + " 0 15");
		ctx.runOnClient(mc -> mc.player.getAbilities().flying = true);
		ctx.waitTicks(40);
		JsonArray list = new JsonArray();
		out.add("frames", list);
		list.add(frame(ctx, "empty", 0));
		for (String mob : new String[] {"mammoth", "corps_villager", "corps_golem", "sky_raider", "rage_warden", "rage_cat", "blue_ravager", "dread_runner", "rage_bull"}) {
			for (int i = 0; i < 25; i++) {
				world.getServer().runCommand("summon lanternring:" + mob + " " + (o.getX() - 12 + i % 5 * 6) + " " + o.getY() + " " + (o.getZ() + 12 + i / 5 * 6) + " {NoAI:1b,Invulnerable:1b,PersistenceRequired:1b}");
			}
			ctx.waitTicks(15);
			int alive = ctx.computeOnClient(mc -> {
				int n = 0;
				for (Entity e : mc.level.entitiesForRendering()) if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(mob)) n++;
				return n;
			});
			list.add(frame(ctx, mob, alive));
			ctx.takeScreenshot("weigh_" + mob);
			world.getServer().runOnServer(server -> {
				for (var level : server.getAllLevels()) {
					List<Entity> gone = new ArrayList<>();
					for (Entity e : level.getAllEntities()) if (!(e instanceof net.minecraft.world.entity.player.Player)) gone.add(e);
					gone.forEach(Entity::discard);
				}
			});
			ctx.waitTicks(10);
		}
		String[] blocks = {"dark_lantern", "red_battery", "orange_lantern", "violet_lantern", "blue_lantern", "red_lantern", "classic_lantern", "torus_lantern", "power_battery", "nebula_lantern", "yellow_lantern"};
		int placed = 0;
		for (String b : blocks) {
			if (!BuiltInRegistries.BLOCK.containsKey(LanternRing.id(b))) continue;
			int col = placed++;
			for (int z = 0; z < 6; z++) {
				world.getServer().runCommand("setblock " + (o.getX() - 10 + col * 2) + " " + o.getY() + " " + (o.getZ() + 6 + z * 2) + " lanternring:" + b);
			}
		}
		ctx.waitTicks(40);
		ctx.takeScreenshot("weigh_lanterns");
		list.add(frame(ctx, "lanterns", placed * 6));
	}

	private static JsonObject frame(ClientGameTestContext ctx, String name, int count) {
		long[] ns = new long[120];
		ctx.waitTicks(10);
		for (int i = 0; i < ns.length; i++) {
			ctx.waitTick();
			ns[i] = ctx.computeOnClient(Minecraft::getFrameTimeNs);
		}
		java.util.Arrays.sort(ns);
		JsonObject o = new JsonObject();
		o.addProperty("scene", name);
		o.addProperty("count", count);
		o.addProperty("medianMs", round(ns[60] / 1e6));
		o.addProperty("slowMs", round(ns[114] / 1e6));
		return o;
	}
}
