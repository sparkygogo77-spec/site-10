package com.sparky.lanternring.test;

import com.sparky.lanternring.client.input.aimzones.AimZoneScreen;
import com.sparky.lanternring.client.input.aimzones.AimZonesClient;
import com.sparky.lanternring.toolkit.TreeFell;
import com.sparky.lanternring.trees.rip.TreeRip;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP pictures: a birch tearing out by the roots; three birches hovering in a fan, first person; one thrown, in
 * flight at a zombie; the zombie pinned on the stuck tree; a redwood dragged behind him (third person) and one felled
 * with cows running; the aim zones drawn on the view, and the screen where he drags their sizes.
 */
public class TreeRipShotsTest implements FabricClientGameTest {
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
		ctx.takeScreenshot(TestScreenshotOptions.of("treerip_" + name).withSize(1280, 720));
	}

	/** A picture with the HUD or a screen in it, at the window's own size (the HUD is laid out for the window, not a bigger picture). */
	private static void hud(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("treerip_" + name));
	}

	private static void tree(ServerLevel level, BlockPos o, Block log, Block leaves, int tall, int wide) {
		for (int y = 0; y < tall; y++) for (int dx = 0; dx < wide; dx++) for (int dz = 0; dz < wide; dz++) level.setBlock(o.offset(dx, y, dz), log.defaultBlockState(), 2);
		int r = wide == 1 ? 2 : 3;
		for (int dx = -r; dx < r + wide; dx++)
			for (int dz = -r; dz < r + wide; dz++)
				for (int y = tall - 3; y <= tall; y++) {
					BlockPos p = o.offset(dx, y, dz);
					int ex = dx < 0 ? -dx : Math.max(0, dx - wide + 1), ez = dz < 0 ? -dz : Math.max(0, dz - wide + 1);
					if (level.getBlockState(p).isAir() && ex + ez + (y == tall ? 2 : 0) <= r + 1) level.setBlock(p, leaves.defaultBlockState(), 2);
				}
	}

	private static <T extends Mob> T mob(ServerLevel level, EntityType<T> type, Vec3 at, float yaw, boolean ai) {
		T m = type.create(level, EntitySpawnReason.COMMAND);
		m.snapTo(at.x, at.y, at.z, yaw, 0);
		m.setNoAi(!ai);
		m.setPersistenceRequired();
		level.addFreshEntity(m);
		return m;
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
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
			});
			server.runOnServer(s -> O = me(s).blockPosition().atY(150));
			// Three birches ahead, a stone wall beyond, a redwood off to the side with cows, a second redwood to drag.
			BlockPos b1 = O.offset(-4, 0, -5), b2 = O.offset(0, 0, -6), b3 = O.offset(4, 0, -5), red = O.offset(18, 0, -14), drag = O.offset(-16, 0, -6);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int x = (O.getX() - 40) >> 4; x <= (O.getX() + 40) >> 4; x++) for (int z = (O.getZ() - 40) >> 4; z <= (O.getZ() + 40) >> 4; z++) level.setChunkForced(x, z, true);
				for (BlockPos p : BlockPos.betweenClosed(O.offset(-30, -5, -40), O.offset(34, 26, 16))) {
					int y = p.getY() - O.getY();
					level.setBlock(p, y < -4 ? Blocks.STONE.defaultBlockState() : y < -1 ? Blocks.DIRT.defaultBlockState() : y == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: Blocks.AIR.defaultBlockState(), 2);
				}
				tree(level, b1, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 8, 1);
				tree(level, b2, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 9, 1);
				tree(level, b3, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 8, 1);
				tree(level, red, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 18, 2);
				tree(level, drag, Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES, 12, 2);
				// Bare hands: the power wants an empty hand.
				me(s).getInventory().clearContent();
				look(me(s), new Vec3(O.getX() + 0.5, O.getY() + 1.62, O.getZ() + 2.5), new Vec3(b2.getX() + 0.5, O.getY() + 2.5, b2.getZ() + 0.5));
			});
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.waitTicks(30);
			// 1. The middle birch tearing out: roots and soil coming up with it.
			server.runOnServer(s -> TreeRip.rip(me(s), b2.above(2)));
			ctx.waitTicks(8);
			shot(ctx, "1_rip_roots");
			ctx.waitTicks(40);
			// 2. The other two: three in a fan, nine blocks out, points at the crosshair.
			server.runOnServer(s -> TreeRip.rip(me(s), b1.above(2)));
			ctx.waitTicks(14);
			server.runOnServer(s -> TreeRip.rip(me(s), b3.above(2)));
			ctx.waitTicks(10);
			server.runOnServer(s -> look(me(s), new Vec3(O.getX() + 0.5, O.getY() + 1.62, O.getZ() + 2.5), new Vec3(O.getX() + 0.5, O.getY() + 1.4, O.getZ() - 24)));
			ctx.waitTicks(50);
			shot(ctx, "2_fan_of_three");
			// 3. A zombie down the line; one thrown at it, in flight.
			Mob[] z = {null};
			server.runOnServer(s -> {
				z[0] = mob(s.overworld(), EntityTypes.ZOMBIE, new Vec3(O.getX() + 0.5, O.getY(), O.getZ() - 22.5), 0, false);
				z[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
				z[0].setHealth(400);
				z[0].setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
				look(me(s), new Vec3(O.getX() + 0.5, O.getY() + 1.62, O.getZ() + 2.5), z[0].getBoundingBox().getCenter());
			});
			ctx.waitTicks(20);
			hud(ctx, "3a_aim_at_zombie");
			server.runOnServer(s -> TreeRip.throwOne(me(s)));
			ctx.waitTicks(3);
			hud(ctx, "3b_thrown");
			ctx.waitTicks(30);
			// 4. From the side: the zombie on the point where it stuck.
			server.runOnServer(s -> {
				TreeRip.dropAll(me(s));
				Vec3 at = z[0].position();
				look(me(s), at.add(7, 2.4, 3), at.add(0, 1, 0));
			});
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.waitTicks(10);
			shot(ctx, "4_zombie_pinned");
			// 5. The dark oak rips as a massive chunk: dragged behind him, third person.
			server.runOnServer(s -> {
				look(me(s), new Vec3(drag.getX() + 4.5, O.getY() + 1.62, drag.getZ() + 1), new Vec3(drag.getX() + 1, O.getY() + 3, drag.getZ() + 1));
				TreeRip.rip(me(s), drag.above(3));
			});
			ctx.waitTicks(60);
			server.runOnServer(s -> me(s).teleportTo(s.overworld(), drag.getX() + 6.5, O.getY(), drag.getZ() + 6.5, Set.of(), 135, 38, true));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(40);
			shot(ctx, "5_redwood_dragged");
			server.runOnServer(s -> TreeRip.attack(me(s)));
			ctx.waitTicks(7);
			shot(ctx, "5b_redwood_swing");
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			// 6. A redwood felled; the cows near where it lands run.
			server.runOnServer(s -> {
				TreeRip.use(me(s));
				ServerLevel level = s.overworld();
				for (int i = 0; i < 5; i++) mob(level, EntityTypes.COW, new Vec3(red.getX() - 4 + i * 2.5, O.getY(), red.getZ() - 13.5 + (i % 2) * 2), 0, true);
				look(me(s), new Vec3(red.getX() + 16, O.getY() + 6, red.getZ() - 6), new Vec3(red.getX(), O.getY() + 3, red.getZ() - 9));
				TreeFell.fell(level, red.above(), new Vec3(0, 0, -1), null, net.minecraft.world.item.ItemStack.EMPTY);
			});
			ctx.waitTicks(30);
			shot(ctx, "6a_redwood_falling");
			ctx.waitTicks(36);
			shot(ctx, "6b_cows_running");
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			// 7. The aim zones on the view (all of them drawn), a birch and a zombie in sight.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				tree(level, O.offset(-3, 0, -9), Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 8, 1);
				Mob m = mob(level, EntityTypes.ZOMBIE, new Vec3(O.getX() + 3.5, O.getY(), O.getZ() - 14.5), 180, false);
				m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
				look(me(s), new Vec3(O.getX() + 0.5, O.getY() + 1.62, O.getZ() + 3.5), new Vec3(O.getX() + 0.6, O.getY() + 1.8, O.getZ() - 10));
			});
			ctx.runOnClient(mc -> AimZonesClient.set(AimZonesClient.sizes().withOverlay(2)));
			ctx.waitTicks(20);
			hud(ctx, "7_zones_on_view");
			ctx.runOnClient(mc -> mc.setScreenAndShow(new AimZoneScreen(null)));
			ctx.waitTicks(10);
			hud(ctx, "8_zone_screen");
			// Wider zones (as if he dragged both rings out): the rings grow.
			ctx.runOnClient(mc -> {
				AimZonesClient.set(AimZonesClient.sizes().withTreeGrab(5).withMobDeg(20));
				mc.setScreenAndShow(new AimZoneScreen(null));
			});
			ctx.waitTicks(4);
			hud(ctx, "8b_zones_wider");
			ctx.runOnClient(mc -> {
				mc.setScreenAndShow(null);
				AimZonesClient.set(com.sparky.lanternring.input.aimzones.AimZones.Sizes.DEFAULT);
			});
		}
	}
}
