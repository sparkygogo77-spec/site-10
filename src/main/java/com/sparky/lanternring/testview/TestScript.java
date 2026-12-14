package com.sparky.lanternring.testview;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * TESTVIEW (J, 6 Dec: "watch these tests happen ... it doesnt have to restart everytime"): one test as a small data
 * file, {@code data/<ns>/livetests/<name>.json}. The same file runs headless as a server gametest and in J's own world
 * beside him ({@code /lrtest <name>}); /reload picks up a new or changed file with no restart.
 *
 * <p>Plain Java and Gson only (no Minecraft classes), so the reader is unit-tested with no game. Positions are relative
 * to the test's corner: x, y, z in blocks, y 0 is the floor layer.
 *
 * <pre>
 * { "title": "...", "lane": "slideslam2", "ticks": 40,
 *   "scene":  [ { "from": [0,0,0], "to": [7,5,6], "block": "minecraft:stone" } ],
 *   "standin": { "at": [0.5, 6.05, 3.5], "yaw": -90, "pitch": 0, "hold": "lanternring:web_shooter" },
 *   "mobs":   [ { "name": "cow", "id": "minecraft:cow", "at": [1.5, 1, 4.5], "egg": false } ],
 *   "steps":  [ { "from": 1, "to": 40, "do": "slide", "speed": 0.286 } ],
 *   (WEB6 web words: { "at": 5, "do": "shoot", "hand": 0, "target": [6, 3, 3.5] } shoots a line along the look or at
 *   a spot, "drop" lets it go, { "from": 2, "to": 20, "do": "slam", "speed": 1.2 } shoots straight down and is dragged
 *   down until it lands, { "at": 3, "do": "glob", "mob": "zombie", "height": 0.55 } fires a glob at a mob (that share
 *   of its height) or along the look; checks line_stuck / line_free (value = hand), slammed, crater_at_least,
 *   globbed, mob_webbed.)
 *   "checks": [ { "at": "end", "what": "x_at_least", "value": 6.9, "why": "reached the bottom" } ],
 *   "camera": { "at": [-4, 8, -5], "look": [4, 2, 3] } }
 * </pre>
 */
public final class TestScript {
	/** What a step can do each tick it is active (see {@code ScriptRunner}). */
	public static final Set<String> DOES = Set.of("wait", "slide", "walk", "jump", "turn", "grab", "let_go", "mob_walk",
			// WEB6: the web-shooter's own moves, done as the shooter's client would (it aims, the server decides).
			"shoot", "drop", "slam", "glob",
			// 🧟 ZOMBIEMOD: the zombies words (handovers/open/zombiemod/words.md; ZombieWords plays them).
			"round_start", "spawner", "spawn_zombie", "roll", "fire_at", "fire", "reload", "noise", "repair", "buy", "kill", "kill_all");
	/** What a check can look at. */
	public static final Set<String> WHATS = Set.of("x_at_least", "max_air_ticks", "never_blocked", "on_ground", "held",
			"reeled_within", "thrown", "throw_speed_at_least", "mob_alive", "mob_moved_at_least",
			"line_stuck", "line_free", "slammed", "crater_at_least", "globbed", "mob_webbed",
			"round_is", "zombies_total", "spawned_is", "alive_at_most", "spawn_gap_at_least", "tier_share", "speeds_in_band", "speeds_differ",
			"speed_between", "tier_is", "arrives_sooner", "damage_was", "mob_dead", "points_is", "boards_left", "tear_gaps_at_least", "climbed_in",
			"player_down", "player_hp", "ammo", "slide_locked", "clip_order", "faced_toward", "never_float", "never_inside", "drops_is");
	/** Checks that name a mob. */
	private static final Set<String> MOB_CHECKS = Set.of("held", "reeled_within", "thrown", "mob_alive", "mob_moved_at_least", "mob_webbed",
			"speed_between", "tier_is", "arrives_sooner", "damage_was", "mob_dead", "faced_toward", "climbed_in");
	/** WEB6: steps that may name a mob (a glob at it), which must then be in "mobs". */
	private static final Set<String> MAYBE_MOB_STEPS = Set.of("glob");
	/** Steps that name a mob. */
	private static final Set<String> MOB_STEPS = Set.of("grab", "mob_walk", "fire_at", "kill");
	/** A check's tick when it is checked at the end. */
	public static final int END = -1;

