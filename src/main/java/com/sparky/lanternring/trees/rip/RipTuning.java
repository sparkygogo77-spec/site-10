package com.sparky.lanternring.trees.rip;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 🌳 TREERIP (J, 16 Dec: "every value a setting"): every number of ripping, holding, throwing and felling trees, held by the
 * server and sent to every player (RipNet), changed in game by the world's owner or an operator (the Tree numbers page, or
 * /treerip set). Saved to config/lanternring-treerip.json, only the changed ones, so an untouched number follows a new default.
 */
public final class RipTuning {
	public static final class Num {
		public final String key, label, group;
		public final double def, min, max, step;
		private volatile double value;

		Num(String group, String key, String label, double def, double min, double max, double step) {
			this.group = group;
			this.key = key;
			this.label = label;
			this.def = def;
			this.min = min;
			this.max = max;
			this.step = step;
			this.value = def;
		}

		public double get() {
			return value;
		}

		public float f() {
			return (float) value;
		}

		public int i() {
			return (int) Math.round(value);
		}

		/** Seconds to ticks, at least one. */
		public int ticks() {
			return Math.max(1, (int) Math.round(value * 20));
		}

		public boolean on() {
			return value >= 0.5;
		}

		public void set(double v) {
			if (!Double.isFinite(v)) return;
			value = Math.max(min, Math.min(max, v));
		}

		public boolean isDefault() {
			return Math.abs(value - def) < 1e-9;
		}
	}

	private static final List<Num> ALL = new ArrayList<>();
	private static String group = "";

	// The power
	static {
		group = "Power";
	}
	public static final Num POWER = num("power_on", "Tree ripping on (1) or off (0)", 1, 0, 1, 1);
	public static final Num EMPTY_HAND = num("needs_empty_hand", "Only with an empty hand (1) or with anything (0)", 1, 0, 1, 1);
	public static final Num REACH = num("rip_reach", "How far away a tree can be ripped (blocks)", 24, 4, 64, 1);
	public static final Num MAX_HELD = num("max_held", "Small trees held at once", 4, 1, 8, 1);
	// Size rules (J: "whatever is the optimal size for a tree to be capable of this"; "redwoods would just rip massive")
	static {
		group = "Size";
	}
	public static final Num SPEAR_MIN_LOGS = num("spear_min_logs", "Spear: fewest logs (shorter is a club)", 3, 1, 20, 1);
	public static final Num SPEAR_MAX_LOGS = num("spear_max_logs", "Spear: most logs (more is a massive chunk)", 16, 4, 60, 1);
	public static final Num MASSIVE_WIDE = num("massive_wide", "Trunk this many blocks across or more is massive", 4, 2, 9, 1);
	public static final Num LOG_TONNES = num("log_tonnes", "Weight of one log (tonnes)", 0.55, 0.05, 3, 0.05);
	public static final Num LEAF_TONNES = num("leaf_tonnes", "Weight of one leaf block (tonnes)", 0.04, 0, 0.5, 0.01);
	public static final Num ROOT_TONNES = num("root_tonnes", "Weight of one root or soil block (tonnes)", 0.35, 0, 2, 0.05);
	public static final Num LEAVES_KEPT = num("leaves_kept", "Share of the crown that stays on a ripped tree", 0.45, 0, 1, 0.05);
	// Roots (J: "we may need roots in the ground to rip it from")
	static {
		group = "Roots";
	}
	public static final Num ROOTS = num("roots_scale", "Roots: how many (x the tree type's own)", 1, 0, 4, 0.1);
	public static final Num ROOT_DEPTH = num("roots_depth", "Roots: how deep (x the tree type's own)", 1, 0.3, 3, 0.1);
	public static final Num CRATER = num("crater", "Soil torn up round the trunk (blocks out)", 1, 0, 4, 1);
	// Rip and hold (J: "rotated like 9 blocks forward above in my FOV depending on how many i pull out")
	static {
		group = "Hold";
	}
	public static final Num RISE = num("rise_time", "Rip: time it takes to tear out (s)", 0.7, 0.1, 4, 0.05);
	public static final Num RISE_HEIGHT = num("rise_height", "Rip: how high it rises before turning (blocks)", 3, 0, 12, 0.5);
	public static final Num HOLD_DIST = num("hold_distance", "Held: how far ahead (blocks)", 9, 3, 24, 0.5);
	public static final Num HOLD_RAISE = num("hold_raise", "Held: how far above the aim (blocks)", 2.6, -2, 8, 0.1);
	public static final Num FAN = num("fan_degrees", "Held: degrees between trees in the fan", 11, 2, 40, 1);
	public static final Num FOLLOW = num("follow", "Held: how quickly it follows the view (0-1, a tonne slows it)", 0.45, 0.05, 1, 0.05);
	public static final Num POINT_TIME = num("point_time", "Held: time the sharp point takes to form (s)", 0.35, 0.05, 3, 0.05);
	// Throw (J: "left click throws it pretty fast and with heavy weight and screenshake")
	static {
		group = "Throw";
	}
	public static final Num SPEED = num("throw_speed", "Throw speed (blocks a tick)", 2.8, 0.5, 8, 0.1);
	public static final Num SPEED_PER_TONNE = num("throw_slow", "Throw: speed lost per tonne", 0.04, 0, 0.3, 0.01);
	public static final Num GRAVITY = num("throw_gravity", "Throw: drop each tick (blocks a tick)", 0.035, 0, 0.2, 0.005);
	public static final Num DRAG = num("throw_drag", "Throw: speed kept each tick", 0.993, 0.9, 1, 0.001);
	public static final Num ASSIST = num("throw_assist", "Throw at the mob in the mob zone (1 on, 0 off)", 1, 0, 1, 1);
	public static final Num DAMAGE = num("hit_damage", "Hit: damage at rest", 8, 0, 100, 1);
	public static final Num DAMAGE_PER = num("hit_damage_per", "Hit: damage per tonne x speed", 3.5, 0, 20, 0.5);
	public static final Num CARRY = num("carry_max", "Pierced bodies one tree carries", 4, 0, 12, 1);
	public static final Num CARRY_SLOW = num("carry_slow", "Each body carried slows it by (share)", 0.12, 0, 0.8, 0.02);
	public static final Num PIN = num("pin_time", "Pinned to the ground or wall for (s)", 6, 0, 60, 0.5);
	public static final Num STUCK = num("stuck_time", "A tree stuck in the ground breaks up after (s)", 40, 2, 600, 2);
	public static final Num STICK_DEPTH = num("stick_depth", "How deep the point goes into soil (blocks)", 1.6, 0, 5, 0.1);
	public static final Num HARD = num("splinter_hardness", "Splinters on blocks this hard or harder (stone 1.5)", 1.5, 0.3, 60, 0.1);
	public static final Num FELL_FORCE = num("fell_force", "Knocks a standing tree over at tonnes x speed of", 6, 0, 100, 1);
	public static final Num SHAKE = num("throw_shake", "Your screen shake on a throw (x)", 1, 0, 3, 0.1);
	public static final Num HITS_PLAYERS = num("hits_players", "Thrown trees hit players (1) or pass them (0)", 1, 0, 1, 1);
	// Massive (redwoods)
	static {
		group = "Massive";
	}
	public static final Num MASSIVE_ON = num("massive_on", "Massive trees can be ripped (1) or not (0)", 1, 0, 1, 1);
	public static final Num MASSIVE_SLOW = num("massive_slow", "Walking speed while dragging one (share kept)", 0.6, 0.1, 1, 0.05);
	public static final Num SWING_TIME = num("swing_time", "Swing: time (s)", 0.7, 0.2, 3, 0.05);
	public static final Num SWING_ARC = num("swing_arc", "Swing: arc (degrees)", 150, 30, 330, 5);
	public static final Num SWING_DAMAGE = num("swing_damage", "Swing: damage", 24, 0, 200, 1);
	public static final Num SWING_PUSH = num("swing_push", "Swing: how hard it throws what it hits", 3.2, 0, 12, 0.1);
	// Felling and the reactions (J: "scare animals because its likely pretty heavy"; "like a car ... a gust of wind past you")
	static {
		group = "Felling and reactions";
	}
	public static final Num BLAST_FELLS = num("blast_fells", "Blasts knock trees over (1 on, 0 off)", 1, 0, 1, 1);
	public static final Num BLAST_MAX = num("blast_max", "Most trees one blast knocks over", 8, 0, 40, 1);
	public static final Num SCARE = num("scare_radius", "Animals flee a landing tree within (blocks, x its weight)", 14, 0, 64, 1);
	public static final Num SCARE_TIME = num("scare_time", "Animals flee for (s)", 4, 0.5, 30, 0.5);
	public static final Num SCARE_SPEED = num("scare_speed", "Animals flee at (x their walk)", 2, 0.5, 4, 0.1);
	public static final Num GUST = num("gust_radius", "Pass-by gust reaches (blocks from the line)", 4.5, 0, 16, 0.5);
	public static final Num GUST_FORCE = num("gust_force", "Pass-by gust strength (x)", 1, 0, 4, 0.1);
	public static final Num FLINCH = num("flinch_push", "Mobs a tree passes are pushed by", 0.35, 0, 3, 0.05);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private RipTuning() {
	}

