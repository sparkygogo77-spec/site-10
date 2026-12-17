package com.sparky.lanternring.nest;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 🕷 SPIDERNEST: the shape of one Brood Queen's nest, the same every time from (origin, facing, seed, shaft height, jungle):
 * world generation draws it chunk by chunk from this, and {@code /lanternring nest build} draws it whole.
 *
 * <p>In the nest's own frame (u forward, y up, w to the side; the origin is the middle of the hall floor):
 * <ul>
 * <li>a shaft drops from the surface into a deep drift of web (the web breaks the fall);</li>
 * <li>a webbed tunnel winds from the shaft to the hall, with two alcoves where villagers hang cocooned;</li>
 * <li>the Queen's hall: a dome 27 across and 15 high, so she can climb to the roof and drop;</li>
 * <li>two egg chambers off the hall's sides, 48 blocks apart: too far for one player to burn both sacs in time.</li>
 * </ul>
 * Walls stay the rock that was there; only webs and silk (white wool) are added on them. No light: it is dark.
 */
public final class NestPlan {
	/** Hall: centre height and radii. */
	static final double HALL_Y = 5, HALL_R = 13.5, HALL_RY = 10.5;
	/** The egg chambers' middles (u, w), radius; the shaft's (u, w). */
	static final double CHAMBER_W = 24, CHAMBER_R = 6.2, SHAFT_U = -46, SHAFT_W = 5, SHAFT_R = 1.8;
	/** The winding tunnel, shaft to hall: points (u, w), radius. */
	static final double[][] TUNNEL = {{-46, 5}, {-40, 7}, {-33, 3}, {-26, -2}, {-19, 1}, {-12.5, 0}};
	static final double TUNNEL_R = 2.4, TUNNEL_MID = 1.7;
	/** Cocoon alcoves (u, w, radius) and the side tunnels to the chambers. */
	static final double[][] ALCOVES = {{-30, 5, 2.6}, {-22, -4.2, 2.6}, {-37, 1.6, 2.4}};
	/** Tunnel cells closer than this to the hall mouth are the "way back" the webs close. */
	static final double BACK = 9;

	public final BlockPos origin;
	public final int facing;
	public final long seed;
	public final int shaft;
	public final boolean jungle;

	public NestPlan(BlockPos origin, int facing, long seed, int shaft, boolean jungle) {
		this.origin = origin.immutable();
		this.facing = facing & 3;
		this.seed = seed;
		this.shaft = Math.max(4, shaft);
		this.jungle = jungle;
	}

	// ---------------------------------------------------------------- frames

	/** World x, z of a local (u, w). */
	public int wx(double u, double w) {
		return origin.getX() + (int) Math.floor(switch (facing) {
			case 1 -> -w;
			case 2 -> -u;
			case 3 -> w;
			default -> u;
		});
	}

	public int wz(double u, double w) {
		return origin.getZ() + (int) Math.floor(switch (facing) {
			case 1 -> u;
			case 2 -> -w;
			case 3 -> -u;
			default -> w;
		});
	}

	public BlockPos at(double u, double y, double w) {
		return new BlockPos(wx(u, w), origin.getY() + (int) Math.floor(y), wz(u, w));
	}

	/** Local u, w of a world x, z (cell centres). */
	double[] local(int x, int z) {
		double dx = x + 0.5 - origin.getX(), dz = z + 0.5 - origin.getZ();
		return switch (facing) {
			case 1 -> new double[] {dz, -dx};
			case 2 -> new double[] {-dx, -dz};
			case 3 -> new double[] {-dz, dx};
			default -> new double[] {dx, dz};
		};
	}