	public record Box(int[] from, int[] to, String block) {
	}

	public record Mob(String name, String id, double[] at, boolean egg) {
	}

	/** One step, active from tick {@code from} to {@code to} (both included); its other fields stay as numbers/words. */
	public record Step(int from, int to, String does, String mob, Map<String, Double> num, double[] to3, Map<String, String> words) {
		/** A word field ("tier", "part"), or the fallback. */
		public String word(String key, String fallback) {
			String v = words.get(key);
			return v == null ? fallback : v;
		}

		public double num(String key, double fallback) {
			Double v = num.get(key);
			return v == null ? fallback : v;
		}
	}

	/** 🧟 ZOMBIEMOD: a check may also carry numbers (min, max, mag, ...), words (tier, other), a target, a list (clips) and "not". */
	public record Check(int at, String what, String mob, double value, String why, Map<String, Double> num, Map<String, String> words, double[] target,
			List<String> list, boolean not) {
		public double num(String key, double fallback) {
			Double v = num.get(key);
			return v == null ? fallback : v;
		}

		public String word(String key, String fallback) {
			String v = words.get(key);
			return v == null ? fallback : v;
		}
	}

	public record Camera(double[] at, double[] look) {
	}

	public final String name;
	public String title = "";
	public String lane = "";
	public int ticks;
	public final List<Box> scene = new ArrayList<>();
	public double[] standIn = {0.5, 1, 0.5};
	public float yaw, pitch;
	public String hold = "";
	/** The stand-in's game mode (empty = survival); creative keeps hostile mobs off it. */
	public String mode = "";
	public final List<Mob> mobs = new ArrayList<>();
	public final List<Step> steps = new ArrayList<>();
	public final List<Check> checks = new ArrayList<>();
	public Camera camera;

	private TestScript(String name) {
		this.name = name;
	}

