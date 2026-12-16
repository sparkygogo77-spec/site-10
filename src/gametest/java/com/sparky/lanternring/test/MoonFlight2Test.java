package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonSave;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 🌙 MOONFLIGHT2 (J 15 Dec): the shorter trip with its four parts on screen, sprint flying faster, Z doing nothing on
 * the way, the quicker flip, a hard landing that throws back what stands round him (and a crater, set on for the
 * test), and the huge earth over the moon. Pictures at each.
 */
public class MoonFlight2Test implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		String pack = System.getProperty("lanternring.irisPack", "");
		if (!pack.isEmpty()) ctx.runOnClient(mc -> shaders(mc, java.nio.file.Path.of(pack)));
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("gamerule advance_weather false");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("time set 3000");
			world.getServer().runOnServer(server -> {
				ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
				me.getInventory().add(new ItemStack(ModRegistry.POWER_RING));
				MoonSettings.TRIP.set(MoonSettings.TRIP.start);
				MoonSettings.HARD.set(1);
				MoonSettings.SHOCK.set(16);
				MoonSettings.CRATER.set(10);
			});
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(12);
				mc.options.fov().set(80);
				mc.options.broadcastOptions();
				// The Builder's side panel would cover half of every picture.
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
			});
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("tp @p 100 300 100 0 35");
			ctx.waitTicks(60);
			world.getConnection().waitForChunksRender(false, 2400);
			world.getServer().runOnServer(server -> {
				ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
				me.getAbilities().flying = true;
				me.onUpdateAbilities();
			});
			ctx.waitTicks(5);
			ctx.getInput().holdKey(o -> o.keyJump);
			ctx.waitFor(mc -> MoonClient.flying(), 600);
			ctx.getInput().releaseKey(o -> o.keyJump);
			int ticks = world.getServer().computeOnServer(server -> MoonTrips.trip(me(server)).ticks);
			LanternRing.LOGGER.info("MOON2 trip {} ticks ({} s)", ticks, ticks / 20);
			if (ticks > 40 * 20) throw new AssertionError("the trip is still long: " + ticks + " ticks");

			shot(ctx, 0.08, "01_climb_phases", 0, 50);

			// Sprint flies faster: the same 40 ticks without and with it.
			double a = serverP(world);
			ctx.waitTicks(40);
			double b = serverP(world);
			ctx.getInput().holdKey(o -> o.keySprint);
			ctx.waitTicks(40);
			double c = serverP(world);
			ctx.getInput().releaseKey(o -> o.keySprint);
			ctx.getInput().holdKey(o -> o.keyShift);
			ctx.waitTicks(40);
			double d = serverP(world);
			ctx.getInput().releaseKey(o -> o.keyShift);
			LanternRing.LOGGER.info("MOON2 pace in 40 ticks: plain {}, sprint {}, sneak {}", b - a, c - b, d - c);
			if (c - b < 2 * (b - a)) throw new AssertionError("sprint does not speed the trip up: " + (b - a) + " then " + (c - b));
			if (d - c > 0.7 * (b - a)) throw new AssertionError("sneak does not slow the trip: " + (b - a) + " then " + (d - c));

			// Z (swap hands) on the way: nothing happens, the trip goes on.
			ctx.getInput().pressKey(o -> o.keySwapOffhand);
			ctx.waitTicks(10);
			boolean swapped = world.getServer().computeOnServer(server -> !me(server).getOffhandItem().isEmpty());
			if (swapped || !ctx.computeOnClient(mc -> MoonClient.flying())) throw new AssertionError("Z changed something on the way");
			// Holding sprint takes him through the void quickly.
			ctx.getInput().holdKey(o -> o.keySprint);
			shot(ctx, 0.36, "02_void_sprint", 0, 0);
			shot(ctx, 0.60, "03_void_moon_ahead", 0, 0);
			ctx.getInput().releaseKey(o -> o.keySprint);
			shot(ctx, 0.70, "04_flip_starts", 0, 10);
			shot(ctx, 0.77, "05_flip_half", 0, 35);
			shot(ctx, 0.835, "06_flip_done", 0, 50);

			// Pigs round his spot, to be thrown by the landing.
			BlockPos landing = world.getServer().computeOnServer(server -> MoonTrips.trip(me(server)).spot);
			List<UUID> pigs = world.getServer().computeOnServer(server -> {
				MoonSave.Trip t = MoonTrips.trip(me(server));
				ServerLevel moon = server.getLevel(MoonWorld.MOON);
				List<UUID> ids = new ArrayList<>();
				for (int i = 0; i < 6; i++) {
					double ang = i * Math.PI / 3, r = 5 + i;
					BlockPos at = MoonTrips.ground(moon, t.spot.getX() + (int) Math.round(Math.cos(ang) * r), t.spot.getZ() + (int) Math.round(Math.sin(ang) * r));
					var pig = EntityTypes.PIG.spawn(moon, at, EntitySpawnReason.COMMAND);
					if (pig != null) ids.add(pig.getUUID());
				}
				return ids;
			});
			shot(ctx, 0.87, "07_moon_below", 0, 50);
			shot(ctx, 0.935, "08_coming_down_hard", 0, 40);
			ctx.waitFor(mc -> !MoonClient.flying(), 600);
			ctx.waitTicks(3);
			ctx.getInput().lookAt(30, 35);
			ctx.takeScreenshot("moon2_09_hit");
			ctx.waitTicks(40);
			int[] thrown = world.getServer().computeOnServer(server -> {
				ServerLevel moon = server.getLevel(MoonWorld.MOON);
				int hurt = 0;
				for (UUID id : pigs) {
					var e = moon.getEntity(id);
					if (!(e instanceof LivingEntity l) || !l.isAlive() || l.getHealth() < l.getMaxHealth()) hurt++;
				}
				return new int[] {hurt, pigs.size()};
			});
			LanternRing.LOGGER.info("MOON2 landing shock: {} of {} pigs hurt or killed", thrown[0], thrown[1]);
			if (thrown[1] == 0 || thrown[0] < thrown[1] - 1) throw new AssertionError("the landing did not hit the pigs: " + thrown[0] + " of " + thrown[1]);

			// The crater, from above; then the earth hanging huge over the land; then the stars straight up.
			BlockPos spot = landing;
			int floor = world.getServer().computeOnServer(server -> MoonTrips.ground(server.getLevel(MoonWorld.MOON), spot.getX(), spot.getZ()).getY());
			LanternRing.LOGGER.info("MOON2 crater: landed at y {}, the ground under him is now y {}", spot.getY(), floor);
			ctx.waitTicks(20);
			world.getServer().runCommand("gamemode spectator Player0");
			world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + (spot.getX() + 0.5) + " " + (spot.getY() + 22) + " " + (spot.getZ() - 14.5) + " 0 55");
			ctx.waitTicks(40);
			ctx.takeScreenshot("moon2_10_crater");
			world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + (spot.getX() + 0.5) + " " + (spot.getY() + 3) + " " + (spot.getZ() + 0.5) + " 171 -24");
			ctx.waitTicks(40);
			// With a shader pack this wait once never ended (15 Dec): a fixed wait does there.
			if (pack.isEmpty()) world.getConnection().waitForChunksRender(false, 2400);
			else ctx.waitTicks(60);
			ctx.takeScreenshot("moon2_11_earth_huge");
			ctx.getInput().lookAt(171, -6);
			ctx.waitTicks(5);
			ctx.takeScreenshot("moon2_12_earth_over_land");
			ctx.getInput().lookAt(0, -85);
			ctx.waitTicks(5);
			ctx.takeScreenshot("moon2_13_stars_overhead");
			ctx.getInput().lookAt(-90, -20);
			ctx.waitTicks(5);
			ctx.takeScreenshot("moon2_14_horizon");
			if (floor >= spot.getY()) throw new AssertionError("no crater under the landing (crater set to 10)");
		} finally {
			MoonSettings.TRIP.set(MoonSettings.TRIP.start);
			MoonSettings.SHOCK.set(MoonSettings.SHOCK.start);
			MoonSettings.CRATER.set(MoonSettings.CRATER.start);
			MoonSettings.HARD.set(MoonSettings.HARD.start);
		}
	}

	/** J's way of playing: Iris with his pack (gradle -PlrIris=<jars> -PlrIrisPack=<zip>). */
	private static void shaders(net.minecraft.client.Minecraft mc, java.nio.file.Path pack) {
		try {
			java.nio.file.Path dir = mc.gameDirectory.toPath().resolve("shaderpacks");
			java.nio.file.Files.createDirectories(dir);
			java.nio.file.Files.copy(pack, dir.resolve(pack.getFileName().toString()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			// His own settings for the pack, when they sit beside it as Iris keeps them (<pack>.txt).
			java.nio.file.Path txt = pack.resolveSibling(pack.getFileName() + ".txt");
			if (java.nio.file.Files.exists(txt)) java.nio.file.Files.copy(txt, dir.resolve(txt.getFileName().toString()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
			Object config = iris.getMethod("getIrisConfig").invoke(null);
			config.getClass().getMethod("setShaderPackName", String.class).invoke(config, pack.getFileName().toString());
			config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, true);
			config.getClass().getMethod("save").invoke(config);
			iris.getMethod("reload").invoke(null);
			com.sparky.lanternring.client.moon.IrisSwitch.forgetPack();
			LanternRing.LOGGER.info("MOON2 shaders on: {}", pack.getFileName());
		} catch (Exception e) {
			throw new AssertionError("could not switch the shader pack on", e);
		}
	}

	private static ServerPlayer me(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	private static double serverP(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			MoonSave.Trip t = MoonTrips.trip(me(server));
			return t == null ? -1 : t.p;
		});
	}

	/** Waits for that moment of the trip, then one picture looking there. */
	private static void shot(ClientGameTestContext ctx, double at, String name, float yaw, float pitch) {
		ctx.waitFor(mc -> MoonClient.progress() >= at - 0.004, 2400);
		ctx.getInput().lookAt(yaw, pitch);
		ctx.waitFor(mc -> MoonClient.progress() >= at, 2400);
		ctx.takeScreenshot("moon2_" + name);
	}
}
