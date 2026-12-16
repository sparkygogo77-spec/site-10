package com.sparky.lanternring.zombies.kino;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * 🧟 ZOMBIEPOI: the Ashgrove Playhouse, our own ruined music hall on a crossroads, and the burnt town quarter round it.
 *
 * <p>The hall: a marble foyer (the start), the Ivy Bar to the west, the Upper Gallery up the east stair, a horseshoe auditorium
 * with a balcony (its doors open with the power), the stage with its fly tower, the rehearsal room and dressing rooms either
 * side, and the trap room under the stage where the power switch is. Round it, one ring of streets: the crossroads at the
 * front, the west and east lanes, the stage yard behind. Past the ring, twice as much again: the tram depot, the covered
 * market, the canal towpath, the clock square, the laundry and the printworks.
 *
 * <p>x is east, z is south, y 0 is the street and foyer floor; 0, 0, 0 is the start block in the foyer.
 */
public final class PlayhousePlan extends ZmBuilder {
	public static final int VERSION = 1;

	public PlayhousePlan() {
		super("playhouse", -100, 100, -14, 34, -100, 100);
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
		return "foyer";
	}

	@Override
	public String showBox() {
		return "box_foyer";
	}

	@Override
	public BlockPos start(int n) {
		return new BlockPos(n % 2 == 0 ? -1 - n / 2 : 1 + n / 2, 0, 6);
	}

	private void zones() {
		zone("foyer", Look.of("polished_diorite polished_diorite polished_andesite calcite", "red_terracotta red_terracotta red_terracotta terracotta", "dark_oak_planks").foot("polished_blackstone_bricks").light(11));
		zone("bar", Look.of("dark_oak_planks dark_oak_planks spruce_planks", "green_terracotta green_terracotta mossy_stone_bricks packed_mud", "spruce_planks").foot("dark_oak_planks"));
		zone("gallery", Look.of("spruce_planks dark_oak_planks", "light_gray_terracotta white_terracotta white_terracotta cracked_stone_bricks", "smooth_stone").foot("stripped_dark_oak_wood"));
		zone("auditorium", Look.of("deepslate_tiles deepslate_tiles cracked_deepslate_tiles", "red_terracotta red_terracotta brown_terracotta mud_bricks", "dark_oak_planks gilded_blackstone dark_oak_planks").foot("dark_oak_planks").light(11));
		zone("stage", Look.of("spruce_planks spruce_planks stripped_spruce_wood[axis=x]", "deepslate_bricks deepslate_bricks cracked_deepslate_bricks", "dark_oak_planks"));
		zone("understage", Look.of("packed_mud coarse_dirt spruce_planks", "deepslate_bricks tuff_bricks cracked_deepslate_bricks", "spruce_planks dark_oak_planks").light(8));
		zone("rehearsal", Look.of("oak_planks oak_planks stripped_oak_wood[axis=x]", "pink_terracotta light_gray_terracotta packed_mud", "oak_planks"));
		zone("dressing", Look.of("oak_planks birch_planks", "white_terracotta pink_terracotta light_gray_terracotta", "birch_planks"));
		zone("crossroads", Look.of("cobblestone cobblestone andesite gravel mossy_cobblestone", "bricks bricks granite cracked_stone_bricks", "air").openSky().light(9));
		zone("west_lane", Look.of("cobblestone gravel mud mossy_cobblestone", "bricks mud_bricks cracked_stone_bricks bricks", "air").openSky().light(8));
		zone("east_lane", Look.of("cobblestone gravel andesite cobblestone", "bricks stone_bricks cracked_stone_bricks bricks", "air").openSky().light(8));
		zone("stage_yard", Look.of("gravel coarse_dirt cobblestone stone", "deepslate_bricks bricks cobbled_deepslate", "air").openSky().light(8));
		zone("tram_depot", Look.of("polished_andesite stone smooth_stone", "red_nether_bricks bricks bricks iron_block", "smooth_stone iron_block glass").light(10));
		zone("market", Look.of("smooth_stone polished_andesite stone_bricks", "white_terracotta yellow_terracotta smooth_sandstone", "spruce_planks glass").light(10));
		zone("canal", Look.of("stone_bricks cracked_stone_bricks mossy_stone_bricks", "stone_bricks mossy_stone_bricks cobblestone", "air").openSky().light(7));
		zone("clock_square", Look.of("polished_andesite andesite stone_bricks cobblestone", "smooth_sandstone sandstone bricks cut_sandstone", "air").openSky().light(10));
		zone("laundry", Look.of("smooth_stone white_concrete smooth_stone", "white_terracotta light_blue_terracotta calcite", "smooth_stone"));
		zone("printworks", Look.of("dark_oak_planks spruce_planks polished_deepslate", "black_terracotta gray_terracotta bricks", "dark_oak_planks iron_block"));
	}

