package com.sparky.lanternring.wound;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🩹 WOUNDSALL: every creature's own body, box for box as its model has it, standing. The models are the client's; they were
 * measured once (gametest BodyTableMaker, tools/bodies.mjs) and the server reads {@code lanternring/bodies.json}. Space: feet at
 * 0, right +x, up +y, face toward -z.
 */
public final class BodyTable {
	/**
	 * One box: its limb, whether it is that limb's biggest, which piece of the limb ({@link Limbs#seg}), its name, the box and
	 * where it stands. {@code neck}: where it turns with the head's look (null: it does not).
	 */
	public record Piece(int limb, boolean main, int seg, String name, float[] box, Matrix4f at, @Nullable Vector3f neck) {
	}

	public final float h, w;
	public final List<Piece> pieces = new ArrayList<>();
	/** Round the trunk and round the skull, standing. */
	public final float[] trunk, skull;
	/** The trunk is taller than it is long: a chest over a belly, not a chest before one. */
	public final boolean upright;

	private static Map<String, BodyTable> all;

	private BodyTable(String id, JsonObject o) {
		h = o.get("h").getAsFloat();
		w = o.get("w").getAsFloat();
		Map<String, String> say = Creatures.of(id.replace("#baby", "")).limbs();
		record Raw(String n, float[] b, Matrix4f at, int limb, float size) {
		}
		List<Raw> raws = new ArrayList<>();
		Map<String, Vector3f> heads = new HashMap<>();
		Map<String, Integer> segs = new HashMap<>();
		for (JsonElement e : o.getAsJsonArray("parts")) {
			JsonObject p = e.getAsJsonObject();
			String n = p.get("n").getAsString();
			float[] b = floats(p.getAsJsonArray("b")), t = floats(p.getAsJsonArray("at"));
			// A flat part (a fin, a feather) still has to be met.
			for (int k = 0; k < 3; k++) if (b[3 + k] - b[k] < 0.03f) {
				b[k] -= 0.015f;
				b[3 + k] += 0.015f;
			}
			Matrix4f at = new Matrix4f().translate(t[0], t[1], t[2]).rotate(new Quaternionf(t[3], t[4], t[5], t[6]).normalize());
			boolean right = at.transformPosition(new Vector3f((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2)).x > 0;
			String told = say.get(Limbs.last(n));
			int dot = told == null ? -1 : told.indexOf('.');
			if (dot > 0) segs.put(Limbs.last(n), told.charAt(dot + 1) - '0');
			int limb = told == null ? Limbs.of(n, right) : limb(dot > 0 ? told.substring(0, dot) : told, right);
			if (limb == Limbs.BOTH_ARMS || limb == Limbs.BOTH_LEGS) {
				float mid = (b[0] + b[3]) / 2;
				boolean arms = limb == Limbs.BOTH_ARMS;
				raws.add(new Raw(n, new float[] {b[0], b[1], b[2], mid, b[4], b[5]}, at, arms ? BodyMap.ARM_L : BodyMap.LEG_L, size(b) / 2));
				raws.add(new Raw(n, new float[] {mid, b[1], b[2], b[3], b[4], b[5]}, at, arms ? BodyMap.ARM_R : BodyMap.LEG_R, size(b) / 2));
			} else raws.add(new Raw(n, b, at, limb, size(b)));
			if (!n.contains("#") && Limbs.last(n).startsWith("head") && told == null) heads.putIfAbsent(n, new Vector3f(t[0], t[1], t[2]));
		}
		Map<Integer, Raw> most = new HashMap<>();
		for (Raw r : raws) most.merge(r.limb, r, (a, b) -> b.size > a.size ? b : a);
		for (Raw r : raws) {
			Vector3f neck = null;
			for (Map.Entry<String, Vector3f> e : heads.entrySet())
				if ((r.n + "/").startsWith(e.getKey() + "/") || r.n.startsWith(e.getKey() + "#")) neck = neck == null || e.getKey().length() < 5 ? e.getValue() : neck;
			pieces.add(new Piece(r.limb, most.get(r.limb) == r, segs.getOrDefault(Limbs.last(r.n), Limbs.seg(r.n)), r.n, r.b, r.at, neck));
		}
		skull = round(BodyMap.HEAD, true);
		float[] body = round(BodyMap.BODY, false);
		if (body == null) body = round(BodyMap.SHELL, false);
		trunk = body != null ? body : skull != null ? skull : new float[] {-w / 2, 0, -w / 2, w / 2, h, w / 2};
		upright = trunk[4] - trunk[1] > (trunk[5] - trunk[2]) * 0.95f;
	}

	/** How far it sinks when its legs no longer carry it: most of the way to its belly. */
	public float sink() {
		return Math.max(0, trunk[1]) * 0.72f;
	}

	private static float size(float[] b) {
		return (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]);
	}

	private static int limb(String name, boolean right) {
		return switch (name) {
			case "head" -> BodyMap.HEAD;
			case "jaw" -> BodyMap.JAW;
			case "arm" -> right ? BodyMap.ARM_R : BodyMap.ARM_L;
			case "leg" -> right ? BodyMap.LEG_R : BodyMap.LEG_L;
			case "tail" -> BodyMap.TAIL;
			case "wing" -> right ? BodyMap.WING_R : BodyMap.WING_L;
			case "trunk" -> BodyMap.TRUNK;
			case "horn" -> BodyMap.HORN;
			case "neck" -> BodyMap.NECK;
			case "shell" -> BodyMap.SHELL;
			default -> BodyMap.BODY;
		};
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[a.size()];
		for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
		return f;
	}

	/** The box round every piece of a limb (or only its biggest) as it stands; null when it has none. */
	private float[] round(int limb, boolean mainOnly) {
		float[] out = null;
		for (Piece p : pieces) {
			if (p.limb != limb || mainOnly && !p.main) continue;
			if (out == null) out = new float[] {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f};
			for (int i = 0; i < 8; i++) {
				Vector3f v = p.at.transformPosition(new Vector3f(p.box[(i & 1) * 3], p.box[1 + (i >> 1 & 1) * 3], p.box[2 + (i >> 2 & 1) * 3]));
				for (int k = 0; k < 3; k++) {
					out[k] = Math.min(out[k], v.get(k));
					out[3 + k] = Math.max(out[3 + k], v.get(k));
				}
			}
		}
		return out;
	}

	private static Map<String, BodyTable> all() {
		if (all != null) return all;
		Map<String, BodyTable> m = new HashMap<>();
		try (InputStream in = BodyTable.class.getResourceAsStream("/lanternring/bodies.json")) {
			JsonObject root = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
			for (Map.Entry<String, JsonElement> e : root.entrySet()) m.put(e.getKey(), new BodyTable(e.getKey(), e.getValue().getAsJsonObject()));
		} catch (Exception e) {
			LanternRing.LOGGER.warn("creatures' bodies not read: {}", e.toString());
		}
		return all = m;
	}

	/** The body of a creature by its id, grown or young; null when nobody has measured it. */
	public static @Nullable BodyTable of(String id, boolean baby) {
		BodyTable t = baby ? all().get(id + "#baby") : null;
		return t != null ? t : all().get(id);
	}

	public static Set<String> ids() {
		return new TreeSet<>(all().keySet());
	}
}
