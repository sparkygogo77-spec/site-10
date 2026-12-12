package com.sparky.lanternring.zombies.kino;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🧟 KINO: the theatre map (J, 12 Dec: "a kino der toten 1 to 1 recreation as big as you can make it before we start making
 * stuff up about the map"). True size: one block is one metre (39.37 of the old map's units). Every room, door, window, box
 * spot, wall gun and machine is placed from the overhead plan (6.4 of its pixels a block) and checked against the coordinates
 * in the map's script; the three floor levels come from those too: the lobby, lower hall and alley at 0, the balcony, upper
 * hall and back room 5 up, the foyer, dressing room and stage 2 down, the pit 3 down. Layout only: the look, the names and
 * every texture are ours, and the banners are plain red.
 *
 * <p>x is east, z is south (the stage is north, -z), y 0 is the lobby floor; 0, 0, 0 is the linking pad in the lobby.
 * The plan is pure data: {@link KinoMap} puts it in a world.
 */
public final class KinoPlan {
	public static final int X0 = -52, X1 = 54, Y0 = -18, Y1 = 22, Z0 = -88, Z1 = 18;
	private static final int W = X1 - X0 + 1, H = Y1 - Y0 + 1, D = Z1 - Z0 + 1;

	/** A window zombies come in by: the block, the way out, the zone behind it and where they rise outside. */
	public record Window(String id, BlockPos at, Direction out, String zone, BlockPos spawn) {
	}

	/** A spot zombies come out of the floor or drop from a roof, with no window. */
	public record Riser(BlockPos at, String zone, boolean drop) {
	}

	/** A door: its blocks, its price (0 and {@code power}: the switch opens it) and the two zones it joins. */
	public record Door(String id, int cost, boolean power, String a, String b, List<BlockPos> cells, BlockPos mid) {
	}

	/** Something to use: a box spot, a wall gun, a machine, the switch, a trap switch, a turret, a pad. */
	public record Spot(String id, String type, BlockPos at, Direction face, int cost, String what, String zone) {
	}

	/** A trap's killing ground. */
	public record Trap(String id, String kind, BlockPos from, BlockPos to) {
	}

	public final List<Window> windows = new ArrayList<>();
	public final List<Riser> risers = new ArrayList<>();
	public final List<Door> doors = new ArrayList<>();
	public final List<Spot> spots = new ArrayList<>();
	public final List<Trap> traps = new ArrayList<>();
	/** Lamps that light when the power comes on (copper bulbs). */
	public final List<BlockPos> lamps = new ArrayList<>();
	/** The stage curtain, row by row from the bottom: it goes up with the power. */
	public final List<BlockPos> curtain = new ArrayList<>();
	/** Framed pictures: where and which way they face. */
	public final List<Spot> pictures = new ArrayList<>();

	private final BlockState[] a = new BlockState[W * H * D];
	private final byte[] room = new byte[W * H * D];

	/* ---------------- rooms ---------------- */

	private enum R {
		NONE, LOBBY, LOWER, ALLEY, BACK, UPPER, FOYER, DRESSING, STAGE, THEATER, BOOTH, SIDE, OUT;

		String zone() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private static final R[] RS = R.values();

	public KinoPlan() {
		carveRooms();
		shell();
		lobby();
		lower();
		alley();
		back();
		upper();
		foyer();
		dressing();
		theater();
		stage();
		booth();
		sideRooms();
		openings();
		doorsAndSpots();
		dimLight();
	}

	/**
	 * A low even light through every room (unseen light blocks at head height, a second row up high in the tall halls): dim
	 * before the power, so the lamps still change it, but a player always sees the floor and what walks on it.
	 */
	private void dimLight() {
		for (int z = Z0 + 2; z < Z1 - 1; z++) for (int x = X0 + 2; x < X1 - 1; x++) {
			if (Math.floorMod(x, 5) != 0 || Math.floorMod(z, 5) != 0) continue;
			for (int y = Y0 + 2; y < Y1 - 10; y++) {
				R r = RS[room[i(x, y, z)]];
				if (r == R.NONE || r == R.OUT || r == R.SIDE || RS[room[i(x, y - 1, z)]] == r) continue;
				int lit = switch (r) {
					case ALLEY -> 7;
					case FOYER, THEATER, STAGE -> 11;
					default -> 10;
				};
				for (int up : new int[] {3, 10}) if (RS[room[i(x, y + up, z)]] == r && a[i(x, y + up, z)] == AIR) put(x, y + up, z, "light[level=" + lit + "]");
			}
		}
	}

	private static int i(int x, int y, int z) {
		return ((y - Y0) * D + (z - Z0)) * W + (x - X0);
	}

	private static boolean in(int x, int y, int z) {
		return x >= X0 && x <= X1 && y >= Y0 && y <= Y1 && z >= Z0 && z <= Z1;
	}

	/** The block at a spot of the plan, or null where the plan leaves the world alone. */
	public BlockState at(int x, int y, int z) {
		return in(x, y, z) ? a[i(x, y, z)] : null;
	}

	/** The zone a spot is in ("" outside every room). */
	public String zoneAt(int x, int y, int z) {
		return in(x, y, z) && room[i(x, y, z)] != 0 ? RS[room[i(x, y, z)]].zone() : "";
	}

	private void carve(R r, int x0, int x1, int y0, int y1, int z0, int z1) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
			int k = i(x, y, z);
			if (room[k] == 0 || RS[room[k]] == R.OUT) room[k] = (byte) r.ordinal();
			a[k] = AIR;
		}
	}

	private void carveRooms() {
		// Lobby: the hall, the balcony over its north end, the alcove on the east side.
		carve(R.LOBBY, -10, 10, 0, 12, -8, 9);
		carve(R.LOBBY, -14, 14, 0, 3, -17, -9);
		carve(R.LOBBY, -14, 14, 5, 12, -17, -9);
		carve(R.LOBBY, 11, 14, 0, 3, -2, 6);
		// Lower hall: its north-east corner is cut off.
		carve(R.LOWER, -35, -21, 0, 5, -22, -6);
		for (int x = -20; x <= -16; x++) carve(R.LOWER, x, x, 0, 3, -22 + (x + 21), -6);
		// Alley: under the open sky; the stairs up at its north end, the fenced corner beside them.
		carve(R.ALLEY, -46, -31, 0, 10, -44, -24);
		carve(R.ALLEY, -46, -37, 0, 10, -23, -16);
		carve(R.ALLEY, -44, -35, 0, 10, -51, -45);
		carve(R.ALLEY, -39, -35, 0, 10, -52, -52);
		carve(R.ALLEY, -44, -41, 0, 3, -56, -52);
		// Back room, over the alley's end, and the slanting stairwell down to the stage.
		carve(R.BACK, -44, -29, 5, 9, -72, -63);
		carve(R.BACK, -44, -34, 5, 9, -62, -53);
		carve(R.BACK, -33, -29, 5, 8, -61, -57);
		for (int s = 0; s < 7; s++) carve(R.BACK, -28 + s, -28 + s, 4 - s, 9 - s, -71 + s, -68 + s);
		carve(R.BACK, -21, -21, -2, 2, -65, -62);
		// Upper hall: the corridor, its lit side room, the nook, the portrait room.
		carve(R.UPPER, 16, 27, 5, 9, -16, -11);
		carve(R.UPPER, 16, 25, 5, 9, -10, -3);
		carve(R.UPPER, 16, 22, 5, 8, -19, -17);
		carve(R.UPPER, 28, 28, 5, 7, -15, -12);
		carve(R.UPPER, 29, 44, 5, 10, -22, -7);
		// Foyer: the passage, the round hall two storeys tall, the west annex.
		carve(R.FOYER, 36, 42, 5, 8, -29, -24);
		for (int z = -50; z <= -30; z++) for (int x = 26; x <= 47; x++) if (inFoyerRound(x, z)) carve(R.FOYER, x, x, -2, 10, z, z);
		carve(R.FOYER, 20, 25, -2, 3, -42, -31);
		// Dressing room: the trapped corridor and the room behind it.
		carve(R.DRESSING, 20, 38, -2, 2, -71, -65);
		carve(R.DRESSING, 20, 38, -2, 2, -63, -52);
		carve(R.DRESSING, 35, 37, -2, 0, -64, -64);
		// Theatre: the low entry under the projection room, the hall; the stage is one step over the pit.
		carve(R.THEATER, -6, 6, -1, 3, -33, -19);
		carve(R.THEATER, -19, 19, -3, 15, -54, -34);
		carve(R.STAGE, -19, 18, -2, 15, -80, -55);
		carve(R.BOOTH, -6, 6, 5, 9, -32, -19);
		// The rooms the teleporter passes through, on their own under the lobby.
		for (int k = 0; k < 4; k++) carve(R.SIDE, -18 + k * 10, -11 + k * 10, -16, -12, -8, 0);
	}

	/** The foyer's outline: 22 by 21 with its two north corners rounded off. */
	private static boolean inFoyerRound(int x, int z) {
		double r = 7.5;
		if (z >= -50 + r) return true;
		double cx = x < 36.5 ? Math.max(0, 26 + r - x - 0.5) : Math.max(0, x + 0.5 - (48 - r)), cz = -50 + r - z - 0.5;
		return cx * cx + cz * cz <= r * r;
	}

	/** Half a step down every few rows: the theatre floor in half blocks, from the lobby doors to the pit. */
	static int slope2(int z) {
		return z >= -22 ? 0 : z >= -27 ? -1 : z >= -33 ? -2 : z >= -38 ? -3 : z >= -43 ? -4 : z >= -48 ? -5 : -6;
	}

	/** Walls, floors and ceilings: every block touching a room and in none takes that room's look. */
	private void shell() {
		for (int y = Y0 + 1; y < Y1; y++) for (int z = Z0 + 1; z < Z1; z++) for (int x = X0 + 1; x < X1; x++) {
			if (room[i(x, y, z)] != 0) continue;
			R up = R.NONE, dn = R.NONE, side = R.NONE;
			for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
				R r = RS[room[i(x + dx, y + dy, z + dz)]];
				if (r == R.NONE) continue;
				if (dx == 0 && dz == 0) {
					if (dy > 0) up = r;
					else dn = r;
				} else if (side == R.NONE || r.ordinal() < side.ordinal()) side = r;
			}
			BlockState s = up != R.NONE && up != R.OUT ? floor(up, x, y, z) : dn != R.NONE && dn != R.OUT ? ceiling(dn, x, y, z)
					: side != R.NONE && side != R.OUT ? wall(side, x, y, z) : up != R.NONE ? floor(up, x, y, z) : dn != R.NONE ? ceiling(dn, x, y, z)
					: side != R.NONE ? wall(side, x, y, z) : null;
			if (s != null && s != AIR) a[i(x, y, z)] = s;
		}
	}

	/** A steady 0..1 from a spot, so the wear is the same every time it is built. */
	static double rnd(int x, int y, int z) {
		long h = x * 73428767L ^ y * 9122713L ^ z * 438289L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		return ((h ^ (h >>> 16)) & 0xffff) / 65536.0;
	}

	private static BlockState pick(double r, String... names) {
		return b(names[Math.min(names.length - 1, (int) (r * names.length))]);
	}

	private BlockState floor(R r, int x, int y, int z) {
		double n = rnd(x, y, z);
		return switch (r) {
			case LOBBY -> y == 4 ? (n < 0.12 ? b("spruce_planks") : b("dark_oak_planks"))
					: n < 0.06 ? b("cracked_deepslate_tiles") : (Math.floorMod(x, 4) < 2) == (Math.floorMod(z, 4) < 2) ? b("polished_andesite") : b("deepslate_tiles");
			case LOWER -> n < 0.16 ? b("coarse_dirt") : n < 0.3 ? b("gravel") : n < 0.55 ? b("cracked_stone_bricks") : b("stone_bricks");
			case ALLEY -> n < 0.1 ? b("mud") : n < 0.24 ? b("gravel") : n < 0.4 ? b("mossy_cobblestone") : b("cobblestone");
			case BACK -> n < 0.2 ? b("dark_oak_planks") : n < 0.3 ? b("stripped_spruce_wood") : b("spruce_planks");
			case UPPER -> x >= 29 && x >= 33 && x <= 40 && z >= -18 && z <= -11 ? b("red_wool") : n < 0.15 ? b("spruce_planks") : b("dark_oak_planks");
			case FOYER -> y > 0 ? b("dark_oak_planks") : (Math.floorMod(x + z, 2) == 0) ? (n < 0.08 ? b("cobbled_deepslate") : b("polished_blackstone")) : (n < 0.1 ? b("diorite") : b("polished_diorite"));
			case DRESSING -> n < 0.1 ? b("coarse_dirt") : n < 0.4 ? b("stripped_oak_wood[axis=z]") : b("oak_planks");
			case STAGE -> n < 0.07 ? b("stripped_dark_oak_wood[axis=x]") : n < 0.3 ? b("stripped_spruce_wood[axis=x]") : b("spruce_planks");
			case THEATER -> Math.abs(x) <= 3 && z > -50 ? b("red_wool") : n < 0.12 ? b("cracked_deepslate_tiles") : b("deepslate_tiles");
			case BOOTH -> b("polished_deepslate");
			case SIDE -> x < -10 ? b("polished_andesite") : x < 0 ? b("white_concrete") : b("oak_planks");
			case OUT -> n < 0.4 ? b("coarse_dirt") : n < 0.6 ? b("rooted_dirt") : n < 0.75 ? b("gravel") : b("mud");
			default -> AIR;
		};
	}

	private BlockState ceiling(R r, int x, int y, int z) {
		double n = rnd(x, y, z);
		return switch (r) {
			case LOBBY -> y < 6 ? b("dark_oak_planks") : Math.floorMod(x, 5) == 0 || Math.floorMod(z, 5) == 0 ? b("dark_oak_wood") : b("brown_terracotta");
			case LOWER -> n < 0.2 ? b("cracked_deepslate_bricks") : b("deepslate_bricks");
			case ALLEY -> y < 6 ? b("dark_oak_planks") : AIR;
			case BACK -> Math.floorMod(z, 4) == 0 ? b("dark_oak_wood[axis=x]") : b("spruce_planks");
			case UPPER -> Math.floorMod(x, 5) == 0 ? b("dark_oak_wood[axis=z]") : b("brown_terracotta");
			case FOYER -> y < 5 ? b("dark_oak_planks") : Math.hypot(x - 36.5, z + 40) < 5 ? b("gilded_blackstone") : b("smooth_sandstone");
			case DRESSING -> n < 0.25 ? b("spruce_planks") : b("oak_planks");
			case THEATER -> y < 6 ? b("dark_oak_planks") : Math.floorMod(z, 6) == 0 ? b("dark_oak_wood[axis=x]") : b("deepslate_tiles");
			case STAGE -> b("deepslate_bricks");
			case BOOTH -> b("deepslate_tiles");
			case SIDE -> b("smooth_stone");
			case OUT -> b("deepslate_bricks");
			default -> AIR;
		};
	}

	private BlockState wall(R r, int x, int y, int z) {
		double n = rnd(x, y, z);
		return switch (r) {
			case LOBBY -> {
				int h = y >= 5 ? y - 5 : y;
				yield y == 4 || y == 12 ? b("gilded_blackstone") : h < 1 ? b("dark_oak_planks") : h == 1 ? b("stripped_dark_oak_wood") : n < 0.1 ? b("packed_mud") : b("mud_bricks");
			}
			case LOWER -> n < 0.16 ? b("cracked_stone_bricks") : n < 0.26 ? b("mossy_stone_bricks") : n < 0.36 ? b("tuff_bricks") : y < 1 ? b("deepslate_bricks") : b("stone_bricks");
			case ALLEY -> y == 0 ? b("stone_bricks") : y == 9 ? b("stone_brick_slab[type=double]") : y > 9 && n < 0.5 ? AIR : n < 0.1 ? b("granite") : n < 0.18 ? b("cracked_stone_bricks") : b("bricks");
			case BACK -> y == 5 ? b("dark_oak_planks") : n < 0.18 ? b("stripped_spruce_wood") : n < 0.3 ? b("packed_mud") : b("spruce_planks");
			case UPPER -> y == 5 ? b("dark_oak_planks") : y == 6 ? b("stripped_dark_oak_wood") : n < 0.12 ? b("terracotta") : b("red_terracotta");
			case FOYER -> {
				int h = y + 2;
				yield h == 0 ? b("polished_blackstone_bricks") : h == 6 || h == 12 ? b("gilded_blackstone") : h == 5 ? b("chiseled_sandstone") : Math.floorMod(x - z, 6) == 0 ? b("quartz_pillar") : n < 0.12 ? b("sandstone") : b("smooth_sandstone");
			}
			case DRESSING -> y == -2 ? b("oak_planks") : n < 0.1 ? b("packed_mud") : Math.floorMod(x + z, 3) == 0 ? b("light_gray_terracotta") : b("pink_terracotta");
			case STAGE -> n < 0.14 ? b("cracked_deepslate_bricks") : y < 0 ? b("dark_oak_planks") : b("deepslate_bricks");
			case THEATER -> {
				boolean post = Math.abs(x) >= 19 && Math.floorMod(z, 6) == 0 || Math.abs(x) < 19 && Math.floorMod(x, 6) == 0;
				yield y >= 14 ? b("gilded_blackstone") : post ? b("dark_oak_wood") : y == 4 || y == 9 ? b("stripped_dark_oak_wood") : n < 0.1 ? b("terracotta") : b("red_terracotta");
			}
			case BOOTH -> b("polished_deepslate");
			case SIDE -> x < -10 ? b("light_gray_concrete") : x < 0 ? b("white_terracotta") : x < 10 ? (Math.floorMod(x + z, 2) == 0 ? b("light_blue_terracotta") : b("white_wool")) : b("deepslate_tiles");
			case OUT -> n < 0.3 ? b("cobbled_deepslate") : n < 0.4 ? b("mossy_cobblestone") : b("deepslate_bricks");
			default -> AIR;
		};
	}

	/* ---------------- building words ---------------- */

	private static final Map<String, BlockState> STATES = new HashMap<>();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	/** A block by its name and settings, as in a command: {@code dark_oak_stairs[facing=south]}. */
	static BlockState b(String s) {
		return STATES.computeIfAbsent(s, k -> {
			try {
				return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, k, false).blockState();
			} catch (CommandSyntaxException e) {
				throw new IllegalStateException("Kino: no block " + k, e);
			}
		});
	}

	private void put(int x, int y, int z, String s) {
		if (in(x, y, z)) a[i(x, y, z)] = b(s);
	}

	private void fill(int x0, int x1, int y0, int y1, int z0, int z1, String s) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, s);
	}

	/** A copper bulb that lights with the power. */
	private void bulb(int x, int y, int z) {
		put(x, y, z, "waxed_copper_bulb");
		lamps.add(new BlockPos(x, y, z));
	}

	/** Something hanging from a ceiling block at {@code top}: {@code n} chains, then {@code what}. */
	private void hang(int x, int top, int z, int n, String what) {
		for (int k = 1; k <= n; k++) put(x, top - k, z, "iron_chain");
		put(x, top - n - 1, z, what);
	}

	/** Bits of rubble on a floor: one in {@code odds} spots of a rectangle that are empty with something under them. */
	private void litter(int x0, int x1, int y, int z0, int z1, double odds, String... what) {
		for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
			double n = rnd(x * 3 + 1, y, z * 5 + 2);
			if (n < odds && a[i(x, y, z)] == AIR && a[i(x, y - 1, z)] != null && a[i(x, y - 1, z)].isSolidRender()) a[i(x, y, z)] = pick(rnd(z, y + 7, x), what);
		}
	}

	/** A pair of red drapes with a gold tie each side of a spot on a wall. */
	private void banner(int x, int y, int z, Direction face) {
		put(x, y, z, "red_wall_banner[facing=" + face.getSerializedName() + "]");
	}

	private static final String[] RUBBLE = {"stone_button[face=floor]", "cobblestone_slab", "stone_button[face=floor,facing=east]", "gray_carpet", "dead_bush", "light_gray_carpet", "brown_carpet", "polished_blackstone_button[face=floor]"};

	/* ---------------- each room ---------------- */

	private void lobby() {
		// The two staircases: ten half steps up each side wall to the balcony, a banister on the open side.
		for (int s = 0; s < 10; s++) {
			int z = 1 - s, full = (s + 1) / 2;
			for (int side = -1; side <= 1; side += 2) for (int k = 8; k <= 10; k++) {
				int x = side * k;
				for (int y = 0; y < full; y++) put(x, y, z, "dark_oak_planks");
				if (s % 2 == 0) put(x, full, z, "dark_oak_slab");
				else put(x, full - 1, z, k == 9 ? "red_wool" : "dark_oak_planks");
				if (s % 2 == 0 && k == 9) put(x, full, z, "dark_oak_slab");
			}
			for (int side = -1; side <= 1; side += 2) {
				int x = side * 7;
				for (int y = 0; y < full; y++) put(x, y, z, "stripped_dark_oak_wood[axis=y]");
				put(x, full, z, "dark_oak_planks");
				put(x, full + 1, z, "dark_oak_fence");
				if (s % 3 == 0) put(x, full + 2, z, "lantern");
			}
		}
		put(-7, 0, 2, "polished_blackstone");
		put(7, 0, 2, "polished_blackstone");
		put(-7, 1, 2, "polished_blackstone_wall");
		put(7, 1, 2, "polished_blackstone_wall");
		put(-7, 2, 2, "lantern");
		put(7, 2, 2, "lantern");
		// The balcony: its rail between the stairs, columns under its edge, gold under the lip.
		for (int x = -7; x <= 7; x++) {
			put(x, 5, -9, Math.abs(x) % 7 == 0 ? "dark_oak_planks" : "dark_oak_fence");
			put(x, 4, -8, "dark_oak_slab[type=top]");
		}
		for (int x : new int[] {-11, 11}) fill(x, x, 5, 5, -9, -9, "dark_oak_fence");
		for (int x : new int[] {-12, -13, -14, 12, 13, 14}) fill(x, x, 5, 12, -9, -9, "mud_bricks");
		for (int x : new int[] {-6, 6}) {
			fill(x, x, 0, 3, -9, -9, "quartz_pillar");
			put(x, 0, -9, "polished_blackstone_bricks");
			put(x, 3, -9, "chiseled_quartz_block");
		}
		for (int x : new int[] {-10, 10}) fill(x, x, 6, 11, -9, -9, "quartz_pillar");
		// Red runner from the pad to the theatre doors.
		for (int z = -17; z <= -3; z++) for (int x = -1; x <= 1; x++) put(x, 0, z, "red_carpet");
		for (int x = -13; x <= 13; x++) if (Math.abs(x) < 8 || Math.abs(x) > 10) put(x, 5, -14, "red_carpet");
		// The chandelier over the pad.
		hang(0, 13, 1, 2, "gold_block");
		for (int d = 1; d <= 3; d++) for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) put(o[0] * d, 10, 1 + o[1] * d, "oak_fence");
		for (int[] o : new int[][] {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {2, 2}, {-2, 2}, {2, -2}, {-2, -2}}) put(o[0], 9, 1 + o[1], "lantern[hanging=true]");
		for (int[] o : new int[][] {{2, 2}, {-2, 2}, {2, -2}, {-2, -2}}) put(o[0], 10, 1 + o[1], "oak_fence");
		for (int[] o : new int[][] {{2, 1}, {-2, 1}, {2, -1}, {-2, -1}, {1, 2}, {-1, 2}, {1, -2}, {-1, -2}}) put(o[0], 10, 1 + o[1], "gold_block");
		// The linking pad in the middle of the floor.
		for (int z = -2; z <= 2; z++) for (int x = -2; x <= 2; x++) if (Math.abs(x) + Math.abs(z) < 4)
			put(x, -1, z, Math.abs(x) + Math.abs(z) == 3 || Math.abs(x) == 2 || Math.abs(z) == 2 ? "waxed_cut_copper" : "waxed_chiseled_copper");
		put(0, -1, 0, "sea_lantern");
		for (int[] o : new int[][] {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
			put(o[0], 0, o[1], "lightning_rod");
			put(o[0], -1, o[1], "waxed_copper_block");
		}
		// The alcove on the east side: a ticket counter, coats, shelves.
		fill(11, 13, 0, 0, 2, 2, "dark_oak_planks");
		fill(11, 13, 1, 1, 2, 2, "dark_oak_slab");
		put(12, 1, 2, "brewing_stand");
		fill(14, 14, 0, 2, -2, 0, "bookshelf");
		fill(11, 13, 0, 1, -2, -2, "barrel[facing=up]");
		// Lamps on the walls, drapes, plants, dust.
		for (int z : new int[] {-6, 0, 5}) {
			bulb(-11, 6, z);
			bulb(11, 6, z);
		}
		for (int x : new int[] {-12, -4, 4, 12}) bulb(x, 4, -13);
		for (int x : new int[] {-12, 0, 12}) bulb(x, 13, -13);
		for (int x : new int[] {-8, -3, 3, 8}) banner(x, 8, 9, Direction.NORTH);
		for (int x : new int[] {-3, 3}) banner(x, 9, -17, Direction.SOUTH);
		put(-9, 0, 9, "potted_dead_bush");
		put(9, 0, 9, "potted_dead_bush");
		put(-13, 0, -17, "barrel[facing=up]");
		put(-13, 1, -17, "wall_torch[facing=south]");
		put(13, 0, -17, "barrel[facing=up]");
		put(13, 1, -17, "wall_torch[facing=south]");
		for (int x : new int[] {-14, 14}) put(x, 3, -13, "cobweb");
		put(-10, 11, 9, "cobweb");
		put(10, 11, 9, "cobweb");
		litter(-6, 6, 0, 3, 9, 0.12, RUBBLE);
		litter(-14, 14, 0, -16, -10, 0.07, RUBBLE);
		litter(-14, 14, 5, -17, -10, 0.07, RUBBLE);
		for (int x : new int[] {-5, 5}) {
			put(x, 0, 8, "dark_oak_stairs[facing=south]");
			put(x + (x < 0 ? 1 : -1), 0, 8, "dark_oak_stairs[facing=south]");
		}
	}

	private void lower() {
		// Burnt stage props round the fire pit in the middle: grates over embers.
		for (int z = -15; z <= -9; z++) for (int x = -29; x <= -23; x++) {
			boolean rim = x == -29 || x == -23 || z == -15 || z == -9;
			put(x, -1, z, rim ? "polished_blackstone_bricks" : rnd(x, 2, z) < 0.45 ? "magma_block" : "coal_block");
			if (!rim) put(x, 0, z, rnd(x, 5, z) < 0.55 ? "iron_trapdoor[half=bottom]" : "air");
		}
		for (int[] o : new int[][] {{-29, -15}, {-23, -15}, {-29, -9}, {-23, -9}}) {
			fill(o[0], o[0], 0, 5, o[1], o[1], "polished_blackstone_wall");
			put(o[0], 1, o[1], "lantern");
			put(o[0], 0, o[1], "polished_blackstone_bricks");
			fill(o[0], o[0], 2, 5, o[1], o[1], "iron_chain");
		}
		for (int x : new int[] {-34, -33, -32}) for (int z : new int[] {-21, -7}) put(x, 0, z, x == -33 ? "barrel[facing=up]" : "spruce_planks");
		put(-33, 1, -7, "barrel[facing=north]");
		put(-31, 0, -7, "loom[facing=north]");
		fill(-30, -29, 0, 0, -22, -22, "black_wool");
		fill(-30, -30, 1, 2, -22, -22, "dark_oak_fence");
		fill(-19, -18, 0, 0, -18, -18, "chest[facing=south]");
		for (int x : new int[] {-33, -19}) bulb(x, x == -33 ? 6 : 4, -14);
		for (int[] o : new int[][] {{-34, -18}, {-28, -21}, {-19, -8}}) hang(o[0], o[0] == -19 ? 4 : 6, o[1], 1, "lantern[hanging=true]");
		for (int[] o : new int[][] {{-35, 5, -22}, {-21, 5, -6}, {-35, 5, -6}}) put(o[0], o[1], o[2], "cobweb");
		fill(-36, -36, 4, 4, -12, -8, "cracked_stone_bricks");
		litter(-35, -16, 0, -22, -6, 0.16, RUBBLE);
	}

	private void alley() {
		// Stairs up to the back room behind its door, walled off from the fenced corner.
		for (int s = 0; s < 5; s++) for (int x = -39; x <= -35; x++) {
			for (int y = 0; y < s; y++) put(x, y, -48 - s, "stone_bricks");
			put(x, s, -48 - s, "stone_brick_stairs[facing=north]");
		}
		fill(-40, -40, 0, 7, -51, -47, "bricks");
		fill(-39, -35, 4, 7, -47, -47, "bricks");
		fill(-39, -35, 4, 4, -47, -47, "stone_brick_slab[type=double]");
		fill(-44, -41, 0, 2, -52, -52, "air");
		for (int x = -44; x <= -41; x++) if (x != -42) fill(x, x, 0, 2, -50, -50, "iron_bars");
		hang(-42, 4, -54, 0, "lantern[hanging=true]");
		// The roof zombies jump from, over the box in the middle.
		fill(-46, -43, 5, 5, -36, -30, "dark_oak_planks");
		fill(-42, -42, 5, 5, -36, -30, "dark_oak_stairs[facing=west]");
		for (int z : new int[] {-36, -30}) fill(-43, -43, 0, 4, z, z, "dark_oak_fence");
		hang(-45, 5, -33, 0, "lantern[hanging=true]");
		// The other side: a fire escape, a broken wall, crates, a skip, puddles, a street lamp.
		fill(-33, -31, 4, 4, -33, -26, "iron_trapdoor[half=top]");
		for (int y = 0; y <= 3; y++) put(-31, y, -26, "ladder[facing=west]");
		fill(-33, -33, 5, 5, -33, -26, "iron_bars");
		fill(-34, -32, 0, 1, -43, -42, "green_concrete");
		fill(-34, -32, 2, 2, -43, -42, "iron_trapdoor[half=bottom]");
		put(-35, 0, -43, "black_wool");
		put(-35, 0, -42, "gray_wool");
		for (int[] o : new int[][] {{-45, 0, -42}, {-46, 0, -42}, {-46, 1, -42}, {-46, 0, -41}, {-32, 0, -30}, {-32, 0, -29}, {-32, 1, -29}}) put(o[0], o[1], o[2], rnd(o[0], o[1], o[2]) < 0.5 ? "barrel[facing=up]" : "spruce_planks");
		fill(-39, -39, 0, 4, -27, -27, "polished_blackstone_wall");
		put(-39, 5, -27, "lantern");
		put(-39, 0, -27, "chiseled_polished_blackstone");
		for (int[] o : new int[][] {{-37, -34}, {-36, -34}, {-37, -35}, {-41, -24}, {-42, -24}, {-42, -23}}) put(o[0], -1, o[1], "mud");
		for (int z : new int[] {-40, -25, -18}) bulb(-47, 4, z);
		for (int z : new int[] {-41, -35, -29}) bulb(-30, 5, z);
		for (int y = 0; y <= 8; y++) put(-31, y, -44, "iron_bars");
		// Broken tops of the walls: gaps against the sky.
		for (int z = -44; z <= -16; z++) for (int x : new int[] {-47, -30}) if (rnd(x, 3, z / 3) < 0.35) for (int y = 8; y <= 10; y++) if (in(x, y, z)) a[i(x, y, z)] = AIR;
		litter(-46, -31, 0, -44, -24, 0.13, RUBBLE);
		litter(-46, -37, 0, -23, -16, 0.13, RUBBLE);
		litter(-44, -41, 0, -51, -45, 0.2, RUBBLE);
	}

	private void back() {
		// The slanting stairwell down to the stage: seven steps, each one block east and one south of the last.
		for (int s = 0; s < 7; s++) for (int z = -71 + s; z <= -68 + s; z++) put(-28 + s, 4 - s, z, "dark_oak_stairs[facing=west]");
		// Storage: crates, racks of costumes, rolled drops, a workbench.
		fill(-44, -42, 5, 5, -72, -72, "barrel[facing=up]");
		put(-44, 6, -72, "barrel[facing=south]");
		fill(-39, -37, 5, 5, -72, -72, "spruce_planks");
		put(-39, 6, -72, "lantern");
		put(-38, 6, -72, "crafting_table");
		for (int x = -36; x <= -33; x++) {
			put(x, 5, -72, "dark_oak_fence");
			put(x, 6, -72, "dark_oak_fence");
			put(x, 5, -71, rnd(x, 0, 1) < 0.5 ? "red_wool" : "purple_wool");
		}
		fill(-44, -44, 5, 7, -67, -65, "bookshelf");
		fill(-33, -29, 5, 9, -62, -62, "spruce_planks");
		put(-31, 5, -62, "spruce_planks");
		fill(-44, -43, 5, 5, -54, -53, "barrel[facing=up]");
		put(-44, 6, -53, "barrel[facing=east]");
		put(-34, 5, -54, "loom[facing=west]");
		fill(-40, -39, 5, 5, -60, -60, "cartography_table");
		for (int[] o : new int[][] {{-41, -57}, {-36, -67}, {-41, -68}, {-31, -59}}) hang(o[0], o[0] == -31 ? 9 : 10, o[1], 1, "lantern[hanging=true]");
		for (int[] o : new int[][] {{-38, -64}, {-32, -69}, {-38, -56}}) bulb(o[0], 10, o[1]);
		put(-44, 9, -72, "cobweb");
		put(-29, 9, -72, "cobweb");
		litter(-44, -29, 5, -72, -63, 0.1, RUBBLE);
		litter(-44, -34, 5, -62, -55, 0.1, RUBBLE);
		fill(-39, -35, 5, 6, -54, -53, "air");
	}

	private void upper() {
		// The corridor: a long red runner; the lit side room with its window; the portrait room round a table.
		for (int x = 16; x <= 33; x++) for (int z = -14; z <= -13; z++) if (a[i(x, 5, z)] == AIR) put(x, 5, z, "red_carpet");
		fill(16, 16, 5, 6, -10, -8, "bookshelf");
		fill(23, 25, 5, 5, -3, -3, "dark_oak_stairs[facing=south]");
		put(25, 5, -10, "potted_dead_bush");
		fill(35, 38, 5, 5, -16, -13, "dark_oak_fence");
		fill(35, 38, 6, 6, -16, -13, "dark_oak_pressure_plate");
		for (int x = 35; x <= 38; x++) {
			put(x, 5, -17, "dark_oak_stairs[facing=north]");
			put(x, 5, -12, "dark_oak_stairs[facing=south]");
		}
		put(36, 6, -15, "candle[candles=3,lit=true]");
		put(37, 6, -14, "candle[candles=2,lit=true]");
		for (int[] o : new int[][] {{30, -22}, {44, -22}, {30, -7}, {44, -7}}) {
			fill(o[0], o[0], 5, 9, o[1], o[1], "quartz_pillar");
			put(o[0], 10, o[1], "gilded_blackstone");
		}
		// Portraits round the walls.
		for (int x : new int[] {32, 36, 40}) picture(x, 7, -7, Direction.NORTH);
		for (int x : new int[] {34, 37}) picture(x, 7, -22, Direction.SOUTH);
		for (int z : new int[] {-19, -9}) picture(44, 7, z, Direction.WEST);
		picture(29, 7, -18, Direction.EAST);
		picture(22, 7, -11 - 5, Direction.SOUTH);
		for (int x : new int[] {18, 24}) bulb(x, 10, -14);
		bulb(20, 10, -7);
		for (int[] o : new int[][] {{33, -18}, {40, -18}, {33, -11}, {40, -11}}) bulb(o[0], 11, o[1]);
		hang(20, 10, -13, 1, "lantern[hanging=true]");
		hang(36, 11, -15, 2, "lantern[hanging=true]");
		hang(21, 10, -6, 1, "lantern[hanging=true]");
		for (int z : new int[] {-20, -10}) banner(44, 9, z, Direction.WEST);
		fill(42, 44, 5, 5, -9, -8, "barrel[facing=up]");
		litter(16, 27, 5, -16, -11, 0.08, RUBBLE);
		litter(29, 44, 5, -22, -7, 0.1, RUBBLE);
		// The passage.
		hang(39, 9, -26, 0, "lantern[hanging=true]");
		litter(36, 42, 5, -28, -24, 0.12, RUBBLE);
	}

	private void picture(int x, int y, int z, Direction face) {
		pictures.add(new Spot("picture" + pictures.size(), "picture", new BlockPos(x, y, z), face, 0, "", ""));
	}

	private void foyer() {
		// The landing and the two staircases that come down either side of it.
		fill(30, 44, 4, 4, -33, -30, "dark_oak_planks");
		for (int s = 0; s < 7; s++) for (int side = 0; side < 2; side++) for (int k = 0; k < 3; k++) {
			int x = (side == 0 ? 30 : 42) + k;
			for (int y = -2; y < 4 - s; y++) put(x, y, -34 - s, "polished_blackstone_bricks");
			put(x, 4 - s, -34 - s, (k == 1 ? "red_nether_brick_stairs" : "dark_oak_stairs") + "[facing=south]");
		}
		for (int s = 0; s < 7; s++) for (int x : new int[] {33, 41}) {
			for (int y = -2; y < 4 - s; y++) put(x, y, -34 - s, "polished_blackstone_bricks");
			put(x, 4 - s, -34 - s, "dark_oak_planks");
			put(x, 5 - s, -34 - s, "dark_oak_fence");
		}
		for (int s = 0; s < 7; s++) for (int x : new int[] {29, 45}) put(x, 5 - s, -34 - s, "dark_oak_fence");
		for (int s = 0; s < 7; s++) for (int x : new int[] {29, 45}) for (int y = -2; y <= 4 - s; y++) put(x, y, -34 - s, "polished_blackstone_bricks");
		for (int x = 33; x <= 41; x++) put(x, 5, -33, "dark_oak_fence");
		for (int z = -33; z <= -30; z++) for (int x : new int[] {30, 44}) if (z > -33) put(x, 5, z, "dark_oak_fence");
		for (int x : new int[] {33, 41}) put(x, 6, -33, "lantern");
		for (int x = 31; x <= 43; x++) for (int z = -32; z <= -31; z++) put(x, 5, z, "red_carpet");
		for (int x = 33; x <= 41; x += 4) fill(x, x, -2, 3, -33, -33, "quartz_pillar");
		// Walls beside the stairs' feet stay open: the annex to the west, the floor to the east.
		// The bar in the middle of the round floor.
		for (int z = -48; z <= -45; z++) for (int x = 33; x <= 37; x++) {
			boolean rim = z == -48 || z == -45 || x == 33 || x == 37;
			if (rim) put(x, -2, z, "dark_oak_planks");
			if (rim) put(x, -1, z, "polished_blackstone_slab");
		}
		put(35, -2, -48, "air");
		put(35, -1, -48, "air");
		put(34, -2, -46, "barrel[facing=up]");
		put(36, -2, -46, "barrel[facing=up]");
		put(34, -1, -45, "brewing_stand");
		for (int x : new int[] {33, 35, 37}) put(x, -2, -44, "dark_oak_fence");
		// The table the turret stands on.
		fill(37, 38, -2, -2, -41, -40, "polished_blackstone");
		// The annex: sofas, a piano, its low ceiling.
		fill(20, 20, -2, -2, -40, -38, "red_nether_brick_stairs[facing=west]");
		fill(20, 22, -2, -2, -31, -31, "black_concrete");
		put(21, -1, -31, "black_concrete");
		put(21, -2, -32, "dark_oak_stairs[facing=north]");
		// A chandelier, lamps, gilt frames.
		hang(36, 11, -41, 2, "gold_block");
		for (int d = 1; d <= 2; d++) for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) put(36 + o[0] * d, 8, -41 + o[1] * d, d == 2 ? "lantern[hanging=true]" : "oak_fence");
		for (int[] o : new int[][] {{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) put(36 + o[0], 9, -41 + o[1], "gold_block");
		for (int z : new int[] {-47, -40, -36}) bulb(48, 2, z == -47 ? -41 : z);
		for (int x : new int[] {32, 36, 40}) bulb(x, 3, -51);
		for (int x : new int[] {23, 36}) bulb(x, 4, x == 23 ? -36 : -31);
		for (int x : new int[] {29, 33, 39, 43}) picture(x, 5, -50, Direction.SOUTH);
		banner(47, 6, -38, Direction.WEST);
		banner(26, 6, -38, Direction.EAST);
		fill(26, 26, -2, 1, -43, -43, "quartz_pillar");
		litter(20, 47, -2, -50, -31, 0.07, RUBBLE);
	}

	private void dressing() {
		// Two rows of mirrors with lamps round them, wardrobes, trunks, a hole in the ceiling.
		fill(26, 26, -2, 0, -60, -55, "oak_planks");
		for (int z = -60; z <= -55; z++) {
			put(26, 0, z, "oak_planks");
			put(25, -2, z, "smooth_quartz_slab[type=top]");
			put(25, -1, z, z % 2 == 0 ? "air" : "white_candle[candles=2]");
			put(26, 1, z, z == -60 || z == -55 ? "oak_planks" : "light_gray_stained_glass");
		}
		fill(24, 24, -2, -2, -59, -59, "oak_stairs[facing=west]");
		fill(24, 24, -2, -2, -56, -56, "oak_stairs[facing=west]");
		for (int x = 32; x <= 36; x++) {
			put(x, -2, -52, "chiseled_bookshelf[facing=north]");
			put(x, -1, -52, "chiseled_bookshelf[facing=north]");
		}
		fill(33, 35, -2, 0, -52, -52, "air");
		for (int x = 28; x <= 31; x++) put(x, -1, -52, "dark_oak_fence");
		for (int x = 28; x <= 31; x++) put(x, -2, -52, new String[] {"red_wool", "blue_wool", "white_wool", "yellow_wool"}[x - 28]);
		fill(38, 38, -2, -1, -57, -55, "barrel[facing=west]");
		fill(20, 20, -2, 0, -63, -61, "chiseled_bookshelf[facing=east]");
		put(20, -2, -60, "chest[facing=east]");
		// The corridor by the stage: ropes, sandbags, a ladder.
		fill(20, 22, -2, -2, -65, -65, "white_wool");
		put(21, -1, -65, "white_wool");
		fill(27, 29, -2, -2, -71, -71, "barrel[facing=up]");
		put(28, -1, -71, "lantern");
		// The hole they drop through.
		fill(29, 31, 3, 7, -58, -56, "air");
		for (int y = 3; y <= 7; y++) for (int z = -59; z <= -55; z++) for (int x = 28; x <= 32; x++)
			if (x == 28 || x == 32 || z == -59 || z == -55) put(x, y, z, y == 3 && rnd(x, y, z) < 0.4 ? "air" : "oak_planks");
		fill(28, 32, 8, 8, -59, -55, "deepslate_tiles");
		for (int[] o : new int[][] {{23, -57}, {34, -60}, {34, -55}, {24, -68}, {33, -68}}) bulb(o[0], 3, o[1]);
		for (int[] o : new int[][] {{22, -55}, {36, -58}, {28, -67}}) hang(o[0], 3, o[1], 0, "lantern[hanging=true]");
		litter(20, 38, -2, -63, -52, 0.1, RUBBLE);
		litter(20, 38, -2, -71, -65, 0.08, RUBBLE);
	}

	private void theater() {
		// The floor steps down half a block at a time, a red runner down the middle.
		for (int z = -54; z <= -19; z++) {
			int h2 = slope2(z), hw = z <= -34 ? 19 : 6, full = Math.floorDiv(h2, 2);
			for (int x = -hw; x <= hw; x++) {
				boolean run = Math.abs(x) <= 2 && z > -50;
				for (int y = z <= -34 ? -3 : -1; y < full; y++) put(x, y, z, y == full - 1 && h2 % 2 == 0 && run ? "red_wool" : "deepslate_tiles");
				if (Math.floorMod(h2, 2) == 1) put(x, full, z, run ? "red_nether_brick_slab" : "deepslate_tile_slab");
			}
		}
		// Rows of red seats either side, railed off from the middle aisle and the pit.
		for (int z = -48; z <= -34; z++) {
			int h2 = slope2(z), y = Math.floorDiv(h2 + 1, 2);
			for (int side = -1; side <= 1; side += 2) {
				for (int x = 7; x <= 19; x++) for (int q = -3; q < y; q++) if (q >= Math.floorDiv(h2, 2)) put(side * x, q, z, "deepslate_tiles");
				put(side * 7, y, z, "dark_oak_fence");
				if (z % 5 == 0) put(side * 7, y + 1, z, "lantern");
				if (z > -35 || Math.floorMod(z, 2) != 0) continue;
				for (int x = 9; x <= 18; x++) if (x != 14 && rnd(x * side, 1, z) > 0.1) put(side * x, y, z, "mangrove_stairs[facing=south]");
			}
		}
		for (int x = 7; x <= 19; x++) for (int side = -1; side <= 1; side += 2) put(side * x, -3, -49, x == 7 ? "dark_oak_planks" : "dark_oak_fence");
		for (int side = -1; side <= 1; side += 2) put(side * 7, -2, -49, "lantern");
		// The boxes by the stage, where they climb out and drop into the pit.
		for (int side = -1; side <= 1; side += 2) {
			for (int z = -54; z <= -50; z++) for (int x = 16; x <= 19; x++) {
				for (int y = -3; y <= -1; y++) put(side * x, y, z, x == 16 ? (y == -1 ? "gilded_blackstone" : "dark_oak_planks") : "deepslate_bricks");
				for (int y = 0; y <= 3; y++) put(side * x, y, z, x == 16 || z == -50 ? "red_terracotta" : "air");
				put(side * x, 4, z, x == 16 ? "gilded_blackstone" : "dark_oak_planks");
				if (x == 16) put(side * x, 5, z, "dark_oak_fence");
			}
			for (int z : new int[] {-54, -51}) put(side * 15, 2, z, "red_wall_banner[facing=" + (side < 0 ? "east" : "west") + "]");
			room2(side);
		}
		// Upper boxes along the walls, gilt and drapes.
		for (int side = -1; side <= 1; side += 2) for (int z0 : new int[] {-47, -41}) {
			for (int z = z0; z < z0 + 5; z++) {
				put(side * 19, 6, z, "dark_oak_planks");
				put(side * 18, 6, z, "dark_oak_planks");
				put(side * 17, 6, z, "gilded_blackstone");
				put(side * 17, 7, z, "dark_oak_fence");
				put(side * 19, 10, z, "red_wool");
				put(side * 19, 9, z, z == z0 || z == z0 + 4 ? "red_wool" : "air");
			}
			put(side * 19, 8, z0, "red_wool");
			put(side * 19, 8, z0 + 4, "red_wool");
			bulb(side * 20, 8, z0 + 2);
		}
		// The big chandelier and the lamps.
		hang(0, 16, -43, 3, "gold_block");
		for (int k = 0; k < 16; k++) {
			double t = k * Math.PI / 8;
			int x = (int) Math.round(Math.cos(t) * 4), z = -43 + (int) Math.round(Math.sin(t) * 4);
			put(x, 12, z, k % 2 == 0 ? "gold_block" : "oak_fence");
			put(x, 11, z, "lantern[hanging=true]");
		}
		for (int d = 1; d <= 3; d++) for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) put(o[0] * d, 12, -43 + o[1] * d, "oak_fence");
		for (int[] o : new int[][] {{-4, -21}, {4, -21}, {-4, -28}, {4, -28}}) bulb(o[0], 4, o[1]);
		for (int[] o : new int[][] {{-10, -37}, {10, -37}, {-10, -45}, {10, -45}, {0, -51}}) bulb(o[0], 16, o[1]);
		for (int side = -1; side <= 1; side += 2) {
			put(side * 6, 1, -26, "wall_torch[facing=" + (side < 0 ? "east" : "west") + "]");
			put(side * 13, 1, -34, "soul_wall_torch[facing=north]");
			banner(side * 10, 8, -34, Direction.NORTH);
			banner(side * 15, 8, -34, Direction.NORTH);
		}
		// Moonlight through a hole in the roof.
		for (int[] o : new int[][] {{-12, -40}, {-11, -40}, {-12, -41}, {-11, -41}, {-13, -41}, {-12, -42}}) if (in(o[0], 16, o[1])) a[i(o[0], 16, o[1])] = AIR;
		for (int[] o : new int[][] {{-12, -40}, {-11, -41}}) put(o[0], Math.floorDiv(slope2(o[1]) + 1, 2), o[1], "cobbled_deepslate");
		litter(-6, 6, 0, -22, -19, 0.1, RUBBLE);
		litter(-15, 15, -3, -54, -50, 0.1, RUBBLE);
	}

	/** Marks a theatre box as outside the play area. */
	private void room2(int side) {
		for (int z = -54; z <= -51; z++) for (int x = 17; x <= 19; x++) for (int y = 0; y <= 3; y++) room[i(side * x, y, z)] = (byte) R.OUT.ordinal();
	}

	private void stage() {
		// The arch and its curtain: backstage behind, the teleporter in front.
		for (int y = -2; y <= 15; y++) for (int x = -19; x <= 18; x++) {
			boolean open = x >= -10 && x <= 12 && y <= 8;
			boolean trim = !open && x >= -11 && x <= 13 && y <= 9;
			if (open) continue;
			put(x, y, -60, trim ? "gilded_blackstone" : y < 0 ? "dark_oak_planks" : rnd(x, y, 60) < 0.12 ? "terracotta" : "red_terracotta");
		}
		for (int y = -2; y <= 8; y++) for (int x = -10; x <= 12; x++) {
			put(x, y, -60, Math.floorMod(x, 3) == 0 ? "red_terracotta" : "red_wool");
			curtain.add(new BlockPos(x, y, -60));
		}
		for (int x = -10; x <= 12; x++) {
			put(x, 8, -59, "red_wool");
			if (Math.floorMod(x, 4) == 0) put(x, 7, -59, "red_wool");
		}
		// The front of the stage and its steps.
		for (int x = -19; x <= 18; x++) put(x, -3, -55, Math.abs(x) % 4 == 0 ? "gilded_blackstone" : "dark_oak_planks");
		for (int side = -1; side <= 1; side += 2) for (int x = 10; x <= 13; x++) put(side * x, -3, -54, "dark_oak_slab");
		for (int x : new int[] {-12, -8, -4, 4, 8, 12}) put(x, -2, -55, "candle[candles=3,lit=true]");
		// The film screen, high at the back, and the drops on their ropes.
		for (int y = 4; y <= 11; y++) for (int x = -7; x <= 9; x++) put(x, y, -66, x == -7 || x == 9 || y == 4 || y == 11 ? "black_concrete" : "white_concrete");
		for (int x : new int[] {-7, 9}) for (int y = 12; y <= 15; y++) put(x, y, -66, "iron_chain");
		for (int x = -16; x <= -11; x++) for (int y = 6; y <= 12; y++) put(x, y, -72, y == 6 ? "dark_oak_planks" : x % 2 == 0 ? "blue_terracotta" : "cyan_terracotta");
		for (int x : new int[] {-16, -11}) for (int y = 13; y <= 15; y++) put(x, y, -72, "iron_chain");
		// Catwalks.
		for (int x = -19; x <= 18; x++) {
			put(x, 10, -76, "dark_oak_slab[type=top]");
			put(x, 11, -75, x % 5 == 0 ? "iron_chain" : "air");
			if (x % 5 == 0) for (int y = 11; y <= 15; y++) put(x, y, -76, "iron_chain");
		}
		// The switch on the back of the arch: a copper board with a big lever between lamps.
		fill(-13, -11, -1, 1, -60, -60, "waxed_exposed_cut_copper");
		put(-12, 0, -60, "waxed_chiseled_copper");
		put(-12, 0, -61, "lever[face=wall,facing=north]");
		bulb(-13, 1, -60);
		bulb(-11, 1, -60);
		// The teleporter: a copper cage with a glowing floor, coils and rods.
		for (int z = -59; z <= -56; z++) for (int x = -6; x <= -3; x++) put(x, -3, z, x == -6 || x == -3 || z == -59 || z == -56 ? "waxed_cut_copper" : "sea_lantern");
		for (int[] o : new int[][] {{-6, -59}, {-3, -59}, {-6, -56}, {-3, -56}}) {
			put(o[0], -2, o[1], "waxed_copper_block");
			put(o[0], -1, o[1], "waxed_copper_grate");
			put(o[0], 0, o[1], "waxed_copper_grate");
			put(o[0], 1, o[1], "waxed_copper_bulb");
			lamps.add(new BlockPos(o[0], 1, o[1]));
			put(o[0], 2, o[1], "lightning_rod");
		}
		for (int x = -5; x <= -4; x++) put(x, 1, -59, "waxed_copper_grate");
		// Props, crates, a ladder of lamps.
		for (int[] o : new int[][] {{14, -2, -79}, {15, -2, -79}, {15, -1, -79}, {16, -2, -78}, {-18, -2, -79}, {-17, -2, -79}, {-18, -1, -79}, {-18, -2, -78}}) put(o[0], o[1], o[2], rnd(o[0], o[1], o[2]) < 0.5 ? "barrel[facing=up]" : "spruce_planks");
		fill(4, 6, -2, -2, -73, -72, "red_wool");
		put(5, -1, -73, "red_wool");
		put(14, -2, -64, "loom[facing=south]");
		fill(-4, -4, -2, 0, -70, -70, "dark_oak_fence");
		put(-4, 1, -70, "carved_pumpkin[facing=south]");
		put(-4, -1, -70, "black_wool");
		for (int[] o : new int[][] {{-14, -68}, {12, -70}, {0, -78}, {-6, -74}, {7, -63}}) hang(o[0], 16, o[1], 9, "lantern[hanging=true]");
		for (int[] o : new int[][] {{-15, -65}, {15, -65}, {-15, -74}, {15, -74}, {1, -70}}) bulb(o[0], 16, o[1]);
		for (int z : new int[] {-78, -70}) {
			bulb(-20, 3, z == -70 ? -74 : z);
			bulb(19, 3, z == -70 ? -74 : z);
		}
		litter(-19, 18, -2, -80, -61, 0.07, RUBBLE);
	}

	private void booth() {
		// The projection room: the projector at its slot, reels on shelves, the upgrade machine in the middle of the back.
		fill(-1, 1, 7, 7, -33, -33, "light_gray_stained_glass");
		put(0, 5, -31, "iron_block");
		put(0, 6, -31, "observer[facing=south]");
		put(0, 7, -31, "observer[facing=south]");
		put(0, 7, -32, "end_rod[facing=north]");
		put(0, 8, -31, "grindstone[face=floor,facing=west]");
		fill(-6, -6, 5, 7, -30, -26, "chiseled_bookshelf[facing=east]");
		fill(6, 6, 5, 7, -30, -26, "bookshelf");
		fill(-6, -4, 5, 5, -19, -19, "barrel[facing=up]");
		put(5, 5, -19, "smithing_table");
		put(6, 5, -19, "smithing_table");
		put(-5, 6, -19, "lantern");
		for (int[] o : new int[][] {{-3, -24}, {3, -24}, {-3, -29}, {3, -29}}) bulb(o[0], 10, o[1]);
		hang(0, 10, -22, 0, "lantern[hanging=true]");
	}

	private void sideRooms() {
		// Conference room: the table with the little rocket, chairs, a drinks machine.
		fill(-17, -13, -16, -16, -5, -3, "dark_oak_planks");
		put(-15, -15, -4, "quartz_pillar");
		put(-15, -14, -4, "lightning_rod");
		for (int x = -17; x <= -13; x += 2) {
			put(x, -16, -6, "dark_oak_stairs[facing=north]");
			put(x, -16, -2, "dark_oak_stairs[facing=south]");
		}
		fill(-11, -11, -16, -15, -8, -8, "red_concrete");
		put(-15, -11, -4, "sea_lantern");
		// The dentist's: a chair, trays, a lamp on an arm, a white cold room.
		put(-5, -16, -4, "quartz_stairs[facing=south]");
		put(-5, -16, -5, "smooth_quartz_slab");
		put(-5, -12, -4, "end_rod[facing=down]");
		fill(-8, -7, -16, -16, -8, -8, "smooth_quartz");
		put(-8, -15, -8, "brewing_stand");
		fill(-1, -1, -16, -15, -8, -6, "iron_block");
		put(-5, -11, -2, "sea_lantern");
		// A child's bedroom: a bed, toys, stars on the ceiling.
		put(3, -16, -7, "pink_bed[facing=north,part=head]");
		put(3, -16, -6, "pink_bed[facing=north,part=foot]");
		put(2, -16, -7, "birch_planks");
		put(2, -15, -7, "lantern");
		fill(8, 9, -16, -16, -8, -8, "bookshelf");
		put(6, -16, -2, "jack_o_lantern[facing=north]");
		for (int x = 4; x <= 7; x++) put(x, -16, -4, x % 2 == 0 ? "pink_carpet" : "white_carpet");
		put(5, -11, -4, "glowstone");
		// The same bedroom gone wrong.
		put(13, -16, -7, "red_bed[facing=north,part=head]");
		put(13, -16, -6, "red_bed[facing=north,part=foot]");
		put(12, -16, -7, "blackstone");
		put(12, -15, -7, "soul_lantern");
		fill(18, 19, -16, -16, -8, -8, "blackstone");
		for (int x = 14; x <= 17; x++) put(x, -16, -4, x % 2 == 0 ? "red_carpet" : "black_carpet");
		put(15, -11, -4, "redstone_block");
		put(16, -16, -2, "jack_o_lantern[facing=north]");
		for (int[] o : new int[][] {{11, -12, -8}, {18, -12, 0}}) put(o[0], o[1], o[2], "cobweb");
	}

	/* ---------------- windows, doors, things to use ---------------- */

	/** A window in a wall: the opening two high, boards in it, and a dark pocket {@code 4} deep outside. */
	private void window(String id, int x, int y, int z, Direction out, R zone, boolean pocket) {
		int ox = out.getStepX(), oz = out.getStepZ();
		if (pocket) {
			for (int d = 1; d <= 4; d++) for (int s = -1; s <= 1; s++) for (int h = 0; h <= 2; h++) {
				int px = x + ox * d + oz * s, pz = z + oz * d + ox * s;
				int k = i(px, y + h, pz);
				if (room[k] == 0) room[k] = (byte) R.OUT.ordinal();
				a[k] = AIR;
			}
		}
		room[i(x, y, z)] = room[i(x, y + 1, z)] = (byte) R.OUT.ordinal();
		a[i(x, y + 1, z)] = AIR;
		put(x, y, z, "lanternring:zm_window[axis=" + (out.getAxis() == Direction.Axis.X ? "z" : "x") + "]");
		windows.add(new Window(id, new BlockPos(x, y, z), out, zone.zone(), new BlockPos(x + ox * (pocket ? 4 : 3), y, z + oz * (pocket ? 4 : 3))));
	}

	private void openings() {
		// The pockets first: their own dirt floor and stone, made before the walls close round them.
		window("lobby_west", -11, 0, 6, Direction.WEST, R.LOBBY, true);
		window("lobby_south", 6, 0, 10, Direction.SOUTH, R.LOBBY, true);
		window("lobby_balcony", -15, 5, -14, Direction.WEST, R.LOBBY, true);
		window("lobby_east", 15, 0, -12, Direction.EAST, R.LOBBY, true);
		window("lower_north", -26, 0, -23, Direction.NORTH, R.LOWER, true);
		window("lower_south", -17, 0, -5, Direction.SOUTH, R.LOWER, true);
		window("alley_west", -45, 0, -46, Direction.WEST, R.ALLEY, true);
		window("alley_south", -42, 0, -15, Direction.SOUTH, R.ALLEY, true);
		window("alley_fence", -42, 0, -57, Direction.NORTH, R.ALLEY, true);
		window("back_west", -45, 5, -58, Direction.WEST, R.BACK, true);
		window("back_east", -28, 5, -59, Direction.EAST, R.BACK, true);
		window("upper_south", 17, 5, -2, Direction.SOUTH, R.UPPER, true);
		window("upper_east", 45, 5, -14, Direction.EAST, R.UPPER, true);
		window("foyer_east", 48, -2, -43, Direction.EAST, R.FOYER, true);
		window("foyer_under", 37, -2, -29, Direction.SOUTH, R.FOYER, true);
		window("foyer_annex", 22, -2, -43, Direction.NORTH, R.FOYER, true);
		window("dressing_east", 39, -2, -60, Direction.EAST, R.DRESSING, true);
		window("dressing_south", 22, -2, -51, Direction.SOUTH, R.DRESSING, true);
		window("stage_north_west", -12, -2, -81, Direction.NORTH, R.STAGE, true);
		window("stage_north_east", 9, -2, -81, Direction.NORTH, R.STAGE, true);
		window("theater_west", -16, 0, -52, Direction.WEST, R.THEATER, false);
		window("theater_east", 16, 0, -52, Direction.EAST, R.THEATER, false);
		// Walls round the pockets.
		for (int y = Y0 + 1; y < Y1; y++) for (int z = Z0 + 1; z < Z1; z++) for (int x = X0 + 1; x < X1; x++) {
			int k = i(x, y, z);
			if (a[k] != null) continue;
			boolean up = room[i(x, y + 1, z)] == R.OUT.ordinal(), near = up;
			for (int dy = -1; dy <= 1 && !near; dy++) for (int dz = -1; dz <= 1 && !near; dz++) for (int dx = -1; dx <= 1 && !near; dx++) near = room[i(x + dx, y + dy, z + dz)] == R.OUT.ordinal();
			if (near) a[k] = up ? floor(R.OUT, x, y, z) : wall(R.OUT, x, y, z);
		}
		// No rubble where they climb in.
		for (Window w : windows) for (int d = 1; d <= 2; d++) for (int s = -1; s <= 1; s++) {
			BlockPos p = w.at().relative(w.out().getOpposite(), d).relative(w.out().getClockWise(), s);
			BlockState was = a[i(p.getX(), p.getY(), p.getZ())];
			for (String r : RUBBLE) if (was == b(r)) a[i(p.getX(), p.getY(), p.getZ())] = AIR;
		}
		// A little light outside each window, so they are seen coming.
		for (Window w : windows) {
			BlockPos p = w.at().relative(w.out(), 2).above(w.id().startsWith("theater") ? 2 : 2);
			if (a[i(p.getX(), p.getY(), p.getZ())] == AIR) put(p.getX(), p.getY(), p.getZ(), "light[level=13]");
		}
		// Out of the floor and off the roofs.
		risers.add(new Riser(new BlockPos(-44, 6, -33), "alley", true));
		risers.add(new Riser(new BlockPos(30, 5, -57), "dressing", true));
		risers.add(new Riser(new BlockPos(-10, -3, -52), "theater", false));
		risers.add(new Riser(new BlockPos(10, -3, -52), "theater", false));
		risers.add(new Riser(new BlockPos(0, -2, -46), "theater", false));
		risers.add(new Riser(new BlockPos(0, -2, -76), "stage", false));
	}

	private void door(String id, int cost, boolean power, String za, String zb, int x0, int x1, int y0, int y1, int z0, int z1, String... made) {
		List<BlockPos> cells = new ArrayList<>();
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
			if (room[i(x, y, z)] == 0) room[i(x, y, z)] = (byte) R.valueOf(za.toUpperCase(java.util.Locale.ROOT)).ordinal();
			a[i(x, y, z)] = pick(rnd(x * 7, y * 3, z * 5), made);
			cells.add(new BlockPos(x, y, z));
		}
		doors.add(new Door(id, cost, power, za, zb, cells, new BlockPos((x0 + x1) / 2, y0 + 1, (z0 + z1) / 2)));
	}

	private static final String[] DEBRIS = {"dark_oak_planks", "barrel[facing=up]", "spruce_planks", "stripped_dark_oak_wood[axis=x]", "dark_oak_planks", "barrel[facing=north]"};
	private static final String[] STEEL = {"iron_block", "polished_deepslate", "iron_block", "chiseled_deepslate"};

	private void spot(String id, String type, int x, int y, int z, Direction face, int cost, String what, R zone) {
		spots.add(new Spot(id, type, new BlockPos(x, y, z), face, cost, what, zone.zone()));
	}

	private void doorsAndSpots() {
		door("lobby_lower", 750, false, "lobby", "lower", -15, -15, 0, 2, -12, -10, DEBRIS);
		door("lobby_upper", 750, false, "lobby", "upper", 15, 15, 5, 7, -15, -13, DEBRIS);
		door("lower_alley", 1000, false, "lower", "alley", -36, -36, 0, 2, -21, -19, STEEL);
		door("alley_back", 1250, false, "alley", "back", -39, -35, 0, 3, -47, -47, DEBRIS);
		door("back_stage", 1250, false, "back", "stage", -20, -20, -2, 0, -65, -62, STEEL);
		door("upper_foyer", 1000, false, "upper", "foyer", 40, 42, 5, 7, -23, -23, DEBRIS);
		door("foyer_dressing", 1250, false, "foyer", "dressing", 33, 35, -2, 0, -51, -51, DEBRIS);
		door("dressing_stage", 1250, false, "dressing", "stage", 19, 19, -2, 0, -70, -68, STEEL);
		door("lobby_theater", 0, true, "lobby", "theater", -2, 2, 0, 2, -18, -18, "dark_oak_wood[axis=y]", "stripped_dark_oak_wood[axis=y]");
		// The curtain is a door too: the stage joins the theatre when it goes up.
		doors.add(new Door("curtain", 0, true, "stage", "theater", List.copyOf(curtain), new BlockPos(1, 0, -60)));

		// Nine box spots. A box is two wide; `at` is its left end seen from the front.
		spot("box_lobby", "box", -1, 5, -17, Direction.SOUTH, 950, "", R.LOBBY);
		spot("box_lower", "box", -35, 0, -14, Direction.EAST, 950, "", R.LOWER);
		spot("box_alley", "box", -46, 0, -34, Direction.EAST, 950, "", R.ALLEY);
		spot("box_back", "box", -33, 5, -61, Direction.SOUTH, 950, "", R.BACK);
		spot("box_upper", "box", 23, 5, -16, Direction.SOUTH, 950, "", R.UPPER);
		spot("box_foyer", "box", 40, -2, -50, Direction.SOUTH, 950, "", R.FOYER);
		spot("box_dressing", "box", 30, -2, -63, Direction.SOUTH, 950, "", R.DRESSING);
		spot("box_stage", "box", 0, -2, -75, Direction.SOUTH, 950, "", R.STAGE);
		spot("box_theater", "box", 6, -1, -30, Direction.WEST, 950, "", R.THEATER);

		// Wall guns: the old spots and prices, J's guns on them.
		spot("wall_lobby_floor", "gun", -10, 1, 2, Direction.EAST, 500, "five_seven", R.LOBBY);
		spot("wall_balcony", "gun", 7, 6, -17, Direction.SOUTH, 500, "deagle", R.LOBBY);
		spot("wall_lower", "gun", -22, 1, -22, Direction.SOUTH, 1000, "five_seven_kit", R.LOWER);
		spot("wall_upper", "gun", 19, 6, -19, Direction.SOUTH, 1000, "five_seven_kit", R.UPPER);
		spot("wall_foyer_east", "gun", 47, -1, -38, Direction.WEST, 1000, "an94", R.FOYER);
		spot("wall_foyer_west", "gun", 20, -1, -36, Direction.EAST, 1500, "awm", R.FOYER);
		spot("wall_dressing", "gun", 27, -1, -57, Direction.EAST, 1000, "five_seven_kit", R.DRESSING);
		spot("wall_alley", "gun", -31, 1, -38, Direction.WEST, 1200, "an94", R.ALLEY);
		spot("wall_stage", "gun", -15, -1, -61, Direction.NORTH, 1200, "an94", R.STAGE);
		spot("wall_theater", "gun", -6, 1, -24, Direction.EAST, 3000, "awm_kit", R.THEATER);

		// Machines: our own names on the old spots.
		spot("perk_second_wind", "perk", 14, 0, 4, Direction.WEST, 1500, "second_wind", R.LOBBY);
		spot("perk_thick_hide", "perk", -6, 0, -20, Direction.EAST, 2500, "thick_hide", R.THEATER);
		spot("perk_quick_hands", "perk", 39, -2, -30, Direction.NORTH, 3000, "quick_hands", R.FOYER);
		spot("perk_twin_shot", "perk", -46, 0, -19, Direction.EAST, 2000, "twin_shot", R.ALLEY);
		spot("perk_third_arm", "perk", 32, 5, -22, Direction.SOUTH, 4000, "third_arm", R.UPPER);
		spot("upgrade", "upgrade", 0, 5, -20, Direction.NORTH, 5000, "", R.BOOTH);

		spot("power", "power", -12, 0, -61, Direction.NORTH, 0, "", R.STAGE);
		spot("pad_lobby", "pad", 0, -1, 0, Direction.UP, 0, "", R.LOBBY);
		spot("pad_stage", "core", -5, -3, -58, Direction.UP, 0, "", R.STAGE);

		// Traps, each with its switch, and the two turrets.
		trap("fire", "fire", 1000, -22, 1, -6, Direction.NORTH, R.LOWER, -29, -23, 0, 2, -15, -9);
		trap("shock_lobby", "shock", 1000, 5, 1, -17, Direction.SOUTH, R.LOBBY, -3, 3, 0, 2, -17, -16);
		trap("shock_upper", "shock", 1000, 26, 6, -11, Direction.NORTH, R.UPPER, 27, 29, 5, 7, -15, -12);
		trap("shock_dressing", "shock", 1000, 24, -1, -65, Direction.NORTH, R.DRESSING, 25, 27, -2, 0, -71, -65);
		trap("shock_back", "shock", 1000, -41, 6, -72, Direction.SOUTH, R.BACK, -30, -28, 3, 7, -71, -67);
		spot("turret_foyer", "turret", 37, -1, -41, Direction.NORTH, 1500, "", R.FOYER);
		spot("turret_stage", "turret", 1, -1, -56, Direction.SOUTH, 1500, "", R.STAGE);
		put(1, -2, -56, "polished_blackstone");
		put(27, 5, -16, "waxed_copper_block");
		put(27, 5, -11, "waxed_copper_block");
		put(27, 6, -16, "lightning_rod");
		put(27, 6, -11, "lightning_rod");
		// The box spots and machines need clear floor in front of them and nothing on them.
		for (Spot s : spots) {
			if (!s.type().equals("box") && !s.type().equals("perk") && !s.type().equals("upgrade")) continue;
			Direction left = s.face().getCounterClockWise();
			for (int w = 0; w <= (s.type().equals("box") ? 1 : 0); w++) for (int d = 0; d <= 1; d++) for (int h = 0; h <= 2; h++) {
				BlockPos p = s.at().relative(left, w).relative(s.face(), d).above(h);
				BlockState was = a[i(p.getX(), p.getY(), p.getZ())];
				if (was != null && was != AIR && !(h == 0 && d == 1 && was.getBlock() == Blocks.AIR)) {
					if (room[i(p.getX(), p.getY(), p.getZ())] != 0) a[i(p.getX(), p.getY(), p.getZ())] = AIR;
				}
			}
		}
	}

	private void trap(String id, String kind, int cost, int x, int y, int z, Direction face, R zone, int x0, int x1, int y0, int y1, int z0, int z1) {
		traps.add(new Trap(id, kind, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)));
		spot("trap_" + id, "trap", x, y, z, face, cost, id, zone);
		put(x, y, z, "lever[face=wall,facing=" + face.getSerializedName() + "]");
	}

	/** Cells of a box spot: the two blocks it stands in. */
	public static List<BlockPos> boxCells(Spot s) {
		return List.of(s.at(), s.at().relative(s.face().getCounterClockWise()));
	}
}
