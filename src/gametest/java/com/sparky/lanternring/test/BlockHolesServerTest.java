package com.sparky.lanternring.test;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.ChipGrid;
import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 🕳 BLOCKHOLES: rounds cut real holes. Each calibre cuts its own cuboid size; a .338 goes through a log, a 1911 chips in and a
 * few of them bore through; a hole you can see through you can shoot through; blocks hit together are cut together; edges chip;
 * obsidian holds; a cut block still drops itself; a block shot to bits goes. Each test on its own ground far from the rest.
 */
public class BlockHolesServerTest {
	private static int made;
	private static final int FULL = ChipGrid.CELLS;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** Open air of its own, chunks kept loaded; returns a spot in the middle. */
	private static synchronized BlockPos ground(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-27008 - 96 * made++, 200, -15008);
		for (int x = (o.getX() - 24) >> 4; x <= (o.getX() + 24) >> 4; x++) for (int z = (o.getZ() - 24) >> 4; z <= (o.getZ() + 24) >> 4; z++) level.setChunkForced(x, z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-8, -2, -8), o.offset(8, 6, 8))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		return o;
	}

	private static void fire(ServerLevel level, String gun, Vec3 at, Vec3 way) {
		Vec3 d = way.normalize();
		Ballistics.fire(level, null, Guns.byId(gun), false, 1, at.subtract(d.scale(3)), d);
	}

	private static ChipGrid grid(ServerLevel level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof CarvedBlockEntity c ? c.grid() : null;
	}

	/** Does a line of sight from {@code a} to {@code b} get past the block at pos? */
	private static boolean seeThrough(ServerLevel level, BlockPos pos, Vec3 a, Vec3 b) {
		BlockHitResult r = level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return r.getType() == HitResult.Type.MISS || !r.getBlockPos().equals(pos);
	}

	private static String said(ChipGrid g) {
		return g == null ? "not cut" : g.count() + "/" + FULL + " left";
	}

	@GameTest(maxTicks = 100)
	public void holesCuboidBySize(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		String[] guns = {Guns.M1911, "an94", "awm"};
		int[] cells = {1, 2, 4};
		for (int i = 0; i < 3; i++) {
			BlockPos pos = o.offset(i * 3, 0, 0);
			level.setBlock(pos, Blocks.OAK_LOG.defaultBlockState(), 2);
			fire(level, guns[i], new Vec3(pos.getX() + 0.53, pos.getY() + 0.47, pos.getZ() + 1), new Vec3(0, 0, -1));
		}
		for (int i = 0; i < 3; i++) {
			BlockPos pos = o.offset(i * 3, 0, 0);
			BlockState s = level.getBlockState(pos);
			ChipGrid g = grid(level, pos);
			check(h, s.is(ModRegistry.CARVED) && g != null, guns[i] + " did not cut the log: " + s);
			check(h, ((CarvedBlockEntity) level.getBlockEntity(pos)).real().is(Blocks.OAK_LOG), guns[i] + ": the cut block forgot it was a log");
			int taken = FULL - g.count(), cube = cells[i] * cells[i] * cells[i];
			check(h, taken > 0 && taken % cube == 0, guns[i] + " took " + taken + " sixteenths, not in " + cells[i] + "-sixteenth cuboids");
			check(h, !g.solidAt(0.53, 0.47, 0.97), guns[i] + " left the way in whole: " + said(g));
			// The 1911 chips in a third of the way; the AN-94 bores most of the way; the .338 goes out the back.
			if (i == 0) check(h, g.solidAt(0.53, 0.47, 0.5) && g.solidAt(0.53, 0.47, 0.03), "a 1911 round went too deep in a log: " + said(g));
			if (i == 1) check(h, !g.solidAt(0.53, 0.47, 0.5), "an AN-94 round did not reach the middle of a log: " + said(g));
			if (i == 2) check(h, !g.solidAt(0.53, 0.47, 0.03), "a .338 did not go through a log: " + said(g));
		}
		// The .338's hole is seen through; the 1911's is not.
		Vec3 a = new Vec3(o.getX() + 6.53, o.getY() + 0.47, o.getZ() + 2), b = a.add(0, 0, -4);
		check(h, seeThrough(level, o.offset(6, 0, 0), a, b), "no sight through the .338's hole");
		check(h, !seeThrough(level, o, a.add(-6, 0, 0), b.add(-6, 0, 0)), "sight through a log a 1911 only chipped");
		h.succeed();
	}

	@GameTest(maxTicks = 100)
	public void holesDiagonalThroughOneBlock(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		Vec3 way = new Vec3(1, -0.45, -1).normalize();
		// A .338 through a log corner to corner: in on one face, out of another, a bore between.
		level.setBlock(o, Blocks.OAK_LOG.defaultBlockState(), 2);
		Vec3 mid = Vec3.atCenterOf(o);
		fire(level, "awm", mid, way);
		ChipGrid g = grid(level, o);
		check(h, g != null, "the .338 did not cut the log");
		check(h, !g.solidAt(0.5, 0.5, 0.5), "no bore through the middle: " + said(g));
		Vec3 in = mid.subtract(way.scale(0.62)), out = mid.add(way.scale(0.62));
		check(h, seeThrough(level, o, in.subtract(way.scale(2)), out.add(way.scale(2))), "no sight along the diagonal: " + said(g));
		check(h, g.count() > FULL / 3, "the .338 took too much of one log: " + said(g));
		// A 1911 into stone the same way only chips it.
		BlockPos st = o.offset(4, 0, 0);
		level.setBlock(st, Blocks.STONE.defaultBlockState(), 2);
		fire(level, Guns.M1911, Vec3.atCenterOf(st), way);
		ChipGrid s = grid(level, st);
		check(h, s != null && s.count() < FULL && s.count() > FULL - 700, "a 1911 into stone: " + said(s));
		check(h, s.solidAt(0.5, 0.5, 0.5), "a 1911 reached the middle of stone");
		h.succeed();
	}

	@GameTest(maxTicks = 200)
	public void holesShootThroughWhatYouSeeThrough(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		level.setBlock(o, Blocks.SPRUCE_LOG.defaultBlockState(), 2);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-2, -1, -6), o.offset(2, -1, 0))) level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
		// 🧱 CHIPFALL: a floor in the sky hangs on nothing and falls once cut near; bedrock under it holds it up.
		level.setBlock(o.offset(0, -2, -3), Blocks.BEDROCK.defaultBlockState(), 2);
		Vec3 at = new Vec3(o.getX() + 0.5, o.getY() + 0.55, o.getZ() + 1), way = new Vec3(0, 0, -1);
		int shots = 0;
		while (!seeThrough(level, o, at.add(0, 0, 2), at.add(0, 0, -3)) && shots < 8) {
			fire(level, Guns.M1911, at, way);
			shots++;
		}
		check(h, shots >= 2 && shots <= 6, "a log took " + shots + " 1911 rounds to see through (2-6 wanted): " + said(grid(level, o)));
		// Now a body behind it takes the next round, which goes down the hole.
		Mob z = EntityTypes.HUSK.create(level, EntitySpawnReason.MOB_SUMMONED);
		z.snapTo(o.getX() + 0.5, o.getY() - 1 + 1, o.getZ() - 2.5, 0, 0);
		z.setNoAi(true);
		level.addFreshEntity(z);
		z.setHealth(20);
		int left = grid(level, o).count();
		h.runAfterDelay(3, () -> {
			Ballistics.fire(level, null, Guns.byId(Guns.M1911), false, 1, at.add(0, 0, 2), way);
			check(h, z.getHealth() < 20 || !z.isAlive(), "a round down a hole you can see through did not reach the body behind");
			check(h, grid(level, o).count() >= left - 40, "the round down the hole cut the log again");
			z.discard();
			h.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void holesBlocksCutTogether(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		// Four logs in a square, hit where all four meet: all four open as one hole.
		for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++) level.setBlock(o.offset(x, y, 0), Blocks.BIRCH_LOG.defaultBlockState(), 2);
		fire(level, "awm", new Vec3(o.getX() + 1, o.getY() + 1, o.getZ() + 1), new Vec3(0.15, -0.1, -1));
		int cut = 0;
		for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++) if (grid(level, o.offset(x, y, 0)) != null) cut++;
		check(h, cut == 4, "a round where four logs meet cut " + cut + " of them");
		// A shot along the line between two blocks opens both.
		BlockPos a = o.offset(4, 0, 0), b = a.east();
		level.setBlock(a, Blocks.DIRT.defaultBlockState(), 2);
		level.setBlock(b, Blocks.DIRT.defaultBlockState(), 2);
		fire(level, "an94", new Vec3(b.getX(), b.getY() + 0.5, b.getZ() + 1), new Vec3(0, 0, -1));
		check(h, grid(level, a) != null && grid(level, b) != null, "a round along the seam opened " + said(grid(level, a)) + " and " + said(grid(level, b)));
		h.succeed();
	}

	@GameTest(maxTicks = 100)
	public void holesEdgesChipHardHolds(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		level.setBlock(o, Blocks.STONE.defaultBlockState(), 2);
		// Just under the top edge: the edge comes off.
		fire(level, "deagle", new Vec3(o.getX() + 0.5, o.getY() + 0.95, o.getZ() + 1), new Vec3(0, 0, -1));
		ChipGrid g = grid(level, o);
		check(h, g != null && !g.at(8, 15, 15) && !g.at(8, 15, 14), "the top edge did not chip: " + said(g));
		check(h, g.at(8, 4, 15) && g.at(0, 15, 15), "more than the edge came off: " + said(g));
		BlockPos ob = o.offset(3, 0, 0);
		level.setBlock(ob, Blocks.OBSIDIAN.defaultBlockState(), 2);
		fire(level, "awm", Vec3.atCenterOf(ob).add(0, 0, 0.5), new Vec3(0, 0, -1));
		check(h, level.getBlockState(ob).is(Blocks.OBSIDIAN), "obsidian was cut");
		BlockPos gl = o.offset(6, 0, 0);
		level.setBlock(gl, Blocks.GLASS.defaultBlockState(), 2);
		fire(level, Guns.M1911, Vec3.atCenterOf(gl).add(0, 0, 0.5), new Vec3(0, 0, -1));
		check(h, level.getBlockState(gl).is(Blocks.GLASS), "glass was cut, not cracked");
		h.succeed();
	}

	@GameTest(maxTicks = 100)
	public void holesCutBlockDropsAndCrumbles(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		level.setBlock(o, Blocks.OAK_LOG.defaultBlockState(), 2);
		fire(level, Guns.M1911, Vec3.atCenterOf(o).add(0, 0, 0.5), new Vec3(0, 0, -1));
		check(h, grid(level, o) != null, "not cut");
		boolean log = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(o), level, o, level.getBlockEntity(o)).stream().anyMatch(i -> i.is(Items.OAK_LOG));
		check(h, log, "a cut log would break without dropping a log");
		level.destroyBlock(o, false);
		// Shot all over, a block of dirt goes.
		BlockPos d = o.offset(4, 0, 0);
		level.setBlock(d, Blocks.DIRT.defaultBlockState(), 2);
		int shots = 0;
		for (int i = 0; i < 5 && !level.getBlockState(d).isAir(); i++) for (int j = 0; j < 5 && !level.getBlockState(d).isAir(); j++) {
			fire(level, "awm", new Vec3(d.getX() + 0.1 + i * 0.2, d.getY() + 0.1 + j * 0.2, d.getZ() + 1), new Vec3(0, 0, -1));
			shots++;
		}
		check(h, level.getBlockState(d).isAir(), "25 .338 rounds left dirt standing: " + said(grid(level, d)));
		h.succeed();
	}
}
