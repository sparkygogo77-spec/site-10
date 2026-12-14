package com.sparky.lanternring.test;

import com.sparky.lanternring.client.zombies.ZombieHud;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZombieGame;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEFINISH: plays Kino the way J does: {@code /kino}, then nothing but the mouse: turn to the nearest zombie, left click
 * at its head with the 1911, until round 3 begins. Fails when the trigger does not fire, the rounds do not go on, or the
 * player goes down on the way. (The shooter stands still in the lobby and its health is topped up: it is the rounds and the
 * guns that are tried, not the dodging.)
 */
public class KinoPlayTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext w = ctx.worldBuilder().create()) {
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
			});
			w.getServer().runCommand("gamemode survival @a");
			w.getServer().runCommand("clear @a");
			w.getServer().runCommand("execute as @p at @s run kino");
			boolean[] in = {false};
			for (int i = 0; i < 80 && !in[0]; i++) {
				ctx.waitTicks(10);
				w.getServer().runOnServer(s -> {
					ZombieGame g = ZombieGame.of(s.getPlayerList().getPlayers().get(0));
					in[0] = g != null && g.kino != null && g.running();
				});
			}
			if (!in[0]) throw new AssertionError("/kino did not lead into a game");
			int round = 1, shots = 0;
			boolean shotPicture = false;
			for (int i = 0; i < 1500 && round < 3; i++) {
				Vec3[] at = {null};
				w.getServer().runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					ZombieGame g = ZombieGame.of(p);
					if (g == null || g.over()) throw new AssertionError("the game ended early");
					ZombieGame.Gamer m = g.gamer(p);
					m.ps.hp = m.ps.maxHp;
					m.start.reserve = Math.max(m.start.reserve, 16);
					double best = 16 * 16;
					for (Rotwalker z : g.zombies()) {
						double d = z.distanceToSqr(p);
						if (z.up() && z.isInside() && d < best && p.hasLineOfSight(z)) {
							best = d;
							Vec3 to = z.position().add(0, z.crawling() ? 0.4 : 1.6, 0).subtract(p.getEyePosition());
							at[0] = new Vec3(-Math.toDegrees(Math.atan2(to.x, to.z)), -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))), Math.sqrt(d));
						}
					}
				});
				if (at[0] == null) ctx.waitTicks(4);
				else {
					ctx.getInput().lookAt((float) at[0].x, (float) at[0].y);
					ctx.waitTicks(1);
					ctx.getInput().pressKey(o -> o.keyAttack);
					shots++;
					if (!shotPicture && at[0].z < 6) {
						ctx.waitTicks(1);
						ctx.takeScreenshot("60_shooting");
						shotPicture = true;
					}
					ctx.waitTicks(4);
				}
				round = ctx.computeOnClient(mc -> ZombieHud.now().round());
			}
			int points = ctx.computeOnClient(mc -> ZombieHud.now().points());
			System.out.println("[kino] played to round " + round + " with " + shots + " clicks, " + points + " points");
			ctx.takeScreenshot("61_round_three");
			if (round < 3) throw new AssertionError("still in round " + round + " after " + shots + " clicks, " + points + " points");
		}
	}
}
