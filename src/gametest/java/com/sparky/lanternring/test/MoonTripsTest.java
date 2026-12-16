package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonPath;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonWorld;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Twenty trips to the moon in the real game, some with the landing spots built over: never a loading screen, always
 * down inside the landing ground, never inside a block. Then home.
 */
public class MoonTripsTest implements FabricClientGameTest {
	private static volatile int loading;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof LevelLoadingScreen && MoonClient.flying()) loading++;
		});
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("777");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runOnServer(server -> MoonSettings.TRIP.set(30));
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(6);
				mc.options.broadcastOptions();
			});
			world.getServer().runCommand("tick rate 60");
			List<BlockPos> landed = new ArrayList<>();
			for (int i = 0; i < 20; i++) {
				int x = i * 61 - 500, z = 300 - i * 47;
				world.getServer().runCommand("execute in minecraft:overworld run tp @p " + x + " 345 " + z + " " + i * 40 + " -20");
				up(world);
				trip(ctx, true);
				landed.add(land(world, true));
				// Build over where he came down, every other time: the next one must not end inside it.
				if (i % 2 == 0) world.getServer().runCommand("execute in lanternring:moon run fill ~-1 ~ ~-1 ~1 ~5 ~1 stone".replace("~-1 ~ ~-1", p(landed.getLast(), -1, 0)).replace("~1 ~5 ~1", p(landed.getLast(), 1, 5)));
			}
			LanternRing.LOGGER.info("MOON 20 trips landed at {}", landed);
			world.getServer().runCommand("execute in lanternring:moon run tp @p 30 280 30");
			up(world);
			trip(ctx, false);
			BlockPos home = land(world, false);
			double off = Math.hypot(home.getX() - (19 * 61 - 500), home.getZ() - (300 - 19 * 47));
			LanternRing.LOGGER.info("MOON home at {}, {} blocks from where he left", home, Math.round(off));
			if (off > 45) throw new AssertionError("came home " + off + " blocks away");

		}
		MoonSettings.TRIP.set(MoonSettings.TRIP.start);
	}

	private static String p(BlockPos b, int side, int up) {
		return (b.getX() + side) + " " + (b.getY() + up) + " " + (b.getZ() + side);
	}

	static void up(TestSingleplayerContext world) {
		world.getServer().runOnServer(server -> {
			ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
			me.getAbilities().flying = true;
			me.onUpdateAbilities();
		});
	}

	private static void trip(ClientGameTestContext ctx, boolean out) {
		ctx.waitFor(mc -> MoonClient.flying(), 400);
		ctx.waitFor(mc -> !MoonClient.flying(), 4000);
		ctx.waitTicks(8);
		boolean moon = ctx.computeOnClient(mc -> MoonWorld.is(mc.level));
		if (moon != out) throw new AssertionError("the trip ended in the wrong world");
		if (loading > 0) throw new AssertionError("a loading screen was shown");
	}

	/** Where he stands, checked: in the landing ground, on something solid, in nothing. */
	static BlockPos land(TestSingleplayerContext world, boolean moon) {
		return world.getServer().computeOnServer(server -> {
			ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
			BlockPos at = me.blockPosition();
			if (!me.level().noCollision(me, me.getBoundingBox().deflate(0.01))) throw new AssertionError("landed inside a block at " + at);
			if (!me.isAlive() || me.getHealth() < me.getMaxHealth()) throw new AssertionError("the landing hurt: " + me.getHealth());
			if (moon) {
				double half = MoonSettings.GROUND.get() * 8;
				if (Math.abs(me.getX()) > half || Math.abs(me.getZ()) > half) throw new AssertionError("landed outside the landing ground at " + at);
				if (me.level().getBlockState(at.below()).isAir() && me.level().getBlockState(at).isAir()) throw new AssertionError("left hanging at " + at);
				if (MoonPath.spots((int) MoonSettings.GROUND.get()) < 8) throw new AssertionError("too few spots");
			} else if (me.level().dimension() != Level.OVERWORLD) {
				throw new AssertionError("not home");
			}
			return at;
		});
	}
}