	/* ---------------- rooms ---------------- */

	private void rooms() {
		// The hall.
		carve("foyer", -12, 12, 0, 8, -6, 16);
		carve("foyer", -3, 3, 0, 4, 17, 19);
		carve("bar", -34, -14, 0, 6, -10, 16);
		carve("bar", -41, -35, 0, 3, 0, 2);
		carve("gallery", 14, 34, 6, 12, -10, 16);
		carve("gallery", 35, 41, 6, 9, 0, 2);
		// The auditorium: the round of its back wall, the hall to the stage, the standing ledge, the balcony over it.
		carve("auditorium", -24, 24, -3, 16, -44, -12);
		carve("auditorium", -2, 2, 0, 3, -11, -7);
		uncarve(-26, 26, -3, -1, -15, -12);
		uncarve(-26, 26, 3, 5, -18, -12);
		// The stage, two blocks over the pit, the fly tower up high; its arch cut in a wall.
		carve("stage", -20, 20, 0, 22, -62, -45);
		uncarve(-20, 20, -3, -1, -62, -44);
		for (int x = -20; x <= 20; x++) for (int y = 0; y <= 22; y++) if (Math.abs(x) > 16 || y > 13) uncarve(x, x, y, y, -45, -45);
		carve("stage", -3, 3, 0, 4, -66, -63);
		carve("understage", -20, 20, -12, -6, -62, -46);
		carve("rehearsal", -40, -22, 0, 6, -62, -46);
		carve("dressing", 22, 40, 0, 6, -62, -46);
		uncarve(30, 30, 0, 6, -62, -55);
		// The ring of streets.
		carve("crossroads", -64, 64, 0, 12, 20, 34);
		carve("west_lane", -64, -42, 0, 12, -63, 19);
		carve("east_lane", 42, 64, 0, 14, -63, 19);
		carve("stage_yard", -64, 64, 0, 14, -86, -64);
		// Past the ring.
		carve("tram_depot", -98, -70, 0, 14, -60, 10);
		carve("tram_depot", -69, -65, 0, 4, -20, -16);
		carve("market", 70, 98, 0, 12, -60, 10);
		carve("market", 65, 69, 0, 4, -20, -16);
		carve("canal", -98, 98, 0, 10, -98, -88);
		carve("canal", -2, 2, 0, 4, -87, -87);
		carve("clock_square", -40, 40, 0, 16, 40, 76);
		carve("clock_square", -3, 3, 0, 4, 35, 39);
		carve("laundry", -98, -46, 0, 8, 40, 96);
		carve("laundry", -45, -41, 0, 4, 54, 56);
		carve("printworks", 46, 98, 0, 10, 40, 96);
		carve("printworks", 41, 45, 0, 4, 54, 56);
		// The clock tower stands in the square.
		uncarve(-5, 5, 0, 16, 55, 61);
		// Stairs: up to the gallery inside the foyer, down from the ledge to the pit, the lane's fire escape, the trap room spiral.
		stairs("foyer", 9, 0, 15, Direction.NORTH, 6, 3, "dark_oak_stairs", "dark_oak_planks");
		fill(9, 12, 5, 5, 2, 9, "dark_oak_planks");
		carve("foyer", 9, 12, 6, 8, 2, 9);
		carve("foyer", 13, 13, 6, 8, 3, 5);
		stairs("auditorium", 24, -3, -18, Direction.SOUTH, 3, 49, "dark_oak_stairs", "deepslate_tiles");
		stairs("auditorium", 4, -3, -41, Direction.NORTH, 3, 9, "spruce_stairs", "spruce_planks");
		fill(40, 43, 5, 5, -4, 4, "spruce_planks");
		stairs("east_lane", 42, 0, 10, Direction.NORTH, 6, 3, "spruce_stairs", "spruce_planks");
		spiral("understage", 14, -12, -52, 12, "spruce_stairs", "stripped_spruce_wood");
	}

