package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.RingFlight;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTrips;
import com.sparky.lanternring.moon.MoonWorld;
import com.sparky.lanternring.moon.life.MoonBase;
import com.sparky.lanternring.moon.life.MoonGear;
import com.sparky.lanternring.moon.life.MoonLifeSave;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Two players land and the landing ground is a place: their pads, their flags, the board with their names, the house. Then
 * the suit, the launch pad, the ring's upgrades. What a player builds there is still there after the base is raised again,
 * after others land on it and after the world is closed and opened.
 */
public class MoonBaseTest implements FabricClientGameTest {
	private static void yes(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	static void shot(ClientGameTestContext ctx, TestSingleplayerContext world, String name, double x, double y, double z, float yaw, float pitch) {
		world.getServer().runCommand("gamemode spectator Player0");
		world.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in lanternring:moon run tp Player0 %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
		ctx.waitTicks(30);
		world.getConnection().waitForChunksRender(false, 2400);
		ctx.waitTicks(12);
		ctx.takeScreenshot("life_" + name);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		TestWorldSave save;
		BlockPos[] built = new BlockPos[2];
		BlockPos base;
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("time set 3000");
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(10);
				mc.options.fov().set(80);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			world.getServer().runOnServer(server -> {
				MoonSettings.TRIP.set(30);
				me(server).getInventory().add(new ItemStack(ModRegistry.POWER_RING));
				// The Star Drive halves the trip, the Helium Cell the costs (by a third).
				yes(MoonGear.tripTicks(me(server), 1800) == 1800, "trip already fast");
				for (var up : new net.minecraft.world.item.Item[] {MoonGear.STAR_DRIVE, MoonGear.HELIUM_CELL, MoonGear.MOONSTONE_HEART}) {
					ItemStack held = new ItemStack(up);
					me(server).setItemInHand(InteractionHand.OFF_HAND, held);
					up.use(me(server).level(), me(server), InteractionHand.OFF_HAND);
				}
				yes(MoonGear.tripTicks(me(server), 1800) == 900, "the Star Drive does not halve the trip");
				ItemStack ring = RingFlight.findRing(me(server));
				yes(MoonGear.has(ring, MoonGear.CELL) && MoonGear.has(ring, MoonGear.HEART), "upgrades not in the ring");
				int pays = MoonGear.pays(ring, 300);
				yes(pays >= 200 && pays <= 201, "the Helium Cell pays " + pays + " of 300");
				me(server).setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			});
			UUID friend = world.getServer().computeOnServer(server -> MoonFlightTest.friend(server, 4, 345, 4));
			world.getServer().runCommand("tp Player0 0 345 0");
			ctx.waitTicks(5);
			world.getServer().runOnServer(server -> {
				MoonTrips.start(me(server));
				MoonTrips.start(server.getPlayerList().getPlayer(friend));
			});
			for (int i = 0; i < 2600; i++) {
				world.getServer().runOnServer(server -> MoonFlightTest.carry(server, friend));
				ctx.waitTick();
				if (i > 60 && i % 10 == 0 && world.getServer().computeOnServer(s -> !MoonTrips.travelling(me(s)) && !MoonTrips.travelling(s.getPlayerList().getPlayer(friend)))) break;
			}
			ctx.waitTicks(45);
			base = world.getServer().computeOnServer(server -> {
				ServerPlayer me = me(server), kai = server.getPlayerList().getPlayer(friend);
				yes(MoonWorld.is(me.level()) && MoonWorld.is(kai.level()), "not both on the moon");
				ServerLevel moon = me.level();
				MoonLifeSave s = MoonLifeSave.get(server);
				yes(s.base.isPresent(), "no base");
				yes(s.crew.size() == 2, "crew is " + s.crew.size());
				for (ServerPlayer p : new ServerPlayer[] {me, kai}) {
					BlockPos pad = s.crew.get(p.getUUID()).pad.orElseThrow(() -> new AssertionError("no pad for " + p.getPlainTextName()));
					yes(moon.getBlockState(pad.below()).is(MoonGear.PAD), "no pad under " + p.getPlainTextName());
					yes(moon.getBlockState(pad.offset(2, 0, 2)).is(MoonGear.PAD_LIGHT), "pad not lit");
				}
				BlockPos b = s.base.get();
				int flags = 0;
				for (BlockPos p : BlockPos.betweenClosed(b.offset(-16, -5, -16), b.offset(16, 6, 16))) if (moon.getBlockState(p).is(MoonGear.CREW_FLAG)) flags++;
				yes(flags == 2, flags + " flags for two players");
				String board = "";
				for (Display.TextDisplay t : moon.getEntitiesOfClass(Display.TextDisplay.class, new AABB(b).inflate(16))) board += t.getText().getString() + "|";
				LanternRing.LOGGER.info("MOONLIFE board: {}", board.replace('\n', '/'));
				yes(board.contains("WHO IS HERE") && board.contains("Kai  here") && board.contains("WHAT WE FOUND"), "the board says " + board);
				kai.teleportTo(b.getX() + 2.5, b.getY(), b.getZ() - 4.5);
				kai.setYHeadRot(180);
				return b;
			});
			int x = base.getX(), y = base.getY(), z = base.getZ();
			shot(ctx, world, "base_from_above", x - 14, y + 20, z + 30, 205, 32);
			shot(ctx, world, "base_board", x + 0.5, y + 1.4, z - 3.6, 180, -2);
			shot(ctx, world, "base_flags", x + 4.5, y + 0.3, z + 2.5, 306, -4);
			shot(ctx, world, "base_house", x + 12, y + 3, z + 14, 238, 4);
			shot(ctx, world, "base_house_inside", x + 23.5, y + 1.2, z + 4.5, 270, 6);
			BlockPos pad = world.getServer().computeOnServer(s -> MoonLifeSave.get(s).crew.get(me(s).getUUID()).pad.get());
			shot(ctx, world, "base_pad", pad.getX() - 4, pad.getY() + 3, pad.getZ() - 5, 320, 30);

			// The suit: worn, and its boost pack. The launch pad: as high as it says.
			world.getServer().runCommand("gamemode survival Player0");
			world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + (x + 0.5) + " " + (y + 1) + " " + (z + 6.5) + " 160 6");
			world.getServer().runOnServer(server -> {
				ServerPlayer p = me(server);
				p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(MoonGear.HELMET));
				p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(MoonGear.CHEST));
				p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(MoonGear.LEGS));
				p.setItemSlot(EquipmentSlot.FEET, new ItemStack(MoonGear.BOOTS));
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MoonGear.PICK));
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(25);
			ctx.takeScreenshot("life_suit_front");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(3);
			ctx.takeScreenshot("life_suit_back");
			double plain = jump(ctx, false), boosted = jump(ctx, true);
			LanternRing.LOGGER.info("MOONLIFE jump {} blocks, with the boost pack {}", plain, boosted);
			yes(plain > 2 && boosted > plain + 2.5, "boost pack: " + plain + " then " + boosted);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			float health = ctx.computeOnClient(mc -> mc.player.getHealth());
			world.getServer().runCommand("execute in lanternring:moon run tp Player0 " + (x + 5.5) + " " + (y + 0.2) + " " + (z + 5.5) + " 160 20");
			double top = 0;
			for (int i = 0; i < 90; i++) {
				ctx.waitTick();
				top = Math.max(top, ctx.computeOnClient(mc -> mc.player.getY()) - y);
				if (i == 34) ctx.takeScreenshot("life_launch_pad_up");
			}
			LanternRing.LOGGER.info("MOONLIFE launch pad threw {} blocks", top);
			yes(top > 10 && top < 14.5, "the launch pad threw " + top + " blocks, not 12");
			yes(ctx.computeOnClient(mc -> mc.player.getHealth()) >= health, "hurt by the fall in the suit's boots");

			// A door of light lets people through and stops everything else.
			world.getServer().runOnServer(server -> {
				ServerLevel moon = me(server).level();
				BlockPos door = base.offset(28 - 7 - 1, 0, 4);
				for (int h = 0; h < 6 && !moon.getBlockState(door).is(MoonGear.LIGHT_DOOR); h++) door = door.above();
				for (int h = 0; h < 12 && !moon.getBlockState(door).is(MoonGear.LIGHT_DOOR); h++) door = door.below();
				yes(moon.getBlockState(door).is(MoonGear.LIGHT_DOOR), "no door of light in the house");
				var zombie = EntityTypes.ZOMBIE.create(moon, EntitySpawnReason.COMMAND);
				var s = moon.getBlockState(door);
				yes(s.getCollisionShape(moon, door, net.minecraft.world.phys.shapes.CollisionContext.of(me(server))).isEmpty(), "the light door stops people");
				yes(!s.getCollisionShape(moon, door, net.minecraft.world.phys.shapes.CollisionContext.of(zombie)).isEmpty(), "the light door lets a zombie in");
			});

			// Something he builds: on the round, and right on his own landing spot.
			world.getServer().runOnServer(server -> {
				ServerLevel moon = me(server).level();
				built[0] = base.offset(4, 0, -3);
				built[1] = pad;
				for (BlockPos p : built) for (int h = 0; h < 3; h++) moon.setBlock(p.above(h), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				MoonBase.raise(moon, base);
				MoonBase.landed(me(server), pad.above(3));
				ServerPlayer kai = server.getPlayerList().getPlayer(friend);
				server.getPlayerList().remove(kai);
			});
			ctx.waitTicks(20);
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			ctx.waitFor(mc -> mc.level != null && mc.player != null && mc.gui.screen() == null, 1200);
			ctx.waitTicks(60);
			world.getServer().runOnServer(server -> {
				ServerLevel moon = server.getLevel(MoonWorld.MOON);
				for (BlockPos p : built) for (int h = 0; h < 3; h++) yes(moon.getBlockState(p.above(h)).is(Blocks.GOLD_BLOCK), "what he built is gone at " + p.above(h));
				MoonLifeSave s = MoonLifeSave.get(server);
				yes(s.crew.size() == 2 && s.base.isPresent(), "the crew or the base was forgotten");
				StringBuilder board = new StringBuilder();
				for (Display.TextDisplay t : moon.getEntitiesOfClass(Display.TextDisplay.class, new AABB(base).inflate(16))) board.append(t.getText().getString()).append('|');
				yes(board.toString().contains("Kai  away"), "after reopening the board says " + board);
			});
			shot(ctx, world, "base_after_reopening", base.getX() + 12, base.getY() + 6, base.getZ() + 10, 130, 22);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
		}
		MoonSettings.TRIP.set(MoonSettings.TRIP.start);
		LanternRing.LOGGER.info("MOONLIFE base test done");
		yes(!MoonClient.flying(), "still flying");
	}

	/** How high one jump goes, with or without a second press at the top. */
	private static double jump(ClientGameTestContext ctx, boolean twice) {
		ctx.waitFor(mc -> mc.player.onGround(), 200);
		ctx.waitTicks(50);
		double from = ctx.computeOnClient(mc -> mc.player.getY()), top = from;
		ctx.getInput().holdKeyFor(o -> o.keyJump, 2);
		for (int i = 0; i < 70; i++) {
			if (twice && i == 14) ctx.getInput().holdKeyFor(o -> o.keyJump, 2);
			ctx.waitTick();
			if (twice && i == 19) ctx.takeScreenshot("life_suit_boost");
			top = Math.max(top, ctx.computeOnClient(mc -> mc.player.getY()));
		}
		return top - from;
	}
}
