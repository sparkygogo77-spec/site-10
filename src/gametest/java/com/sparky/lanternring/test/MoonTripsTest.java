package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonPath;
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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Twenty trips to the moon in the real game, some with the landing spots built over: never a loading screen, always
 * down inside the landing ground, never inside a block. Then home, then a break half way (leaving the game in the void
 * and coming back), then an old world, copied from {@code moon-old-world} beside the game folder if it is there.
 */
public class MoonTripsTest implements FabricClientGameTest {
	private static volatile int loading;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof LevelLoadingScreen && MoonClient.flying()) loading++;
		});
		TestWorldSave save;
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

			// He turns back half way and quits in the dark.
			world.getServer().runCommand("tp @p 0 345 0");
			up(world);
			ctx.waitFor(mc -> MoonClient.progress() > 0.6, 4000);
			world.getServer().runCommand("tick rate 20");
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			ctx.waitFor(mc -> MoonClient.flying(), 200);
			double p = ctx.computeOnClient(mc -> MoonClient.progress());
			LanternRing.LOGGER.info("MOON back in the void at {}", p);
			if (p < 0.5) throw new AssertionError("the trip started over: " + p);
			ctx.waitFor(mc -> !MoonClient.flying(), 2000);
			ctx.waitTicks(5);
			land(world, true);
		}
		old(ctx);
		if (loading > 0) throw new AssertionError("a loading screen was shown during a trip, " + loading + " times");
		MoonSettings.TRIP.set(MoonSettings.TRIP.start);
	}

	private static String p(BlockPos b, int side, int up) {
		return (b.getX() + side) + " " + (b.getY() + up) + " " + (b.getZ() + side);
	}

	private static void up(TestSingleplayerContext world) {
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
	private static BlockPos land(TestSingleplayerContext world, boolean moon) {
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
		ctx.runOnClient(mc -> mc.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")));
		ctx.waitFor(mc -> mc.level == null, 600);
	}
}
