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

	public static final Value TRIP = new Value("trip", "Trip length", "s", 90, 30, 300, 5, true);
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
			for (Value v : ALL.values()) if (o.has(v.key)) v.set(o.get(v.key).getAsDouble());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Moon settings not read, using the usual ones: {}", e.toString());
		}
	}

	public static void save() {
		JsonObject o = new JsonObject();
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
