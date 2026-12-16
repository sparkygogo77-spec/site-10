package com.sparky.lanternring.zombies.kino;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * 🧟 ZOMBIEPOI: the Shearline Towers, our own pair of office towers that lean into each other over a cracked plaza. Each is 19
 * storeys of 6 blocks, each storey a block nearer the other tower than the one under it; so high up they nearly touch. A
 * covered sky bridge joins them half way up, a broken one near the top (a hole in its floor drops you all the way down to the
 * pool in the middle bridge). Stairs run up the south wall of every storey; doors you buy close them off in four sections a
 * tower (lobby, low, middle, high) and the roof. Lifts (with the power) run each tower from its lobby to its high floors.
 *
 * <p>x is east, z is south, y 0 is the plaza and the west lobby floor; 0, 0, 0 is the start block... in the west lobby: the
 * plan is shifted so the west tower's lobby holds it.
 */
public final class ShearlinePlan extends ZmBuilder {
	public static final int VERSION = 1;
	/** Storeys a tower, their height (5 of air, 1 of floor), the tower's half width. */
	static final int STOREYS = 19, STOREY = 6, HALF = 9;
	/** Start block's place in the tower plan (the west lobby's middle): everything is drawn relative to it. */
	static final int SHIFT = 26;
	static final int MID = 6, HIGH = 15;

	public ShearlinePlan() {
		super("shearline", -52 + SHIFT, 52 + SHIFT, -6, 120, -40, 40);
		ground = "stone";
		zones();
		rooms();
		shell();
		dressing();
		openings();
		doorsAndSpots();
		finish();
	}

	@Override
	public int version() {
		return VERSION;
	}

	@Override
	public String startZone() {
		return "west_lobby";
	}

	@Override
	public String showBox() {
		return "box_west_lobby";
	}

	@Override
	public BlockPos start(int n) {
		return new BlockPos(n % 2 == 0 ? -1 - n / 2 : 1 + n / 2, 0, 3);
	}

	@Override
	public float startYaw() {
		return -90;
	}

	/** The middle of a tower at storey {@code s}: the west one leans east, the east one west. Plan x (shifted). */
	static int cx(boolean west, int s) {
		int lean = (int) Math.round(s * 0.72);
		return (west ? -26 + lean : 26 - lean) + SHIFT;
	}

	static String section(boolean west, int s) {
		String t = west ? "west" : "east";
		return s == 0 ? t + "_lobby" : s < MID ? t + "_low" : s < HIGH - 3 ? t + "_mid" : s < STOREYS - 1 ? t + "_high" : t + "_roof";
	}

	private void zones() {
		Look office = Look.of("light_gray_concrete gray_concrete light_gray_concrete polished_andesite", "white_concrete light_gray_concrete smooth_quartz glass", "smooth_stone smooth_stone sea_lantern smooth_stone");
		Look dark = Look.of("gray_concrete polished_deepslate gray_concrete", "light_gray_concrete gray_concrete tinted_glass", "smooth_stone");
		zone("plaza", Look.of("smooth_stone polished_andesite stone cracked_stone_bricks", "stone_bricks cracked_stone_bricks polished_andesite", "air").openSky().light(9));
		for (String t : new String[] {"west", "east"}) {
			zone(t + "_lobby", Look.of("polished_diorite polished_andesite polished_diorite", "smooth_quartz glass quartz_pillar smooth_quartz", "smooth_quartz").foot("polished_blackstone").light(11));
			zone(t + "_low", office);
			zone(t + "_mid", dark);
			zone(t + "_high", office.light(9));
			zone(t + "_roof", Look.of("smooth_stone gravel polished_andesite", "iron_bars", "air").openSky().light(9));
		}
		zone("bridge_mid", Look.of("polished_andesite iron_block polished_andesite", "glass iron_block glass", "iron_block glass").light(10));
		zone("bridge_high", Look.of("iron_block polished_andesite cracked_stone_bricks", "glass iron_bars glass", "iron_block glass").light(9));
	}

	private int yOf(int s) {
		return s * STOREY;
	}

	/* ---------------- rooms ---------------- */

