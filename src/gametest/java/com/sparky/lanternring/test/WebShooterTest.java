package com.sparky.lanternring.test;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.WebShooterClient;
import com.sparky.lanternring.web.WebRope;
import com.sparky.lanternring.web.WebShooters;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Pass 440, the web-shooters (WebRope, WebShooters, WebShooterClient):
 * the rope's length holds while it swings; it wraps a block corner, keeping out from it, and unwraps
 * when the swing comes back; with one shooter left click still attacks a zombie; with two, left click
 * shoots the left line. Pass 441: the line shot last pulls on its own; a double-click zips to a wall and
 * pulls a mob in an arc; one Space boost per swing; shooting down at the ground in the air slams, hurting a husk;
 * holding back on a line stretches it and letting go flings you over the wall it is on.
 */
public class WebShooterTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("time set noon");
			server.runCommand("difficulty easy");
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			BlockPos[] o = new BlockPos[1];
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				o[0] = p.blockPosition();
			});
			int x = o[0].getX(), y = o[0].getY(), z = o[0].getZ();
			server.runCommand(String.format("forceload add %d %d %d %d", x - 40, z - 40, x + 40, z + 40));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 30, y - 1, z - 30, x + 30, y - 1, z + 30));
			for (int layer = 0; layer < 60; layer += 10) {
				server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 30, y + layer, z - 30, x + 30, y + layer + 9, z + 30));
			}
			server.runCommand("kill @e[type=!player]");
			ctx.waitTicks(5);

			// 1 and 2: the rope's maths in the real world, no player needed.
			String[] err = new String[1];
			server.runOnServer(s -> {
				ServerLevel level = s.getPlayerList().getPlayers().get(0).level();
				err[0] = pendulum(level, new Vec3(x + 0.5, y + 40, z + 0.5));
				if (err[0] == null) err[0] = corner(level, new BlockPos(x + 10, y + 20, z + 10));
			});
			if (err[0] != null) throw new AssertionError("[WebShooterTest] " + err[0]);

			// 3: one shooter: left click still attacks.
			server.runCommand(String.format("summon zombie %d %d %d {NoAI:1b,Silent:1b}", x, y, z - 2));
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.getInventory().clearContent();
				p.teleportTo(x + 0.5, y, z + 0.5);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().lookAt(180f, 20f);
			ctx.waitTicks(10);
			float[] hp = new float[1];
			ctx.getInput().pressKey(o2 -> o2.keyAttack);
			ctx.waitTicks(10);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				hp[0] = 20f;
				for (LivingEntity zb : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(6), e -> e != p)) hp[0] = zb.getHealth();
			});
			System.out.println("[WebShooterTest] zombie health after a left click with one shooter: " + hp[0]);
			if (hp[0] >= 20f) throw new AssertionError("[WebShooterTest] one shooter: left click did not attack the zombie");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).level().getEntitiesOfClass(LivingEntity.class,
					s.getPlayerList().getPlayers().get(0).getBoundingBox().inflate(8), e -> !(e instanceof ServerPlayer)).forEach(e -> e.discard()));

			// 4: two shooters: left click shoots the left line (at a wall 12 ahead).
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 6, y, z - 12, x + 6, y + 8, z - 12));
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModRegistry.WEB_SHOOTER));
			});
			ctx.getInput().lookAt(180f, -10f);
			ctx.waitTicks(5);
			ctx.getInput().holdKey(o2 -> o2.keyAttack);
			ctx.waitTicks(10);
			boolean[] left = new boolean[3];
			ctx.runOnClient(mc -> left[0] = WebShooterClient.rope(1) != null && WebShooterClient.rope(1).state == WebRope.State.HELD
					&& WebShooterClient.rope(0) == null);
			server.runOnServer(s -> left[1] = WebShooters.out(s.getPlayerList().getPlayers().get(0), 1));
			ctx.getInput().holdKey(o2 -> o2.keyUse);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> WebShooterClient.drawnArms = 0);
			ctx.waitTicks(2);
			ctx.takeScreenshot("webshooter_two_lines");
			ctx.runOnClient(mc -> System.out.println("[WebShooterTest] drawn: lines " + WebShooterClient.drawnLines + ", arms " + WebShooterClient.drawnArms
					+ ", ropes " + WebShooterClient.rope(0) + " " + WebShooterClient.rope(1) + ", main " + mc.player.getMainHandItem() + " off " + mc.player.getOffhandItem()));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(3);
			ctx.takeScreenshot("webshooter_two_lines_third");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().releaseKey(o2 -> o2.keyUse);
			ctx.getInput().releaseKey(o2 -> o2.keyAttack);
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> left[2] = WebShooterClient.rope(1) == null);
			System.out.println("[WebShooterTest] two shooters: left line held " + left[0] + ", server knows " + left[1] + ", let go " + left[2]);
			if (!left[0] || !left[1] || !left[2]) throw new AssertionError("[WebShooterTest] two shooters: left click did not shoot and hold the left line");

			// 5 (Pass 441): the line shot last pulls on its own: left line west, then right line east.
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 6, y, z - 12, x + 6, y + 8, z - 12));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 12, y, z - 6, x - 12, y + 30, z + 6));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x + 12, y, z - 6, x + 12, y + 30, z + 6));
			teleport(server, x + 0.5, y + 14, z + 0.5);
			ctx.getInput().lookAt(90f, -15f);
			ctx.waitTicks(1);
			double[] px = new double[4];
			ctx.runOnClient(mc -> px[0] = mc.player.getX());
			ctx.getInput().holdKey(o2 -> o2.keyAttack);
			ctx.waitTicks(8);
			ctx.runOnClient(mc -> px[1] = mc.player.getX());
			ctx.getInput().lookAt(-90f, -15f);
			ctx.getInput().holdKey(o2 -> o2.keyUse);
			ctx.waitTicks(3);
			ctx.runOnClient(mc -> px[2] = mc.player.getX());
			ctx.waitTicks(8);
			ctx.runOnClient(mc -> px[3] = mc.player.getX());
			ctx.getInput().releaseKey(o2 -> o2.keyUse);
			ctx.getInput().releaseKey(o2 -> o2.keyAttack);
			System.out.println("[WebShooterTest] auto pull: x " + (px[0] - x) + " -> left line " + (px[1] - x) + " -> right line " + (px[2] - x) + " -> " + (px[3] - x));
			if (px[1] > px[0] - 0.3) throw new AssertionError("[WebShooterTest] auto pull: the left line did not pull west on its own");
			if (px[3] < px[2] + 0.3) throw new AssertionError("[WebShooterTest] auto pull: the right line (shot last) did not pull east");
			ctx.waitTicks(30);

			// 6: double-click the west wall: a zip that arrives and holds you there.
			teleport(server, x + 0.5, y, z + 0.5);
			ctx.getInput().lookAt(90f, 0f);
			ctx.waitTicks(3);
			int[] zips = new int[1];
			ctx.runOnClient(mc -> zips[0] = WebShooterClient.zipsArrived);
			ctx.getInput().pressKey(o2 -> o2.keyAttack);
			ctx.waitTicks(1);
			// WEBSWING2: the second click is held for the zip to go on.
			ctx.getInput().holdKey(o2 -> o2.keyAttack);
			boolean[] zip = new boolean[1];
			ctx.waitTicks(2);
			ctx.runOnClient(mc -> zip[0] = WebShooterClient.lastMode == WebShooterClient.Mode.ZIP);
			ctx.waitTicks(30);
			double[] zx = new double[1];
			ctx.runOnClient(mc -> {
				zx[0] = mc.player.getX() - x;
				zips[0] = WebShooterClient.zipsArrived - zips[0];
			});
			System.out.println("[WebShooterTest] double-click zip: a zip " + zip[0] + ", arrived " + zips[0] + ", x " + zx[0]);
			ctx.getInput().releaseKey(o2 -> o2.keyAttack);
			if (!zip[0] || zips[0] < 1 || zx[0] > -9) throw new AssertionError("[WebShooterTest] double-click did not zip to the wall");
			ctx.waitTicks(20);

			// 7: double-click a husk 16 away: it is thrown to you in an arc.
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 12, y, z - 6, x - 12, y + 30, z + 6));
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x + 12, y, z - 6, x + 12, y + 30, z + 6));
			teleport(server, x + 0.5, y, z + 0.5);
			server.runCommand(String.format("summon husk %d %d %d {Silent:1b,PersistenceRequired:1b}", x, y, z - 16));
			ctx.getInput().lookAt(180f, 2.5f);
			ctx.waitTicks(3);
			double[] mob = {0, -999, 0};
			ctx.getInput().pressKey(o2 -> o2.keyUse);
			ctx.waitTicks(1);
			ctx.getInput().pressKey(o2 -> o2.keyUse);
			for (int t = 0; t < 30; t++) {
				ctx.waitTicks(1);
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(30), e -> !(e instanceof ServerPlayer))) {
						mob[1] = Math.max(mob[1], e.getY() - y);
						mob[2] = e.distanceTo(p);
					}
				});
			}
			System.out.println("[WebShooterTest] mob pull: highest " + mob[1] + " above the ground, now " + mob[2] + " away");
			if (mob[2] > 6) throw new AssertionError("[WebShooterTest] double-click on a mob did not pull it to you (" + mob[2] + " away)");
			if (mob[1] < 1) throw new AssertionError("[WebShooterTest] the pulled mob did not fly in an arc");
			server.runCommand("kill @e[type=!player]");

			// 8: one exit boost per swing.
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 12, y, z - 6, x - 12, y + 30, z + 6));
			teleport(server, x + 0.5, y + 14, z + 0.5);
			ctx.getInput().lookAt(90f, -20f);
			ctx.waitTicks(2);
			int[] boosts = new int[2];
			double[] vy = new double[1];
			ctx.runOnClient(mc -> boosts[0] = WebShooterClient.boosts);
			ctx.getInput().holdKey(o2 -> o2.keyAttack);
			ctx.waitTicks(6);
			ctx.getInput().pressKey(o2 -> o2.keyJump);
			ctx.waitTicks(1);
			ctx.runOnClient(mc -> vy[0] = mc.player.getDeltaMovement().y);
			ctx.waitTicks(3);
			ctx.getInput().pressKey(o2 -> o2.keyJump);
			ctx.waitTicks(2);
			ctx.runOnClient(mc -> boosts[1] = WebShooterClient.boosts - boosts[0]);
			ctx.getInput().releaseKey(o2 -> o2.keyAttack);
			System.out.println("[WebShooterTest] boost: " + boosts[1] + " boosts for two Space presses, up speed after it " + vy[0]);
			if (boosts[1] != 1) throw new AssertionError("[WebShooterTest] expected exactly one boost per swing, got " + boosts[1]);
			if (vy[0] <= 0.2) throw new AssertionError("[WebShooterTest] the boost did not lift you (" + vy[0] + ")");
			ctx.waitTicks(60);

			// 9: the ground slam: shoot straight down from 12 up; a husk beside the landing is hurt, you are not.
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 12, y, z - 6, x - 12, y + 30, z + 6));
			server.runCommand(String.format("summon husk %d %d %d {NoAI:1b,Silent:1b}", x + 2, y, z));
			teleport(server, x + 0.5, y + 12, z + 0.5);
			ctx.getInput().lookAt(0f, 89f);
			ctx.waitTicks(2);
			float[] hp2 = {20f, 0f, 0f};
			int[] slams = {WebShooters.slams, 0};
			server.runOnServer(s -> hp2[1] = s.getPlayerList().getPlayers().get(0).getHealth());
			ctx.getInput().pressKey(o2 -> o2.keyUse);
			boolean[] slamLine = new boolean[1];
			ctx.waitTicks(2);
			ctx.runOnClient(mc -> slamLine[0] = WebShooterClient.lastMode == WebShooterClient.Mode.SLAM);
			ctx.waitTicks(40);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				hp2[2] = p.getHealth();
				for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(10), e -> !(e instanceof ServerPlayer))) hp2[0] = e.getHealth();
				slams[1] = WebShooters.slams - slams[0];
			});
			ctx.takeScreenshot("webshooter_slam");
			System.out.println("[WebShooterTest] slam: line " + slamLine[0] + ", slams " + slams[1] + ", hits " + WebShooters.lastSlamHits
					+ ", husk health " + hp2[0] + ", player " + hp2[1] + " -> " + hp2[2]);
			if (!slamLine[0] || slams[1] != 1) throw new AssertionError("[WebShooterTest] shooting down at the ground in the air did not slam");
			if (hp2[0] >= 20f) throw new AssertionError("[WebShooterTest] the slam did not hurt the husk beside it");
			if (hp2[2] < hp2[1]) throw new AssertionError("[WebShooterTest] the slam hurt the player");
			ctx.waitTicks(20);

			// 10: the stretch slingshot: hold back (S) on a line to a wall 9 high, let go: over the wall, not into it.
			server.runCommand("kill @e[type=!player]");
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 12, y, z - 6, x - 12, y + 8, z + 6));
			// A long flat run west for the landing, 45-100 past the wall.
			server.runCommand(String.format("forceload add %d %d %d %d", x - 140, z - 16, x - 40, z + 16));
			server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 140, y - 1, z - 8, x - 31, y - 1, z + 8));
			for (int layer = 0; layer < 80; layer += 8) {
				server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 140, y + layer, z - 8, x - 31, y + layer + 7, z + 8));
			}
			teleport(server, x + 0.5, y, z + 0.5);
			ctx.getInput().lookAt(90f, -25f);
			ctx.waitTicks(3);
			int[] fl = {0, 0};
			double[] sl = {0, -99, 99, 999, 0, 0};
			ctx.runOnClient(mc -> fl[0] = WebShooterClient.flings);
			ctx.getInput().holdKey(o2 -> o2.keyDown);
			ctx.getInput().holdKey(o2 -> o2.keyAttack);
			for (int t = 0; t < 230; t++) {
				if (t == 50) ctx.getInput().releaseKey(o2 -> o2.keyDown);
				if (t == 52) ctx.getInput().releaseKey(o2 -> o2.keyAttack);
				ctx.waitTicks(1);
				ctx.runOnClient(mc -> {
					double px2 = mc.player.getX() - x, py2 = mc.player.getY() - y;
					sl[0] = Math.max(sl[0], WebShooterClient.tension());
					sl[1] = Math.max(sl[1], py2);
					sl[2] = Math.min(sl[2], px2);
					if (px2 < -10.7 && px2 > -12.3) sl[3] = Math.min(sl[3], py2);
					sl[4] = Math.max(sl[4], px2);
					sl[5] = Math.max(sl[5], WebShooterClient.rush(1f));
				});
				if (t == 70) ctx.takeScreenshot("webshooter_fling_streaks");
			}
			ctx.runOnClient(mc -> fl[1] = WebShooterClient.flings - fl[0]);
			System.out.println("[WebShooterTest] slingshot: tension " + sl[0] + ", pulled back to x " + sl[4] + ", flings " + fl[1] + ", highest " + sl[1]
					+ ", lowest over the wall " + sl[3] + " (top 9), got to x " + sl[2] + ", rush " + sl[5]);
			if (fl[1] != 1 || sl[0] < WebRope.STRETCH_MIN) throw new AssertionError("[WebShooterTest] holding back on the line did not stretch and fling");
			if (sl[2] > -12 - 50) throw new AssertionError("[WebShooterTest] the fling did not carry 50 past the wall (got to x " + sl[2] + ")");
			if (sl[5] < 0.3) throw new AssertionError("[WebShooterTest] no rush (streaks, view) while flung: " + sl[5]);
			if (sl[3] < 9.5) throw new AssertionError("[WebShooterTest] the fling went into the wall instead of over it (" + sl[3] + " at the wall)");
		}
	}

	private static void teleport(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, double x, double y, double z) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.teleportTo(x, y, z);
			p.setDeltaMovement(Vec3.ZERO);
			p.resetFallDistance();
		});
	}

	/** A rope 8 long dropped from level: its length must hold through 200 ticks of swing. */
	private static String pendulum(ServerLevel level, Vec3 anchor) {
		WebRope rope = WebRope.held(anchor, 8);
		Vec3 hand = anchor.add(8, 0, 0), v = Vec3.ZERO;
		double longest = 0, lowest = Double.MAX_VALUE;
		for (int t = 0; t < 200; t++) {
			Vec3 before = hand;
			v = v.add(0, -0.08, 0).scale(WebRope.DRAG);
			hand = hand.add(v);
			rope.wrap(level, before, hand);
			hand = hand.add(rope.pull(hand));
			Vec3 out = rope.outward(hand);
			double away = v.dot(out);
			if (away > 0) v = v.subtract(out.scale(away));
			longest = Math.max(longest, hand.distanceTo(anchor));
			lowest = Math.min(lowest, hand.y);
			if (Math.abs(rope.total() - 8) > 1e-6) return "pendulum: the rope's length changed to " + rope.total();
		}
		System.out.println("[WebShooterTest] pendulum: farthest " + longest + ", lowest " + (lowest - anchor.y));
		if (longest > 8 + 1e-6) return "pendulum: the hand got " + longest + " from the anchor on an 8 rope";
		if (lowest - anchor.y > -7.9) return "pendulum: it never swung down to the bottom (lowest " + (lowest - anchor.y) + ")";
		return null;
	}

	/**
	 * A rope 8 long from an anchor, swung round in a flat circle past a stone pillar: it must bend round
	 * the pillar's edge, at least most of WRAP_OUT out from it, and unwrap when swung back.
	 */
	private static String corner(ServerLevel level, BlockPos centre) {
		Vec3 anchor = Vec3.atCenterOf(centre);
		BlockPos pillar = centre.offset(2, 0, 2);
		for (int dy = -6; dy <= 6; dy++) level.setBlock(pillar.above(dy), Blocks.STONE.defaultBlockState(), 2);
		WebRope rope = WebRope.held(anchor, 8);
		Vec3 hand = anchor.add(0, 0, -8), v = new Vec3(0.6, 0, 0);
		boolean wrapped = false;
		double outFromBlock = 0;
		int t = 0;
		for (; t < 120 && !wrapped; t++) {
			Vec3 before = hand;
			hand = hand.add(v);
			if (rope.wrap(level, before, hand) > 0) {
				wrapped = true;
				Vec3 bend = rope.pivot();
				double dx = Math.max(Math.max(pillar.getX() - bend.x, bend.x - (pillar.getX() + 1)), 0);
				double dz = Math.max(Math.max(pillar.getZ() - bend.z, bend.z - (pillar.getZ() + 1)), 0);
				outFromBlock = Math.sqrt(dx * dx + dz * dz);
			}
			hand = hand.add(rope.pull(hand));
			Vec3 out = rope.outward(hand);
			double away = v.dot(out);
			if (away > 0) v = v.subtract(out.scale(away));
			// Keep it going round at the same speed.
			if (v.lengthSqr() > 1e-9) v = v.normalize().scale(0.6);
			if (Math.abs(rope.total() - 8) > 1e-6) return "corner: the rope's length changed to " + rope.total() + " at tick " + t;
		}
		System.out.println("[WebShooterTest] corner: wrapped " + wrapped + " at tick " + t + ", bend " + outFromBlock + " out from the pillar");
		if (!wrapped) return "corner: the rope never wrapped round the pillar";
		if (outFromBlock < WebRope.WRAP_OUT * 0.6) return "corner: the bend sits only " + outFromBlock + " from the pillar";
		// Carry on round a little, then swing back.
		for (int k = 0; k < 4; k++) {
			Vec3 before = hand;
			hand = hand.add(v);
			rope.wrap(level, before, hand);
			hand = hand.add(rope.pull(hand));
		}
		v = v.scale(-1);
		boolean unwrapped = false;
		for (int k = 0; k < 120 && !unwrapped; k++) {
			Vec3 before = hand;
			hand = hand.add(v);
			rope.wrap(level, before, hand);
			unwrapped = rope.points.size() == 1;
			hand = hand.add(rope.pull(hand));
			Vec3 out = rope.outward(hand);
			double away = v.dot(out);
			if (away > 0) v = v.subtract(out.scale(away));
			if (v.lengthSqr() > 1e-9) v = v.normalize().scale(0.6);
			if (Math.abs(rope.total() - 8) > 1e-6) return "corner: the rope's length changed to " + rope.total() + " on the way back";
		}
		System.out.println("[WebShooterTest] corner: unwrapped " + unwrapped + ", hand " + hand.subtract(anchor));
		return unwrapped ? null : "corner: the rope never unwrapped when swung back";
	}
}
