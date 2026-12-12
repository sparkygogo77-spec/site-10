package com.sparky.lanternring.test;

import com.sparky.lanternring.FormOrder;
import com.sparky.lanternring.feel.FeelMath;
import com.sparky.lanternring.feel.FeelTable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;

/** 💚 GREENPOWER without a window: constructs form from random points that connect, and every power is felt by distance. */
public class GreenPowerServerTest {
	/** Every block once, started in several places, and nearly every later block touching one that is already there. */
	@GameTest
	public void formsFromPointsThatConnect(GameTestHelper h) {
		List<BlockPos> wall = new ArrayList<>();
		for (int x = 0; x < 20; x++) for (int y = 0; y < 20; y++) wall.add(new BlockPos(x, y, 0));
		wall.add(new BlockPos(60, 5, 0));
		List<BlockPos> order = FormOrder.fromPoints(wall, BlockPos::asLong, RandomSource.create(7));
		h.assertTrue(order.size() == wall.size() && new HashSet<>(order).size() == wall.size(), "every block forms once: " + order.size());
		HashSet<BlockPos> up = new HashSet<>();
		int alone = 0, high = 0;
		for (int i = 0; i < order.size(); i++) {
			BlockPos p = order.get(i);
			boolean touches = false;
			for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, -1, 0), p.offset(1, 1, 0))) touches |= !n.equals(p) && up.contains(n.immutable());
			if (!touches) alone++;
			if (i < 100 && p.getY() >= 10) high++;
			up.add(p);
		}
		h.assertTrue(alone >= 2 && alone <= FormOrder.points(wall.size()) + 1, "starts at a few points, not one and not everywhere: " + alone);
		h.assertTrue(high > 0, "never bottom up: some of the first quarter is in the top half");
		h.succeed();
	}

	/** A blow is full at the spot, gone at its reach, and every power has a line. */
	@GameTest
	public void blowsFallOffWithDistance(GameTestHelper h) {
		h.assertTrue(FeelMath.nearness(0, 20) == 1f && FeelMath.nearness(20, 20) == 0f && FeelMath.nearness(5, 0) == 0f, "ends");
		float last = 2;
		for (int d = 0; d <= 20; d++) {
			float v = FeelMath.nearness(d, 20);
			h.assertTrue(v <= last, "never stronger further off at " + d);
			last = v;
		}
		FeelTable t = FeelTable.builtIn();
		for (String kind : List.of("wall_rise", "bridge_lay", "dome_raise", "shield_block", "blast_launch", "beam_blast", "shockwave", "anvil_land", "deluge_burst",
				"portal_pass", "golem_call", "blackhole_end", "build_set", "ally_form", "hammer_smash", "saw_cut", "tools_take", "lasso_throw")) {
			h.assertTrue(t.event(kind) != null, "feel.json has a line for " + kind);
		}
		h.succeed();
	}
}
