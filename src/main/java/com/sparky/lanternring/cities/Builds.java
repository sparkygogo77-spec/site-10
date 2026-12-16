package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.Plot.Pen;
import java.util.Random;

/**
 * The houses, shops and market of a city. The style is read from J's own scores (handovers/open/cities-style.md): dark
 * bodies with one blue light that comes from inside, everything on a wall does a job, and no sign says what a place is.
 */
public final class Builds {
	private Builds() {
	}

	/** What a city is built of: it follows the land it stands on. */
	public record Look(String wood, String log, String plinth, String plinthWear, String fill, String fill2, String roof, String roofFull, String cloth) {
		/** Most roofs are the city's own tile; some are shingled, older stone, or copper gone green. */
		Look roofed(int n) {
			String[] r = n < 6 ? new String[] {roof, roofFull} : n < 9 ? new String[] {wood, wood + "_planks"} : n < 11 ? new String[] {"mud_brick", "mud_bricks"} : new String[] {"waxed_weathered_cut_copper", "waxed_weathered_cut_copper"};
			return new Look(wood, log, plinth, plinthWear, fill, fill2, r[0], r[1], cloth);
		}
	}

	public static final Look DARK = new Look("dark_oak", "dark_oak_log", "deepslate_bricks", "cracked_deepslate_bricks", "tuff_bricks", "packed_mud", "deepslate_tile", "deepslate_tiles", "blue");
	public static final Look COLD = new Look("spruce", "spruce_log", "stone_bricks", "cobblestone", "packed_mud", "white_terracotta", "deepslate_tile", "deepslate_tiles", "light_blue");
	public static final Look HOT = new Look("mangrove", "mangrove_log", "mud_bricks", "packed_mud", "smooth_sandstone", "cut_sandstone", "polished_blackstone_brick", "polished_blackstone_bricks", "cyan");

	static final String LAMP = "soul_lantern[hanging=false]", HUNG = "soul_lantern[hanging=true]", CHAIN = "iron_chain[axis=y]", GLOW = "lanternring:hope_lamp";

	/** 🥤 TOOLKIT: a drinks vending machine, both halves, its front the way given (in the building's own directions). */
	public static void vending(Pen b, int x, int y, int z, String facing) {
		b.s(x, y, z, "lanternring:vending_machine[facing=" + facing + ",half=lower]");
		b.s(x, y + 1, z, "lanternring:vending_machine[facing=" + facing + ",half=upper]");
	}

