package com.sparky.lanternring.zombies.kino;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * 🧟 ZOMBIEPOI: Thornhold, our own fortress on a crag. The gatehouse (the start) opens north on the bailey, a courtyard under
 * the sky with a wall-walk round it; stables west, a chapel east, the great hall north and the keep behind it, five storeys
 * tall with the bow altar at the top. A tower stands at each end of the bailey wall. Under the bailey: the undercroft (the
 * power), and under the keep the well cavern. Outside the gate, the barbican terrace on the cliff edge.
 *
 * <p>The quest: four parts of the Ember Bow (a limb at the top of each tower, the string in the chapel, the ember core by the
 * well) and the altar that joins them ({@link ZmQuest}).
 *
 * <p>x is east, z is south, y 0 is the bailey floor; 0, 0, 0 is the start block in the gatehouse. The crag is part of the plan.
 */
public final class ThornholdPlan extends ZmBuilder {
	public static final int VERSION = 1;

	public ThornholdPlan() {
		super("thornhold", -84, 84, -22, 58, -84, 84);
		ground = "stone";
		// The crag is drawn in the plan: on real ground only under its foot is filled.
		groundY = -21;
		zones();
		rooms();
		shell();
		crag();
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
		return "gatehouse";
	}

	@Override
	public String showBox() {
		return "box_gate";
	}

	private void zones() {
		zone("gatehouse", Look.of("stone_bricks cobblestone stone_bricks cracked_stone_bricks", "stone_bricks stone_bricks mossy_stone_bricks cracked_stone_bricks", "spruce_planks dark_oak_planks").foot("cobblestone"));
		zone("bailey", Look.of("grass_block coarse_dirt gravel cobblestone grass_block", "stone_bricks mossy_stone_bricks cracked_stone_bricks andesite", "air").openSky().light(9));
		zone("ramparts", Look.of("stone_bricks cobblestone", "stone_brick_wall", "air").openSky().light(9));
		zone("barbican", Look.of("cobblestone gravel stone_bricks", "stone_brick_wall cobblestone_wall", "air").openSky().light(9));
		zone("stables", Look.of("hay_block coarse_dirt spruce_planks dirt", "spruce_planks stripped_spruce_wood cobblestone", "spruce_planks"));
		zone("chapel", Look.of("polished_andesite chiseled_stone_bricks polished_andesite", "smooth_stone calcite polished_diorite", "dark_oak_planks").foot("polished_blackstone_bricks").light(11));
		zone("great_hall", Look.of("spruce_planks dark_oak_planks spruce_planks", "stone_bricks polished_andesite stone_bricks", "dark_oak_planks stripped_dark_oak_wood[axis=x]").foot("dark_oak_planks").light(11));
		zone("keep", Look.of("dark_oak_planks spruce_planks", "deepslate_bricks polished_deepslate deepslate_bricks", "dark_oak_planks"));
		zone("west_tower", Look.of("spruce_planks stone_bricks", "stone_bricks mossy_stone_bricks", "spruce_planks"));
		zone("east_tower", Look.of("spruce_planks stone_bricks", "stone_bricks mossy_stone_bricks", "spruce_planks"));
		zone("undercroft", Look.of("cobbled_deepslate tuff gravel", "deepslate_bricks tuff_bricks cracked_deepslate_bricks", "deepslate_tiles").light(8));
		zone("well_cavern", Look.of("tuff deepslate gravel", "tuff deepslate cobbled_deepslate", "deepslate").light(7));
	}

	/* ---------------- rooms ---------------- */

