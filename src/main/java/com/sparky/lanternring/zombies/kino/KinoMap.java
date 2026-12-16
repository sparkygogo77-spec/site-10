package com.sparky.lanternring.zombies.kino;

import com.sparky.lanternring.zombies.Zombies;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** 🧟 KINO: puts {@link KinoPlan} into a world, a slice a tick, and the things that are drawn (box, guns, machines, frames). */
public final class KinoMap {
	/** Up by one whenever the plan changes: an older theatre is built again in the same place. */
	public static final int VERSION = 2;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;

	private final ServerLevel level;
	private final BlockPos o;
	private final ZmPlan p;
	/** On real ground: the plan's ground under its floor line, air over it (where the plan leaves the world alone). */
	private boolean ground;
	private int at;
	private boolean joined;

	private KinoMap(ServerLevel level, BlockPos origin, ZmPlan plan) {
		this.level = level;
		this.o = origin;
		this.p = plan;
	}

	/** The theatre's plan. */
	public static KinoPlan plan() {
		return (KinoPlan) ZmPlaces.plan("kino");
	}

	static AABB box(ZmPlan p, BlockPos o) {
		return new AABB(o.getX() + p.X0, o.getY() + p.Y0, o.getZ() + p.Z0, o.getX() + p.X1 + 1, o.getY() + p.Y1 + 1, o.getZ() + p.Z1 + 1);
	}

	/** Keeps every chunk the theatre stands in running (or lets them go), so a zombie at the far end moves too. */
	static void hold(ServerLevel level, ZmPlan p, BlockPos o, boolean on) {
		for (int x = (o.getX() + p.X0) >> 4; x <= (o.getX() + p.X1) >> 4; x++)
			for (int z = (o.getZ() + p.Z0) >> 4; z <= (o.getZ() + p.Z1) >> 4; z++) level.setChunkForced(x, z, on);
	}

	static void load(ServerLevel level, ZmPlan p, BlockPos o) {
		for (int x = (o.getX() + p.X0) >> 4; x <= (o.getX() + p.X1) >> 4; x++)
			for (int z = (o.getZ() + p.Z0) >> 4; z <= (o.getZ() + p.Z1) >> 4; z++) level.getChunk(x, z);
	}

	/** A place that stands on the ground where it is put: its ground filled in under the floor line, the air cleared above. */
	static KinoMap startOnGround(ServerLevel level, ZmPlan plan, BlockPos origin) {
		KinoMap m = start(level, plan, origin);
		m.ground = true;
		return m;
	}

	/** The block a place has at a spot when it stands on real ground (null: the world's own stays). */
	public static BlockState fill(ZmPlan p, int x, int y, int z) {
		BlockState s = p.at(x, y, z);
		if (s != null || !(p instanceof ZmBuilder b)) return s;
		if (x <= p.X0 || x >= p.X1 || z <= p.Z0 || z >= p.Z1) return null;
		return y < b.groundY ? ZmBuilder.b(b.ground) : Blocks.AIR.defaultBlockState();
	}

	/** What a place stands on, under its plan (null: nothing). */
	public static BlockState groundOf(ZmPlan p) {
		return p instanceof ZmBuilder b ? ZmBuilder.b(b.ground) : null;
	}

	static KinoMap start(ServerLevel level, ZmPlan plan, BlockPos origin) {
		hold(level, plan, origin, true);
		load(level, plan, origin);
		for (Entity e : level.getEntitiesOfClass(Entity.class, box(plan, origin), e -> e instanceof KinoProp || e instanceof Painting)) e.discard();
		return new KinoMap(level, origin, plan);
	}

	/** The whole theatre at once (tests). */
	public static void build(ServerLevel level, BlockPos origin) {
		build(level, plan(), origin);
	}

	/** A whole plan at once (tests). */
	public static void build(ServerLevel level, ZmPlan plan, BlockPos origin) {
		KinoMap m = start(level, plan, origin);
		while (!m.step(1 << 20)) {
			/* on to the next slice */
		}
	}

