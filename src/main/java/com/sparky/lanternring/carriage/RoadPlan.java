package com.sparky.lanternring.carriage;

import com.sparky.lanternring.city.CityBlocks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Finds a way wide and tall enough for a carriage: an A* over the ground, three blocks wide and four high, that
 * would rather stay on a road (paths, gravel, stone, planks) than cross grass, and never goes through water.
 */
public final class RoadPlan {
	private static final int MAX_NODES = 3200, HEADROOM = 4;
	/** Costs per block: on a road, off it, over crops, sand or leaves. */
	private static final float ROAD = 1f, GRASS = 2.4f, POOR = 5f;
	/** A column the wheels can't use. */
	private static final double NO = Double.NEGATIVE_INFINITY;

	private final Level level;
	private final Map<Long, Double> tops = new HashMap<>();

	private RoadPlan(Level level) {
		this.level = level;
	}

	private record Node(int x, int z, double y, float g, float f, Node from) {
	}

	/** The way from {@code start} towards {@code goal}: as near as it gets over the loaded ground, or empty if it can't leave. */
	public static List<Vec3> plan(Level level, Vec3 start, Vec3 goal) {
		return new RoadPlan(level).search(start, goal);
	}

	/** Whether this is a surface people built to travel on. */
	public static boolean isRoad(BlockState s) {
		return s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRAVEL) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.BRICKS)
				|| s.is(Blocks.PACKED_MUD) || s.is(Blocks.MUD_BRICKS) || s.is(BlockTags.STONE_BRICKS) || s.is(BlockTags.PLANKS)
				|| s.is(CityBlocks.SKYSTONE_BRICKS) || s.is(CityBlocks.SKYSTONE_TILES) || s.is(CityBlocks.HOPE_QUARTZ_BRICKS);
	}

	/** The height of the ground the wheels stand on at (x, z), a step up to three down from {@code near}; NaN if there's none. */
	public static double ground(Level level, double x, double z, double near) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int y = (int) Math.floor(near + 1.1); y >= Math.floor(near) - 3; y--) {
			p.set(bx, y, bz);
			VoxelShape shape = level.getBlockState(p).getCollisionShape(level, p);
			if (shape.isEmpty()) continue;
			double top = y + shape.max(Direction.Axis.Y);
			if (top <= near + 1.15) return top;
		}
		return Double.NaN;
	}

	private double top(int x, int z, double near) {
		long key = BlockPos.asLong(x, (int) Math.floor(near), z);
		Double known = tops.get(key);
		if (known != null) return known;
		double out = NO;
		if (level.hasChunk(x >> 4, z >> 4)) {
			double y = ground(level, x + 0.5, z + 0.5, near);
			if (!Double.isNaN(y) && open(x, y, z)) out = y;
		}
		tops.put(key, out);
		return out;
	}

	/** Four blocks of air over the ground here, and no water. */
	private boolean open(int x, double y, int z) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int foot = (int) Math.floor(y + 0.01);
		if (!level.getFluidState(p.set(x, (int) Math.ceil(y) - 1, z)).isEmpty()) return false;
		for (int up = 0; up < HEADROOM; up++) {
			BlockState s = level.getBlockState(p.set(x, foot + up, z));
			// The block it stands in, when that's a path or a slab.
			if (up == 0 && y > foot + 0.01) continue;
			if (!s.getFluidState().isEmpty() || !s.getCollisionShape(level, p).isEmpty()) return false;
		}
		return true;
	}

	/** The middle column's height if the three blocks round it are open and near level, else {@link #NO}. */
	private double stand(int x, int z, double near) {
		double mid = top(x, z, near);
		if (mid == NO || Math.abs(mid - near) > 1.1) return NO;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0) continue;
				double t = top(x + dx, z + dz, mid);
				if (t == NO || Math.abs(t - mid) > 1.1) return NO;
			}
		}
		return mid;
	}

	private float cost(int x, int z, double y) {
		BlockState s = level.getBlockState(BlockPos.containing(x + 0.5, y - 0.05, z + 0.5));
		if (isRoad(s)) return ROAD;
		return s.is(Blocks.FARMLAND) || s.is(BlockTags.SAND) || s.is(BlockTags.LEAVES) ? POOR : GRASS;
	}

	private List<Vec3> search(Vec3 start, Vec3 goal) {
		int gx = (int) Math.floor(goal.x), gz = (int) Math.floor(goal.z);
		int sx = (int) Math.floor(start.x), sz = (int) Math.floor(start.z);
		PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
		Map<Long, Float> best = new HashMap<>();
		Node first = new Node(sx, sz, start.y, 0, far(sx, sz, gx, gz), null);
		open.add(first);
		Node nearest = first;
		float nearestD = far(sx, sz, gx, gz);
		int looked = 0;
		while (!open.isEmpty() && looked++ < MAX_NODES) {
			Node n = open.poll();
			Float b = best.get(key(n.x, n.z));
			if (b != null && n.g > b) continue;
			float d = far(n.x, n.z, gx, gz);
			if (d < nearestD) {
				nearestD = d;
				nearest = n;
			}
			if (d < 1.5f) break;
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dz == 0) continue;
					int x = n.x + dx, z = n.z + dz;
					double y = stand(x, z, n.y);
					if (y == NO) continue;
					float g = n.g + (dx != 0 && dz != 0 ? 1.414f : 1f) * cost(x, z, y) + (float) Math.abs(y - n.y) * 1.5f + turn(n, dx, dz);
					long k = key(x, z);
					Float old = best.get(k);
					if (old != null && old <= g) continue;
					best.put(k, g);
					open.add(new Node(x, z, y, g, g + far(x, z, gx, gz), n));
				}
			}
		}
		ArrayDeque<Vec3> way = new ArrayDeque<>();
		for (Node n = nearest; n != null && n.from != null; n = n.from) way.addFirst(new Vec3(n.x + 0.5, n.y, n.z + 0.5));
		return new ArrayList<>(way);
	}

	/** Bends cost a little, so the carriage drives straight stretches and wide turns. */
	private static float turn(Node n, int dx, int dz) {
		if (n.from == null) return 0;
		int ox = n.x - n.from.x, oz = n.z - n.from.z;
		int dot = ox * dx + oz * dz;
		return ox == dx && oz == dz ? 0 : dot > 0 ? 0.35f : dot == 0 ? 2f : 6f;
	}

	private static float far(int x, int z, int gx, int gz) {
		return (float) Math.hypot(x - gx, z - gz);
	}

	private static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}
}
