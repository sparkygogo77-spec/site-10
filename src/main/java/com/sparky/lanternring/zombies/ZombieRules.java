package com.sparky.lanternring.zombies;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * 🧟 ZOMBIEMOD (J, 11 Dec 2026: "I want my bo3 zombies mechanics in the game, i want zombies to move with varying speed"):
 * the round mode's rules, line for line the Builder's {@code src/features/zombies/rules.ts} (polio, branch
 * claude/zombiemod), so the game and the sandbox give the same zombies, the same numbers and the same rounds. Every number
 * comes from {@link ZombieNumbers} (zombies.json). Plain Java, no Minecraft classes: {@code ZombieRulesTest} checks the
 * same golden table as {@code tests/zombies-rules.mjs}. Keep the two files in step: a change here is a change there.
 */
public final class ZombieRules {
	private ZombieRules() {
	}

	public static final String[] TIERS = {"crawl", "shamble", "walk", "run", "sprint", "super_sprint"};

	/* ---------- rounds ---------- */

	/** A zombie's health on round r: +health_add a round, then ×(1 + health_mult) a round from health_mult_from; never past the cap. */
	public static double health(int r, ZombieNumbers n) {
		ZombieNumbers.Rounds R = n.rounds;
		double h = R.health_start;
		for (int i = 2; i <= r; i++) {
			double next = i >= R.health_mult_from ? h + Math.floor(h * R.health_mult) : h + R.health_add;
			if (next > R.health_cap) return h; /* keep the last good value (BO3's overflow guard) */
			h = next;
		}
		return h;
	}

	/** How many zombies round r sends in all, for this many players. */
	public static int count(int r, int players, ZombieNumbers n) {
		ZombieNumbers.Rounds R = n.rounds;
		int p = Math.max(1, players);
		double mult = Math.max(1, r / R.count_div);
		if (r >= R.count_mult_from) mult *= r * R.count_round_mult;
		double max = R.base_count + (p == 1 ? Math.floor(R.solo_share * R.per_player * mult) : Math.floor((p - 1) * R.per_player * mult));
		double[] early = p == 1 ? R.early_solo : R.early_coop;
		if (r >= 1 && r <= early.length) max = Math.floor(max * early[r - 1]);
		return (int) max;
	}

	/** Seconds between two spawns on round r: ×spawn_gap_mult a round from round 2, never under spawn_gap_min. */
	public static double spawnGap(int r, ZombieNumbers n) {
		ZombieNumbers.Rounds R = n.rounds;
		double g = R.spawn_gap;
		for (int i = 2; i <= r; i++) if (g > R.spawn_gap_min) g *= R.spawn_gap_mult;
		return Math.max(R.spawn_gap_min, g);
	}

	/* ---------- speeds ---------- */

	/** The round's speed number (round × per_round). */
	public static double speedNumber(int r, ZombieNumbers n) {
		return r * n.speed.per_round;
	}

	/** Walk, run or sprint for a speed number. */
	public static String tierOf(double v, ZombieNumbers n) {
		return v <= n.speed.walk_up_to ? "walk" : v <= n.speed.run_up_to ? "run" : "sprint";
	}

	/** The exact share of walk, run and sprint on round r: {walk, run, sprint}. */
	public static double[] tierMix(int r, ZombieNumbers n) {
		double base = speedNumber(r, n), w = n.speed.roll_width;
		double[] mix = new double[3];
		for (double v = base; v < base + w; v++) {
			String t = tierOf(v, n);
			mix[t.equals("walk") ? 0 : t.equals("run") ? 1 : 2] += 1 / w;
		}
		return mix;
	}

	/** A seeded random source (mulberry32, as rules.ts's {@code seeded}), so a test or a replay gets the same zombies every time. */
	public static DoubleSupplier seeded(long seed) {
		int[] a = {(int) seed};
		return () -> {
			a[0] += 0x6d2b79f5;
			int t = a[0];
			t = (t ^ (t >>> 15)) * (t | 1);
			t ^= t + (t ^ (t >>> 7)) * (t | 61);
			return Integer.toUnsignedLong(t ^ (t >>> 14)) / 4294967296.0;
		};
	}

