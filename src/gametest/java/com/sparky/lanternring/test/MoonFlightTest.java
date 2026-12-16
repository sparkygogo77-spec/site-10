package com.sparky.lanternring.test;

import com.mojang.authlib.GameProfile;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonSave;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * One whole trip to the moon and one home, flown by the real client in a normal world with a second player beside him,
 * photographed at every stage; and no loading screen at any moment of either.
 */
public class MoonFlightTest implements FabricClientGameTest {
	private static volatile int loading;
	private long worst;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof LevelLoadingScreen) loading++;
		});
		String only = System.getProperty("lanternring.moonTake", "");
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("gamerule advance_weather false");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("time set 3000");
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runOnServer(server -> {
				ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
				me.getInventory().add(new ItemStack(ModRegistry.POWER_RING));
				MoonSettings.TRIP.set(90);
			});
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(12);
				mc.options.fov().set(80);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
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
			ctx.takeScreenshot("moon_00_before");
			loading = 0;
			// Nothing to press but up.
			ctx.getInput().holdKey(o -> o.keyJump);
			ctx.waitFor(mc -> MoonClient.flying(), 600);
			ctx.getInput().releaseKey(o -> o.keyJump);
			UUID friend = world.getServer().computeOnServer(server -> friend(server, 104, 342, 112));

			shot(ctx, world, friend, 0.012, "01_leaving_land", 0, 50);
			shot(ctx, world, friend, 0.05, "02_leaving_haze", 0, 50);
			shot(ctx, world, friend, 0.12, "03_leaving_map", 0, 55);
			shot(ctx, world, friend, 0.17, "04_leaving_curve", 0, 42);
			shot(ctx, world, friend, 0.22, "05_leaving_black", 0, 30);
			shot(ctx, world, friend, 0.28, "06_void_first_back", 180, 35);
			shot(ctx, world, friend, 0.33, "07_void_first_ahead", 0, 0);
			shot(ctx, world, friend, 0.40, "08_void_second_back", 180, 0);
			shot(ctx, world, friend, 0.45, "09_void_friend", -20, 10);
			shot(ctx, world, friend, 0.497, "10_before_swap", 0, 0);
			shot(ctx, world, friend, 0.503, "11_after_swap", 0, 0);
			check(world, friend);
			shot(ctx, world, friend, 0.56, "12_void_second_ahead", 0, 0);
			shot(ctx, world, friend, 0.66, "13_void_third_ahead", 0, 0);
			shot(ctx, world, friend, 0.71, "14_void_third_moon", 0, 5);
			shot(ctx, world, friend, 0.76, "15_arriving_swell", 0, 30);
			shot(ctx, world, friend, 0.81, "16_arriving_horizon", 0, 50);
			shot(ctx, world, friend, 0.86, "17_arriving_close", 0, 50);
			shot(ctx, world, friend, 0.895, "18_arriving_land", 0, 45);
			shot(ctx, world, friend, 0.94, "19_arriving_low", 170, 20);
			shot(ctx, world, friend, 0.985, "20_arriving_down", 171, 0);
			wait(ctx, world, friend, mc -> !MoonClient.flying(), 200);
			ctx.waitTicks(40);
			world.getServer().runOnServer(server -> {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					if (!MoonWorld.is(p.level())) throw new AssertionError(p.getPlainTextName() + " is not on the moon");
					if (MoonTrips.travelling(p)) throw new AssertionError(p.getPlainTextName() + " is still travelling");
				}
			});
			// The earth over the land, then both of them together, then the beacon.
			ctx.getInput().lookAt(171, -22);
			ctx.waitTicks(5);
			ctx.takeScreenshot("moon_21_earth_in_sky");
			world.getServer().runOnServer(server -> {
				ServerPlayer me = server.getPlayerList().getPlayers().getFirst(), kai = server.getPlayerList().getPlayer(friend);
				LanternRing.LOGGER.info("MOON landed: {} and {}, {} blocks apart", me.blockPosition(), kai.blockPosition(), Math.round(me.position().distanceTo(kai.position())));
				// Step back to where one picture holds both.
				double dx = kai.getX() - me.getX(), dz = kai.getZ() - me.getZ(), l = Math.hypot(dx, dz);
				float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
				kai.setYRot(yaw + 180);
				kai.setYHeadRot(yaw + 180);
				me.teleportTo(me.level(), me.getX(), me.getY() + 1, me.getZ(), java.util.Set.of(), yaw, 4, true);
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(30);
			ctx.takeScreenshot("moon_22_landed_together");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			view(ctx, world, "23_landing_ground", 0, 22, 46, 180, 24);
			world.getServer().runCommand("execute in lanternring:moon run tp Kai 6 74 6");
			view(ctx, world, "24_highlands", -330, 40, -420, 60, 18);
			view(ctx, world, "25_dark_sea", 320, 22, 330, 135, 12);
			int[] tube = place(world, true), crater = place(world, false);
			view(ctx, world, "26_skylight", tube[0], 42, tube[1] - 26, 0, 58);
			world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + tube[0] + " " + (tube[2] - 3) + " " + tube[1] + " 30 -8");
			ctx.waitTicks(60);
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.takeScreenshot("moon_27_lava_tube");
			view(ctx, world, "28_big_crater", crater[0], 45, crater[1] - crater[2], 0, 25);

			// Home.
			world.getServer().runCommand("gamemode creative Player0");
			world.getServer().runCommand("execute in lanternring:moon run tp Player0 20 250 20 0 0");
			ctx.waitTicks(40);
			world.getServer().runOnServer(server -> {
				ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
				me.getAbilities().flying = true;
				me.onUpdateAbilities();
			});
			ctx.waitTicks(3);
			loading = 0;
			ctx.getInput().holdKey(o -> o.keyJump);
			ctx.waitFor(mc -> MoonClient.flying(), 600);
			ctx.getInput().releaseKey(o -> o.keyJump);
			shot(ctx, world, null, 0.05, "30_home_leaving", 171, 30);
			shot(ctx, world, null, 0.13, "31_home_moon_below", 171, 50);
			shot(ctx, world, null, 0.30, "32_home_void", 171, 0);
			shot(ctx, world, null, 0.70, "33_home_earth", 171, 0);
			shot(ctx, world, null, 0.77, "34_home_earth_swells", 171, 30);
			shot(ctx, world, null, 0.83, "35_home_map", 171, 50);
			shot(ctx, world, null, 0.91, "36_home_land", 171, 45);
			shot(ctx, world, null, 0.97, "37_home_low", 171, 10);
			wait(ctx, world, null, mc -> !MoonClient.flying(), 200);
			ctx.waitTicks(20);
			ctx.takeScreenshot("moon_38_home");
			if (loading > 0) throw new AssertionError("a loading screen was shown on the way home");
			world.getServer().runOnServer(server -> {
				ServerPlayer me = server.getPlayerList().getPlayers().getFirst();
				if (me.level().dimension() != Level.OVERWORLD) throw new AssertionError("not home");
				double d = Math.hypot(me.getX() - 100, me.getZ() - 100);
				LanternRing.LOGGER.info("MOON home at {}, {} blocks from where he left", me.blockPosition(), Math.round(d));
				if (d > 40) throw new AssertionError("home is " + d + " blocks from where he left");
			});
			world.getServer().runOnServer(server -> {
				ServerPlayer kai = server.getPlayerList().getPlayer(friend);
				if (kai != null) server.getPlayerList().remove(kai);   // a world with somebody else in it waits for him to leave
			});
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.setScreen(com.sparky.lanternring.client.moon.MoonScreen::new);
			ctx.waitTicks(5);
			ctx.takeScreenshot("moon_39_settings");
			ctx.setScreen(() -> null);
			LanternRing.LOGGER.info("MOON longest tick of the trips {} ms", worst / 1000000);
		}
	}

	private static void check(TestSingleplayerContext world, UUID friend) {
		if (loading > 0) throw new AssertionError("a loading screen was shown on the way to the moon");
	}

	/** Waits for that moment of the trip, then one picture looking there. */
	private void shot(ClientGameTestContext ctx, TestSingleplayerContext world, UUID friend, double at, String name, float yaw, float pitch) {
		wait(ctx, world, friend, mc -> MoonClient.progress() >= at - 0.0015, 2400);
		ctx.getInput().lookAt(yaw, pitch);
		wait(ctx, world, friend, mc -> MoonClient.progress() >= at, 2400);
		ctx.takeScreenshot("moon_" + name);
	}

	private void wait(ClientGameTestContext ctx, TestSingleplayerContext world, UUID friend, java.util.function.Predicate<net.minecraft.client.Minecraft> until, int most) {
		for (int i = 0; i < most; i++) {
			if (ctx.computeOnClient(until::test)) return;
			long t = System.nanoTime();
			if (friend != null) world.getServer().runOnServer(server -> carry(server, friend));
			ctx.waitTick();
			long took = (System.nanoTime() - t) / 1000000;
			if (took > 120) LanternRing.LOGGER.info("MOON slow tick: {} ms at {}", took, ctx.computeOnClient(mc -> MoonClient.progress()));
			worst = Math.max(worst, took * 1000000);
		}
		throw new AssertionError("the trip did not get there: " + ctx.computeOnClient(mc -> MoonClient.progress()));
	}

	private static void view(ClientGameTestContext ctx, TestSingleplayerContext world, String name, int x, int up, int z, float yaw, float pitch) {
		int y = (int) Math.round(com.sparky.lanternring.moon.MoonTerrain.at(x, z).height) + up;
		world.getServer().runCommand("gamemode spectator Player0");
		world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + x + " " + y + " " + z + " " + yaw + " " + pitch);
		ctx.waitTicks(60);
		world.getConnection().waitForChunksRender(false, 2400);
		ctx.waitTicks(30);
		ctx.takeScreenshot("moon_" + name);
	}

	/** The nearest skylight of a lava tube {x, z, y}, or the nearest big crater {x, z, how far back to stand}. */
	private static int[] place(TestSingleplayerContext world, boolean tube) {
		return world.getServer().computeOnServer(server -> {
			int[] best = null;
			double near = 1e9;
			for (int x = -900; x <= 900; x += 3) {
				for (int z = -900; z <= 900; z += 3) {
					double d = Math.hypot(x, z);
					if (d > near || d < 200) continue;
					var c = com.sparky.lanternring.moon.MoonTerrain.at(x, z);
					if (tube ? c.skylight && c.tubeSize > 5 : c.height < 50 && c.mare < 0.3) {
						near = d;
						best = new int[] {x, z, tube ? (int) c.tubeY : 60};
					}
				}
			}
			if (best == null) throw new AssertionError(tube ? "no skylight within 900 blocks" : "no big crater within 900 blocks");
			return best;
		});
	}

	// ---- the friend: a real player to the server, without a client of his own ----

	static UUID friend(MinecraftServer server, double x, double y, double z) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "Kai"), false);
		ServerPlayer p = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
		Connection c = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(c);
		server.getPlayerList().placeNewPlayer(c, p, cookie);
		p.getInventory().setItem(0, new ItemStack(ModRegistry.POWER_RING));
		p.getAbilities().mayfly = p.getAbilities().flying = true;
		p.teleportTo(x, y, z);
		return p.getUUID();
	}

	/** Flies him where his own game would. */
	static void carry(MinecraftServer server, UUID id) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p == null) return;
		try {
			var f = net.minecraft.server.network.ServerCommonPacketListenerImpl.class.getDeclaredField("keepAlivePending");
			f.setAccessible(true);
			f.set(p.connection, false);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		MoonSave.Trip t = MoonTrips.trip(p);
		if (t == null) return;
		var at = MoonTrips.line(MoonWorld.is(p.level()) == t.out, t.p, t.ticks, t.x, t.y, t.z, t.spot, t.voidX, t.voidZ);
		p.setPos(at);
		p.setYRot(t.yaw);
		p.setYHeadRot(t.yaw);
		p.setXRot(10);
		// Not sprinting: since MOONFLIGHT2 sprint speeds a trip up, and his own game would not hold it.
		p.setSprinting(false);
		p.setOnGround(false);
	}
}