	/* ---------------- dressing ---------------- */

	private void dressing() {
		// Foyer: the start block, ticket booths, columns, a chandelier and lamps.
		put(0, -1, 0, "lodestone");
		for (int x = -9; x <= 9; x += 6) for (int y = 0; y <= 7; y++) put(x, y, -4, "quartz_pillar");
		fill(-11, -9, 0, 1, 12, 15, "dark_oak_planks");
		fill(-11, -9, 2, 2, 12, 15, "glass_pane");
		hang(0, 9, 6, 2, "lantern");
		lamp(-6, 0, 10, 1);
		lamp(6, 0, 10, 1);
		litter(-11, 11, 0, -5, 15, 0.04, "red_carpet", "dead_bush", "cobblestone_slab", "stone_button[face=floor]");
		// Bar: the counter, stools, bottles.
		fill(-32, -32, 0, 0, -6, 12, "dark_oak_planks");
		fill(-32, -32, 1, 1, -6, 12, "dark_oak_slab");
		for (int z = -5; z <= 11; z += 3) put(-30, 0, z, "spruce_fence");
		for (int z = -8; z <= 14; z += 4) put(-33, 2, z, "decorated_pot");
		for (int x = -26; x <= -16; x += 5) lamp(x, 0, 2, 2);
		// Gallery: frames on the walls, broken cases.
		for (int z = -8; z <= 14; z += 5) {
			pictures.add(new Spot("frame_g" + z, "picture", new BlockPos(14, 8, z), Direction.EAST, 0, "", "gallery"));
			put(32, 6, z, "glass");
			lamp(24, 6, z, 1);
		}
		// Auditorium: rows of seats facing the stage, two aisles; boxes on the side walls; lamps.
		for (int z = -40; z <= -20; z += 2) for (int x = -20; x <= 20; x++) {
			if (Math.abs(x) <= 2 || Math.abs(x) >= 17) continue;
			if (Math.abs(x) * Math.abs(x) + (z + 28) * (z + 28) > 19 * 19 && z > -28) continue;
			if (rnd(x, -3, z) < 0.12) continue;
			put(x, -3, z, "dark_oak_stairs[facing=south]");
		}
		for (int z = -40; z <= -22; z += 6) {
			lamp(-14, -3, z, 4);
			lamp(14, -3, z, 4);
		}
		// Stage: the backcloth, catwalks in the fly tower, a broken piano.
		fill(-16, 16, 0, 12, -62, -62, "red_wool");
		fill(-3, 3, 0, 4, -62, -62, "air");
		fill(-18, 18, 16, 16, -60, -60, "spruce_slab[type=top]");
		fill(-18, 18, 16, 16, -50, -50, "spruce_slab[type=top]");
		for (int x = -16; x <= 16; x += 8) hang(x, 23, -55, 5, "lantern");
		fill(-12, -10, 0, 0, -58, -57, "black_concrete");
		put(-12, 1, -58, "black_carpet");
		lamp(-8, 0, -52, 6);
		lamp(8, 0, -52, 6);
		// Under the stage: props in heaps, the machinery.
		litter(-18, 18, -12, -60, -48, 0.08, "barrel[facing=up]", "hay_block", "spruce_planks", "iron_chain");
		for (int x = -16; x <= 16; x += 8) lamp(x, -12, -55, 0);
		// Rehearsal and dressing rooms.
		for (int z = -60; z <= -48; z += 4) {
			put(39, 0, z, "spruce_trapdoor[facing=west,half=bottom]");
			put(39, 2, z, "glass");
			lamp(26, 0, z, 1);
			put(-39, 0, z, "note_block");
			lamp(-30, 0, z, 1);
		}
		// Streets: lamp posts, carts, rubble.
		for (int x = -60; x <= 60; x += 12) post(x, 0, 22);
		for (int z = -58; z <= 14; z += 12) {
			post(-62, 0, z);
			post(62, 0, z);
		}
		for (int x = -60; x <= 60; x += 15) post(x, 0, -84);
		litter(-63, 63, 0, 21, 33, 0.05, "cobblestone_slab", "dead_bush", "barrel[facing=up]", "hay_block", "stone_button[face=floor]");
		litter(-63, -43, 0, -62, 18, 0.05, "cobblestone_slab", "dead_bush", "barrel[facing=up]");
		litter(43, 63, 0, -62, 18, 0.05, "cobblestone_slab", "dead_bush", "barrel[facing=up]");
		litter(-63, 63, 0, -85, -65, 0.05, "spruce_planks", "barrel[facing=up]", "hay_block");
		// Tram depot: two tram cars on their rails, an inspection pit between them.
		for (int z = -56; z <= 6; z++) {
			put(-92, 0, z, "rail[shape=north_south]");
			put(-78, 0, z, "rail[shape=north_south]");
		}
		tram(-92, -44);
		tram(-78, -8);
		for (int z = -50; z <= 0; z += 10) lamp(-85, 0, z, 3);
		// Market: stalls in rows.
		for (int z = -54; z <= 4; z += 8) for (int x = 74; x <= 94; x += 10) stall(x, z);
		for (int z = -50; z <= 0; z += 10) lamp(84, 0, z, 2);
		// Canal: the water, the towpath, a bridge.
		uncarve(-98, 98, -1, -1, -98, -93);
		fill(-99, 99, -6, -1, -99, -92, "stone_bricks");
		fill(-98, 98, -5, -1, -98, -93, "water");
		fill(-4, 4, 0, 0, -98, -93, "spruce_slab");
		for (int x = -96; x <= 96; x += 16) post(x, 0, -89);
		// Clock square: the clock tower, benches, a dry fountain.
		fill(-5, 5, 0, 30, 55, 61, "smooth_sandstone");
		fill(-4, 4, 1, 29, 56, 60, "air");
		fill(-5, 5, 24, 28, 54, 54, "cut_sandstone");
		put(0, 26, 54, "lightning_rod");
		for (int x = -30; x <= 30; x += 10) put(x, 0, 44, "spruce_stairs[facing=south]");
		fill(-20, -14, 0, 0, 64, 70, "stone_brick_wall");
		for (int x = -36; x <= 36; x += 12) post(x, 0, 74);
		// Laundry and printworks: tubs, lines, presses.
		for (int z = 44; z <= 92; z += 6) for (int x = -94; x <= -50; x += 8) {
			put(x, 0, z, "cauldron");
			put(x + 3, 0, z, "barrel[facing=up]");
		}
		for (int z = 46; z <= 90; z += 8) {
			lamp(-72, 0, z, 1);
			lamp(72, 0, z, 1);
			for (int x = 52; x <= 92; x += 10) {
				fill(x, x + 2, 0, 1, z, z + 1, "polished_deepslate");
				put(x + 1, 2, z, "anvil");
			}
		}
	}

