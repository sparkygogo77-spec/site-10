package com.sparky.lanternring.test;

import com.sparky.lanternring.testview.LiveTests;
import com.sparky.lanternring.testview.ScriptRunner;
import com.sparky.lanternring.testview.TestScript;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * TESTVIEW: the live test files ({@code data/lanternring/livetests/*.json}) run headless here, the same files J
 * watches with /lrtest in his own world: one source, two ways to run it. No window.
 */
public class LiveScriptGameTest {
	/** A gametest's own space as a stage: its corner is the test's corner, the body a mock player. */
	private static final class GameTestStage implements ScriptRunner.Stage {
		private final GameTestHelper h;
		private ServerPlayer body;
		private static int made;
		/** This scene's own corner of the world. */
		private final Vec3 at;

		GameTestStage(GameTestHelper h, boolean apart) {
			this.h = h;
			if (!apart) {
				at = null;
				return;
			}
			at = new Vec3(-6400, h.absoluteVec(Vec3.ZERO).y, 4000 + 96 * made++);
			chunks((x, z) -> {
				h.getLevel().setChunkForced(x, z, true);
				h.getLevel().getChunk(x, z);
				return true;
			});
			// The test world is kept from run to run: an older run's walls may stand here.
			net.minecraft.core.BlockPos from = net.minecraft.core.BlockPos.containing(at);
			for (var p : net.minecraft.core.BlockPos.betweenClosed(from.offset(-6, 38, -6), from.offset(72, 52, 16)))
				if (!h.getLevel().getBlockState(p).isAir()) h.getLevel().setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
		}

		private boolean chunks(java.util.function.BiPredicate<Integer, Integer> each) {
			int cx = (int) at.x >> 4, cz = (int) at.z >> 4;
			boolean all = true;
			for (int x = cx - 2; x <= cx + 5; x++) for (int z = cz - 2; z <= cz + 2; z++) all &= each.test(x, z);
			return all;
		}

		/** Does every chunk of the scene run its mobs yet? */
		boolean ready() {
			return chunks((x, z) -> h.getLevel().isPositionEntityTicking(new net.minecraft.core.BlockPos(x * 16 + 8, 64, z * 16 + 8)));
		}

		@Override
		public ServerLevel level() {
			return h.getLevel();
		}

		@Override
		public Vec3 abs(Vec3 rel) {
			return at == null ? h.absoluteVec(rel) : at.add(rel);
		}

		@Override
		public Vec3 rel(Vec3 abs) {
			return at == null ? h.relativeVec(abs) : abs.subtract(at);
		}

		@Override
		public ServerPlayer standIn() {
			if (body == null) body = h.makeMockServerPlayerInLevel();
			return body;
		}
	}

	/** Plays the file tick by tick on the server's own clock and passes or fails with the runner's words. */
	static void play(GameTestHelper h, String name) {
		TestScript script = LiveTests.fromJar(name);
		GameTestStage stage = new GameTestStage(h, name.startsWith("zm_") || name.equals("egg_mob_walk")); // MODMERGE: the mobs of the test next door drew the cat off
		ScriptRunner run = new ScriptRunner(script, stage);
		if (!run.build()) {
			h.fail(name + " could not be built: " + run.why());
			return;
		}
		// 🧟 ZOMBIEFINISH: scenes are up to 64 blocks long and the test grid only 15 wide: side by side, one test's walls stood in
		// another's lane, and a far chunk that did not tick yet left its mob frozen. So each zombies scene has ground of its own, and its
		// clock starts once every chunk of it runs.
		// The others stay where they were, tick for tick (the web and lasso tests share counters and are timed round each other).
		if (stage.at == null) {
			for (int t = 1; t <= script.ticks; t++) {
				int tick = t;
				h.runAtTickTime(tick, () -> tick(h, name, script, run, tick));
			}
			return;
		}
		int[] t = {0};
		h.onEachTick(() -> {
			if (run.finished() || t[0] == 0 && !stage.ready()) return;
			if (t[0] == 0) {
				// On its mark again: the server may move a new player while the ground round it still loads.
				Vec3 on = stage.abs(new Vec3(script.standIn[0], script.standIn[1], script.standIn[2]));
				stage.standIn().snapTo(on.x, on.y, on.z, script.yaw, script.pitch);
				stage.standIn().setYHeadRot(script.yaw);
			}
			int tick = ++t[0];
			if (tick <= script.ticks) tick(h, name, script, run, tick);
		});
	}

	private static void tick(GameTestHelper h, String name, TestScript script, ScriptRunner run, int tick) {
		run.tick(tick);
		if (!run.finished()) return;
		for (String n : run.notes()) System.out.println("[LiveScriptGameTest] " + name + " " + n);
		LiveTests.write(script, run.passed(), run.why(), run.lastTick(), run.notes(), "gametest");
		if (run.passed()) h.succeed();
		else h.fail(name + " " + run.why());
	}

	@GameTest(maxTicks = 60)
	public void slideStairs(GameTestHelper h) {
		play(h, "slide_stairs");
	}

	// Waits for WebGrabGameTest's cow throw to land first: the throw counters (WebGrab.lastThrowSpeed, throwsLanded) are shared.
	@GameTest(maxTicks = 100, setupTicks = 120)
	public void webSwingCow(GameTestHelper h) {
		play(h, "web_swing_cow");
	}

	@GameTest(maxTicks = 140)
	public void eggMobWalk(GameTestHelper h) {
		play(h, "egg_mob_walk");
	}

	// WEB6: the web-shooter's words (shoot, drop, slam, glob) from the same files J watches with /lrtest.
	@GameTest(maxTicks = 60)
	public void webLineStick(GameTestHelper h) {
		play(h, "web_line_stick");
	}

	@GameTest(maxTicks = 60)
	public void webSlamFall(GameTestHelper h) {
		play(h, "web_slam_fall");
	}

	@GameTest(maxTicks = 50)
	public void webGlobZombie(GameTestHelper h) {
		play(h, "web_glob_zombie");
	}
}
