package com.sparky.lanternring.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * 🧟 ZOMBIEMOD: the 15 zombies scenario tests (handovers/open/zombies.md § 4 Layer B), the same files J watches with
 * /lrtest and the Builder's Test box replays, run headless on the server here. Each test plays on its own zombies game.
 */
public class ZombiesGameTest {
	@GameTest(maxTicks = 340)
	public void zmBarricade(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_barricade");
	}

	@GameTest(maxTicks = 240)
	public void zmCrowd(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_crowd");
	}

	@GameTest(maxTicks = 210)
	public void zmDown(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_down");
	}

	@GameTest(maxTicks = 70)
	public void zmDrops(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_drops");
	}

	@GameTest(maxTicks = 72)
	public void zmFalloff(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_falloff");
	}

	@GameTest(maxTicks = 80)
	public void zmHeard(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_heard");
	}

	@GameTest(maxTicks = 170)
	public void zmLegsOff(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_legs_off");
	}

	@GameTest(maxTicks = 500)
	public void zmNextRound(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_next_round");
	}

	@GameTest(maxTicks = 80)
	public void zmPoints(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_points");
	}

	@GameTest(maxTicks = 130)
	public void zmReloadEmpty(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_reload_empty");
	}

	@GameTest(maxTicks = 300)
	public void zmRound1(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_round1");
	}

	@GameTest(maxTicks = 90)
	public void zmShotsR5(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_shots_r5");
	}

	@GameTest(maxTicks = 120)
	public void zmSpeedMixR1(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_speed_mix_r1");
	}

	@GameTest(maxTicks = 110)
	public void zmSpeedMixR15(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_speed_mix_r15");
	}

	@GameTest(maxTicks = 320)
	public void zmSprinterFirst(GameTestHelper h) {
		LiveScriptGameTest.play(h, "zm_sprinter_first");
	}
}
