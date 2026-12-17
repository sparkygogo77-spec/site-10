package com.sparky.lanternring.flight.slam;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 🛬 FLYSLAM: every number of the grab-fly mode, J's to change in game ({@code /flyslam set <name> <value>}, ops), kept on the
 * server in {@code config/lanternring_flyslam.json}. Speeds are blocks a tick (1 = 20 blocks a second), times are ticks.
 */
public final class SlamSettings {
	/** The whole mode on or off. */
	public boolean on = true;
	/** Fly into a mob this fast or faster to grab it. */
	public double grabSpeed = 0.45;
	/** ... and no higher than this above the ground (blocks). */
	public double grabHeight = 5;
	/** How far ahead of you a body can be and still be caught (blocks past your own box). */
	public double grabReach = 1.1;
	/** Nothing heavier than this (kg) can be grabbed; you bounce off it instead. */
	public double heaviest = 1500;
	/** Players can be grabbed and dragged too. */
	public boolean grabPlayers = true;
	/** How far in front of your eyes the body is held (blocks, plus half its length). */
	public double holdOut = 1.0;
	/** The hardness of blocks one block-a-tick of speed breaks in a tick (stone is 1.5, logs 2, obsidian 50). */
	public double breakPower = 10;
	/** How much speed each unit of hardness broken takes off you (share). */
	public double blockDrag = 0.018;
	/** How far into the ground a dragged body ploughs (blocks). */
	public double dragDepth = 0.7;
	/** Diving steeper than this (degrees down) into the ground buries the body instead of dragging it. */
	public double burrowAngle = 50;
	/** ... and this fast or faster. */
	public double burrowSpeed = 0.55;
	/** How deep a body is buried per block-a-tick of speed (blocks), and the most. */
	public double burrowDepth = 2.6;
	public double burrowMost = 6;
	/** Most blocks thrown up as falling chunks a tick (the rest crumble). */
	public int chunksPerTick = 7;
	/** How hard thrown chunks fly (share of your speed). */
	public double chunkThrow = 0.55;
	/** Each block hurts the body this much a block-a-tick of speed, times its hardness (plus 0.3). */
	public double blockHurt = 0.9;
	/** The slam tiers: into a wall or what will not break, below crush is a pin, then crush, splatter and break apart. */
	public double crushSpeed = 0.75;
	public double splatterSpeed = 1.25;
	public double breakSpeed = 1.85;
	/** What each tier does to the body (hearts x2). */
	public double pinHurt = 6;
	public double crushHurt = 16;
	public double splatterHurt = 40;
	public double breakHurt = 400;
	/** Slow below this for stopTicks and you let go. */
	public double stopSpeed = 0.12;
	public int stopTicks = 8;
	/** A body left in the ground lies paralysed this long (ticks) for a zombie's strength; more for weak, less for strong. */
	public int paralyse = 100;
	/** How much harder each slam tier pins it (share more per tier). */
	public double paralyseTier = 0.45;
	/** Per kind of mob: how long it stays paralysed against the rest (1 = by its health only). */
	public Map<String, Double> paralyseByMob = defaults();
	/** Screen shake for you per unit of impact, and for those watching close by. */
	public double shake = 1.0;

	private static Map<String, Double> defaults() {
		Map<String, Double> m = new LinkedHashMap<>();
		m.put("minecraft:zombie", 1.0);
		m.put("minecraft:villager", 1.4);
		m.put("minecraft:skeleton", 0.8);
		m.put("minecraft:iron_golem", 0.3);
		m.put("minecraft:ravager", 0.35);
		m.put("minecraft:warden", 0.1);
		m.put("minecraft:player", 0.6);
		return m;
	}

	public static SlamSettings S = new SlamSettings();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring_flyslam.json");
	}

	static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				SlamSettings s = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), SlamSettings.class);
				if (s != null) {
					if (s.paralyseByMob == null) s.paralyseByMob = defaults();
					S = s;
				}
			}
		} catch (IOException | RuntimeException e) {
			S = new SlamSettings();
		}
	}

	static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(S), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
			// Kept for this run at least.
		}
	}

	/** The names of every number and switch. */
	static List<String> names() {
		List<String> out = new ArrayList<>();
		for (Field f : SlamSettings.class.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) continue;
			Class<?> t = f.getType();
			if (t == double.class || t == int.class || t == boolean.class) out.add(f.getName());
		}
		return out;
	}

	static String get(String name) {
		try {
			return String.valueOf(SlamSettings.class.getDeclaredField(name).get(S));
		} catch (ReflectiveOperationException e) {
			return null;
		}
	}

	/** Sets one value by name; false when there is no such name or it does not read. */
	static boolean set(String name, String value) {
		try {
			Field f = SlamSettings.class.getDeclaredField(name);
			if (Modifier.isStatic(f.getModifiers())) return false;
			if (f.getType() == double.class) f.setDouble(S, Double.parseDouble(value));
			else if (f.getType() == int.class) f.setInt(S, (int) Math.round(Double.parseDouble(value)));
			else if (f.getType() == boolean.class) f.setBoolean(S, value.equalsIgnoreCase("true") || value.equals("1") || value.equalsIgnoreCase("on"));
			else return false;
			save();
			return true;
		} catch (ReflectiveOperationException | NumberFormatException e) {
			return false;
		}
	}
}
