package com.sparky.lanternring.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/**
 * A rigged Blockbench model (Modded Entity, box UV, with groups): unlike {@link BbModel}, every
 * Blockbench group becomes a ModelPart of the same name with its pivot and rest rotation, nested
 * as in the outliner, so code can animate the bones by name (see DivingHawkModel). The result is
 * an entity model like the vanilla ones: feet on y=24 in model space, drawn by a LivingEntityRenderer.
 * Cubes named "glow..." go into a second layer with the same bones (drawn full-bright on top).
 */
public final class BbRig {
	public record Layers(LayerDefinition solid, LayerDefinition glow) {
	}

	private BbRig() {
	}

	public static Layers load(String name) {
		return load(name, false);
	}

	/** 🛰 MOONLIFE: the solid layer holds the glowing cubes as well, and the glow is drawn over them. */
	public static Layers loadWhole(String name) {
		return load(name, false, true);
	}

	/**
	 * The same; {@code lean} leaves out faces buried inside their own bone (see HiddenFaces). Only for a rig drawn
	 * solid: a see-through or fading one (the Dread Runner, the Rage Bull) would show the gaps.
	 */
	public static Layers load(String name, boolean lean) {
		return load(name, lean, false);
	}

	private static Layers load(String name, boolean lean, boolean whole) {
		String path = "/assets/" + LanternRing.MOD_ID + "/bbmodel/" + name + ".bbmodel";
		JsonObject json;
		try (InputStream in = BbRig.class.getResourceAsStream(path)) {
			if (in == null) throw new IllegalStateException("missing " + path);
			json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (Exception e) {
			throw new IllegalStateException("Couldn't read " + path, e);
		}
		JsonObject resolution = json.getAsJsonObject("resolution");
		int texW = resolution.get("width").getAsInt();
		int texH = resolution.get("height").getAsInt();
		Map<String, JsonObject> cubes = new HashMap<>();
		for (JsonElement e : json.getAsJsonArray("elements")) {
			JsonObject el = e.getAsJsonObject();
			if (!"cube".equals(str(el, "type", "cube")) || (el.has("visibility") && !el.get("visibility").getAsBoolean())) continue;
			cubes.put(el.get("uuid").getAsString(), el);
		}
		Map<JsonObject, Set<Direction>> faces = new IdentityHashMap<>();
		if (lean) {
			String covers = HiddenFaces.covers(name);
			Set<JsonObject> solid = Collections.newSetFromMap(new IdentityHashMap<>());
			int index = 0;
			for (JsonElement e : json.getAsJsonArray("elements")) {
				if (index < covers.length() && covers.charAt(index) == '1' && wanted(e.getAsJsonObject(), false)) solid.add(e.getAsJsonObject());
				index++;
			}
			for (JsonElement e : json.getAsJsonArray("outliner")) if (e.isJsonObject()) bone(e.getAsJsonObject(), cubes, solid, faces);
		}
		return new Layers(build(json, cubes, whole ? null : false, texW, texH, faces), build(json, cubes, true, texW, texH, faces));
	}

	/** Notes the faces worth drawing of every cube in a bone and the bones below it, each bone on its own: they move apart. */
	private static void bone(JsonObject g, Map<String, JsonObject> cubes, Set<JsonObject> solid, Map<JsonObject, Set<Direction>> faces) {
		List<JsonObject> own = new ArrayList<>();
		for (JsonElement ch : g.getAsJsonArray("children")) {
			if (ch.isJsonObject()) bone(ch.getAsJsonObject(), cubes, solid, faces);
			else if (cubes.get(ch.getAsString()) != null) own.add(cubes.get(ch.getAsString()));
		}
		List<Set<Direction>> seen = HiddenFaces.visible(own.stream().map(el -> BbModel.box(el, solid.contains(el))).toList());
		for (int i = 0; i < own.size(); i++) if (seen.get(i).size() < 6) faces.put(own.get(i), seen.get(i));
	}

	private static LayerDefinition build(JsonObject json, Map<String, JsonObject> cubes, Boolean glow, int texW, int texH, Map<JsonObject, Set<Direction>> faces) {
		MeshDefinition mesh = new MeshDefinition();
		// Blockbench has the feet on y=0 and +Y up; entity models have them on y=24 and +Y down.
		PartDefinition root = mesh.getRoot().addOrReplaceChild("rig", CubeListBuilder.create(), PartPose.offset(0, 24, 0));
		int[] counter = {0};
		List<String> loose = new ArrayList<>();
		for (JsonElement e : json.getAsJsonArray("outliner")) {
			if (e.isJsonObject()) {
				group(root, e.getAsJsonObject(), new float[3], cubes, glow, counter, faces);
			} else {
				loose.add(e.getAsString());
			}
		}
		// Cubes outside any group hang straight off the root.
		CubeListBuilder rest = CubeListBuilder.create();
		for (String id : loose) {
			JsonObject el = cubes.get(id);
			if (el != null && wanted(el, glow)) addCube(root, rest, el, new float[3], counter, faces);
		}
		root.addOrReplaceChild("loose", rest, PartPose.ZERO);
		return LayerDefinition.create(mesh, texW, texH);
	}

	private static void group(PartDefinition parent, JsonObject g, float[] parentOrigin, Map<String, JsonObject> cubes, Boolean glow, int[] counter,
			Map<JsonObject, Set<Direction>> faces) {
		float[] origin = g.has("origin") ? vec(g, "origin") : new float[3];
		float[] rot = g.has("rotation") ? vec(g, "rotation") : new float[3];
		List<JsonObject> plain = new ArrayList<>();
		List<JsonObject> turned = new ArrayList<>();
		for (JsonElement ch : g.getAsJsonArray("children")) {
			if (ch.isJsonObject()) continue;
			JsonObject el = cubes.get(ch.getAsString());
			if (el == null || !wanted(el, glow)) continue;
			(isTurned(el) ? turned : plain).add(el);
		}
		CubeListBuilder list = CubeListBuilder.create();
		for (JsonObject el : plain) box(list, el, origin, faces);
		// Entity model space is Blockbench's turned 180 degrees about Z: x and y flip.
		PartDefinition part = parent.addOrReplaceChild(str(g, "name", "bone" + counter[0]++), list,
				PartPose.offsetAndRotation(-(origin[0] - parentOrigin[0]), -(origin[1] - parentOrigin[1]), origin[2] - parentOrigin[2],
						-rot[0] * Mth.DEG_TO_RAD, -rot[1] * Mth.DEG_TO_RAD, rot[2] * Mth.DEG_TO_RAD));
		for (JsonObject el : turned) addCube(part, null, el, origin, counter, faces);
		for (JsonElement ch : g.getAsJsonArray("children")) {
			if (ch.isJsonObject()) group(part, ch.getAsJsonObject(), origin, cubes, glow, counter, faces);
		}
	}

	private static boolean wanted(JsonObject el, Boolean glow) {
		return glow == null || str(el, "name", "").startsWith("glow") == glow;
	}

	private static boolean isTurned(JsonObject el) {
		if (!el.has("rotation")) return false;
		float[] r = vec(el, "rotation");
		return r[0] != 0 || r[1] != 0 || r[2] != 0;
	}

	/** A cube with its own rotation becomes a child part pivoting on the cube's origin. */
	private static void addCube(PartDefinition parent, CubeListBuilder list, JsonObject el, float[] origin, int[] counter,
			Map<JsonObject, Set<Direction>> faces) {
		if (!isTurned(el) && list != null) {
			box(list, el, origin, faces);
			return;
		}
		float[] pivot = el.has("origin") ? vec(el, "origin") : origin;
		float[] rot = el.has("rotation") ? vec(el, "rotation") : new float[3];
		CubeListBuilder one = CubeListBuilder.create();
		box(one, el, pivot, faces);
		parent.addOrReplaceChild("c" + counter[0]++, one, PartPose.offsetAndRotation(-(pivot[0] - origin[0]), -(pivot[1] - origin[1]),
				pivot[2] - origin[2], -rot[0] * Mth.DEG_TO_RAD, -rot[1] * Mth.DEG_TO_RAD, rot[2] * Mth.DEG_TO_RAD));
	}

	private static void box(CubeListBuilder list, JsonObject el, float[] origin, Map<JsonObject, Set<Direction>> faces) {
		float[] from = vec(el, "from");
		float[] to = vec(el, "to");
		float[] uv = el.has("uv_offset") ? vec(el, "uv_offset") : new float[2];
		float inflate = el.has("inflate") ? el.get("inflate").getAsFloat() : 0f;
		Set<Direction> shown = faces.get(el);
		if (shown != null && inflate == 0) {
			if (!shown.isEmpty()) {
				list.texOffs((int) uv[0], (int) uv[1]).addBox(origin[0] - to[0], origin[1] - to[1], from[2] - origin[2],
						to[0] - from[0], to[1] - from[1], to[2] - from[2], shown);
			}
			return;
		}
		list.texOffs((int) uv[0], (int) uv[1]).addBox(origin[0] - to[0], origin[1] - to[1], from[2] - origin[2],
				to[0] - from[0], to[1] - from[1], to[2] - from[2], new CubeDeformation(inflate));
	}

	private static float[] vec(JsonObject o, String key) {
		JsonArray a = o.getAsJsonArray(key);
		float[] out = new float[a.size()];
		for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
		return out;
	}

	private static String str(JsonObject o, String key, String fallback) {
		return o.has(key) ? o.get(key).getAsString() : fallback;
	}
}