	public record Roll(double roll, String tier, double speed, String clip) {
		@Override
		public String toString() {
			return fmt(roll) + ":" + tier + ":" + fmt(speed) + ":" + clip;
		}
	}

	/** One zombie's own speed when it spawns on round r: its roll, tier, blocks a second (± spread) and its walk variant. */
	public static Roll rollZombie(int r, DoubleSupplier rand, ZombieNumbers n) {
		ZombieNumbers.Speed S = n.speed;
		double roll = speedNumber(r, n) + Math.floor(rand.getAsDouble() * S.roll_width);
		String tier = tierOf(roll, n);
		if (tier.equals("walk") && rand.getAsDouble() < S.shamble_share) tier = "shamble";
		if (tier.equals("sprint") && S.super_sprint_on && rand.getAsDouble() < S.super_sprint_share) tier = "super_sprint";
		return withTier(tier, rand, n, roll);
	}

	/** A zombie set to a tier (also used when its legs go: crawl). */
	public static Roll withTier(String tier, DoubleSupplier rand, ZombieNumbers n, double roll) {
		ZombieNumbers.TierInfo info = n.speed.tiers.get(tier);
		double speed = info.blocks_per_s * (1 + (rand.getAsDouble() * 2 - 1) * n.speed.spread);
		int len = info.clips.size();
		int i = (int) Math.floor(rand.getAsDouble() * len) % len;
		String clip = len > 0 ? info.clips.get(i) : tier;
		return new Roll(roll, tier, Math.round(speed * 1000) / 1000.0, clip);
	}

	public static Roll withTier(String tier, DoubleSupplier rand, ZombieNumbers n) {
		return withTier(tier, rand, n, 0);
	}

	/** The speed band a tier's zombies stay inside: {low, high}. */
	public static double[] tierBand(String tier, ZombieNumbers n) {
		double b = n.speed.tiers.get(tier).blocks_per_s;
		return new double[] {b * (1 - n.speed.spread), b * (1 + n.speed.spread)};
	}

	/* ---------- the gun ---------- */

	/** Damage at a distance: full to falloff start, a straight line down to damage_min at falloff end, then flat. */
	public static double damageAt(double dist, ZombieNumbers.Weapon w, boolean head) {
		double a = w.falloff_start_blocks, b = w.falloff_end_blocks;
		double t = dist <= a ? 0 : dist >= b ? 1 : (dist - a) / Math.max(1e-9, b - a);
		double d = w.damage + (w.damage_min - w.damage) * t;
		return Math.round(d * (head ? w.headshot_x : 1) * 100) / 100.0;
	}

	/** Whether a shot is heard this far away (the zombie then turns toward it). */
	public static boolean heard(double dist, ZombieNumbers.Weapon w) {
		return dist <= w.sound_range_blocks;
	}

	/** Shots it takes to kill {@code hp} at {@code dmg} a shot. */
	public static int shotsToKill(double hp, double dmg) {
		return (int) Math.ceil(hp / Math.max(1e-9, dmg));
	}

	/* ---------- a shot on a zombie's body ---------- */

	/** The part a shot lands on, from how far up the zombie it lands (0 feet, 1 top) and its side (below 0 = its left). */
	public static String partAt(double share, double side, ZombieNumbers n) {
		return share >= n.zombie.head_from ? "head" : share < n.zombie.legs_below ? (side < 0 ? "leg_l" : "leg_r") : "body";
	}

	public static final class Body {
		public double hp, legL, legR;
		public boolean crawling;
	}

	/** A new zombie's body: its round's health, each leg leg_share of it. */
	public static Body freshBody(double hp, ZombieNumbers n) {
		double leg = Math.round(hp * n.zombie.leg_share * 100) / 100.0;
		Body b = new Body();
		b.hp = hp;
		b.legL = leg;
		b.legR = leg;
		return b;
	}

