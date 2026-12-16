package com.sparky.lanternring.boss;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ⚔ BOSSCOOP: every number of the boss kit is a setting (J 16 Dec: "everything adjustable"), kept in
 * config/lanternring-bosses.json and changed in game with /lanternring boss set &lt;key&gt; &lt;value&gt;. The solo mode is a
 * setting too: it softens the two-player locks (one seal held longer, one full ring, a downed player gets up alone).
 */
public final class BossSettings {
	private static final Map<String, Double> DEFAULTS = new LinkedHashMap<>();
	private static final Map<String, String> WHY = new LinkedHashMap<>();
	private static final Map<String, Double> VALUES = new LinkedHashMap<>();
	private static boolean loaded;

	static {
		def("solo", 0, "1: solo mode. Locks that need two players need one (held longer), and a downed player gets up alone");
		def("healthPerPlayer", 0.75, "each extra player in the arena adds this much of the boss's life (0.75 = +75%)");
		def("damagePerPlayer", 0.25, "each extra player adds this much to the boss's blows");
		def("arenaGrowTicks", 3, "ticks per block as the arena's pillars rise and sink");
		def("arenaPillarHeight", 7, "how tall the arena's pillars stand");
		def("arenaPillarGap", 5, "blocks between the arena's pillars");
		def("leaveAfterSeconds", 12, "with no one standing in it this long, the fight ends: the arena opens and the boss heals");
		def("engageRadius", 1.0, "a player this share of the arena's radius away starts the fight");
		def("threatDecay", 0.02, "share of threat lost each second");
		def("threatNear", 1, "threat each second for standing within 8 blocks of the boss");
		def("threatSwitch", 1.1, "a player must have this many times the holder's threat to take aggro");
		def("weakMultiplier", 2.5, "a blow to the open weak point (struck by anyone but the aggro holder) does this many times");
		def("holderMultiplier", 0.5, "the aggro holder's own blows do this much while anyone else fights");
		def("soloWeakMultiplier", 1.5, "solo: blows do this many times while the boss winds up (its weak point opens in its tells)");
		def("tellMinTicks", 10, "shortest wind-up (0.5 s)");
		def("tellMaxTicks", 30, "longest wind-up (1.5 s)");
		def("tellLight", 15, "light level of a tell's glow");
		def("moveGapTicks", 70, "ticks between the boss's special moves");
		def("sealHoldTicks", 20, "ticks both seals must be held at once to break the ward");
		def("soloSealHoldTicks", 80, "solo: ticks one seal must be held");
		def("ringsNeeded", 2, "players at full ring a ring ward needs (solo: 1)");
		def("ringFull", 0.95, "share of a ring's charge that counts as full");
		def("ringChannelTicks", 60, "ticks the full rings must stand near the boss to break a ring ward");
		def("ringChannelRadius", 40, "how near (blocks) to the boss the full rings must stand");
		def("ringCost", 0.5, "share of each ring's charge spent breaking a ring ward");
		def("grabSeconds", 8, "a grabbed player is dropped (hurt) after this long if no one breaks him free");
		def("grabDamage", 3, "damage a second while held");
		def("breakFreeDamage", 30, "damage a teammate must deal to the boss to break a grabbed player free");
		def("breakFreeUses", 3, "or this many uses (right clicks) on the grabbed player");
		def("soloStruggleSeconds", 3, "solo: the grabbed player struggles free by himself after this long");
		def("staggerSeconds", 2, "a break-free staggers the boss this long, its blows doubled");
		def("downedSeconds", 30, "a downed player bleeds out over this long");
		def("downedHitSeconds", 3, "each hit on a downed player takes this many seconds off");
		def("reviveSeconds", 3, "a teammate holds use this long to lift a downed player");
		def("reviveHealth", 6, "health a lifted player gets up with");
		def("soloSelfReviveSeconds", 10, "solo: a downed player gets up alone after this long");
		def("downedSpeed", 0.25, "share of walking speed while crawling");
		def("rewardXp", 30, "levels' worth of experience each fighter gets (scaled by the boss)");
		def("cthulhu.health", 3000, "Cthulhu's life");
		def("cthulhu.radius", 64, "Cthulhu's arena radius");
		def("cthulhu.swat", 22, "Cthulhu's swat damage");
		def("cthulhu.stomp", 26, "Cthulhu's stomp damage");
		def("cthulhu.wave", 12, "Cthulhu's wave damage");
		def("cthulhu.star", 18, "a falling star's damage");
		def("cthulhu.minions", 3, "drowned it calls each time (plus one per player)");
		def("warden.health", 900, "the Rage Warden's life");
		def("warden.radius", 22, "the Rage Warden's arena radius");
		def("warden.boom", 16, "its sonic boom's damage");
		def("warden.quake", 10, "its roar quake's damage");
		def("warden.crush", 4, "its crushing grip, a second");
		def("dragon.health", 700, "the Dragon Construct's life");
		def("dragon.radius", 30, "the Dragon Construct's arena radius");
		def("dragon.breath", 9, "its breath's damage");
		def("dragon.dive", 14, "its dive's damage");
		def("dragon.gust", 6, "its wing gust's damage");
	}

	private BossSettings() {
	}

	private static void def(String key, double value, String why) {
		DEFAULTS.put(key, value);
		WHY.put(key, why);
	}

	public static synchronized double get(String key) {
		if (!loaded) load();
		Double v = VALUES.get(key);
		if (v != null) return v;
		Double d = DEFAULTS.get(key);
		if (d == null) throw new IllegalArgumentException("no boss setting " + key);
		return d;
	}

	public static int ticks(String secondsKey) {
		return (int) Math.round(get(secondsKey) * 20);
	}

	public static boolean solo() {
		return get("solo") >= 0.5;
	}

	public static Map<String, Double> defaults() {
		return Collections.unmodifiableMap(DEFAULTS);
	}

	/** Sets one value (and saves it). Returns false for an unknown key. */
	public static synchronized boolean set(String key, double value) {
		if (!DEFAULTS.containsKey(key)) return false;
		if (!loaded) load();
		VALUES.put(key, value);
		save();
		return true;
	}

	/** Back to the defaults (used by tests that change a value, and by /lanternring boss reset). */
	public static synchronized void reset() {
		VALUES.clear();
		loaded = true;
		save();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-bosses.json");
	}

	private static void load() {
		loaded = true;
		try {
			Path f = file();
			if (Files.exists(f)) {
				JsonObject o = new Gson().fromJson(Files.readString(f), JsonObject.class);
				if (o != null) for (String k : DEFAULTS.keySet()) if (o.has(k) && o.get(k).isJsonPrimitive()) VALUES.put(k, o.get(k).getAsDouble());
			}
			save();
		} catch (Exception e) {
			LanternRing.LOGGER.warn("lanternring-bosses.json: {}", e.toString());
		}
	}

	private static void save() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("_readme", "BOSSCOOP: every number of the co-op bosses. Change here or in game: /lanternring boss set <key> <value>. Keys ending _why explain.");
			for (var e : DEFAULTS.entrySet()) {
				o.addProperty(e.getKey(), VALUES.getOrDefault(e.getKey(), e.getValue()));
				o.addProperty(e.getKey() + "_why", WHY.get(e.getKey()));
			}
			Path f = file();
			Files.createDirectories(f.getParent());
			Files.writeString(f, new GsonBuilder().setPrettyPrinting().create().toJson(o));
		} catch (Exception e) {
			LanternRing.LOGGER.warn("lanternring-bosses.json: {}", e.toString());
		}
	}
}