	/** A street lamp on a post (lights with the power). */
	private void post(int x, int y, int z) {
		if (!isAir(x, y, z)) return;
		for (int h = 0; h < 3; h++) put(x, y + h, z, "dark_oak_fence");
		bulb(x, y + 3, z);
	}

	/** A tram car standing on the rails, 5 wide, 12 long, from its north end. */
	private void tram(int cx, int z0) {
		fill(cx - 2, cx + 2, 1, 1, z0, z0 + 11, "polished_blackstone");
		fill(cx - 2, cx + 2, 2, 4, z0, z0 + 11, "red_terracotta");
		fill(cx - 1, cx + 1, 2, 4, z0 + 1, z0 + 10, "air");
		for (int z = z0 + 1; z <= z0 + 10; z += 2) {
			put(cx - 2, 3, z, "glass_pane");
			put(cx + 2, 3, z, "glass_pane");
		}
		fill(cx - 2, cx + 2, 5, 5, z0, z0 + 11, "smooth_stone_slab");
		put(cx + 2, 2, z0 + 5, "air");
		put(cx + 2, 3, z0 + 5, "air");
	}

	/** A market stall: counter, awning on posts. */
	private void stall(int x, int z) {
		fill(x, x + 3, 0, 0, z, z, "spruce_planks");
		put(x, 1, z, "spruce_fence");
		put(x + 3, 1, z, "spruce_fence");
		put(x, 2, z, "spruce_fence");
		put(x + 3, 2, z, "spruce_fence");
		fill(x, x + 3, 3, 3, z - 1, z, rnd(x, 3, z) < 0.5 ? "red_wool" : "white_wool");
		put(x + 1, 1, z, rnd(x, 1, z) < 0.5 ? "melon" : "pumpkin");
	}

	/* ---------------- windows and risers ---------------- */

