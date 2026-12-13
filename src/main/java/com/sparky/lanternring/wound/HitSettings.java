package com.sparky.lanternring.wound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.corps.CorpsVillager;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Rotwalker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

/**
 * 🩸 BULLETWOUND: J's hitbox numbers and rates of fire: one {@link HitProfile} per kind of body (key {@code #zombie}) and one
 * per single creature he set on its own (key {@code minecraft:cow}), the guns' rounds a minute and ways of firing. The server
 * keeps them in {@code config/lanternring_hitboxes.json} and sends them to every player as one JSON text, so everyone on it
 * plays by the same ones. Only what differs from the start numbers is written down.
 */
public final class HitSettings {
	public static final int SINGLE = 0, BURST = 1, AUTO = 2;
	public static final String[] MODES = {"single", "burst", "auto"};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create(), TIGHT = new Gson();

	/** A gun's own rate: rounds a minute and how it fires. */
	public static final class Rate {
		public double rpm;
		public int mode;

		public Rate(double rpm, int mode) {
			this.rpm = rpm;
			this.mode = mode;
		}
	}

	/** The server's (also the single player's). The client has its own copy ({@code HitClient.settings}). */
	public static final HitSettings SERVER = new HitSettings();

	private final Map<String, HitProfile> profiles = new TreeMap<>();
	private final Map<String, Rate> rates = new TreeMap<>();
	/** Glass breaks and holes are left in blocks. */
	public boolean blockHoles = true;
	/** 🩹 WOUNDSALL: J's one switch for all blood, whoever it is from. */
	public boolean blood = true;
	private static final Map<String, HitProfile.Kind> KIND = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Map<String, HitProfile> FRESH = new java.util.concurrent.ConcurrentHashMap<>();

	/* ---------------- who is what ---------------- */

	public static HitProfile.Kind kind(LivingEntity e) {
		return KIND.computeIfAbsent(key(e.getType()), k -> sort(e));
	}

	private static HitProfile.Kind sort(LivingEntity e) {
		if (e instanceof Rotwalker || e instanceof Zombie) return HitProfile.Kind.ZOMBIE;
		if (e instanceof Player) return HitProfile.Kind.PLAYER;
		if (e instanceof AbstractVillager || e instanceof CorpsVillager) return HitProfile.Kind.VILLAGER;
		if (BodyMap.shape(e) == BodyMap.Shape.PERSON) return HitProfile.Kind.PEOPLE;
		if (e instanceof Animal || BodyMap.shape(e) == BodyMap.Shape.FOUR_LEGS) return HitProfile.Kind.ANIMAL;
		return HitProfile.Kind.OTHER;
	}

	public static String key(HitProfile.Kind kind) {
		return "#" + kind.key();
	}