	public record Shot(boolean killed, double points, boolean legsLost) {
	}

	/** One shot: the body loses the damage, a leg too when hit there; both legs gone and it crawls. The points it earns: a kill's (head or body) or a hit's. */
	public static Shot shotOn(Body b, String part, double dmg, ZombieNumbers n, boolean dbl) {
		b.hp = Math.max(0, Math.round((b.hp - dmg) * 100) / 100.0);
		if (part.equals("leg_l")) b.legL = Math.max(0, Math.round((b.legL - dmg) * 100) / 100.0);
		if (part.equals("leg_r")) b.legR = Math.max(0, Math.round((b.legR - dmg) * 100) / 100.0);
		boolean killed = b.hp <= 0;
		boolean legsLost = false;
		if (!killed && !b.crawling && b.legL <= 0 && b.legR <= 0) {
			b.crawling = true;
			legsLost = true;
		}
		double points = pointsFor(killed ? (part.equals("head") ? "kill_head" : "kill") : "hit", n, dbl);
		return new Shot(killed, points, legsLost);
	}

	/** A reload: what moves from the reserve into the magazine. {magazine, reserve} after. */
	public static int[] reloadInto(int mag, int reserve, int size) {
		int take = Math.max(0, Math.min(size - mag, reserve));
		return new int[] {mag + take, reserve - take};
	}

	/** The reload's clips in order: the slide is only let go when it was locked back (the magazine ran dry). */
	public static List<String> reloadClips(boolean locked, ZombieNumbers n) {
		List<String> out = new ArrayList<>();
		for (String c : n.start_gun.reload_clips) if (locked || !c.equals("slide_release")) out.add(c);
		return out;
	}

	/* ---------- points ---------- */

	public static double pointsFor(String e, ZombieNumbers n, boolean dbl) {
		return n.points.of(e) * (dbl ? 2 : 1);
	}

	/** Spend points: the new total, or -1 when there are not enough (never below 0). */
	public static double spend(double have, double cost) {
		return cost <= have ? have - cost : -1;
	}

	/* ---------- the player ---------- */

	public static final class PlayerState {
		public double hp, maxHp, sinceHit;
		public boolean down;
	}

	public static PlayerState freshPlayer(ZombieNumbers n) {
		PlayerState p = new PlayerState();
		p.hp = n.player.health;
		p.maxHp = n.player.health;
		return p;
	}

	/** A zombie's swipe: true when it puts the player down. */
	public static boolean swipe(PlayerState p, ZombieNumbers n, double by) {
		if (p.down) return false;
		p.hp = Math.max(0, p.hp - by);
		p.sinceHit = 0;
		if (p.hp <= 0) p.down = true;
		return p.down;
	}

	public static boolean swipe(PlayerState p, ZombieNumbers n) {
		return swipe(p, n, n.player.swipe);
	}

	/** Time passes: health comes back once regen_after seconds pass without a hit. */
	public static void stepPlayer(PlayerState p, double dt, ZombieNumbers n) {
		if (p.down) return;
		p.sinceHit += dt;
		if (p.sinceHit >= n.player.regen_after) p.hp = Math.min(p.maxHp, p.hp + n.player.regen_per_s * dt);
	}

	/* ---------- barricades ---------- */

	/** Boards left on a window after a zombie tears at it for {@code seconds} (one board every tear_every). */
	public static int boardsAfterTear(int boards, double seconds, ZombieNumbers n) {
		return Math.max(0, boards - (int) Math.floor(seconds / n.barricade.tear_every + 1e-9));
	}

	/* ---------- the round director ---------- */

	/** What the director says happened: kind is round_start, spawn, round_end or drop. */
	public record Event(String kind, int round, int total, int index, Roll zombie, double hp, String what) {
		static Event roundStart(int round, int total) {
			return new Event("round_start", round, total, 0, null, 0, null);
		}
	}

