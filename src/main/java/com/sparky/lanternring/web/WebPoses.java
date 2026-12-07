package com.sparky.lanternring.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * WEB5: WEBPOSES' Blender takes for the web states (assets/lanternring/poses/web_poses.json, packed by
 * tools/web_poses_pack.py), each tick six parts (head, body, right arm, left arm, right leg, left leg) of
 * {xRot, yRot, zRot, x, y, z} (degrees and pixels), the whole body's turn {tilt, yaw, spin} and its path
 * {forward, up, side} in blocks. {@link #forState} gives the take a state plays ({@link WebState#poseTake}).
 */
public final class WebPoses {
	/** One take: its move, the surface it is for, and per tick its parts, whole-body turn and path. */
	public record Take(String code, String move, String surface, float[][][] parts, float[][] whole, float[][] path) {
		public int ticks() {
			return parts.length;
		}
	}

	private static final Map<String, Take> TAKES = new HashMap<>();
	private static boolean loaded;

	private WebPoses() {
	}

	/** Every packed take by its code. */
	public static synchronized Map<String, Take> all() {
		if (!loaded) load();
		return TAKES;
	}

	/** The take {@code code}, or null. */
	public static Take take(String code) {
		return code == null ? null : all().get(code);
	}

	/** The take {@code state} plays, or null when it has none. */
	public static Take forState(WebState state) {
		return take(state.poseTake());
	}

	private static void load() {
		loaded = true;
		try (InputStream in = WebPoses.class.getResourceAsStream("/assets/" + LanternRing.MOD_ID + "/poses/web_poses.json")) {
			if (in == null) return;
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			for (String code : root.keySet()) {
				JsonObject t = root.getAsJsonObject(code);
				JsonArray ticks = t.getAsJsonArray("ticks");
				float[][][] parts = new float[ticks.size()][6][6];
				float[][] whole = new float[ticks.size()][3], path = new float[ticks.size()][3];
				for (int i = 0; i < ticks.size(); i++) {
					JsonObject k = ticks.get(i).getAsJsonObject();
					JsonArray p = k.getAsJsonArray("p");
					for (int a = 0; a < 6; a++) for (int b = 0; b < 6; b++) parts[i][a][b] = p.get(a).getAsJsonArray().get(b).getAsFloat();
					for (int b = 0; b < 3; b++) {
						whole[i][b] = k.getAsJsonArray("w").get(b).getAsFloat();
						path[i][b] = k.getAsJsonArray("path").get(b).getAsFloat();
					}
				}
				TAKES.put(code, new Take(code, t.get("move").getAsString(), t.get("surface").getAsString(), parts, whole, path));
			}
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't read the web poses", e);
		}
	}
}
