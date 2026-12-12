package com.sparky.lanternring.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Direction;

/**
 * JARLEAN: finds the faces of a box model that nobody can ever see, because they lie buried in (or pressed flat
 * against) other solid boxes that always move with them, so they are never made or drawn. The model looks the same.
 * Only boxes whose whole texture is opaque may cover, and only boxes turned the same way are compared.
 */
final class HiddenFaces {
	private static final Direction[] SIDES = Direction.values();
	private static final float IN = 0.002f, SAME = 1e-4f;

	/** One box in model space (pixels): its corners before turning, its pivot and turn (degrees), and whether it hides what is behind it. */
	record Box(float[] from, float[] to, float[] pivot, float[] turn, float inflate, boolean covers) {
	}

	private HiddenFaces() {
	}

	/** For every box the faces worth drawing (in ModelPart's own directions), all six where none is hidden. */
	static List<Set<Direction>> visible(List<Box> boxes) {
		int n = boxes.size();
		float[][] lo = new float[n][], hi = new float[n][];
		for (int i = 0; i < n; i++) {
			Box b = boxes.get(i);
			float[] p = unturn(b.pivot, b.turn);
			lo[i] = new float[3];
			hi[i] = new float[3];
			for (int k = 0; k < 3; k++) {
				float shift = p[k] - b.pivot[k];
				lo[i][k] = Math.min(b.from[k], b.to[k]) - b.inflate + shift;
				hi[i][k] = Math.max(b.from[k], b.to[k]) + b.inflate + shift;
			}
		}
		// The covering boxes of each turn, along x: only those that start before a box ends can touch it.
		Map<List<Float>, List<Integer>> byTurn = new HashMap<>();
		for (int i = 0; i < n; i++) if (boxes.get(i).covers) byTurn.computeIfAbsent(turn(boxes.get(i)), k -> new ArrayList<>()).add(i);
		for (List<Integer> l : byTurn.values()) l.sort((p, q) -> Float.compare(lo[p][0], lo[q][0]));
		List<Set<Direction>> out = new ArrayList<>(n);
		List<float[]> covers = new ArrayList<>();
		List<Integer> touching = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			Set<Direction> seen = EnumSet.allOf(Direction.class);
			touching.clear();
			for (int j : byTurn.getOrDefault(turn(boxes.get(i)), List.of())) {
				if (lo[j][0] > hi[i][0] + SAME) break;
				if (j != i && hi[j][0] >= lo[i][0] - SAME && lo[j][1] <= hi[i][1] + SAME && hi[j][1] >= lo[i][1] - SAME
						&& lo[j][2] <= hi[i][2] + SAME && hi[j][2] >= lo[i][2] - SAME) touching.add(j);
			}
			if (touching.isEmpty()) {
				out.add(seen);
				continue;
			}
			for (Direction d : SIDES) {
				int a = d.getAxis().ordinal(), u = (a + 1) % 3, v = (a + 2) % 3;
				boolean up = d.getAxisDirection() == Direction.AxisDirection.POSITIVE;
				float plane = up ? hi[i][a] : lo[i][a], near = up ? plane : plane - IN, far = up ? plane + IN : plane;
				covers.clear();
				for (int j : touching) {
					if (lo[j][a] > near + SAME || hi[j][a] < far - SAME) continue;
					if (lo[j][u] >= hi[i][u] || hi[j][u] <= lo[i][u] || lo[j][v] >= hi[i][v] || hi[j][v] <= lo[i][v]) continue;
					covers.add(new float[] {lo[j][u], lo[j][v], hi[j][u], hi[j][v]});
				}
				if (!covers.isEmpty() && covered(lo[i][u], lo[i][v], hi[i][u], hi[i][v], covers, 0)) seen.remove(d);
			}
			out.add(seen);
		}
		return out;
	}

	private static List<Float> turn(Box b) {
		return List.of(b.turn[0], b.turn[1], b.turn[2]);
	}

	/** Whether the rectangle lies wholly under the covers from index {@code from} on. */
	private static boolean covered(float x0, float y0, float x1, float y1, List<float[]> covers, int from) {
		if (x1 - x0 < SAME || y1 - y0 < SAME) return true;
		for (int i = from; i < covers.size(); i++) {
			float[] c = covers.get(i);
			float a = Math.max(x0, c[0]), b = Math.max(y0, c[1]), x = Math.min(x1, c[2]), y = Math.min(y1, c[3]);
			if (x - a < SAME || y - b < SAME) continue;
			return covered(x0, y0, a, y1, covers, i + 1) && covered(x, y0, x1, y1, covers, i + 1)
					&& covered(a, y0, x, b, covers, i + 1) && covered(a, y, x, y1, covers, i + 1);
		}
		return false;
	}

	/** Undoes ModelPart's turn (Z, then Y, then X, about the axes). */
	private static float[] unturn(float[] p, float[] t) {
		if (t[0] == 0 && t[1] == 0 && t[2] == 0) return p.clone();
		org.joml.Vector3f v = new org.joml.Matrix3f().rotationZYX((float) Math.toRadians(t[2]), (float) Math.toRadians(t[1]), (float) Math.toRadians(t[0]))
				.transpose().transform(new org.joml.Vector3f(p[0], p[1], p[2]));
		return new float[] {v.x, v.y, v.z};
	}

	private static JsonObject covers;

	/**
	 * For each box of a Blockbench model, in file order, '1' when its texture is opaque all round: from bbmodel/covers.json,
	 * which tools/lean_models.mjs writes (reading big pictures here would stall the game). A model it does not list hides nothing.
	 */
	static synchronized String covers(String model) {
		if (covers == null) {
			try (InputStream in = HiddenFaces.class.getResourceAsStream("/assets/" + LanternRing.MOD_ID + "/bbmodel/covers.json")) {
				covers = in == null ? new JsonObject() : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			} catch (IOException | JsonParseException e) {
				covers = new JsonObject();
			}
		}
		return covers.has(model) ? covers.get(model).getAsString() : "";
	}
}