	/** Reads one test. Throws {@link IllegalArgumentException} saying what is wrong and where, in plain words. */
	public static TestScript parse(String name, String json) {
		JsonObject o;
		try {
			o = JsonParser.parseString(json).getAsJsonObject();
		} catch (RuntimeException e) {
			throw new IllegalArgumentException(name + ": not a JSON object (" + e.getMessage() + ")");
		}
		TestScript s = new TestScript(name);
		s.title = str(o, "title", name);
		s.lane = str(o, "lane", "");
		if (!o.has("ticks")) throw new IllegalArgumentException(name + ": \"ticks\" is missing (how long the test runs)");
		s.ticks = o.get("ticks").getAsInt();
		if (s.ticks < 1 || s.ticks > 2400) throw new IllegalArgumentException(name + ": \"ticks\" must be 1 to 2400, not " + s.ticks);
		if (o.has("scene")) for (JsonElement e : o.getAsJsonArray("scene")) {
			JsonObject b = e.getAsJsonObject();
			int[] from = ints(b, "from", name + " scene"), to = b.has("to") ? ints(b, "to", name + " scene") : from.clone();
			if (!b.has("block")) throw new IllegalArgumentException(name + ": a scene box has no \"block\"");
			s.scene.add(new Box(from, to, b.get("block").getAsString()));
		}
		if (o.has("standin")) {
			JsonObject p = o.getAsJsonObject("standin");
			s.standIn = nums(p, "at", 3, name + " standin");
			s.yaw = p.has("yaw") ? p.get("yaw").getAsFloat() : 0;
			s.pitch = p.has("pitch") ? p.get("pitch").getAsFloat() : 0;
			s.hold = str(p, "hold", "");
			s.mode = str(p, "mode", "");
			if (!s.mode.isEmpty() && !Set.of("survival", "creative", "adventure", "spectator").contains(s.mode))
				throw new IllegalArgumentException(name + ": standin \"mode\" must be survival, creative, adventure or spectator");
		}
		Map<String, Mob> byName = new LinkedHashMap<>();
		if (o.has("mobs")) for (JsonElement e : o.getAsJsonArray("mobs")) {
			JsonObject m = e.getAsJsonObject();
			String n = str(m, "name", "");
			if (n.isEmpty()) throw new IllegalArgumentException(name + ": a mob has no \"name\"");
			if (!m.has("id")) throw new IllegalArgumentException(name + ": mob " + n + " has no \"id\"");
			Mob mob = new Mob(n, m.get("id").getAsString(), nums(m, "at", 3, name + " mob " + n), m.has("egg") && m.get("egg").getAsBoolean());
			if (byName.put(n, mob) != null) throw new IllegalArgumentException(name + ": two mobs are called " + n);
			s.mobs.add(mob);
		}
		Set<String> made = new java.util.HashSet<>(byName.keySet());
		if (o.has("steps")) for (JsonElement e : o.getAsJsonArray("steps")) {
			JsonObject st = e.getAsJsonObject();
			if (!"spawn_zombie".equals(str(st, "do", ""))) continue;
			String m = str(st, "mob", "");
			if (m.isEmpty()) throw new IllegalArgumentException(name + ": spawn_zombie needs a \"mob\" name");
			int count = st.has("n") ? st.get("n").getAsInt() : 1;
			if (count <= 1) made.add(m);
			else for (int i = 1; i <= count; i++) made.add(m + "_" + i);
		}
		if (o.has("steps")) for (JsonElement e : o.getAsJsonArray("steps")) {
			JsonObject st = e.getAsJsonObject();
			String does = str(st, "do", "");
			if (!DOES.contains(does)) throw new IllegalArgumentException(name + ": unknown step \"" + does + "\" (known: " + String.join(", ", sorted(DOES)) + ")");
			int from = st.has("from") ? st.get("from").getAsInt() : st.has("at") ? st.get("at").getAsInt() : 1;
			int to = st.has("to") ? st.get("to").getAsInt() : from;
			if (from < 1 || to < from || to > s.ticks) throw new IllegalArgumentException(name + ": step " + does + " runs " + from + ".." + to + ", outside 1.." + s.ticks);
			String mob = str(st, "mob", "");
			if ((MOB_STEPS.contains(does) || MAYBE_MOB_STEPS.contains(does) && !mob.isEmpty()) && !made.contains(mob))
				throw new IllegalArgumentException(name + ": step " + does + " names mob \"" + mob + "\", which is not in \"mobs\"");
			if (st.has("hand") && st.get("hand").getAsDouble() != 0 && st.get("hand").getAsDouble() != 1)
				throw new IllegalArgumentException(name + ": step " + does + " \"hand\" must be 0 (main) or 1 (off hand)");
			Map<String, Double> num = new LinkedHashMap<>();
			Map<String, String> words = new LinkedHashMap<>();
			double[] to3 = null;
			for (Map.Entry<String, JsonElement> f : st.entrySet()) {
				if (f.getValue().isJsonPrimitive() && f.getValue().getAsJsonPrimitive().isNumber()) num.put(f.getKey(), f.getValue().getAsDouble());
				else if (f.getValue().isJsonPrimitive()) words.put(f.getKey(), f.getValue().getAsString());
			}
			if (st.has("target")) to3 = nums(st, "target", 3, name + " step " + does);
			if (does.equals("mob_walk") && to3 == null) throw new IllegalArgumentException(name + ": mob_walk needs a \"target\" [x, y, z]");
			s.steps.add(new Step(from, to, does, mob, num, to3, words));
		}
		if (o.has("checks")) for (JsonElement e : o.getAsJsonArray("checks")) {
			JsonObject c = e.getAsJsonObject();
			String what = str(c, "what", "");
			if (!WHATS.contains(what)) throw new IllegalArgumentException(name + ": unknown check \"" + what + "\" (known: " + String.join(", ", sorted(WHATS)) + ")");
			int at = !c.has("at") || c.get("at").getAsJsonPrimitive().isString() ? END : c.get("at").getAsInt();
			if (at != END && (at < 1 || at > s.ticks)) throw new IllegalArgumentException(name + ": check " + what + " at tick " + at + ", outside 1.." + s.ticks);
			String mob = str(c, "mob", "");
			if (MOB_CHECKS.contains(what) && !made.contains(mob)) throw new IllegalArgumentException(name + ": check " + what + " names mob \"" + mob + "\", which is not in \"mobs\"");
			Map<String, Double> cnum = new LinkedHashMap<>();
			Map<String, String> cwords = new LinkedHashMap<>();
			List<String> list = new ArrayList<>();
			for (Map.Entry<String, JsonElement> f : c.entrySet()) {
				if (f.getValue().isJsonPrimitive() && f.getValue().getAsJsonPrimitive().isNumber()) cnum.put(f.getKey(), f.getValue().getAsDouble());
				else if (f.getValue().isJsonPrimitive()) cwords.put(f.getKey(), f.getValue().getAsString());
				else if (f.getValue().isJsonArray() && !f.getKey().equals("target")) for (JsonElement x : f.getValue().getAsJsonArray()) list.add(x.getAsString());
			}
			boolean not = c.has("not") && (c.get("not").getAsJsonPrimitive().isBoolean() ? c.get("not").getAsBoolean() : c.get("not").getAsDouble() != 0);
			s.checks.add(new Check(at, what, mob, c.has("value") ? c.get("value").getAsDouble() : 0, str(c, "why", what), cnum, cwords,
					c.has("target") ? nums(c, "target", 3, name + " check " + what) : null, list, not));
		}
		if (o.has("camera")) {
			JsonObject c = o.getAsJsonObject("camera");
			s.camera = new Camera(nums(c, "at", 3, name + " camera"), nums(c, "look", 3, name + " camera"));
		}
		return s;
	}

