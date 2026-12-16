package com.sparky.lanternring.test;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.flight.slam.FlySlam;
import com.sparky.lanternring.flight.slam.SlamNet;
import com.sparky.lanternring.item.PowerRingItem;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🛬 FLYSLAM pictures: the real game, the player flying with the ring low over a grass field into a zombie. Each stage seen
 * through his eyes and from behind him: the catch, holding it out, dragging it face down through the grass, through a dirt
 * hill and an oak, the steep dive that buries it, and the zombie left in the ground as someone standing by sees it.
 */
public class FlySlamShotsTest implements FabricClientGameTest {
	private static BlockPos o;
	private static Mob zombie;
	private static Vec3 pos;
	private final List<String> notes = new ArrayList<>();

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void place(ServerPlayer p, Vec3 at, float yaw, float pitch) {
		p.getAbilities().mayfly = true;
		p.getAbilities().flying = true;
		p.teleportTo(p.level(), at.x, at.y, at.z, Set.of(), yaw, pitch, true);
	}

	/** The same moment seen from the side, as a friend flying alongside would. */
	private void side(ClientGameTestContext ctx, TestServerContext server, String name) {
		Vec3 at = server.computeOnServer(s -> pos.add(2.0, -0.6, 6.5));
		// A camera only this client knows: it is where it is put at once (a server entity drifts there over several ticks).
		ctx.runOnClient(mc -> {
			net.minecraft.world.entity.Entity c = EntityTypes.ARMOR_STAND.create(mc.level, EntitySpawnReason.LOAD);
			c.snapTo(at.x, at.y, at.z, 180, 12);
			c.setYHeadRot(180);
			c.setInvisible(true);
			mc.setCameraEntity(c);
		});
		shot(ctx, server, name);
		ctx.runOnClient(mc -> mc.setCameraEntity(mc.player));
	}

