package com.sparky.lanternring.animmap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * GAMEANIMMAP: one model's animation map, read from the same {@code <id>.animmap.json} the Builder's map writes
 * (🎞 ANIMMAP, src/features/animmap/maps). The mod ships a copy under assets/lanternring/animmap, so F3+T reloads it.
 * Plain Java + Gson (unit-tested with no game).
 *
 * <p>Shape: {@code anims[]} (id, label, icon, universal, fp, explain, chain[] of steps {id, role enter|loop|leave,
 * label, seconds, guessed, clip, variants[], sounds[] {at, name}}) and {@code links[]} {from, to, type, guessed}.
 */
public final class AnimMap {
	/** A step plays this long when its file gives no seconds (a loop shown once). */
	public static final double DEFAULT_SECONDS = 1.5;

	public record Sound(double at, String name) {
	}

	public record Variant(String id, String label) {
	}

	public record Step(String id, String role, String label, double seconds, boolean guessed, List<Variant> variants, List<Sound> sounds) {
		/** Ticks this step plays (20 a second, at least one). */
		public int ticks() {
			return Math.max(1, (int) Math.round(seconds * 20));
		}

		/** "begins", "loop" or "ends": J's words for the roles. */
		public String roleWord() {
			return switch (role) {
				case "enter" -> "begins";
				case "leave" -> "ends";
				default -> "loop";
			};
		}
	}

	public record Anim(String id, String label, String icon, boolean universal, boolean fp, String explain, List<Step> chain) {
		public boolean made() {
			return !chain.isEmpty();
		}
	}

	public record Link(String from, String to, String type, boolean guessed) {
	}

	public final String id, name, kind, partner;
	public final boolean fp;
	/** Universal ones first (in file order), then the model's own: the top row's order. */
	public final List<Anim> anims;
	public final List<Link> links;

	private AnimMap(String id, String name, String kind, String partner, boolean fp, List<Anim> anims, List<Link> links) {
		this.id = id;
		this.name = name;
		this.kind = kind;
		this.partner = partner;
		this.fp = fp;
		this.anims = anims;
		this.links = links;
	}

