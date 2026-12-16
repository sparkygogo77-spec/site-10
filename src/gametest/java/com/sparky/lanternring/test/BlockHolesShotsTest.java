package com.sparky.lanternring.test;

import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.zombies.Guns;
import java.util.List;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🕳 BLOCKHOLES pictures: diagonal shots through single blocks of six kinds by a 1911, an AN-94 and a .338 (each cuts its own
 * cuboid size); a log wall shot through until you see the target behind; a tree trunk chipped at its edges; the same row from
 * far away, drawn whole.
 */
public class BlockHolesShotsTest implements FabricClientGameTest {
	private static BlockPos o;
	private static final List<Block> KINDS = List.of(Blocks.OAK_LOG, Blocks.STONE, Blocks.DIRT, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_LOG, Blocks.SANDSTONE);
	private static final String[] GUNS = {Guns.M1911, "an94", "awm"};
	/** Across and down: in through the top corner, out low on the far side, then into the floor (not the next block). */
	private static final Vec3 DIAG = new Vec3(0.55, -0.45, -1).normalize();

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), yaw, pitch, true);
	}

	private static void fire(ServerLevel level, String gun, Vec3 at, Vec3 way) {
		Vec3 d = way.normalize();
		Ballistics.fire(level, null, Guns.byId(gun), false, 1, at.subtract(d.scale(2.5)), d);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("blockholes_" + name).withSize(1280, 720));
	}

	private static void view(ClientGameTestContext ctx, TestServerContext server, String name, Vec3 from, Vec3 at) {
		server.runOnServer(s -> look(me(s), from, at));
		ctx.waitTicks(8);
		shot(ctx, name);
	}

	/** Block i of the row, gun g in front of it. */
	private static BlockPos cell(int kind, int gun) {
		return o.offset(kind * 3 - 7, 1, gun * 3);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set 6000");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> {
				mc.gui.hud.toggle();
				mc.options.renderDistance().set(12);
			});
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(150);
				// Open sky, a plain floor, nothing else.
				for (BlockPos q : BlockPos.betweenClosed(o.offset(-30, 0, -24), o.offset(30, 14, 60))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
				for (int x = -30; x <= 30; x++) for (int z = -24; z <= 60; z++) level.setBlock(o.offset(x, 0, z), Blocks.CONCRETE.lightGray().defaultBlockState(), 2);
				// 1. The row: six kinds, three guns, one diagonal round each through the middle.
				for (int k = 0; k < KINDS.size(); k++) for (int g = 0; g < 3; g++) level.setBlock(cell(k, g), KINDS.get(k).defaultBlockState(), 2);
				// 2. A wall of logs with a target behind it.
				BlockPos w = o.offset(-20, 1, 16);
				for (int x = -2; x <= 2; x++) for (int y = 0; y < 4; y++) level.setBlock(w.offset(x, y, 0), Blocks.OAK_LOG.defaultBlockState(), 2);
				for (int x = -1; x <= 1; x++) for (int y = 0; y < 3; y++) level.setBlock(w.offset(x, y, -6), (x == 0 && y == 1 ? Blocks.CONCRETE.red() : Blocks.WOOL.white()).defaultBlockState(), 2);
				// 3. A tree: a trunk and a crown.
				BlockPos t = o.offset(20, 1, 16);
				for (int y = 0; y < 6; y++) level.setBlock(t.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
				for (BlockPos q : BlockPos.betweenClosed(t.offset(-2, 4, -2), t.offset(2, 7, 2)))
					if (level.getBlockState(q).isAir() && q.distSqr(t.above(5)) < 7) level.setBlock(q, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2);
				look(p, Vec3.atCenterOf(o).add(0, 4, -6), Vec3.atCenterOf(o));
			});
			ctx.waitTicks(40);
			// The row before.
			view(ctx, server, "row_before", Vec3.atCenterOf(o).add(-1, 4.2, 12), Vec3.atCenterOf(o).add(-1, 1, 3));
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				for (int k = 0; k < KINDS.size(); k++) for (int g = 0; g < 3; g++) fire(level, GUNS[g], Vec3.atCenterOf(cell(k, g)), DIAG);
			});
			ctx.waitTicks(30);
			view(ctx, server, "row_after", Vec3.atCenterOf(o).add(-1, 4.2, 12), Vec3.atCenterOf(o).add(-1, 1, 3));
			// Each gun close: where it went in, and out the back.
			for (int g = 0; g < 3; g++) {
				final int gg = g;
				Vec3 c = Vec3.atCenterOf(cell(0, gg));
				view(ctx, server, "in_" + GUNS[g], c.add(-1.6, 1.1, 1.9), c.add(0.6, 0, 0));
				view(ctx, server, "out_" + GUNS[g], c.add(2.4, -0.1, -2.4), c.add(0.4, 0, 0));
			}
			Vec3 stone = Vec3.atCenterOf(cell(1, 2));
			view(ctx, server, "stone_awm", stone.add(-1.5, 1, 1.9), stone);
			// 2. The wall: .338 rounds where four logs meet until you see the red behind.
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				Vec3 m = Vec3.atLowerCornerOf(o.offset(-20, 2, 17));
				for (int i = 0; i < 9; i++) fire(level, "awm", m.add((i % 3 - 1) * 0.28, (i / 3 - 1) * 0.28, 0), new Vec3(0, 0, -1));
			});
			ctx.waitTicks(30);
			Vec3 wall = Vec3.atLowerCornerOf(o.offset(-20, 2, 17));
			view(ctx, server, "wall_through", wall.add(0, 0.1, 3.5), wall.add(0, 0, -6));
			view(ctx, server, "wall_side", wall.add(-3.2, 1.6, 3.2), wall);
			// 3. The tree: 1911 rounds at its edges, a few into its middle.
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				Vec3 trunk = Vec3.atCenterOf(o.offset(20, 2, 16));
				for (int i = 0; i < 6; i++) {
					fire(level, Guns.M1911, trunk.add(0.44, i * 0.13 - 0.3, 0.5), new Vec3(-0.2, 0, -1));
					fire(level, Guns.M1911, trunk.add(-0.46, i * 0.13 - 0.3, 0.5), new Vec3(0.25, 0.05, -1));
				}
				for (int i = 0; i < 5; i++) fire(level, Guns.M1911, trunk.add(0, 1, 0.5), new Vec3(0, 0, -1));
			});
			ctx.waitTicks(30);
			Vec3 trunk = Vec3.atCenterOf(o.offset(20, 2, 16));
			view(ctx, server, "tree_chipped", trunk.add(-1.2, 0.8, 2.6), trunk.add(0, 0.4, 0));
			// 4. From far away the row is drawn whole.
			view(ctx, server, "row_far", Vec3.atCenterOf(o).add(-1, 9, 46), Vec3.atCenterOf(o).add(-1, 1, 3));
			view(ctx, server, "row_near", Vec3.atCenterOf(o).add(-1, 3, 9), Vec3.atCenterOf(o).add(-1, 1, 3));
		}
	}
}
