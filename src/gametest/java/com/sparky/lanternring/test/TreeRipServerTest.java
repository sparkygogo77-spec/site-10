package com.sparky.lanternring.test;

import com.sparky.lanternring.input.aimzones.AimZones;
import com.sparky.lanternring.toolkit.FallingTree;
import com.sparky.lanternring.toolkit.TreeFell;
import com.sparky.lanternring.trees.rip.Reactions;
import com.sparky.lanternring.trees.rip.RipNet;
import com.sparky.lanternring.trees.rip.RipTuning;
import com.sparky.lanternring.trees.rip.RippedTree;
import com.sparky.lanternring.trees.rip.TreeRip;
import com.sparky.lanternring.trees.rip.TreeRoots;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP: a birch torn out by the roots (the crater and the root ball), three held in a fan nine blocks out, one thrown
 * through a zombie and carrying it while a second player beside the line feels the gust, stone splintering a thrown tree, a
 * felled oak sending cows running, a redwood too heavy to throw (dragged, slows him, swings into a zombie), a blast knocking
 * a tree over, the aim zones choosing tree or mob by how far off the crosshair, and the numbers kept from players who are
 * not the owner or an operator. Each test on its own ground far from the rest.
 */
public class TreeRipServerTest {
	private static int made;

	/** Can lookups find {@code e} yet (its chunk loaded far enough for its entities to be seen)? */
	private static boolean findable(ServerLevel level, net.minecraft.world.entity.Entity e) {
		return level.getEntitiesOfClass(e.getClass(), e.getBoundingBox().inflate(0.5)).contains(e);
	}

	private static void trace(String what, RippedTree t) {
		if (t != null) com.sparky.lanternring.LanternRing.LOGGER.info("[treerip test] {}: state {} at {} moving {} forward {}", what, t.state(), t.position(), t.getDeltaMovement(), t.forward());
	}

	private static void check(GameTestHelper h, boolean ok, String why) {
		if (!ok) throw h.assertionException(Component.literal(why));
	}