	private void rooms() {
		carve("gatehouse", -8, 8, 0, 9, -6, 10);
		carve("gatehouse", -3, 3, 0, 4, -8, -7);
		carve("gatehouse", -2, 2, 0, 4, 11, 12);
		carve("barbican", -16, 16, 0, 8, 13, 40);
		carve("bailey", -46, 46, 0, 14, -44, -9);
		carve("stables", -66, -48, 0, 6, -44, -20);
		carve("chapel", 48, 68, 0, 14, -44, -22);
		carve("great_hall", -28, 28, 0, 14, -70, -47);
		carve("great_hall", -3, 3, 0, 4, -46, -45);
		// The keep: five storeys of 11 (floor slabs left between), a spiral up its middle.
		carve("keep", -12, 12, 0, 46, -82, -72);
		for (int f = 1; f <= 3; f++) uncarve(-12, 12, f * 12 - 1, f * 12 - 1, -82, -72);
		spiral("keep", 0, 0, -77, 36, "dark_oak_stairs", "stripped_dark_oak_wood");
		// The towers: three storeys each, spirals.
		tower("west_tower", -75, -37);
		tower("east_tower", 76, -37);
		// The wall-walk round the bailey, up a long stair from its south-west corner.
		carve("ramparts", -50, 50, 16, 19, -49, -44);
		carve("ramparts", -50, 50, 16, 19, -12, -8);
		carve("ramparts", -50, -44, 16, 19, -49, -8);
		carve("ramparts", 44, 50, 16, 19, -49, -8);
		stairs("ramparts", -45, 0, -12, Direction.NORTH, 16, 2, "stone_brick_stairs", "stone_bricks");
		stairs("ramparts", 44, 0, -12, Direction.NORTH, 16, 2, "stone_brick_stairs", "stone_bricks");
		// Under the bailey, a stair down from it.
		carve("undercroft", -40, 40, -14, -6, -66, -14);
		for (int x = -36; x <= 36; x += 8) for (int z = -62; z <= -18; z += 8) uncarve(x, x, -14, -6, z, z);
		stairs("undercroft", 21, -14, -30, Direction.NORTH, 14, 3, "cobbled_deepslate_stairs", "cobbled_deepslate");
		// The well cavern under the keep.
		carve("well_cavern", -2, 2, -14, -11, -69, -67);
		carveRound("well_cavern", 0, -77, 11, -14, -4);
	}

	/** A round tower of three storeys at {@code (cx, cz)}, radius 7, a spiral in the middle. */
	private void tower(String zone, int cx, int cz) {
		carveRound(zone, cx + 0.5, cz + 0.5, 7, 0, 35);
		for (int f = 1; f <= 2; f++) for (int z = cz - 7; z <= cz + 7; z++) for (int x = cx - 7; x <= cx + 7; x++) if (inRoom(x, f * 12 - 1, z)) uncarve(x, x, f * 12 - 1, f * 12 - 1, z, z);
		spiral(zone, cx, 0, cz, 24, "stone_brick_stairs", "stone_bricks");
	}

	/** The rock the fortress stands on: flat round the walls, falling away to the edge of the plan. */
	private void crag() {
		for (int z = Z0 + 1; z < Z1; z++) for (int x = X0 + 1; x < X1; x++) {
			double r = Math.hypot(x, z + 22);
			int top = r < 66 ? -1 : (int) Math.round(-1 - (r - 66) * 1.1);
			for (int y = Math.max(Y0 + 1, top - 30); y <= top; y++) {
				int k = i(x, y, z);
				if (room[k] != 0 || a[k] != null) continue;
				double n = rnd(x, y, z);
				a[k] = b(y == top ? (r > 66 ? (n < 0.5 ? "stone" : "andesite") : (n < 0.7 ? "grass_block" : "coarse_dirt")) : n < 0.2 ? "andesite" : n < 0.3 ? "tuff" : "stone");
			}
		}
	}

	/* ---------------- dressing ---------------- */

