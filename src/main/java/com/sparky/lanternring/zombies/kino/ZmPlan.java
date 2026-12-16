package com.sparky.lanternring.zombies.kino;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🧟 ZOMBIEPOI: one round-based map as pure data: its bounds, the block at every spot, the zone every spot is in, and the
 * windows, doors, risers, things to use, traps, lamps and pictures. {@link KinoMap} puts any plan in a world and {@link KinoGame}
 * plays a game in it. {@link KinoPlan} is the first; the places of {@link ZmPlaces} are the rest.
 *
 * <p>x is east, z is south, y 0 is the floor where a game begins; 0, 0, 0 is the start block (the pad).
 */
public abstract class ZmPlan {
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

	/** The plan's name: the command word, the saved-site name and the structure's name. */
	public final String id;
	/** Bounds, inclusive. */
	public final int X0, X1, Y0, Y1, Z0, Z1;

	public final List<Window> windows = new ArrayList<>();
	public final List<Riser> risers = new ArrayList<>();
	public final List<Door> doors = new ArrayList<>();
	public final List<Spot> spots = new ArrayList<>();
	public final List<Trap> traps = new ArrayList<>();
	/** Lamps that light when the power comes on (copper bulbs). */
	public final List<BlockPos> lamps = new ArrayList<>();
	/** A curtain, row by row from the bottom: it goes up with the power (empty: none). */
	public final List<BlockPos> curtain = new ArrayList<>();
	/** Framed pictures: where and which way they face. */
	public final List<Spot> pictures = new ArrayList<>();

	protected ZmPlan(String id, int x0, int x1, int y0, int y1, int z0, int z1) {
		this.id = id;
		X0 = x0;
		X1 = x1;
		Y0 = y0;
		Y1 = y1;
		Z0 = z0;
		Z1 = z1;
	}

	/** The block at a spot of the plan, or null where the plan leaves the world alone. */
	public abstract BlockState at(int x, int y, int z);

	/** The zone a spot is in ("" outside every room). */
	public abstract String zoneAt(int x, int y, int z);

	/** Up by one whenever the plan changes: an older build is put up again in the same place. */
	public abstract int version();

	/** The zone a game begins in. */
	public String startZone() {
		return "lobby";
	}

	/** The box spot the box stands at between games (it never starts a game there). */
	public String showBox() {
		return "box_lobby";
	}

	/** Where player {@code n} stands as a game begins. */
	public BlockPos start(int n) {
		return new BlockPos(n % 2 == 0 ? -1 - n / 2 : 1 + n / 2, 0, 4);
	}

	/** Which way players face as a game begins. */
	public float startYaw() {
		return 180;
	}

	/** Where the teleporter puts a player (only plans with a teleporter). */
	public BlockPos away() {
		return new BlockPos(0, 5, -25);
	}

	/** Zones zombies never walk in (dark pockets, closed rooms). */
	public boolean walks(String zone) {
		return !(zone.isEmpty() || zone.equals("out") || zone.equals("side") || zone.equals("booth"));
	}

	/** Words for the title as a game begins. */
	public String title() {
		return "message.lanternring.zm_place_" + id;
	}

	public boolean hasSpot(String id) {
		for (Spot s : spots) if (s.id().equals(id)) return true;
		return false;
	}

	/** Cells of a box spot: the two blocks it stands in. */
	public static List<BlockPos> boxCells(Spot s) {
		return List.of(s.at(), s.at().relative(s.face().getCounterClockWise()));
	}
}