	public static final class Director {
		public int round, players;
		public String phase = "spawning";
		public int total, toSpawn, alive, spawned;
		public double sinceSpawn, pauseLeft;
		public double teamPoints, dropBar;
		public int dropsThisRound, dropIndex;
		public DoubleSupplier rand;
	}

	public record NewGame(Director d, List<Event> events) {
	}

	/** A new game: round {@code start} (1) begins at once. */
	public static NewGame newDirector(ZombieNumbers n, int players, long seed, int start) {
		Director d = new Director();
		d.round = start;
		d.players = players;
		d.dropBar = n.drops.first_at + n.drops.per_extra_player * (Math.max(1, players) - 1);
		d.rand = seeded(seed);
		List<Event> events = new ArrayList<>();
		events.add(beginRound(d, n));
		return new NewGame(d, events);
	}

	private static Event beginRound(Director d, ZombieNumbers n) {
		d.phase = "spawning";
		d.total = count(d.round, d.players, n);
		d.toSpawn = d.total;
		d.spawned = 0;
		d.sinceSpawn = 0;
		d.dropsThisRound = 0;
		return Event.roundStart(d.round, d.total);
	}

	/** Time passes: spawn one zombie each spawn gap while fewer than alive_max are up; after the pause, the next round. */
	public static List<Event> stepDirector(Director d, double dt, ZombieNumbers n) {
		List<Event> out = new ArrayList<>();
		if (d.phase.equals("pause")) {
			d.pauseLeft -= dt;
			if (d.pauseLeft <= 1e-9) {
				d.round += 1;
				out.add(beginRound(d, n));
			}
			return out;
		}
		d.sinceSpawn += dt;
		double gap = spawnGap(d.round, n);
		while (d.toSpawn > 0 && d.alive < n.rounds.alive_max && d.sinceSpawn + 1e-9 >= gap) {
			d.sinceSpawn -= gap;
			d.toSpawn -= 1;
			d.alive += 1;
			d.spawned += 1;
			out.add(new Event("spawn", d.round, 0, d.spawned, rollZombie(d.round, d.rand, n), health(d.round, n), null));
		}
		if (d.toSpawn > 0 && d.alive >= n.rounds.alive_max) d.sinceSpawn = Math.min(d.sinceSpawn, gap); /* no burst once room opens */
		return out;
	}

	/** A zombie died (giving these points to the team): may end the round and may drop a power-up. */
	public static List<Event> zombieDied(Director d, ZombieNumbers n, double points) {
		List<Event> out = new ArrayList<>();
		if (d.alive <= 0) return out;
		d.alive -= 1;
		d.teamPoints += points;
		if (d.teamPoints >= d.dropBar && d.dropsThisRound < n.drops.max_per_round) {
			List<String> kinds = n.drops.kinds;
			out.add(new Event("drop", d.round, 0, 0, null, 0, kinds.isEmpty() ? "drop" : kinds.get(d.dropIndex % kinds.size())));
			d.dropIndex += 1;
			d.dropsThisRound += 1;
			d.dropBar = d.teamPoints + Math.round(nextBarStep(d, n));
		}
		if (d.toSpawn == 0 && d.alive == 0) {
			d.phase = "pause";
			d.pauseLeft = n.rounds.pause_between;
			out.add(new Event("round_end", d.round, 0, 0, null, 0, null));
		}
		return out;
	}

	public static List<Event> zombieDied(Director d, ZombieNumbers n) {
		return zombieDied(d, n, n.points.kill);
	}

	/** The points still to earn for the next drop: first_at, then ×bar_mult after each drop. */
	private static double nextBarStep(Director d, ZombieNumbers n) {
		return (n.drops.first_at + n.drops.per_extra_player * (Math.max(1, d.players) - 1)) * Math.pow(n.drops.bar_mult, d.dropIndex);
	}

	/** A number as JavaScript prints it (3.15, 4.512, 69), so golden strings match rules.ts's. */
	public static String fmt(double v) {
		if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.valueOf((long) v);
		return String.valueOf(v);
	}
}
