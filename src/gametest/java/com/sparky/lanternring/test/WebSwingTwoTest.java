package com.sparky.lanternring.test;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.WebShooterClient;
import com.sparky.lanternring.web.WebRope;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * WEBSWING2 (J, 15 Dec, note 70): with a swing line out, standing on the ground does not swing you; Space swings you
 * off the ground high enough to clear the low houses round you and on toward the anchor; a double-click zip lasts only
 * while the second click is held (held, you stay on the wall; let go, you drop and the next click is a new swing); a
 * slingshot that hits a ceiling stops there and never ends inside a block. Pictures each other tick of the jump-swing
 * (webswing2_jump_00..) make the clip.
 */
public class WebSwingTwoTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("time set noon");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a resistance 9999 4 true");
			ctx.waitTicks(40);
			BlockPos[] o = new BlockPos[1];
			server.runOnServer(s -> o[0] = s.getPlayerList().getPlayers().get(0).blockPosition());
			int x = o[0].getX(), y = o[0].getY(), z = o[0].getZ();
			server.runCommand(String.format("forceload add %d %d %d %d", x - 140, z - 40, x + 40, z + 40));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 30, y - 1, z - 30, x + 30, y - 1, z + 30));
			for (int layer = 0; layer < 60; layer += 10) {
				server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 30, y + layer, z - 30, x + 30, y + layer + 9, z + 30));
			}
			server.runCommand("kill @e[type=!player]");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.getInventory().clearContent();
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
				p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
			});
			// A tall wall 12 west (the anchor) and a block of low houses (3 high) between you and it.
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 12, y, z - 8, x - 12, y + 30, z + 8));
			server.runCommand(String.format("fill %d %d %d %d %d %d bricks", x - 9, y, z - 6, x - 3, y + 2, z + 6));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			teleport(server, x + 0.5, y, z + 0.5);
			ctx.getInput().lookAt(90f, -30f);
			ctx.waitTicks(5);

			// 1: a swing line shot standing on the ground holds, but does not pull you off your feet.
			double[] g = new double[3];
			ctx.runOnClient(mc -> g[0] = mc.player.getX());
			ctx.getInput().holdKey(k -> k.keyUse);
			ctx.waitTicks(15);
			boolean[] ground = new boolean[2];
			ctx.runOnClient(mc -> {
				g[1] = mc.player.getX();
				ground[0] = mc.player.onGround();
				ground[1] = WebShooterClient.rope(0) != null && WebShooterClient.rope(0).state == WebRope.State.HELD;
			});
			System.out.println("[WebSwingTwoTest] on the ground: line held " + ground[1] + ", on the ground " + ground[0] + ", x " + (g[0] - x) + " -> " + (g[1] - x));
			if (!ground[1]) throw new AssertionError("[WebSwingTwoTest] the line did not stick to the wall");
			if (!ground[0] || Math.abs(g[1] - g[0]) > 0.3) throw new AssertionError("[WebSwingTwoTest] standing on the ground, the line pulled you (" + (g[1] - g[0]) + ")");

			// 2: Space with the line held: a jump-swing off the ground, over the houses, on toward the wall.
			// For the clip: no HUD, and (the line already stuck) a look a little down and ahead, so the houses pass under you.
			ctx.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
			ctx.getInput().lookAt(90f, 20f);
			ctx.waitTicks(1);
			int[] js = new int[1];
			ctx.runOnClient(mc -> js[0] = WebShooterClient.jumpSwings);
			ctx.getInput().pressKey(k -> k.keyJump);
			double[] j = {-99, 99, 99, 0, 0};
			boolean[] inside = {false};
			for (int t = 0; t < 40; t++) {
				ctx.waitTicks(1);
				ctx.runOnClient(mc -> {
					double px = mc.player.getX() - x, py = mc.player.getY() - y;
					j[0] = Math.max(j[0], py);
					j[1] = Math.min(j[1], px);
					// Over the houses (x -9..-3, 3 high) the feet stay above them.
					if (px < -3.3 && px > -8.7) j[2] = Math.min(j[2], py);
					if (!mc.level.noCollision(mc.player, mc.player.getBoundingBox().deflate(1e-3))) inside[0] = true;
				});
				if (t % 2 == 0) ctx.takeScreenshot(String.format("webswing2_jump_%02d", t / 2));
			}
			ctx.runOnClient(mc -> {
				j[3] = WebShooterClient.jumpSwings - js[0];
				j[4] = WebShooterClient.lastJumpHeight;
			});
			ctx.getInput().releaseKey(k -> k.keyUse);
			System.out.println("[WebSwingTwoTest] jump-swing: " + j[3] + " given, planned " + j[4] + " high, highest " + j[0] + ", got to x " + j[1]
					+ ", lowest over the houses " + j[2] + ", ever inside a block " + inside[0]);
			if (j[3] != 1) throw new AssertionError("[WebSwingTwoTest] Space on the ground with a line out did not jump-swing");
			if (j[4] < 5.4) throw new AssertionError("[WebSwingTwoTest] the jump-swing did not plan to clear the 3-high houses (" + j[4] + ")");
			if (j[0] < 4.5) throw new AssertionError("[WebSwingTwoTest] the jump-swing went only " + j[0] + " high");
			if (j[1] > -3) throw new AssertionError("[WebSwingTwoTest] the jump-swing did not carry you toward the anchor (x " + j[1] + ")");
			if (j[2] < 3) throw new AssertionError("[WebSwingTwoTest] the jump-swing went through the houses (" + j[2] + " over them)");
			if (inside[0]) throw new AssertionError("[WebSwingTwoTest] the jump-swing put you inside a block");
			ctx.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
			ctx.waitTicks(40);

			// 3: a zip lasts while the second click is held: held, it arrives and stays on the wall.
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 9, y, z - 6, x - 3, y + 2, z + 6));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x + 12, y, z - 8, x + 12, y + 30, z + 8));
			teleport(server, x + 0.5, y, z + 0.5);
			ctx.getInput().lookAt(90f, -10f);
			ctx.waitTicks(5);
			int[] zips = new int[1];
			ctx.runOnClient(mc -> zips[0] = WebShooterClient.zipsArrived);
			ctx.getInput().pressKey(k -> k.keyUse);
			ctx.waitTicks(1);
			ctx.getInput().holdKey(k -> k.keyUse);
			ctx.waitTicks(30);
			double[] zp = new double[4];
			ctx.runOnClient(mc -> {
				zp[0] = mc.player.getX() - x;
				zp[1] = mc.player.getY() - y;
				zips[0] = WebShooterClient.zipsArrived - zips[0];
			});
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> zp[2] = mc.player.getY() - y);
			ctx.takeScreenshot("webswing2_zip_held");
			System.out.println("[WebSwingTwoTest] zip held: arrived " + zips[0] + ", at x " + zp[0] + " y " + zp[1] + ", 30 ticks later y " + zp[2]);
			if (zips[0] < 1 || zp[0] > -9) throw new AssertionError("[WebSwingTwoTest] the held zip did not reach the wall");
			if (zp[1] < 1 || Math.abs(zp[2] - zp[1]) > 0.3) throw new AssertionError("[WebSwingTwoTest] holding the click did not keep you on the wall (" + zp[1] + " -> " + zp[2] + ")");

			// 4: let go: you drop off the wall at once, and the next click is a new swing (east wall), not a zip.
			ctx.getInput().releaseKey(k -> k.keyUse);
			ctx.waitTicks(4);
			boolean[] off = new boolean[3];
			ctx.runOnClient(mc -> {
				off[0] = WebShooterClient.rope(0) == null;
				zp[3] = mc.player.getY() - y;
			});
			ctx.getInput().lookAt(-90f, -20f);
			ctx.getInput().holdKey(k -> k.keyUse);
			// The east wall is ~23 away: the line flies 8 a tick.
			ctx.waitTicks(6);
			ctx.runOnClient(mc -> {
				off[1] = WebShooterClient.lastMode == WebShooterClient.Mode.SWING;
				off[2] = WebShooterClient.rope(0) != null && WebShooterClient.rope(0).state == WebRope.State.HELD;
			});
			ctx.getInput().releaseKey(k -> k.keyUse);
			System.out.println("[WebSwingTwoTest] let go: line gone " + off[0] + ", y " + zp[2] + " -> " + zp[3] + ", next click a swing " + off[1] + " held " + off[2]);
			if (!off[0] || zp[3] > zp[2] - 0.2) throw new AssertionError("[WebSwingTwoTest] letting go of the zip did not drop you off the wall");
			if (!off[1] || !off[2]) throw new AssertionError("[WebSwingTwoTest] the click after a zip was not a fresh swing line");
			ctx.waitTicks(40);

			// 5: a zip double-click let go at once never arrives.
			teleport(server, x + 0.5, y, z + 0.5);
			ctx.getInput().lookAt(90f, -10f);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> zips[0] = WebShooterClient.zipsArrived);
			ctx.getInput().pressKey(k -> k.keyUse);
			ctx.waitTicks(1);
			ctx.getInput().pressKey(k -> k.keyUse);
			ctx.waitTicks(30);
			double[] q = new double[1];
			ctx.runOnClient(mc -> {
				zips[0] = WebShooterClient.zipsArrived - zips[0];
				q[0] = mc.player.getX() - x;
			});
			System.out.println("[WebSwingTwoTest] zip let go at once: arrived " + zips[0] + ", x " + q[0]);
			if (zips[0] != 0 || q[0] < -6) throw new AssertionError("[WebSwingTwoTest] a zip let go at once still carried you to the wall");
			ctx.waitTicks(20);

			// 6: the slingshot under a ceiling: it stops at the ceiling and never ends inside a block or above it.
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x + 12, y, z - 8, x + 12, y + 30, z + 8));
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 12, y + 9, z - 8, x - 12, y + 30, z + 8));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 16, y + 11, z - 8, x - 2, y + 11, z + 8));
			teleport(server, x + 0.5, y, z + 0.5);
			ctx.getInput().lookAt(90f, -25f);
			ctx.waitTicks(5);
			int[] hits = new int[2];
			ctx.runOnClient(mc -> hits[0] = WebShooterClient.hitsStopped);
			double[] c = {-99, 0};
			boolean[] in2 = {false};
			ctx.getInput().holdKey(k -> k.keyDown);
			ctx.getInput().holdKey(k -> k.keyUse);
			for (int t = 0; t < 120; t++) {
				if (t == 50) ctx.getInput().releaseKey(k -> k.keyDown);
				if (t == 52) ctx.getInput().releaseKey(k -> k.keyUse);
				ctx.waitTicks(1);
				ctx.runOnClient(mc -> {
					c[0] = Math.max(c[0], mc.player.getY() - y);
					if (!mc.level.noCollision(mc.player, mc.player.getBoundingBox().deflate(1e-3))) in2[0] = true;
				});
				if (t == 58) ctx.takeScreenshot("webswing2_ceiling");
			}
			ctx.runOnClient(mc -> {
				hits[1] = WebShooterClient.hitsStopped - hits[0];
				c[1] = WebShooterClient.unclipped;
			});
			System.out.println("[WebSwingTwoTest] slingshot under a ceiling at 11: highest feet " + c[0] + ", hits stopped " + hits[1] + ", pulled out of blocks " + c[1] + ", ever inside " + in2[0]);
			if (in2[0]) throw new AssertionError("[WebSwingTwoTest] the slingshot ended a tick inside a block");
			if (c[0] > 11) throw new AssertionError("[WebSwingTwoTest] the slingshot went through the ceiling (" + c[0] + ")");
			if (hits[1] < 1) throw new AssertionError("[WebSwingTwoTest] the slingshot's hit on the ceiling did not stop it");
		}
	}

	private static void teleport(TestServerContext server, double x, double y, double z) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.teleportTo(x, y, z);
			p.setDeltaMovement(Vec3.ZERO);
			p.resetFallDistance();
		});
	}
}
