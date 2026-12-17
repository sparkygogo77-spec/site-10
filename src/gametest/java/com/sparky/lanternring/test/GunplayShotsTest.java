package com.sparky.lanternring.test;

import com.sparky.lanternring.gunplay.Grenade;
import com.sparky.lanternring.gunplay.Gunplay;
import com.sparky.lanternring.gunplay.SpecialGuns;
import com.sparky.lanternring.gunplay.WallChalk;
import com.sparky.lanternring.zombies.Guns;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNPLAY pictures: chalk guns on a wall (and the shimmer when one sells), the four grenades on the floor, each new gun in
 * the hand, then what the special guns do: a pup, a husk floating away, a rift tearing the ground, a smoke cloud.
 */
public class GunplayShotsTest implements FabricClientGameTest {
	private static BlockPos o;
	private static final List<Grenade> NADES = new ArrayList<>();
	private static final Mob[] PUP = new Mob[2];

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), yaw, pitch, true);
		p.setDeltaMovement(Vec3.ZERO);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("gunplay_" + name).withSize(1280, 720));
	}

	private static void view(ClientGameTestContext ctx, TestServerContext server, String name, Vec3 from, Vec3 at) {
		server.runOnServer(s -> look(me(s), from, at));
		ctx.waitTicks(8);
		shot(ctx, name);
	}

	private static Vec3 c(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static Mob mob(ServerLevel level, EntityType<? extends Mob> type, Vec3 at) {
		Mob m = type.create(level, EntitySpawnReason.COMMAND);
		m.snapTo(at.x, at.y, at.z, 180, 0);
		m.setPersistenceRequired();
		level.addFreshEntity(m);
		return m;
	}

	/** Fire a special gun from where the player stands at a point. */
	private static void fire(ServerPlayer p, String gun, Vec3 from, Vec3 at) {
		look(p, from, at);
		ItemStack st = Guns.stack(gun);
		p.setItemInHand(InteractionHand.MAIN_HAND, st);
		SpecialGuns.fire(p, Guns.byId(gun), st, true);
	}

	private static void mode(MinecraftServer s, GameType t) {
		ServerPlayer p = me(s);
		p.setGameMode(t);
		p.getAbilities().flying = true;
		p.onUpdateAbilities();
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set 6000");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.renderDistance().set(10));
			server.runOnServer(s -> {
				mode(s, GameType.SPECTATOR);
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(150);
				for (BlockPos q : BlockPos.betweenClosed(o.offset(-24, 0, -12), o.offset(24, 14, 40))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
				for (int x = -24; x <= 24; x++) for (int z = -12; z <= 40; z++) level.setBlock(o.offset(x, 0, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				// A wall along the north edge, three chalk guns on it.
				for (int x = -9; x <= 9; x++) for (int y = 1; y <= 5; y++) level.setBlock(o.offset(x, y, -4), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				String[] guns = {"m16", "lift_gun", "rift_cannon"};
				for (int i = 0; i < 3; i++) {
					BlockPos at = o.offset(i * 5 - 5, 2, -3);
					level.setBlock(at, Gunplay.CHALK.defaultBlockState().setValue(WallChalk.ChalkBlock.FACING, Direction.SOUTH), 3);
					if (level.getBlockEntity(at) instanceof WallChalk.Chalk ch) ch.gun(guns[i]);
				}
				// A sand wall to the east for the rift to tear.
				for (int z = 10; z <= 16; z++) for (int y = 1; y <= 3; y++) level.setBlock(o.offset(14, y, z), Blocks.SAND.defaultBlockState(), 2);
				look(p, c(0, 3, 6), c(0, 2, -3));
			});
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			// 1. Chalk on the wall, then one sells and shimmers.
			view(ctx, server, "chalk_wall", c(0, 2.6, 7), c(0, 2.4, -3.5));
			view(ctx, server, "chalk_close", c(-4.4, 2.6, 0.6), c(-5, 2.5, -3.5));
			server.runOnServer(s -> {
				mode(s, GameType.CREATIVE);
				ServerPlayer p = me(s);
				if (p.level().getBlockEntity(o.offset(0, 2, -3)) instanceof WallChalk.Chalk ch) ch.buy(p);
				look(p, c(0, 2.6, 1.2), c(0, 2.4, -3.5));
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			});
			ctx.waitTicks(5);
			shot(ctx, "chalk_shimmer");
			// 2. The four grenades on the floor (long fuses, taken away after).
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				for (int k = 0; k < 4; k++) {
					Grenade g = Grenade.thrown(p, k, 1200, 0);
					g.setPos(c(k * 0.6 - 0.9, 1.05, 6).x, o.getY() + 1.05, c(0, 0, 6).z);
					g.setDeltaMovement(Vec3.ZERO);
					p.level().addFreshEntity(g);
					NADES.add(g);
				}
			});
			view(ctx, server, "grenades", c(0, 2.2, 8.2), c(0, 1.1, 6));
			server.runOnServer(s -> {
				NADES.forEach(g -> g.discard());
				NADES.clear();
			});
			// 3. Each new gun in the hand (HUD back on to draw the hand).
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			// 🔭 GUNREFINE4: the panel and the chat sit in the middle of the view; off, so the guns and the M16's sights show.
			ctx.runOnClient(mc -> {
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.gui.hud.getChat().clearMessages(false);
			});
			for (String g : new String[] {"m16", "lift_gun", "pup_ray", "vacuum_gun", "rift_cannon"}) {
				server.runOnServer(s -> {
					ServerPlayer p = me(s);
					p.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(g));
					look(p, c(0, 2.6, 8), c(0, 2.2, -3));
				});
				ctx.waitTicks(30);
				shot(ctx, "hand_" + g);
				if (g.equals("m16")) {
					// 🔭 GUNREFINE4: down the M16's irons, the front post must sit in the middle of the rear peep's hole.
					ctx.getInput().holdKey(k -> k.keyUse);
					ctx.waitTicks(26);
					shot(ctx, "aim_m16");
					ctx.getInput().releaseKey(k -> k.keyUse);
					ctx.waitTicks(10);
				}
			}
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Gunplay.FRAG));
				look(p, c(0, 2.6, 8), c(0, 2.2, -3));
			});
			ctx.waitTicks(20);
			shot(ctx, "hand_frag");
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			// 4. What they do. Pup ray: a husk next to a normal one.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				Mob small = PUP[0] = mob(level, EntityTypes.HUSK, c(-8, 1, 14)), big = mob(level, EntityTypes.HUSK, c(-6, 1, 14));
				big.setNoAi(true);
				small.setNoAi(true);
				fire(p, "pup_ray", c(-8, 2.4, 20), c(-8, 1.9, 14));
			});
			ctx.waitTicks(25);
			server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
			server.runOnServer(s -> look(me(s), c(-7, 1.8, 17), PUP[0].position().add(1, 0.2, 0)));
			ctx.waitTicks(8);
			shot(ctx, "pup");
			// Lift gun: a husk floats off.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				PUP[1] = mob(p.level(), EntityTypes.HUSK, c(0, 1, 18));
				fire(p, "lift_gun", c(0, 2.4, 24), c(0, 1.9, 18));
			});
			ctx.waitTicks(30);
			server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
			server.runOnServer(s -> look(me(s), c(0, 2, 25), PUP[1].position()));
			ctx.waitTicks(6);
			shot(ctx, "lift");
			// Rift cannon at the sand wall: open, then the burst.
			server.runOnServer(s -> fire(me(s), "rift_cannon", c(6, 2.4, 13), c(14, 2, 13)));
			ctx.waitTicks(22);
			server.runOnServer(s -> me(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
			view(ctx, server, "rift_open", c(8, 4, 20), c(13, 2, 13));
			ctx.waitTicks(30);
			shot(ctx, "rift_pull");
			ctx.waitTicks(30);
			view(ctx, server, "rift_after", c(8, 4, 20), c(13, 1.5, 13));
			// Smoke: a short fuse, then the cloud.
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				Grenade g = Grenade.thrown(p, Grenade.SMOKE, 4, 0);
				g.setPos(c(-12, 1.05, 30).x, o.getY() + 1.05, c(0, 0, 30).z);
				g.setDeltaMovement(Vec3.ZERO);
				p.level().addFreshEntity(g);
			});
			ctx.waitTicks(70);
			view(ctx, server, "smoke", c(-12, 3, 38), c(-12, 1.5, 30));
		}
	}
}
