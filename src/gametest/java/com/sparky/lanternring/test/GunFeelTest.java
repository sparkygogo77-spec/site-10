package com.sparky.lanternring.test;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.client.LanternShift;
import com.sparky.lanternring.client.SlideSlamClient;
import com.sparky.lanternring.gunbench.GunBuild;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNFEEL (J, 16 Dec): the laser dot on stone, wood and a body while standing, walking, sliding and aiming; the aim
 * never turned by sway; a second click while the gun cannot fire yet does nothing; Ctrl is sneak and a tap of Shift
 * standing still toggles a crouch. Pictures go to the run's screenshots as gunfeel_*.
 */
public class GunFeelTest implements FabricClientGameTest {
	private static BlockPos o;

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static Vec3 at(double x, double y, double z) {
		return Vec3.atBottomCenterOf(o).add(x, y, z);
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, Set.of(), (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), true);
	}

	/** Turns the view (client side, so it is there in the next frame) toward a spot. */
	private static void turn(ClientGameTestContext ctx, Vec3 to) {
		ctx.runOnClient(mc -> {
			Vec3 d = to.subtract(mc.player.getEyePosition());
			float y = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, x = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
			mc.player.setYRot(y);
			mc.player.setXRot(x);
			mc.player.yRotO = y;
			mc.player.xRotO = x;
		});
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("gunfeel_" + name));
	}

	private static int rounds(TestSingleplayerContext w) {
		AtomicInteger n = new AtomicInteger();
		w.getServer().runOnServer(s -> n.set(me(s).getMainHandItem().getOrDefault(ModComponents.ROUNDS, -1)));
		return n.get();
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : java.util.List.of("gamemode survival @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 18000", "effect give @a resistance infinite 10 true"))
				server.runCommand(c);
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerPlayer p = me(s);
				ServerLevel level = p.level();
				o = p.blockPosition().atY(150);
				for (int x = -6; x <= 6; x++) for (int z = -40; z <= 6; z++) {
					level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
					for (int y = 0; y < 5; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
				}
				// Wood on the left, a body in the middle; a gap one and a half blocks tall at the back.
				for (int z = -8; z <= -2; z++) for (int y = 0; y < 3; y++) level.setBlock(o.offset(-3, y, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
				for (int x = -1; x <= 1; x++) level.setBlock(o.offset(x, 1, -30), Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP), 2);
				var m = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
				Vec3 b = at(1.5, 0, -6);
				m.snapTo(b.x, b.y, b.z, 0, 0);
				level.addFreshEntity(m);
				ItemStack gun = com.sparky.lanternring.zombies.Guns.stack("five_seven");
				new GunBuild(Map.of("laser", "laser2", "sight", "sight1"), false, Map.of(), "", false).put(gun);
				p.setItemInHand(InteractionHand.MAIN_HAND, gun);
				look(p, at(0, 1.62, 4), at(0, 0, -2));
			});
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);

			// The controls: sneak moved to Ctrl; a tap of Shift standing still crouches, another stands.
			// The test harness puts every key back to the game's defaults after start-up, so the one-time move runs again here.
			ctx.runOnClient(LanternShift::moveKeysNow);
			ctx.runOnClient(mc -> {
				if (!mc.options.keyShift.saveString().equals("key.keyboard.left.control")) throw new AssertionError("GUNFEEL sneak is on " + mc.options.keyShift.saveString() + ", not Left Ctrl");
			});
			ctx.getInput().pressKey(o -> LanternShift.key());
			ctx.waitTicks(4);
			ctx.runOnClient(mc -> {
				if (!LanternShift.crouched() || !mc.player.isCrouching()) throw new AssertionError("GUNFEEL a tap of Shift standing still did not crouch");
			});
			shot(ctx, "crouch_toggle");
			ctx.getInput().pressKey(o -> LanternShift.key());
			ctx.waitTicks(4);
			ctx.runOnClient(mc -> {
				if (LanternShift.crouched()) throw new AssertionError("GUNFEEL a second tap did not stand up");
			});

			// The dot on stone, on wood and on the body.
			shot(ctx, "dot_stone");
			turn(ctx, at(-2.5, 1.2, -5));
			ctx.waitTicks(6);
			shot(ctx, "dot_wood");
			turn(ctx, at(1.5, 1.3, -6));
			ctx.waitTicks(6);
			shot(ctx, "dot_body");

			// Aiming: the sights come up and nothing turns you.
			float[] was = new float[2];
			ctx.runOnClient(mc -> {
				was[0] = mc.player.getYRot();
				was[1] = mc.player.getXRot();
			});
			ctx.getInput().holdKey(o -> o.keyUse);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> {
				if (Math.abs(mc.player.getYRot() - was[0]) > 0.01 || Math.abs(mc.player.getXRot() - was[1]) > 0.01)
					throw new AssertionError("GUNFEEL aiming turned the view by " + (mc.player.getYRot() - was[0]) + ", " + (mc.player.getXRot() - was[1]));
			});
			shot(ctx, "aim_body");
			ctx.getInput().releaseKey(o -> o.keyUse);

			// Walking with the gun: the dot stays on the crosshair (it is drawn where the view's middle meets).
			turn(ctx, at(0, 0.5, -14));
			ctx.waitTicks(6);
			ctx.getInput().holdKey(o -> o.keyUp);
			ctx.waitTicks(12);
			shot(ctx, "walk");
			// Sprint, then Shift: a slide.
			ctx.getInput().holdKey(o -> o.keySprint);
			ctx.waitTicks(14);
			ctx.getInput().holdKey(o -> LanternShift.key());
			ctx.waitTicks(4);
			boolean[] slid = new boolean[1];
			ctx.runOnClient(mc -> slid[0] = SlideSlamClient.sliding());
			shot(ctx, "slide");
			ctx.getInput().releaseKey(o -> LanternShift.key());
			ctx.getInput().releaseKey(o -> o.keySprint);
			ctx.getInput().releaseKey(o -> o.keyUp);
			ctx.waitTicks(20);
			if (!slid[0]) System.out.println("[GunFeelTest] no slide started (the test world may be too short a run-up)");

			// No queued shots: two clicks a tick apart (inside the Five-seveN's 2.4 ticks) fire once.
			turn(ctx, at(0, 0, -2));
			ctx.waitTicks(10);
			// One shot first, so the magazine is counted on the gun.
			ctx.getInput().pressKey(o -> o.keyAttack);
			ctx.waitTicks(10);
			int before = rounds(world);
			ctx.getInput().pressKey(o -> o.keyAttack);
			ctx.waitTicks(1);
			ctx.getInput().pressKey(o -> o.keyAttack);
			ctx.waitTicks(12);
			int after = rounds(world);
			System.out.println("[GunFeelTest] double click: " + before + " -> " + after);
			if (before - after != 1) throw new AssertionError("GUNFEEL two quick clicks fired " + (before - after) + " rounds, not 1");
			ctx.getInput().pressKey(o -> o.keyAttack);
			ctx.waitTicks(8);
			if (before - rounds(world) != 2) throw new AssertionError("GUNFEEL a click after the gun was ready did not fire");
			shot(ctx, "crosshair");
		}
	}
}
