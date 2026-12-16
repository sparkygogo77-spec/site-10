package com.sparky.lanternring.nest;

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
 * 🕷 SPIDERNEST: every number of the Brood Queen's nest, changeable in the game ({@code /lanternring nest set <name> <value>},
 * {@code /lanternring nest settings} lists them) and saved to config/lanternring-nest.json. The server holds them, so
 * everyone in one world plays the same nest (J 16 Dec: "everything adjustable"; "multiplayer compatibility is a must").
 */
public final class NestSettings {
	public static final class Value {
		public final String key, label, unit;
		public final double min, max, step, start;
		private volatile double now;

		private Value(String key, String label, String unit, double start, double min, double max, double step) {
			this.key = key;
			this.label = label;
			this.unit = unit;
			this.start = start;
			this.now = start;
			this.min = min;
			this.max = max;
			this.step = step;
			ALL.put(key, this);
		}

		public double get() {
			return now;
		}

		public float f() {
			return (float) now;
		}

		public int i() {
			return (int) Math.round(now);
		}

		/** In ticks, for a value kept in seconds. */
		public int ticks() {
			return Math.max(1, (int) Math.round(now * 20));
		}

		public boolean on() {
			return now > 0;
		}

		public void set(double v) {
			if (Double.isNaN(v)) return;
			now = Math.max(min, Math.min(max, Math.round(v / step) * step));
		}

		public String text() {
			if (unit.equals("%")) return Math.round(now * 100) + "%";
			if (unit.equals("on")) return now > 0 ? "On" : "Off";
			return (step < 1 ? String.valueOf(Math.round(now * 100) / 100.0) : String.valueOf(Math.round(now))) + (unit.isEmpty() ? "" : " " + unit);
		}
	}

	public static final Map<String, Value> ALL = new LinkedHashMap<>();

