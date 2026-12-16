package com.sparky.lanternring.boneyard;

import com.sparky.lanternring.LanternRing;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Giant dead skeletons: beasts 100-130 blocks long lying half sunk in the land, with a way in through the mouth, a canal up the
 * spine, a pit under the ribs, tunnels, and a vault under the hips where something sleeps on a hoard. /locate structure
 * lanternring:giant_skeleton (anywhere they lie) or lanternring:boneyard_skeleton (the boneyard plains, where they are thick).
 */
public final class GiantSkeletons {
	public static final StructureType<GiantSkeletonStructure> TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, LanternRing.id("giant_skeleton"),
			() -> GiantSkeletonStructure.CODEC);
	public static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, LanternRing.id("giant_skeleton"),
			(StructurePieceType.ContextlessType) SkeletonPiece::new);
	public static final ResourceKey<Structure> GIANT = ResourceKey.create(Registries.STRUCTURE, LanternRing.id("giant_skeleton"));
	public static final ResourceKey<Structure> BONEYARD = ResourceKey.create(Registries.STRUCTURE, LanternRing.id("boneyard_skeleton"));
	public static final ResourceKey<LootTable> SKULL_LOOT = loot("chests/giant_skeleton_skull");
	public static final ResourceKey<LootTable> BELLY_LOOT = loot("chests/giant_skeleton_belly");
	public static final ResourceKey<LootTable> HOARD_LOOT = loot("chests/giant_skeleton_hoard");

	private GiantSkeletons() {
	}

	private static ResourceKey<LootTable> loot(String path) {
		return ResourceKey.create(Registries.LOOT_TABLE, LanternRing.id(path));
	}

	/** Called from ModWorldgen: makes the class load, which registers the two types above. */
	public static void init() {
	}
}