	public BoundingBox box() {
		int[] xs = {wx(-50, -32), wx(-50, 32), wx(16, -32), wx(16, 32)}, zs = {wz(-50, -32), wz(-50, 32), wz(16, -32), wz(16, 32)};
		int x0 = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])), x1 = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
		int z0 = Math.min(Math.min(zs[0], zs[1]), Math.min(zs[2], zs[3])), z1 = Math.max(Math.max(zs[0], zs[1]), Math.max(zs[2], zs[3]));
		return new BoundingBox(x0, origin.getY() - 2, z0, x1, origin.getY() + Math.max(18, shaft + 2), z1);
	}

	// ---------------------------------------------------------------- the hollow

	public static final int ROCK = 0, HALL = 1, CHAMBER = 2, TUNNEL_CELL = 3, ALCOVE = 4, SHAFT = 5;

	/** What part of the nest a cell (local u, height y over the floor, w) is in, or ROCK. */
	int part(double u, double y, double w) {
		if (y < 0) return ROCK;
		if (sq(u - SHAFT_U) + sq(w - SHAFT_W) <= SHAFT_R * SHAFT_R && y <= shaft) return SHAFT;
		if (sq((u) / HALL_R) + sq((y - HALL_Y + 4) / HALL_RY) + sq(w / HALL_R) <= 1 && y <= HALL_Y + 10) return HALL;
		for (int s = -1; s <= 1; s += 2) {
			if (sq(u / CHAMBER_R) + sq((y - 2.5) / (CHAMBER_R * 0.85)) + sq((w - s * CHAMBER_W) / CHAMBER_R) <= 1) return CHAMBER;
			// the side tunnels from the hall to each chamber
			if (segment(u, y, w, 0, s * 10, 0, s * (CHAMBER_W - 4), 2.1)) return TUNNEL_CELL;
		}
		for (double[] a : ALCOVES) if (sq(u - a[0]) + sq(y - 1.6) * 1.4 + sq(w - a[1]) <= a[2] * a[2]) return ALCOVE;
		for (int i = 0; i + 1 < TUNNEL.length; i++) {
			if (segment(u, y, w, TUNNEL[i][0], TUNNEL[i][1], TUNNEL[i + 1][0], TUNNEL[i + 1][1], TUNNEL_R)) return TUNNEL_CELL;
		}
		return ROCK;
	}

	private static boolean segment(double u, double y, double w, double u0, double w0, double u1, double w1, double r) {
		double du = u1 - u0, dw = w1 - w0, len = du * du + dw * dw;
		double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((u - u0) * du + (w - w0) * dw) / len));
		double pu = u0 + du * t, pw = w0 + dw * t;
		return sq(u - pu) + sq(y - TUNNEL_MID) + sq(w - pw) <= r * r;
	}

	private static double sq(double a) {
		return a * a;
	}

	public int part(int x, int y, int z) {
		double[] l = local(x, z);
		return part(l[0], y - origin.getY() + 0.5, l[1]);
	}

	public boolean hollow(int x, int y, int z) {
		return part(x, y, z) != ROCK;
	}

	/** A number 0..1 that is always the same for this nest and cell. */
	public double hash(int x, int y, int z, int salt) {
		long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L) ^ (salt * 0x27D4EB2F165667C5L);
		h ^= h >>> 31;
		h *= 0x7FB5D329728EA185L;
		h ^= h >>> 27;
		h *= 0x81DADEF4BC2DEC5BL;
		h ^= h >>> 33;
		return (h >>> 11) * 0x1.0p-53;
	}

	/**
	 * The block a hollow cell holds: air, or web where the cell touches a wall, roof or floor (thick in the tunnel and the
	 * chambers, thin in the middle of the hall where the fight is), or a deep drift of web at the shaft's foot.
	 */
	public BlockState hollowBlock(int x, int y, int z) {
		int p = part(x, y, z);
		double k = hash(x, y, z, 1);
		int floorY = y - origin.getY();
		if (p == SHAFT && floorY <= 3) return Blocks.COBWEB.defaultBlockState();   // the drift that breaks the fall
		if (p == SHAFT && floorY > shaft - 2) return Blocks.CAVE_AIR.defaultBlockState();
		int walls = 0;
		if (!hollow(x + 1, y, z)) walls++;
		if (!hollow(x - 1, y, z)) walls++;
		if (!hollow(x, y, z + 1)) walls++;
		if (!hollow(x, y, z - 1)) walls++;
		boolean roof = !hollow(x, y + 1, z), floor = !hollow(x, y - 1, z);
		double chance = switch (p) {
			case TUNNEL_CELL, ALCOVE -> 0.10 * walls + (roof ? 0.18 : 0) + (floor && walls > 0 ? 0.08 : 0);
			case CHAMBER -> 0.14 * walls + (roof ? 0.25 : 0) + (floor ? 0.06 : 0);
			case HALL -> (roof ? 0.12 : 0) + 0.06 * walls + (floor && walls > 0 ? 0.1 : 0);
			case SHAFT -> 0.07 * walls;
			default -> 0;
		};
		return k < chance ? Blocks.COBWEB.defaultBlockState() : Blocks.CAVE_AIR.defaultBlockState();
	}

	/** What a wall cell next to the hollow becomes: silk sheets (white wool) here and there, the rock elsewhere (null). */
	public BlockState wallBlock(int x, int y, int z) {
		double k = hash(x, y, z, 2);
		boolean touches = hollow(x + 1, y, z) || hollow(x - 1, y, z) || hollow(x, y + 1, z) || hollow(x, y - 1, z) || hollow(x, y, z + 1) || hollow(x, y, z - 1);
		if (!touches) return null;
		int near = Math.max(Math.max(part(x + 1, y, z), part(x - 1, y, z)), Math.max(Math.max(part(x, y + 1, z), part(x, y - 1, z)), Math.max(part(x, y, z + 1), part(x, y, z - 1))));
		double silk = near == CHAMBER ? 0.55 : near == ALCOVE ? 0.45 : near == HALL ? 0.22 : near == TUNNEL_CELL ? 0.18 : 0.08;
		if (k < silk) return Blocks.WOOL.white().defaultBlockState();
		if (k < silk + 0.05) return Blocks.BONE_BLOCK.defaultBlockState();
		if (jungle && k < silk + 0.2) return Blocks.MOSS_BLOCK.defaultBlockState();
		if (k < silk + 0.1) return Blocks.TUFF.defaultBlockState();
		return null;
	}

	/** Tunnel cells near the hall mouth: the way back the webs close once the fight begins. */
	public List<BlockPos> wayBack() {
		List<BlockPos> out = new ArrayList<>();
		double mu = TUNNEL[TUNNEL.length - 1][0], mw = TUNNEL[TUNNEL.length - 1][1];
		for (double u = mu - BACK; u <= mu + 1; u++) for (double w = -5; w <= 5; w++) for (int y = 0; y <= 4; y++) {
			if (part(u + 0.5, y + 0.5, w + 0.5) != TUNNEL_CELL) continue;
			if (sq(u - mu) + sq(w - mw) > BACK * BACK) continue;
			out.add(at(u, y, w));
		}
		// nearest the hall first: the web closes in from behind the players
		out.sort((a, b) -> Double.compare(dist2(a, mu, mw), dist2(b, mu, mw)));
		return out;
	}

	private double dist2(BlockPos p, double u, double w) {
		double[] l = local(p.getX(), p.getZ());
		return sq(l[0] - u) + sq(l[1] - w);
	}

	// ---------------------------------------------------------------- who lives here

	/** Where things are, in the world. */
	public BlockPos queenSpot() {
		return at(3, 0, 0);
	}

	public BlockPos hall() {
		return at(0, 0, 0);
	}

	/** Chamber s (0 or 1): its middle on the floor. */
	public BlockPos chamber(int s) {
		return at(0, 0, s == 0 ? -CHAMBER_W : CHAMBER_W);
	}

	/** Three sacs in each chamber, round its middle; chamber 0's then chamber 1's. */
	public List<BlockPos> sacs() {
		List<BlockPos> out = new ArrayList<>();
		for (int s = 0; s < 2; s++) {
			double w = s == 0 ? -CHAMBER_W : CHAMBER_W;
			out.add(at(0, 0, w));
			out.add(at(-3, 0, w + (s == 0 ? -2 : 2)));
			out.add(at(2.5, 0, w + (s == 0 ? -3 : 3)));
		}
		return out;
	}

	/** One cocoon in each alcove. */
	public List<BlockPos> cocoons() {
		List<BlockPos> out = new ArrayList<>();
		for (double[] a : ALCOVES) out.add(at(a[0], 0, a[1]));
		return out;
	}

	/** The foot of the shaft, where players land in the web. */
	public BlockPos shaftFoot() {
		return at(SHAFT_U, 0, SHAFT_W);
	}

	/** The middle of the hall's roof, above which nothing is hollow. */
	public int roofY(int x, int z) {
		int y = origin.getY() + 1;
		while (y < origin.getY() + 30 && hollow(x, y + 1, z)) y++;
		return y + 1;
	}

	/** Whether a world position is inside this nest's hollow (players in the nest feel its dread). */
	public boolean holds(double x, double y, double z) {
		return hollow((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
	}
}