	private static String str(JsonObject o, String key, String dflt) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? dflt : e.getAsString();
	}

	private static boolean bool(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	private static double num(JsonObject o, String key, double dflt) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? dflt : e.getAsDouble();
	}

	private static JsonArray arr(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
	}

	/** Reads one map. Refuses a file with no id or no anims, in plain words naming what is missing. */
	public static AnimMap parse(String fileName, String json) {
		JsonObject root;
		try {
			root = JsonParser.parseString(json).getAsJsonObject();
		} catch (RuntimeException e) {
			throw new IllegalArgumentException(fileName + ": not a JSON object (" + e.getMessage() + ")");
		}
		String id = str(root, "id", "");
		if (id.isEmpty()) throw new IllegalArgumentException(fileName + ": no \"id\"");
		if (!root.has("anims") || !root.get("anims").isJsonArray()) throw new IllegalArgumentException(fileName + ": no \"anims\" list");
		List<Anim> universal = new ArrayList<>(), own = new ArrayList<>();
		for (JsonElement ae : arr(root, "anims")) {
			JsonObject a = ae.getAsJsonObject();
			String aid = str(a, "id", "");
			if (aid.isEmpty()) throw new IllegalArgumentException(fileName + ": an animation has no \"id\"");
			List<Step> chain = new ArrayList<>();
			for (JsonElement se : arr(a, "chain")) {
				JsonObject s = se.getAsJsonObject();
				String sid = str(s, "id", "");
				if (sid.isEmpty()) throw new IllegalArgumentException(fileName + ": a step of \"" + aid + "\" has no \"id\"");
				List<Variant> vars = new ArrayList<>();
				for (JsonElement ve : arr(s, "variants")) {
					JsonObject v = ve.getAsJsonObject();
					vars.add(new Variant(str(v, "id", sid), str(v, "label", str(v, "id", sid))));
				}
				List<Sound> sounds = new ArrayList<>();
				for (JsonElement ne : arr(s, "sounds")) {
					JsonObject n = ne.getAsJsonObject();
					sounds.add(new Sound(num(n, "at", 0), str(n, "name", "")));
				}
				chain.add(new Step(sid, str(s, "role", "loop"), str(s, "label", sid), num(s, "seconds", DEFAULT_SECONDS), bool(s, "guessed"),
						Collections.unmodifiableList(vars), Collections.unmodifiableList(sounds)));
			}
			Anim anim = new Anim(aid, str(a, "label", aid), str(a, "icon", aid), bool(a, "universal"), bool(a, "fp"), str(a, "explain", ""),
					Collections.unmodifiableList(chain));
			(anim.universal() ? universal : own).add(anim);
		}
		List<Anim> all = new ArrayList<>(universal);
		all.addAll(own);
		List<Link> links = new ArrayList<>();
		for (JsonElement le : arr(root, "links")) {
			JsonObject l = le.getAsJsonObject();
			links.add(new Link(str(l, "from", ""), str(l, "to", ""), str(l, "type", "can-follow"), bool(l, "guessed")));
		}
		return new AnimMap(id, str(root, "name", id), str(root, "kind", ""), str(root, "partner", ""), bool(root, "fp"),
				Collections.unmodifiableList(all), Collections.unmodifiableList(links));
	}

	public Anim anim(String animId) {
		for (Anim a : anims) if (a.id().equals(animId)) return a;
		return null;
	}

	/** Index of the first of the model's own animations (where the divider goes); anims.size() if none. */
	public int firstOwn() {
		for (int i = 0; i < anims.size(); i++) if (!anims.get(i).universal()) return i;
		return anims.size();
	}

	/** Links that touch this animation or one of its steps (for the "leads to / comes from" line). */
	public List<Link> linksOf(Anim a) {
		List<Link> out = new ArrayList<>();
		for (Link l : links) {
			if (touches(a, l.from()) || touches(a, l.to())) out.add(l);
		}
		return out;
	}

	private static boolean touches(Anim a, String id) {
		if (a.id().equals(id)) return true;
		for (Step s : a.chain()) if (s.id().equals(id)) return true;
		return false;
	}

	/** One glyph per icon key (the game font has no emoji): the same keys as the Builder's ICONS. */
	public static String glyph(String icon) {
		return switch (icon) {
			case "idle" -> "o";
			case "walk", "walk-bob" -> "~";
			case "run" -> "»";
			case "eat" -> "c";
			case "attack" -> "x";
			case "pick-up" -> "^";
			case "use" -> "*";
			case "charge" -> "+";
			case "construct" -> "#";
			case "web" -> "/";
			case "swing" -> ")";
			case "slingshot" -> "Y";
			case "zip" -> ">";
			case "slam" -> "v";
			case "grab", "throw" -> "&";
			default -> icon.isEmpty() ? "?" : icon.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
		};
	}

	/**
	 * Which map answers what he holds or looks at. {@code key} is the item's or mob's registry path
	 * (power_ring, power_battery, web_shooter, a mob's id). The ring and its lantern share the ring's map
	 * (same level, J 6 Dec); otherwise a map whose id or kind matches the path.
	 */
	public static AnimMap pick(Map<String, AnimMap> maps, String key) {
		if (key == null || key.isEmpty()) return null;
		String k = key.replace('_', '-');
		String want = switch (k) {
			case "power-ring", "power-battery" -> "green-ring";
			case "web-shooter" -> "webshooters";
			default -> k;
		};
		AnimMap m = maps.get(want);
		if (m != null) return m;
		for (AnimMap x : maps.values()) if (x.kind.equals(want) || x.kind.equals(want + "s")) return x;
		return null;
	}
}