	private void dressing() {
		put(0, -1, 0, "lodestone");
		// Gatehouse: the arches, the murder holes, two braziers.
		for (int z = -6; z <= 10; z += 4) {
			put(-8, 0, z, "campfire[lit=false]");
			put(8, 0, z, "campfire[lit=false]");
		}
		lamp(0, 0, 2, 2);
		// Bailey: a well head, a few trees, carts, hay, lamp posts along the walls.
		fill(-3, 3, 0, 0, -28, -22, "cobblestone_wall");
		fill(-2, 2, 0, 0, -27, -23, "air");
		fill(-2, 2, -1, -1, -27, -23, "water");
		for (int x = -40; x <= 40; x += 16) for (int z : new int[] {-40, -14}) post(x, 0, z);
		tree(-30, -26);
		tree(30, -26);
		litter(-45, 45, 0, -43, -10, 0.04, "hay_block", "barrel[facing=up]", "cobblestone_slab", "dead_bush", "stone_button[face=floor]");
		// Ramparts: battlements on the outer edges.
		for (int x = -50; x <= 50; x += 2) {
			put(x, 20, -50, "stone_bricks");
			put(x, 20, -7, "stone_bricks");
		}
		for (int z = -49; z <= -8; z += 2) {
			put(-51, 20, z, "stone_bricks");
			put(51, 20, z, "stone_bricks");
		}
		// Stables: stalls.
		for (int z = -42; z <= -22; z += 4) {
			fill(-64, -56, 0, 1, z, z, "spruce_fence");
			put(-64, 0, z + 2, "hay_block");
			lamp(-57, 0, z + 2, 1);
		}
		// Chapel: pews, the altar rail, tall windows.
		for (int z = -40; z <= -26; z += 3) for (int x = 51; x <= 65; x++) if (Math.abs(x - 58) > 1) put(x, 0, z, "spruce_stairs[facing=north]");
		fill(50, 66, 0, 0, -43, -43, "polished_andesite_slab");
		for (int z = -40; z <= -26; z += 5) {
			fill(69, 69, 3, 9, z, z, "purple_stained_glass_pane");
			hang(58, 15, z, 3, "lantern");
		}
		// Great hall: long tables, a hearth, banners, chandeliers.
		for (int x = -20; x <= 20; x += 10) {
			fill(x - 1, x + 1, 0, 0, -66, -51, "spruce_planks");
			for (int z = -66; z <= -51; z += 3) {
				put(x - 2, 0, z, "spruce_stairs[facing=east]");
				put(x + 2, 0, z, "spruce_stairs[facing=west]");
			}
		}
		for (int x = -24; x <= 24; x += 8) {
			put(x, 9, -69, "red_wall_banner[facing=south]");
			hang(x, 15, -58, 4, "lantern");
		}
		// Keep: each floor a store, a bunk room, a map room; lamps.
		for (int f = 0; f < 4; f++) {
			int y = f * 12;
			lamp(-8, y, -77, 3);
			lamp(8, y, -77, 3);
			litter(-11, 11, y, -81, -73, 0.05, "barrel[facing=up]", "chest[facing=south]", "bookshelf", "cartography_table");
		}
		// Undercroft: barrels in rows, chains.
		for (int x = -32; x <= 32; x += 8) for (int z = -58; z <= -22; z += 8) lamp(x, -14, z, 2);
		litter(-39, 39, -14, -65, -15, 0.04, "barrel[facing=up]", "cobweb", "iron_chain", "skeleton_skull");
		// Well cavern: the well itself, dripstone.
		fill(-3, 3, -15, -15, -80, -74, "water");
		fill(-4, 4, -14, -14, -81, -73, "cobblestone_wall");
		fill(-3, 3, -14, -14, -80, -74, "air");
		litter(-10, 10, -14, -87, -67, 0.08, "pointed_dripstone", "cobblestone", "tuff");
		lamp(-7, -14, -77, 1);
		lamp(7, -14, -77, 1);
		// Barbican: the cliff wall.
		for (int x = -16; x <= 16; x += 4) post(x, 0, 38);
	}

	private void post(int x, int y, int z) {
		if (!isAir(x, y, z)) return;
		for (int h = 0; h < 3; h++) put(x, y + h, z, "spruce_fence");
		bulb(x, y + 3, z);
	}

