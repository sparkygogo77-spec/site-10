package com.sparky.lanternring.client.carriage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.carriage.MoveTrack;
import com.sparky.lanternring.client.ShaderGlow;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * BLUEVILLAGE: a model made of textured boxes on bones, with keyed moves, read from cuberig/&lt;name&gt;.json. The same
 * tool (tools/bluevillage) writes the Builder's .glb from the same boxes and keys, so the two always match.
 * Model space: 16 pixels to a block, y up, facing -z, right hand +x. A pose is six numbers a bone: the turns in
 * degrees the way Minecraft's own model parts count them, then a shift in pixels.
 */
public final class CubeRig {
	private static final Map<String, CubeRig> LOADED = new HashMap<>();
	private static final int QUAD = 4 + 20;

	private record Bone(String name, int parent, float x, float y, float z) {
	}

	/** Boxes on one bone worn under one name ("" = always there): nx ny nz lit, then x y z u v for four corners. */
	private record Part(int bone, String group, float[] quads, boolean anyLit) {
	}

	private record Clip(float len, boolean loop, boolean prop, float[][][] tracks) {
	}

	public final float scale;
	private final List<Bone> bones = new ArrayList<>();
	private final List<Part> parts = new ArrayList<>();
	private final Map<String, Clip> clips = new HashMap<>();
	private final RenderType solid, glow;

