package com.sparky.lanternring.test;

import com.sparky.lanternring.block.CarvedBlock;
import com.sparky.lanternring.toolkit.AxeChops;
import com.sparky.lanternring.toolkit.ChainsawCut;
import com.sparky.lanternring.toolkit.ChainsawItem;
import com.sparky.lanternring.toolkit.FallingTree;
import com.sparky.lanternring.toolkit.ThrownAxe;
import com.sparky.lanternring.toolkit.Toolkit;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT: axes chop a notch and stick; enough chops fell the tree away from the side chopped, it lands, hurts what it lands
 * on and breaks into its drops; a log with no tree on it only breaks; a thrown axe spins, sticks in wood and rides in a body
 * until the body is gone; a chainsaw with no fuel does not start; a running one cuts a log through (the tree falls away from the
 * cutter) and chews a body. Each test on its own ground far from the rest.
 */
public class ToolkitServerTest {
	private static int made;

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** A stone floor of its own in open air, chunks kept loaded; returns the floor's middle (air above it). */
	private static synchronized BlockPos ground(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-41008 - 128 * made++, 150, -21008);
		for (int x = (o.getX() - 40) >> 4; x <= (o.getX() + 40) >> 4; x++) for (int z = (o.getZ() - 40) >> 4; z <= (o.getZ() + 40) >> 4; z++) level.setChunkForced(x, z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-16, -1, -16), o.offset(16, 14, 16)))
			level.setBlock(p, p.getY() < o.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
		level.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(30)).forEach(e -> e.discard());
		return o;
	}

	/** An oak: a stump log at {@code o}, trunk up to o+6, a leaf crown round the top. */
	private static void tree(ServerLevel level, BlockPos o) {
		for (int y = 0; y <= 6; y++) level.setBlock(o.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++)
				for (int y = 4; y <= 7; y++) {
					BlockPos p = o.offset(dx, y, dz);
					if (level.getBlockState(p).isAir() && Math.abs(dx) + Math.abs(dz) + (y == 7 ? 2 : 0) <= 3) level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 2);
				}
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at, float yaw, ItemStack hold) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.snapTo(at.x, at.y, at.z, yaw, 0);
		p.setItemInHand(InteractionHand.MAIN_HAND, hold);
		return p;
	}

	private static FallingTree falling(ServerLevel level, BlockPos o) {
		List<FallingTree> t = level.getEntitiesOfClass(FallingTree.class, new AABB(o).inflate(12));
		return t.isEmpty() ? null : t.get(0);
	}

	private static Mob pig(ServerLevel level, Vec3 at) {
		Mob m = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
		m.snapTo(at.x, at.y, at.z, 0, 0);
		m.setNoAi(true);
		m.setPersistenceRequired();
		level.addFreshEntity(m);
		return m;
	}

	/** Chops from the south: a notch, the blade stuck; the tree falls north, lands on the pig there, and drops its logs north. */
	@GameTest(maxTicks = 400)
	public void axeFellsTreeAwayFromChopSide(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), cut = o.above();
		tree(level, o);
		ServerPlayer p = player(h, new Vec3(cut.getX() + 0.5, o.getY(), cut.getZ() + 1.8), 180, new ItemStack(Items.IRON_AXE));
		Mob under = pig(level, new Vec3(cut.getX() + 0.5, o.getY(), cut.getZ() - 4.5));
		float health = under.getHealth();
		AxeChops.chop(p, cut, Direction.SOUTH);
		check(h, level.getBlockState(cut).getBlock() instanceof CarvedBlock, "the first chop did not cut a notch: " + level.getBlockState(cut));
		check(h, AxeChops.stuck(p), "the axe did not stick in the wood");
		int[] chops = {1};
		for (int i = 1; i <= 16; i++) {
			h.runAtTickTime(i * 10, () -> {
				if (falling(level, o) == null && TreeFellCheck.standing(level, cut)) {
					AxeChops.chop(p, cut, Direction.SOUTH);
					chops[0]++;
				}
			});
		}
		h.runAtTickTime(175, () -> {
			FallingTree t = falling(level, o);
			check(h, t != null || !level.getBlockState(cut.above(3)).is(Blocks.OAK_LOG), "no tree fell after " + chops[0] + " chops");
			if (t != null) check(h, Math.abs(Math.abs(t.way()) - 180) < 20, "it falls toward " + t.way() + "°, not north (away from the south chops)");
			check(h, chops[0] >= 3, "fell in " + chops[0] + " chops: too few for an iron axe");
		});
		h.runAtTickTime(390, () -> {
			check(h, falling(level, o) == null, "the falling tree is still there");
			check(h, level.getBlockState(o).is(Blocks.OAK_LOG), "the stump went");
			check(h, level.getBlockState(cut.above(2)).isAir(), "the trunk is still standing");
			List<ItemEntity> logs = level.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(12), e -> e.getItem().is(Items.OAK_LOG));
			int north = 0;
			for (ItemEntity e : logs) if (e.getZ() < cut.getZ() - 1) north++;
			check(h, north >= 3, "logs north of the stump: " + north + " of " + logs.size());
			check(h, under.getHealth() < health || !under.isAlive(), "the pig it fell on was not hurt");
			h.succeed();
		});
	}

	/** A log with no leaves round it (a beam) only breaks. */
	@GameTest(maxTicks = 300)
	public void axeBreaksALoneLog(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), beam = o.above();
		level.setBlock(beam, Blocks.SPRUCE_LOG.defaultBlockState(), 2);
		level.setBlock(beam.above(), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
		ServerPlayer p = player(h, new Vec3(beam.getX() + 0.5, o.getY(), beam.getZ() + 1.8), 180, new ItemStack(Items.DIAMOND_AXE));
		for (int i = 0; i <= 20; i++) h.runAtTickTime(1 + i * 10, () -> {
			if (TreeFellCheck.standing(level, beam)) AxeChops.chop(p, beam, Direction.SOUTH);
		});
		h.runAtTickTime(240, () -> {
			check(h, !TreeFellCheck.standing(level, beam), "the beam log is still there");
			check(h, falling(level, o) == null, "a lone log fell as a tree");
			check(h, level.getBlockState(beam.above()).is(Blocks.SPRUCE_LOG), "the log above went with it");
			h.succeed();
		});
	}

	/** Thrown at a log wall: it turns as it flies, sticks and stops turning; thrown at a pig: it rides in it until the pig is gone. */
	@GameTest(maxTicks = 200)
	public void thrownAxeSticksInWoodAndBodies(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		for (int x = -2; x <= 2; x++) for (int y = 0; y < 4; y++) level.setBlock(o.offset(x, y, -8), Blocks.OAK_LOG.defaultBlockState(), 2);
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, ItemStack.EMPTY);
		ThrownAxe wall = new ThrownAxe(level, p, new ItemStack(Items.STONE_AXE));
		wall.setPos(o.getX() + 0.5, o.getY() + 1.5, o.getZ() + 0.5);
		wall.shoot(0, 0.05, -1, 1.8f, 0);
		level.addFreshEntity(wall);
		Mob target = pig(level, new Vec3(o.getX() + 6.5, o.getY(), o.getZ() - 3.5));
		float health = target.getHealth();
		ThrownAxe body = new ThrownAxe(level, p, new ItemStack(Items.IRON_AXE));
		body.setPos(o.getX() + 6.5, o.getY() + 0.7, o.getZ() + 1.5);
		body.shoot(0, 0, -1, 1.6f, 0);
		level.addFreshEntity(body);
		float[] t0 = new float[1];
		h.runAtTickTime(2, () -> t0[0] = wall.turn(0));
		h.runAtTickTime(4, () -> check(h, wall.turn(0) != t0[0] || wall.bitIn(), "the axe does not turn in flight"));
		h.runAtTickTime(40, () -> {
			check(h, wall.bitIn() && wall.stuckIn() < 0, "the axe did not stick in the log wall (at " + wall.blockPosition() + ")");
			check(h, wall.turn(0) == wall.turn(1), "a stuck axe still turns");
			check(h, body.stuckIn() == target.getId(), "the axe is not riding in the pig (in " + body.stuckIn() + ")");
			check(h, target.getHealth() < health, "the pig was not hurt");
			target.discard();
		});
		h.runAtTickTime(60, () -> {
			check(h, body.stuckIn() < 0, "the axe stayed in a body that is gone");
			h.succeed();
		});
	}

	/** No fuel: pulling the cord never starts it. */
	@GameTest(maxTicks = 40)
	public void emptyChainsawWillNotStart(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		ItemStack saw = new ItemStack(Toolkit.CHAINSAW);
		saw.set(Toolkit.SAW_FUEL, 0);
		ServerPlayer p = player(h, Vec3.atBottomCenterOf(o), 0, saw);
		for (int i = 0; i < 6; i++) {
			saw.getItem().use(level, p, InteractionHand.MAIN_HAND);
		}
		check(h, !ChainsawItem.running(saw), "an empty chainsaw started");
		saw.set(Toolkit.SAW_FUEL, ChainsawItem.TANK);
		for (int i = 0; i < 12 && !ChainsawItem.running(saw); i++) {
			saw.getItem().use(level, p, InteractionHand.MAIN_HAND);
		}
		check(h, ChainsawItem.running(saw), "a full chainsaw never started in 12 pulls");
		h.succeed();
	}

	/** Running into a trunk: through in well under a second and the tree falls away from the cutter; into a pig: it is chewed. */
	@GameTest(maxTicks = 300)
	public void chainsawFellsAndChews(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), cut = o.above();
		tree(level, o);
		ItemStack saw = new ItemStack(Toolkit.CHAINSAW);
		saw.set(Toolkit.SAW_FUEL, ChainsawItem.TANK);
		ChainsawItem.set(saw, ChainsawItem.IDLE);
		// Standing east of it, looking west at the cut log.
		ServerPlayer p = player(h, new Vec3(cut.getX() + 1.9, o.getY(), cut.getZ() + 0.5), 90, saw);
		p.snapTo(cut.getX() + 1.9, o.getY() - 0.1, cut.getZ() + 0.5, 90, 0);
		int[] ticks = {0};
		for (int i = 1; i <= 30; i++) h.runAtTickTime(i, () -> {
			if (falling(level, o) == null) {
				ticks[0]++;
				ChainsawCut.tick(level, p, saw, ticks[0]);
			}
		});
		h.runAtTickTime(40, () -> {
			FallingTree t = falling(level, o);
			check(h, t != null, "no tree fell after " + ticks[0] + " ticks of cutting");
			check(h, ticks[0] <= 20, "took " + ticks[0] + " ticks to cut one log");
			check(h, Math.abs(t.way() + 90) < 20, "it falls toward " + t.way() + "°, not west (away from the cutter)");
		});
		Mob[] chewed = new Mob[1];
		float[] health = new float[1];
		h.runAtTickTime(200, () -> {
			chewed[0] = pig(level, new Vec3(p.getX() - 1.6, o.getY(), p.getZ()));
			health[0] = chewed[0].getHealth();
			// Looking down at it, as you would.
			p.snapTo(p.getX(), p.getY(), p.getZ(), 90, 32);
		});
		for (int i = 1; i <= 20; i++) {
			int k = i;
			h.runAtTickTime(200 + i, () -> {
				int s = ChainsawCut.tick(level, p, saw, k);
				if (k == 10) check(h, s == ChainsawItem.CUT_FLESH, "the saw did not bite the pig (state " + s + ")");
			});
		}
		h.runAtTickTime(224, () -> {
			check(h, chewed[0].getHealth() < health[0] || !chewed[0].isAlive(), "the pig was not hurt");
			h.succeed();
		});
	}

	/** Small helper: is there still a log (whole or cut) at pos? */
	private static final class TreeFellCheck {
		static boolean standing(ServerLevel level, BlockPos pos) {
			return com.sparky.lanternring.toolkit.TreeFell.isLog(level, pos);
		}
	}
}
