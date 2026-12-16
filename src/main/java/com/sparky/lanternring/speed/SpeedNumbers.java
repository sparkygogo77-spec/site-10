package com.sparky.lanternring.speed;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * ⚡ SUPERSPEED: every number of super speed, each one a slider (J, 4-6 Dec: "i want sliders please"). The three feels
 * (smooth sprint, lightning streak, time-slow) each keep their own copy of the feel numbers, so switching the feel live
 * swaps the whole set; the rest (walls, water, hits, chunks) are shared. Saved to config/lanternring-superspeed.json, only
 * the numbers that differ from the default. No game classes: a javac check reads it.
 */
public final class SpeedNumbers {
	/** The three feels, switched live (Shift + the super speed key, or the Ring Lab's Movement tab). */
	public enum Feel {
		SMOOTH, LIGHTNING, TIME_SLOW;

		public Feel next() {
			return values()[(ordinal() + 1) % values().length];
		}

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** One slider: its key, range, step, the unit shown, and its default for each feel (one value when shared). */
	public record Num(String key, boolean perFeel, double min, double max, double step, String unit, double[] defaults) {
		public double def(Feel feel) {
			return perFeel ? defaults[feel.ordinal()] : defaults[0];
		}

		public double snap(double v) {
			double s = Math.round((SpeedMath.clamp(v, min, max) - min) / step) * step + min;
			return Math.round(s * 1000) / 1000.0;
		}

		/** The number as words on the slider ("42 b/s", "60%", "1.5 s", "off"). */
		public String show(double v) {
			if (offAtMax() && v >= max - 1e-6) return "off";
			String n = step >= 1 ? String.valueOf(Math.round(v)) : step >= 0.1 ? String.format(Locale.ROOT, "%.1f", v) : String.format(Locale.ROOT, "%.2f", v);
			return unit.isEmpty() ? n : n + (unit.equals("%") ? "%" : " " + unit);
		}

		/** Sliders whose top end turns the thing off (a wall run you never start). */
		public boolean offAtMax() {
			return key.equals(WALL_FROM) || key.equals(WATER_FROM) || key.equals(HIT_FROM);
		}
	}

	// Per feel (smooth / lightning / time-slow).
	public static final String TOP = "top_speed", CRUISE = "cruise", BUILD = "build_time", BRAKE = "brake_time", GRIP = "turn_grip",
			FOV = "fov", STREAKS = "streaks", LIGHTNING = "lightning", GHOSTS = "ghosts", WIND = "wind", WORLD = "world_speed",
			SLOW_FROM = "slow_from", TINT = "tint", LEAN = "lean";
	// Shared.
	public static final String WALL_FROM = "wall_from", WALL_CLIMB = "wall_climb", WALL_GRIP = "wall_grip", WATER_FROM = "water_from",
			HIT_FROM = "hit_from", LAUNCH = "launch", HIT_HEARTS = "hit_hearts", STEP_UP = "step_up", SAFE_FALL = "safe_fall",
			CHUNK_LEAD = "chunk_lead", CHUNK_AHEAD = "chunk_ahead", SLOW_RADIUS = "slow_radius", SKID = "skid_time", TAP = "tap_time";

	public static final List<Num> ALL = List.of(
			feel(TOP, 8, 120, 1, "b/s", 30, 60, 45),
			feel(CRUISE, 0, 100, 5, "%", 60, 50, 60),
			feel(BUILD, 0.2, 6, 0.1, "s", 2.0, 1.0, 1.6),
			feel(BRAKE, 0.05, 2, 0.05, "s", 0.4, 0.3, 0.5),
			feel(GRIP, 5, 100, 5, "%", 35, 25, 40),
			feel(FOV, 0, 60, 1, "%", 18, 28, 12),
			feel(STREAKS, 0, 200, 10, "%", 100, 150, 60),
			feel(LIGHTNING, 0, 200, 10, "%", 0, 100, 20),
			feel(GHOSTS, 0, 200, 10, "%", 50, 20, 100),
			feel(WIND, 0, 200, 10, "%", 100, 80, 60),
			feel(WORLD, 10, 100, 5, "%", 100, 50, 20),
			feel(SLOW_FROM, 0, 100, 5, "%", 90, 90, 60),
			feel(TINT, 0, 100, 5, "%", 0, 15, 55),
			feel(LEAN, 0, 15, 0.5, "°", 3, 5, 2),
			shared(WALL_FROM, 4, 80, 1, "b/s", 14),
			shared(WALL_CLIMB, 10, 100, 5, "%", 55),
			shared(WALL_GRIP, 0.2, 5, 0.1, "s", 1.6),
			shared(WATER_FROM, 4, 80, 1, "b/s", 12),
			shared(HIT_FROM, 4, 80, 1, "b/s", 10),
			shared(LAUNCH, 0, 300, 10, "%", 100),
			shared(HIT_HEARTS, 0, 20, 0.5, "hearts", 4),
			shared(STEP_UP, 0.6, 3, 0.1, "blocks", 1.1),
			shared(SAFE_FALL, 0, 60, 1, "blocks", 16),
			shared(CHUNK_LEAD, 0.2, 5, 0.1, "s", 1.2),
			shared(CHUNK_AHEAD, 0, 8, 0.5, "s", 3),
			shared(SLOW_RADIUS, 8, 128, 4, "blocks", 48),
			shared(SKID, 0.05, 1.5, 0.05, "s", 0.25),
			shared(TAP, 0.1, 0.8, 0.05, "s", 0.3));

