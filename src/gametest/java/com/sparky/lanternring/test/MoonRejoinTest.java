package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonWorld;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.LevelLoadingScreen;

/**
 * Quitting in the void and coming back: the trip goes on from there and ends on the landing ground. The only loading
 * screen is the one every world opens with. Then an old world, copied from {@code moon-old-world} beside the game
 * folder if it is there.
 */
public class MoonRejoinTest implements FabricClientGameTest {
	private static volatile int loading;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof LevelLoadingScreen)) return;
			loading++;
			if (MoonClient.flying()) throw new AssertionError("a loading screen during a trip, or a trip remembered from the last world");
			LanternRing.LOGGER.info("MOON loading screen, trip at {}, player there for {} ticks", MoonClient.progress(), mc.player == null ? -1 : mc.player.tickCount);
		});
		TestWorldSave save;
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("777");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runOnServer(server -> MoonSettings.TRIP.set(30));
			loading = 0;
			world.getServer().runCommand("tp @p 0 345 0");
			MoonTripsTest.up(world);
			ctx.waitFor(mc -> MoonClient.progress() > 0.6, 4000);
			if (loading > 0) throw new AssertionError("a loading screen was shown on the way out");
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			ctx.waitFor(mc -> MoonClient.flying() && mc.gui.screen() == null, 400);
			double p = ctx.computeOnClient(mc -> MoonClient.progress());
			LanternRing.LOGGER.info("MOON back in the void at {}", p);
			if (p < 0.5) throw new AssertionError("the trip started over: " + p);
			loading = 0;   // opening a world shows one; the rest of the trip must not
			ctx.waitFor(mc -> !MoonClient.flying(), 2000);
			ctx.waitTicks(5);
			MoonTripsTest.land(world, true);
			if (loading > 0) throw new AssertionError("a loading screen was shown after he was back in the void");
		}
		old(ctx);
		MoonSettings.TRIP.set(MoonSettings.TRIP.start);
	}

	/** One of his own worlds from before the moon: opens without a warning, has the moon, keeps its place. */
	private static void old(ClientGameTestContext ctx) {
		Path game = FabricLoader.getInstance().getGameDir(), from = game.resolveSibling("moon-old-world"), to = game.resolve("saves/moon-old-world");
		if (!Files.isDirectory(from)) {
			LanternRing.LOGGER.info("MOON no old world to open at {}", from);
			return;
		}
		try (var files = Files.walk(from)) {
			for (Path f : files.toList()) {
				Path t = to.resolve(from.relativize(f).toString());
				if (Files.isDirectory(f)) Files.createDirectories(t);
				else if (!f.getFileName().toString().equals("session.lock")) Files.copy(f, t, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		}
		List<String> asked = new ArrayList<>();
		ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> asked.add(screen.getClass().getSimpleName()));
		ctx.runOnClient(mc -> mc.createWorldOpenFlows().openWorld("moon-old-world", () -> {
			throw new AssertionError("the old world did not open");
		}));
		ctx.waitFor(mc -> mc.level != null && mc.player != null && mc.gui.screen() == null, 2400);
		ctx.waitTicks(20);
		String where = ctx.computeOnClient(mc -> mc.getSingleplayerServer().getLevel(MoonWorld.MOON) == null ? "" : mc.player.blockPosition().toString());
		LanternRing.LOGGER.info("MOON old world opened at {}, screens on the way: {}", where, asked);
		if (where.isEmpty()) throw new AssertionError("the old world has no moon");
		if (asked.stream().anyMatch(s -> s.contains("Confirm") || s.contains("Backup") || s.contains("Alert"))) throw new AssertionError("the old world asked first: " + asked);
		ctx.takeScreenshot("moon_40_old_world");
		var server = ctx.computeOnClient(mc -> mc.getSingleplayerServer());
		ctx.runOnClient(mc -> mc.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")));
		ctx.waitFor(mc -> mc.level == null && server.isShutdown(), 1200);
	}
}
