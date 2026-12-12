package com.sparky.lanternring.zombies;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 🧟 ZOMBIEMOD: the round mode's numbers, read from {@code assets/lanternring/zombies.json}: the same file, byte for byte,
 * as the Builder's {@code src/features/zombies/zombies.json} (its {@code sync.mjs --check} says when they differ). Field
 * names are the file's own, so a slider J moves reaches the game and the sandbox the same way. Plain Java and Gson only.
 */
public final class ZombieNumbers {
	public static final String PATH = "/assets/lanternring/zombies.json";

	public static final class Rounds {
		public double health_start, health_add, health_mult_from, health_mult, health_cap;
		public double base_count, per_player, solo_share, count_div, count_mult_from, count_round_mult;
		public double[] early_solo, early_coop;
		public double alive_max;
		public double spawn_gap, spawn_gap_mult, spawn_gap_min, pause_between;
	}

	public static final class TierInfo {
		public double blocks_per_s;
		public List<String> clips;
	}

	public static final class Speed {
		public double per_round, roll_width, walk_up_to, run_up_to, spread;
		public Map<String, TierInfo> tiers;
		public double shamble_share;
		public boolean super_sprint_on;
		public double super_sprint_share, tier_up_on_noise;
	}

	public static final class Points {
		public double hit, kill, kill_head, kill_melee, board, board_cap_per_round, start;

		public double of(String event) {
			return switch (event) {
				case "hit" -> hit;
				case "kill" -> kill;
				case "kill_head" -> kill_head;
				case "kill_melee" -> kill_melee;
				case "board" -> board;
				default -> throw new IllegalArgumentException("no points for " + event);
			};
		}
	}

	public static final class PlayerNums {
		public double health, swipe, regen_after, regen_per_s;
	}

	public static final class Barricade {
		public double boards, tear_every, repair_every;
	}

	public static final class Drops {
		public double first_at, per_extra_player, bar_mult, max_per_round;
		public List<String> kinds;
		public double lasts_s, stays_s;
	}

	public static final class Zombie {
		public double reach, swipe_every, leg_share, rise_s, head_from, legs_below;
	}

	/** The gun card's numbers (🔫 GUN1911's {@code gun1911_<T>.card.json}), plus the start gun's reload. */
	public static class Weapon {
		public double magazine, reserve, damage, damage_min, falloff_start_blocks, falloff_end_blocks, headshot_x, sound_range_blocks, rpm_max;
	}

	public static final class StartGun extends Weapon {
		public String card;
		public double reload_s;
		public List<String> reload_clips;
	}

	public double version;
	public Rounds rounds;
	public Speed speed;
	public Points points;
	public PlayerNums player;
	public Barricade barricade;
	public Drops drops;
	public Zombie zombie;
	public StartGun start_gun;

	private static ZombieNumbers loaded;

	public static ZombieNumbers parse(Reader r) {
		ZombieNumbers n = new Gson().fromJson(r, ZombieNumbers.class);
		if (n == null || n.rounds == null || n.speed == null || n.zombie == null || n.start_gun == null)
			throw new IllegalArgumentException("zombies.json is missing a section (rounds, speed, zombie or start_gun)");
		return n;
	}

	/** The jar's copy, read once. */
	public static ZombieNumbers get() {
		if (loaded == null) {
			try (InputStream in = ZombieNumbers.class.getResourceAsStream(PATH)) {
				if (in == null) throw new IllegalStateException("missing " + PATH);
				loaded = parse(new InputStreamReader(in, StandardCharsets.UTF_8));
			} catch (java.io.IOException e) {
				throw new IllegalStateException("Couldn't read " + PATH, e);
			}
		}
		return loaded;
	}

	/** After /reload or a test that wants a fresh read. */
	public static void forget() {
		loaded = null;
	}
}
