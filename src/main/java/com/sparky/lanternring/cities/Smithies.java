package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.Builds.Look;
import com.sparky.lanternring.cities.Plot.Pen;

/** Three smithies with three outlines. Which smith works in which is chance: the building never tells how good he is. */
public final class Smithies {
	private static final String CHAIN = Builds.CHAIN, HUNG = Builds.HUNG;

	private Smithies() {
	}

	/** {width, depth} of each kind. */
	public static int[] size(int kind) {
		return kind == 0 ? new int[] {9, 8} : kind == 1 ? new int[] {15, 11} : new int[] {13, 13};
	}

	public static void build(Pen b, Look k, int kind) {
		b.spot("job:smith", 1, 1, 1, 0);
		if (kind == 0) leanTo(b, k);
		else if (kind == 1) yard(b, k);
		else sunk(b);
	}

	/** A rough stack, one fire, half a roof, and scrap everywhere. */
	private static void leanTo(Pen b, Look k) {
		b.box(0, -4, 0, 8, 0, 7, "cobbled_deepslate", "gravel", "coarse_dirt", "packed_mud");
		b.air(0, 1, 0, 8, 8, 7);
		b.box(0, 1, 7, 8, 3, 7, "cobbled_deepslate", k.plinthWear(), "tuff");
		b.box(0, 1, 5, 0, 2, 6, "cobbled_deepslate", "tuff");
		// The stack is wide at the fire and steps in, a little out of true.
		b.box(5, 1, 5, 8, 3, 7, "cobbled_deepslate", "mud_bricks", "tuff");
		b.box(6, 4, 5, 8, 6, 7, "mud_bricks", "cobbled_deepslate", "packed_mud");
		b.box(6, 7, 6, 7, 9, 7, "mud_bricks", "packed_mud");
		b.s(6, 10, 6, "mud_brick_wall");
		b.s(7, 10, 7, "campfire[facing=north,lit=true]");
		b.box(6, 1, 5, 7, 1, 5, "magma_block");
		b.box(6, 2, 5, 7, 2, 5, "air");
		b.s(6, 2, 6, "blast_furnace[facing=north,lit=true]");
		b.s(7, 2, 6, "magma_block");
		b.box(0, 1, 1, 0, 3, 1, k.log() + "[axis=y]");
		b.box(4, 1, 1, 4, 3, 1, k.log() + "[axis=y]");
		for (int z = 0; z <= 6; z++) for (int x = -1; x <= 5; x++) {
			if (x == 2 && z < 2 || x == -1 && z == 4) continue;
			b.s(x, 4 + z / 2, z, k.wood() + ((z & 1) == 0 ? "_slab[type=bottom]" : "_slab[type=top]"));
		}
		b.s(3, 1, 3, "stripped_" + k.log() + "[axis=y]");
		b.s(3, 2, 3, "chipped_anvil[facing=east]");
		b.spot("work", 4, 1, 3, 90);
		b.s(1, 1, 5, "water_cauldron[level=2]");
		b.s(1, 1, 6, "barrel[facing=up]");
		b.s(2, 1, 6, "iron_bars");
		b.s(3, 1, 6, "raw_iron_block");
		b.s(8, 1, 3, "coal_block");
		b.s(8, 1, 2, "weathered_cut_copper_stairs[facing=west,half=bottom]");
		b.s(7, 1, 3, "cobbled_deepslate_slab[type=bottom]");
		b.s(0, 1, 3, "grindstone[face=floor,facing=east]");
		b.s(2, 4, 2, HUNG);
		b.box(1, 1, 0, 3, 1, 0, k.wood() + "_slab[type=top]");
		b.spot("counter", 2, 1, 1, 180);
		b.spot("customer", 2, 1, -2, 0);
		b.bed(1, 1, 3, "brown");
	}