	private void tree(int x, int z) {
		for (int h = 0; h < 6; h++) put(x, h, z, "dark_oak_log");
		for (int dy = 4; dy <= 7; dy++) for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++)
			if (Math.abs(dx) + Math.abs(dz) + (dy - 5) < 4 && isAir(x + dx, dy, z + dz)) put(x + dx, dy, z + dz, "dark_oak_leaves[persistent=true]");
	}

	/* ---------------- windows and risers ---------------- */

	private void openings() {
		window("gate_west", -9, 0, 4, Direction.WEST, "gatehouse");
		window("gate_east", 9, 0, 4, Direction.EAST, "gatehouse");
		window("bailey_sw", -30, 0, -8, Direction.SOUTH, "bailey");
		window("bailey_se", 30, 0, -8, Direction.SOUTH, "bailey");
		window("stables_west", -67, 0, -24, Direction.WEST, "stables");
		window("stables_south", -56, 0, -19, Direction.SOUTH, "stables");
		window("chapel_south", 58, 0, -21, Direction.SOUTH, "chapel");
		window("hall_west", -29, 0, -58, Direction.WEST, "great_hall");
		window("hall_east", 29, 0, -58, Direction.EAST, "great_hall");
		window("keep_west", -13, 12, -77, Direction.WEST, "keep");
		window("keep_east", 13, 24, -77, Direction.EAST, "keep");
		window("keep_top", -13, 36, -77, Direction.WEST, "keep");
		window("west_tower_n", -75, 12, -45, Direction.NORTH, "west_tower");
		window("east_tower_n", 76, 12, -45, Direction.NORTH, "east_tower");
		window("under_west", -41, -14, -40, Direction.WEST, "undercroft");
		window("under_east", 41, -14, -40, Direction.EAST, "undercroft");
		window("barbican_w", -17, 0, 26, Direction.WEST, "barbican");
		window("barbican_e", 17, 0, 26, Direction.EAST, "barbican");
		riser(-20, 0, -30, "bailey", false);
		riser(20, 0, -20, "bailey", false);
		riser(0, 16, -46, "ramparts", true);
		riser(-47, 16, -30, "ramparts", true);
		riser(47, 16, -30, "ramparts", true);
		riser(0, 0, 30, "barbican", false);
		riser(-30, -14, -50, "undercroft", false);
		riser(6, -14, -70, "well_cavern", false);
		riser(-60, 0, -32, "stables", true);
	}

	/* ---------------- doors and things to use ---------------- */

	private void doorsAndSpots() {
		door("gate_bailey", 750, false, "gatehouse", "bailey", -3, 3, 0, 3, -8, -8, GATE);
		door("gate_barbican", 1000, false, "gatehouse", "barbican", -2, 2, 0, 3, 12, 12, GATE);
		door("bailey_stables", 1000, false, "bailey", "stables", -47, -47, 0, 2, -34, -32, RUBBLE);
		door("bailey_chapel", 1000, false, "bailey", "chapel", 47, 47, 0, 2, -34, -32, "dark_oak_planks", "spruce_planks");
		door("bailey_hall", 1250, false, "bailey", "great_hall", -3, 3, 0, 3, -45, -45, "dark_oak_planks", "iron_bars", "spruce_planks");
		door("hall_keep", 0, true, "great_hall", "keep", -2, 2, 0, 3, -71, -71, "iron_bars");
		door("stables_west_tower", 1000, false, "stables", "west_tower", -67, -67, 0, 2, -38, -36, RUBBLE);
		door("chapel_east_tower", 1000, false, "chapel", "east_tower", 69, 69, 0, 2, -38, -36, RUBBLE);
		door("bailey_undercroft", 1250, false, "bailey", "undercroft", 21, 23, -1, -1, -42, -40, RUBBLE);
		door("undercroft_well", 1500, false, "undercroft", "well_cavern", -2, 2, -14, -12, -68, -68, STEEL);

		box("box_gate", -6, 0, 9, Direction.NORTH, "gatehouse");
		box("box_bailey", -40, 0, -43, Direction.SOUTH, "bailey");
		box("box_stables", -50, 0, -43, Direction.SOUTH, "stables");
		box("box_chapel", 66, 0, -24, Direction.WEST, "chapel");
		box("box_hall", 24, 0, -48, Direction.NORTH, "great_hall");
		box("box_under", -38, -14, -20, Direction.EAST, "undercroft");
		box("box_keep", 10, 12, -73, Direction.NORTH, "keep");
		box("box_barbican", 10, 0, 39, Direction.NORTH, "barbican");

		wallGun("wall_gate", -8, 1, -2, Direction.EAST, 500, "five_seven", "gatehouse");
		wallGun("wall_bailey", 46, 1, -40, Direction.WEST, 750, "deagle", "bailey");
		wallGun("wall_stables", -66, 1, -30, Direction.EAST, 1000, "five_seven_kit", "stables");
		wallGun("wall_chapel", 48, 1, -26, Direction.EAST, 1200, "an94", "chapel");
		wallGun("wall_hall", -28, 1, -50, Direction.EAST, 1000, "magnum", "great_hall");
		wallGun("wall_under", 40, -13, -60, Direction.WEST, 1500, "awm", "undercroft");
		wallGun("wall_keep", -12, 25, -74, Direction.EAST, 1500, "awm_long", "keep");
		wallGun("wall_barbican", -16, 1, 34, Direction.EAST, 1200, "an94", "barbican");

		perk("second_wind", 8, 0, -4, Direction.WEST, 1500, "gatehouse");
		perk("thick_hide", -46, 0, -38, Direction.EAST, 2500, "bailey");
		perk("quick_hands", -28, 0, -66, Direction.EAST, 3000, "great_hall");
		perk("twin_shot", 68, 0, -40, Direction.WEST, 2000, "chapel");
		perk("third_arm", -40, -14, -60, Direction.EAST, 4000, "undercroft");
		spot("upgrade", "upgrade", 14, 0, -69, Direction.SOUTH, 5000, "", "great_hall");
		spot("power", "power", 10, -13, -66, Direction.SOUTH, 0, "", "undercroft");
		put(10, -13, -66, "lever[face=wall,facing=south]");

		// The Ember Bow: four parts and the altar.
		part("limb_west", -75, 24, -41, "crimson_hyphae[axis=x]", "west_tower");
		part("limb_east", 76, 24, -41, "crimson_hyphae[axis=x]", "east_tower");
		part("string", 58, 0, -42, "cobweb", "chapel");
		part("core", 6, -14, -82, "magma_block", "well_cavern");
		spot("altar", "altar", 0, 36, -73, Direction.SOUTH, 2500, "ember_bow", "keep");
		put(0, 36, -73, "smithing_table");
		put(-1, 36, -73, "magma_block");
		put(1, 36, -73, "magma_block");

		trap("fire_gate", "fire", 1000, 5, 1, -6, Direction.SOUTH, "gatehouse", -3, 3, 0, 2, -8, -7);
		trap("shock_hall", "shock", 1000, -14, 1, -47, Direction.NORTH, "great_hall", -6, 6, 0, 2, -64, -56);
		spot("turret_bailey", "turret", 0, 0, -36, Direction.SOUTH, 1500, "", "bailey");
		put(0, -1, -36, "polished_blackstone");
	}

	/** A bow part lying at a spot: a block you can see from across the room, a light over it. */
	private void part(String what, int x, int y, int z, String block, String zone) {
		spot("part_" + what, "part", x, y, z, Direction.SOUTH, 0, what, zone);
		put(x, y, z, block);
		if (isAir(x, y + 2, z)) put(x, y + 2, z, "light[level=11]");
	}

	@Override
	public BlockPos start(int n) {
		return new BlockPos(n % 2 == 0 ? -1 - n / 2 : 1 + n / 2, 0, 3);
	}
}
