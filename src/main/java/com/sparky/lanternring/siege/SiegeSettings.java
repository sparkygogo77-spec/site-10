package com.sparky.lanternring.siege;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sparky.lanternring.LanternRing;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 🏰 SIEGENIGHT: every number of a siege night, and its off switch. Kept in {@code config/lanternring/siege.json} on the
 * server (so every player of a world plays by the same ones) and changed in game with {@code /siege set <name> <value>},
 * which saves at once; {@code /siege settings} lists them. Field names are the file's.
 */
public final class SiegeSettings {
	/** The one in force. Tests swap it for their own and put it back. */
	public static volatile SiegeSettings NOW = new SiegeSettings();

	// ---- when ---------------------------------------------------------------------------------------------------------
	/** Off: no siege ever starts, by night or by command. */
	public boolean enabled = true;
	/** The chance each dusk that a city a player is in or near is besieged that night. */
	public double night_chance = 0.12;
	/** No siege before this day of the world (the first nights are the player's own). */
	public int first_day = 3;
	/** Seconds of red sky and the horn before the first wave comes out of the ground. */
	public double omen_s = 35;
	/** How far round the city a player may be for its siege to count them (blocks past the wall). */
	public int reach = 80;

	// ---- the horde ----------------------------------------------------------------------------------------------------
	public int waves = 4;
	/** Walkers in the first wave for one player; each wave after has wave_growth more of them, each extra player per_player more. */
	public int wave_base = 10;
	public int per_player = 6;
	public double wave_growth = 0.35;
	/** At most this many of the horde up at once; the rest come as the first fall. */
	public int alive_max = 48;
	/** Share of a wave that are Dread Runners (they break through walls), that carry ladders, that claw at the wall. */
	public double runner_share = 0.14;
	public double ladder_share = 0.3;
	public double breaker_share = 0.3;
	/** Rams from this wave on (one per gate the horde comes to, at most rams). */
	public int ram_from_wave = 2;
	public int rams = 1;
	/** Blocks out from the wall that the horde rises. */
	public int spawn_out = 30;
	/** Seconds between waves. */
	public double lull_s = 18;

	// ---- the horde's bodies ------------------------------------------------------------------------------------------
	public double walker_health = 26;
	public double walker_damage = 4;
	/** Blocks a second a walker makes; a share of them runs at run_speed. */
	public double walk_speed = 1.7;
	public double run_speed = 3.6;
	public double run_share = 0.25;
	public double runner_health = 44;
	public double runner_damage = 7;
	public double runner_speed = 6.5;
	/** Render and body size of a Dread Runner of the horde, against the Yellow Lantern's own (4 blocks). */
	public double runner_scale = 0.72;
	/** Seconds between one walker's blows on a wall, a door or a barricade. */
	public double claw_every_s = 1.1;
	/** How much of a wall block one blow takes: the cut's radius in blocks. */
	public double claw_bite = 0.24;
	/** Blows a door, glass or bars take before they go (blocks a cut cannot take). */
	public int door_blows = 9;
	public double ram_health = 160;
	public double ram_every_s = 2.6;
	public double ram_speed = 1.5;
	/** Seconds a rung of ladder takes to put up. */
	public double ladder_rung_s = 0.55;

	// ---- the brute ---------------------------------------------------------------------------------------------------
	public double brute_health = 320;
	public double brute_per_player = 160;
	public double brute_scale = 1.85;
	public double brute_speed = 2.4;
	public double brute_slam_damage = 14;
	public double brute_slam_radius = 4.5;
	/** How long it shows a move before it lands: arms up for the slam, head down for the charge. */
	public double brute_tell_s = 1.25;
	public double brute_charge_damage = 18;
	/** A blow from the front does this share of its damage (its plate): get round its back while your friend draws it. */
	public double brute_front_share = 0.3;