	// The Queen
	public static final Value HEALTH = new Value("queen_health", "Queen health", "hp", 420, 40, 1024, 10);
	public static final Value PER_FRIEND = new Value("queen_per_friend", "Extra health per extra player", "%", 0.6, 0, 3, 0.05);
	public static final Value BITE = new Value("queen_bite", "Bite damage", "hp", 11, 0, 60, 0.5);
	public static final Value SPEED = new Value("queen_speed", "Walk speed", "", 0.27, 0.05, 0.8, 0.01);
	public static final Value ARMOUR = new Value("queen_armour", "Armour", "", 10, 0, 30, 1);
	public static final Value SIZE = new Value("queen_size", "Size", "x", 1.6, 0.5, 4, 0.05);
	public static final Value PHASE2 = new Value("phase2_at", "Second phase below", "%", 0.66, 0.05, 1, 0.01);
	public static final Value PHASE3 = new Value("phase3_at", "Third phase below", "%", 0.33, 0.01, 1, 0.01);
	public static final Value TELL = new Value("tell", "Tell before each move", "s", 1.1, 0.2, 4, 0.05);
	public static final Value SPIT_EVERY = new Value("web_every", "Web spit every", "s", 7, 1, 60, 0.5);
	public static final Value ACID_EVERY = new Value("acid_every", "Acid spit every (phase 2+)", "s", 9, 1, 60, 0.5);
	public static final Value ACID_DAMAGE = new Value("acid_damage", "Acid hit", "hp", 6, 0, 40, 0.5);
	public static final Value ACID_POOL = new Value("acid_pool", "Acid pool lasts", "s", 6, 0, 30, 0.5);
	public static final Value ACID_RADIUS = new Value("acid_radius", "Acid pool radius", "blocks", 2.5, 0.5, 8, 0.1);
	public static final Value WAVE_EVERY = new Value("wave_every", "Spiderling wave every (phase 2+)", "s", 18, 3, 120, 1);
	public static final Value WAVE_SIZE = new Value("wave_size", "Spiderlings a wave", "", 3, 0, 20, 1);
	public static final Value WAVE_PER_FRIEND = new Value("wave_per_friend", "Extra spiderlings per extra player", "", 1, 0, 10, 1);
	public static final Value DROP_EVERY = new Value("drop_every", "Ceiling drop every (phase 3)", "s", 13, 3, 90, 0.5);
	public static final Value DROP_DAMAGE = new Value("drop_damage", "Ceiling drop hit", "hp", 16, 0, 60, 0.5);
	public static final Value DROP_RADIUS = new Value("drop_radius", "Ceiling drop reach", "blocks", 4.5, 1, 12, 0.5);
	public static final Value STUN = new Value("stun", "Stunned on her back after a drop", "s", 3.5, 0, 15, 0.25);
	public static final Value STUN_TAKES = new Value("stun_takes", "Damage taken while stunned", "x", 2, 1, 6, 0.1);
	// Webbed
	public static final Value WEBBED = new Value("webbed", "Webbed: struggling free alone takes", "s", 12, 1, 120, 0.5);
	public static final Value CUT = new Value("cut", "Webbed: a friend's cuts to free you", "", 2, 1, 20, 1);
	public static final Value WEB_SPEED = new Value("web_speed", "Web spit speed", "", 1.15, 0.3, 3, 0.05);
	// The egg sacs
	public static final Value SAC_WINDOW = new Value("sac_window", "Both chambers' sacs must burn within", "s", 6, 0.5, 60, 0.5);
	public static final Value SAC_HATCH = new Value("sac_hatch", "Spiderlings from an unburnt sac", "", 3, 0, 12, 1);
	public static final Value SAC_BURN = new Value("sac_burn", "A lit sac burns for", "s", 2.5, 0.5, 10, 0.25);
	// Cocoons
	public static final Value COCOON_CUTS = new Value("cocoon_cuts", "Cuts to free a cocooned villager", "", 3, 1, 20, 1);
	// Dread
	public static final Value DARK = new Value("dark", "Darkness pulses in the nest", "on", 1, 0, 1, 1);
	public static final Value SKITTER = new Value("skitter", "Skittering above you every", "s", 6, 1, 60, 0.5);
	public static final Value ROOF_DROP = new Value("roof_drop", "Chance a spider drops from the roof", "%", 0.25, 0, 1, 0.05);
	public static final Value WEBS_CLOSE = new Value("webs_close", "Webs close the way back, per second", "", 3, 0, 40, 1);
	// Rewards
	public static final Value SILK_DROP = new Value("silk_drop", "Silk the Queen drops", "", 12, 0, 64, 1);
	public static final Value VENOM_DROP = new Value("venom_drop", "Venom vials the Queen drops", "", 3, 0, 16, 1);
	public static final Value VENOM_HITS = new Value("venom_hits", "Hits a venom coat lasts", "", 24, 1, 200, 1);
	public static final Value VENOM_POISON = new Value("venom_poison", "Venom poison on each hit", "s", 4, 0, 30, 0.5);
	public static final Value VENOM_DAMAGE = new Value("venom_damage", "Venom extra damage on each hit", "hp", 3, 0, 20, 0.5);
	// Where nests are
	public static final Value WORLDGEN = new Value("worldgen", "Nests in new chunks", "on", 1, 0, 1, 1);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private NestSettings() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-nest.json");
	}

	public static void load() {
		if (!Files.exists(file())) return;
		try (Reader r = Files.newBufferedReader(file())) {
			JsonObject o = GSON.fromJson(r, JsonObject.class);
			if (o == null) return;
			for (Value v : ALL.values()) if (o.has(v.key)) v.set(o.get(v.key).getAsDouble());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Nest settings not read, using the usual ones: {}", e.toString());
		}
	}

	public static void save() {
		JsonObject o = new JsonObject();
		for (Value v : ALL.values()) o.addProperty(v.key, v.get());
		try {
			Files.createDirectories(file().getParent());
			try (Writer w = Files.newBufferedWriter(file())) {
				GSON.toJson(o, w);
			}
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Nest settings not saved: {}", e.toString());
		}
	}

	/** Every value back to where it started (tests). */
	public static void reset() {
		for (Value v : ALL.values()) v.set(v.start);
	}
}
