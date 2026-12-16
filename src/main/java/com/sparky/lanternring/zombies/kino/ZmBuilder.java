package com.sparky.lanternring.zombies.kino;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🧟 ZOMBIEPOI: the words our places are drawn with. A place carves its rooms (each a zone with its own {@link Look}), then
 * {@link #shell()} gives every block touching a room and in none that room's floor, wall or ceiling; then it adds the windows,
 * doors, things to use and the dressing, and {@link #finish()} walls the window pockets, clears the floor in front of every
 * machine and box and spreads a low light. A place stands on its own ground: under its lowest floor it is filled with
 * {@link #ground}, and its open air is kept clear up to the top of its bounds when it grows in the world.
 */
public abstract class ZmBuilder extends ZmPlan {
	/** A room's look: floor, wall and ceiling blocks (picked by a steady hash), a band along the foot of the wall, open sky. */
	public record Look(String[] floor, String[] wall, String[] ceiling, String foot, boolean sky, int light) {
		public static Look of(String floor, String wall, String ceiling) {
			return new Look(floor.split(" "), wall.split(" "), ceiling.split(" "), null, false, 10);
		}

		public Look foot(String f) {
			return new Look(floor, wall, ceiling, f, sky, light);
		}

		public Look openSky() {
			return new Look(floor, wall, ceiling, foot, true, light);
		}

		public Look light(int l) {
			return new Look(floor, wall, ceiling, foot, sky, l);
		}
	}

	protected static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final Map<String, BlockState> STATES = new ConcurrentHashMap<>();

	protected final int W, H, D;
	protected final BlockState[] a;
	protected final byte[] room;
	private final List<String> zones = new ArrayList<>();
	private final List<Look> looks = new ArrayList<>();
	/** The ground a place stands on (filled under its lowest floors when it grows in the world). */
	public String ground = "stone";
	/** The floor line: on real ground, empty spots of the plan under it are ground, over it air. */
	public int groundY = 0;
	/** The rows each column's open air is cleared up to when the place grows in the world (from {@link #Y0}): its top by default. */
	public int clearTo;

	protected ZmBuilder(String id, int x0, int x1, int y0, int y1, int z0, int z1) {
		super(id, x0, x1, y0, y1, z0, z1);
		W = x1 - x0 + 1;
		H = y1 - y0 + 1;
		D = z1 - z0 + 1;
		a = new BlockState[W * H * D];
		room = new byte[W * H * D];
		zones.add("");
		looks.add(null);
		zone("out", Look.of("coarse_dirt rooted_dirt gravel mud", "cobbled_deepslate mossy_cobblestone deepslate_bricks deepslate_bricks", "deepslate_bricks"));
		clearTo = y1;
	}

	/* ---------------- zones ---------------- */

	/** A new zone with its look; earlier zones win where two meet in a wall. */
	protected final void zone(String name, Look look) {
		if (zones.size() >= 127) throw new IllegalStateException("too many zones");
		zones.add(name);
		looks.add(look);
	}

	private byte z(String name) {
		int k = zones.indexOf(name);
		if (k < 0) throw new IllegalArgumentException(id + ": no zone " + name);
		return (byte) k;
	}

	protected final int i(int x, int y, int z) {
		return ((y - Y0) * D + (z - Z0)) * W + (x - X0);
	}

	protected final boolean in(int x, int y, int z) {
		return x >= X0 && x <= X1 && y >= Y0 && y <= Y1 && z >= Z0 && z <= Z1;
	}

	@Override
	public BlockState at(int x, int y, int z) {
		return in(x, y, z) ? a[i(x, y, z)] : null;
	}

	@Override
	public String zoneAt(int x, int y, int z) {
		return in(x, y, z) ? zones.get(room[i(x, y, z)]) : "";
	}

	/** Is this spot in a room (or a pocket)? */
	protected final boolean inRoom(int x, int y, int z) {
		return in(x, y, z) && room[i(x, y, z)] != 0;
	}

	/** Air for a room, from corner to corner (inclusive). A spot already in another room keeps its zone. */
	protected final void carve(String zone, int x0, int x1, int y0, int y1, int z0, int z1) {
		byte r = z(zone), out = z("out");
		for (int y = Math.max(y0, Y0 + 1); y <= Math.min(y1, Y1 - 1); y++)
			for (int z = Math.max(z0, Z0 + 1); z <= Math.min(z1, Z1 - 1); z++)
				for (int x = Math.max(x0, X0 + 1); x <= Math.min(x1, X1 - 1); x++) {
					int k = i(x, y, z);
					if (room[k] == 0 || room[k] == out) room[k] = r;
					a[k] = AIR;
				}
	}

	/** Air for a round room (an upright cylinder). */
	protected final void carveRound(String zone, double cx, double cz, double r, int y0, int y1) {
		for (int z = (int) Math.floor(cz - r); z <= (int) Math.ceil(cz + r); z++)
			for (int x = (int) Math.floor(cx - r); x <= (int) Math.ceil(cx + r); x++)
				if ((x + 0.5 - cx) * (x + 0.5 - cx) + (z + 0.5 - cz) * (z + 0.5 - cz) <= r * r) carve(zone, x, x, y0, y1, z, z);
	}

	/** Turns air back to solid (it takes its neighbour's look in {@link #shell()}): pillars, ledges inside a room. */
	protected final void uncarve(int x0, int x1, int y0, int y1, int z0, int z1) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (in(x, y, z)) {
			room[i(x, y, z)] = 0;
			a[i(x, y, z)] = null;
		}
	}

	/** Walls, floors and ceilings: every block touching a room and in none takes that room's look. */
	protected final void shell() {
		for (int y = Y0 + 1; y < Y1; y++) for (int z = Z0 + 1; z < Z1; z++) for (int x = X0 + 1; x < X1; x++) {
			if (room[i(x, y, z)] != 0 || a[i(x, y, z)] != null) continue;
			int up = 0, dn = 0, side = 0;
			for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
				int r = room[i(x + dx, y + dy, z + dz)];
				if (r == 0) continue;
				if (dx == 0 && dz == 0) {
					if (dy > 0) up = r;
					else if (dy < 0) dn = r;
				} else if (side == 0 || r < side) side = r;
			}
			BlockState s = up != 0 ? floor(up, x, y, z) : dn != 0 ? ceiling(dn, x, y, z) : side != 0 ? wall(side, x, y, z) : null;
			if (s != null && s != AIR) a[i(x, y, z)] = s;
		}
	}

	/** A steady 0..1 from a spot, so the wear is the same every time it is built. */
	protected static double rnd(int x, int y, int z) {
		long h = x * 73428767L ^ y * 9122713L ^ z * 438289L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		return ((h ^ (h >>> 16)) & 0xffff) / 65536.0;
	}

	protected static BlockState pick(double r, String... names) {
		return b(names[Math.min(names.length - 1, (int) (r * names.length))]);
	}

	protected BlockState floor(int r, int x, int y, int z) {
		return pick(rnd(x, y, z), looks.get(r).floor());
	}

	protected BlockState wall(int r, int x, int y, int z) {
		Look l = looks.get(r);
		if (l.foot() != null && inRoom(x, y + 1, z) == false && !inRoom(x, y - 1, z) && floorBelow(r, x, y, z)) return b(l.foot());
		return pick(rnd(x, y, z), l.wall());
	}

	/** Is the floor of room {@code r} right under this wall block, one row down beside it? */
	private boolean floorBelow(int r, int x, int y, int z) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int nx = x + d.getStepX(), nz = z + d.getStepZ();
			if (in(nx, y, nz) && room[i(nx, y, nz)] == r && in(nx, y - 1, nz) && room[i(nx, y - 1, nz)] != r) return true;
		}
		return false;
	}

	protected BlockState ceiling(int r, int x, int y, int z) {
		Look l = looks.get(r);
		return l.sky() ? AIR : pick(rnd(x, y, z), l.ceiling());
	}

	/* ---------------- building words ---------------- */

	/** A block by its name and settings, as in a command: {@code dark_oak_stairs[facing=south]}. */
	public static BlockState b(String s) {
		BlockState got = STATES.get(s);
		if (got != null) return got;
		try {
			got = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, s, false).blockState();
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException("ZmBuilder: no block " + s, e);
		}
		STATES.put(s, got);
		return got;
	}

	protected final void put(int x, int y, int z, String s) {
		if (in(x, y, z)) a[i(x, y, z)] = b(s);
	}

	protected final void put(int x, int y, int z, BlockState s) {
		if (in(x, y, z)) a[i(x, y, z)] = s;
	}

	protected final void fill(int x0, int x1, int y0, int y1, int z0, int z1, String s) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, s);
	}

	/** Fills with a mix: one of {@code names} per block by the steady hash. */
	protected final void mix(int x0, int x1, int y0, int y1, int z0, int z1, String... names) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, pick(rnd(x * 5 + 3, y * 7, z * 3 + 1), names));
	}

	protected final boolean isAir(int x, int y, int z) {
		return in(x, y, z) && a[i(x, y, z)] == AIR;
	}

	protected final boolean solid(int x, int y, int z) {
		BlockState s = in(x, y, z) ? a[i(x, y, z)] : null;
		return s != null && s != AIR && s.isSolidRender();
	}

	/** A copper bulb that lights with the power. */
	protected final void bulb(int x, int y, int z) {
		put(x, y, z, "waxed_copper_bulb");
		lamps.add(new BlockPos(x, y, z));
	}

	/** Something hanging from a ceiling block at {@code top}: {@code n} chains, then {@code what}. */
	protected final void hang(int x, int top, int z, int n, String what) {
		for (int k = 1; k <= n; k++) put(x, top - k, z, "iron_chain");
		put(x, top - n - 1, z, what);
	}

	/** A bulb on a chain under the ceiling of the room at {@code x, y, z} (y: a floor-level spot in the room). */
	protected final void lamp(int x, int y, int z, int chain) {
		int top = y;
		while (in(x, top + 1, z) && isAir(x, top + 1, z)) top++;
		if (top - y < chain + 3) chain = Math.max(0, top - y - 3);
		for (int k = 0; k < chain; k++) put(x, top - k, z, "iron_chain");
		bulb(x, top - chain, z);
	}

	/** Bits on a floor: one in {@code odds} spots of a rectangle that are empty with something solid under them. */
	protected final void litter(int x0, int x1, int y, int z0, int z1, double odds, String... what) {
		for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
			double n = rnd(x * 3 + 1, y, z * 5 + 2);
			if (n < odds && isAir(x, y, z) && solid(x, y - 1, z)) a[i(x, y, z)] = pick(rnd(z, y + 7, x), what);
		}
	}

	/** A straight run of stairs from {@code (x, y, z)} going up {@code rise} blocks in direction {@code d}, {@code w} wide. */
	protected final void stairs(String zone, int x, int y, int z, Direction d, int rise, int w, String stair, String under) {
		Direction side = d.getClockWise();
		for (int s = 0; s < rise; s++) for (int k = 0; k < w; k++) {
			int px = x + d.getStepX() * s + side.getStepX() * k, pz = z + d.getStepZ() * s + side.getStepZ() * k, py = y + s;
			for (int h = 0; h <= 3; h++) carve(zone, px, px, py + h, py + h, pz, pz);
			put(px, py, pz, stair + "[facing=" + d.getSerializedName() + "]");
			for (int u = py - 1; u >= y - 1 && !solid(px, u, pz); u--) put(px, u, pz, under);
		}
	}

	/** A spiral of stairs round a post in a 5 by 5 well, up {@code rise} blocks (zone carved around it). */
	private static final int[][] CORNERS = {{2, -2}, {2, 2}, {-2, 2}, {-2, -2}};

	protected final void spiral(String zone, int cx, int y, int cz, int rise, String stair, String post) {
		int[][] ring = {{-1, -2, 0}, {0, -2, 0}, {1, -2, 0}, {2, -1, 1}, {2, 0, 1}, {2, 1, 1}, {1, 2, 2}, {0, 2, 2}, {-1, 2, 2}, {-2, 1, 3}, {-2, 0, 3}, {-2, -1, 3}};
		Direction[] faces = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};
		carve(zone, cx - 2, cx + 2, y, y + rise + 3, cz - 2, cz + 2);
		for (int h = y; h <= y + rise + 2; h++) put(cx, h, cz, post);
		for (int s = 0; s < rise; s++) {
			int[] c = ring[s % ring.length];
			int px = cx + c[0], pz = cz + c[1], py = y + s;
			put(px, py, pz, stair + "[facing=" + faces[c[2]].getSerializedName() + "]");
			// Each step stands on one block (the step before climbs against it); never more: the lap under it needs its air.
			if (s > 0 && isAir(px, py - 1, pz)) put(px, py - 1, pz, post);
			// Each turn has a landing in its corner, level with the last step's top, so the way up never cuts across a corner.
			if (s % 3 == 2) {
				int[] k = CORNERS[(s % 12) / 3];
				put(cx + k[0], py, cz + k[1], post);
			}
		}
	}

	/* ---------------- windows, doors, things to use ---------------- */

	/**
	 * A window in a wall at {@code x, y, z} (its lower block), opening {@code out}: two high, boards in it, and a dark pocket
	 * 4 deep and 3 wide outside where they rise. {@code zone} is the room behind it.
	 */
	protected final void window(String id, int x, int y, int z, Direction out, String zone) {
		int ox = out.getStepX(), oz = out.getStepZ();
		byte o = z("out");
		for (int d = 1; d <= 4; d++) for (int s = -1; s <= 1; s++) for (int h = 0; h <= 2; h++) {
			int px = x + ox * d + oz * s, pz = z + oz * d + ox * s;
			if (!in(px, y + h, pz)) continue;
			int k = i(px, y + h, pz);
			if (room[k] == 0) {
				room[k] = o;
				a[k] = AIR;
			}
		}
		room[i(x, y, z)] = room[i(x, y + 1, z)] = o;
		a[i(x, y + 1, z)] = AIR;
		put(x, y, z, "lanternring:zm_window[axis=" + (out.getAxis() == Direction.Axis.X ? "z" : "x") + "]");
		windows.add(new Window(id, new BlockPos(x, y, z), out, zone, new BlockPos(x + ox * 4, y, z + oz * 4)));
	}

	/** A spot zombies climb out of the ground (or drop from above when {@code drop}). */
	protected final void riser(int x, int y, int z, String zone, boolean drop) {
		risers.add(new Riser(new BlockPos(x, y, z), zone, drop));
	}

	/** A door you buy open: its blocks (made of {@code made}), its price and the two zones it joins. */
	protected final void door(String id, int cost, boolean power, String za, String zb, int x0, int x1, int y0, int y1, int z0, int z1, String... made) {
		List<BlockPos> cells = new ArrayList<>();
		byte r = z(za);
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
			if (!in(x, y, z)) continue;
			if (room[i(x, y, z)] == 0) room[i(x, y, z)] = r;
			a[i(x, y, z)] = pick(rnd(x * 7, y * 3, z * 5), made);
			cells.add(new BlockPos(x, y, z));
		}
		doors.add(new Door(id, cost, power, za, zb, cells, new BlockPos((x0 + x1) / 2, y0 + 1, (z0 + z1) / 2)));
	}

	protected static final String[] RUBBLE = {"spruce_planks", "barrel[facing=up]", "dark_oak_planks", "stripped_spruce_wood[axis=x]", "cobblestone", "barrel[facing=north]"};
	protected static final String[] STEEL = {"iron_block", "polished_deepslate", "iron_block", "chiseled_deepslate"};
	protected static final String[] GATE = {"iron_bars", "iron_bars", "dark_oak_planks"};

	/** Something to use. */
	protected final void spot(String id, String type, int x, int y, int z, Direction face, int cost, String what, String zone) {
		spots.add(new Spot(id, type, new BlockPos(x, y, z), face, cost, what, zone));
	}

	protected final void box(String id, int x, int y, int z, Direction face, String zone) {
		spot(id, "box", x, y, z, face, 950, "", zone);
	}

	/** A wall gun on the wall behind {@code x, y, z} (the spot in front of the wall, at chest height), facing into the room. */
	protected final void wallGun(String id, int x, int y, int z, Direction face, int cost, String gun, String zone) {
		spot(id, "gun", x, y, z, face, cost, gun, zone);
	}

	protected final void perk(String what, int x, int y, int z, Direction face, int cost, String zone) {
		spot("perk_" + what, "perk", x, y, z, face, cost, what, zone);
	}

	protected final void trap(String id, String kind, int cost, int x, int y, int z, Direction face, String zone, int x0, int x1, int y0, int y1, int z0, int z1) {
		traps.add(new Trap(id, kind, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)));
		spot("trap_" + id, "trap", x, y, z, face, cost, id, zone);
		put(x, y, z, "lever[face=wall,facing=" + face.getSerializedName() + "]");
	}

	/** A lift car at {@code x, y, z} (the call button; the car is the floor in front of it) that takes you to {@code to}. */
	protected final void lift(String id, String to, int x, int y, int z, Direction face, int cost, String zone) {
		spot(id, "lift", x, y, z, face, cost, to, zone);
		put(x, y + 1, z, "stone_button[face=wall,facing=" + face.getSerializedName() + "]");
		int fx = x + face.getStepX(), fz = z + face.getStepZ();
		Direction side = face.getClockWise();
		for (int s = -1; s <= 1; s++) for (int d = 0; d <= 2; d++) {
			int px = fx + side.getStepX() * s + face.getStepX() * d, pz = fz + side.getStepZ() * s + face.getStepZ() * d;
			if (solid(px, y - 1, pz) || isAir(px, y - 1, pz)) put(px, y - 1, pz, d == 2 ? "yellow_concrete" : "polished_deepslate");
		}
	}

	/* ---------------- the last pass ---------------- */

	/** Walls round the window pockets, clear floor at machines and boxes, a low light everywhere, a lamp at each window. */
	protected final void finish() {
		byte o = z("out");
		for (int y = Y0 + 1; y < Y1; y++) for (int z = Z0 + 1; z < Z1; z++) for (int x = X0 + 1; x < X1; x++) {
			int k = i(x, y, z);
			if (a[k] != null && room[k] == 0 && a[k] != AIR) continue;
			if (room[k] != 0) continue;
			boolean up = room[i(x, y + 1, z)] == o, near = up;
			for (int dy = -1; dy <= 1 && !near; dy++) for (int dz = -1; dz <= 1 && !near; dz++) for (int dx = -1; dx <= 1 && !near; dx++) near = room[i(x + dx, y + dy, z + dz)] == o;
			if (near && a[k] == null) a[k] = up ? floor(o, x, y, z) : wall(o, x, y, z);
		}
		for (Window w : windows) {
			BlockPos p = w.at().relative(w.out(), 2).above(2);
			if (isAir(p.getX(), p.getY(), p.getZ())) put(p.getX(), p.getY(), p.getZ(), "light[level=12]");
			// Nothing in the way where they climb in.
			for (int d = 1; d <= 2; d++) for (int s = -1; s <= 1; s++) for (int h = 0; h <= 1; h++) {
				BlockPos q = w.at().relative(w.out().getOpposite(), d).relative(w.out().getClockWise(), s).above(h);
				int qk = i(q.getX(), q.getY(), q.getZ());
				if (room[qk] != 0 && a[qk] != null && a[qk] != AIR && !a[qk].isSolidRender()) a[qk] = AIR;
			}
		}
		for (Spot s : spots) {
			if (!s.type().equals("box") && !s.type().equals("perk") && !s.type().equals("upgrade") && !s.type().equals("altar") && !s.type().equals("part")) continue;
			Direction left = s.face().getCounterClockWise();
			for (int w = 0; w <= (s.type().equals("box") ? 1 : 0); w++) for (int d = 0; d <= 1; d++) for (int h = 0; h <= 2; h++) {
				BlockPos p = s.at().relative(left, w).relative(s.face(), d).above(h);
				int k = i(p.getX(), p.getY(), p.getZ());
				if (room[k] != 0) a[k] = AIR;
			}
		}
		// Under every doorway a whole block of floor: a wall block or bars there is too tall to walk over.
		for (Door d : doors) {
			int low = Integer.MAX_VALUE;
			for (BlockPos p : d.cells()) low = Math.min(low, p.getY());
			byte r = z(d.a());
			for (BlockPos p : d.cells()) {
				if (p.getY() != low || !in(p.getX(), low - 1, p.getZ())) continue;
				int k = i(p.getX(), low - 1, p.getZ());
				if (room[k] != 0) continue;
				BlockState s = a[k];
				if (s == null || s == AIR || !s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) a[k] = floor(r, p.getX(), low - 1, p.getZ());
			}
		}
		dimLight();
	}

	/** Unseen light blocks at head height (and higher in tall rooms) every 5 blocks: dim before the power, never black. */
	private void dimLight() {
		for (int z = Z0 + 2; z < Z1 - 1; z++) for (int x = X0 + 2; x < X1 - 1; x++) {
			if (Math.floorMod(x, 5) != 0 || Math.floorMod(z, 5) != 0) continue;
			for (int y = Y0 + 2; y < Y1 - 10; y++) {
				int r = room[i(x, y, z)];
				if (r == 0 || zones.get(r).equals("out") || room[i(x, y - 1, z)] == r || !walks(zones.get(r))) continue;
				int lit = looks.get(r).light();
				for (int up : new int[] {3, 10}) if (room[i(x, y + up, z)] == r && a[i(x, y + up, z)] == AIR) put(x, y + up, z, "light[level=" + lit + "]");
			}
		}
	}
}
