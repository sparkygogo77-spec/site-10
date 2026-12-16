package com.sparky.lanternring.test;

import com.sparky.lanternring.mob.Beast;
import com.sparky.lanternring.mob.BeastKind;
import com.sparky.lanternring.mob.Beasts;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

/**
 * MODPOLISH: a picture of each of J's creatures in each state its row plays (idle, walk, run, attack, hurt, death,
 * special, swim, eat), front three-quarter, the same camera for every state, half a clip in; then the tube borer on
 * the ground off the moon and the mammoth's polished look. Named beast_&lt;id&gt;_&lt;state&gt;.png in the client game
 * test's screenshots folder. Sea creatures are shown in a pool.
 */
public class BeastShotsTest implements FabricClientGameTest {
	private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var s = world.getServer();
			s.runCommand("gamemode spectator @a");
			s.runCommand("gamerule doMobSpawning false");
			s.runCommand("gamerule doDaylightCycle false");
			s.runCommand("gamerule doWeatherCycle false");
			s.runCommand("weather clear");
			s.runCommand("time set 6000");
			ctx.waitTicks(40);
			BlockPos[] origin = new BlockPos[1];
			s.runOnServer(server -> origin[0] = player(server).blockPosition());
			BlockPos o = origin[0];
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				// the giants are framed from up to 110 blocks off: past the test's default view distance
				mc.options.renderDistance().set(16);
				// and tell the server, or it keeps sending creatures only within the view distance the game joined with
				mc.options.broadcastOptions();
			});
			ctx.getInput().pressKey(options -> options.keyToggleGui);
			int n = 0;
			for (BeastKind k : Beasts.KINDS.values()) {
				// LR_BEAST=<id> shoots only that one (a quick look while fixing one creature)
				if (System.getenv("LR_BEAST") != null && !System.getenv("LR_BEAST").equals(k.id)) continue;
				boolean sea = k.home == BeastKind.Home.WATER;
				// a stage for this one, far from the last so nothing is left in view
				int cx = o.getX() + 400 * ++n, cz = o.getZ();
				int r = (int) Math.min(60, Math.max(12, k.width * 3));
				int fy = o.getY();
				s.runCommand("forceload add " + (cx - r) + " " + (cz - r) + " " + (cx + r) + " " + (cz + r));
				s.runCommand("fill " + (cx - r) + " " + (fy - 1) + " " + (cz - r) + " " + (cx + r) + " " + (fy - 1) + " " + (cz + r) + " grass_block");
				// one layer a call: a fill over 32768 blocks is refused (the kraken stood on dry sand, 15 Dec)
				for (int y = fy; y < fy + 40; y++)
					s.runCommand("fill " + (cx - r) + " " + y + " " + (cz - r) + " " + (cx + r) + " " + y + " " + (cz + r) + " air");
				if (sea) {
					s.runCommand("fill " + (cx - r) + " " + (fy - 1) + " " + (cz - r) + " " + (cx + r) + " " + (fy - 1) + " " + (cz + r) + " sand");
					for (int y = fy; y <= fy + (int) k.height + 4; y++)
						s.runCommand("fill " + (cx - r) + " " + y + " " + (cz - r) + " " + (cx + r) + " " + y + " " + (cz + r) + " water");
				}
				ctx.waitTicks(20);
				double look = k.boss ? k.height * 0.95 : Math.max(k.height * 1.3, k.width * 3.6) + 4;
				for (int i = 0; i < Beast.SLOTS.length; i++) {
					if (!k.clips.containsKey(Beast.SLOTS[i])) continue;
					shot(ctx, world, cx + 0.5, fy + (sea ? 2 : 0), cz + 0.5, i, look, k, "beast_" + k.id + "_" + Beast.SLOTS[i]);
				}
				s.runCommand("forceload remove " + (cx - r) + " " + (cz - r) + " " + (cx + r) + " " + (cz + r));
			}
		}
	}

	private void shot(ClientGameTestContext ctx, TestSingleplayerContext world, double x, double y, double z, int slot, double look, BeastKind k, String file) {
		var type = Beasts.TYPES.get(k.id);
		world.getServer().runOnServer(server -> {
			var level = player(server).level();
			for (var b : level.getEntities(type, new AABB(x - 120, y - 40, z - 120, x + 120, y + 200, z + 120), e -> true)) b.discard();
			for (var b : level.getEntities(net.minecraft.world.entity.EntityTypes.VILLAGER, new AABB(x - 120, y - 40, z - 120, x + 120, y + 200, z + 120), e -> true)) b.discard();
		});
		world.getServer().runCommand(String.format(java.util.Locale.ROOT, "summon lanternring:%s %.2f %.2f %.2f {NoAI:1b,ShowState:%d,Rotation:[150f,0f],PersistenceRequired:1b}", k.id, x, y, z, slot));
		float rot = 150f;
		// a villager beside it, the height of a player, so its size reads (J 16 Dec on the crab: "cant accurately tell its size")
		double ra = Math.toRadians(rot), side = k.width / 2 + 1.5;
		world.getServer().runCommand(String.format(java.util.Locale.ROOT, "summon villager %.2f %.2f %.2f {NoAI:1b,Silent:1b,Rotation:[%ff,0f],PersistenceRequired:1b}",
				x + Math.cos(ra) * side, k.home == BeastKind.Home.WATER ? y - 2 : y, z + Math.sin(ra) * side, rot));
		world.getServer().runOnServer(server -> {
			for (var b : player(server).level().getEntities(type, new AABB(x - 120, y - 40, z - 120, x + 120, y + 200, z + 120), e -> true)) {
				b.setYRot(rot);
				b.setYBodyRot(rot);
				b.setYHeadRot(rot);
				b.yRotO = rot;
				b.yBodyRotO = rot;
				b.yHeadRotO = rot;
			}
			// the camera stands off its front-left, a little above half its height, looking at its middle
			double a = Math.toRadians(rot);
			double fx = -Math.sin(a), fz = Math.cos(a);
			double px = x + fx * look - fz * look * 0.45, pz = z + fz * look + fx * look * 0.45;
			player(server).teleportTo(px, y + k.height * 0.55, pz);
		});
		double a = Math.toRadians(rot);
		double fx = -Math.sin(a), fz = Math.cos(a);
		double dx = -(fx * look - fz * look * 0.45), dz = -(fz * look + fx * look * 0.45);
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) Math.toDegrees(Math.atan2(k.height * 0.55 - k.height * 0.45, Math.hypot(dx, dz)));
		ctx.getInput().lookAt(yaw, pitch);
		// half a second in: walks mid-stride, strikes at their blow, deaths partway down
		ctx.waitTicks(slot == Beast.S_DEATH ? 60 : 14);
		ctx.takeScreenshot(TestScreenshotOptions.of(file).withSize(960, 540));
	}
}
