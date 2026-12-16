package com.sparky.lanternring.test;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.flight.slam.FlySlam;
import com.sparky.lanternring.flight.slam.SlamMath;
import com.sparky.lanternring.flight.slam.SlamNet;
import com.sparky.lanternring.item.PowerRingItem;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🛬 FLYSLAM: two mock players fly with the ring. Flying low into a zombie catches it; held out in front it is dragged 30
 * blocks through a dirt hill and an oak, ploughing a trench and throwing the dirt up as falling chunks; a steep dive buries it
 * and it lies paralysed in the ground until its time is up, then moves again; the second player is in range of all of it and
 * holds nothing. Into obsidian fast it is splattered and pinned to the wall; a body that dies as it is caught is still held;
 * two flyers each hold their own; and the sums (tiers, paralysis by strength, the burrow angle) go the right way.
 */
public class FlySlamServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/**
	 * A field of grass over dirt, 60 by 9, its surface at the returned y. Forced loaded, far from everything.
	 */
	private static synchronized BlockPos field(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-52008 - 240 * made++, 180, -36008);
		for (int x = (o.getX() - 32) >> 4; x <= (o.getX() + 80) >> 4; x++)
			for (int z = (o.getZ() - 24) >> 4; z <= (o.getZ() + 24) >> 4; z++) level.setChunkForced(x, z, true);
		for (int x = -16; x <= 56; x++) for (int z = -5; z <= 5; z++) {
			for (int y = -5; y <= -2; y++) level.setBlock(o.offset(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
			level.setBlock(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
		}
		return o;
	}

	/** A dirt hill three high, x from..to. */
	private static void hill(GameTestHelper h, BlockPos o, int from, int to) {
		for (int x = from; x <= to; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y < 3; y++) h.getLevel().setBlock(o.offset(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
	}

	/** An oak five logs high with a head of leaves, at x. */
	private static void tree(GameTestHelper h, BlockPos o, int x) {
		ServerLevel level = h.getLevel();
		BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = 3; y <= 5; y++) level.setBlock(o.offset(x + dx, y, dz), leaves, 2);
		for (int y = 0; y < 5; y++) level.setBlock(o.offset(x, y, 0), Blocks.OAK_LOG.defaultBlockState(), 2);
	}

	/** Every tick: each test's own clock. */
	private static final class Clock {
		int now;
		final List<Object[]> due = new ArrayList<>();
		final List<Runnable> each = new ArrayList<>();
	}

	private static final java.util.Map<GameTestHelper, Clock> CLOCKS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	private static void later(GameTestHelper h, int ticks, Runnable r) {
		Clock c = CLOCKS.get(h);
		c.due.add(new Object[] {c.now + ticks, r});
	}

	private static void each(GameTestHelper h, Runnable r) {
		CLOCKS.get(h).each.add(r);
	}

	private static void ready(GameTestHelper h, BlockPos o, Runnable test) {
		int[] t = {0};
		Clock c = new Clock();
		CLOCKS.put(h, c);
		h.onEachTick(() -> {
			c.now++;
			for (Object[] d : new ArrayList<>(c.due)) if ((int) d[0] <= c.now) {
				c.due.remove(d);
				((Runnable) d[1]).run();
			}
			for (Runnable x : new ArrayList<>(c.each)) x.run();
			if (t[0] < 0) return;
			boolean up = true;
			for (int x = -16; x <= 56; x += 16) up &= h.getLevel().isPositionEntityTicking(o.offset(x, 0, 0));
			if (up && ++t[0] > 3) {
				t[0] = -1;
				for (Entity e : h.getLevel().getEntities((Entity) null, new AABB(o).inflate(70, 20, 20))) if (!(e instanceof ServerPlayer)) e.discard();
				test.run();
			}
		});
	}

	/** A ring-flying player: a charged ring in hand, flying. */
	private static ServerPlayer flyer(GameTestHelper h, Vec3 at) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		p.getAbilities().invulnerable = true;
		ItemStack ring = new ItemStack(ModRegistry.POWER_RING);
		PowerRingItem.setCharge(ring, 1000);
		p.setItemSlot(EquipmentSlot.MAINHAND, ring);
		fly(p, at, 10);
		return p;
	}

	/** Puts the flyer at {@code at} facing +x, looking {@code pitch} degrees down, flying. */
	private static void fly(ServerPlayer p, Vec3 at, float pitch) {
		p.getAbilities().mayfly = true;
		p.getAbilities().flying = true;
		p.snapTo(at.x, at.y, at.z, -90, pitch);
		p.setYHeadRot(-90);
	}

	private static Mob zombie(GameTestHelper h, Vec3 at, boolean tough) {
		Mob z = EntityTypes.ZOMBIE.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		z.snapTo(at.x, at.y, at.z, 90, 0);
		z.setPersistenceRequired();
		z.setSilent(true);
		if (tough) z.setPermanentlyInvulnerable(true);
		h.getLevel().addFreshEntity(z);
		return z;
	}

	/**
	 * Grab a zombie flying low, drag it 30 blocks through a hill and a tree, bury it with a steep dive, and it lies there
	 * paralysed until its time is up; a second player sees all of it.
	 */
	@GameTest(maxTicks = 500)
	public void flyslamGrabDragBurrow(GameTestHelper h) {
		BlockPos o = field(h);
		hill(h, o, 14, 18);
		tree(h, o, 28);
		double g = o.getY();
		ready(h, o, () -> {
			ServerPlayer a = flyer(h, new Vec3(o.getX() - 10.5, g + 1.0, o.getZ() + 0.5));
			ServerPlayer b = flyer(h, new Vec3(o.getX() + 10.5, g + 7, o.getZ() + 4.5));
			Mob z = zombie(h, new Vec3(o.getX() + 0.5, g, o.getZ() + 0.5), true);
			int[] t = {0};
			int[] stage = {0};
			int[] dragged = {0};
			int[] mostChunks = {0};
			long[] grabbedAt = {-1};
			Vec3[] pos = {a.position()};
			each(h, () -> {
				t[0]++;
				Vec3 p = pos[0];
				switch (stage[0]) {
					case 0 -> {
						// Low and level at 18 blocks a second into it.
						p = p.add(0.9, 0, 0);
						fly(a, p, 10);
						if (FlySlam.holding(a) == z) {
							stage[0] = 1;
							grabbedAt[0] = t[0];
						} else check(h, p.x < o.getX() + 6, "flying low into the zombie never caught it (at " + (p.x - o.getX()) + ")");
					}
					case 1 -> {
						// Held, dropping onto the ground: looking well down so the body is in it.
						p = new Vec3(p.x + 0.9, Math.max(g + 0.3, p.y - 0.15), p.z);
						fly(a, p, 50);
						if (p.x >= o.getX() + 36) stage[0] = 2;
					}
					case 2 -> {
						// Up out of the trench...
						p = p.add(0.6, 0.6, 0);
						fly(a, p, 20);
						if (p.y >= g + 4) stage[0] = 3;
					}
					case 3 -> {
						// ...and a steep dive straight in.
						p = p.add(0.45, -0.95, 0);
						fly(a, p, 75);
						if (FlySlam.holding(a) == null) stage[0] = 4;
						else check(h, p.y > g - 3, "the dive went under the ground without burying the body");
					}
					default -> fly(a, p, 30);
				}
				pos[0] = p;
				fly(b, b.position(), 20);
				SlamNet.Held held = SlamNet.held(z);
				if (held != null && held.pose() == SlamNet.DRAGGED) dragged[0]++;
				int falling = h.getLevel().getEntitiesOfClass(FallingBlockEntity.class, new AABB(o).inflate(70, 20, 20)).size();
				mostChunks[0] = Math.max(mostChunks[0], falling);
				if (stage[0] == 1 || stage[0] == 2) check(h, FlySlam.holding(a) == z, "it let go of the body while dragging, at " + (p.x - o.getX()));
				check(h, FlySlam.holding(b) == null, "the second player caught something");
				if (stage[0] == 4) {
					stage[0] = 5;
					ServerLevel level = h.getLevel();
					// The drag: a trench in the grass behind, the hill and the tree cut through, the dirt thrown up.
					int trench = 0;
					for (int x = 4; x <= 34; x++) if (level.getBlockState(o.offset(x, -1, 0)).isAir()) trench++;
					check(h, trench >= 18, "no trench along the drag: " + trench + " of 31 grass blocks gone");
					int cut = 0;
					for (int x = 14; x <= 18; x++) if (level.getBlockState(o.offset(x, 1, 0)).isAir()) cut++;
					check(h, cut >= 4, "the hill was not cut through: " + cut + " of 5");
					check(h, level.getBlockState(o.offset(28, 1, 0)).isAir() || level.getBlockState(o.offset(28, 0, 0)).isAir(), "the tree was not broken through");
					check(h, mostChunks[0] >= 4, "no dirt thrown up as chunks: " + mostChunks[0]);
					check(h, dragged[0] >= 15, "it was hardly dragged face down: " + dragged[0] + " ticks");
					// The dive: buried in the ground and paralysed.
					SlamNet.Held now = SlamNet.held(z);
					check(h, now != null && now.pose() == SlamNet.BURIED && now.by() < 0, "the dive did not bury it: " + now);
					check(h, z.getY() < g - 0.9, "it is not in the ground: feet " + (z.getY() - g));
					check(h, FlySlam.pinned(z) && z.isNoAi(), "it is not paralysed in the ground");
					// The second player is near enough to be sent all of it and sees the same body.
					check(h, PlayerLookup.around(level, z.position(), 96).contains(b) && PlayerLookup.around(level, z.position(), 96).contains(a), "a player is out of range of the moments");
					long until = FlySlam.pinnedUntil(z), left = until - level.getGameTime();
					check(h, left > 40 && left < 400, "paralysed for a strange time: " + left);
					later(h, (int) left + 4, () -> {
						check(h, !FlySlam.pinned(z) && !z.isNoAi() && SlamNet.held(z) == null, "it never got its mind back");
						h.succeed();
					});
				}
			});
		});
	}

	/** Fast into obsidian: the body is splattered on it and pinned there. */
	@GameTest(maxTicks = 200)
	public void flyslamWallSplatter(GameTestHelper h) {
		BlockPos o = field(h);
		for (int z = -3; z <= 3; z++) for (int y = 0; y < 5; y++) h.getLevel().setBlock(o.offset(7, y, z), Blocks.OBSIDIAN.defaultBlockState(), 2);
		double g = o.getY();
		ready(h, o, () -> {
			ServerPlayer a = flyer(h, new Vec3(o.getX() - 10.5, g + 1.0, o.getZ() + 0.5));
			Mob z = zombie(h, new Vec3(o.getX() + 0.5, g, o.getZ() + 0.5), true);
			Vec3[] pos = {a.position()};
			boolean[] done = {false};
			each(h, () -> {
				if (done[0]) return;
				Vec3 p = pos[0].add(1.5, 0, 0);
				if (p.x > o.getX() + 6.2) p = new Vec3(o.getX() + 6.2, p.y, p.z);
				pos[0] = p;
				fly(a, p, 10);
				SlamNet.Held held = SlamNet.held(z);
				if (held != null && held.by() < 0) {
					done[0] = true;
					check(h, held.pose() == SlamNet.PINNED && held.tier() == SlamMath.SPLATTER, "not splattered and pinned: " + held);
					check(h, FlySlam.pinned(z), "not held fast on the wall");
					check(h, h.getLevel().getBlockState(o.offset(7, 1, 0)).is(Blocks.OBSIDIAN), "obsidian gave way");
					h.succeed();
				}
			});
			later(h, 120, () -> check(h, done[0], "never slammed: held " + SlamNet.held(z) + " by " + FlySlam.holding(a)));
		});
	}

	/** A zombie that dies as it is caught is still in your hands, as a body. */
	@GameTest(maxTicks = 200)
	public void flyslamDeadBodyStaysHeld(GameTestHelper h) {
		BlockPos o = field(h);
		double g = o.getY();
		ready(h, o, () -> {
			ServerPlayer a = flyer(h, new Vec3(o.getX() - 10.5, g + 1.0, o.getZ() + 0.5));
			Mob z = zombie(h, new Vec3(o.getX() + 0.5, g, o.getZ() + 0.5), false);
			z.setHealth(1);
			Vec3[] pos = {a.position()};
			int[] heldDead = {0};
			each(h, () -> {
				Vec3 p = pos[0].add(0.8, 0, 0);
				pos[0] = p;
				fly(a, p, 15);
				if (FlySlam.holding(a) == z && !z.isAlive()) heldDead[0]++;
				if (heldDead[0] >= 10) {
					check(h, Corpses.is(z) && !z.isRemoved(), "the dead zombie is not a body that stays");
					h.succeed();
				}
			});
			later(h, 120, () -> check(h, heldDead[0] >= 10, "the dead body was not kept in hand: " + heldDead[0] + " ticks, holding " + FlySlam.holding(a)));
		});
	}

	/** Two flyers side by side each catch and hold their own zombie; one held is never caught by the other. */
	@GameTest(maxTicks = 200)
	public void flyslamTwoFlyers(GameTestHelper h) {
		BlockPos o = field(h);
		double g = o.getY();
		ready(h, o, () -> {
			ServerPlayer a = flyer(h, new Vec3(o.getX() - 10.5, g + 1.0, o.getZ() - 2.5));
			ServerPlayer b = flyer(h, new Vec3(o.getX() - 10.5, g + 1.0, o.getZ() + 3.5));
			Mob za = zombie(h, new Vec3(o.getX() + 0.5, g, o.getZ() - 2.5), true);
			Mob zb = zombie(h, new Vec3(o.getX() + 0.5, g, o.getZ() + 3.5), true);
			Vec3[] pa = {a.position()}, pb = {b.position()};
			int[] both = {0};
			each(h, () -> {
				pa[0] = pa[0].add(0.8, 0, 0);
				pb[0] = pb[0].add(0.8, 0, 0);
				fly(a, pa[0], 15);
				fly(b, pb[0], 15);
				if (FlySlam.holding(a) == za && FlySlam.holding(b) == zb) both[0]++;
				if (both[0] >= 8) {
					SlamNet.Held ha = SlamNet.held(za), hb = SlamNet.held(zb);
					check(h, ha != null && ha.by() == a.getId() && hb != null && hb.by() == b.getId(), "the bodies do not say who holds them");
					SlamNet.Holder sa = SlamNet.holder(a);
					check(h, sa != null && sa.body() == za.getId(), "the flyer does not say what it holds");
					h.succeed();
				}
			});
			later(h, 120, () -> check(h, both[0] >= 8, "both did not hold their own: " + FlySlam.holding(a) + " / " + FlySlam.holding(b)));
		});
	}

	/** The sums go the right way. */
	@GameTest(maxTicks = 20)
	public void flyslamSums(GameTestHelper h) {
		check(h, SlamMath.tier(0.5, 0.75, 1.25, 1.85) == SlamMath.PIN && SlamMath.tier(1.0, 0.75, 1.25, 1.85) == SlamMath.CRUSH
				&& SlamMath.tier(1.5, 0.75, 1.25, 1.85) == SlamMath.SPLATTER && SlamMath.tier(2.5, 0.75, 1.25, 1.85) == SlamMath.BREAK, "slam tiers out of order");
		int zombie = SlamMath.paralyse(100, 20, 1, 0, 0.45), golem = SlamMath.paralyse(100, 100, 0.3, 0, 0.45), chicken = SlamMath.paralyse(100, 4, 1, 0, 0.45);
		check(h, zombie == 100 && golem < zombie && chicken > zombie, "paralysis not by strength: " + chicken + " " + zombie + " " + golem);
		check(h, SlamMath.paralyse(100, 20, 1, 2, 0.45) > zombie, "a harder slam does not pin it longer");
		check(h, SlamMath.burrows(SlamMath.diveAngle(0.45, -0.95, 0), 1.05, 50, 0.55) && !SlamMath.burrows(SlamMath.diveAngle(0.9, -0.1, 0), 0.9, 50, 0.55), "the burrow angle is wrong");
		h.succeed();
	}
}