	/** Places the next {@code n} spots of the plan; true when it all stands. */
	boolean step(int n) {
		int w = p.X1 - p.X0 + 1, d = p.Z1 - p.Z0 + 1, all = w * d * (p.Y1 - p.Y0 + 1);
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		for (int k = 0; k < n && at < all; k++, at++) {
			int x = at % w + p.X0, z = at / w % d + p.Z0, y = at / (w * d) + p.Y0;
			BlockState s = ground ? fill(p, x, y, z) : p.at(x, y, z);
			if (s == null) continue;
			q.set(o.getX() + x, o.getY() + y, o.getZ() + z);
			BlockState was = level.getBlockState(q);
			if (!joined) {
				if (was != s) level.setBlock(q, s, FLAGS);
			} else if (joins(s)) {
				BlockState t = Block.updateFromNeighbourShapes(s, level, q);
				if (t != was && !t.isAir()) level.setBlock(q, t, FLAGS);
			}
		}
		if (at < all) return false;
		if (!joined) {
			// Once more over everything that joins its neighbours: fences, walls, bars, stair corners.
			joined = true;
			at = 0;
			return false;
		}
		props();
		KinoSite site = KinoSite.get(level, p);
		site.origin = o;
		site.version = p.version();
		site.setDirty();
		return true;
	}

	double share() {
		double all = (p.X1 - p.X0 + 1.0) * (p.Z1 - p.Z0 + 1) * (p.Y1 - p.Y0 + 1);
		return joined ? 0.6 + 0.4 * at / all : 0.6 * at / all;
	}

	private static boolean joins(BlockState s) {
		Block b = s.getBlock();
		return b instanceof FenceBlock || b instanceof WallBlock || b instanceof IronBarsBlock || b instanceof StairBlock;
	}

	/** The box, guns, machines and frames. */
	private void props() {
		for (KinoPlan.Spot s : p.spots) {
			int kind = switch (s.type()) {
				case "box" -> KinoProp.BOX;
				case "gun" -> KinoProp.GUN;
				case "perk" -> KinoProp.PERK;
				case "upgrade" -> KinoProp.UPGRADE;
				case "turret" -> KinoProp.TURRET;
				default -> -1;
			};
			if (kind < 0) continue;
			KinoProp e = Zombies.KINO_PROP.create(level, EntitySpawnReason.COMMAND);
			if (e == null) continue;
			e.set(kind, s.what(), s.id());
			if (kind == KinoProp.TURRET) e.turn(s.face().toYRot());
			if (kind == KinoProp.BOX && s.id().equals(p.showBox())) e.state(KinoProp.SHUT);
			BlockPos q = o.offset(s.at());
			double x = q.getX() + 0.5, y = q.getY(), z = q.getZ() + 0.5;
			if (kind == KinoProp.BOX) {
				Direction l = s.face().getCounterClockWise();
				x += l.getStepX() * 0.5;
				z += l.getStepZ() * 0.5;
			}
			e.snapTo(x, y, z, s.face().toYRot(), 0);
			level.addFreshEntity(e);
			if (kind == KinoProp.PERK || kind == KinoProp.UPGRADE) for (int h = 0; h < 2; h++) level.setBlock(q.above(h), Blocks.BARRIER.defaultBlockState(), FLAGS);
		}
		for (KinoPlan.Spot s : p.pictures) Painting.create(level, o.offset(s.at()), s.face()).ifPresent(level::addFreshEntity);
	}

	/** Every door shut, every window boarded, the curtain down, the lamps out: the theatre as a game begins. */
	static void reset(ServerLevel level, ZmPlan p, BlockPos o) {
		for (KinoPlan.Door d : p.doors) for (BlockPos c : d.cells()) put(level, o, p, c);
		for (KinoPlan.Window w : p.windows) put(level, o, p, w.at());
		for (BlockPos c : p.lamps) put(level, o, p, c);
		for (KinoPlan.Spot s : p.spots) {
			if (s.type().equals("power") || s.type().equals("trap") || s.type().equals("part") || s.type().equals("altar")) put(level, o, p, s.at());
			if (s.type().equals("box")) for (BlockPos c : KinoPlan.boxCells(s)) level.setBlock(o.offset(c), Blocks.AIR.defaultBlockState(), FLAGS);
		}
	}

	private static void put(ServerLevel level, BlockPos o, ZmPlan p, BlockPos c) {
		level.setBlock(o.offset(c), p.at(c.getX(), c.getY(), c.getZ()), FLAGS);
	}

	static List<KinoProp> propsAt(ServerLevel level, ZmPlan p, BlockPos o) {
		return new ArrayList<>(level.getEntitiesOfClass(KinoProp.class, box(p, o)));
	}
}