	/** The steps active at {@code tick} (1-based), in file order. */
	public List<Step> stepsAt(int tick) {
		List<Step> out = new ArrayList<>();
		for (Step s : steps) if (tick >= s.from && tick <= s.to) out.add(s);
		return out;
	}

	/** The checks made at {@code tick}; {@link #END} gives the end checks. */
	public List<Check> checksAt(int tick) {
		List<Check> out = new ArrayList<>();
		for (Check c : checks) if (c.at == tick) out.add(c);
		return out;
	}

	public Mob mob(String n) {
		for (Mob m : mobs) if (m.name.equals(n)) return m;
		return null;
	}

	/** The scene's size in blocks (x, y, z), from 0 to the furthest box corner, at least the stand-in's spot. */
	public int[] size() {
		int[] s = {1 + (int) Math.floor(standIn[0]), 2 + (int) Math.floor(standIn[1]), 1 + (int) Math.floor(standIn[2])};
		for (Box b : scene) for (int i = 0; i < 3; i++) s[i] = Math.max(s[i], Math.max(b.from[i], b.to[i]) + 1);
		for (Mob m : mobs) for (int i = 0; i < 3; i++) s[i] = Math.max(s[i], (int) Math.floor(m.at[i]) + 2);
		return s;
	}

	private static String str(JsonObject o, String k, String fallback) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : fallback;
	}

	private static double[] nums(JsonObject o, String k, int n, String where) {
		if (!o.has(k) || !o.get(k).isJsonArray()) throw new IllegalArgumentException(where + ": \"" + k + "\" must be a list of " + n + " numbers");
		JsonArray a = o.getAsJsonArray(k);
		if (a.size() != n) throw new IllegalArgumentException(where + ": \"" + k + "\" has " + a.size() + " numbers, not " + n);
		double[] out = new double[n];
		for (int i = 0; i < n; i++) out[i] = a.get(i).getAsDouble();
		return out;
	}

	private static int[] ints(JsonObject o, String k, String where) {
		double[] d = nums(o, k, 3, where);
		return new int[] {(int) Math.floor(d[0]), (int) Math.floor(d[1]), (int) Math.floor(d[2])};
	}

	private static List<String> sorted(Set<String> s) {
		List<String> l = new ArrayList<>(s);
		l.sort(null);
		return l;
	}
}
