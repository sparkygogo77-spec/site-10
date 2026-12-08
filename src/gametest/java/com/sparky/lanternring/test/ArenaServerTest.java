package com.sparky.lanternring.test;

import com.sparky.lanternring.web.WebRope;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** ARENA2: the T-rex arena carves the same from one seed twice, and its anchors are within the web rope's reach. */
public class ArenaServerTest {
	@GameTest
	public void fossilCanyonSeededAndInReach(GameTestHelper h) {
		List<String> fail = ArenaChecks.run(WebRope.RANGE);
		h.assertTrue(fail.isEmpty(), "Fossil canyon: " + String.join("; ", fail));
		h.succeed();
	}
}
