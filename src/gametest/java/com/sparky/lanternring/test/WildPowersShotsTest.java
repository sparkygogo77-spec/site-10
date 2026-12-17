package com.sparky.lanternring.test;

import com.sparky.lanternring.guns.wild.ChainHarpoonItem;
import com.sparky.lanternring.guns.wild.GravityGrenade;
import com.sparky.lanternring.guns.wild.RailRifleItem;
import com.sparky.lanternring.powers.wild.MeteorDrop;
import com.sparky.lanternring.powers.wild.Wild;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS pictures for the rating round: each of the four in your hand, then at work. The rifle held, a zombie pinned on
 * a spike to a log wall with the hot hole; the harpoon in hand and a pig hooked on its chain; the harpoon seen from the front in
 * third person; the meteor core in hand, a landing with its chunks in the air and the crater after; the well holding pigs and
 * torn-up blocks in its ball; every new thing lying on the ground in a row as a test world gets them.
 */
public class WildPowersShotsTest implements FabricClientGameTest {
	private static BlockPos O;

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(ServerPlayer p, Vec3 eye, Vec3 at) {
		Vec3 d = at.subtract(eye);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.getAbilities().flying = true;
		p.onUpdateAbilities();
		p.teleportTo(p.level(), eye.x, eye.y - 1.62, eye.z, Set.of(), yaw, pitch, true);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTick();
		ctx.takeScreenshot(TestScreenshotOptions.of("wild_" + name).withSize(1280, 720));
	}

	private static Mob mob(ServerLevel level, EntityType<? extends Mob> type, Vec3 at, float yaw) {
		Mob m = type.create(level, EntitySpawnReason.COMMAND);
		m.snapTo(at.x, at.y, at.z, yaw, 0);
		m.setPersistenceRequired();
		m.setNoAi(true);
		level.addFreshEntity(m);
		return m;
	}

