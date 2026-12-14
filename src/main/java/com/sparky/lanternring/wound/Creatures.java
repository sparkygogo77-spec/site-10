package com.sparky.lanternring.wound;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

/**
 * 🩹 WOUNDSALL: what each creature is made of and how it takes a round, from {@code lanternring/creatures.json}. A creature that
 * is not in it is told by the words in its name ("*rex", "*wolf"), so one that joins the game later already knows how to bleed.
 */
public final class Creatures {
	/** How it is built: what its limbs are for. */
	public enum Plan {
		PERSON, QUAD, FLYER, BIRD, SPIDER, FISH, BLOB, GIANT, GHOST, THING;

		/** Four legs on the ground: one hurt leg gives a three-legged gait. */
		public boolean four() {
			return this == QUAD;
		}

		public boolean flies() {
			return this == FLYER;
		}
	}

	/** What a round goes into. */
	public enum Stuff {
		FLESH, DRY, BONE, STONE, METAL, WOOD, LIGHT, SLIME, CHITIN
	}

	/**
	 * {@code hide}: how strong a round must be to go in (a 1911 up close is 1, an assault rifle 2.4, a sniper rifle 17).
	 * {@code flinch}: how far a round throws it (1 a person, 0 not at all). {@code moods}: {@link HitProfile} TURN and the rest.
	 * {@code brain}: one round there kills. {@code limbs}: parts of its model that are not what their name says.
	 */
	public record Creature(Plan plan, float hide, float flinch, int moods, Stuff stuff, int blood, boolean brain, Map<String, String> limbs) {
		public boolean bleeds() {
			return blood != 0;
		}
	}

	private static final int RED = 0x9C1410;
	private static final Creature UNKNOWN = new Creature(Plan.THING, 0, 0.6f, HitProfile.TURN, Stuff.FLESH, 0, true, Map.of());
	private static Map<String, Creature> named;
	private static final Map<String, Creature> LIKE = new LinkedHashMap<>();
	private static final Map<String, Creature> FOUND = new HashMap<>();

	private Creatures() {
	}

	private static void load() {
		Map<String, Creature> m = new HashMap<>();
		try (InputStream in = Creatures.class.getResourceAsStream("/lanternring/creatures.json")) {
			JsonObject root = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
			for (Map.Entry<String, JsonElement> e : root.entrySet()) {
				if (e.getKey().startsWith("_")) continue;
				Creature c = read(e.getValue().getAsJsonObject());
				for (String id : e.getKey().split(" ")) {
					if (id.startsWith("*")) LIKE.put(id.substring(1), c);
					else m.put(id.contains(":") ? id : "minecraft:" + id, c);
				}
			}
		} catch (Exception e) {
			LanternRing.LOGGER.warn("creatures not read: {}", e.toString());
		}
		named = m;
	}

	private static Creature read(JsonObject o) {
		int moods = 0;
		if (o.has("moods")) for (String s : o.get("moods").getAsString().split(" ")) {
			int i = java.util.Arrays.asList(HitProfile.MOOD_KEYS).indexOf(s);
			if (i < 0) throw new IllegalArgumentException("no mood " + s);
			moods |= HitProfile.MOODS[i];
		}
		String blood = o.has("blood") ? o.get("blood").getAsString() : "none";
		Map<String, String> limbs = new HashMap<>();
		if (o.has("limbs")) o.getAsJsonObject("limbs").entrySet().forEach(e -> {
			for (String n : e.getKey().split(" ")) limbs.put(n, e.getValue().getAsString());
		});
		return new Creature(Plan.valueOf(o.get("plan").getAsString().toUpperCase(Locale.ROOT)), o.has("hide") ? o.get("hide").getAsFloat() : 0,
				o.has("flinch") ? o.get("flinch").getAsFloat() : 1, moods, o.has("stuff") ? Stuff.valueOf(o.get("stuff").getAsString().toUpperCase(Locale.ROOT)) : Stuff.FLESH,
				blood.equals("none") ? 0 : blood.equals("red") ? RED : Integer.parseInt(blood, 16), !o.has("brain") || o.get("brain").getAsBoolean(), limbs);
	}

	public static synchronized Creature of(String id) {
		if (named == null) load();
		Creature c = named.get(id);
		if (c != null) return c;
		return FOUND.computeIfAbsent(id, k -> {
			for (Map.Entry<String, Creature> e : LIKE.entrySet()) if (k.contains(e.getKey())) return e.getValue();
			return UNKNOWN;
		});
	}

	public static Creature of(Entity e) {
		return of(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
	}

	/** Whether it is written down at all (by id or by a word in its name). */
	public static boolean known(String id) {
		return of(id) != UNKNOWN;
	}
}