	private void shot(ClientGameTestContext ctx, TestServerContext server, String name) {
		// Broken blocks are redrawn a tick or two after they go.
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(640, 400));
		notes.add(name + ": " + server.computeOnServer(s -> {
			SlamNet.Held h = zombie == null ? null : SlamNet.held(zombie);
			SlamNet.Holder me = SlamNet.holder(me(s));
			return "held " + h + " holder " + me + " zombie at " + (zombie == null ? "-" : zombie.position().subtract(Vec3.atLowerCornerOf(o)));
		}));
	}

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}

	/** One tick of flight by {@code step}, looking {@code pitch} down. */
	private static void fly(ClientGameTestContext ctx, TestServerContext server, Vec3 step, float pitch, int ticks) {
		for (int i = 0; i < ticks; i++) {
			server.runOnServer(s -> {
				pos = pos.add(step);
				place(me(s), pos, -90, pitch);
			});
			ctx.waitTick();
		}
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String c : List.of("gamemode survival @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000", "weather clear", "effect give @a night_vision infinite 0 true", "effect give @a resistance infinite 4 true"))
				server.runCommand(c);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				p.setGameMode(GameType.SURVIVAL);
				ItemStack ring = new ItemStack(ModRegistry.POWER_RING);
				PowerRingItem.setCharge(ring, 1000);
				p.setItemSlot(EquipmentSlot.MAINHAND, ring);
				o = p.blockPosition().atY(150);
				// Grass over dirt, a three-high dirt hill and an oak in the way, clear sky above.
				for (int x = -16; x <= 56; x++) for (int z = -8; z <= 8; z++) {
					for (int y = -4; y <= -2; y++) level.setBlock(o.offset(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
					level.setBlock(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					for (int y = 0; y < 12; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
				}
				for (int x = 14; x <= 18; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y < 3; y++) level.setBlock(o.offset(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
				BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = 3; y <= 5; y++) level.setBlock(o.offset(28 + dx, y, dz), leaves, 2);
				for (int y = 0; y < 5; y++) level.setBlock(o.offset(28, y, 0), Blocks.OAK_LOG.defaultBlockState(), 2);
				Mob z = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.MOB_SUMMONED);
				z.snapTo(o.getX() + 0.5, o.getY(), o.getZ() + 0.5, 90, 0);
				z.setNoAi(true);
				z.setPermanentlyInvulnerable(true);
				z.setPersistenceRequired();
				z.setSilent(true);
				// A helmet: it does not burn in the sun while we look at it.
				z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.CHAINMAIL_HELMET));
				level.addFreshEntity(z);
				zombie = z;
				pos = new Vec3(o.getX() - 12.5, o.getY() + 1.0, o.getZ() + 0.5);
				place(p, pos, -90, 10);
			});
			ctx.waitTicks(60);
			// A first look along the run, from behind.
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			shot(ctx, server, "flyslam-01-run-in");
			// Low and fast into it.
			for (int i = 0; i < 20 && server.computeOnServer(s -> FlySlam.holding(me(s)) == null); i++) fly(ctx, server, new Vec3(0.9, 0, 0), 10, 1);
			fly(ctx, server, new Vec3(0.9, 0, 0), 10, 2);
			camera(ctx, CameraType.FIRST_PERSON);
			shot(ctx, server, "flyslam-02-caught-eyes");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			shot(ctx, server, "flyslam-03-caught-behind");
			side(ctx, server, "flyslam-03b-caught-side");
			// Down onto the ground, dragging it face down.
			for (int i = 0; i < 6; i++) {
				server.runOnServer(s -> {
					pos = new Vec3(pos.x + 0.9, Math.max(o.getY() + 0.3, pos.y - 0.15), pos.z);
					place(me(s), pos, -90, 50);
				});
				ctx.waitTick();
			}
			camera(ctx, CameraType.FIRST_PERSON);
			shot(ctx, server, "flyslam-04-drag-eyes");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			shot(ctx, server, "flyslam-05-drag-behind");
			side(ctx, server, "flyslam-05b-drag-side");
			// Into the hill...
			while (server.computeOnServer(s -> pos.x < o.getX() + 15)) fly(ctx, server, new Vec3(0.9, 0, 0), 50, 1);
			shot(ctx, server, "flyslam-06-hill");
			side(ctx, server, "flyslam-06b-hill-side");
			// ...and the tree.
			while (server.computeOnServer(s -> pos.x < o.getX() + 27.5)) fly(ctx, server, new Vec3(0.9, 0, 0), 50, 1);
			side(ctx, server, "flyslam-07-tree");
			while (server.computeOnServer(s -> pos.x < o.getX() + 36)) fly(ctx, server, new Vec3(0.9, 0, 0), 50, 1);
			// Up out of the trench, the trail behind.
			fly(ctx, server, new Vec3(0.6, 0.6, 0), 20, 7);
			shot(ctx, server, "flyslam-08-climb");
			// The steep dive.
			for (int i = 0; i < 12 && server.computeOnServer(s -> FlySlam.holding(me(s)) != null); i++) fly(ctx, server, new Vec3(0.45, -0.95, 0), 75, 1);
			ctx.waitTicks(2);
			shot(ctx, server, "flyslam-09-buried-behind");
			// Someone standing by: the zombie in its hole, the trench and the broken hill and tree behind it.
			camera(ctx, CameraType.FIRST_PERSON);
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				Vec3 z = zombie.position();
				Vec3 eye = z.add(5, 3.2, 5);
				Vec3 d = z.add(0, 0.5, 0).subtract(eye);
				float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
				p.getAbilities().flying = true;
				p.teleportTo(p.level(), eye.x, eye.y - 1.62, eye.z, Set.of(), yaw, pitch, true);
			});
			ctx.waitTicks(10);
			shot(ctx, server, "flyslam-10-watcher-crater");
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				Vec3 eye = Vec3.atLowerCornerOf(o).add(44, 9, 9);
				Vec3 d = Vec3.atLowerCornerOf(o).add(18, 0, 0).subtract(eye);
				float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
				p.teleportTo(p.level(), eye.x, eye.y - 1.62, eye.z, Set.of(), yaw, pitch, true);
			});
			ctx.waitTicks(10);
			shot(ctx, server, "flyslam-11-trail");
			System.out.println("[FLYSLAM] " + String.join("\n[FLYSLAM] ", notes));
		}
	}
}
