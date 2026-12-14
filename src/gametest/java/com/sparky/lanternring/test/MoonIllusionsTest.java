package com.sparky.lanternring.test;

import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonSettings;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The same trip with one illusion at a time, photographed at the same moments, to see which makes space feel biggest. */
public class MoonIllusionsTest implements FabricClientGameTest {
	private static final double[] BACK = {0.30, 0.36}, AHEAD = {0.42, 0.50, 0.60, 0.68};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("time set 3000");
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(6);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			String[] takes = {"none", "shrink", "zoom", "layers", "dust"};
			Map<String, MoonSettings.Value> all = Map.of("shrink", MoonSettings.SHRINK, "zoom", MoonSettings.ZOOM, "layers", MoonSettings.LAYERS, "dust", MoonSettings.DUST);
			for (String take : takes) {
				world.getServer().runOnServer(server -> MoonSettings.TRIP.set(30));
				all.forEach((k, v) -> v.set(k.equals(take) ? 1 : 0));
				world.getServer().runCommand("execute in minecraft:overworld run tp Player0 100 345 100 0 0");
				world.getServer().runOnServer(server -> {
					var me = server.getPlayerList().getPlayers().getFirst();
					me.getAbilities().flying = true;
					me.onUpdateAbilities();
				});
				ctx.waitFor(mc -> MoonClient.flying(), 400);
				for (double at : BACK) shot(ctx, take, at, 180);
				for (double at : AHEAD) {
					// Pushing sideways all the way: what slides, and what never does?
					if (at == AHEAD[0]) ctx.getInput().holdKey(o -> o.keyRight);
					shot(ctx, take, at, 0);
				}
				ctx.getInput().releaseKey(o -> o.keyRight);
				ctx.waitFor(mc -> !MoonClient.flying(), 1200);
			}
			MoonSettings.ALL.values().forEach(v -> v.set(v.start));
		}
	}

	private static void shot(ClientGameTestContext ctx, String take, double at, float yaw) {
		ctx.waitFor(mc -> MoonClient.progress() >= at - 0.01, 1200);
		ctx.getInput().lookAt(yaw, 0);
		ctx.waitFor(mc -> MoonClient.progress() >= at, 1200);
		ctx.takeScreenshot("illusion_" + take + "_" + Math.round(at * 100));
	}
}
