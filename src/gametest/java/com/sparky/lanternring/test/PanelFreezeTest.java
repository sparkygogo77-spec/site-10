package com.sparky.lanternring.test;

import com.sparky.lanternring.client.FreezeCam;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Freeze stops the integrated server's world ticks (game time stands still), and thawing starts them again. */
public class PanelFreezeTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			ctx.waitTicks(20);
			boolean stopped = ctx.computeOnClient(FreezeCam::freeze);
			if (!stopped) throw new AssertionError("freeze did not stop the world");
			ctx.waitTicks(4);
			long frozenAt = world.getServer().computeOnServer(s -> s.overworld().getGameTime());
			ctx.waitTicks(40);
			long later = world.getServer().computeOnServer(s -> s.overworld().getGameTime());
			if (later != frozenAt) throw new AssertionError("the world ticked while frozen: " + frozenAt + " -> " + later);
			ctx.runOnClient(FreezeCam::thaw);
			ctx.waitTicks(40);
			long after = world.getServer().computeOnServer(s -> s.overworld().getGameTime());
			if (after <= later) throw new AssertionError("the world did not tick again after thawing");
		}
	}
}
