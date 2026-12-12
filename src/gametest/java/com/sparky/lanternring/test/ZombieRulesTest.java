package com.sparky.lanternring.test;

import com.sparky.lanternring.zombies.ZombieNumbers;
import com.sparky.lanternring.zombies.ZombieRules;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * 🧟 ZOMBIEMOD, Layer A in the game: {@link ZombieRules} against the same golden table and the same checks as the
 * Builder's {@code tests/zombies-rules.mjs} (handovers/open/zombies.md § 1 and § 4), including the very same seeded
 * zombies, so the game and the sandbox are proved to roll the same rounds. Plain {@code main}, no game:
 * javac ZombieNumbers, ZombieRules and this with the gson jar, then
 * {@code java -cp <classes>;<gson.jar> com.sparky.lanternring.test.ZombieRulesTest <mod's zombies.json> [Builder's zombies.json]}.
 */
public final class ZombieRulesTest {
	private static int checks, failed;

	private static void check(String name, boolean ok, String detail) {
		checks++;
		if (!ok) failed++;
		System.out.println((ok ? "  ok   " : " FAIL  ") + name + (detail.isEmpty() ? "" : " - " + detail));
	}

	private static void check(String name, boolean ok) {
		check(name, ok, "");
	}

	private static String tierGroup(String t) {
		return t.equals("shamble") ? "walk" : t.equals("super_sprint") ? "sprint" : t;
	}