	private void openings() {
		window("foyer_east", 13, 0, 12, Direction.EAST, "foyer");
		window("foyer_front", 8, 0, 17, Direction.SOUTH, "foyer");
		window("bar_south", -24, 0, 17, Direction.SOUTH, "bar");
		window("bar_west", -35, 0, -6, Direction.WEST, "bar");
		window("gallery_east", 35, 6, -6, Direction.EAST, "gallery");
		window("aud_west", -25, -3, -34, Direction.WEST, "auditorium");
		window("aud_east", 25, -3, -38, Direction.EAST, "auditorium");
		window("aud_balcony", -25, 6, -14, Direction.WEST, "auditorium");
		window("understage_east", 21, -12, -50, Direction.EAST, "understage");
		window("understage_west", -21, -12, -58, Direction.WEST, "understage");
		window("rehearsal_north", -30, 0, -63, Direction.NORTH, "rehearsal");
		window("dressing_north", 34, 0, -63, Direction.NORTH, "dressing");
		window("dressing_east", 41, 0, -50, Direction.EAST, "dressing");
		window("cross_south_w", -50, 0, 35, Direction.SOUTH, "crossroads");
		window("cross_south_e", 50, 0, 35, Direction.SOUTH, "crossroads");
		window("lane_w", -65, 0, -40, Direction.WEST, "west_lane");
		window("lane_e", 65, 0, -40, Direction.EAST, "east_lane");
		window("yard_n_w", -40, 0, -87, Direction.NORTH, "stage_yard");
		window("yard_n_e", 40, 0, -87, Direction.NORTH, "stage_yard");
		window("depot_north", -84, 0, -61, Direction.NORTH, "tram_depot");
		window("depot_south", -84, 0, 11, Direction.SOUTH, "tram_depot");
		window("market_north", 84, 0, -61, Direction.NORTH, "market");
		window("market_south", 84, 0, 11, Direction.SOUTH, "market");
		window("square_e", 41, 0, 66, Direction.EAST, "clock_square");
		window("square_s", 20, 0, 77, Direction.SOUTH, "clock_square");
		window("laundry_east", -45, 0, 80, Direction.EAST, "laundry");
		window("laundry_north", -70, 0, 39, Direction.NORTH, "laundry");
		window("print_west", 45, 0, 80, Direction.WEST, "printworks");
		window("print_north", 70, 0, 39, Direction.NORTH, "printworks");
		// Out of the cobbles and the cellars.
		riser(-30, 0, 28, "crossroads", false);
		riser(30, 0, 28, "crossroads", false);
		riser(-52, 0, -20, "west_lane", false);
		riser(52, 0, -20, "east_lane", false);
		riser(0, 0, -76, "stage_yard", false);
		riser(-30, 0, -90, "canal", false);
		riser(30, 0, -90, "canal", false);
		riser(20, 6, 0, "gallery", true);
		riser(-25, 0, 66, "clock_square", false);
		riser(25, 0, 50, "clock_square", false);
		riser(0, 0, -50, "stage", true);
		riser(0, -3, -36, "auditorium", false);
		riser(-10, -12, -55, "understage", false);
	}

	/* ---------------- doors and things to use ---------------- */

