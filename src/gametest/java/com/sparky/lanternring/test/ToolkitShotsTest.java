package com.sparky.lanternring.test;

import com.sparky.lanternring.toolkit.AxeChops;
import com.sparky.lanternring.toolkit.ChainsawCut;
import com.sparky.lanternring.toolkit.ChainsawItem;
import com.sparky.lanternring.toolkit.ThrownAxe;
import com.sparky.lanternring.toolkit.Toolkit;
import com.sparky.lanternring.toolkit.TreeFell;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT pictures: the chainsaw running in your hands and cutting into a trunk; the same tree falling and lying felled;
 * an axe's notch in a log; a thrown axe stuck in a plank wall; the chainsaw carried, seen from the front in third person.
 */
public class ToolkitShotsTest implements FabricClientGameTest {
	private static BlockPos O;

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(ServerPlayer p, Vec3 eye, Vec3 at) {
		Vec3 d = at.subtract(eye);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), eye.x, eye.y - 1.62, eye.z, Set.of(), yaw, pitch, true);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("toolkit_" + name).withSize(1280, 720));
	}

	private static void tree(ServerLevel level, BlockPos o) {
		for (int y = 0; y <= 6; y++) level.setBlock(o.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++)
				for (int y = 4; y <= 7; y++) {
					BlockPos p = o.offset(dx, y, dz);
					if (level.getBlockState(p).isAir() && Math.abs(dx) + Math.abs(dz) + (y == 7 ? 2 : 0) <= 3) level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 2);
				}
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamemode creative @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set 6000");
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(8);
				// Nothing over the picture but the hand: no coordinator panel, no chat.
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
			});
			server.runOnServer(s -> O = me(s).blockPosition().atY(150));
			BlockPos tree = O.offset(0, 0, -4), wall = O.offset(8, 0, 6);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int x = (O.getX() - 24) >> 4; x <= (O.getX() + 24) >> 4; x++) for (int z = (O.getZ() - 24) >> 4; z <= (O.getZ() + 24) >> 4; z++) level.setChunkForced(x, z, true);
				for (BlockPos p : BlockPos.betweenClosed(O.offset(-14, -1, -16), O.offset(14, 12, 16)))
					level.setBlock(p, p.getY() < O.getY() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
				tree(level, tree);
				for (int x = -1; x <= 1; x++) for (int y = 0; y < 3; y++) level.setBlock(wall.offset(x, y, 0), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
				level.setBlock(O.offset(-5, 0, -5), Blocks.BIRCH_LOG.defaultBlockState(), 2);
				level.setBlock(O.offset(-5, 1, -5), Blocks.BIRCH_LOG.defaultBlockState(), 2);
				ServerPlayer p = me(s);
				ItemStack saw = new ItemStack(Toolkit.CHAINSAW);
				saw.set(Toolkit.SAW_FUEL, ChainsawItem.TANK);
				ChainsawItem.set(saw, ChainsawItem.IDLE);
				p.setItemInHand(InteractionHand.MAIN_HAND, saw);
				look(p, new Vec3(tree.getX() + 0.5, O.getY() + 1.62, tree.getZ() + 2.3), new Vec3(tree.getX() + 0.5, O.getY() + 1.1, tree.getZ() + 0.5));
			});
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.waitTicks(30);
			shot(ctx, "saw_idle");
			// Cutting: a few ticks of the bar in the trunk (the kerf shows), the saw bucking.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				for (int i = 1; i <= 5; i++) ChainsawCut.tick(s.overworld(), p, p.getMainHandItem(), i * 2);
				ChainsawItem.set(p.getMainHandItem(), ChainsawItem.CUT_WOOD);
			});
			ctx.waitTicks(3);
			shot(ctx, "saw_cutting");
			// The tree goes: seen from the side as it falls, then lying.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ChainsawItem.set(p.getMainHandItem(), ChainsawItem.IDLE);
				TreeFell.fell(s.overworld(), tree.above(), new Vec3(0, 0, -1), p, p.getMainHandItem());
				look(p, new Vec3(tree.getX() + 9.5, O.getY() + 3, tree.getZ() - 1.5), new Vec3(tree.getX() + 0.5, O.getY() + 3, tree.getZ() - 2.5));
			});
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.waitTicks(31);
			shot(ctx, "tree_falling");
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				for (var t : s.overworld().getEntitiesOfClass(com.sparky.lanternring.toolkit.FallingTree.class, new net.minecraft.world.phys.AABB(tree).inflate(16)))
					com.sparky.lanternring.LanternRing.LOGGER.info("[toolkit shots] tree at {} way {} angle {} land {}; camera {} yaw {}", t.position(), t.way(), t.angle(t.age(0)), t.land(), p.position(), p.getYRot());
				look(p, new Vec3(tree.getX() + 0.5, O.getY() + 22, tree.getZ() - 2.5), new Vec3(tree.getX() + 0.5, O.getY(), tree.getZ() - 2.49));
			});
			ctx.waitTicks(16);
			shot(ctx, "tree_down_above");
			server.runOnServer(s -> look(me(s), new Vec3(tree.getX() + 7.5, O.getY() + 4, tree.getZ() - 1.5), new Vec3(tree.getX() + 0.5, O.getY() + 1, tree.getZ() - 6.5)));
			ctx.waitTicks(4);
			shot(ctx, "tree_down");
			// An axe's notch: three chops into the birch from the south.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
				look(p, new Vec3(O.getX() - 4.5, O.getY() + 1.62, O.getZ() - 3.2), new Vec3(O.getX() - 4.5, O.getY() + 0.5, O.getZ() - 4.5));
			});
			for (int i = 0; i < 3; i++) {
				server.runOnServer(s -> AxeChops.chop(me(s), O.offset(-5, 0, -5), Direction.SOUTH));
				ctx.waitTicks(14);
			}
			server.runOnServer(s -> AxeChops.chop(me(s), O.offset(-5, 0, -5), Direction.SOUTH));
			ctx.waitTicks(2);
			shot(ctx, "axe_notch");
			// A thrown axe in the plank wall.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ThrownAxe axe = new ThrownAxe(s.overworld(), p, new ItemStack(Items.IRON_AXE));
				axe.setPos(wall.getX() + 0.5, O.getY() + 1.4, wall.getZ() + 5.5);
				axe.shoot(0, 0.02, -1, 1.4f, 0);
				s.overworld().addFreshEntity(axe);
				look(p, new Vec3(wall.getX() + 2.5, O.getY() + 2.2, wall.getZ() + 2.5), new Vec3(wall.getX() + 0.5, O.getY() + 1.3, wall.getZ() + 0.6));
			});
			ctx.waitTicks(30);
			shot(ctx, "axe_stuck");
			// Third person, from the front: the chainsaw carried in both hands, running.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ItemStack saw = new ItemStack(Toolkit.CHAINSAW);
				saw.set(Toolkit.SAW_FUEL, ChainsawItem.TANK);
				ChainsawItem.set(saw, ChainsawItem.IDLE);
				p.setItemInHand(InteractionHand.MAIN_HAND, saw);
				p.teleportTo(s.overworld(), O.getX() + 0.5, O.getY(), O.getZ() + 4.5, Set.of(), 200, 10, true);
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(20);
			shot(ctx, "saw_third_person");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}
}