	public static String key(EntityType<?> type) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
	}

	public static HitProfile.Kind kindOfKey(String key) {
		for (HitProfile.Kind k : HitProfile.Kind.values()) if (key(k).equals(key)) return k;
		return null;
	}

	/** The numbers for this body: its own when J set them, else its kind's. */
	public HitProfile of(LivingEntity e) {
		HitProfile own = profiles.get(key(e.getType()));
		return own != null ? own : start(key(e.getType()), kind(e));
	}

	/** What a creature has until J changes it for itself alone: its own start numbers under what he changed for its kind. */
	public HitProfile start(String key, HitProfile.Kind kind) {
		HitProfile fresh = fresh(key, kind), all = profiles.get(key(kind));
		return all == null ? fresh : fresh.under(all, HitProfile.fresh(kind));
	}

	/** The numbers one creature starts with (a shared copy: do not change it). */
	public static HitProfile fresh(String key, HitProfile.Kind kind) {
		return FRESH.computeIfAbsent(key, k -> HitProfile.fresh(kind, Creatures.of(k)));
	}

	public HitProfile of(HitProfile.Kind kind) {
		HitProfile p = profiles.get(key(kind));
		return p != null ? p : HitProfile.fresh(kind);
	}

	/** The profile saved under a key, or null. */
	public HitProfile saved(String key) {
		return profiles.get(key);
	}

	/** Sets a profile; null puts it back to the start numbers (a single creature: back to its kind's). */
	public void put(String key, HitProfile p) {
		HitProfile.Kind k = kindOfKey(key);
		if (p == null || (k != null ? p.same(HitProfile.fresh(k)) : KIND.containsKey(key) && p.same(start(key, KIND.get(key))))) profiles.remove(key);
		else profiles.put(key, p.copy());
	}

	/* ---------------- rates of fire ---------------- */

	public static Rate freshRate(GunSpec s) {
		return new Rate(s.rpm_max, s.auto ? AUTO : SINGLE);
	}

	public Rate rate(GunSpec s) {
		Rate r = rates.get(s.id);
		return r != null ? r : freshRate(s);
	}

	public void put(String gun, Rate r) {
		GunSpec s = Guns.byId(gun);
		if (s == null) return;
		Rate f = freshRate(s);
		if (r == null || r.rpm == f.rpm && r.mode == f.mode) rates.remove(gun);
		else rates.put(gun, new Rate(Math.max(20, Math.min(1200, r.rpm)), allows(s, r.mode) ? r.mode : f.mode));
	}

	/** Which ways of firing a gun has: bolt rifles one shot at a time, the pistols also a burst, the rest all three. */
	public static boolean allows(GunSpec s, int mode) {
		if (mode == SINGLE) return true;
		if (s.rpm_max < 100) return false;
		return mode == BURST || s.auto;
	}

	/** Ticks between two shots, fractions and all: 900 a minute is 1.33, so some ticks fire two-in-three. */
	public double refireTicks(GunSpec s) {
		return 1200.0 / Math.max(1, rate(s).rpm);
	}

	/* ---------------- as text: the file and the packet ---------------- */

	/** One body's numbers as a text {@link #merge} takes. */
	public static String one(String key, HitProfile p) {
		HitSettings s = new HitSettings();
		s.profiles.put(key, p);
		return TIGHT.toJson(only(s.json(), "bodies"));
	}

	public static String one(String gun, Rate r) {
		HitSettings s = new HitSettings();
		s.rates.put(gun, r);
		return TIGHT.toJson(only(s.json(), "guns"));
	}

	/** One change must not carry the switches along with it. */
	private static JsonObject only(JsonObject all, String what) {
		JsonObject o = new JsonObject();
		o.add(what, all.get(what));
		return o;
	}

	public String write() {
		return TIGHT.toJson(json());
	}

	private JsonObject json() {
		JsonObject root = new JsonObject(), ps = new JsonObject(), rs = new JsonObject();
		profiles.forEach((k, p) -> {
			JsonObject o = new JsonObject(), parts = new JsonObject();
			o.addProperty("brain", p.brain == null ? "none" : p.brain.key());
			o.addProperty("bleeds", p.bleeds);
			o.addProperty("comes_apart", p.comesApart);
			o.addProperty("hide", p.hide);
			o.addProperty("flinch", p.flinch);
			com.google.gson.JsonArray moods = new com.google.gson.JsonArray();
			for (int i = 0; i < HitProfile.MOODS.length; i++) if (p.mood(HitProfile.MOODS[i])) moods.add(HitProfile.MOOD_KEYS[i]);
			o.add("moods", moods);
			for (BodyPart b : BodyPart.ALL) {
				JsonObject v = new JsonObject();
				v.addProperty("hearts", p.hearts(b));
				com.google.gson.JsonArray fx = new com.google.gson.JsonArray();
				for (int i = 0; i < HitProfile.EFFECTS.length; i++) if (p.has(b, HitProfile.EFFECTS[i])) fx.add(HitProfile.EFFECT_KEYS[i]);
				v.add("adds", fx);
				parts.add(b.key(), v);
			}
			o.add("parts", parts);
			ps.add(k, o);
		});
		rates.forEach((k, r) -> {
			JsonObject o = new JsonObject();
			o.addProperty("rounds_a_minute", r.rpm);
			o.addProperty("fires", MODES[r.mode]);
			rs.add(k, o);
		});
		root.add("bodies", ps);
		root.add("guns", rs);
		root.addProperty("block_holes", blockHoles);
		root.addProperty("blood", blood);
		return root;
	}

	/** Reads it all again; a broken part of it keeps its start numbers. */
	public void read(String text) {
		profiles.clear();
		rates.clear();
		blockHoles = true;
		blood = true;
		merge(text);
	}

	/** Takes over the bodies and guns a text names and leaves the rest. */
	public void merge(String text) {
		JsonObject root;
		try {
			root = GSON.fromJson(text, JsonObject.class);
		} catch (RuntimeException e) {
			LanternRing.LOGGER.warn("hitboxes not read, left as they were: {}", e.toString());
			return;
		}
		if (root == null) return;
		if (root.has("block_holes")) blockHoles = root.get("block_holes").getAsBoolean();
		if (root.has("blood")) blood = root.get("blood").getAsBoolean();
		if (root.has("bodies")) for (var e : root.getAsJsonObject("bodies").entrySet()) {
			try {
				put(e.getKey(), profile(e.getKey(), e.getValue().getAsJsonObject()));
			} catch (RuntimeException ex) {
				LanternRing.LOGGER.warn("hitboxes of {} not read: {}", e.getKey(), ex.toString());
			}
		}
		if (root.has("guns")) for (var e : root.getAsJsonObject("guns").entrySet()) {
			try {
				JsonObject o = e.getValue().getAsJsonObject();
				put(e.getKey(), new Rate(o.get("rounds_a_minute").getAsDouble(), java.util.Arrays.asList(MODES).indexOf(o.get("fires").getAsString())));
			} catch (RuntimeException ex) {
				LanternRing.LOGGER.warn("rate of {} not read: {}", e.getKey(), ex.toString());
			}
		}
	}

	private static float clean(float v, float most) {
		return Float.isFinite(v) ? Math.max(0, Math.min(most, v)) : 0;
	}

	private static HitProfile profile(String key, JsonObject o) {
		HitProfile.Kind k = kindOfKey(key);
		if (k == null && !BuiltInRegistries.ENTITY_TYPE.containsKey(Identifier.parse(key))) throw new IllegalArgumentException("no such creature");
		HitProfile p = k == null ? fresh(key, KIND.getOrDefault(key, HitProfile.Kind.OTHER)).copy() : HitProfile.fresh(k);
		p.brain = BodyPart.byKey(o.get("brain").getAsString());
		if (p.brain != null && !p.brain.head()) p.brain = null;
		p.bleeds = o.get("bleeds").getAsBoolean();
		p.comesApart = o.get("comes_apart").getAsBoolean();
		if (o.has("hide")) p.hide = clean(o.get("hide").getAsFloat(), HitProfile.MAX_HIDE);
		if (o.has("flinch")) p.flinch = clean(o.get("flinch").getAsFloat(), 2);
		if (o.has("moods")) {
			p.moods = 0;
			for (var a : o.getAsJsonArray("moods")) for (int i = 0; i < HitProfile.MOODS.length; i++) if (HitProfile.MOOD_KEYS[i].equals(a.getAsString())) p.moods |= HitProfile.MOODS[i];
		}
		JsonObject parts = o.getAsJsonObject("parts");
		for (BodyPart b : BodyPart.ALL) {
			if (!parts.has(b.key())) continue;
			JsonObject v = parts.getAsJsonObject(b.key());
			float h = v.get("hearts").getAsFloat();
			p.hearts[b.ordinal()] = Float.isFinite(h) ? Math.max(0, Math.min(100, h)) : 0;
			int fx = 0;
			for (var a : v.getAsJsonArray("adds")) for (int i = 0; i < HitProfile.EFFECTS.length; i++) if (HitProfile.EFFECT_KEYS[i].equals(a.getAsString())) fx |= HitProfile.EFFECTS[i];
			p.effects[b.ordinal()] = fx;
		}
		return p;
	}

	/* ---------------- the file ---------------- */

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring_hitboxes.json");
	}

	public void load() {
		try {
			if (Files.exists(file())) read(Files.readString(file()));
			else read("{}");
		} catch (IOException e) {
			LanternRing.LOGGER.warn("hitboxes not read: {}", e.toString());
		}
	}

	public void save() {
		try {
			Files.createDirectories(file().getParent());
			Path t = file().resolveSibling("lanternring_hitboxes.json.new");
			Files.writeString(t, GSON.toJson(json()));
			Files.move(t, file(), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LanternRing.LOGGER.warn("hitboxes not saved: {}", e.toString());
		}
	}
}
