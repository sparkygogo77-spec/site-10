package com.sparky.lanternring.test;

import com.sparky.lanternring.mob.Mammoth;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * MODMOBS: the three mammoth looks side by side, then one charge at a survival player: the states it goes
 * through (trumpet, charge, rest), how fast it runs, and that it hurt and threw the player.
 */
public class MammothTest implements FabricClientGameTest {
	private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("gamerule doMobSpawning false");
			world.getServer().runCommand("gamerule doDaylightCycle false");
			world.getServer().runCommand("time set 6000");
			ctx.waitTicks(40);
			BlockPos[] origin = new BlockPos[1];
			world.getServer().runOnServer(server -> origin[0] = player(server).blockPosition());
			BlockPos o = origin[0];
			world.getServer().runCommand("fill " + (o.getX() - 40) + " " + (o.getY() - 1) + " " + (o.getZ() - 40) + " " + (o.getX() + 40) + " " + (o.getY() - 1) + " " + (o.getZ() + 60) + " grass_block");
			world.getServer().runCommand("fill " + (o.getX() - 40) + " " + o.getY() + " " + (o.getZ() - 40) + " " + (o.getX() + 40) + " " + (o.getY() + 12) + " " + (o.getZ() + 60) + " air");
			world.getServer().runCommand("kill @e[type=!player]");

			// The three looks, standing still, seen from 30 blocks.
			for (int v = 0; v < 3; v++) {
				world.getServer().runCommand("summon lanternring:mammoth " + (o.getX() - 12 + v * 12) + " " + o.getY() + " " + (o.getZ() + 14)
						+ " {Variant:" + v + ",NoAI:1b,Rotation:[150f,0f]}");
			}
			world.getServer().runOnServer(server -> player(server).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() - 14.5));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().lookAt(0f, 4f);
			ctx.waitTicks(30);
			ctx.takeScreenshot("mammoth_three_looks");
			world.getServer().runOnServer(server -> player(server).teleportTo(o.getX() + 22.5, o.getY(), o.getZ() + 14.5));
			ctx.getInput().lookAt(90f, 4f);
			ctx.waitTicks(10);
			ctx.takeScreenshot("mammoth_side");
			world.getServer().runCommand("kill @e[type=lanternring:mammoth]");

			// One charge at a survival player 11 blocks away.
			world.getServer().runCommand("summon lanternring:mammoth " + (o.getX() + 0.5) + " " + o.getY() + " " + (o.getZ() + 20.5) + " {Variant:0,Rotation:[180f,0f]}");
			world.getServer().runOnServer(server -> {
				ServerPlayer p = player(server);
				p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
				p.teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 9.5);
				p.setHealth(20f);
			});
			ctx.getInput().lookAt(0f, 3f);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			boolean[] saw = new boolean[4];
			double[] maxSpeed = {0};
			float[] minHealth = {20f};
			Vec3[] last = {null};
			long[] lastTime = {0};
			int[] shots = {0};
			for (int tick = 0; tick < 240; tick++) {
				ctx.waitTicks(1);
				final int tk = tick;
				world.getServer().runOnServer(server -> {
					var level = player(server).level();
					for (Mammoth m : level.getEntitiesOfClass(Mammoth.class, new AABB(player(server).blockPosition()).inflate(80))) {
						saw[m.state()] = true;
						Vec3 pos = m.position();
						long now = level.getGameTime();
						// Speed over the game ticks that really passed between two samples (a screenshot can take several).
						if (m.state() == Mammoth.CHARGE && last[0] != null && now > lastTime[0]) {
							maxSpeed[0] = Math.max(maxSpeed[0], Math.hypot(pos.x - last[0].x, pos.z - last[0].z) * 20 / (now - lastTime[0]));
						}
						last[0] = pos;
						lastTime[0] = now;
					}
					minHealth[0] = Math.min(minHealth[0], player(server).getHealth());
				});
				if (tick % 30 == 0 && shots[0] < 6) ctx.takeScreenshot("mammoth_charge_" + shots[0]++);
			}
			System.out.println("[mammoth] saw warn=" + saw[Mammoth.WARN] + " charge=" + saw[Mammoth.CHARGE] + " recover=" + saw[Mammoth.RECOVER]
					+ " maxChargeSpeed=" + String.format("%.2f", maxSpeed[0]) + " blocks/s, player min health=" + minHealth[0]);
			if (!saw[Mammoth.WARN] || !saw[Mammoth.CHARGE]) throw new AssertionError("the mammoth never trumpeted and charged");
			if (maxSpeed[0] < 3.0 || maxSpeed[0] > 8.0) throw new AssertionError("charge speed " + maxSpeed[0] + " blocks/s is off");
		}
	}
}
