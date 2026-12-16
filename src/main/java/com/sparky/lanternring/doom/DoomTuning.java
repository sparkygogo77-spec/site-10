package com.sparky.lanternring.doom;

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
 * 🎭 DOOMGAME (J, 16 Dec: "every value a setting"): every Doom number, held by the server and sent to every player
 * (DoomNet), changed in game by the world's owner or an operator (the Doom page, or /doom set). Saved to
 * config/lanternring-doom.json, only the changed ones, so an untouched number follows a new default.
 */
public final class DoomTuning {
	public static final class Num {
		public final String key, label;
		public final double def, min, max, step;
		private volatile double value;

		Num(String key, String label, double def, double min, double max, double step) {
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

	// The suit
	public static final Num SPREAD = num("suit_spread", "Suit spread time (s)", 1.2, 0.2, 5, 0.1);
	public static final Num ARMOR = num("suit_armor", "Suit armour", 14, 0, 30, 1);
	public static final Num TOUGHNESS = num("suit_toughness", "Suit toughness", 8, 0, 20, 1);
	// J, 16 Dec (note 316): his legs and gauntlets from the steel reference, and a whole steel skin, to rate
	public static final Num STYLE = num("suit_style", "Suit look (0 now; 1-6 = A-F)", 0, 0, 6, 1);
	// J, 16 Dec: "he flys with thrusters but can stay up right and use his magic"
	public static final Num FLIGHT = num("suit_flight", "Suit flies (1 on, 0 off)", 1, 0, 1, 1);
	public static final Num THRUST = num("thrust_size", "Foot thruster size", 1, 0, 3, 0.1);
	// J, 16 Dec ~20:10: the beam pushes what is on its end as it forms, cuts the rest in two, hurls fliers tumbling
	public static final Num FORM = num("beam_form_ticks", "Ticks the beam is forming (it pushes; after, it cuts)", 14, 0, 60, 1);
	public static final Num PUSH_SPEED = num("beam_push_speed", "Beam push speed (blocks a tick)", 4.5, 0, 12, 0.5);
	public static final Num PUSH_GLIDE = num("beam_push_glide", "Beam push: speed kept each tick", 0.985, 0.8, 0.999, 0.001);
	public static final Num PUSH_TICKS = num("beam_push_ticks", "Beam push: longest throw (ticks)", 200, 10, 600, 10);
	public static final Num PUSH_DAMAGE = num("beam_push_damage", "Beam push: damage on the hit", 4, 0, 40, 1);
	public static final Num IMPACT = num("beam_push_impact", "Thrown into a wall: damage", 10, 0, 60, 1);
	public static final Num SLICE = num("beam_slices", "Beam cuts creatures in two (1 on, 0 off)", 1, 0, 1, 1);
	public static final Num SLICE_THROW = num("slice_throw", "How hard the two halves fly apart", 1, 0, 4, 0.1);
	public static final Num TUMBLE = num("tumble_ticks", "Hurled flier: ticks of tumbling (at rest)", 80, 0, 300, 5);
	public static final Num TUMBLE_SPIN = num("tumble_spin", "Hurled flier: degrees a tick of the flip", 22, 0, 60, 1);
	public static final Num RECOVER = num("tumble_recover", "Faster fliers get control back sooner by", 1.5, 0, 6, 0.1);
	public static final Num AIM_ZONE = num("aim_zone", "Right-click beam: degrees around the aim", 10, 0, 45, 1);
	// The beams
	public static final Num RANGE = num("beam_range", "Beam reach (blocks)", 72, 16, 200, 4);
	public static final Num BEAM_DAMAGE = num("beam_damage", "Beam damage (each quarter second)", 7, 0, 60, 1);
	public static final Num CUT_WIDTH = num("cut_width", "Ravine width (blocks)", 3, 1, 9, 1);
	public static final Num CUT_DEPTH = num("cut_depth", "Ravine depth (blocks, or to a cave)", 34, 2, 80, 1);
	public static final Num CUT_RATE = num("cut_rate", "Blocks cut a tick", 160, 10, 1200, 10);
	public static final Num TWIN_WIDER = num("twin_wider", "Twin ravine extra width", 1, 0, 6, 1);
	public static final Num TWIN_DEEPER = num("twin_deeper", "Twin ravine depth x", 1.2, 0.5, 3, 0.1);
	public static final Num TWIN_GAP = num("twin_gap", "Twin beams: gap where they land (blocks)", 0.9, 0.1, 4, 0.1);
	public static final Num LOOSE = num("loose_fall", "Loose blocks fall (0 off, 1 on)", 1, 0, 1, 1);
	public static final Num CRUMBLE = num("lip_crumble", "Lip crumble chance", 0.35, 0, 1, 0.05);
	public static final Num MOLTEN = num("molten_floor", "Molten floor share", 0.25, 0, 1, 0.05);
	public static final Num COOL = num("cool_time", "Molten floor cools after (s)", 30, 2, 600, 2);
	public static final Num LIGHT = num("beam_light", "Beam light level", 15, 0, 15, 1);
	// Sphere, nova, runes
	public static final Num SPHERE_CHARGE = num("sphere_charge", "Sphere charge (s)", 1.2, 0.1, 6, 0.1);
	public static final Num SPHERE_SPEED = num("sphere_speed", "Sphere speed (blocks a tick)", 1.6, 0.3, 6, 0.1);
	public static final Num SPHERE_RADIUS = num("sphere_radius", "Sphere crater radius", 4.5, 1, 12, 0.5);
	public static final Num SPHERE_DAMAGE = num("sphere_damage", "Sphere damage", 22, 0, 200, 1);
	public static final Num NOVA_CHARGE = num("nova_charge", "Nova charge (s)", 1.8, 0.2, 8, 0.1);
	public static final Num NOVA_RADIUS = num("nova_radius", "Nova radius", 9, 2, 24, 0.5);
	public static final Num NOVA_DAMAGE = num("nova_damage", "Nova damage", 26, 0, 200, 1);
	public static final Num NOVA_PUSH = num("nova_push", "Nova push", 2.4, 0, 8, 0.1);
	public static final Num BOLT_EVERY = num("bolt_every", "Rune lightning every (s)", 0.5, 0.05, 5, 0.05);
	public static final Num BOLT_REACH = num("bolt_reach", "Rune lightning reach", 12, 2, 40, 1);
	public static final Num BOLT_DAMAGE = num("bolt_damage", "Rune lightning damage", 5, 0, 60, 1);
	// The boss
	public static final Num BOSS_HEALTH = num("boss_health", "Boss health (one player)", 700, 50, 5000, 50);
	public static final Num BOSS_PER_PLAYER = num("boss_per_player", "Boss health added per extra player (x)", 0.7, 0, 3, 0.05);
	public static final Num BOSS_DAMAGE = num("boss_damage", "Boss damage x", 1, 0.1, 5, 0.1);
	public static final Num BOSS_TELL = num("boss_tell", "Boss wind-up tell (s)", 1.1, 0.5, 3, 0.1);
	public static final Num BOSS_CUTS = num("boss_cuts", "Boss beams cut the ground (0 off, 1 on)", 1, 0, 1, 1);
	public static final Num BOSS_ARENA = num("boss_arena", "Boss arena radius (bar shown inside)", 64, 16, 200, 4);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private DoomTuning() {
	}

	private static Num num(String key, String label, double def, double min, double max, double step) {
		Num n = new Num(key, label, def, min, max, step);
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
		return String.format(Locale.ROOT, "%.2f", v).replaceAll("\\.?0+$", "");
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-doom.json");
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
