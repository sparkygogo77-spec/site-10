package com.sparky.lanternring.test;

import com.sparky.lanternring.net.SlideSlamPayload;
import com.sparky.lanternring.slide.Reactions;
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
		// Vanilla crouch-walking for comparison: 0.3 of a walk.
		h.assertTrue(s > 0.13 * 0.3 * 5, "far faster than crouch-walking");
		h.succeed();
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
