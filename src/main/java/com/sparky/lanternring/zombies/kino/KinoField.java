package com.sparky.lanternring.zombies.kino;

import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 🧟 KINO: which way to the nearest player from everywhere in the theatre. The floor is read once from the real blocks (and
 * again when a door opens); then, twice a second, one sweep out from the players gives every spot its next step. So two dozen
 * zombies find their way through every open door, up and down the stairs and off the ledges for the price of one path.
 */
final class KinoField {
	private static final int W = KinoPlan.X1 - KinoPlan.X0 + 1, H = KinoPlan.Y1 - KinoPlan.Y0 + 1, D = KinoPlan.Z1 - KinoPlan.Z0 + 1, N = W * H * D;
	private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
	private static final int FAR = Integer.MAX_VALUE / 2, DROP = 8;

	private final ServerLevel level;
	private final BlockPos o;
	private final KinoPlan plan;
	/** Height of the floor in a cell a zombie can stand in (NaN where it cannot). */
	private final float[] floor = new float[N];
	/** Cells with nothing in them to bump into. */
	private final boolean[] empty = new boolean[N];
	private final int[] dist = new int[N], next = new int[N];
	int nodes;

	KinoField(ServerLevel level, BlockPos origin, KinoPlan plan) {
		this.level = level;
		this.o = origin;
		this.plan = plan;
		Arrays.fill(dist, FAR);
	}

	private static int i(int x, int y, int z) {
		return ((y - KinoPlan.Y0) * D + (z - KinoPlan.Z0)) * W + (x - KinoPlan.X0);
	}

	private static boolean in(int x, int y, int z) {
		return x > KinoPlan.X0 && x < KinoPlan.X1 && y > KinoPlan.Y0 && y < KinoPlan.Y1 - 2 && z > KinoPlan.Z0 && z < KinoPlan.Z1;
	}

