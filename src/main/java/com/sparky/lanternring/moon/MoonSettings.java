package com.sparky.lanternring.moon;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Every number of the moon flight he can change in the game (/moon settings, or /moon set), saved to
 * config/lanternring-moon.json. {@link Value#world} ones belong to the world and come from the server; the rest are each
 * player's own view.
 */
public final class MoonSettings {
	/** One setting: a slider on the screen and a name for the command. */
	public static final class Value {
		public final String key, label, unit;
		public final double min, max, step, start;
		/** True: the server decides it for everybody. */
		public final boolean world;
		private volatile double now;

		private Value(String key, String label, String unit, double start, double min, double max, double step, boolean world) {
			this.key = key;
			this.label = label;
			this.unit = unit;
			this.start = start;
			this.now = start;
			this.min = min;
			this.max = max;
			this.step = step;
			this.world = world;
			ALL.put(key, this);
		}

		public double get() {
			return now;
		}

		public boolean on() {
			return now > 0;
		}

		public void set(double v) {
			if (Double.isNaN(v)) return;
			now = Math.max(min, Math.min(max, Math.round(v / step) * step));
		}

		/** "90 s", "35%", "7 chunks". */
		public String text() {
			if (unit.equals("%")) return Math.round(now * 100) + "%";
			if (unit.equals("on")) return now > 0 ? "On" : "Off";
			return (step < 1 ? String.valueOf(Math.round(now * 100) / 100.0) : String.valueOf(Math.round(now))) + (unit.isEmpty() ? "" : " " + unit);
		}
	}

	public static final Map<String, Value> ALL = new LinkedHashMap<>();

	// 🌙 MOONFLIGHT2 (J 15 Dec: "make it shorter"): 40 s, was 90.
	public static final Value TRIP = new Value("trip", "Trip length", "s", 40, 15, 300, 5, true);
	/** Sprint (forward + sprint key) speeds the trip up this much; sneak slows it to half. Not in the last drop. */
	public static final Value BOOST = new Value("boost", "Sprint flies faster", "x", 2.5, 1, 6, 0.5, true);
	/** 1: he comes down faster and faster and hits; 0: the old soft landing. */
	public static final Value HARD = new Value("hard", "Come down hard", "on", 1, 0, 1, 1, true);
	/** Mobs within this many blocks of the landing are thrown back and hurt. */
	public static final Value SHOCK = new Value("shock", "Landing shock", "blocks", 16, 0, 500, 1, true);
	/** Ground blown out round the landing (0 = none), for when he is that strong. */
	public static final Value CRATER = new Value("crater", "Landing crater", "blocks", 0, 0, 500, 1, true);
	public static final Value GRAVITY = new Value("gravity", "Moon gravity", "%", 0.35, 0.1, 1, 0.05, true);
	public static final Value GROUND = new Value("ground", "Landing ground", "chunks", 7, 3, 16, 1, true);
	public static final Value GROUND_X = new Value("ground_x", "Landing ground X", "", 0, -1000000, 1000000, 1, true);
	public static final Value GROUND_Z = new Value("ground_z", "Landing ground Z", "", 0, -1000000, 1000000, 1, true);
	public static final Value START = new Value("start", "Starts above the top", "blocks", 10, 2, 200, 1, true);

	public static final Value LIFE = new Value("life", "Moon creatures", "on", 1, 0, 1, 1, true);
	public static final Value FIERCE = new Value("fierce", "Creatures hit this hard", "%", 1, 0, 3, 0.1, true);
	public static final Value BORER = new Value("borer", "Tube borer length", "rings", 13, 5, 24, 1, true);

	public static final Value SHRINK = new Value("shrink", "Earth falls away fast", "%", 1, 0, 1, 0.05, false);
	public static final Value ZOOM = new Value("zoom", "Space stretches", "%", 1, 0, 2, 0.05, false);
	public static final Value LAYERS = new Value("layers", "Star depth", "%", 1, 0, 2, 0.05, false);
	public static final Value DUST = new Value("dust", "Speed dust", "%", 0.5, 0, 2, 0.05, false);
	public static final Value HUSH = new Value("hush", "Silence", "%", 1, 0, 1, 0.05, false);
	public static final Value GUIDE = new Value("guide", "View drifts to the moon", "%", 1, 0, 2, 0.05, false);
	public static final Value SHAKE = new Value("shake", "Shake", "on", 1, 0, 1, 1, false);
	/** How wide the earth is in the moon's sky, in degrees (the real one is 2; J wants it huge). */
	public static final Value EARTH = new Value("earth", "Earth across the sky", "deg", 34, 2, 90, 1, false);
	/** The sun's size against the old one: smaller is farther. */
	public static final Value SUN = new Value("sun", "Sun size", "%", 0.3, 0.1, 1.5, 0.05, false);
	/** The four parts of the trip along the top of the screen, with the keys. */
	public static final Value PHASES = new Value("phases", "Show the trip's parts", "on", 1, 0, 1, 1, false);
	/** Shader packs draw their own sky over space: off for the trip, and on a moon the pack does not know. */
	public static final Value SHADERS = new Value("shaders", "Shaders off in space", "on", 1, 0, 1, 1, false);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private MoonSettings() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-moon.json");
	}

	public static void load() {
		if (!Files.exists(file())) return;
		try (Reader r = Files.newBufferedReader(file())) {
			JsonObject o = GSON.fromJson(r, JsonObject.class);
			if (o == null) return;
			// Saved before the 40 s trip: the old 90 s default is not his choice, so it gives way to the new one.
			if (!o.has("v") && o.has("trip") && o.get("trip").getAsDouble() == 90) o.remove("trip");
			for (Value v : ALL.values()) if (o.has(v.key)) v.set(o.get(v.key).getAsDouble());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Moon settings not read, using the usual ones: {}", e.toString());
		}
	}

	public static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("v", 2);
		for (Value v : ALL.values()) o.addProperty(v.key, Math.round(v.now * 1000) / 1000.0);
		try (Writer w = Files.newBufferedWriter(file())) {
			GSON.toJson(o, w);
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Moon settings not saved: {}", e.toString());
		}
	}

	public static int tripTicks() {
		return (int) Math.round(TRIP.get() * 20);
	}
}
