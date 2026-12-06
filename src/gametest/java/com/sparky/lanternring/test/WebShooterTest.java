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
 * shoots the left line; landing on a web net does no fall damage.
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

			// 5: a web net in a hole: fall 20 blocks onto it, no damage.
			server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 6, y, z - 12, x + 6, y + 8, z - 12));
			float[] health = new float[2];
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.getInventory().clearContent();
				WebShooters.net(p.level(), new Vec3(x + 8.5, y, z + 0.5));
				health[0] = p.getHealth();
				p.teleportTo(x + 8.5, y + 24, z + 0.5);
				p.setDeltaMovement(Vec3.ZERO);
			});
			ctx.waitTicks(80);
			boolean[] net = new boolean[1];
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				health[1] = p.getHealth();
				net[0] = p.level().getBlockState(new BlockPos(x + 8, y + 1, z)).is(ModRegistry.WEB_NET);
			});
			ctx.takeScreenshot("webshooter_net");
			System.out.println("[WebShooterTest] web net there " + net[0] + "; health before " + health[0] + " after a 22 block fall " + health[1]);
			if (!net[0]) throw new AssertionError("[WebShooterTest] the web net was not spread 1.5 above the floor");
			if (health[1] < health[0]) throw new AssertionError("[WebShooterTest] fell onto the web net and took damage");
		}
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
