package com.sparky.lanternring.test;

import com.sparky.lanternring.client.mob.MammothRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * MODMOBS2: the mammoth's looks (mesh detail, tusks, colour treatment) as pictures with one fixed camera each:
 * the same crop for every take, the HUD and the hand hidden, nothing drawn on top. Pictures are named
 * takes_<n>_<name>_<view>.png in the client game test's screenshots folder.
 */
public class MammothTakesTest implements FabricClientGameTest {
	/** name, file suffix, encode exponent, colour multipliers r g b, brightness, light floor. */
	private static final Object[][] TAKES = {
			{"1_now", "", 1 / 2.2f, 1f, 1f, 1f, 1f, 0},
			{"2_smoother_body", "_b", 1 / 2.2f, 1f, 1f, 1f, 1f, 0},
			{"3_full_detail", "_d", 1 / 2.2f, 1f, 1f, 1f, 1f, 0},
			{"4_real_tusks", "_c", 1 / 2.2f, 1f, 1f, 1f, 1f, 0},
			{"5_thick_tusks", "_e", 1 / 2.2f, 1f, 1f, 1f, 1f, 0},
			{"6_brighter", "", 1 / 2.8f, 1f, 1f, 1f, 1f, 0},
			{"7_warm_chocolate", "", 1 / 2.6f, 1.18f, 0.95f, 0.72f, 1f, 0},
			{"8_front_light", "", 1 / 2.2f, 1f, 1f, 1f, 1.08f, 7},
			{"9_pick", "_p", 1 / 2.6f, 1.12f, 0.97f, 0.82f, 1.05f, 6},
	};

	private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("gamerule doMobSpawning false");
			world.getServer().runCommand("gamerule doDaylightCycle false");
			world.getServer().runCommand("gamerule doWeatherCycle false");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("time set 6000");
			ctx.waitTicks(40);
			BlockPos[] origin = new BlockPos[1];
			world.getServer().runOnServer(server -> origin[0] = player(server).blockPosition());
			BlockPos o = origin[0];
			world.getServer().runCommand("fill " + (o.getX() - 40) + " " + (o.getY() - 1) + " " + (o.getZ() - 40) + " " + (o.getX() + 40) + " " + (o.getY() - 1) + " " + (o.getZ() + 60) + " grass_block");
			world.getServer().runCommand("fill " + (o.getX() - 40) + " " + o.getY() + " " + (o.getZ() - 40) + " " + (o.getX() + 40) + " " + (o.getY() + 14) + " " + (o.getZ() + 60) + " air");
			world.getServer().runCommand("kill @e[type=!player]");
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			ctx.getInput().pressKey(options -> options.keyToggleGui);
			double mx = o.getX() + 0.5, mz = o.getZ() + 24.5;
			for (Object[] t : TAKES) {
				String name = (String) t[0];
				ctx.runOnClient(mc -> MammothRenderer.load((String) t[1], (float) t[2], (float) t[3], (float) t[4], (float) t[5], (float) t[6], (int) t[7]));
				// front three-quarter view
				shot(ctx, world, o, "takes_" + name + "_front", mx, mz, 150f, mx, o.getY() + 2.4, mz - 10, 0f, 4f);
				// side view
				shot(ctx, world, o, "takes_" + name + "_side", mx, mz, 90f, mx, o.getY() + 2.4, mz - 12, 0f, 4f);
				// head and tusks, close
				shot(ctx, world, o, "takes_" + name + "_head", mx, mz, 150f, mx, o.getY() + 3.6, mz - 5.5, 0f, -2f);
			}
		}
	}

	private void shot(ClientGameTestContext ctx, TestSingleplayerContext world, BlockPos o, String file, double mx, double mz, float rot,
			double px, double py, double pz, float yaw, float pitch) {
		// kill would leave the old one playing its 75-tick death in the picture: remove it outright.
		world.getServer().runOnServer(server -> {
			for (var m : player(server).level().getEntities(com.sparky.lanternring.mob.ModMobs.MAMMOTH, new net.minecraft.world.phys.AABB(o).inflate(80), e -> true)) m.discard();
		});
		world.getServer().runCommand("summon lanternring:mammoth " + mx + " " + o.getY() + " " + mz + " {Variant:0,NoAI:1b,Rotation:[" + rot + "f,0f]}");
		world.getServer().runOnServer(server -> {
			// A mob with no AI keeps the body turn it was born with: set body, head and the last-tick copies to the wanted facing.
			for (var m : player(server).level().getEntities(com.sparky.lanternring.mob.ModMobs.MAMMOTH, new net.minecraft.world.phys.AABB(o).inflate(80), e -> true)) {
				m.setYRot(rot);
				m.setYBodyRot(rot);
				m.setYHeadRot(rot);
				m.yRotO = rot;
				m.yBodyRotO = rot;
				m.yHeadRotO = rot;
			}
			player(server).teleportTo(px, py, pz);
		});
		ctx.getInput().lookAt(yaw, pitch);
		ctx.waitTicks(12);
		ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions.of(file).withSize(1280, 720));
	}
}