	/** A hall on stone piers open to the yard, two hearths round one great stack, a trough along the front and a crane over it. */
	private static void yard(Pen b, Look k) {
		String black = "polished_blackstone_bricks", crack = "cracked_polished_blackstone_bricks", beam = "stripped_" + k.log();
		b.box(-1, -4, -4, 15, 0, 11, k.plinth(), k.plinthWear(), "polished_deepslate");
		b.air(0, 1, -4, 14, 10, 10);
		b.box(1, 0, 1, 9, 0, 9, "polished_deepslate", "cracked_deepslate_tiles", "deepslate_tiles");
		b.box(0, 1, 10, 14, 6, 10, k.plinth(), k.plinthWear(), "cobbled_deepslate");
		b.box(0, 1, 4, 0, 6, 10, k.plinth(), k.plinthWear());
		for (int x : new int[] {0, 5, 10}) {
			b.box(x, 1, 0, x, 6, 0, k.plinth(), k.plinthWear());
			b.s(x, 1, -1, "deepslate_brick_stairs[facing=south,half=bottom]");
		}
		for (int x : new int[] {1, 4, 6, 9}) b.s(x, 6, 0, "deepslate_brick_stairs[facing=" + (x == 1 || x == 6 ? "west" : "east") + ",half=top]");
		b.box(0, 7, 0, 14, 7, 0, beam + "[axis=x]");
		b.box(0, 7, 10, 14, 7, 10, beam + "[axis=x]");
		// The store, a closed bay beside the hall with a bed over it.
		b.walls(10, 1, 2, 14, 7, 10, k.plinth(), k.plinthWear());
		b.box(11, 0, 3, 13, 0, 9, k.wood() + "_planks");
		b.box(11, 4, 3, 13, 4, 9, k.wood() + "_planks");
		b.door(12, 1, 2, k.wood(), "south");
		b.spot("door", 12, 1, 0, 180);
		Builds.window(b, k, 12, 5, 2, 1, 2, true);
		b.box(11, 1, 9, 13, 2, 9, "barrel[facing=north]", "iron_block", "copper_block");
		for (int i = 1; i <= 3; i++) b.s(13, i, 4, "ladder[facing=west]");
		b.s(13, 4, 4, k.wood() + "_trapdoor[facing=west,half=top,open=true]");
		b.spot("ladder", 12, 5, 4, 270);
		b.bed(11, 5, 7, k.cloth());
		b.s(13, 5, 8, Builds.LAMP);
		int top = b.roof(0, 0, 14, 10, 8, false, true, k.roof(), k.roofFull(), k.fill(), k.log() + "[axis=y]");
		// A louvre along the ridge lets the heat out and the firelight show.
		for (int x = 8; x <= 13; x++) {
			b.box(x, top - 1, 4, x, top + 1, 6, "air");
			b.s(x, top, 5, x % 2 == 0 ? "magma_block" : "shroomlight");
			b.s(x, top - 1, 5, k.wood() + "_planks");
			for (int z : new int[] {4, 6}) b.box(x, top - 1, z, x, top + 1, z, x == 8 || x == 13 ? k.log() + "[axis=y]" : k.wood() + "_trapdoor[facing=" + (z == 4 ? "north" : "south") + ",half=bottom,open=true]");
			b.s(x, top + 2, 4, k.roof() + "_stairs[facing=south,half=bottom]");
			b.s(x, top + 2, 6, k.roof() + "_stairs[facing=north,half=bottom]");
			b.s(x, top + 2, 5, k.roofFull());
			b.s(x, top + 3, 5, k.roof() + "_slab[type=bottom]");
		}
		for (int y = 1; y <= 7; y += 2) for (int x : new int[] {0, 14}) b.s(x, y, 10, "polished_tuff");
		// Two hearths round the stack that goes up through the roof.
		b.box(3, 1, 7, 7, 1, 9, black, crack);
		b.box(3, 2, 8, 7, 3, 9, black, crack);
		b.box(3, 4, 7, 7, 4, 9, black);
		b.box(4, 5, 7, 6, 21, 9, black, crack, "deepslate_bricks");
		b.walls(3, 20, 6, 7, 20, 10, "polished_blackstone_brick_slab[type=top]");
		b.s(5, 22, 8, "campfire[facing=north,lit=true,signal_fire=true]");
		for (int x : new int[] {4, 6}) for (int z : new int[] {7, 9}) b.s(x, 22, z, "polished_blackstone_brick_wall");
		b.box(3, 1, 7, 4, 1, 7, "magma_block");
		b.box(6, 1, 7, 7, 1, 7, "magma_block");
		b.s(3, 2, 8, "blast_furnace[facing=north,lit=true]");
		b.s(7, 2, 8, "blast_furnace[facing=north,lit=true]");
		b.s(8, 1, 8, "coal_block");
		b.box(8, 1, 9, 8, 2, 9, "coal_block");
		b.s(4, 1, 4, "polished_blackstone");
		b.s(4, 2, 4, "anvil[facing=east]");
		b.s(7, 1, 4, "smithing_table");
		b.spot("work", 5, 1, 4, 90);
		b.spot("work", 7, 1, 5, 180);
		b.s(1, 1, 5, "grindstone[face=floor,facing=east]");
		b.s(1, 1, 8, "water_cauldron[level=3]");
		for (int x : new int[] {2, 8}) {
			b.box(x, 6, 4, x, 9, 4, CHAIN);
			b.s(x, 5, 4, HUNG);
		}
		// The trough, and a crane with a lump of iron over it.
		b.box(1, 1, -3, 4, 1, -1, "polished_blackstone_brick_wall");
		b.box(2, 1, -2, 3, 1, -2, "water");
		b.box(13, 1, -3, 13, 7, -3, k.log() + "[axis=y]");
		b.box(8, 8, -3, 14, 8, -3, beam + "[axis=x]");
		b.s(12, 7, -3, k.wood() + "_stairs[facing=east,half=top]");
		b.box(8, 4, -3, 8, 7, -3, CHAIN);
		b.s(8, 3, -3, "raw_iron_block");
		b.box(6, 1, 1, 9, 1, 1, "smooth_stone_slab[type=top]");
		b.spot("counter", 8, 1, 2, 180);
		b.spot("customer", 7, 1, -1, 0);
	}