	private void rooms() {
		for (boolean west : new boolean[] {true, false}) for (int s = 0; s < STOREYS; s++) {
			int c = cx(west, s), y = yOf(s);
			carve(section(west, s), c - HALF, c + HALF, y, y + (s == STOREYS - 1 ? 7 : 4), -HALF, HALF);
		}
		// The plaza round the towers' feet (not through their walls).
		for (int z = -32; z <= 32; z++) for (int x = X0 + 2; x < X1 - 1; x++) {
			boolean near = false;
			for (boolean west : new boolean[] {true, false}) near |= Math.abs(x - cx(west, 0)) <= HALF + 1 && Math.abs(z) <= HALF + 1;
			if (!near) carve("plaza", x, x, 0, 4, z, z);
		}
		// Stairs up the south side of every storey but the roof.
		for (boolean west : new boolean[] {true, false}) for (int s = 0; s < STOREYS - 1; s++) {
			int c = cx(west, s), y = yOf(s);
			// Even storeys climb east up the west half of the wall, odd ones west up the east half: no run sits on the one below.
			if (s % 2 == 0) stairs(section(west, s), c - HALF + 1, y, HALF - 1, Direction.EAST, STOREY, 2, "smooth_quartz_stairs", "smooth_quartz");
			else stairs(section(west, s), c + HALF - 1, y, HALF, Direction.WEST, STOREY, 2, "smooth_quartz_stairs", "smooth_quartz");
		}
		// The bridges: half way up, and near the top.
		int ym = yOf(MID), yh = yOf(HIGH);
		carve("bridge_mid", cx(true, MID) + HALF + 2, cx(false, MID) - HALF - 2, ym, ym + 4, -3, 3);
		carve("bridge_high", cx(true, HIGH) + HALF + 2, cx(false, HIGH) - HALF - 2, yh, yh + 4, -3, 3);
		// The drop: from the hole in the high bridge's floor down into the middle bridge's pool.
		carve("bridge_high", SHIFT - 1, SHIFT + 1, ym + 5, yh - 1, -1, 1);
	}

	/* ---------------- dressing ---------------- */

	private void dressing() {
		put(0, -1, 0, "lodestone");
		for (boolean west : new boolean[] {true, false}) for (int s = 0; s < STOREYS - 1; s++) {
			int c = cx(west, s), y = yOf(s);
			// Desks in rows, a broken one here and there; lamps.
			for (int z = -6; z <= 3; z += 3) for (int x = c - 4; x <= c + 6; x += 5) {
				if (rnd(x, y, z) < 0.25 || s == 0) continue;
				put(x, y, z, "smooth_quartz_slab[type=top]");
				put(x + 1, y, z, "smooth_quartz_slab[type=top]");
				put(x, y, z + 1, "birch_stairs[facing=north]");
			}
			lamp(c - 4, y, -4, 0);
			lamp(c + 5, y, 2, 0);
			litter(c - HALF, c + HALF, y, -HALF, HALF - 3, 0.04, "white_carpet", "light_gray_carpet", "flower_pot", "stone_button[face=floor]");
			// Broken floors: a hole down to the storey below now and then.
			if (s > 1 && s % 3 == 2 && s != MID && s != HIGH) {
				int hx = c + (west ? 3 : -4);
				uncarveFloor(hx, hx + 2, y - 1, -5, -3);
			}
		}
		// Lobbies: reception desks, the lift doors' frames.
		for (boolean west : new boolean[] {true, false}) {
			int c = cx(west, 0);
			fill(c - 2, c + 2, 0, 0, -6, -6, "polished_blackstone");
			fill(c - 2, c + 2, 1, 1, -6, -6, "polished_blackstone_slab");
		}
		// Plaza: cracked paving, lamp posts, planters, a dry pool.
		for (int x = X0 + 4; x < X1 - 3; x += 10) for (int z : new int[] {-28, 28}) post(x, 0, z);
		for (int x = SHIFT - 6; x <= SHIFT + 6; x++) for (int z = -16; z <= -12; z++) put(x, -1, z, rnd(x, 0, z) < 0.5 ? "cracked_stone_bricks" : "mud");
		litter(X0 + 2, X1 - 2, 0, -31, 31, 0.03, "cobblestone_slab", "dead_bush", "andesite_slab", "iron_bars");
		// The middle bridge: its pool under the drop, rails.
		int ym = yOf(MID), yh = yOf(HIGH);
		fill(SHIFT - 2, SHIFT + 2, ym - 1, ym - 1, -2, 2, "water");
		fill(SHIFT - 3, SHIFT + 3, ym - 2, ym - 2, -3, 3, "iron_block");
		for (int x = SHIFT - 3; x <= SHIFT + 3; x++) for (int z = -3; z <= 3; z++) if (Math.abs(x - SHIFT) == 3 || Math.abs(z) == 3) put(x, ym - 1, z, "iron_block");
		// The high bridge: a broken floor, a dangling beam.
		for (int x = cx(true, HIGH) + HALF + 2; x <= cx(false, HIGH) - HALF - 2; x++) for (int z = -3; z <= 3; z++) if (rnd(x, yh, z) < 0.18 && Math.abs(z) == 3) put(x, yh - 1, z, "air");
		lamp(SHIFT - 4, ym, 0, 1);
		lamp(SHIFT + 4, ym, 0, 1);
		lamp(SHIFT + 3, yh, -2, 0);
	}