	private CubeRig(String name) {
		JsonObject root = read(name);
		scale = root.get("scale").getAsFloat();
		Map<String, Integer> index = new HashMap<>();
		for (JsonElement e : root.getAsJsonArray("bones")) {
			JsonObject b = e.getAsJsonObject();
			JsonArray at = b.getAsJsonArray("at");
			String n = b.get("n").getAsString();
			index.put(n, bones.size());
			bones.add(new Bone(n, b.get("p").isJsonNull() ? -1 : index.get(b.get("p").getAsString()), at.get(0).getAsFloat(), at.get(1).getAsFloat(), at.get(2).getAsFloat()));
		}
		float size = root.get("size").getAsFloat();
		Map<String, List<float[]>> sorted = new java.util.LinkedHashMap<>();
		for (JsonElement e : root.getAsJsonArray("quads")) {
			JsonArray q = e.getAsJsonArray();
			float[] out = new float[QUAD];
			for (int i = 0; i < 3; i++) out[i] = q.get(3 + i).getAsFloat();
			out[3] = q.get(2).getAsInt();
			for (int i = 0; i < 20; i++) out[4 + i] = q.get(6 + i).getAsFloat() / (i % 5 >= 3 ? size : 1);
			sorted.computeIfAbsent(q.get(0).getAsInt() + "|" + q.get(1).getAsString(), k -> new ArrayList<>()).add(out);
		}
		sorted.forEach((key, list) -> {
			int bar = key.indexOf('|');
			float[] all = new float[list.size() * QUAD];
			boolean lit = false;
			for (int i = 0; i < list.size(); i++) {
				System.arraycopy(list.get(i), 0, all, i * QUAD, QUAD);
				lit |= list.get(i)[3] > 0;
			}
			parts.add(new Part(Integer.parseInt(key.substring(0, bar)), key.substring(bar + 1), all, lit));
		});
		for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("clips").entrySet()) {
			JsonObject c = e.getValue().getAsJsonObject();
			float[][][] tracks = new float[bones.size()][][];
			for (Map.Entry<String, JsonElement> t : c.getAsJsonObject("tracks").entrySet()) {
				JsonArray keys = t.getValue().getAsJsonArray();
				float[][] out = new float[keys.size()][7];
				for (int k = 0; k < out.length; k++) for (int i = 0; i < 7; i++) out[k][i] = keys.get(k).getAsJsonArray().get(i).getAsFloat();
				tracks[index.get(t.getKey())] = out;
			}
			clips.put(e.getKey(), new Clip(c.get("len").getAsFloat(), c.get("loop").getAsBoolean(), c.get("prop").getAsBoolean(), tracks));
		}
		Identifier tex = LanternRing.id("textures/entity/cuberig/" + name + ".png");
		solid = RenderTypes.entityCutout(tex);
		glow = RenderTypes.entityTranslucentEmissive(LanternRing.id("textures/entity/cuberig/" + name + "_glow.png"));
	}

	public static CubeRig get(String name) {
		return LOADED.computeIfAbsent(name, CubeRig::new);
	}

	private static JsonObject read(String name) {
		String path = "/assets/" + LanternRing.MOD_ID + "/cuberig/" + name + ".json";
		try (InputStream in = CubeRig.class.getResourceAsStream(path)) {
			if (in == null) throw new IllegalStateException("missing " + path);
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (java.io.IOException e) {
			throw new IllegalStateException("Couldn't read " + path, e);
		}
	}

	public int bone(String name) {
		for (int i = 0; i < bones.size(); i++) if (bones.get(i).name.equals(name)) return i;
		throw new IllegalArgumentException("no bone " + name);
	}

	public boolean has(String clip) {
		return clips.containsKey(clip);
	}

	/** Whether the tool of its trade is in hand during this clip. */
	public boolean showsTool(String clip) {
		Clip c = clips.get(clip);
		return c != null && c.prop;
	}

	/** A pose with nothing moved. */
	public float[][] rest() {
		return new float[bones.size()][6];
	}

	/** The pose of a track now: its clip, eased out of the one before it. */
	public float[][] pose(MoveTrack t, float partial) {
		float[][] out = rest();
		add(out, t.move, Mth.lerp(partial, t.oldTime, t.time), t.stride, 1f);
		float ease = Mth.lerp(partial, t.oldEase, t.ease);
		if (ease > 0) {
			ease = ease * ease * (3 - 2 * ease);
			for (float[] b : out) for (int i = 0; i < 6; i++) b[i] *= 1 - ease;
			add(out, t.from, t.fromTime, t.fromStride, ease);
		}
		return out;
	}

	/** MODPOLISH: clip {@code clip} at {@code time} seconds, eased in from {@code from} at {@code fromTime} while {@code ease} runs 1 to 0. */
	public float[][] pose(@Nullable String clip, float time, @Nullable String from, float fromTime, float ease) {
		float[][] out = rest();
		if (clip != null) add(out, clip, time, false, 1f);
		if (from != null && ease > 0) {
			ease = ease * ease * (3 - 2 * ease);
			for (float[] b : out) for (int i = 0; i < 6; i++) b[i] *= 1 - ease;
			add(out, from, fromTime, false, ease);
		}
		return out;
	}

	/** MODPOLISH: how long a clip lasts in seconds (0 when there is none). */
	public float length(String clip) {
		Clip c = clips.get(clip);
		return c == null ? 0 : c.len;
	}

	/** MODPOLISH: whether a clip loops. */
	public boolean loops(String clip) {
		Clip c = clips.get(clip);
		return c != null && c.loop;
	}

	private void add(float[][] out, String name, float time, boolean stride, float weight) {
		Clip c = clips.get(name);
		if (c == null) return;
		float t = stride ? time * c.len : time;
		t = c.loop ? t - c.len * (float) Math.floor(t / c.len) : Mth.clamp(t, 0, c.len);
		for (int b = 0; b < out.length; b++) {
			float[][] keys = c.tracks[b];
			if (keys == null) continue;
			int k = 0;
			while (k < keys.length - 2 && keys[k + 1][0] < t) k++;
			float[] a = keys[k], n = keys[Math.min(k + 1, keys.length - 1)];
			float f = n[0] > a[0] ? Mth.clamp((t - a[0]) / (n[0] - a[0]), 0, 1) : 0;
			f = f * f * (3 - 2 * f);
			for (int i = 0; i < 6; i++) out[b][i] += (a[i + 1] + (n[i + 1] - a[i + 1]) * f) * weight;
		}
	}

	/** A bone's turn in model space (the angles count in Minecraft's turned-over part space). */
	public static Quaternionf turn(float[] p) {
		return new Quaternionf().rotationZ(p[2] * Mth.DEG_TO_RAD).rotateY(-p[1] * Mth.DEG_TO_RAD).rotateX(-p[0] * Mth.DEG_TO_RAD);
	}

	/** Draws the whole rig in a pose: call with the pose stack at its feet, turned so that -z is ahead, one block to a unit. */
	public void render(PoseStack stack, SubmitNodeCollector collector, float[][] pose, int light, int overlay) {
		stack.pushPose();
		stack.scale(scale / 16, scale / 16, scale / 16);
		renderBone(stack, collector, pose, -1, 0, 0, 0, light, overlay);
		stack.popPose();
	}

	private void renderBone(PoseStack stack, SubmitNodeCollector collector, float[][] pose, int parent, float px, float py, float pz, int light, int overlay) {
		for (int i = 0; i < bones.size(); i++) {
			Bone b = bones.get(i);
			if (b.parent != parent) continue;
			float[] p = pose[i];
			stack.pushPose();
			stack.translate(b.x - px + p[3], b.y - py + p[4], b.z - pz + p[5]);
			stack.rotate(turn(p));
			submit(stack, collector, i, "", false, 1, light, overlay);
			renderBone(stack, collector, pose, i, b.x, b.y, b.z, light, overlay);
			stack.popPose();
		}
	}

	/**
	 * Draws the boxes a bone wears under {@code group}, from that bone's own pivot. {@code turned}: the stack is in a
	 * vanilla model part's space (y down, x the other way), as after {@code ModelPart.translateAndRotate}.
	 */
	public void submit(PoseStack stack, SubmitNodeCollector collector, int bone, String group, boolean turned, float unit, int light, int overlay) {
		Bone at = bones.get(bone);
		for (Part part : parts) {
			if (part.bone != bone || !part.group.equals(group)) continue;
			collector.submitCustomGeometry(stack, solid, (p, vc) -> draw(p, vc, part, at, turned, unit, light, overlay, false));
			if (part.anyLit) collector.order(1).submitCustomGeometry(stack, glow, (p, vc) -> draw(p, vc, part, at, turned, unit, ShaderGlow.light(0.8f), OverlayTexture.NO_OVERLAY, true));
		}
	}

	private static void draw(PoseStack.Pose p, VertexConsumer vc, Part part, Bone at, boolean turned, float unit, int light, int overlay, boolean lit) {
		float[] q = part.quads;
		float flip = turned ? -1 : 1;
		for (int i = 0; i < q.length; i += QUAD) {
			if (lit && q[i + 3] == 0) continue;
			// The corners run clockwise in the file; the game wants them the other way round.
			for (int c = 3; c >= 0; c--) {
				int k = i + 4 + c * 5;
				vc.addVertex(p, (q[k] - at.x) * flip * unit, (q[k + 1] - at.y) * flip * unit, (q[k + 2] - at.z) * unit).setColor(-1).setUv(q[k + 3], q[k + 4])
						.setOverlay(overlay).setLight(light).setNormal(p, q[i] * flip, q[i + 1] * flip, q[i + 2]);
			}
		}
	}

	private final Map<Integer, com.sparky.lanternring.client.wound.Cut.Skin> skins = new HashMap<>();

	/** 🩹 WOUNDSALL: every bone that wears boxes, in this pose, for bullets and their holes. */
	public List<com.sparky.lanternring.client.wound.Carved.Placed> placed(float[][] pose) {
		List<com.sparky.lanternring.client.wound.Carved.Placed> out = new ArrayList<>();
		org.joml.Matrix4f[] at = new org.joml.Matrix4f[bones.size()];
		float u = scale / 16;
		for (int i = 0; i < bones.size(); i++) {
			Bone b = bones.get(i), up = b.parent < 0 ? null : bones.get(b.parent);
			float[] p = pose[i];
			at[i] = (up == null ? new org.joml.Matrix4f() : new org.joml.Matrix4f(at[b.parent]))
					.translate((b.x - (up == null ? 0 : up.x) + p[3]) * u, (b.y - (up == null ? 0 : up.y) + p[4]) * u, (b.z - (up == null ? 0 : up.z) + p[5]) * u).rotate(turn(p));
			int bone = i;
			var skin = skins.computeIfAbsent(i, k -> {
				List<float[]> polys = new ArrayList<>();
				for (Part part : parts) if (part.bone == bone && part.group.isEmpty()) for (int q = 0; q < part.quads.length; q += QUAD) {
					float[] f = new float[32];
					for (int c = 0; c < 4; c++) {
						int from = q + 4 + (3 - c) * 5;
						f[c * 8] = (part.quads[from] - b.x) * u;
						f[c * 8 + 1] = (part.quads[from + 1] - b.y) * u;
						f[c * 8 + 2] = (part.quads[from + 2] - b.z) * u;
						f[c * 8 + 3] = part.quads[from + 3];
						f[c * 8 + 4] = part.quads[from + 4];
						System.arraycopy(part.quads, q, f, c * 8 + 5, 3);
					}
					polys.add(f);
				}
				return com.sparky.lanternring.client.wound.Cut.skin(polys);
			});
			if (!skin.polys().isEmpty()) out.add(new com.sparky.lanternring.client.wound.Carved.Placed(skin, b.name, skin, at[i]));
		}
		return out;
	}

	/** The overlay of a hurt (red) or whole entity. */
	public static int overlay(boolean hurt) {
		return OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(hurt));
	}

	/** For the tests: every clip's name. */
	public java.util.Set<String> clipNames() {
		return clips.keySet();
	}

	/** Whether any box is worn under this name. */
	public boolean hasOutfit(@Nullable String group) {
		for (Part p : parts) if (p.group.equals(group)) return true;
		return false;
	}
}