	private static void hold(ServerPlayer p, ItemStack s) {
		p.setItemInHand(InteractionHand.MAIN_HAND, s);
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
			BlockPos wall = O.offset(0, 0, -8);
			List<Mob> pinned = new ArrayList<>();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int x = (O.getX() - 32) >> 4; x <= (O.getX() + 32) >> 4; x++) for (int z = (O.getZ() - 32) >> 4; z <= (O.getZ() + 32) >> 4; z++) level.setChunkForced(x, z, true);
				for (BlockPos p : BlockPos.betweenClosed(O.offset(-24, -6, -24), O.offset(24, 30, 24)))
					level.setBlock(p, p.getY() < O.getY() - 1 ? Blocks.DIRT.defaultBlockState() : p.getY() < O.getY() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
				for (int x = -3; x <= 3; x++) for (int y = 0; y < 4; y++) level.setBlock(wall.offset(x, y, 0), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
				ServerPlayer p = me(s);
				hold(p, new ItemStack(Wild.RAIL_RIFLE));
				look(p, new Vec3(O.getX() + 0.5, O.getY() + 1.62, O.getZ() + 3.5), new Vec3(O.getX() + 0.5, O.getY() + 1.4, wall.getZ() + 0.5));
			});
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.waitTicks(20);
			shot(ctx, "rifle_in_hand");
			// The shot: a zombie two blocks off the wall, pinned there.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = me(s);
				Mob z = mob(level, EntityTypes.ZOMBIE, new Vec3(O.getX() + 0.5, O.getY(), wall.getZ() + 2.5), 0);
				pinned.add(z);
				Vec3 at = z.getBoundingBox().getCenter().add(0, 0.2, 0);
				RailRifleItem.fire(level, p, p.getEyePosition(), at.subtract(p.getEyePosition()));
			});
			ctx.waitTicks(6);
			shot(ctx, "rifle_pinned");
			server.runOnServer(s -> look(me(s), new Vec3(O.getX() + 3.2, O.getY() + 1.8, wall.getZ() + 2.6), new Vec3(O.getX() + 0.5, O.getY() + 1.2, wall.getZ() + 0.9)));
			ctx.waitTicks(4);
			shot(ctx, "rifle_pinned_close");
			// The harpoon: in hand, then a pig hooked out on its chain.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = me(s);
				hold(p, new ItemStack(Wild.CHAIN_HARPOON));
				Mob pig = mob(level, EntityTypes.PIG, new Vec3(O.getX() + 8.5, O.getY(), O.getZ() + 8.5), 0);
				look(p, new Vec3(O.getX() + 0.5, O.getY() + 1.62, O.getZ() + 8.5), pig.getBoundingBox().getCenter());
			});
			ctx.waitTicks(10);
			shot(ctx, "harpoon_in_hand");
			server.runOnServer(s -> ChainHarpoonItem.fire(s.overworld(), me(s)));
			ctx.waitTicks(12);
			shot(ctx, "harpoon_hooked");
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				p.teleportTo(s.overworld(), O.getX() + 0.5, O.getY(), O.getZ() + 8.5, Set.of(), 300, 5, true);
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(10);
			shot(ctx, "harpoon_third_person");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			// The meteor core, then a landing 30 blocks down onto open grass with pigs round it.
			BlockPos land = O.offset(-12, 0, 10);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = me(s);
				Harpoon2.letGo(p);
				hold(p, new ItemStack(Wild.METEOR_CORE));
				look(p, new Vec3(land.getX() + 0.5, O.getY() + 1.62, land.getZ() + 12.5), Vec3.atCenterOf(land));
				for (int i = 0; i < 5; i++) mob(level, EntityTypes.PIG, Vec3.atBottomCenterOf(land).add(Math.cos(i * 1.3) * 5, 0, Math.sin(i * 1.3) * 5), i * 70);
			});
			ctx.waitTicks(8);
			shot(ctx, "meteor_core_in_hand");
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				p.teleportTo(s.overworld(), land.getX() + 0.5, O.getY() + 30, land.getZ() + 0.5, Set.of(), 0, 80, true);
				MeteorDrop.land(s.overworld(), p, new MeteorDrop.Dive(O.getY() + 30), Vec3.atBottomCenterOf(land));
				look(p, new Vec3(land.getX() + 0.5, O.getY() + 5, land.getZ() + 15.5), Vec3.atCenterOf(land));
			});
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			ctx.waitTicks(6);
			shot(ctx, "meteor_landing");
			ctx.waitTicks(60);
			shot(ctx, "meteor_crater");
			// The well: pigs and a patch of sand round it, seen mid-pull.
			BlockPos well = O.offset(12, 0, 10);
			GravityGrenade[] g = new GravityGrenade[1];
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = me(s);
				for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setBlock(well.offset(x, -1, z), Blocks.SAND.defaultBlockState(), 2);
				for (int i = 0; i < 4; i++) mob(level, EntityTypes.PIG, Vec3.atBottomCenterOf(well).add(Math.cos(i * 1.6) * 5, 0, Math.sin(i * 1.6) * 5), i * 90);
				g[0] = new GravityGrenade(level, p, new ItemStack(Wild.GRAVITY_GRENADE_ITEM));
				g[0].setPos(well.getX() + 0.5, O.getY() + 2, well.getZ() + 0.5);
				g[0].shoot(0, -1, 0, 0.5f, 0);
				level.addFreshEntity(g[0]);
				look(p, new Vec3(well.getX() + 0.5, O.getY() + 4, well.getZ() + 12.5), new Vec3(well.getX() + 0.5, O.getY() + 1.6, well.getZ() + 0.5));
			});
			ctx.waitTicks(50);
			shot(ctx, "well_pulling");
			ctx.waitTicks(42);
			shot(ctx, "well_fling");
			// Every new thing on the ground, as a test world gets them at spawn.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				Wild.lay(s.overworld(), O.offset(-3, 0, 4));
				look(p, new Vec3(O.getX() + 2.0, O.getY() + 2.4, O.getZ() + 8.5), new Vec3(O.getX() + 2.0, O.getY(), O.getZ() + 4.5));
			});
			ctx.waitTicks(20);
			shot(ctx, "kit_at_spawn");
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
		}
	}

	/** Lets go of the harpoon (server). */
	private static final class Harpoon2 {
		static void letGo(ServerPlayer p) {
			var h = ChainHarpoonItem.out(p);
			if (h != null) h.letGo();
		}
	}
}