	/** A hole in a floor slab (its cells under {@code y + 1}): the room below and the room above meet there. */
	private void uncarveFloor(int x0, int x1, int y, int z0, int z1) {
		for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (in(x, y, z) && inRoom(x, y + 1, z) && inRoom(x, y - 1, z)) put(x, y, z, "air");
	}

	private void post(int x, int y, int z) {
		if (!isAir(x, y, z)) return;
		for (int h = 0; h < 3; h++) put(x, y + h, z, "iron_bars");
		bulb(x, y + 3, z);
	}

	/* ---------------- windows and risers ---------------- */

	private void openings() {
		for (boolean west : new boolean[] {true, false}) for (int s : new int[] {0, 3, 7, 10, 13, 16}) {
			int c = cx(west, s), y = yOf(s);
			String zone = section(west, s), t = west ? "w" : "e";
			window(t + "_out_" + s, west ? c - HALF - 1 : c + HALF + 1, y, -3, west ? Direction.WEST : Direction.EAST, zone);
			if (s % 2 == 1 || s == 0) window(t + "_north_" + s, c, y, -HALF - 1, Direction.NORTH, zone);
		}
		window("bridge_mid_n", SHIFT + 5, yOf(MID), -4, Direction.NORTH, "bridge_mid");
		window("bridge_mid_s", SHIFT - 5, yOf(MID), 4, Direction.SOUTH, "bridge_mid");
		window("bridge_high_n", SHIFT + 2, yOf(HIGH), -4, Direction.NORTH, "bridge_high");
		window("plaza_n", SHIFT, 0, -33, Direction.NORTH, "plaza");
		riser(SHIFT - 8, 0, 20, "plaza", false);
		riser(SHIFT + 8, 0, -20, "plaza", false);
		riser(X0 + 6, 0, 0, "plaza", false);
		riser(X1 - 6, 0, 0, "plaza", false);
		for (boolean west : new boolean[] {true, false}) {
			riser(cx(west, STOREYS - 1), yOf(STOREYS - 1), 0, west ? "west_roof" : "east_roof", true);
			riser(cx(west, HIGH + 1), yOf(HIGH + 1), -4, section(west, HIGH + 1), true);
			riser(cx(west, 3), yOf(3), -4, section(west, 3), true);
			riser(cx(west, MID + 2), yOf(MID + 2), -4, section(west, MID + 2), true);
		}
	}

	/* ---------------- doors and things to use ---------------- */

	private void doorsAndSpots() {
		// Section doors: rubble round the foot of the stair that climbs out of the section (the stair's open side and its foot).
		for (boolean west : new boolean[] {true, false}) {
			String t = west ? "west" : "east";
			stairDoor(t + "_lobby_low", 750, t + "_lobby", t + "_low", west, 0);
			stairDoor(t + "_low_mid", 1000, t + "_low", t + "_mid", west, MID - 1);
			stairDoor(t + "_mid_high", 1250, t + "_mid", t + "_high", west, HIGH - 4);
			stairDoor(t + "_high_roof", 1500, t + "_high", t + "_roof", west, STOREYS - 2);
		}
		// Lobby doors to the plaza: the west one bought, the east one with the power.
		int cw = cx(true, 0), ce = cx(false, 0);
		door("west_plaza", 1000, false, "west_lobby", "plaza", cw + HALF + 1, cw + HALF + 1, 0, 2, -1, 1, "glass", "iron_bars", "light_gray_concrete");
		door("east_plaza", 0, true, "east_lobby", "plaza", ce - HALF - 1, ce - HALF - 1, 0, 2, -1, 1, "iron_block", "iron_bars");
		// Bridge doors in each tower's inner wall.
		int ym = yOf(MID), yh = yOf(HIGH);
		door("west_bridge_mid", 1250, false, "west_mid", "bridge_mid", cx(true, MID) + HALF + 1, cx(true, MID) + HALF + 1, ym, ym + 2, -1, 1, "glass", "iron_bars");
		door("east_bridge_mid", 1250, false, "east_mid", "bridge_mid", cx(false, MID) - HALF - 1, cx(false, MID) - HALF - 1, ym, ym + 2, -1, 1, "glass", "iron_bars");
		door("west_bridge_high", 1500, false, "west_high", "bridge_high", cx(true, HIGH) + HALF + 1, cx(true, HIGH) + HALF + 1, yh, yh + 2, -1, 1, "glass", "iron_bars");
		door("east_bridge_high", 1500, false, "east_high", "bridge_high", cx(false, HIGH) - HALF - 1, cx(false, HIGH) - HALF - 1, yh, yh + 2, -1, 1, "glass", "iron_bars");

		box("box_west_lobby", cw - 1, 0, -8, Direction.SOUTH, "west_lobby");
		box("box_plaza", SHIFT - 1, 0, 30, Direction.NORTH, "plaza");
		boxAt("box_west_low", true, 3);
		boxAt("box_east_low", false, 2);
		boxAt("box_west_mid", true, 9);
		boxAt("box_east_mid", false, 8);
		boxAt("box_west_high", true, 14);
		boxAt("box_east_high", false, 16);
		box("box_bridge", SHIFT - 6, ym, -3, Direction.SOUTH, "bridge_mid");

		gunAt("wall_lobby", true, 0, 500, "five_seven");
		gunAt("wall_w_low", true, 2, 750, "deagle");
		gunAt("wall_e_low", false, 4, 1000, "five_seven_kit");
		gunAt("wall_w_mid", true, 7, 1200, "an94");
		gunAt("wall_e_mid", false, 10, 1000, "magnum");
		gunAt("wall_w_high", true, 13, 1500, "awm");
		gunAt("wall_e_high", false, 15, 1500, "awm_long");
		gunAt("wall_e_lobby", false, 0, 3000, "awm_kit");

		perkAt("second_wind", true, 0, 1500);
		perkAt("thick_hide", false, 1, 2500);
		perkAt("quick_hands", true, 8, 3000);
		perkAt("twin_shot", false, 9, 2000);
		perkAt("third_arm", true, 14, 4000);
		int cr = cx(true, STOREYS - 1);
		spot("upgrade", "upgrade", cr, yOf(STOREYS - 1), 0, Direction.SOUTH, 5000, "", "west_roof");
		spot("power", "power", SHIFT + 6, ym + 1, 3, Direction.NORTH, 0, "", "bridge_mid");
		put(SHIFT + 6, ym + 1, 3, "lever[face=wall,facing=north]");

		// Lifts: each tower from its lobby to its high floors and back.
		liftPair("west", true);
		liftPair("east", false);

		trap("shock_bridge", "shock", 1000, SHIFT - 8, ym + 1, 3, Direction.NORTH, "bridge_mid", SHIFT - 12, SHIFT - 8, ym, ym + 2, -2, 2);
		spot("turret_plaza", "turret", SHIFT, 0, -24, Direction.NORTH, 1500, "", "plaza");
		put(SHIFT, -1, -24, "polished_blackstone");
	}