	/** Grass over dirt (so roots have soil) in open air, chunks kept loaded; returns the floor's middle (air above it). */
	private static synchronized BlockPos ground(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = new BlockPos(-61008 - 160 * made++, 150, -31008);
		for (int x = (o.getX() - 48) >> 4; x <= (o.getX() + 48) >> 4; x++) for (int z = (o.getZ() - 48) >> 4; z <= (o.getZ() + 48) >> 4; z++) level.setChunkForced(x, z, true);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-24, -5, -44), o.offset(24, 24, 14))) {
			int y = p.getY() - o.getY();
			level.setBlock(p, y < -4 ? Blocks.STONE.defaultBlockState() : y < -1 ? Blocks.DIRT.defaultBlockState() : y == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
					: Blocks.AIR.defaultBlockState(), 2);
		}
		level.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(48)).forEach(e -> e.discard());
		level.getEntitiesOfClass(RippedTree.class, new AABB(o).inflate(48)).forEach(e -> e.discard());
		return o;
	}

	/** A tree: a trunk {@code tall} high at {@code o} ({@code wide} 1 or 2 across), a leaf crown round its top. */
	private static void tree(ServerLevel level, BlockPos o, Block log, Block leaves, int tall, int wide) {
		for (int y = 0; y < tall; y++) for (int dx = 0; dx < wide; dx++) for (int dz = 0; dz < wide; dz++) level.setBlock(o.offset(dx, y, dz), log.defaultBlockState(), 2);
		int r = wide == 1 ? 2 : 3;
		for (int dx = -r; dx < r + wide; dx++)
			for (int dz = -r; dz < r + wide; dz++)
				for (int y = tall - 3; y <= tall; y++) {
					BlockPos p = o.offset(dx, y, dz);
					int ex = dx < 0 ? -dx : Math.max(0, dx - wide + 1), ez = dz < 0 ? -dz : Math.max(0, dz - wide + 1);
					if (level.getBlockState(p).isAir() && ex + ez + (y == tall ? 2 : 0) <= r + 1) level.setBlock(p, leaves.defaultBlockState(), 2);
				}
	}

	private static ServerPlayer player(GameTestHelper h, Vec3 at, float yaw, float pitch) {
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		p.getAbilities().instabuild = false;
		// Bare hands: the power wants an empty hand (a mock player may join holding something).
		p.getInventory().clearContent();
		p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
		p.snapTo(at.x, at.y, at.z, yaw, pitch);
		turn(p, yaw, pitch);
		return p;
	}

	/** Faces {@code p} (body and head: a living thing's view follows its head). */
	private static void turn(ServerPlayer p, float yaw, float pitch) {
		p.snapTo(p.getX(), p.getY(), p.getZ(), yaw, pitch);
		p.setYHeadRot(yaw);
		p.yHeadRotO = yaw;
		p.yBodyRot = p.yBodyRotO = yaw;
	}

	/** Turns {@code p} to look at {@code at}. */
	private static void look(ServerPlayer p, Vec3 at) {
		Vec3 d = at.subtract(p.getEyePosition());
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		turn(p, yaw, pitch);
	}

	private static <T extends Mob> T mob(ServerLevel level, EntityType<T> type, Vec3 at, boolean ai) {
		T m = type.create(level, EntitySpawnReason.COMMAND);
		m.snapTo(at.x, at.y, at.z, 0, 0);
		m.setNoAi(!ai);
		m.setPersistenceRequired();
		level.addFreshEntity(m);
		return m;
	}

	private static List<RippedTree> trees(ServerLevel level, BlockPos o) {
		return level.getEntitiesOfClass(RippedTree.class, new AABB(o).inflate(48));
	}

	/** Use on a birch: it tears out with its roots, leaving a crater; the roots snap, it gets a point and hovers ~9 blocks ahead. */
	@GameTest(maxTicks = 200)
	public void ripTearsRootsAndHoldsAhead(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), birch = o.offset(0, 0, -5);
		tree(level, birch, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 7, 1);
		TreeRoots.Ball ball = TreeRoots.grow(level, List.of(birch), Blocks.BIRCH_LOG.defaultBlockState(), TreeRoots.seed(birch));
		check(h, ball.roots().size() >= 2, "a birch grew only " + ball.roots().size() + " roots");
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0);
		RippedTree[] ripped = {null};
		// Tick 20: placed leaves settle on the first tick (a tree needs natural leaves) and the far chunks finish loading.
		h.runAtTickTime(20, () -> {
			look(p, Vec3.atCenterOf(birch.above(2)));
			TreeRip.input(p, RipNet.Input.RIP);
			List<RippedTree> t = TreeRip.held(p);
			check(h, t.size() == 1, "no tree was ripped (" + t.size() + "): can use " + TreeRip.canUse(p) + ", zones say " + AimZones.resolve(p) + ", look " + p.getViewVector(1f) + " eye " + p.getEyePosition());
			RippedTree tree = ripped[0] = t.get(0);
			check(h, level.getBlockState(birch.above(2)).isAir() && level.getBlockState(birch).isAir(), "the trunk is still standing");
			check(h, level.getBlockState(birch.below()).isAir(), "no crater under the trunk: " + level.getBlockState(birch.below()));
			long roots = tree.pieces().stream().filter(x -> x.kind() == RippedTree.ROOT).count();
			check(h, roots >= 2, "the ripped tree carries " + roots + " roots");
			check(h, tree.state() == RippedTree.RISING, "it is not rising: " + tree.state());
		});
		h.runAtTickTime(80, () -> {
			RippedTree tree = ripped[0];
			check(h, tree.state() == RippedTree.HELD, "it is not held after a second: " + tree.state());
			check(h, tree.pieces().stream().noneMatch(x -> x.kind() == RippedTree.ROOT || x.kind() == RippedTree.SOIL), "the roots did not snap off");
			check(h, tree.point() >= 0 && tree.point() < 5 && tree.tipLength() > 0.9f, "no sharp point: shape " + tree.point() + " length " + tree.tipLength());
			Vec3 mid = tree.world(new Vec3(0, tree.middle(), 0));
			double d = mid.distanceTo(p.getEyePosition());
			check(h, d > 6.5 && d < 11.5, "held " + d + " blocks from the eye, not about nine");
			check(h, mid.y > p.getEyeY() + 0.8, "not above the aim: " + (mid.y - p.getEyeY()));
			Vec3 f = tree.forward();
			check(h, f.dot(p.getViewVector(1f)) > 0.8, "its point does not face the aim: " + f);
			h.succeed();
		});
	}

	/** Three birches torn out one after another hover side by side in a fan. */
	@GameTest(maxTicks = 220)
	public void threeBirchesHeldInAFan(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h);
		BlockPos[] at = {o.offset(-5, 0, -6), o.offset(0, 0, -6), o.offset(5, 0, -6)};
		for (BlockPos b : at) tree(level, b, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 7, 1);
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0);
		for (int i = 0; i < 3; i++) {
			BlockPos b = at[i];
			h.runAtTickTime(1 + i * 12, () -> check(h, TreeRip.rip(p, b.above(2)) != null, "could not rip the birch at " + b));
		}
		h.runAtTickTime(110, () -> {
			List<RippedTree> held = TreeRip.held(p);
			check(h, held.size() == 3, "holds " + held.size() + " trees, not three");
			List<Vec3> mids = new ArrayList<>();
			for (int i = 0; i < held.size(); i++) {
				RippedTree t = held.get(i);
				check(h, t.slot() == i, "slots are not 0, 1, 2: " + t.slot());
				check(h, t.state() == RippedTree.HELD, "tree " + i + " not held: " + t.state());
				mids.add(t.world(new Vec3(0, t.middle(), 0)));
			}
			for (int i = 0; i < 3; i++) for (int j = i + 1; j < 3; j++) check(h, mids.get(i).distanceTo(mids.get(j)) > 1.2, "two trees overlap in the fan");
			double lo = Math.min(mids.get(0).x, Math.min(mids.get(1).x, mids.get(2).x)), hi = Math.max(mids.get(0).x, Math.max(mids.get(1).x, mids.get(2).x));
			check(h, hi - lo > 2.4, "the three are not spread side to side across his view: " + mids);
			TreeRip.dropAll(p);
			h.succeed();
		});
	}

	/** Thrown at a zombie: it goes through it and carries it, and a second player standing beside the line feels the gust. */
	@GameTest(maxTicks = 440)
	public void thrownTreePiercesZombieAndGustsSecondPlayer(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), birch = o.offset(3, 0, -2);
		tree(level, birch, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 7, 1);
		ServerPlayer a = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0);
		Mob zombie = mob(level, EntityTypes.ZOMBIE, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 20.5), false);
		ServerPlayer b = player(h, new Vec3(o.getX() + 3.6, o.getY(), o.getZ() - 10.5), 90, 0);
		zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		zombie.setHealth(200);
		Vec3 z0 = zombie.position();
		h.runAtTickTime(1, () -> check(h, TreeRip.rip(a, birch.above(2)) != null, "could not rip the birch"));
		boolean[] carried = {false};
		RippedTree[] thrown = {null};
		int[] at = {-1};
		float[] hp = {0};
		// Thrown once it is held and the far chunks are ready (the zombie and the second player can be found), then 75 ticks of flight.
		for (int t = 50; t < 340; t++) {
			int now = t;
			h.runAtTickTime(t, () -> {
				if (at[0] < 0) {
					if (!findable(level, zombie) || !findable(level, b)) return;
					look(a, zombie.getBoundingBox().getCenter());
					Reactions.LAST_FELT.remove(b.getUUID());
					hp[0] = zombie.getHealth();
					thrown[0] = TreeRip.throwOne(a);
					check(h, thrown[0] != null, "nothing was thrown");
					trace("thrown at the zombie", thrown[0]);
					at[0] = now;
				} else if (now < at[0] + 75) {
					if (thrown[0].carrying().contains(zombie)) carried[0] = true;
				} else if (now == at[0] + 75) end(h, zombie, hp[0], carried[0], z0, b, thrown[0]);
			});
		}
	}

	/** After the throw: through the zombie (more than burning in the sun would take), carried, the gust felt, the tree landed. */
	private static void end(GameTestHelper h, Mob zombie, float hp, boolean carried, Vec3 z0, ServerPlayer b, RippedTree thrown) {
		check(h, zombie.isDeadOrDying() || zombie.getHealth() < hp - 7, "the tree did not go through the zombie (" + hp + " to " + zombie.getHealth() + ")");
		check(h, carried || zombie.position().distanceTo(z0) > 2, "the zombie was not carried on the point");
		Reactions.Last felt = Reactions.LAST_FELT.get(b.getUUID());
		check(h, felt != null && felt.kind() == Reactions.GUST && felt.strength() > 0.1f, "the second player felt no gust: " + felt);
		check(h, thrown.state() == RippedTree.STUCK || thrown.isRemoved() || thrown.state() == RippedTree.LYING, "the tree is still flying: " + thrown.state());
		h.succeed();
	}

	/** Thrown into stone it bursts into splinters (sticks), and is gone. */
	@GameTest(maxTicks = 220)
	public void thrownTreeSplintersOnStone(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), birch = o.offset(-3, 0, -2);
		tree(level, birch, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 7, 1);
		for (int x = -6; x <= 6; x++) for (int y = 0; y < 14; y++) level.setBlock(o.offset(x, y, -16), Blocks.STONE.defaultBlockState(), 2);
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, -4);
		h.runAtTickTime(1, () -> check(h, TreeRip.rip(p, birch.above(2)) != null, "could not rip the birch"));
		RippedTree[] t = {null};
		h.runAtTickTime(50, () -> {
			turn(p, 180, -6);
			t[0] = TreeRip.throwOne(p);
			check(h, t[0] != null, "nothing was thrown");
			trace("splinter thrown, eye " + p.getEyePosition() + " aim " + TreeRip.aim(p, 2.8), t[0]);
		});
		h.runAtTickTime(110, () -> {
			check(h, t[0].isRemoved(), "the tree did not splinter on the stone: " + t[0].state());
			List<ItemEntity> bits = level.getEntitiesOfClass(ItemEntity.class, new AABB(o.offset(0, 0, -16)).inflate(10),
					e -> e.getItem().is(Items.STICK) || e.getItem().is(Items.BIRCH_LOG));
			check(h, !bits.isEmpty(), "no splinters (sticks or logs) by the wall");
			check(h, level.getBlockState(o.offset(0, 2, -16)).is(Blocks.STONE), "the stone broke");
			h.succeed();
		});
	}

	/** A felled oak lands and the cows near it run from where it hit. */
	@GameTest(maxTicks = 320)
	public void felledTreeSendsCowsRunning(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), oak = o.offset(0, 0, -4);
		tree(level, oak, Blocks.OAK_LOG, Blocks.OAK_LEAVES, 7, 1);
		List<Mob> cows = new ArrayList<>();
		for (int i = 0; i < 3; i++) cows.add(mob(level, EntityTypes.COW, new Vec3(o.getX() - 3.5 + i * 3, o.getY(), o.getZ() - 14.5), true));
		int before = Reactions.fled;
		FallingTree[] t = {null};
		h.runAtTickTime(2, () -> t[0] = TreeFell.fell(level, oak.above(), new Vec3(0, 0, -1), null, net.minecraft.world.item.ItemStack.EMPTY));
		Vec3 land = Vec3.atCenterOf(oak).add(0, 0, -5);
		double[] d0 = new double[3];
		int[] ranAt = {-1};
		h.runAtTickTime(4, () -> check(h, t[0] != null, "the oak did not fall"));
		for (int tick = 6; tick < 300; tick++) {
			int now = tick;
			h.runAtTickTime(tick, () -> {
				if (ranAt[0] < 0) {
					int running = 0;
					for (Mob c : cows) if (Reactions.fleeing(c)) running++;
					if (running >= 2) {
						ranAt[0] = now;
						for (int i = 0; i < 3; i++) d0[i] = cows.get(i).position().distanceTo(land);
					} else if (now == 200) {
						throw h.assertionException(Component.literal("only " + running + " cows ran from the landing (reactions fled " + (Reactions.fled - before) + ")"));
					}
				} else if (now == ranAt[0] + 70) {
					int away = 0;
					for (int i = 0; i < 3; i++) if (cows.get(i).position().distanceTo(land) > d0[i] + 2.5) away++;
					check(h, away >= 2, "only " + away + " cows got away from where it landed");
					h.succeed();
				}
			});
		}
	}

	/** A redwood (two across) rips as a massive chunk: never thrown, dragged (slower walk), and a swing hits the zombie ahead. */
	@GameTest(maxTicks = 300)
	public void redwoodRipsMassiveDragsAndSwings(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), red = o.offset(-1, 0, -5);
		tree(level, red, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 16, 2);
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0);
		RippedTree[] big = {null};
		h.runAtTickTime(1, () -> {
			big[0] = TreeRip.rip(p, red.above(3));
			check(h, big[0] != null && big[0].massive(), "the redwood did not rip as a massive chunk");
			long roots = big[0].pieces().stream().filter(x -> x.kind() == RippedTree.ROOT).count();
			check(h, roots >= 12, "a redwood with only " + roots + " roots");
		});
		Mob[] z = {null};
		h.runAtTickTime(80, () -> {
			check(h, big[0].state() == RippedTree.DRAGGED, "not dragged: " + big[0].state());
			check(h, TreeRip.throwOne(p) == null, "a redwood was thrown");
			check(h, p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(TreeRip.DRAG_SLOW) != null, "dragging it does not slow him");
			z[0] = mob(level, EntityTypes.ZOMBIE, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() - 6.5), false);
		});
		h.runAtTickTime(84, () -> TreeRip.attack(p));
		h.runAtTickTime(130, () -> {
			check(h, z[0].isDeadOrDying() || z[0].getHealth() < z[0].getMaxHealth(), "the swing missed the zombie");
			TreeRip.use(p);
		});
		h.runAtTickTime(140, () -> {
			check(h, big[0].state() != RippedTree.DRAGGED, "use did not let it go");
			check(h, p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(TreeRip.DRAG_SLOW) == null, "still slowed after letting go");
			h.succeed();
		});
	}

	/** A blast through a trunk knocks the rest of the tree over. */
	@GameTest(maxTicks = 120)
	public void blastKnocksTreeOver(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), oak = o.offset(0, 0, -4);
		tree(level, oak, Blocks.OAK_LOG, Blocks.OAK_LEAVES, 8, 1);
		h.runAtTickTime(2, () -> level.explode(null, oak.getX() + 1.6, oak.getY() + 1.5, oak.getZ() + 0.5, 2.2f, Level.ExplosionInteraction.BLOCK));
		h.runAtTickTime(6, () -> {
			check(h, RipTuning.BLAST_FELLS.on(), "blasts are set not to fell");
			List<FallingTree> f = level.getEntitiesOfClass(FallingTree.class, new AABB(oak).inflate(16));
			check(h, !f.isEmpty(), "the blasted oak did not fall (trunk above: " + level.getBlockState(oak.above(4)) + ")");
			h.succeed();
		});
	}

	/** The aim zones: just off a trunk is the tree inside the grab and not outside it; a mob off the aim is in a wide zone only. */
	@GameTest(maxTicks = 400)
	public void aimZonesPickTreeOrMob(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = ground(h), birch = o.offset(-3, 0, -8);
		tree(level, birch, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 7, 1);
		ServerPlayer p = player(h, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0);
		// Look two blocks to the side of the trunk (at its height), past it.
		look(p, new Vec3(birch.getX() + 2.5, o.getY() + 1.62, birch.getZ() + 0.5));
		AimZones.Target wide = AimZones.treeInZone(p, level, 24, 3);
		AimZones.Target narrow = AimZones.treeInZone(p, level, 24, 1);
		check(h, wide != null && wide.off() > 0.5, "a 3-block grab missed the tree 2 off the crosshair: " + wide);
		check(h, narrow == null, "a 1-block grab still took a tree 2 off: " + narrow);
		Mob zombie = mob(level, EntityTypes.ZOMBIE, new Vec3(o.getX() + 0.5 + 2.2, o.getY(), o.getZ() - 17.5), false);
		// The far chunks take a while (more on a busy server) before their entities can be found: retried each tick until then.
		h.succeedWhen(() -> {
			check(h, findable(level, zombie), "the zombie's chunk is not ready yet");
			turn(p, 180, 3);
			check(h, AimZones.mobInZone(p, level, 48, 14) == zombie, "a 14° zone missed the zombie about 7° off: it took " + AimZones.mobInZone(p, level, 48, 14) + "; zombie at " + zombie.position() + " alive " + zombie.isAlive() + " eye " + p.getEyePosition() + " look " + p.getViewVector(1f) + " near " + level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(o).inflate(50)));
			check(h, AimZones.mobInZone(p, level, 48, 3) == null, "a 3° zone took the zombie about 7° off");
			AimZones.set(p, AimZones.Sizes.DEFAULT.withTreeGrab(3).withMobDeg(0));
			check(h, AimZones.resolve(p).kind() != AimZones.Kind.MOB, "the mob zone is off but a mob took the click");
			AimZones.set(p, AimZones.Sizes.DEFAULT);
		});
	}

	/** Players who are not the owner or an operator cannot change the tree numbers. */
	@GameTest(maxTicks = 20)
	public void numbersKeptFromOthers(GameTestHelper h) {
		ServerPlayer p = player(h, new Vec3(0, 200, 0), 0, 0);
		double was = RipTuning.SPEED.get();
		RipNet.edit(p, new RipNet.TuningEdit("{\"throw_speed\": 7.5}", false));
		check(h, RipTuning.SPEED.get() == was, "a player who is not an operator changed the throw speed");
		h.succeed();
	}
}