	private void doorsAndSpots() {
		door("foyer_bar", 750, false, "foyer", "bar", -13, -13, 0, 2, 4, 6, RUBBLE);
		door("foyer_gallery", 750, false, "foyer", "gallery", 13, 13, 6, 8, 3, 5, RUBBLE);
		door("foyer_auditorium", 0, true, "foyer", "auditorium", -2, 2, 0, 3, -9, -9, "dark_oak_wood[axis=y]", "stripped_dark_oak_wood[axis=y]");
		door("bar_auditorium", 1000, false, "bar", "auditorium", -20, -18, 0, 2, -11, -11, RUBBLE);
		door("gallery_auditorium", 1000, false, "gallery", "auditorium", 20, 22, 6, 8, -11, -11, RUBBLE);
		door("foyer_crossroads", 1000, false, "foyer", "crossroads", -3, 3, 0, 3, 19, 19, "dark_oak_planks", "spruce_planks", "iron_bars");
		door("bar_lane", 1000, false, "bar", "west_lane", -38, -38, 0, 2, 0, 2, RUBBLE);
		door("gallery_lane", 1000, false, "gallery", "east_lane", 38, 38, 6, 8, 0, 2, RUBBLE);
		door("stage_yard", 1250, false, "stage", "stage_yard", -3, 3, 0, 3, -64, -64, STEEL);
		door("stage_understage", 1250, false, "stage", "understage", 12, 16, 0, 2, -54, -50, RUBBLE);
		door("stage_rehearsal", 1000, false, "stage", "rehearsal", -21, -21, 0, 2, -58, -56, RUBBLE);
		door("stage_dressing", 1000, false, "stage", "dressing", 21, 21, 0, 2, -58, -56, RUBBLE);
		door("lane_depot", 1500, false, "west_lane", "tram_depot", -67, -67, 0, 3, -20, -16, STEEL);
		door("lane_market", 1500, false, "east_lane", "market", 67, 67, 0, 3, -20, -16, STEEL);
		door("yard_canal", 1250, false, "stage_yard", "canal", -2, 2, 0, 3, -87, -87, GATE);
		door("cross_square", 1250, false, "crossroads", "clock_square", -3, 3, 0, 3, 37, 37, GATE);
		door("square_laundry", 1250, false, "clock_square", "laundry", -43, -43, 0, 3, 54, 56, RUBBLE);
		door("square_print", 1250, false, "clock_square", "printworks", 43, 43, 0, 3, 54, 56, RUBBLE);

		box("box_foyer", -6, 0, -5, Direction.SOUTH, "foyer");
		box("box_bar", -24, 0, 15, Direction.NORTH, "bar");
		box("box_gallery", 33, 6, 10, Direction.WEST, "gallery");
		box("box_stage", 6, 0, -61, Direction.SOUTH, "stage");
		box("box_yard", -50, 0, -85, Direction.SOUTH, "stage_yard");
		box("box_depot", -97, 0, -10, Direction.EAST, "tram_depot");
		box("box_market", 97, 0, -10, Direction.WEST, "market");
		box("box_square", 30, 0, 75, Direction.NORTH, "clock_square");
		box("box_laundry", -60, 0, 95, Direction.NORTH, "laundry");
		box("box_print", 60, 0, 95, Direction.NORTH, "printworks");

		wallGun("wall_foyer", -12, 1, 2, Direction.EAST, 500, "five_seven", "foyer");
		wallGun("wall_bar", -14, 1, -8, Direction.WEST, 500, "deagle", "bar");
		wallGun("wall_gallery", 14, 7, -9, Direction.EAST, 1000, "five_seven_kit", "gallery");
		wallGun("wall_aud", -10, -2, -16, Direction.NORTH, 1200, "an94", "auditorium");
		wallGun("wall_stage", -20, 1, -60, Direction.EAST, 1200, "an94", "stage");
		wallGun("wall_under", 20, -11, -60, Direction.WEST, 1500, "awm", "understage");
		wallGun("wall_cross", 20, 1, 34, Direction.NORTH, 1000, "magnum", "crossroads");
		wallGun("wall_depot", -98, 1, 4, Direction.EAST, 1500, "awm_long", "tram_depot");
		wallGun("wall_market", 98, 1, 4, Direction.WEST, 1200, "an94", "market");
		wallGun("wall_square", -40, 1, 70, Direction.EAST, 3000, "awm_kit", "clock_square");

		perk("second_wind", -12, 0, 9, Direction.EAST, 1500, "foyer");
		perk("thick_hide", -14, 0, 12, Direction.WEST, 2500, "bar");
		perk("quick_hands", 14, 6, 14, Direction.EAST, 3000, "gallery");
		perk("twin_shot", -98, 0, -40, Direction.EAST, 2000, "tram_depot");
		perk("third_arm", 98, 0, -40, Direction.WEST, 4000, "market");
		spot("upgrade", "upgrade", 0, 0, 53, Direction.NORTH, 5000, "", "clock_square");
		spot("power", "power", -18, -11, -46, Direction.NORTH, 0, "", "understage");
		put(-18, -11, -46, "lever[face=wall,facing=north]");

		trap("shock_aisle", "shock", 1000, -4, -2, -16, Direction.NORTH, "auditorium", -2, 2, -3, -1, -40, -20);
		trap("fire_cross", "fire", 1000, 5, 1, 20, Direction.SOUTH, "crossroads", -6, 6, 0, 2, 24, 30);
		spot("turret_yard", "turret", 0, 0, -70, Direction.NORTH, 1500, "", "stage_yard");
		put(0, -1, -70, "polished_blackstone");
	}
}
