package com.sparky.lanternring.feel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers in {@code assets/lanternring/feel.json}: one line per event (what it does to the view) and one block per
 * steady state (slide, swim, streaks, footfalls, water). F3+T reads the file again, so J can tune without a restart.
 * A new mechanic adds one line to the file and posts its name: that is how feel is always made for it.
 */
public final class FeelTable {
	/**
	 * What an event does: FOV (added to the view's multiplier, 0.05 = 5% wider), pitch kick and roll in degrees,
	 * shake in degrees at {@code freq}, a burst of wind streaks (0-1), over an envelope of in / hold / out ticks.
	 */
	public record Response(float fov, float pitch, float roll, float shake, float freq, float streak, float in, float hold, float out) {
		public float life() {
			return FeelMath.life(in, hold, out);
		}

		/** The response's weight at {@code age} ticks. */
		public float at(float age) {
			return FeelMath.envelope(age, in, hold, out);
		}
	}

	/** Every event the mod posts (a test checks feel.json has a line for each). WEB3's names come from WebState. */
	public static final List<String> KINDS = List.of(
			"sprint_start", "sprint_stop", "slide_start", "slide_end", "slam", "jump", "land", "swim_enter", "swim_stroke",
			"swim_surface", "swim_dive", "fly_start", "fly_stop", "glide_start", "glide_stop", "charge_start", "charge_full",
			"charge_release", "hit", "footfall",
			"web_fired", "web_attached", "web_swinging", "web_pulling", "web_armed", "web_launched", "web_zip", "web_slam",
			"web_grab", "web_throw",
			"lasso_cast", "lasso_taut", "lasso_throw", "lasso_release",
			"zm_power", "zm_door", "zm_swipe", "zm_box", "zm_perk", "zm_raise", "zm_teleport", "gun_fire",
			"carriage_board", "carriage_start", "carriage_stop", "carriage_bump", "carriage_canter",
			// 💚 Every ring power (client PowerFeel).
			"power_aim", "wall_rise", "bridge_lay", "dome_raise", "dome_drop", "shield_raise", "shield_drop",
			"shield_block", "blast_form", "blast_launch", "blast_bore", "blast_end", "beam_charge", "beam_fire",
			"beam_charged", "beam_blast", "shockwave", "shockwave_small", "anvil_build", "anvil_land", "deluge_form",
			"deluge_burst", "deluge_recall", "portal_open", "portal_pass", "golem_call", "blackhole_open", "blackhole_pull",
			"blackhole_end", "build_set", "ally_form", "ally_hit", "hammer_leap", "hammer_smash", "saw_form",
			"saw_cut", "tools_take", "tools_back", "ultimate_rise",
			// ⚡ SUPERSPEED (client SuperSpeedClient, SpeedLooks).
			"speed_on", "speed_off", "speed_feel", "speed_top", "speed_hit", "speed_bump", "speed_wall", "speed_wall_top", "speed_skid",
			"speed_skid_end", "speed_water", "speed_slow_in", "speed_slow_out",
			// 🪚 TOOLKIT: axes, the chainsaw and falling trees.
			"axe_chop", "axe_pull", "axe_throw", "tree_fall", "saw_pull", "saw_start", "saw_kick", "saw_bite",
			// 🌳 TREERIP: ripping, throwing and swinging trees, and the gust of one going by.
			"tree_rip", "tree_throw", "tree_swing", "tree_gust", "tree_pierce", "tree_stick",
			// ⚡ WILDPOWERS: rail spike rifle, chain harpoon, meteor drop, gravity well (client powers/wild/client/WildClient).
			"rail_charge", "rail_fire", "rail_fizzle", "rail_pinned", "near_miss", "harpoon_fire", "harpoon_hook", "harpoon_reel",
			"harpoon_flail", "meteor_dive", "meteor_land", "well_pull", "well_burst", "body_thrown",
			// 🗡 SWORDARMS: swords, the quick knife, guard and parry.
			"sword_hit", "sword_hit_heavy", "knife_stab", "sword_parry", "sword_block", "sword_stagger");

	private final JsonObject root;
	private final Map<String, Response> events = new HashMap<>();

	public FeelTable(JsonObject root) {
		this.root = root == null ? new JsonObject() : root;
		JsonObject ev = this.root.has("events") ? this.root.getAsJsonObject("events") : new JsonObject();
		for (Map.Entry<String, JsonElement> e : ev.entrySet()) {
			if (!e.getValue().isJsonObject()) continue;
			JsonObject o = e.getValue().getAsJsonObject();
			events.put(e.getKey(), new Response(f(o, "fov", 0), f(o, "pitch", 0), f(o, "roll", 0), f(o, "shake", 0),
					f(o, "freq", 1.2f), f(o, "streak", 0), f(o, "in", 2), f(o, "hold", 0), f(o, "out", 8)));
		}
	}

	/** The file in the jar (tests, and the client before the first resource load). */
	public static FeelTable builtIn() {
		try (InputStream in = FeelTable.class.getResourceAsStream("/assets/lanternring/feel.json")) {
			if (in == null) return new FeelTable(null);
			try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return new FeelTable(JsonParser.parseReader(r).getAsJsonObject());
			}
		} catch (Exception e) {
			return new FeelTable(null);
		}
	}

	private static float f(JsonObject o, String key, float fallback) {
		JsonElement v = o.get(key);
		return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsFloat() : fallback;
	}

	/** The line for {@code kind}, or null. */
	public Response event(String kind) {
		return events.get(kind);
	}

	public boolean has(String kind) {
		return events.containsKey(kind);
	}

	public int size() {
		return events.size();
	}

	/** A steady-state number by dotted path, e.g. {@code "slide.roll"} or {@code "streaks.start"}. */
	public float num(String path, float fallback) {
		JsonObject o = root;
		String[] parts = path.split("\\.");
		for (int i = 0; i < parts.length - 1; i++) {
			JsonElement next = o.get(parts[i]);
			if (next == null || !next.isJsonObject()) return fallback;
			o = next.getAsJsonObject();
		}
		return f(o, parts[parts.length - 1], fallback);
	}
}