	/** One storey: posts at the corners and every third block, filled panels between, a beam over it. */
	private static void storey(Pen b, Look k, int x0, int z0, int x1, int z1, int y, int h, String fill) {
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			boolean ex = x == x0 || x == x1, ez = z == z0 || z == z1;
			boolean post = ex && ez || ez && (x - x0) % 3 == 0 && x1 - x > 1 || ex && (z - z0) % 3 == 0 && z1 - z > 1;
			for (int i = 0; i < h; i++) b.s(x, y + i, z, !ex && !ez ? "air" : post ? k.log + "[axis=y]" : fill);
			b.s(x, y + h, z, !ex && !ez ? k.wood + "_planks" : "stripped_" + k.log + "[axis=" + (ez ? "x]" : "z]"));
		}
	}

	/** A window with a sill to lean on and shutters that stand off the wall. */
	static void window(Pen b, Look k, int x, int y, int z, int wide, int tall, boolean front) {
		int out = front ? -1 : 1;
		String f = front ? "north" : "south", away = front ? "south" : "north";
		for (int i = 0; i < wide; i++) {
			for (int j = 0; j < tall; j++) b.s(x + i, y + j, z, j == tall - 1 && tall > 2 ? "light_blue_stained_glass_pane" : "glass_pane");
			b.soft(x + i, y - 1, z + out, k.wood + "_stairs[facing=" + away + ",half=top]");
		}
		for (int j = 0; j < Math.min(2, tall); j++) {
			b.soft(x - 1, y + j, z + out, k.wood + "_trapdoor[facing=" + f + ",half=bottom,open=true]");
			b.soft(x + wide, y + j, z + out, k.wood + "_trapdoor[facing=" + f + ",half=bottom,open=true]");
		}
	}

	private static void chimney(Pen b, Look k, int x, int z, int y0, int y1) {
		for (int y = y0; y <= y1; y++) b.s(x, y, z, b.any(k.plinth, k.plinthWear));
		b.s(x, y1 + 1, z, "campfire[facing=north,lit=true]");
		b.soft(x, y1 + 1, z - 1, k.wood + "_trapdoor[facing=north,half=bottom,open=true]");
		b.soft(x, y1 + 1, z + 1, k.wood + "_trapdoor[facing=south,half=bottom,open=true]");
		b.soft(x + 1, y1 + 1, z, k.wood + "_trapdoor[facing=east,half=bottom,open=true]");
		b.soft(x - 1, y1 + 1, z, k.wood + "_trapdoor[facing=west,half=bottom,open=true]");
	}

	/**
	 * A town house w wide (7 to 10) and d deep (8 to 10). form 0: tall and narrow, each floor stepping out over the street,
	 * gable to the front with a hoist; 1: broad, eaves to the front, with a dormer; 2: with a stair tower on its back
	 * corner; 3: low, with a wood store down one side. job "" is a home; a trade opens the ground floor to the street.
	 */
	public static void house(Pen b, Look k, int w, int d, int form, String job) {
		Random r = b.rng;
		int g = 4, floors = form == 0 ? 2 : form == 3 ? 0 : 1, y = g + 1, out = 0;
		String fill = r.nextBoolean() ? k.fill : k.fill2, beam = "stripped_" + k.log;
		b.box(0, -4, 0, w - 1, 0, d - 1, k.plinth, k.plinthWear, "cobbled_deepslate");
		b.air(0, 1, 0, w - 1, g, d - 1);
		b.box(1, 0, 1, w - 2, 0, d - 2, k.wood + "_planks");
		b.walls(0, 1, 0, w - 1, g - 1, d - 1, k.plinth, k.plinthWear, "cobbled_deepslate");
		for (int x : new int[] {0, w - 1}) for (int z : new int[] {0, d - 1}) b.box(x, 1, z, x, g, z, k.log + "[axis=y]");
		b.box(1, g, 1, w - 2, g, d - 2, k.wood + "_planks");
		b.box(0, g, 0, w - 1, g, 0, beam + "[axis=x]");
		b.box(0, g, d - 1, w - 1, g, d - 1, beam + "[axis=x]");
		b.box(0, g, 1, 0, g, d - 2, beam + "[axis=z]");
		b.box(w - 1, g, 1, w - 1, g, d - 2, beam + "[axis=z]");
		int dx = w - 3;
		b.s(dx, 0, 0, "polished_deepslate");
		b.door(dx, 1, 0, k.wood, "south");
		b.spot("door", dx, 1, -2, 180);
		b.soft(w - 1, 3, -1, "soul_wall_torch[facing=north]");
		for (int i = 1; i < g; i += 2) for (int x : new int[] {0, w - 1}) b.s(x, i, d - 1, "polished_tuff");
		b.s(dx, 3, 0, GLOW);
		if (job.isEmpty()) window(b, k, 2, 2, 0, w - 6, 1, true);
		int lx = w / 2, lz = d / 2 + 1;
		for (int f = 0; f < floors; f++) {
			if (form == 0 || form == 2) out++;
			int z0 = -out;
			storey(b, k, 0, z0, w - 1, d - 1, y, 3, f == 0 ? fill : k.fill);
			b.box(0, y - 1, z0, w - 1, y - 1, z0, beam + "[axis=x]");
			for (int x = 0; z0 < 0 && x < w; x++) if (x % 3 == 0 || x == w - 1) b.soft(x, y - 2, z0, k.wood + "_stairs[facing=south,half=top]");
			for (int x = 1; x + 1 < w - 1; x += 3) {
				window(b, k, x, y, z0, 2, f == 0 ? 2 : 3, true);
				if (r.nextInt(3) > 0) window(b, k, x, y, d - 1, 2, 2, false);
			}
			b.bed(1, y, d - 3, k.cloth);
			if (w > 7) b.bed(w - 2, y, d - 3, r.nextBoolean() ? "gray" : "brown");
			b.s(2, y, d - 2, "barrel[facing=up]");
			b.s(2, y + 1, d - 2, LAMP);
			b.s(w - 2, y, z0 + 1, "bookshelf");
			b.box(lx, y - (f == 0 ? g : 4), lz + 1, lx, y - 2, lz + 1, k.log + "[axis=y]");
			for (int i = y - (f == 0 ? g : 4); i < y - 1; i++) b.s(lx, i, lz, "ladder[facing=north]");
			b.s(lx, y - 1, lz, k.wood + "_trapdoor[facing=north,half=top,open=true]");
			b.spot("ladder", lx, y, lz - 1, 0);
			y += 4;
		}
		if (floors == 0) {
			b.bed(1, 1, d - 3, k.cloth);
			b.s(2, 1, d - 2, "barrel[facing=up]");
		}
		int z0 = -out, c = form == 1 ? w / 2 : (w - 1) / 2, top = b.roof(0, z0, w - 1, d - 1, y - 1, form != 1, form != 3, k.roof, k.roofFull, k.fill2, k.log + "[axis=y]");
		if (form != 1) {
			b.box(c, y + 1, z0, c, y + 2, z0, "light_blue_stained_glass");
			b.s(c, y + 1, z0 + 1, GLOW);
			if (form == 0) {
				b.box(c, top - 2, z0 - 2, c, top - 2, z0 - 1, beam + "[axis=z]");
				for (int i = 3; i < 6; i++) b.soft(c, top - i, z0 - 2, CHAIN);
				b.soft(c, top - 6, z0 - 2, r.nextBoolean() ? HUNG : "barrel[facing=up]");
			}
		} else {
			for (int x = c - 1; x <= c + 1; x++) for (int i = 0; i < 3; i++) b.s(x, y + i, 0, x == c && i < 2 ? "light_blue_stained_glass" : k.log + "[axis=y]");
			b.s(c, y, 1, GLOW);
			for (int z = -1; z < 3; z++) {
				for (int s : new int[] {-1, 1}) {
					String f = s < 0 ? "east" : "west";
					b.s(c + s * 2, y + 2, z, k.roof + "_stairs[facing=" + f + ",half=bottom]");
					b.s(c + s, y + 3, z, k.roof + "_stairs[facing=" + f + ",half=bottom]");
				}
				b.s(c, y + 3, z, k.roofFull);
				b.s(c, y + 4, z, k.roof + "_slab[type=bottom]");
			}
		}
		if (form == 2) tower(b, k, w - 1, d - 1, y + 6);
		if (form == 3) for (int z = 1; z < d - 1; z++) {
			b.s(w + 1, 3, z, k.roof + "_slab[type=bottom]");
			b.s(w, 3, z, k.roof + "_slab[type=top]");
			if (z == 1 || z == d - 2) b.box(w + 1, 1, z, w + 1, 2, z, k.wood + "_fence");
			else b.box(w, 1, z, w, 1 + r.nextInt(2), z, beam + "[axis=x]", k.log + "[axis=x]");
		}
		chimney(b, k, form == 2 ? 1 : w - 2, d - 2, y, top + 1);
		b.s(1, g - 1, 2, HUNG);
		if (!job.isEmpty()) trade(b, k, w, d, job);
		else if (r.nextBoolean()) {
			b.soft(0, 1, -1, "barrel[facing=up]");
			b.soft(1, 1, -1, "composter[level=8]");
		}
	}

	private static void tower(Pen b, Look k, int cx, int cz, int h) {
		for (int y = -2; y <= h; y++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
			int m = Math.abs(x) + Math.abs(z);
			if (m > 3) continue;
			boolean wall = m == 3 || Math.abs(x) == 2 || Math.abs(z) == 2;
			b.s(cx + x, y, cz + z, !wall ? y == h - 1 ? GLOW : "air" : y % 5 == 2 && y > 0 && m == 2 && (x == 2 || z == 2) ? "light_blue_stained_glass" : b.any(k.plinth, k.plinthWear, "deepslate_tiles"));
		}
		spike(b, k, cx, h + 1, cz, 3);
	}

	/** A square pointed roof, two up for one in, with a rod on top. */
	static void spike(Pen b, Look k, int cx, int y, int cz, int r) {
		for (int i = r; i >= 1; i--, y += 2) for (int x = -i; x <= i; x++) for (int z = -i; z <= i; z++) {
			if (Math.max(Math.abs(x), Math.abs(z)) < i) continue;
			String f = z == -i ? "south" : z == i ? "north" : x == -i ? "east" : "west";
			b.s(cx + x, y, cz + z, k.roof + "_stairs[facing=" + f + ",half=bottom]");
			if (i < r) b.s(cx + x, y - 1, cz + z, k.roofFull);
		}
		b.s(cx, y - 1, cz, k.roofFull);
		b.s(cx, y, cz, "deepslate_tile_wall");
		b.s(cx, y + 1, cz, "lightning_rod[facing=up]");
	}

	/** Opens the front and sets out the trade's bench and whatever it leaves lying about. */
	private static void trade(Pen b, Look k, int w, int d, String job) {
		int e = w - 5;
		for (int x = 1; x <= e; x++) {
			b.s(x, 1, 0, k.wood + "_slab[type=top]");
			b.box(x, 2, 0, x, 3, 0, "air");
		}
		for (int x = 0; x <= e + 1; x++) {
			String c = k.cloth;
			b.soft(x, 4, -1, c + "_wool");
			b.s(x, 3, -2, x == 0 || x == e + 1 ? c + "_wool" : c + "_carpet");
			if (x > 0 && x <= e) b.s(x, 3, -2, "air");
		}
		for (int x : new int[] {0, e + 1}) b.box(x, 1, -2, x, 2, -2, k.wood + "_fence");
		b.spot("counter", 1 + e / 2, 1, 1, 180);
		b.spot("customer", 1 + e / 2, 1, -2, 0);
		String bench = switch (job) {
			case "farmer" -> "composter[level=5]";
			case "shepherd" -> "loom[facing=north]";
			case "fletcher" -> "fletching_table";
			case "librarian" -> "lectern[facing=north]";
			case "cartographer" -> "cartography_table";
			case "cleric" -> "brewing_stand";
			case "butcher" -> "smoker[facing=north,lit=true]";
			case "leatherworker" -> "water_cauldron[level=3]";
			case "mason" -> "stonecutter[facing=north]";
			default -> "barrel[facing=up]";
		};
		b.s(w - 2, 1, d - 2, bench);
		b.spot("work", w - 2, 1, d - 3, 0);
		b.spot("job:" + job, w - 2, 1, d - 3, 0);
		// Every other shop has a drinks machine on the street beside its door.
		if ((b.house & 1) == 0) vending(b, w - 2, 1, -1, "north");
		// Its yard is the block past the wall, on the side nobody walks.
		switch (job) {
			case "farmer" -> {
				b.box(w, 1, 1, w, 2, 3, "hay_block[axis=x]");
				b.s(w, 3, 2, "hay_block[axis=z]");
				b.s(w, 1, 4, "pumpkin");
			}
			case "fisherman" -> {
				for (int z = 1; z < 6; z += 2) b.box(w, 1, z, w, 3, z, k.wood + "_fence");
				for (int z = 2; z < 6; z += 2) b.s(w, 2, z, "cobweb");
			}
			case "shepherd" -> b.box(w, 1, 1, w, 2, 4, "white_wool", "gray_wool", "blue_wool");
			case "fletcher" -> {
				b.s(w, 1, 4, "hay_block[axis=y]");
				b.s(w, 2, 4, "target");
				b.box(w, 1, 1, w, 1, 2, k.log + "[axis=z]");
			}
			case "librarian" -> b.box(1, 1, 2, 1, 3, d - 5, "bookshelf", "chiseled_bookshelf[facing=east]");
			case "cartographer" -> {
				b.s(w, 1, 2, "lodestone");
				b.s(w, 1, 3, "barrel[facing=up]");
			}
			case "cleric" -> {
				b.s(w, 1, 2, "amethyst_block");
				b.s(w, 2, 2, "large_amethyst_bud[facing=up]");
				b.s(w, 1, 4, "soul_campfire[facing=north,lit=true]");
			}
			case "butcher" -> {
				b.s(w, 1, 2, k.log + "[axis=y]");
				for (int x = 1; x <= e; x++) b.s(x, 3, 1, CHAIN);
			}
			case "leatherworker" -> {
				for (int z : new int[] {1, 4}) b.box(w, 1, z, w, 3, z, k.wood + "_fence");
				b.box(w, 2, 2, w, 3, 3, "brown_wool", "brown_terracotta");
			}
			case "mason" -> {
				b.box(w, 1, 1, w, 1, 4, "chiseled_tuff", "polished_deepslate", "calcite");
				b.s(w, 2, 2, "polished_tuff");
			}
			default -> {
			}
		}
	}

	// ---- the market ---------------------------------------------------------------------------------------------------

	public static final String[][] GOODS = {{"bread", "hay_block[axis=x]"}, {"meat", "brown_terracotta"}, {"fish", "barrel[facing=up]"}, {"fruit", "melon"}, {"cloth", "blue_wool"}, {"tools", "copper_block"},
			{"books", "bookshelf"}, {"pots", "decorated_pot[facing=north]"}, {"lamps", LAMP}, {"honey", "honeycomb_block"}};

	/** A stall 5 wide and 4 deep. shape 0: cloth on poles, sagging; 1: a cart let down on its shafts; 2: a half-timbered booth. */
	public static void stall(Pen b, Look k, int shape, String good, String stock) {
		int pick = b.rng.nextInt(3), row = shape == 1 ? 2 : 1;
		String c1 = pick == 0 ? k.cloth : pick == 1 ? "gray" : "brown", c2 = c1;
		if (shape == 1) {
			b.box(0, 1, 2, 4, 1, 2, k.wood + "_slab[type=top]");
			b.box(0, 1, 1, 4, 1, 1, k.wood + "_trapdoor[facing=north,half=top,open=false]");
			for (int x : new int[] {0, 4}) b.box(x, 2, 2, x, 3, 2, k.wood + "_fence");
			for (int z : new int[] {1, 2}) for (int x : new int[] {-1, 5}) b.s(x, 1, z, k.wood + "_trapdoor[facing=" + (x < 0 ? "west" : "east") + ",half=bottom,open=true]");
			for (int x = -1; x <= 5; x++) {
				String c = (x & 1) == 0 ? c1 : c2;
				b.s(x, 4, 2, c + "_wool");
				b.s(x, 4, 1, c + "_carpet");
				b.s(x, 4, 3, c + "_carpet");
			}
			b.s(3, 3, 2, HUNG);
		} else if (shape == 2) {
			b.box(0, 1, 3, 4, 2, 3, k.fill2, k.fill);
			b.box(0, 3, 3, 4, 3, 3, "stripped_" + k.log + "[axis=x]");
			for (int x : new int[] {0, 4}) for (int z : new int[] {1, 3}) b.box(x, 1, z, x, 3, z, k.log + "[axis=y]");
			b.box(1, 1, 1, 3, 1, 1, "stripped_" + k.log + "[axis=x]");
			for (int x = -1; x <= 5; x++) {
				b.s(x, 4, 1, k.roof + "_stairs[facing=south,half=bottom]");
				b.s(x, 4, 2, "stripped_" + k.log + "[axis=x]");
				b.s(x, 5, 2, k.roof + "_slab[type=bottom]");
				b.s(x, 4, 3, k.roof + "_stairs[facing=north,half=bottom]");
				if (x >= 0 && x < 5) b.s(x, 3, 0, k.wood + "_trapdoor[facing=north,half=top,open=false]");
			}
			b.s(2, 3, 2, HUNG);
		} else {
			b.box(0, 1, 1, 4, 1, 1, k.wood + "_slab[type=top]");
			for (int x : new int[] {0, 4}) {
				b.box(x, 2, 1, x, 3, 1, k.wood + "_fence");
				b.box(x, 1, 3, x, 4, 3, k.wood + "_fence");
			}
			for (int x = -1; x <= 5; x++) {
				String c = (x & 1) == 0 ? c1 : c2;
				b.s(x, 5, 3, c + "_wool");
				b.s(x, 4, 2, c + "_wool");
				b.s(x, 4, 1, c + "_wool");
				b.s(x, x == -1 || x == 5 ? 3 : 4, 0, x == -1 || x == 5 ? c + "_wool" : c + "_carpet");
			}
			b.s(1, 3, 2, HUNG);
		}
		for (int x = 1; x <= 3; x++) {
			b.s(x, 2, row, stock);
			b.spot("stock:" + good, x, 2, row, 0);
		}
		b.soft(-1, 1, 3, "barrel[facing=up]");
		b.spot("stall:" + good, 2, 1, row + 1, 180);
		b.spot("buyer:" + good, 2, 1, -1, 0);
	}

	/** The market hall, 19 by 9: a roof on timber legs, open all round, with a lit loft and a lantern turret. */
	public static void hall(Pen b, Look k) {
		String beam = "stripped_" + k.log;
		for (int x = 0; x <= 18; x += 6) for (int z : new int[] {0, 8}) {
			b.s(x, 1, z, "polished_deepslate");
			b.box(x, 2, z, x, 5, z, k.log + "[axis=y]");
			if (x > 0) b.s(x - 1, 5, z, k.wood + "_stairs[facing=east,half=top]");
			if (x < 18) b.s(x + 1, 5, z, k.wood + "_stairs[facing=west,half=top]");
			b.s(x, 5, z == 0 ? 1 : 7, k.wood + "_stairs[facing=" + (z == 0 ? "north" : "south") + ",half=top]");
		}
		b.box(0, 6, 0, 18, 6, 8, k.wood + "_planks");
		b.walls(0, 6, 0, 18, 6, 8, beam + "[axis=x]");
		storey(b, k, 0, 0, 18, 8, 7, 2, k.fill2);
		for (int x = 1; x < 17; x += 3) for (int z : new int[] {0, 8}) b.box(x, 7, z, x + 1, 8, z, "light_blue_stained_glass_pane");
		for (int x = 2; x < 18; x += 4) b.s(x, 7, 4, GLOW);
		int top = b.roof(0, 0, 18, 8, 9, false, true, k.roof, k.roofFull, k.fill, k.log + "[axis=y]");
		for (int x : new int[] {3, 9, 15}) {
			b.s(x, 5, 4, CHAIN);
			b.s(x, 4, 4, HUNG);
		}
		// Two drinks machines under the roof, looking out over the market.
		vending(b, 4, 1, 1, "north");
		vending(b, 14, 1, 1, "north");
		b.walls(8, top - 2, 3, 10, top + 1, 5, k.log + "[axis=y]");
		b.box(8, top + 2, 3, 10, top + 3, 5, "light_blue_stained_glass");
		b.box(9, top + 2, 4, 9, top + 3, 4, GLOW);
		for (int x : new int[] {8, 10}) for (int z : new int[] {3, 5}) b.box(x, top + 2, z, x, top + 3, z, k.log + "[axis=y]");
		spike(b, k, 9, top + 4, 4, 2);
	}

	public static void well(Pen b, Look k) {
		b.box(0, -5, 0, 4, 0, 4, "deepslate_bricks");
		b.box(1, -4, 1, 3, 0, 3, "water");
		b.walls(0, 1, 0, 4, 1, 4, "polished_deepslate_wall");
		for (int x : new int[] {0, 4}) for (int z : new int[] {0, 4}) b.box(x, 1, z, x, 4, z, k.log + "[axis=y]");
		spike(b, k, 2, 5, 2, 3);
		b.box(2, 3, 2, 2, 5, 2, CHAIN);
		b.s(2, 2, 2, "cauldron");
		b.spot("well", 2, 1, -1, 0);
		vending(b, -2, 1, 2, "west");
	}
}
