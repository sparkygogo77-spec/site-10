package com.sparky.lanternring.test;

import com.sparky.lanternring.chips.Chips;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.zombies.Guns;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL pictures: what blocks are inside (a log's bare wood, grass's dirt, stone's cobble) up close; three pillars
 * (stone, log, grass) before, falling and landed after their bases are shot through; chunks a .338 throws out of stone;
 * a dirt tower after a blast at its foot.
 */
public class ChipFallShotsTest implements FabricClientGameTest {
	private static BlockPos o;
	private static final Block[] PILLARS = {Blocks.STONE, Blocks.OAK_LOG, Blocks.GRASS_BLOCK};

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), yaw, pitch, true);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("chipfall_" + name).withSize(1280, 720));
	}

	private static void view(ClientGameTestContext ctx, TestServerContext server, String name, Vec3 from, Vec3 at, int wait) {
		server.runOnServer(s -> look(me(s), from, at));
		ctx.waitTicks(wait);
		shot(ctx, name);
	}

	private static BlockPos pillar(int i) {
		return o.offset(i * 4 - 4, 1, 0);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String c : new String[] {"gamemode spectator @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000"})
				server.runCommand(c);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> {
				mc.gui.hud.toggle();
				mc.options.renderDistance().set(12);
			});
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(150);
				for (BlockPos q : BlockPos.betweenClosed(o.offset(-24, 0, -16), o.offset(24, 16, 24))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
				for (int x = -24; x <= 24; x++) for (int z = -16; z <= 24; z++) level.setBlock(o.offset(x, 0, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
				// 1. Three pillars, five high.
				for (int i = 0; i < 3; i++) for (int y = 0; y < 5; y++) level.setBlock(pillar(i).above(y), PILLARS[i].defaultBlockState(), 2);
				// 2. Insides: a log, a grass block and a stone block, each with a big hole into it.
				for (int i = 0; i < 3; i++) level.setBlock(o.offset(i * 2 - 2, 1, 12), PILLARS[i].defaultBlockState(), 2);
				// 3. A stone wall for chunks; 4. a dirt tower for the blast.
				for (int x = -1; x <= 1; x++) for (int y = 0; y < 3; y++) level.setBlock(o.offset(x + 14, 1 + y, 8), Blocks.STONE.defaultBlockState(), 2);
				for (int y = 0; y < 7; y++) level.setBlock(o.offset(-14, 1 + y, 8), Blocks.DIRT.defaultBlockState(), 2);
				// A blast-proof pad under the tower, so what falls lands on it and not through the floor.
				for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setBlock(o.offset(-14 + x, 0, 8 + z), Blocks.BEDROCK.defaultBlockState(), 2);
				look(p, Vec3.atCenterOf(o).add(0, 4, -8), Vec3.atCenterOf(o));
			});
			ctx.waitTicks(40);

			// Insides, close.
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				for (int i = 0; i < 3; i++) {
					Vec3 c = Vec3.atCenterOf(o.offset(i * 2 - 2, 1, 12));
					BlockChips.cut(level, null, c.add(-0.2, 0.3, -1), c.add(0.1, 0.05, 0.1), 0.34, 1);
					BlockChips.cut(level, null, c.add(0.3, 0.6, -0.3), c.add(0, 0, 0), 0.22, 1);
				}
			});
			ctx.waitTicks(20);
			Vec3 ins = Vec3.atCenterOf(o.offset(0, 1, 12));
			view(ctx, server, "insides", ins.add(0.2, 1.4, -2.6), ins.add(0, -0.1, 0), 10);
			view(ctx, server, "inside_log", ins.add(-2.0, 0.8, -1.2), ins.add(-2, 0, 0), 8);
			view(ctx, server, "inside_grass", ins.add(2.0, 0.9, -1.2), ins.add(2, 0.1, 0), 8);

			// Pillars: before, the bases shot through, falling, landed.
			Vec3 mid = Vec3.atCenterOf(pillar(1)).add(0, 1.5, 0);
			Vec3 eye = mid.add(1.5, 1.2, -9);
			view(ctx, server, "pillars_before", eye, mid, 8);
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				// Rounds across each base, side to side, until it is cut through (a .338 at stone, an AN-94 at wood and dirt).
				for (int i = 0; i < 3; i++) {
					BlockPos b = pillar(i);
					String gun = "awm";
					// Front to back (toward the camera side, where nothing stands), across the base from one side to the other.
					for (double x = 0.06; x < 1; x += 0.11) {
						Vec3 at = new Vec3(b.getX() + x, b.getY() + 0.5, b.getZ() + 3);
						Ballistics.fire(level, null, Guns.byId(gun), false, 1, at, new Vec3(0, 0, -1));
					}
					// And across, so the cut is clean through: a gap most of a block high.
					for (double z = 0.1; z < 1; z += 0.2)
						BlockChips.cut(level, null, new Vec3(b.getX() - 0.3, b.getY() + 0.5, b.getZ() + z), new Vec3(b.getX() + 1.3, b.getY() + 0.5, b.getZ() + z), 0.4, 2);
				}
			});
			ctx.waitTicks(3);
			shot(ctx, "pillars_falling");
			ctx.waitTicks(60);
			view(ctx, server, "pillars_after", eye, mid, 8);
			view(ctx, server, "pillars_close", Vec3.atCenterOf(pillar(1)).add(-2.2, 1.6, -2.4), Vec3.atCenterOf(pillar(1)).add(0, 0.2, 0), 8);

			// Chunks out of a stone wall.
			Vec3 wall = Vec3.atCenterOf(o.offset(14, 2, 8));
			server.runOnServer(s -> look(me(s), wall.add(2.5, 0.8, -4.5), wall.add(0, -0.5, -1)));
			ctx.waitTicks(10);
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				for (int i = 0; i < 6; i++) Ballistics.fire(level, null, Guns.byId("awm"), false, 1, wall.add((i % 3 - 1) * 0.3, (i / 3) * 0.4 - 0.2, -3), new Vec3(0, 0, 1));
			});
			ctx.waitTicks(4);
			shot(ctx, "chunks_flying");
			ctx.waitTicks(40);
			shot(ctx, "chunks_lying");

			// A blast at a dirt tower's foot.
			Vec3 tower = Vec3.atCenterOf(o.offset(-14, 4, 8));
			view(ctx, server, "blast_before", tower.add(3, 1, -9), tower, 8);
			server.runOnServer(s -> me(s).level().explode(null, tower.x + 1.1, o.getY() + 2.5, tower.z, 2.4f, false, Level.ExplosionInteraction.TNT));
			ctx.waitTicks(4);
			shot(ctx, "blast_falling");
			ctx.waitTicks(60);
			view(ctx, server, "blast_after", tower.add(3, 1, -9), tower.add(0, -2, 0), 8);
			server.runOnServer(s -> Chips.settle(me(s).level()));
		}
	}
}
