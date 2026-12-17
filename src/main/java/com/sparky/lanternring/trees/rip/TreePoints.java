package com.sparky.lanternring.trees.rip;

import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🌳 TREERIP (J, 16 Dec: "a pointed end that is ripped out ... gets a rand sharp point in different forms in the bottom of the
 * ripped tree"): the torn bottom of a ripped trunk, one of five shapes picked at the rip: a spike, a chisel, a split fork, a
 * jagged break with splinters, and a crown of slivers round a spike. Each is a stack of blocks of the trunk's own torn (stripped)
 * wood, smaller as they go down, under the trunk's foot (model space: the trunk's foot is y 0, the point hangs below). The
 * server uses only {@link #tip}: how far the point reaches below the foot; the client draws {@link #boxes}.
 */
public final class TreePoints {
	/** A box: middle (x, y, z) and size (w, h, d), in blocks of a one-block-wide trunk. */
	public record Box(float x, float y, float z, float w, float h, float d) {
	}

	public static final String[] NAMES = {"spike", "chisel", "fork", "jagged", "crown"};

	private static final List<List<Box>> SHAPES = List.of(
			// Spike: a straight taper to a needle.
			List.of(new Box(0, -0.2f, 0, 0.8f, 0.4f, 0.8f), new Box(0, -0.55f, 0, 0.56f, 0.32f, 0.56f), new Box(0, -0.86f, 0, 0.34f, 0.3f, 0.34f),
					new Box(0, -1.11f, 0, 0.16f, 0.22f, 0.16f), new Box(0, -1.28f, 0, 0.06f, 0.14f, 0.06f)),
			// Chisel: flat one way, wide the other, an edge at the bottom.
			List.of(new Box(0, -0.2f, 0, 0.9f, 0.4f, 0.72f), new Box(0.04f, -0.55f, 0, 0.78f, 0.32f, 0.44f), new Box(0.08f, -0.85f, 0, 0.6f, 0.3f, 0.2f),
					new Box(0.1f, -1.06f, 0, 0.36f, 0.14f, 0.08f)),
			// Fork: split in two prongs, one longer.
			List.of(new Box(0, -0.18f, 0, 0.86f, 0.36f, 0.86f), new Box(-0.2f, -0.6f, 0.06f, 0.32f, 0.48f, 0.3f), new Box(0.22f, -0.54f, -0.06f, 0.28f, 0.38f, 0.28f),
					new Box(-0.23f, -0.98f, 0.08f, 0.15f, 0.3f, 0.14f), new Box(0.24f, -0.86f, -0.06f, 0.12f, 0.28f, 0.12f), new Box(-0.24f, -1.18f, 0.09f, 0.06f, 0.12f, 0.06f)),
			// Jagged: broken off to one side, splinters standing out.
			List.of(new Box(0, -0.17f, 0, 0.86f, 0.34f, 0.86f), new Box(0.14f, -0.5f, 0.1f, 0.52f, 0.32f, 0.46f), new Box(0.22f, -0.8f, 0.15f, 0.26f, 0.32f, 0.22f),
					new Box(0.27f, -1.06f, 0.18f, 0.11f, 0.24f, 0.1f), new Box(-0.3f, -0.46f, -0.26f, 0.12f, 0.36f, 0.1f), new Box(0.32f, -0.4f, -0.3f, 0.08f, 0.3f, 0.1f),
					new Box(-0.34f, -0.36f, 0.3f, 0.07f, 0.22f, 0.07f)),
			// Crown: a spike ringed by four slivers.
			List.of(new Box(0, -0.15f, 0, 0.9f, 0.3f, 0.9f), new Box(0, -0.5f, 0, 0.42f, 0.44f, 0.42f), new Box(0, -0.9f, 0, 0.22f, 0.38f, 0.22f),
					new Box(0, -1.17f, 0, 0.09f, 0.2f, 0.09f), new Box(0.36f, -0.44f, 0, 0.1f, 0.32f, 0.1f), new Box(-0.36f, -0.44f, 0, 0.1f, 0.32f, 0.1f),
					new Box(0, -0.44f, 0.36f, 0.1f, 0.32f, 0.1f), new Box(0, -0.44f, -0.36f, 0.1f, 0.32f, 0.1f)));

	private TreePoints() {
	}

	public static int count() {
		return SHAPES.size();
	}

	public static List<Box> boxes(int shape) {
		return SHAPES.get(Math.floorMod(shape, SHAPES.size()));
	}

	/** How far below the trunk's foot the point reaches, for a trunk {@code wide} blocks across. */
	public static float tip(int shape, float wide) {
		float low = 0;
		for (Box b : boxes(shape)) low = Math.min(low, b.y - b.h / 2);
		return -low * wide;
	}

	/** The torn wood the point is made of: the trunk's stripped log (pale inside wood), or the log itself. */
	public static BlockState wood(BlockState log) {
		Block b = log.getBlock();
		Block s = b == Blocks.OAK_LOG ? Blocks.STRIPPED_OAK_LOG
				: b == Blocks.BIRCH_LOG ? Blocks.STRIPPED_BIRCH_LOG
				: b == Blocks.SPRUCE_LOG ? Blocks.STRIPPED_SPRUCE_LOG
				: b == Blocks.JUNGLE_LOG ? Blocks.STRIPPED_JUNGLE_LOG
				: b == Blocks.ACACIA_LOG ? Blocks.STRIPPED_ACACIA_LOG
				: b == Blocks.DARK_OAK_LOG ? Blocks.STRIPPED_DARK_OAK_LOG
				: b == Blocks.MANGROVE_LOG ? Blocks.STRIPPED_MANGROVE_LOG
				: b == Blocks.CHERRY_LOG ? Blocks.STRIPPED_CHERRY_LOG
				: b == Blocks.PALE_OAK_LOG ? Blocks.STRIPPED_PALE_OAK_LOG
				: b;
		return s.defaultBlockState();
	}
}