	/** Quiet from the street: a low black block and a slit of light. Inside, steps go down to a ring of fire round one anvil. */
	private static void sunk(Pen b) {
		String w = "polished_blackstone_bricks", wear = "cracked_polished_blackstone_bricks", t = "deepslate_tiles";
		int[][] posts = {{4, 4}, {8, 4}, {4, 8}, {8, 8}};
		b.box(-1, -8, -1, 13, 0, 13, "deepslate_bricks", "cracked_deepslate_bricks");
		b.air(1, 1, 1, 11, 9, 11);
		for (int y = 1; y <= 5; y++) b.walls(0, y, 0, 12, y, 12, w, wear);
		for (int i = 0; i <= 12; i++) {
			b.s(i, 6, 0, "polished_blackstone_brick_stairs[facing=south,half=bottom]");
			b.s(i, 6, 12, "polished_blackstone_brick_stairs[facing=north,half=bottom]");
			b.s(0, 6, i, "polished_blackstone_brick_stairs[facing=east,half=bottom]");
			b.s(12, 6, i, "polished_blackstone_brick_stairs[facing=west,half=bottom]");
		}
		for (int y = 6; y <= 8; y++) b.walls(1, y, 1, 11, y, 11, t, "cracked_deepslate_tiles");
		for (int r = 0; r <= 3; r++) {
			int y = 9 + r;
			for (int i = 1 + r; i <= 11 - r; i++) {
				b.s(i, y, 1 + r, "deepslate_tile_stairs[facing=south,half=bottom]");
				b.s(i, y, 11 - r, "deepslate_tile_stairs[facing=north,half=bottom]");
				if (i > 1 + r && i < 11 - r) {
					b.s(1 + r, y, i, "deepslate_tile_stairs[facing=east,half=bottom]");
					b.s(11 - r, y, i, "deepslate_tile_stairs[facing=west,half=bottom]");
				}
			}
		}
		// The throat over the fire, open to the sky.
		b.walls(4, 12, 4, 8, 17, 8, w, wear, "gilded_blackstone");
		b.air(5, 9, 5, 7, 19, 7);
		b.walls(4, 18, 4, 8, 18, 8, "polished_blackstone_brick_slab[type=bottom]");
		// Fins that carry the throat, and the fire showing through slots in it: light from inside something black.
		for (int i = 0; i < 4; i++) {
			int y = 9 + i * 2;
			b.box(6, 6, i, 6, y, i, "polished_blackstone");
			b.box(6, 6, 12 - i, 6, y, 12 - i, "polished_blackstone");
			b.box(i, 6, 6, i, y, 6, "polished_blackstone");
			b.box(12 - i, 6, 6, 12 - i, y, 6, "polished_blackstone");
		}
		for (int y = 13; y <= 16; y++) for (int s : new int[] {4, 8}) for (int c : new int[] {5, 7}) {
			b.s(c, y, s, y == 13 ? "magma_block" : "orange_stained_glass");
			b.s(s, y, c, y == 13 ? "magma_block" : "orange_stained_glass");
		}
		b.box(5, 12, 5, 7, 12, 7, "iron_bars");
		b.walls(5, 13, 5, 7, 13, 7, "shroomlight");
		for (int[] c : posts) b.box(c[0], 18, c[1], c[0], 20, c[1], "polished_blackstone_brick_wall");
		for (int y = 2; y <= 4; y++) {
			b.s(0, y, 6, "orange_stained_glass");
			b.s(12, y, 6, "orange_stained_glass");
		}
		b.box(5, 1, -1, 5, 4, -1, w);
		b.box(7, 1, -1, 7, 4, -1, w);
		b.box(5, 5, -1, 7, 5, -1, "polished_blackstone_brick_slab[type=bottom]");
		b.door(6, 1, 0, "dark_oak", "south");
		b.s(6, 4, -1, "polished_blackstone_brick_stairs[facing=south,half=top]");
		b.spot("door", 6, 1, -2, 180);
		// A gallery at street level round the pit, and one flight down to the floor four below.
		b.walls(1, 0, 1, 11, 0, 11, "polished_deepslate", t);
		b.walls(2, 0, 2, 10, 0, 10, "polished_deepslate", t);
		b.air(3, -3, 3, 9, 0, 9);
		b.box(3, -4, 3, 9, -4, 9, t, "polished_deepslate");
		b.walls(3, -4, 3, 9, -4, 9, "lava");
		b.walls(3, -3, 3, 9, -3, 9, "iron_bars");
		for (int i = 0; i < 4; i++) {
			for (int y = -4; y < -i; y++) b.s(6, y, 3 + i, "deepslate_bricks");
			b.s(6, -i, 3 + i, "deepslate_brick_stairs[facing=north,half=bottom]");
		}
		b.s(6, -3, 8, "crying_obsidian");
		b.s(6, -2, 8, "anvil[facing=north]");
		b.spot("work", 7, -3, 8, 90);
		for (int[] c : posts) {
			b.box(c[0], -3, c[1], c[0], 11, c[1], "polished_basalt[axis=y]");
			b.s(c[0], 0, c[1], "chiseled_polished_blackstone");
		}
		b.box(6, 4, 7, 6, 17, 7, CHAIN);
		b.s(6, 18, 7, "polished_blackstone_brick_slab[type=bottom]");
		b.s(6, 3, 7, HUNG);
		// On the gallery: what he needs and no more.
		b.s(1, 1, 5, "smithing_table");
		b.s(1, 1, 7, "grindstone[face=floor,facing=east]");
		b.s(1, 1, 9, "water_cauldron[level=3]");
		b.s(11, 1, 5, "blast_furnace[facing=west,lit=true]");
		b.s(11, 1, 6, "lodestone");
		b.bed(11, 1, 9, "gray");
		b.box(8, 1, 1, 8, 1, 2, "polished_blackstone_slab[type=top]");
		b.spot("counter", 9, 1, 2, 90);
		b.spot("customer", 7, 1, 2, 270);
	}
}
