package com.sparky.lanternring.wound;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/** 🩸 BULLETWOUND: what a block is made of to a bullet, and how much of its push a whole block of it takes (a 1911 round has 0.5). */
public enum BlockKind {
	WOOD(1.6f), STONE(7f), GLASS(0.3f), DIRT(2.6f), SAND(3.4f), METAL(14f), LEAVES(0.1f), CLOTH(0.6f), ICE(1.2f);

	public static final BlockKind[] ALL = values();
	/** Push it takes over one block's thickness. */
	public final float stops;

	BlockKind(float stops) {
		this.stops = stops;
	}

	/** Read off the block's own sounds, so blocks of other mods fall in the right place too. */
	public static BlockKind of(BlockState s) {
		String n = s.getSoundType().getHitSound().location().getPath();
		if (s.is(BlockTags.ICE)) return ICE;
		if (has(n, "glass", "amethyst", "froglight", "shroomlight")) return GLASS;
		if (has(n, "wool", "snow", "moss_carpet", "sponge", "slime", "honey", "cobweb", "sculk")) return CLOTH;
		if (has(n, "leaves", "crop", "vine", "roots", "azalea", "sprouts", "fungus", "petals", "bush", "shrub", "litter", "dripleaf")) return LEAVES;
		if (has(n, "shooting_target", "gun_bench", "wood", "bamboo", "ladder", "scaffolding", "stem", "hanging_sign", "shelf", "creaking")) return WOOD;
		if (has(n, "metal", "iron", "anvil", "copper", "chain", "lantern", "netherite_block", "lodestone", "heavy_core", "spawner", "vault")) return METAL;
		if (has(n, "sandstone", "mud_bricks", "gravel_brick")) return STONE;
		if (has(n, "sand", "gravel", "soul")) return SAND;
		if (has(n, "grass", "dirt", "mud", "moss", "nylium", "wart")) return DIRT;
		return STONE;
	}

	private static boolean has(String n, String... words) {
		for (String w : words) if (n.contains(w)) return true;
		return false;
	}
}
