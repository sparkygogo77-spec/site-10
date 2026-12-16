package com.sparky.lanternring.body;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * 🩸 BODIES: what each creature weighs, how fast it goes, what it wears or grows, where it is weak, how deep it digs, what it
 * eats and how it thinks ({@code lanternring/mob_traits.json}, J's note 68). Weight is what rounds, blades and falls work
 * against; the rest is written for the Builder ({@link MobSheet}).
 */
public final class MobTraits {
	public record Traits(float weight, float speed, String armour, float turns, List<String> weak, int burrows, String eats, String thinks, int[] leather, boolean written) {
	}

	private static Map<String, Traits> named;
	private static final Map<String, Traits> LIKE = new LinkedHashMap<>();
	private static final Map<String, Traits> FOUND = new HashMap<>();

	private MobTraits() {
	}

	private static void load() {
		Map<String, Traits> m = new HashMap<>();
		try (InputStream in = MobTraits.class.getResourceAsStream("/lanternring/mob_traits.json")) {
			JsonObject root = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
			for (Map.Entry<String, JsonElement> e : root.entrySet()) {
				if (e.getKey().startsWith("_")) continue;
				Traits t = read(e.getValue().getAsJsonObject());
				for (String id : e.getKey().split(" ")) {
					if (id.startsWith("*")) LIKE.put(id.substring(1), t);
					else m.put(id.contains(":") ? id : "minecraft:" + id, t);
				}
			}
		} catch (Exception e) {
			LanternRing.LOGGER.warn("mob traits not read: {}", e.toString());
		}
		named = m;
	}

	private static Traits read(JsonObject o) {
		List<String> weak = new ArrayList<>();
		if (o.has("weak")) for (JsonElement w : o.getAsJsonArray("weak")) weak.add(w.getAsString());
		JsonArray l = o.has("leather") ? o.getAsJsonArray("leather") : new JsonArray();
		int[] leather = new int[l.size()];
		for (int i = 0; i < leather.length; i++) leather[i] = l.get(i).getAsInt();
		return new Traits(o.get("weight").getAsFloat(), o.has("speed") ? o.get("speed").getAsFloat() : 4, o.has("armour") ? o.get("armour").getAsString() : "",
				o.has("turns") ? o.get("turns").getAsFloat() : 0, weak, o.has("burrows") ? o.get("burrows").getAsInt() : 0, o.has("eats") ? o.get("eats").getAsString() : "",
				o.has("thinks") ? o.get("thinks").getAsString() : "", leather, true);
	}

	/** Written down by id or by a word in its name, or null. */
	public static synchronized Traits written(String id) {
		if (named == null) load();
		Traits t = named.get(id);
		if (t != null) return t;
		for (Map.Entry<String, Traits> e : LIKE.entrySet()) if (id.contains(e.getKey())) return e.getValue();
		return null;
	}

	public static synchronized Map<String, Traits> all() {
		if (named == null) load();
		return new java.util.TreeMap<>(named);
	}

	public static Traits of(Entity e) {
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
		Traits t = written(id);
		if (t != null) return baby(e, t);
		// Not written: weighed by its size, as water would weigh it (a person's box is 80 kg), and a hide by its size too.
		synchronized (MobTraits.class) {
			t = FOUND.computeIfAbsent(id, k -> {
				float v = e.getBbWidth() * e.getBbWidth() * e.getBbHeight();
				float kg = Math.max(0.5f, v * 120);
				return new Traits(kg, 4, "", 0, List.of("head_left", "head_right"), 0, "", "", kg > 300 ? new int[] {1, 2, 2} : kg > 60 ? new int[] {1, 2} : kg > 20 ? new int[] {1} : new int[0], false);
			});
		}
		return baby(e, t);
	}

	private static Traits baby(Entity e, Traits t) {
		if (!(e instanceof LivingEntity l) || !l.isBaby()) return t;
		return new Traits(t.weight * 0.2f, t.speed, t.armour, t.turns, t.weak, t.burrows, t.eats, t.thinks, t.leather.length > 0 ? new int[] {1} : t.leather, t.written);
	}

	/** Its weight in kg. */
	public static float weight(Entity e) {
		return of(e).weight();
	}

	/** How much a push of a person's worth moves this one: 1 for 80 kg, less the heavier (a horse about 0.3). */
	public static double moves(Entity e) {
		return Math.min(3, Math.pow(80 / Math.max(0.5, weight(e)), 0.62));
	}
}