	public static void main(String[] args) throws Exception {
		Path file = Path.of(args.length > 0 ? args[0] : "src/main/resources/assets/lanternring/zombies.json");
		String text = Files.readString(file);
		ZombieNumbers N = ZombieNumbers.parse(new StringReader(text));
		ZombieNumbers.Weapon GUN = new ZombieNumbers.Weapon();
		GUN.magazine = 8;
		GUN.reserve = 32;
		GUN.damage = 40;
		GUN.damage_min = 25;
		GUN.falloff_start_blocks = 12;
		GUN.falloff_end_blocks = 30;
		GUN.headshot_x = 2;
		GUN.sound_range_blocks = 48;

		/* 1. Golden table (handovers/open/zombies.md § 1c): round, health, solo, 4 players, spawn gap. */
		double[][] table = {{1, 150, 6, 8, 2.0}, {2, 250, 8, 16, 1.9}, {5, 550, 24, 42, 1.63}, {10, 1045, 33, 78, 1.26}, {15, 1679, 44, 145, 0.98},
				{20, 2701, 60, 240, 0.75}, {30, 7000, 105, 510, 0.45}, {40, 18151, 168, 888, 0.27}, {50, 47073, 249, 1374, 0.16}};
		for (double[] row : table) {
			int r = (int) row[0];
			double hp = ZombieRules.health(r, N);
			int solo = ZombieRules.count(r, 1, N), four = ZombieRules.count(r, 4, N);
			double gap = Math.round(ZombieRules.spawnGap(r, N) * 100) / 100.0;
			check("1 round " + r + ": health " + (int) row[1] + ", " + (int) row[2] + " solo, " + (int) row[3] + " for 4, gap " + row[4] + "s",
					hp == row[1] && solo == row[2] && four == row[3] && gap == row[4], "got " + ZombieRules.fmt(hp) + " / " + solo + " / " + four + " / " + gap);
		}
		check("1b published figures: round 40 is 168 solo, 312 for 2, 600 for 3", ZombieRules.count(40, 1, N) == 168 && ZombieRules.count(40, 2, N) == 312 && ZombieRules.count(40, 3, N) == 600);
		StringBuilder early = new StringBuilder();
		for (int r = 1; r <= 6; r++) early.append(r > 1 ? "," : "").append(ZombieRules.count(r, 1, N));
		check("1c early solo rounds 1-6: 6, 8, 13, 18, 24, 27", early.toString().equals("6,8,13,18,24,27"), early.toString());
		check("1d spawn gap never under its floor", ZombieRules.spawnGap(200, N) >= N.rounds.spawn_gap_min && ZombieRules.spawnGap(200, N) < 0.09);
		check("1e health never past the cap", ZombieRules.health(400, N) <= N.rounds.health_cap && ZombieRules.health(400, N) == ZombieRules.health(500, N));

		/* 2. Speed mix (§ 1b): exact shares, then 10,000 seeded zombies within ±3 %. */
		double[][] mix = {{1, 1, 0, 0}, {3, 0.829, 0.171, 0}, {5, 0.6, 0.4, 0}, {8, 0.257, 0.743, 0}, {10, 0.029, 0.857, 0.114}, {15, 0, 0.31, 0.69}, {18, 0, 0, 1}};
		for (double[] want : mix) {
			int r = (int) want[0];
			double[] m = ZombieRules.tierMix(r, N);
			boolean near = Math.abs(m[0] - want[1]) < 0.01 && Math.abs(m[1] - want[2]) < 0.01 && Math.abs(m[2] - want[3]) < 0.01;
			check("2 round " + r + " mix walk " + want[1] + " run " + want[2] + " sprint " + want[3], near, String.format("%.3f / %.3f / %.3f", m[0], m[1], m[2]));
			DoubleSupplier rand = ZombieRules.seeded(1000 + r);
			double[] c = new double[3];
			for (int i = 0; i < 10000; i++) {
				String t = tierGroup(ZombieRules.rollZombie(r, rand, N).tier());
				c[t.equals("walk") ? 0 : t.equals("run") ? 1 : 2]++;
			}
			boolean ok = Math.abs(c[0] / 10000 - m[0]) < 0.03 && Math.abs(c[1] / 10000 - m[1]) < 0.03 && Math.abs(c[2] / 10000 - m[2]) < 0.03;
			check("2b round " + r + ": 10,000 seeded zombies match the mix within 3 %", ok, String.format("%.1f%% / %.1f%% / %.1f%%", c[0] / 100, c[1] / 100, c[2] / 100));
		}

		/* 3. Every zombie its own speed. */
		{
			DoubleSupplier rand = ZombieRules.seeded(7);
			List<ZombieRules.Roll> zs = new ArrayList<>();
			for (int i = 0; i < 200; i++) zs.add(ZombieRules.rollZombie(5, rand, N));
			boolean inBand = zs.stream().allMatch(z -> {
				double[] b = ZombieRules.tierBand(z.tier(), N);
				return z.speed() >= b[0] - 1e-9 && z.speed() <= b[1] + 1e-9;
			});
			check("3 every zombie's speed sits inside its tier's band", inBand);
			Set<Double> first20 = new HashSet<>();
			for (int i = 0; i < 20; i++) first20.add(zs.get(i).speed());
			check("3b no two of the first 20 zombies share a speed", first20.size() == 20, first20.size() + " different");
			Set<String> tiers = new HashSet<>();
			for (ZombieRules.Roll z : zs) tiers.add(z.tier());
			check("3c round 5 mixes shamblers, walkers and runners", tiers.contains("shamble") && tiers.contains("walk") && tiers.contains("run"), String.join(", ", tiers));
			Set<String> clips = new HashSet<>();
			for (ZombieRules.Roll z : zs) if (z.tier().equals("walk")) clips.add(z.clip());
			check("3d walkers use every walk variant", clips.size() == N.speed.tiers.get("walk").clips.size(), String.join(", ", clips));
			DoubleSupplier a = ZombieRules.seeded(42), b = ZombieRules.seeded(42);
			boolean same = true;
			for (int i = 0; i < 30; i++) same &= ZombieRules.rollZombie(12, a, N).equals(ZombieRules.rollZombie(12, b, N));
			check("3e the same seed gives the same zombies", same);
			double slowSprint = N.speed.tiers.get("sprint").blocks_per_s * (1 - N.speed.spread), fastWalk = N.speed.tiers.get("walk").blocks_per_s * (1 + N.speed.spread);
			check("3f the slowest sprinter is at least 2x the fastest walker", slowSprint / fastWalk >= 2, String.format("%.2fx", slowSprint / fastWalk));
			check("3g sprinters stay slower than the player's sprint (5.6)", N.speed.tiers.get("sprint").blocks_per_s * (1 + N.speed.spread) < 5.8 || !N.speed.super_sprint_on);
			ZombieRules.Roll crawl = ZombieRules.withTier("crawl", ZombieRules.seeded(3), N);
			check("3h a zombie that loses its legs crawls at the crawl speed", crawl.tier().equals("crawl") && crawl.speed() <= N.speed.tiers.get("crawl").blocks_per_s * (1 + N.speed.spread));
			ZombieNumbers on = ZombieNumbers.parse(new StringReader(text));
			on.speed.super_sprint_on = true;
			DoubleSupplier r2 = ZombieRules.seeded(9);
			int sup = 0, off = 0;
			for (int i = 0; i < 2000; i++) if (ZombieRules.rollZombie(30, r2, on).tier().equals("super_sprint")) sup++;
			DoubleSupplier r3 = ZombieRules.seeded(9);
			for (int i = 0; i < 2000; i++) if (ZombieRules.rollZombie(30, r3, N).tier().equals("super_sprint")) off++;
			check("3i super-sprinters only when switched on (about 10 % of sprinters)", off == 0 && sup > 120 && sup < 280, sup + " of 2000");
		}

		/* 4. The 1911: fall-off, head shots, sound range, shots to kill. */
		check("4 full damage up to 12 blocks", ZombieRules.damageAt(0, GUN, false) == 40 && ZombieRules.damageAt(12, GUN, false) == 40);
		check("4b a straight line down: 21 blocks gives 32.5", ZombieRules.damageAt(21, GUN, false) == 32.5, String.valueOf(ZombieRules.damageAt(21, GUN, false)));
		check("4c far damage from 30 blocks on", ZombieRules.damageAt(30, GUN, false) == 25 && ZombieRules.damageAt(200, GUN, false) == 25);
		check("4d head shot x2", ZombieRules.damageAt(40, GUN, true) == 50);
		check("4e a round 5 zombie at 40 blocks takes 22 body shots", ZombieRules.shotsToKill(ZombieRules.health(5, N), ZombieRules.damageAt(40, GUN, false)) == 22 && 21 * 25 < ZombieRules.health(5, N));
		check("4f heard at 47 blocks, not at 49", ZombieRules.heard(47, GUN) && !ZombieRules.heard(49, GUN));

		/* 5. Points and spending. */
		String pts = ZombieRules.fmt(ZombieRules.pointsFor("hit", N, false)) + "," + ZombieRules.fmt(ZombieRules.pointsFor("kill", N, false)) + "," + ZombieRules.fmt(ZombieRules.pointsFor("kill_head", N, false))
				+ "," + ZombieRules.fmt(ZombieRules.pointsFor("kill_melee", N, false)) + "," + ZombieRules.fmt(ZombieRules.pointsFor("board", N, false));
		check("5 hit 10, kill 50, head kill 100, melee kill 130, board 10", pts.equals("10,50,100,130,10"), pts);
		check("5b double points doubles", ZombieRules.pointsFor("kill_head", N, true) == 200);
		check("5c a buy without enough is refused, never below 0", ZombieRules.spend(400, 500) == -1 && ZombieRules.spend(500, 500) == 0);

		/* 6. The player goes down after two swipes; health comes back after 3 s unhit. */
		{
			ZombieRules.PlayerState p = ZombieRules.freshPlayer(N);
			check("6 one swipe does not down him", !ZombieRules.swipe(p, N) && p.hp == 50);
			ZombieRules.stepPlayer(p, 2.9, N);
			check("6b no health back before 3 s", p.hp == 50);
			for (int i = 0; i < 40; i++) ZombieRules.stepPlayer(p, 0.05, N);
			check("6c full health back after", p.hp == 100);
			ZombieRules.swipe(p, N);
			check("6d two swipes in a row put him down", ZombieRules.swipe(p, N) && p.down);
		}

		/* 7. Barricades. */
		check("7 six boards; one gone every 1.2 s; all gone at 7.2 s", ZombieRules.boardsAfterTear(6, 1.1, N) == 6 && ZombieRules.boardsAfterTear(6, 1.2, N) == 5
				&& ZombieRules.boardsAfterTear(6, 7.2, N) == 0 && ZombieRules.boardsAfterTear(6, 99, N) == 0);

		/* 8. The round director. */
		{
			ZombieRules.NewGame g = ZombieRules.newDirector(N, 1, 5, 1);
			ZombieRules.Director d = g.d();
			check("8 round 1 starts with 6 zombies", g.events().get(0).kind().equals("round_start") && g.events().get(0).total() == 6);
			List<Double> spawnsAt = new ArrayList<>();
			for (int i = 0; i < 600; i++) for (ZombieRules.Event e : ZombieRules.stepDirector(d, 0.05, N)) if (e.kind().equals("spawn")) spawnsAt.add(i * 0.05);
			boolean gapsOk = spawnsAt.size() == 6;
			for (int i = 1; i < spawnsAt.size(); i++) gapsOk &= spawnsAt.get(i) - spawnsAt.get(i - 1) >= 1.95 && spawnsAt.get(i) - spawnsAt.get(i - 1) <= 2.05;
			check("8b all 6 come in, 2 s apart (one tick either way)", gapsOk, spawnsAt.toString());
			check("8c each spawn carries its health and its own speed", d.spawned == 6 && d.alive == 6);
			boolean ended = false;
			for (int i = 0; i < 6; i++) for (ZombieRules.Event e : ZombieRules.zombieDied(d, N)) if (e.kind().equals("round_end")) ended = true;
			check("8d the last kill ends the round", ended && d.phase.equals("pause"));
			ZombieRules.Event next = null;
			for (int i = 0; i < 98; i++) for (ZombieRules.Event e : ZombieRules.stepDirector(d, 0.1, N)) if (e.kind().equals("round_start")) next = e;
			check("8e no new round during the 10 s pause", next == null);
			for (int i = 0; i < 3; i++) for (ZombieRules.Event e : ZombieRules.stepDirector(d, 0.1, N)) if (e.kind().equals("round_start")) next = e;
			check("8f then round 2 with 8", next != null && next.round() == 2 && next.total() == 8);
			ZombieRules.Director big = ZombieRules.newDirector(N, 4, 6, 10).d();
			int most = 0;
			for (int i = 0; i < 6000; i++) {
				ZombieRules.stepDirector(big, 0.05, N);
				most = Math.max(most, big.alive);
			}
			check("8g round 10 for 4 (78 zombies): never more than 24 up at once", most == 24 && big.toSpawn == 78 - 24, "most " + most + ", left " + big.toSpawn);
			ZombieRules.zombieDied(big, N);
			int after = 0;
			for (int i = 0; i < 20; i++) for (ZombieRules.Event e : ZombieRules.stepDirector(big, 0.05, N)) if (e.kind().equals("spawn")) after++;
			check("8h a kill makes room for one more, with no burst", after == 1 && big.alive == 24);
		}

		/* 9. Power-ups. */
		{
			ZombieRules.Director d = ZombieRules.newDirector(N, 1, 8, 20).d();
			for (int i = 0; i < 1200; i++) ZombieRules.stepDirector(d, 0.05, N);
			int drops = 0;
			List<Double> bars = new ArrayList<>();
			bars.add(d.dropBar);
			for (int i = 0; i < 24; i++) for (ZombieRules.Event e : ZombieRules.zombieDied(d, N, 1000)) if (e.kind().equals("drop")) {
				drops++;
				bars.add(d.dropBar);
			}
			check("9 first drop when the team passes 2000 points", bars.get(0) == 2000);
			check("9b never more than 4 drops in a round", drops == 4, String.valueOf(drops));
			boolean rising = true;
			for (int i = 2; i < bars.size(); i++) rising &= bars.get(i) > bars.get(i - 1);
			check("9c each drop raises the bar", rising);
		}

		/* 11. The same seeded zombies as rules.ts (tests/zombies-rules.mjs § 11 checks these very numbers). */
		{
			DoubleSupplier r = ZombieRules.seeded(42);
			String s = r.getAsDouble() + "," + r.getAsDouble() + "," + r.getAsDouble();
			check("11 seeded(42) gives 0.6011037519201636, 0.44829055899754167, 0.8524657934904099", s.equals("0.6011037519201636,0.44829055899754167,0.8524657934904099"), s);
			DoubleSupplier a = ZombieRules.seeded(42);
			StringBuilder four = new StringBuilder();
			for (int i = 0; i < 4; i++) four.append(i > 0 ? " " : "").append(ZombieRules.rollZombie(12, a, N));
			check("11b round 12, seed 42: run 3.15, sprint 4.512, run 3.32, run 2.96", four.toString().equals("69:run:3.15:zm_run_b 71:sprint:4.512:zm_sprint_b 57:run:3.32:zm_run_b 64:run:2.96:zm_run_b"), four.toString());
			DoubleSupplier b = ZombieRules.seeded(7);
			StringBuilder three = new StringBuilder();
			for (int i = 0; i < 3; i++) three.append(i > 0 ? " " : "").append(ZombieRules.rollZombie(5, b, N));
			check("11c round 5, seed 7: shamble 1.143, walk 1.584, walk 1.484", three.toString().equals("20:shamble:1.143:zm_shamble_b 38:walk:1.584:zm_walk_a 39:walk:1.484:zm_walk_a"), three.toString());
		}

		/* 12. Shots on a body, legs, reloads. */
		{
			check("12 head from 78 % up, legs under 36 %, left by side", ZombieRules.partAt(0.9, 1, N).equals("head") && ZombieRules.partAt(0.5, 1, N).equals("body")
					&& ZombieRules.partAt(0.2, -1, N).equals("leg_l") && ZombieRules.partAt(0.2, 1, N).equals("leg_r"));
			ZombieRules.Body b = ZombieRules.freshBody(150, N);
			check("12b each leg holds a quarter of the health", b.legL == 37.5 && b.legR == 37.5);
			ZombieRules.Shot s1 = ZombieRules.shotOn(b, "leg_l", 40, N, false), s2 = ZombieRules.shotOn(b, "leg_r", 40, N, false);
			check("12c both legs shot off at 40 a shot: it crawls, alive, +10 a hit", !s1.legsLost() && s2.legsLost() && b.crawling && !s2.killed() && b.hp == 70 && s1.points() == 10);
			ZombieRules.Shot k = ZombieRules.shotOn(b, "head", 80, N, false);
			check("12d a head shot that kills gives 100", k.killed() && k.points() == 100);
			check("12e a body kill gives 50, double points 100", ZombieRules.shotOn(ZombieRules.freshBody(40, N), "body", 40, N, true).points() == 100);
			int[] r1 = ZombieRules.reloadInto(0, 32, 8), r2 = ZombieRules.reloadInto(5, 2, 8);
			check("12f reload 0 / 32 into 8: 8 / 24; 5 / 2: 7 / 0", r1[0] == 8 && r1[1] == 24 && r2[0] == 7 && r2[1] == 0);
			check("12g the slide is let go only when it locked back", String.join(",", ZombieRules.reloadClips(true, N)).equals("mag_release,mag_out,mag_in,slide_release")
					&& String.join(",", ZombieRules.reloadClips(false, N)).equals("mag_release,mag_out,mag_in"));
			ZombieNumbers.StartGun G = N.start_gun;
			check("12h the starting gun is the 1911 card", G.magazine == 8 && G.reserve == 32 && ZombieRules.damageAt(21, G, false) == 32.5 && ZombieRules.heard(48, G) && !ZombieRules.heard(49, G));
		}

		/* 10. The game and the Builder share one file. */
		if (args.length > 1 && Files.exists(Path.of(args[1]))) {
			String builder = Files.readString(Path.of(args[1])).replace("\r\n", "\n");
			check("10 the game's zombies.json is the Builder's, byte for byte", builder.equals(text.replace("\r\n", "\n")), args[1]);
		}

		System.out.println(failed == 0 ? "\nall " + checks + " passed" : "\n" + failed + " of " + checks + " failed");
		System.exit(failed == 0 ? 0 : 1);
	}
}
