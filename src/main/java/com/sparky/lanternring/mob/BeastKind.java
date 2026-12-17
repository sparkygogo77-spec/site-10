package com.sparky.lanternring.mob;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MODPOLISH: one creature of J's, as data (lanternring/beasts.json): which model and looks, its size, its body (health,
 * armour, weak points, weight), how it moves (walk and run speed, home: land, water, both), how it thinks (hostile or
 * shy, what it eats, when it flees), where it lives, its clips per state, its sounds and drops. One {@link Beast} class
 * plays all of them, so a new creature from the Builder is a row here and a packed model, not new code.
 */
public final class BeastKind {
	public enum Home { LAND, WATER, BOTH }

	public final String id;
	/** "lmob:name" (vertex-colour model, assets/lanternring/lmob/name.lmob) or "cube:name" (cuberig/name.json); one per look. */
	public final List<String> looks;
	public final float width, height, eye, scale;
	public final double health, speed, runFactor, armour, toughness, attack, reach, knockback;
	public final Home home;
	public final boolean hostile, shy, boss, subpar;
	/** SEAPOLISH: the model tilts nose up and down with its swim (the megalodon). */
	public final boolean swimPitch;
	/** Below this share of its health it runs from what hurts it (0: never). */
	public final double flee;
	public final List<String> eats, biomes, weak;
	public final int spawnWeight, spawnMin, spawnMax;
	public final double weightKg, burrows, walkBps, runBps, attackSeconds, attackHitAt, specialSeconds;
	/** state name (idle, walk, run, attack, hurt, death, special, swim, eat) to the clip name in the model. */
	public final Map<String, String> clips;
	public final Map<String, String> sounds;
	public final float pitch, volume;
	public final List<Object[]> drops;
	public final String rating, thinks, armourWords;

	private BeastKind(String id, JsonObject o) {
		this.id = id;
		looks = strings(o, "looks");
		JsonArray size = o.getAsJsonArray("size");
		width = size.get(0).getAsFloat();
		height = size.get(1).getAsFloat();
		eye = size.size() > 2 ? size.get(2).getAsFloat() : height * 0.85f;
		scale = num(o, "scale", 1);
		health = num(o, "health", 40);
		speed = num(o, "speed", 0.25);
		runFactor = num(o, "run", 1.8);
		armour = num(o, "armour", 0);
		toughness = num(o, "toughness", 0);
		attack = num(o, "attack", 6);
		reach = num(o, "reach", width * 0.6 + 1.5);
		knockback = num(o, "knockback", 0.5);
		home = Home.valueOf(str(o, "home", "land").toUpperCase());
		hostile = o.has("hostile") && o.get("hostile").getAsBoolean();
		shy = o.has("shy") && o.get("shy").getAsBoolean();
		boss = o.has("boss") && o.get("boss").getAsBoolean();
		subpar = o.has("subpar") && o.get("subpar").getAsBoolean();
		swimPitch = o.has("swimPitch") && o.get("swimPitch").getAsBoolean();
		flee = num(o, "flee", 0);
		eats = strings(o, "eats");
		biomes = strings(o, "biomes");
		weak = strings(o, "weak");
		JsonArray sp = o.has("spawn") ? o.getAsJsonArray("spawn") : null;
		spawnWeight = sp == null ? 0 : sp.get(0).getAsInt();
		spawnMin = sp == null ? 1 : sp.get(1).getAsInt();
		spawnMax = sp == null ? 1 : sp.get(2).getAsInt();
		weightKg = num(o, "weight", 100);
		burrows = num(o, "burrows", 0);
		walkBps = num(o, "walkBps", 1.5);
		runBps = num(o, "runBps", 4);
		attackSeconds = num(o, "attackSeconds", 1.2);
		attackHitAt = num(o, "attackHitAt", 0.45);
		specialSeconds = num(o, "specialSeconds", 2.5);
		clips = map(o, "clips");
		sounds = map(o, "sounds");
		pitch = num(o, "pitch", 1);
		volume = num(o, "volume", 1);
		drops = new ArrayList<>();
		if (o.has("drops")) for (JsonElement e : o.getAsJsonArray("drops")) {
			JsonArray d = e.getAsJsonArray();
			drops.add(new Object[] {d.get(0).getAsString(), d.get(1).getAsInt(), d.get(2).getAsInt()});
		}
		rating = str(o, "rating", "");
		thinks = str(o, "thinks", "");
		armourWords = str(o, "armourWords", "hide");
	}

	public String clip(String state) {
		return clips.get(state);
	}

	private static float num(JsonObject o, String k, double d) {
		return o.has(k) ? o.get(k).getAsFloat() : (float) d;
	}

	private static String str(JsonObject o, String k, String d) {
		return o.has(k) ? o.get(k).getAsString() : d;
	}

	private static List<String> strings(JsonObject o, String k) {
		List<String> out = new ArrayList<>();
		if (o.has(k)) for (JsonElement e : o.getAsJsonArray(k)) out.add(e.getAsString());
		return out;
	}

	private static Map<String, String> map(JsonObject o, String k) {
		Map<String, String> out = new LinkedHashMap<>();
		if (o.has(k)) for (var e : o.getAsJsonObject(k).entrySet()) out.put(e.getKey(), e.getValue().getAsString());
		return out;
	}

	/** Every row of lanternring/beasts.json, in file order (rows whose key starts with _ are notes). */
	public static Map<String, BeastKind> load() {
		Map<String, BeastKind> out = new LinkedHashMap<>();
		try (InputStream in = BeastKind.class.getResourceAsStream("/lanternring/beasts.json")) {
			if (in == null) throw new IllegalStateException("missing lanternring/beasts.json");
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			for (var e : root.entrySet()) {
				if (e.getKey().startsWith("_")) continue;
				out.put(e.getKey(), new BeastKind(e.getKey(), e.getValue().getAsJsonObject()));
			}
		} catch (java.io.IOException e) {
			throw new IllegalStateException("Couldn't read lanternring/beasts.json", e);
		}
		return out;
	}
}
