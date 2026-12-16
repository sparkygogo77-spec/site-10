package com.sparky.lanternring.chips;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 🧱 CHIPFALL item 2: what a block looks like inside, where a round has cut it open. A log is the bare wood of its stripped
 * log (rings across the grain, grain along it), grass and the like are dirt under the top, smooth and polished stone is
 * its rough stone, stone is cobbled, deepslate cobbled deepslate. Anything else shows its own faces (a shade darker).
 */
public final class Inside {
	private static final Map<BlockState, BlockState> SEEN = new ConcurrentHashMap<>();

	private Inside() {
	}

	/** The block whose faces a cut face of {@code real} wears; {@code real} itself when there is none better. */
	public static BlockState of(BlockState real) {
		return SEEN.computeIfAbsent(real, Inside::find);
	}

	/** Is the inside its own block (so it is drawn as it is, not darker)? */
	public static boolean own(BlockState real) {
		return of(real) != real;
	}

	private static BlockState find(BlockState real) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(real.getBlock());
		String ns = id.getNamespace(), path = id.getPath();
		Block to = null;
		if (!path.startsWith("stripped_") && (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem") || path.endsWith("_hyphae")))
			to = block(ns, "stripped_" + path);
		else if (path.equals("grass_block") || path.equals("podzol") || path.equals("mycelium") || path.equals("dirt_path")) to = Blocks.DIRT;
		else if (path.equals("crimson_nylium") || path.equals("warped_nylium")) to = Blocks.NETHERRACK;
		else if (path.equals("stone")) to = Blocks.COBBLESTONE;
		else if (path.equals("deepslate")) to = Blocks.COBBLED_DEEPSLATE;
		else if (path.equals("smooth_stone")) to = Blocks.STONE;
		else if (path.startsWith("polished_")) to = block(ns, path.substring("polished_".length()));
		else if (path.startsWith("smooth_")) to = block(ns, path.substring("smooth_".length()));
		else if (path.equals("stone_bricks") || path.equals("cracked_stone_bricks")) to = Blocks.COBBLESTONE;
		else if (path.equals("deepslate_bricks") || path.equals("deepslate_tiles")) to = Blocks.COBBLED_DEEPSLATE;
		if (to == null || to == Blocks.AIR) return real;
		BlockState out = to.defaultBlockState();
		// A stripped log lies the same way as the log.
		if (real.hasProperty(BlockStateProperties.AXIS) && out.hasProperty(BlockStateProperties.AXIS))
			out = out.setValue(BlockStateProperties.AXIS, real.getValue(BlockStateProperties.AXIS));
		return out;
	}

	private static Block block(String ns, String path) {
		Identifier id = Identifier.fromNamespaceAndPath(ns, path);
		return BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.getValue(id) : null;
	}
}
