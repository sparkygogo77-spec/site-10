package com.sparky.lanternring.test;

import com.mojang.serialization.JsonOps;
import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.gunbench.BenchNet;
import com.sparky.lanternring.gunbench.FiringLane;
import com.sparky.lanternring.gunbench.GunBench;
import com.sparky.lanternring.gunbench.GunBenchBlock;
import com.sparky.lanternring.gunbench.GunBenchBlockEntity;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunNum;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.gunbench.TargetBlock;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGun;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 🔧 GUNBENCH, on the server: every part changes the numbers it says, on every gun; numbers and presets keep; the bench, its lane and targets work. */
public class GunBenchServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal("BENCH " + why));
	}

	private static GunSpec gun(String id, GunBuild b, HitSettings s) {
		return GunTuner.of(Guns.byId(id), b, s);
	}

	private static boolean near(double a, double b) {
		return Math.abs(a - b) < 1e-6;
	}

	@GameTest
	public void bench_every_part_changes_its_numbers(GameTestHelper h) {
		HitSettings none = new HitSettings();
		int tried = 0;
		for (GunSpec g : Guns.all()) if (g.special == null) for (String slot : GunParts.SLOTS) {
			GunParts.Part own = GunParts.own(g.id, slot);
			GunSpec plain = gun(g.id, GunBuild.NONE, none), bare = own == null ? plain : gun(g.id, GunBuild.NONE.with(slot, GunBuild.OFF), none);
			if (own != null) check(h, Arrays.stream(GunNum.values()).anyMatch(n -> !near(n.get(plain), n.get(bare))), g.id + " feels the same without its " + slot);
			int real = 0;
			for (String id : GunParts.options(g.id, slot)) {
				GunParts.Part p = GunParts.byId(id);
				if (p == null) continue;
				real++;
				tried++;
				GunSpec now = gun(g.id, GunBuild.NONE.with(slot, id), none);
				// A lamp is its own change: there was no light before.
				boolean moved = !now.sound.equals(bare.sound) || slot.equals("light");
				for (GunNum n : GunNum.values()) {
					String how = p.change.get(n.key);
					double want = how == null ? n.get(bare) : n.clean(how.charAt(0) == 'x' ? n.get(bare) * Double.parseDouble(how.substring(1)) : how.charAt(0) == '+' ? n.get(bare) + Double.parseDouble(how.substring(1)) : Double.parseDouble(how.substring(1)));
					check(h, Math.abs(n.get(now) - want) < (n == GunNum.MAGAZINE ? 1.01 : 1e-6), g.id + " with " + id + ": " + n.key + " is " + n.get(now) + ", not " + want);
					moved |= !near(n.get(now), n.get(bare));
				}
				check(h, moved, g.id + ": " + id + " changes nothing");
				check(h, n(p) > 0, id + " says no number");
			}
			// 🔀 MERGEALL9: GUNLAB's magnum is a revolver: a cylinder, no magazine to swap.
			check(h, real >= 2 || (g.id.equals("magnum") && slot.equals("mag")), g.id + " has only " + real + " parts for its " + slot);
		}
		System.out.println("[bench] " + tried + " parts tried on " + Guns.all());
		h.succeed();
	}

	private static int n(GunParts.Part p) {
		return p.change.size();
	}

	@GameTest
	public void bench_every_part_has_a_model_and_a_place(GameTestHelper h) {
		for (GunSpec g : Guns.all()) {
			List<String> names = Arrays.asList(Rig.get(g.model).names);
			for (String slot : GunParts.SLOTS) {
				if (GunParts.own(g.id, slot) != null) check(h, names.stream().anyMatch(x -> x.startsWith("own_" + slot + "_")), g.id + " has no loose " + slot);
				for (String id : GunParts.options(g.id, slot)) {
					GunParts.Part p = GunParts.byId(id);
					if (p == null) continue;
					check(h, Rig.get("part_" + id).n > 0, "no model of " + id);
					GunParts.Mount m = GunParts.mount(g.id, p, false);
					// 🔀 MERGEALL9: GUNLAB's barrels go on the tip of the gun's own barrel (GunDraw.tip), not a fitted place.
					check(h, m.at() != null || g.id.equals(Guns.M1911) || slot.equals("barrel"), id + " has no place on " + g.id);
					if (p.hides != null) check(h, names.contains(p.hides), g.id + " has no " + p.hides);
				}
			}
		}
		h.succeed();
	}

	@GameTest
	public void bench_guns_have_their_own_character(GameTestHelper h) {
		HitSettings none = new HitSettings();
		GunSpec m = gun(Guns.M1911, GunBuild.NONE, none), d = gun("deagle", GunBuild.NONE, none), f = gun("five_seven", GunBuild.NONE, none), a = gun("an94", GunBuild.NONE, none), w = gun("awm", GunBuild.NONE, none);
		check(h, d.kick_deg > m.kick_deg * 1.8 && m.kick_deg > f.kick_deg, "the kicks are " + d.kick_deg + " " + m.kick_deg + " " + f.kick_deg);
		check(h, w.settle > d.settle && d.settle > m.settle && m.settle > f.settle && f.settle > a.settle, "they settle alike");
		check(h, w.spread_hip > m.spread_hip * 3 && w.spread_aim < m.spread_aim / 5, "the sniper rifle is no sniper rifle");
		List<GunSpec> all = new java.util.ArrayList<>();
		Guns.all().forEach(all::add);
		// 🎯 GUNPLAY: the special guns send no round; their kick is their own.
		all.removeIf(x -> x.special != null);
		for (GunSpec x : all) for (GunSpec y : all) if (x != y) {
			int same = 0;
			for (GunNum n : GunNum.Group.KICK.nums()) if (near(n.get(x), n.get(y))) same++;
			check(h, same <= 3, x.id + " and " + y.id + " kick alike");
		}
		h.succeed();
	}

	@GameTest
	public void bench_numbers_for_every_gun_or_one(GameTestHelper h) {
		HitSettings s = new HitSettings();
		ItemStack one = Guns.stack(Guns.M1911), two = Guns.stack(Guns.M1911);
		check(h, GunBench.apply(one, s, true, "num:settle", "0.9") == GunBench.Did.SETTINGS, "a number for every 1911 was not taken");
		check(h, near(GunTuner.of(one, s).settle, 0.9) && near(GunTuner.of(two, s).settle, 0.9), "not every 1911 has it");
		check(h, GunBench.apply(one, s, true, "num:rpm", "300") == GunBench.Did.SETTINGS && near(s.rate(Guns.byId(Guns.M1911)).rpm, 300), "the rate is not the one of the rates page");
		GunBench.apply(one, s, true, "alone", "true");
		check(h, near(GunTuner.of(one, s).settle, 0.9) && near(GunTuner.of(one, s).rpm_max, 300), "it forgot its numbers when it went its own way");
		GunBench.apply(one, s, true, "num:kick", "12");
		GunBench.apply(one, s, true, "num:mode", "2");
		check(h, near(GunTuner.of(one, s).kick_deg, 12) && GunTuner.of(one, s).mode == HitSettings.AUTO, "its own kick or mode is not there");
		check(h, near(GunTuner.of(two, s).kick_deg, 5) && GunTuner.of(two, s).mode == HitSettings.SINGLE, "the other 1911 changed too");
		for (GunNum n : GunNum.values()) if (n != GunNum.MODE) {
			double v = n.clean(n.least + (n.most - n.least) * 0.37);
			GunBench.apply(one, s, true, "num:" + n.key, "" + v);
			check(h, near(n.get(GunTuner.bare(Guns.byId(Guns.M1911), GunBuild.of(one), s)), v), n.key + " was not set to " + v);
			check(h, Math.abs(n.at(n.place(v)) - v) <= n.step + 1e-9, n.key + " moves when its slider is only looked at");
		}
		GunBench.apply(one, s, true, "reset", "");
		check(h, near(GunTuner.of(one, s).kick_deg, 5) && near(GunTuner.of(one, s).settle, Guns.byId(Guns.M1911).settle), "reset left something");
		// Saved and read again.
		HitSettings again = new HitSettings();
		again.read(s.write());
		check(h, near(GunTuner.of(two, again).settle, 0.9) && near(GunTuner.of(two, again).rpm_max, 300), "the file lost a number");
		GunBench.apply(two, s, true, "reset", "");
		check(h, near(GunTuner.of(two, s).settle, Guns.byId(Guns.M1911).settle) && s.feel(Guns.M1911).isEmpty(), "reset for all left something");
		h.succeed();
	}

	@GameTest
	public void bench_presets_keep_parts_and_numbers(GameTestHelper h) {
		HitSettings s = new HitSettings();
		ItemStack one = Guns.stack("an94"), two = Guns.stack("an94"), other = Guns.stack("deagle");
		GunBench.apply(one, s, true, "part:muzzle", "silencer1");
		GunBench.apply(one, s, true, "part:mag", "mag_drum");
		GunBench.apply(one, s, true, "num:kick", "0.7");
		GunBench.apply(one, s, true, "num:rpm", "900");
		check(h, GunBench.apply(one, s, true, "save", " Quiet drum ") == GunBench.Did.SETTINGS && s.presets("an94").containsKey("Quiet drum"), "the preset was not saved");
		HitSettings again = new HitSettings();
		again.read(s.write());
		GunSpec want = GunTuner.of(one, s);
		again.resetFeel("an94");
		check(h, GunBench.apply(two, again, false, "load", "Quiet drum") == GunBench.Did.GUN, "it does not load after the file was read again");
		GunSpec got = GunTuner.of(two, again);
		for (GunNum n : GunNum.values()) check(h, near(n.get(want), n.get(got)), "the preset lost " + n.key + ": " + n.get(got) + " for " + n.get(want));
		check(h, got.sound.equals("silenced_heavy") && two.get(ModComponents.ROUNDS) == 90, "the can or the drum is not on it: " + got.sound + " " + two.get(ModComponents.ROUNDS));
		check(h, GunBuild.of(two).name().equals("Quiet drum"), "it does not know its name");
		check(h, GunBench.apply(other, again, true, "load", "Quiet drum") == GunBench.Did.NOTHING, "another gun took it");
		GunBuild b = GunBuild.of(two);
		check(h, GunBuild.CODEC.parse(JsonOps.INSTANCE, GunBuild.CODEC.encodeStart(JsonOps.INSTANCE, b).getOrThrow()).getOrThrow().equals(b), "a saved gun comes back different");
		GunBench.apply(one, again, true, "delete", "Quiet drum");
		check(h, again.presets("an94").isEmpty(), "it was not thrown away");
		h.succeed();
	}

	@GameTest
	public void bench_refuses_what_it_should(GameTestHelper h) {
		HitSettings s = new HitSettings();
		ItemStack g = Guns.stack(Guns.M1911);
		check(h, GunBench.apply(g, s, false, "num:damage", "900") == GunBench.Did.NOTHING && GunBench.apply(g, s, false, "alone", "true") == GunBench.Did.NOTHING, "anyone may change numbers");
		check(h, GunBench.apply(g, s, false, "part:sight", "sight1") == GunBench.Did.GUN, "not everyone may change parts");
		check(h, GunBench.apply(g, s, true, "part:sight", "scope_big") == GunBench.Did.NOTHING && GunBench.apply(g, s, true, "part:muzzle", "mag3") == GunBench.Did.NOTHING
				&& GunBench.apply(g, s, true, "part:stock", "off") == GunBench.Did.NOTHING, "a part went where it does not fit");
		check(h, GunBench.apply(g, s, true, "num:kick", "NaN") == GunBench.Did.NOTHING && GunBench.apply(g, s, true, "num:kick", "x") == GunBench.Did.NOTHING, "it took no number for a number");
		GunBench.apply(g, s, true, "num:kick", "99999");
		check(h, GunTuner.of(g, s).kick_deg <= GunNum.KICK.most, "a kick without end");
		check(h, GunBench.apply(ItemStack.EMPTY, s, true, "num:kick", "1") == GunBench.Did.NOTHING, "it changed thin air");
		GunBench.apply(Guns.stack("awm"), s, true, "num:mode", "2");
		check(h, GunTuner.of(Guns.stack("awm"), s).mode == HitSettings.SINGLE, "a bolt gun fires by itself");
		h.succeed();
	}

	@GameTest
	public void bench_rounds_stray_as_far_as_they_may(GameTestHelper h) {
		RandomSource r = RandomSource.create(7);
		Vec3 d = new Vec3(0.3, -0.2, 0.9).normalize();
		for (double most : new double[] {0.1, 1, 4}) {
			double far = 0;
			for (int i = 0; i < 3000; i++) far = Math.max(far, Math.toDegrees(Math.acos(Math.min(1, Ballistics.stray(r, d, most).dot(d)))));
			check(h, far <= most * 1.001 && far > most * 0.95, "at " + most + " degrees it went " + far);
		}
		check(h, Ballistics.stray(r, d, 0).equals(d), "without spread it strays");
		HitSettings s = new HitSettings();
		check(h, gun("an94", GunBuild.NONE.with("laser", "laser2"), s).spread_hip < gun("an94", GunBuild.NONE, s).spread_hip * 0.55, "a laser does not help from the hip");
		h.succeed();
	}

	/* ---------------- in the world ---------------- */

	private static synchronized BlockPos ground(GameTestHelper h) {
		BlockPos o = new BlockPos(-26008 - 208 * made++, 180, -24008);
		ServerLevel level = h.getLevel();
		for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-9, 0, -28), o.offset(9, 6, 28))) if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		level.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(30)).forEach(e -> e.discard());
		for (int x = -8; x <= 8; x++) for (int z = -3; z <= 3; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		return o.above();
	}

	private static void ready(GameTestHelper h, BlockPos o, Runnable test) {
		int[] t = {0};
		h.onEachTick(() -> {
			if (t[0] < 0) return;
			boolean up = true;
			for (int z = -32; z <= 32; z += 16) up &= h.getLevel().isPositionEntityTicking(o.offset(0, 0, z));
			if (up && ++t[0] > 3) {
				t[0] = -1;
				// What an earlier run dropped here only shows once the chunks tick.
				h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(30)).forEach(e -> e.discard());
				test.run();
			}
		});
	}

	private static ServerPlayer player(GameTestHelper h, BlockPos at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.CREATIVE);
		p.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
		return p;
	}

	/** A bench whose front looks south, its left half at {@code o}. */
	private static GunBenchBlockEntity bench(GameTestHelper h, BlockPos o) {
		ServerLevel level = h.getLevel();
		var s = ModRegistry.GUN_BENCH.defaultBlockState().setValue(GunBenchBlock.FACING, Direction.SOUTH);
		level.setBlock(o, s, 2);
		level.setBlock(o.relative(GunBenchBlock.toOther(s)), s.setValue(GunBenchBlock.MAIN, false), 3);
		return (GunBenchBlockEntity) level.getBlockEntity(o);
	}

	@GameTest(maxTicks = 300)
	public void bench_holds_a_gun_and_gives_it_back(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerLevel level = h.getLevel();
			GunBenchBlockEntity b = bench(h, o);
			ServerPlayer p = player(h, o.offset(0, 0, 2));
			b.put(Guns.stack("awm"));
			BenchNet.act(p, new BenchNet.Act(o, false, "part:muzzle", "off"));
			BenchNet.act(p, new BenchNet.Act(o, false, "part:light", "light2"));
			check(h, GunTuner.of(b.gun()).sound.equals("sniper") && GunTuner.of(b.gun()).light_reach == 40, "the gun on the bench did not change");
			p.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("deagle"));
			BenchNet.act(p, new BenchNet.Act(o, false, "take", ""));
			check(h, Guns.of(p.getMainHandItem()).id.equals("awm") && Guns.of(b.gun()).id.equals("deagle"), "the guns did not change places");
			BenchNet.act(p, new BenchNet.Act(BlockPos.ZERO, true, "part:sight", "sight3"));
			check(h, GunBuild.of(p.getMainHandItem()).parts().get("sight").equals("sight3"), "the gun in hand did not change");
			// Breaking the half without the gun takes both and drops it.
			level.destroyBlock(o.relative(Direction.EAST), false);
			h.runAfterDelay(3, () -> {
				check(h, level.getBlockState(o).isAir(), "half a bench stands");
				check(h, level.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(3)).stream().anyMatch(i -> Guns.of(i.getItem()) != null), "the gun is gone with the bench");
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 300)
	public void bench_broken_in_creative_drops_only_the_gun(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			bench(h, o).put(Guns.stack("awm"));
			ServerPlayer p = player(h, o.offset(0, 0, 2));
			p.gameMode.destroyBlock(o.relative(Direction.EAST));
			h.runAfterDelay(3, () -> {
				List<ItemEntity> on = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(3));
				check(h, h.getLevel().getBlockState(o).isAir() && h.getLevel().getBlockState(o.relative(Direction.EAST)).isAir(), "half a bench stands");
				check(h, on.size() == 1 && Guns.of(on.get(0).getItem()) != null, "it dropped " + on.stream().map(i -> i.getItem().toString()).toList());
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 400)
	public void bench_lane_stands_and_goes(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerLevel level = h.getLevel();
			GunBenchBlockEntity b = bench(h, o);
			ServerPlayer p = player(h, o.offset(0, 0, 2));
			b.put(Guns.stack(Guns.M1911));
			BenchNet.act(p, new BenchNet.Act(o, false, "shoot", ""));
			check(h, b.hasLane() && Guns.of(p.getMainHandItem()) != null, "no lane or no gun");
			Vec3 line = FiringLane.stand(b);
			check(h, p.position().distanceTo(line) < 0.1 && p.getDirection() == Direction.NORTH, "he stands at " + p.position() + " looking " + p.getDirection());
			for (int i = 0; i < 3; i++) {
				BlockPos t = FiringLane.target(b, i);
				check(h, level.getBlockState(t).is(ModRegistry.SHOOTING_TARGET), "no target " + i);
				Vec3 eye = p.getEyePosition(), middle = Vec3.atCenterOf(t);
				check(h, Math.abs(Math.abs(middle.z - line.z) - FiringLane.TARGETS[i][0]) < 0.01, "target " + i + " stands " + (middle.z - line.z) + " off");
				GunSpec laser = Guns.byId("awm").copy();
				laser.drop = 0;
				laser.speed = 1200;
				Ballistics.fire(level, p, laser, false, 1, eye, middle.add(0, 0, 0.5).subtract(eye));
				check(h, level.getBlockState(t).getValue(TargetBlock.LIT), "target " + i + " did not notice a round in its middle");
			}
			BlockPos t = FiringLane.target(b, 0);
			var s = level.getBlockState(t);
			check(h, TargetBlock.ring(s, t, Vec3.atCenterOf(t).add(0, 0, 0.5)) == 10 && TargetBlock.ring(s, t, Vec3.atCenterOf(t).add(0.32, 0, 0.5)) == 4 && TargetBlock.ring(s, t, Vec3.atCenterOf(t).add(0.49, 0.49, 0.5)) == 1, "the rings are wrong");
			h.runAfterDelay(12, () -> {
				check(h, !level.getBlockState(t).getValue(TargetBlock.LIT), "a target stays lit");
				BenchNet.act(p, new BenchNet.Act(o, false, "lane", ""));
				int left = 0;
				for (BlockPos q : BlockPos.betweenClosed(o.offset(-9, -1, -27), o.offset(9, 5, -4))) if (!level.getBlockState(q).isAir()) left++;
				check(h, !b.hasLane() && left == 0, left + " blocks of the lane stay");
				// Both sides blocked: it says no and touches nothing.
				for (int x : new int[] {-4, 5}) level.setBlock(o.offset(x, 1, -8), Blocks.OBSIDIAN.defaultBlockState(), 2);
				check(h, !FiringLane.build(level, b) && !b.hasLane(), "it built through a wall");
				h.succeed();
			});
		});
	}

	/** Shots out of a gun held down for {@code ticks}. */
	@GameTest(maxTicks = 400)
	public void bench_rate_and_magazine_are_real(GameTestHelper h) {
		BlockPos o = ground(h);
		ready(h, o, () -> {
			ServerPlayer p = player(h, o.offset(0, 0, 2));
			p.setXRot(-40);
			ItemStack g = Guns.stack(Guns.M1911);
			HitSettings s = HitSettings.SERVER;
			GunBench.apply(g, s, true, "alone", "true");
			GunBench.apply(g, s, true, "num:rpm", "600");
			GunBench.apply(g, s, true, "num:mode", "2");
			GunBench.apply(g, s, true, "part:mag", "mag3");
			p.setItemInHand(InteractionHand.MAIN_HAND, g);
			int full = p.getMainHandItem().get(ModComponents.ROUNDS);
			check(h, full == 40, "the drum holds " + full);
			double rate = GunTuner.of(g, s).rpm_max;
			ZombieGun.input(p, ZombieGun.DOWN);
			h.runAfterDelay(40, () -> {
				ZombieGun.input(p, ZombieGun.UP);
				int shot = full - p.getMainHandItem().get(ModComponents.ROUNDS);
				check(h, Math.abs(shot - 40 * rate / 1200) <= 2, shot + " rounds in two seconds at " + rate + " a minute");
				ZombieGun.reloadHeld(p);
				int slow = p.getMainHandItem().get(ModComponents.GUN_ANIM).ticks();
				ItemStack quick = Guns.stack(Guns.M1911);
				GunBench.apply(quick, s, true, "part:mag", "mag1");
				quick.set(ModComponents.ROUNDS, 3);
				ServerPlayer q = player(h, o.offset(3, 0, 2));
				q.setItemInHand(InteractionHand.MAIN_HAND, quick);
				ZombieGun.reloadHeld(q);
				int fast = quick.get(ModComponents.GUN_ANIM).ticks();
				check(h, fast > 0 && slow > fast * 1.9, "a drum reloads in " + slow + " ticks, a light magazine in " + fast);
				h.succeed();
			});
		});
	}

	@GameTest
	public void bench_build_survives_the_item(GameTestHelper h) {
		ItemStack g = Guns.stack("five_seven");
		new GunBuild(Map.of("sight", "sight3", "stock", "stock_heavy"), true, Map.of("kick", 1.5, "spread_aim", 0.02), "Far", true).put(g);
		var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
		ItemStack back = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, g).getOrThrow()).getOrThrow();
		check(h, ItemStack.isSameItemSameComponents(g, back) && GunBuild.of(back).name().equals("Far"), "a gun in a chest forgets what it is");
		h.succeed();
	}
}