	/** Reads the floor from the world's blocks. */
	void scan() {
		float[] top = new float[N];
		boolean[] stair = new boolean[N];
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int y = KinoPlan.Y0; y <= KinoPlan.Y1; y++) for (int z = KinoPlan.Z0; z <= KinoPlan.Z1; z++) for (int x = KinoPlan.X0; x <= KinoPlan.X1; x++) {
			int k = i(x, y, z);
			p.set(o.getX() + x, o.getY() + y, o.getZ() + z);
			BlockState s = level.getBlockState(p);
			if (s.isAir()) {
				top[k] = 0;
				empty[k] = true;
				continue;
			}
			VoxelShape c = s.getCollisionShape(level, p);
			top[k] = c.isEmpty() ? 0 : (float) c.max(net.minecraft.core.Direction.Axis.Y);
			empty[k] = top[k] <= 0.13f;
			stair[k] = s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM;
			if (com.sparky.lanternring.zombies.ZmWindowBlock.is(s)) {
				empty[k] = false;
				top[k] = 2;
			}
		}
		nodes = 0;
		for (int y = KinoPlan.Y0 + 1; y < KinoPlan.Y1 - 2; y++) for (int z = KinoPlan.Z0; z <= KinoPlan.Z1; z++) for (int x = KinoPlan.X0; x <= KinoPlan.X1; x++) {
			int k = i(x, y, z), below = i(x, y - 1, z);
			floor[k] = Float.NaN;
			String zone = plan.zoneAt(x, y, z);
			if (zone.isEmpty() || zone.equals("out") || zone.equals("side") || zone.equals("booth")) continue;
			float f;
			if (stair[k]) {
				// A step leads up to something: a chair made of a stair does not, and is walked round.
				var up = level.getBlockState(p.set(o.getX() + x, o.getY() + y, o.getZ() + z)).getValue(StairBlock.FACING);
				int bx = x + up.getStepX(), bz = z + up.getStepZ();
				if (bx < KinoPlan.X0 || bx > KinoPlan.X1 || bz < KinoPlan.Z0 || bz > KinoPlan.Z1) continue;
				int behind = i(bx, y, bz), over = i(bx, y + 1, bz);
				if (top[behind] < 0.9f || !stair[over] && top[over] > 0.6f) continue;
				f = 0.75f;
			}
			else if (top[k] <= 0.13f) {
				if (stair[below] || top[below] < 0.9f || top[below] > 1.01f) continue;
				f = top[k];
			} else if (top[k] <= 0.6f) f = top[k];
			else continue;
			if (!empty[i(x, y + 1, z)] || f > 0.2f && !empty[i(x, y + 2, z)]) continue;
			floor[k] = y + f;
			nodes++;
		}
	}

	/** The cell a body at {@code at} stands in, or -1: its own, or the first under it. */
	private int cell(Vec3 at) {
		int x = (int) Math.floor(at.x - o.getX()), z = (int) Math.floor(at.z - o.getZ());
		double h = at.y - o.getY();
		for (int y = (int) Math.floor(h + 0.3); y > h - DROP; y--) {
			if (!in(x, y, z)) return -1;
			int k = i(x, y, z);
			if (!Float.isNaN(floor[k]) && floor[k] <= h + 0.6) return k;
		}
		return -1;
	}

	/** A cell near {@code at} when its own is no floor (beside a wall, on a rail). */
	private int cellNear(Vec3 at) {
		int k = cell(at);
		for (int s = 0; k < 0 && s < STEPS.length; s++) k = cell(at.add(STEPS[s][0] * 0.7, 0, STEPS[s][1] * 0.7));
		return k;
	}

	/** Sweeps out from the goals: after this every floor cell knows its next step. */
	void flow(List<Vec3> goals) {
		Arrays.fill(dist, FAR);
		Arrays.fill(next, -1);
		LongHeapPriorityQueue q = new LongHeapPriorityQueue(4096);
		for (Vec3 g : goals) {
			int k = cellNear(g);
			if (k >= 0 && dist[k] > 0) {
				dist[k] = 0;
				next[k] = k;
				q.enqueue(k);
			}
		}
		while (!q.isEmpty()) {
			long e = q.dequeueLong();
			int a = (int) (e & 0xffffffffL), da = (int) (e >>> 32);
			if (da > dist[a]) continue;
			int ax = a % W + KinoPlan.X0, az = a / W % D + KinoPlan.Z0, ay = a / (W * D) + KinoPlan.Y0;
			float fa = floor[a];
			for (int s = 0; s < STEPS.length; s++) {
				int bx = ax + STEPS[s][0], bz = az + STEPS[s][1];
				if (!in(bx, ay, bz)) continue;
				boolean diag = s >= 4;
				// From b to a: up one block at most, or down a ledge whose air is clear.
				for (int by = ay - 1; by <= ay + DROP && in(bx, by, bz); by++) {
					if (by > ay && !empty[i(ax, by + 1, az)]) break;
					int b = i(bx, by, bz);
					float fb = floor[b];
					if (Float.isNaN(fb)) continue;
					float up = fa - fb;
					if (up > 1.05f) continue;
					if (up > 0.6f && !empty[i(bx, by + 2, bz)]) continue;
					if (diag && (Math.abs(up) > 0.6f || !flat(ax, ay, bz, fa) || !flat(bx, ay, az, fa))) continue;
					int cost = (diag ? 14 : 10) + (up > 0.6f ? 6 : up < -1.1f ? 8 : 0);
					int nd = da + cost;
					if (nd < dist[b]) {
						dist[b] = nd;
						next[b] = a;
						q.enqueue((long) nd << 32 | b);
					}
				}
			}
		}
	}

	/** A cell beside a diagonal step: floor at about the same height, so a corner is never cut through a wall. */
	private boolean flat(int x, int y, int z, float f) {
		for (int dy = 1; dy >= -1; dy--) {
			float g = floor[i(x, y + dy, z)];
			if (!Float.isNaN(g) && Math.abs(g - f) <= 0.6f) return true;
		}
		return false;
	}

	/** Blocks to walk from here to the nearest goal, or a huge number when there is no way. */
	double distance(Vec3 at) {
		int k = cellNear(at);
		return k < 0 || dist[k] >= FAR ? 1e9 : dist[k] / 10.0;
	}

	/** Where to head now from {@code at}: a few steps along the way, as far as the walk there is straight and clear. Null: no way. */
	Vec3 step(Vec3 at) {
		int k = cellNear(at);
		if (k < 0 || next[k] < 0) return null;
		int best = next[k];
		for (int s = 0, c = next[k]; s < 5 && next[c] >= 0 && next[c] != c; s++) {
			c = next[c];
			if (!clear(at, c, floor[k])) break;
			best = c;
		}
		return center(best);
	}

	private Vec3 center(int k) {
		return new Vec3(o.getX() + k % W + KinoPlan.X0 + 0.5, o.getY() + floor[k], o.getZ() + k / W % D + KinoPlan.Z0 + 0.5);
	}

	private boolean clear(Vec3 from, int to, float f) {
		Vec3 t = center(to), d = new Vec3(t.x - from.x, 0, t.z - from.z);
		double len = d.length();
		if (len < 0.1) return true;
		Vec3 u = d.scale(1 / len), side = new Vec3(-u.z * 0.34, 0, u.x * 0.34);
		float last = f;
		for (double s = 0.25; s <= len; s += 0.25) {
			Vec3 m = from.add(u.scale(s));
			float here = Float.NaN;
			for (int sgn = -1; sgn <= 1; sgn++) {
				Vec3 q = m.add(side.scale(sgn));
				int x = (int) Math.floor(q.x - o.getX()), z = (int) Math.floor(q.z - o.getZ());
				float g = Float.NaN;
				for (int y = (int) Math.floor(last + 1.1); y >= last - 1.6 && Float.isNaN(g); y--) if (in(x, y, z)) g = floor[i(x, y, z)];
				if (Float.isNaN(g) || Math.abs(g - last) > 0.6f) return false;
				if (sgn == 0) here = g;
			}
			last = here;
		}
		return true;
	}

	/** Is there floor here (tests)? */
	boolean standable(Vec3 at) {
		return cell(at) >= 0;
	}
}