	private static Num num(String key, String label, double def, double min, double max, double step) {
		Num n = new Num(group, key, label, def, min, max, step);
		ALL.add(n);
		return n;
	}

	public static List<Num> all() {
		return Collections.unmodifiableList(ALL);
	}

	public static Num byKey(String key) {
		for (Num n : ALL) if (n.key.equals(key)) return n;
		return null;
	}

	public static void resetAll() {
		for (Num n : ALL) n.set(n.def);
	}

	public static String write() {
		Map<String, Double> m = new LinkedHashMap<>();
		for (Num n : ALL) m.put(n.key, n.get());
		return GSON.toJson(m);
	}

	/** Sets each named number it knows; returns how many. */
	public static int read(String json) {
		if (json == null || json.isBlank()) return 0;
		JsonObject o;
		try {
			JsonElement el = JsonParser.parseString(json);
			if (!el.isJsonObject()) return 0;
			o = el.getAsJsonObject();
		} catch (RuntimeException e) {
			return 0;
		}
		int k = 0;
		for (Num n : ALL) {
			JsonElement v = o.get(n.key);
			if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) continue;
			n.set(v.getAsDouble());
			k++;
		}
		return k;
	}

	public static String format(double v) {
		return String.format(Locale.ROOT, "%.3f", v).replaceAll("\\.?0+$", "");
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-treerip.json");
	}

	public static void load() {
		Path p = file();
		if (!Files.exists(p)) return;
		try (Reader r = Files.newBufferedReader(p)) {
			StringBuilder b = new StringBuilder();
			char[] buf = new char[4096];
			for (int n; (n = r.read(buf)) > 0; ) b.append(buf, 0, n);
			read(b.toString());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't read {}", p, e);
		}
	}

	public static void save() {
		Map<String, Double> m = new LinkedHashMap<>();
		for (Num n : ALL) if (!n.isDefault()) m.put(n.key, n.get());
		try (Writer w = Files.newBufferedWriter(file())) {
			GSON.toJson(m, w);
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't save {}", file(), e);
		}
	}
}
