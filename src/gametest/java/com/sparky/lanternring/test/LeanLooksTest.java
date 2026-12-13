package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.mob.MammothRenderer;
import com.sparky.lanternring.mob.ModMobs;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * JARLEAN: the same still pictures of the mammoth (its full model where tests carry one, and the lightened one) and of
 * every lantern block, to compare dot by dot: lean_* in the screenshots folder.
 */
public class LeanLooksTest implements FabricClientGameTest {
	private static final int[] AWAY = {7, 14, 28, 56};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode spectator @a", "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
					"time set 4000", "weather clear")) server.runCommand(c);
			ctx.waitTicks(60);
			BlockPos o = ctx.computeOnClient(mc -> mc.player.blockPosition());
			int x = o.getX(), y = o.getY(), z = o.getZ();
			server.runCommand("fill " + (x - 12) + " " + y + " " + (z - 2) + " " + (x + 12) + " " + (y + 9) + " " + (z + 60) + " air");
			server.runCommand("fill " + (x - 12) + " " + (y - 1) + " " + (z - 2) + " " + (x + 12) + " " + (y - 1) + " " + (z + 60) + " smooth_stone");
			ctx.getInput().pressKey(options -> options.keyToggleGui);
			server.runCommand("summon lanternring:mammoth " + x + " " + y + " " + (z + 58) + " {NoAI:1b,Rotation:[215f,0f]}");
			server.runOnServer(s -> s.getAllLevels().forEach(level -> level.getAllEntities().forEach(e -> {
				if (e.getType() == ModMobs.MAMMOTH) {
					e.setYRot(215f);
					e.setYHeadRot(215f);
					e.setYBodyRot(215f);
				}
			})));
			ctx.waitTicks(20);
			server.runCommand("tick freeze");
			boolean full = LeanLooksTest.class.getResource("/assets/lanternring/lmob/mammoth_t1_orig.lmob") != null;
			for (int away : AWAY) {
				server.runCommand("tp @p " + x + " " + (y + 1.5) + " " + (z + 58 - away) + " 0 0");
				ctx.waitTicks(25);
				for (String kind : full ? new String[] {"_orig", ""} : new String[] {""}) {
					ctx.runOnClient(mc -> MammothRenderer.load(kind, 1 / 2.6f, 1.12f, 0.97f, 0.82f, 1.05f, 6));
					ctx.waitTicks(3);
					ctx.takeScreenshot("lean_mammoth_" + away + (kind.isEmpty() ? "_light" : "_full"));
				}
			}
			server.runCommand("tick unfreeze");
			server.runOnServer(s -> s.getAllLevels().forEach(level -> {
				List<net.minecraft.world.entity.Entity> gone = new java.util.ArrayList<>();
				level.getAllEntities().forEach(e -> {
					if (e.getType() == ModMobs.MAMMOTH) gone.add(e);
				});
				gone.forEach(net.minecraft.world.entity.Entity::discard);
			}));
			// Every state of the lantern block, eight to a row.
			var states = BuiltInRegistries.BLOCK.getValue(LanternRing.id("power_battery")).getStateDefinition().getPossibleStates();
			server.runOnServer(s -> {
				for (int i = 0; i < states.size(); i++) s.overworld().setBlock(new BlockPos(x - 8 + i % 8 * 2, y + i / 8 % 3 * 2, z + 10 + i / 24 * 12), states.get(i), 18);
			});
			for (int page = 0; page * 24 < states.size(); page++) {
				server.runCommand("tp @p " + (x - 1) + " " + (y + 1) + " " + (z + 3.5 + page * 12) + " 0 0");
				ctx.waitTicks(30);
				ctx.takeScreenshot("lean_lanterns_" + page);
				server.runCommand("tp @p " + (x - 9) + " " + (y + 6) + " " + (z + 5 + page * 12) + " -40 35");
				ctx.waitTicks(30);
				ctx.takeScreenshot("lean_lanterns_" + page + "_above");
			}
		}
	}
}
