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

		GameTestStage(GameTestHelper h) {
			this.h = h;
		}

		@Override
		public ServerLevel level() {
			return h.getLevel();
		}

		@Override
		public Vec3 abs(Vec3 rel) {
			return h.absoluteVec(rel);
		}

		@Override
		public Vec3 rel(Vec3 abs) {
			return h.relativeVec(abs);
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
		ScriptRunner run = new ScriptRunner(script, new GameTestStage(h));
		if (!run.build()) {
			h.fail(name + " could not be built: " + run.why());
			return;
		}
		for (int t = 1; t <= script.ticks; t++) {
			int tick = t;
			h.runAtTickTime(tick, () -> {
				run.tick(tick);
				if (run.finished()) {
					for (String n : run.notes()) System.out.println("[LiveScriptGameTest] " + name + " " + n);
					LiveTests.write(script, run.passed(), run.why(), run.lastTick(), run.notes(), "gametest");
					if (run.passed()) h.succeed();
					else h.fail(name + " " + run.why());
				}
			});
		}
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
