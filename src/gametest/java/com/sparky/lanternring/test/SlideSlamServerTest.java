package com.sparky.lanternring.test;

import com.sparky.lanternring.net.SlideSlamPayload;
import com.sparky.lanternring.slide.Reactions;
import com.sparky.lanternring.slide.SlideGround;
import com.sparky.lanternring.slide.SlidePhysics;
import com.sparky.lanternring.slide.SlideSlam;
import com.sparky.lanternring.web.WebShooters;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Pass 442 on a server with no window (J, 6 Dec: no game windows per change): landings change no blocks, a zombie
 * landed on is pinned and dizzy, an iron golem is not (you bounce off it), and a slide keeps its speed.
 */
public class SlideSlamServerTest {
	/** A floor of mixed blocks, soft ones too (dirt and glass would go if anything broke them), with a wall at x 6. */
	private static void floor(GameTestHelper h) {
		for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
			h.setBlock(x, 1, z, (x + z) % 3 == 0 ? Blocks.DIRT : (x + z) % 3 == 1 ? Blocks.GLASS : Blocks.STONE);
			h.setBlock(6, 2, z, Blocks.GLASS);
			h.setBlock(6, 3, z, Blocks.DIRT);
			h.setBlock(x, 5, z, Blocks.GLASS);
		}
	}

	private static ServerPlayer player(GameTestHelper h, double x, double y, double z) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		Vec3 at = h.absoluteVec(new Vec3(x, y, z));
		p.setPos(at.x, at.y, at.z);
		return p;
	}

	private static Map<BlockPos, BlockState> snapshot(GameTestHelper h) {
		Map<BlockPos, BlockState> out = new HashMap<>();
		for (int x = 0; x < 8; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 8; z++) {
			BlockPos b = h.absolutePos(new BlockPos(x, y, z));
			out.put(b, h.getLevel().getBlockState(b));
		}
		return out;
	}

	@GameTest(maxTicks = 60)
	public void landingsBreakNothing(GameTestHelper h) {
		floor(h);
		Zombie near = h.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 2, 3.5));
		h.runAfterDelay(3, () -> {
			Map<BlockPos, BlockState> before = snapshot(h);
			ServerPlayer p = player(h, 3.5, 2, 3.5);
			int slams = WebShooters.slams;
			float hp = near.getHealth();
			// A hard floor landing past the slam speed (reuses the web slam's hit), a wall and a ceiling.
			SlideSlam.land(p, SlideSlamPayload.FLOOR, 1.2, 14, true, null);
			SlideSlam.land(p, SlideSlamPayload.WALL, 1.0, 0, false, null);
			SlideSlam.land(p, SlideSlamPayload.CEILING, 0.8, 0, false, null);
			h.assertTrue(WebShooters.slams == slams + 1, "the floor landing past the slam speed should slam once");
			h.assertTrue(near.getHealth() < hp, "the slam should hurt the zombie beside you");
			h.assertTrue(p.fallDistance == 0, "no fall damage after a landing");
			h.runAfterDelay(5, () -> {
				Map<BlockPos, BlockState> after = snapshot(h);
				for (Map.Entry<BlockPos, BlockState> e : before.entrySet()) {
					if (!after.get(e.getKey()).equals(e.getValue())) h.fail("block changed at " + e.getKey() + ": " + e.getValue() + " -> " + after.get(e.getKey()));
				}
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 80)
	public void zombiePinnedAndDizzy(GameTestHelper h) {
		floor(h);
		Zombie z = h.spawn(EntityTypes.ZOMBIE, new Vec3(3.5, 2, 3.5));
		h.runAfterDelay(5, () -> {
			ServerPlayer p = player(h, 3.5, 4.2, 3.5);
			Vec3 at = z.position();
			SlideSlam.land(p, SlideSlamPayload.FLOOR, 0.7, 6, false, z);
			h.assertTrue(z.getHealth() < z.getMaxHealth() - 10, "the pin kick should be very damaging (health " + z.getHealth() + ")");
			h.assertTrue(SlideSlam.pinned(z), "the zombie should be pinned");
			h.assertTrue(SlideSlam.dizzy(z), "the zombie should be dizzy");
			h.assertTrue(Reactions.typeOf(z).equals("humanoid"), "a zombie is a humanoid in the reactions file");
			h.runAfterDelay(8, () -> {
				h.assertTrue(SlideSlam.pinned(z), "still pinned 8 ticks on");
				double moved = Math.hypot(z.getX() - at.x, z.getZ() - at.z);
				h.assertTrue(moved < 0.05, "a pinned zombie stays put (moved " + moved + ")");
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 60)
	public void ironGolemNotPinned(GameTestHelper h) {
		floor(h);
		IronGolem g = h.spawn(EntityTypes.IRON_GOLEM, new Vec3(3.5, 2, 3.5));
		h.runAfterDelay(5, () -> {
			ServerPlayer p = player(h, 2.5, 4.9, 3.5);
			SlideSlam.land(p, SlideSlamPayload.FLOOR, 0.7, 6, false, g);
			h.assertTrue(Reactions.typeOf(g).equals("big"), "an iron golem is big, was " + Reactions.typeOf(g));
			h.assertFalse(SlideSlam.pinned(g), "an iron golem is not pinned");
			h.assertTrue(g.getHealth() < g.getMaxHealth(), "it still takes the kick");
			h.assertTrue(SlideSlam.lastRebound.y > 0 && SlideSlam.lastRebound.x < 0, "you bounce off it, back and up: " + SlideSlam.lastRebound);
			h.succeed();
		});
	}

	@GameTest(maxTicks = 20)
	public void slideKeepsSpeed(GameTestHelper h) {
		double s = SlidePhysics.entry(SlidePhysics.SPRINT);
		h.assertTrue(s > SlidePhysics.SPRINT, "a slide starts faster than the sprint");
		for (int i = 0; i < 10; i++) s = SlidePhysics.step(s, 0);
		h.assertTrue(s >= SlidePhysics.SPRINT, "half a second into a flat slide it still has the sprint's speed: " + s);
		double hop = SlidePhysics.hop(s);
		h.assertTrue(hop > s, "jumping out adds a push");
		double down = SlidePhysics.entry(SlidePhysics.SPRINT);
		for (int i = 0; i < 10; i++) down = SlidePhysics.step(down, -0.1);
		h.assertTrue(down > s, "downhill keeps more");
		// SLIDESLAM2's leftover: five stair steps down from a sprint slide went past the speed slam (9.6 b/s). The slope's
		// gain now stops a little under it; a slide that came in faster than that keeps its speed and still slams.
		double slamAt = 9.6 / 20, cap = SlidePhysics.gainCap(slamAt);
		double stairs = SlidePhysics.entry(SlidePhysics.SPRINT);
		for (int i = 0; i < 40; i++) stairs = SlidePhysics.step(stairs, i % 4 == 0 ? -1 : 0, cap);
		h.assertTrue(stairs < slamAt && stairs > SlidePhysics.entry(SlidePhysics.SPRINT) * 0.9, "stairs speed a slide up but not to a slam: " + stairs * 20 + " b/s");
		double fast = 0.6;
		h.assertTrue(SlidePhysics.step(fast, -1, cap) >= fast * SlidePhysics.FRICTION - 1e-9, "a fast slide downhill keeps its own speed");
		h.assertTrue(SlidePhysics.step(fast, -1, cap) > slamAt, "and still slams");
		// Vanilla crouch-walking for comparison: 0.3 of a walk.
		h.assertTrue(s > 0.13 * 0.3 * 5, "far faster than crouch-walking");
		h.succeed();
	}

	/** Pass 444: a slide starts from any speed past the Ring Lab's (default 5 b/s): a sprint does, a walk does not. */
	@GameTest(maxTicks = 20)
	public void slideStartsAboveSpeed(GameTestHelper h) {
		double walk = 4.317 / 20, sprint = SlidePhysics.SPRINT, fly = 10.0 / 20;
		h.assertTrue(SlidePhysics.canStart(sprint, SlidePhysics.START), "a sprint starts a slide");
		h.assertTrue(SlidePhysics.canStart(fly, SlidePhysics.START), "anything faster (a web swing, a sprint-jump) starts one too");
		h.assertFalse(SlidePhysics.canStart(walk, SlidePhysics.START), "a walk does not");
		h.assertTrue(SlidePhysics.canStart(walk, 4.0 / 20), "with the slider at 4 b/s a walk does");
		h.assertFalse(SlidePhysics.canStart(sprint, 8.0 / 20), "with the slider at 8 b/s a plain sprint does not");
		h.succeed();
	}

	/** Pass 444: no sliding up blocks: a full step or a slab in the way stops the slide; open ground or a step down does not. */
	@GameTest(maxTicks = 20)
	public void noSlideUpAStep(GameTestHelper h) {
		for (int x = 0; x < 8; x++) for (int z = 0; z < 7; z++) h.setBlock(x, 1, z, Blocks.STONE);
		h.setBlock(4, 2, 3, Blocks.STONE);
		h.setBlock(4, 2, 1, Blocks.STONE_SLAB);
		h.setBlock(4, 2, 5, Blocks.MOSS_CARPET);
		h.setBlock(1, 1, 5, Blocks.AIR);
		ServerPlayer p = player(h, 3.5, 2, 3.5);
		Vec3 fast = new Vec3(SlidePhysics.entry(SlidePhysics.SPRINT), -0.08, 0);
		h.assertTrue(SlideGround.blockedAhead(p, fast), "a block step ahead stops the slide");
		h.assertFalse(SlideGround.blockedAhead(p, fast.multiply(-1, 1, 1)), "open floor behind does not");
		ServerPlayer q = player(h, 3.5, 2, 1.5);
		h.assertTrue(SlideGround.blockedAhead(q, fast), "a slab ahead stops it too (no sliding up half steps)");
		ServerPlayer r = player(h, 2.5, 2, 5.5);
		h.assertFalse(SlideGround.blockedAhead(r, fast.multiply(-1, 1, 1)), "a hole (a step down) ahead does not");
		ServerPlayer c = player(h, 3.5, 2, 5.5);
		h.assertFalse(SlideGround.blockedAhead(c, fast), "a carpet lip does not");
		h.succeed();
	}

	/**
	 * Pass 444: sliding down five one-block steps glides: never off the ground more than a tick, never stopped, and the
	 * speed is kept (J: "like your sliding like in bo3 zombies or csgo surfing make it smooth").
	 */
	@GameTest(maxTicks = 40)
	public void glideDownFiveSteps(GameTestHelper h) {
		// Steps along +x: x 0 stands at y 6, x 5 at y 1, then a run-out at y 1 (the test space ends at y 8).
		for (int x = 0; x < 8; x++) for (int z = 0; z < 7; z++) {
			int top = 5 - Math.min(x, 5);
			for (int y = 0; y <= top; y++) h.setBlock(x, y, z, Blocks.STONE);
		}
		h.runAfterDelay(1, () -> {
			ServerPlayer p = player(h, 0.5, 6.05, 3.5);
			p.move(MoverType.SELF, new Vec3(0, -0.2, 0));
			h.assertTrue(p.onGround(), "starts on the top step");
			double origin = h.absoluteVec(Vec3.ZERO).x, start = SlidePhysics.entry(SlidePhysics.SPRINT), s = start;
			int air = 0, mostAir = 0, glides = 0, ticks = 0;
			while (p.getX() - origin < 6.9 && ticks++ < 60) {
				Vec3 v = new Vec3(s, -0.08, 0);
				if (SlideGround.blockedAhead(p, v)) {
					StringBuilder hit = new StringBuilder();
					var box = p.getBoundingBox().move(v.x, SlidePhysics.LIP, 0);
					for (var shape : p.level().getBlockCollisions(p, box)) hit.append(shape.bounds().move(-origin, -h.absoluteVec(Vec3.ZERO).y, -h.absoluteVec(Vec3.ZERO).z)).append(' ');
					h.fail("going down is never blocked (tick " + ticks + ", at " + h.relativeVec(p.position()) + ", box " + box.minY + ".." + box.maxY + ", hits " + hit + ")");
				}
				double y0 = p.getY();
				p.setDeltaMovement(v);
				p.move(MoverType.SELF, v);
				if (!p.onGround() && SlideGround.snapDown(p, SlidePhysics.STEP_DOWN) > 0) glides++;
				air = p.onGround() ? 0 : air + 1;
				mostAir = Math.max(mostAir, air);
				s = SlidePhysics.step(s, p.getY() - y0);
			}
			double bottom = h.absoluteVec(new Vec3(0, 1, 0)).y;
			System.out.println("[SlideSlamServerTest] glide: " + ticks + " ticks, " + glides + " step-downs hugged, most air " + mostAir + " tick(s), speed " + start + " -> " + s + " b/t");
			h.assertTrue(p.getX() - origin >= 6.9, "reached the bottom (x " + (p.getX() - origin) + ", " + ticks + " ticks)");
			h.assertTrue(Math.abs(p.getY() - bottom) < 0.01, "on the bottom floor (y " + (p.getY() - bottom) + " off)");
			h.assertTrue(mostAir <= 1, "never off the ground more than a tick (most " + mostAir + ")");
			h.assertTrue(glides >= 5, "hugged all five steps (" + glides + ")");
			h.assertTrue(s >= start, "kept its speed down the steps: " + start + " -> " + s);
			h.succeed();
		});
	}

	@GameTest(maxTicks = 20)
	public void reactionsFromDataPack(GameTestHelper h) {
		h.assertTrue(Reactions.files >= 1, "the reactions data file should load");
		var cow = h.spawn(EntityTypes.COW, new Vec3(1.5, 2, 1.5));
		h.assertTrue(Reactions.typeOf(cow).equals("quadruped"), "a cow is a quadruped");
		h.assertTrue(Reactions.of(cow, "pin_kick").rollBlocks() > 0, "a quadruped rolls after a pin");
		h.succeed();
	}
}