	// ---- the city -----------------------------------------------------------------------------------------------------
	/** Drop iron bars in every gate when the bell goes, and lift them after. */
	public boolean close_gates = true;
	/** Share of the town's fighters who are given a gun and go up on the walls with it. */
	public double gunner_share = 0.35;
	/** Their rounds' damage against a player's. */
	public double gun_damage_x = 0.8;
	public double gun_every_s = 1.6;
	/** A townsman who would die lies wounded this long; crouch beside him revive_s to get him up. */
	public double downed_s = 45;
	public double revive_s = 3;
	public double revive_range = 2.4;
	/** Crouch and use planks on a block: a barricade of this many blocks goes up in front of it. */
	public boolean barricades = true;
	public int barricade_blocks = 6;
	/** The city falls when this share of its people are down or dead, or the brute stands at its heart this long. */
	public double fall_share = 0.6;
	public double heart_hold_s = 8;

	// ---- after ------------------------------------------------------------------------------------------------------
	/** Each wave held gives every player who fought this many emeralds; the whole night held, this much experience. */
	public int reward_emeralds = 4;
	public int reward_xp = 60;
	/** A fallen city: fires set on its roofs, and the nights it takes its people to rebuild it. */
	public int burn_fires = 70;
	public int rebuild_days = 3;

	public static Path file() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lanternring").resolve("siege.json");
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Reads the file (writing it first with the defaults if there is none). Missing names keep their defaults. */
	public static SiegeSettings load() {
		Path f = file();
		SiegeSettings s = new SiegeSettings();
		try {
			if (Files.exists(f)) {
				try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
					SiegeSettings read = GSON.fromJson(r, SiegeSettings.class);
					if (read != null) s = read;
				}
			}
			s.save();
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't read {}: siege nights keep their defaults", f, e);
		}
		NOW = s;
		return s;
	}

	public void save() {
		Path f = file();
		try {
			Files.createDirectories(f.getParent());
			try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
				GSON.toJson(this, w);
			}
		} catch (IOException e) {
			LanternRing.LOGGER.warn("Couldn't save {}", f, e);
		}
	}

	/** Every setting by name, with its value now. */
	public Map<String, Object> all() {
		Map<String, Object> m = new LinkedHashMap<>();
		for (Field f : fields()) {
			try {
				m.put(f.getName(), f.get(this));
			} catch (IllegalAccessException ignored) {
				/* public fields only */
			}
		}
		return m;
	}

	public static List<String> names() {
		List<String> l = new ArrayList<>();
		for (Field f : fields()) l.add(f.getName());
		return l;
	}

	private static List<Field> fields() {
		List<Field> l = new ArrayList<>();
		for (Field f : SiegeSettings.class.getFields()) if (!Modifier.isStatic(f.getModifiers())) l.add(f);
		return l;
	}

	/** Sets one by name from text ("true", "0.4", "12"). Returns what went wrong, or null. */
	public String set(String name, String value) {
		try {
			Field f = SiegeSettings.class.getField(name);
			if (Modifier.isStatic(f.getModifiers())) return "no setting " + name;
			Class<?> t = f.getType();
			if (t == boolean.class) {
				if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false") && !value.equals("on") && !value.equals("off")) return name + " is on or off";
				f.setBoolean(this, value.equalsIgnoreCase("true") || value.equals("on"));
			} else if (t == int.class) f.setInt(this, (int) Math.round(Double.parseDouble(value)));
			else if (t == double.class) f.setDouble(this, Double.parseDouble(value));
			else return "can't set " + name;
			return null;
		} catch (NoSuchFieldException e) {
			return "no setting " + name;
		} catch (NumberFormatException e) {
			return name + " takes a number";
		} catch (IllegalAccessException e) {
			return "can't set " + name;
		}
	}

	public SiegeSettings copy() {
		return GSON.fromJson(GSON.toJson(this), SiegeSettings.class);
	}

	// ---- the sums every side agrees on ----------------------------------------------------------------------------------

	/** How many walkers wave n (1 on) brings for this many players. */
	public int waveSize(int wave, int players) {
		double n = (wave_base + per_player * Math.max(0, players - 1)) * (1 + wave_growth * (wave - 1));
		return Math.max(1, (int) Math.round(n));
	}

	/** The brute's health for this many players. */
	public double bruteHealth(int players) {
		return brute_health + brute_per_player * Math.max(0, players - 1);
	}

	public int ticks(double seconds) {
		return Math.max(1, (int) Math.round(seconds * 20));
	}
}