	private static final Map<String, Num> BY_KEY = new LinkedHashMap<>();

	static {
		for (Num n : ALL) BY_KEY.put(n.key, n);
	}

	private static Num feel(String key, double min, double max, double step, String unit, double smooth, double lightning, double slow) {
		return new Num(key, true, min, max, step, unit, new double[] {smooth, lightning, slow});
	}

	private static Num shared(String key, double min, double max, double step, String unit, double value) {
		return new Num(key, false, min, max, step, unit, new double[] {value});
	}

	public static Num num(String key) {
		Num n = BY_KEY.get(key);
		if (n == null) throw new IllegalArgumentException("No super speed number " + key);
		return n;
	}

	/** The feel numbers shown first, then the shared ones. */
	public static List<Num> perFeel() {
		List<Num> out = new ArrayList<>();
		for (Num n : ALL) if (n.perFeel) out.add(n);
		return out;
	}

	public static List<Num> shared() {
		List<Num> out = new ArrayList<>();
		for (Num n : ALL) if (!n.perFeel) out.add(n);
		return out;
	}

	/** The values: [feel ordinal][index in ALL] (shared numbers live in slot 0 of every feel). */
	private final double[][] values = new double[Feel.values().length][ALL.size()];
	public Feel feel = Feel.LIGHTNING;

	public SpeedNumbers() {
		resetAll();
	}

	public double get(String key) {
		return get(feel, key);
	}

	public double get(Feel f, String key) {
		Num n = num(key);
		return values[n.perFeel ? f.ordinal() : 0][ALL.indexOf(n)];
	}

	public void set(Feel f, String key, double v) {
		Num n = num(key);
		values[n.perFeel ? f.ordinal() : 0][ALL.indexOf(n)] = n.snap(v);
	}

	public boolean isDefault(Feel f, String key) {
		return Math.abs(get(f, key) - num(key).def(f)) < 1e-6;
	}

	public void reset(Feel f, String key) {
		Num n = num(key);
		values[n.perFeel ? f.ordinal() : 0][ALL.indexOf(n)] = n.def(f);
	}

	public void resetAll() {
		for (Feel f : Feel.values()) for (Num n : ALL) values[f.ordinal()][ALL.indexOf(n)] = n.def(n.perFeel ? f : Feel.SMOOTH);
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Only what differs from the defaults, so a new default reaches J unless he set that number himself. */
	public String toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("_readme", "⚡ Super speed (Ring Lab > Super speed, or /lanternring speed). Only numbers you changed are kept here.");
		root.addProperty("feel", feel.id());
		JsonObject shared = new JsonObject();
		for (Num n : shared()) if (!isDefault(Feel.SMOOTH, n.key)) shared.addProperty(n.key, get(Feel.SMOOTH, n.key));
		root.add("shared", shared);
		for (Feel f : Feel.values()) {
			JsonObject o = new JsonObject();
			for (Num n : perFeel()) if (!isDefault(f, n.key)) o.addProperty(n.key, get(f, n.key));
			root.add(f.id(), o);
		}
		return GSON.toJson(root);
	}

	public static SpeedNumbers fromJson(String text) {
		SpeedNumbers s = new SpeedNumbers();
		try {
			JsonObject root = JsonParser.parseString(text).getAsJsonObject();
			if (root.has("feel")) {
				for (Feel f : Feel.values()) if (f.id().equals(root.get("feel").getAsString())) s.feel = f;
			}
			if (root.has("shared")) {
				JsonObject o = root.getAsJsonObject("shared");
				for (Num n : shared()) if (o.has(n.key)) s.set(Feel.SMOOTH, n.key, o.get(n.key).getAsDouble());
			}
			for (Feel f : Feel.values()) {
				if (!root.has(f.id())) continue;
				JsonObject o = root.getAsJsonObject(f.id());
				for (Num n : perFeel()) if (o.has(n.key)) s.set(f, n.key, o.get(n.key).getAsDouble());
			}
		} catch (RuntimeException ignored) {
			// A broken file keeps the defaults.
		}
		return s;
	}

	public static SpeedNumbers load(Path file) {
		try {
			return Files.exists(file) ? fromJson(Files.readString(file)) : new SpeedNumbers();
		} catch (IOException e) {
			return new SpeedNumbers();
		}
	}

	public void save(Path file) {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, toJson());
		} catch (IOException ignored) {
			// Not saved this time; the next change tries again.
		}
	}
}
