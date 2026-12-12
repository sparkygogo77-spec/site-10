package com.sparky.lanternring.testview;

import com.sparky.lanternring.item.Pistol1911Item;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZmWindowBlock;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.ZombieGameAccess;
import com.sparky.lanternring.zombies.ZombieGun;
import com.sparky.lanternring.zombies.ZombieRules;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEMOD: the zombies words of a live test (handovers/open/zombiemod/words.md), played on the test's own
 * {@link ZombieGame}, which this drives one game tick per test tick. The Builder's Test box replays the same words with
 * rules.ts, so a file passes or fails the same in the game and in the Builder.
 */
final class ZombieWords {
	record Seen(boolean ok, String seen) {
	}

	private final ScriptRunner run;
	private ZombieGame game;
	private final Map<String, Rotwalker> named = new LinkedHashMap<>();
	private final List<ZombieRules.Roll> rolls = new ArrayList<>();
	private final Map<TestScript.Step, Integer> fired = new LinkedHashMap<>();
	private double worstFloat, worstInside;

	ZombieWords(ScriptRunner run) {
		this.run = run;
	}

	private ServerPlayer me() {
		return run.stage.standIn();
	}

	private Vec3 abs(double[] v) {
		return run.stage.abs(new Vec3(v[0], v[1], v[2]));
	}

	/** The test's game, made on the first zombies word: the stand-in its one player, the scene's windows its windows. */
	private ZombieGame game() {
		if (game == null) {
			game = ZombieGame.create(run.stage.level(), List.of(me()), 1, true);
			// A survival stand-in is one the zombies can swipe: no creative building on it, whatever the mock player began as.
			if (run.script.mode.equals("survival") || run.script.mode.equals("adventure")) {
				me().getAbilities().instabuild = false;
				me().getAbilities().invulnerable = false;
			}
			for (TestScript.Box b : run.script.scene) {
				if (!b.block().equals("lanternring:zm_window")) continue;
				for (int x = Math.min(b.from()[0], b.to()[0]); x <= Math.max(b.from()[0], b.to()[0]); x++)
					for (int y = Math.min(b.from()[1], b.to()[1]); y <= Math.max(b.from()[1], b.to()[1]); y++)
						for (int z = Math.min(b.from()[2], b.to()[2]); z <= Math.max(b.from()[2], b.to()[2]); z++)
							game.addWindow(BlockPos.containing(abs(new double[] {x, y, z})));
			}
		}
		return game;
	}

	Entity mob(String name) {
		return named.get(name);
	}