	/** The door shutting the stair from storey {@code s} up: the stair's open (north) side, and the floor at its foot. */
	private void stairDoor(String id, int cost, String za, String zb, boolean west, int s) {
		int c = cx(west, s), y = yOf(s);
		boolean even = s % 2 == 0;
		int x0 = even ? c - HALF : c + HALF - STOREY, x1 = even ? c - HALF + STOREY : c + HALF, foot = even ? c - HALF : c + HALF;
		java.util.List<BlockPos> cells = new java.util.ArrayList<>();
		// Up to the ceiling: the stair beside it climbs higher than a door, and a low one could be walked over from the steps.
		for (int h = 0; h <= 4; h++) {
			for (int x = x0; x <= x1; x++) cells.add(new BlockPos(x, y + h, HALF - 2));
			for (int z = HALF - 1; z <= HALF; z++) cells.add(new BlockPos(foot, y + h, z));
		}
		for (BlockPos p : cells) put(p.getX(), p.getY(), p.getZ(), pick(rnd(p.getX() * 7, p.getY() * 3, p.getZ() * 5), RUBBLE));
		doors.add(new Door(id, cost, false, za, zb, cells, new BlockPos(x0 + 3, y + 1, HALF - 2)));
	}

	private void boxAt(String id, boolean west, int s) {
		int c = cx(west, s);
		box(id, west ? c + HALF : c - HALF, yOf(s), -HALF + 2, west ? Direction.WEST : Direction.EAST, section(west, s));
	}

	private void gunAt(String id, boolean west, int s, int cost, String gun) {
		int c = cx(west, s);
		wallGun(id, c + 4, yOf(s) + 1, -HALF, Direction.SOUTH, cost, gun, section(west, s));
	}

	private void perkAt(String what, boolean west, int s, int cost) {
		int c = cx(west, s);
		perk(what, west ? c - HALF : c + HALF, yOf(s), -2, west ? Direction.EAST : Direction.WEST, cost, section(west, s));
	}

	private void liftPair(String t, boolean west) {
		int lo = 0, hi = HIGH - 2;
		int cl = cx(west, lo), ch = cx(west, hi);
		int xl = west ? cl - HALF : cl + HALF, xh = west ? ch - HALF : ch + HALF;
		Direction in = west ? Direction.EAST : Direction.WEST;
		lift("lift_" + t + "_low", "lift_" + t + "_high", xl, yOf(lo), 5, in, 0, section(west, lo));
		lift("lift_" + t + "_high", "lift_" + t + "_low", xh, yOf(hi), 5, in, 0, section(west, hi));
	}
}
