package com.sparky.lanternring.powers.wild;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/**
 * ⚡ WILDPOWERS: every number of the rail spike rifle, the chain harpoon, the meteor drop and the gravity well, so J can try them
 * all and decide (his rule: every value a setting, in game too). In game: {@code /wild settings} lists them, {@code /wild set
 * <name> <value>} changes one at once (saved to {@code config/lanternring/wild_powers.json}), {@code /wild reset} puts them back.
 * The server holds them; every client sees what the server does.
 */
public final class WildSettings {
	// Rail spike rifle
	/** Ticks of charge before it will fire (20 = one second). */
	public static double railCharge = 20;
	/** Damage of a full-charge spike. */
	public static double railDamage = 22;
	/** How far the spike flies, in blocks. */
	public static double railRange = 120;
	/** Blocks no harder than this the spike punches through (leaves 0.2, glass 0.3, dirt 0.5, wool 0.8; logs and planks are 2, so a tree or a wall holds it). */
	public static double railPierceHardness = 1.0;
	/** How many weak blocks it punches through before it stops. */
	public static double railPierceBlocks = 4;
	/** How far behind a mob a wall may be for the spike to carry it there and pin it. */
	public static double railPinReach = 14;
	/** Seconds a living mob hangs pinned before it tears free (times its weight: a heavy one tears free sooner). */
	public static double railPinSeconds = 12;
	/** Seconds a pinned player hangs. */
	public static double railPinPlayerSeconds = 1.6;
	/** Seconds a spike stays in the wall (the hole glows red-hot and cools over the first 10). */
	public static double railSpikeSeconds = 120;
	/** Camera kick of the shot (0 none, 1 full). */
	public static double railKick = 1;
	// Chain harpoon
	/** How far the harpoon flies before the chain runs out, in blocks. */
	public static double harpoonRange = 40;
	/** Launch speed, blocks a tick. */
	public static double harpoonSpeed = 3.2;
	/** Reel speed, blocks a tick (a mob to you, or you to a wall). */
	public static double harpoonReel = 0.9;
	/** Damage of the hook going in. */
	public static double harpoonDamage = 6;
	/** Damage of a flailed mob into another (times how fast it was going). */
	public static double harpoonFlailDamage = 7;
	/** How far a mob must be (at most) to swing round you as a flail. */
	public static double harpoonFlailReach = 7;
	// Meteor drop
	/** Least height over the ground to dive from. */
	public static double meteorMinHeight = 6;
	/** Top dive speed, blocks a tick. */
	public static double meteorSpeed = 3.4;
	/** Crater radius per block fallen. */
	public static double meteorCraterPerBlock = 0.11;
	/** Largest crater radius. */
	public static double meteorCraterMax = 9;
	/** Hardest block the crater takes (stone 1.5, obsidian 50). */
	public static double meteorHardness = 3;
	/** Most flying block chunks per landing (the rest stay as rubble rim). */
	public static double meteorChunks = 180;
	/** Shockwave reach, times the crater radius. */
	public static double meteorShockReach = 2.6;
	/** Shockwave damage at the middle. */
	public static double meteorDamage = 18;
	// Gravity well grenade
	/** Seconds of pull before the fling. */
	public static double wellSeconds = 4;
	/** Pull reach, blocks. */
	public static double wellReach = 9;
	/** Radius of the spinning ball things are held in. */
	public static double wellBall = 2.2;
	/** Hardest block the well tears loose. */
	public static double wellHardness = 1.0;
	/** Most blocks it tears loose. */
	public static double wellBlocks = 48;
	/** How hard the fling throws, blocks a tick. */
	public static double wellFling = 2.4;
	/** Damage of the fling to each mob. */
	public static double wellDamage = 8;
	// Test worlds
	/** 1: lay every new thing at spawn in a world whose name has "test" in it or that is flat; 0: never. */
	public static double layInTestWorlds = 1;

	private static final JsonObject DEFAULTS = snapshot();

	private WildSettings() {
	}

	public static List<Field> fields() {
		List<Field> out = new ArrayList<>();
		for (Field f : WildSettings.class.getDeclaredFields()) {
			int m = f.getModifiers();
			if (Modifier.isStatic(m) && Modifier.isPublic(m) && !Modifier.isFinal(m) && f.getType() == double.class) out.add(f);
		}
		return out;
	}

	private static JsonObject snapshot() {
		JsonObject o = new JsonObject();
		for (Field f : fields()) {
			try {
				o.addProperty(f.getName(), f.getDouble(null));
			} catch (IllegalAccessException e) {
				throw new IllegalStateException(e);
			}
		}
		return o;
	}

	public static Double get(String name) {
		for (Field f : fields()) if (f.getName().equalsIgnoreCase(name)) try {
			return f.getDouble(null);
		} catch (IllegalAccessException e) {
			return null;
		}
		return null;
	}

	/** Sets one by name (any case); false when there is no such setting. Saved at once. */
	public static boolean set(String name, double v) {
		for (Field f : fields()) if (f.getName().equalsIgnoreCase(name)) {
			try {
				f.setDouble(null, v);
			} catch (IllegalAccessException e) {
				return false;
			}
			save();
			return true;
		}
		return false;
	}

	public static void reset() {
		apply(DEFAULTS);
		save();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring").resolve("wild_powers.json");
	}

	public static void load() {
		try {
			Path p = file();
			if (!Files.exists(p)) return;
			JsonElement e = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
			if (e.isJsonObject()) apply(e.getAsJsonObject());
		} catch (Exception ignored) {
			// A broken file keeps the numbers as they are.
		}
	}

	private static void apply(JsonObject o) {
		for (Field f : fields()) {
			if (!o.has(f.getName())) continue;
			try {
				f.setDouble(null, o.get(f.getName()).getAsDouble());
			} catch (Exception ignored) {
				// Not a number: keep it.
			}
		}
	}

	public static void save() {
		try {
			Path p = file();
			Files.createDirectories(p.getParent());
			JsonObject o = snapshot();
			o.addProperty("_readme", "⚡ WILDPOWERS settings: /wild set <name> <value> in game, /wild reset for the defaults.");
			Files.writeString(p, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
			// Not saved: the numbers still hold for this run.
		}
	}

	/** Puts every number back to its default without writing the file (tests). */
	public static void defaults() {
		apply(DEFAULTS);
	}
}