	/** One step; null when it went, else why it could not. */
	String step(TestScript.Step s, int t) {
		ZombieGame g = game();
		ServerPlayer p = me();
		switch (s.does()) {
			case "round_start" -> {
				if (t == s.from()) g.roundStart((int) s.num("round", 1), (int) s.num("players", 1), (long) s.num("seed", 1));
			}
			case "spawner" -> {
				if (s.to3() == null) return "spawner needs a \"target\"";
				if (t == s.from()) g.addSpawner(abs(s.to3()));
			}
			case "spawn_zombie" -> {
				if (t == s.from()) return spawn(g, s);
			}
			case "roll" -> {
				if (t == s.from()) {
					DoubleSupplier rand = ZombieRules.seeded((long) s.num("seed", 1));
					int round = (int) s.num("round", g.d.round);
					for (int i = 0; i < (int) s.num("n", 1); i++) rolls.add(ZombieRules.rollZombie(round, rand, g.n));
				}
			}
			case "fire_at" -> {
				Rotwalker z = named.get(s.mob());
				for (int i = 0; i < (int) s.num("n", 1); i++) {
					if (z == null || !z.isAlive()) return "the " + s.mob() + " is not there to shoot";
					String part = s.word("part", "body");
					if (part.equals("legs")) part = i % 2 == 0 ? "leg_l" : "leg_r";
					Vec3 at = aimPoint(z, part);
					BlockHitResult wall = run.stage.level().clip(new ClipContext(p.getEyePosition(), at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
					if (wall.getType() == HitResult.Type.BLOCK) return "a block is between the stand-in and the " + s.mob();
					ZombieGun.hit(g, p, z, at);
					g.noise(p.position(), g.n.start_gun.sound_range_blocks);
					run.note("tick " + t + ": shot the " + s.mob() + "'s " + part + " from " + ScriptRunner.round(p.getEyePosition().distanceTo(at)) + " blocks: "
							+ ScriptRunner.round(z.lastDamage) + " damage, " + ScriptRunner.round(z.body().hp) + " left");
				}
			}
			case "fire" -> {
				if (!(p.getMainHandItem().getItem() instanceof Pistol1911Item)) return "fire needs the stand-in to hold the 1911";
				ZombieGame.Gamer m = g.gamer(p);
				int start = fired.computeIfAbsent(s, k -> m.start.shots);
				if (m.start.shots - start < (int) s.num("n", 1)) ZombieGun.use(p, p.getMainHandItem(), InteractionHand.MAIN_HAND);
			}
			case "reload" -> {
				if (t == s.from()) ZombieGun.reload(g, g.gamer(p), p);
			}
			case "noise" -> {
				if (t == s.from()) g.noise(s.to3() != null ? abs(s.to3()) : p.position(), s.num("loud", g.n.start_gun.sound_range_blocks));
			}
			case "repair" -> {
				if (s.to3() == null) return "repair needs a \"target\"";
				if (t == s.from() && !ZmWindowBlock.repair(run.stage.level(), BlockPos.containing(abs(s.to3())), p)) return "no board could go back on that window";
			}
			case "buy" -> {
				if (t == s.from()) g.buy(p, s.num("cost", 0));
			}
			case "kill" -> {
				Rotwalker z = named.get(s.mob());
				if (t == s.from() && z != null && z.isAlive()) g.kill(z, s.num("points", g.n.points.kill));
			}
			case "kill_all" -> {
				if (t == s.from()) g.killAll(s.num("points", g.n.points.kill));
			}
			default -> {
				return "unknown step " + s.does();
			}
		}
		return null;
	}

	/** Where on a zombie a shot at that part lands (its left leg is on its left). */
	private static Vec3 aimPoint(Rotwalker z, String part) {
		double share = switch (part) {
			case "head" -> 0.9;
			case "leg_l", "leg_r" -> 0.2;
			default -> 0.55;
		};
		if (z.crawling()) share = part.equals("head") ? 0.9 : 0.3;
		Vec3 right = Vec3.directionFromRotation(0, z.yBodyRot + 90);
		Vec3 at = z.position().add(0, z.getBbHeight() * share, 0);
		if (part.equals("leg_l")) at = at.add(right.scale(0.12));
		if (part.equals("leg_r")) at = at.subtract(right.scale(0.12));
		return at;
	}

	private String spawn(ZombieGame g, TestScript.Step s) {
		int n = (int) s.num("n", 1), cols = Math.max(1, (int) s.num("cols", 1));
		for (int i = 0; i < n; i++) {
			String name = n <= 1 ? s.mob() : s.mob() + "_" + (i + 1);
			double[] at = s.to3().clone();
			at[0] += i / cols;
			at[2] += i % cols;
			int round = (int) s.num("round", g.d.round);
			String tier = s.word("tier", "");
			ZombieRules.Roll roll = tier.isEmpty() ? ZombieRules.rollZombie(round, g.rand, g.n) : ZombieRules.withTier(tier, g.rand, g.n);
			double speed = s.num("speed", roll.speed());
			Rotwalker z = makeZombie(g, abs(at), roll.tier(), speed, roll.clip(), ZombieRules.health(round, g.n), round, name, s.num("idle", 0) != 0);
			if (z == null) return "zombie " + name + " could not be made";
			if (s.num().containsKey("yaw")) {
				float yaw = (float) s.num("yaw", 0);
				z.setYRot(yaw);
				z.yBodyRot = yaw;
				z.yBodyRotO = yaw;
				z.setYHeadRot(yaw);
			}
			named.put(name, z);
			run.stage.made(z);
		}
		return null;
	}

	private static Rotwalker makeZombie(ZombieGame g, Vec3 at, String tier, double speed, String clip, double hp, int round, String name, boolean idle) {
		return ZombieGameAccess.make(g, at, tier, speed, clip, hp, round, name, idle);
	}

	/** After the steps of each test tick: one game tick, then what the checks watch over the whole test. */
	void tick(int t) {
		if (game == null) return;
		game.tick();
		List<Rotwalker> zs = game.zombies();
		for (Rotwalker z : zs) {
			if (!z.isAlive()) continue;
			if (ZombieGameAccess.hang(z) >= 2) {
				BlockHitResult under = run.stage.level().clip(new ClipContext(z.position(), z.position().add(0, -4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, z));
				double gap = under.getType() == HitResult.Type.BLOCK ? z.getY() - under.getLocation().y : 4;
				if (gap > worstFloat) run.note("tick " + t + ": " + z.zmName() + " hung " + ScriptRunner.round(gap) + " blocks up");
				worstFloat = Math.max(worstFloat, gap);
			}
			AABB box = z.getBoundingBox();
			if (!run.stage.level().noCollision(z, box.deflate(0.1))) worstInside = Math.max(worstInside, 0.1 + 1e-3);
			for (Rotwalker o : zs) {
				if (o == z || !o.isAlive() || o.getId() < z.getId()) continue;
				AABB ob = o.getBoundingBox();
				double ox = Math.min(box.maxX, ob.maxX) - Math.max(box.minX, ob.minX), oz = Math.min(box.maxZ, ob.maxZ) - Math.max(box.minZ, ob.minZ),
						oy = Math.min(box.maxY, ob.maxY) - Math.max(box.minY, ob.minY);
				if (ox > 0 && oz > 0 && oy > 0) worstInside = Math.max(worstInside, Math.min(ox, oz));
			}
		}
	}

	void end() {
		if (game != null) game.stop();
	}

	private ZombieGame.Gamer gamer() {
		return game().gamer(me());
	}

	Seen check(TestScript.Check c, int t) {
		ZombieGame g = game();
		Rotwalker z = named.get(c.mob());
		return switch (c.what()) {
			case "round_is" -> new Seen(g.d.round == (int) c.value(), "round " + g.d.round);
			case "zombies_total" -> new Seen(g.d.total == (int) c.value(), g.d.total + " this round");
			case "spawned_is" -> new Seen(g.d.spawned == (int) c.value(), g.d.spawned + " spawned");
			case "alive_at_most" -> new Seen(g.mostAlive <= c.value(), "most up at once " + g.mostAlive);
			case "spawn_gap_at_least" -> new Seen(g.leastGap >= c.value() - 1e-9, "shortest gap " + (Double.isInfinite(g.leastGap) ? "none" : ScriptRunner.round(g.leastGap) + " s"));
			case "tier_share" -> {
				String tier = c.word("tier", "walk");
				int k = 0;
				for (ZombieRules.Roll r : rolls) if (group(r.tier()).equals(tier)) k++;
				double share = rolls.isEmpty() ? 0 : k / (double) rolls.size();
				yield new Seen(!rolls.isEmpty() && share >= c.num("min", 0) - 1e-9 && share <= c.num("max", 1) + 1e-9, tier + " " + ScriptRunner.round(share * 100) + " % of " + rolls.size());
			}
			case "speeds_in_band" -> {
				int out = 0;
				for (ZombieRules.Roll r : rolls) {
					double[] b = ZombieRules.tierBand(r.tier(), g.n);
					if (r.speed() < b[0] - 1e-9 || r.speed() > b[1] + 1e-9) out++;
				}
				yield new Seen(!rolls.isEmpty() && out == 0, out + " of " + rolls.size() + " outside their band");
			}
			case "speeds_differ" -> {
				Set<Double> seen = new HashSet<>();
				int want = (int) c.value();
				for (int i = 0; i < Math.min(want, rolls.size()); i++) seen.add(rolls.get(i).speed());
				yield new Seen(rolls.size() >= want && seen.size() == want, seen.size() + " different of the first " + want);
			}
			case "speed_between" -> {
				double v = z == null ? 0 : z.measuredSpeed();
				yield new Seen(z != null && v >= c.num("min", 0) && v <= c.num("max", 99), ScriptRunner.round(v) + " blocks/s (" + (z == null ? "?" : z.tier() + ", at " + ScriptRunner.fmt(run.stage.rel(z.position())) + ", state " + z.state()) + ")");
			}
			case "tier_is" -> new Seen(z != null && z.tier().equals(c.word("tier", "")), z == null ? "no zombie" : z.tier());
			case "arrives_sooner" -> {
				Rotwalker o = named.get(c.word("other", ""));
				int a = z == null ? -1 : ZombieGameAccess.took(z), b = o == null ? -1 : ZombieGameAccess.took(o);
				yield new Seen(a > 0 && b > 0 && b / (double) a >= c.value(), "took " + a + " and " + b + " ticks" + (a > 0 && b > 0 ? ", " + ScriptRunner.round(b / (double) a) + "x" : ""));
			}
			case "damage_was" -> new Seen(z != null && Math.abs(z.lastDamage - c.value()) <= c.num("tol", 0.01), "damage " + (z == null ? "?" : ScriptRunner.round(z.lastDamage)));
			case "mob_dead" -> {
				boolean dead = z == null || !z.isAlive() || z.isRemoved() || z.body() != null && z.body().hp <= 0;
				yield new Seen(dead, dead ? "dead" : "alive on " + ScriptRunner.round(z.body().hp));
			}
			case "points_is" -> new Seen(Math.abs(gamer().points - c.value()) < 1e-6, ScriptRunner.round(gamer().points) + " points");
			case "boards_left" -> {
				int b = ZmWindowBlock.boards(run.stage.level(), BlockPos.containing(abs(c.target())));
				yield new Seen(b >= c.num("min", 0) && b <= c.num("max", 6), b + " boards");
			}
			case "tear_gaps_at_least" -> {
				List<Integer> at = g.tears.getOrDefault(BlockPos.containing(abs(c.target())), List.of());
				double least = Double.POSITIVE_INFINITY;
				for (int i = 1; i < at.size(); i++) least = Math.min(least, (at.get(i) - at.get(i - 1)) * 0.05);
				yield new Seen(at.size() > 1 && least >= c.value() - 1e-9, at.size() + " torn, shortest gap " + (Double.isInfinite(least) ? "none" : ScriptRunner.round(least) + " s"));
			}
			case "climbed_in" -> {
				Vec3 wc = Vec3.atBottomCenterOf(BlockPos.containing(abs(c.target())));
				Vec3 toMe = me().position().subtract(wc);
				Vec3 axis = Math.abs(toMe.x) >= Math.abs(toMe.z) ? new Vec3(Math.signum(toMe.x), 0, 0) : new Vec3(0, 0, Math.signum(toMe.z));
				double past = z == null ? -9 : z.position().subtract(wc).dot(axis);
				yield new Seen(past > 0.5, "the " + c.mob() + " is " + ScriptRunner.round(past) + " blocks past the window");
			}
			case "player_down" -> new Seen(gamer().ps.down, gamer().ps.down ? "down" : "up on " + ScriptRunner.round(gamer().ps.hp));
			case "player_hp" -> new Seen(gamer().ps.hp >= c.num("min", 0) - 1e-9 && gamer().ps.hp <= c.num("max", 1e9) + 1e-9, "health " + ScriptRunner.round(gamer().ps.hp));
			case "ammo" -> new Seen(gamer().start.mag == (int) c.num("mag", -1) && gamer().start.reserve == (int) c.num("reserve", -1), gamer().start.mag + " / " + gamer().start.reserve);
			case "slide_locked" -> new Seen(gamer().start.slideLocked, gamer().start.slideLocked ? "locked back" : "forward");
			case "clip_order" -> new Seen(gamer().start.clipsPlayed.equals(c.list()), String.join(", ", gamer().start.clipsPlayed));
			case "faced_toward" -> {
				Vec3 to = c.target() != null ? abs(c.target()) : me().position();
				if (z == null) yield new Seen(false, "no zombie");
				Vec3 f = Vec3.directionFromRotation(0, z.getYRot());
				Vec3 d = to.subtract(z.position());
				d = new Vec3(d.x, 0, d.z).normalize();
				double deg = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, f.x * d.x + f.z * d.z))));
				yield new Seen(deg <= c.num("value", 30) + 1e-9, ScriptRunner.round(deg) + " degrees off");
			}
			case "never_float" -> new Seen(worstFloat <= c.value() + 1e-9, "worst " + ScriptRunner.round(worstFloat) + " blocks up");
			case "never_inside" -> new Seen(worstInside <= c.value() + 1e-9, "worst " + ScriptRunner.round(worstInside) + " inside");
			case "drops_is" -> new Seen(g.dropsThisRound() == (int) c.value(), g.dropsThisRound() + " power-ups");
			default -> new Seen(false, "unknown check");
		};
	}

	private static String group(String tier) {
		return tier.equals("shamble") ? "walk" : tier.equals("super_sprint") ? "sprint" : tier;
	}
}
