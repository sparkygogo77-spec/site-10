package com.sparky.lanternring.nest;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Where nests are: one structure type, two placements (worldgen/structure_set). spider_nest_village uses the village's own
 * spread (spacing 34, separation 8, salt 10387312), so its start is the same chunk as a village's: the nest lies under the
 * village. spider_nest_jungle spreads through jungles on its own. The hall sits about 28 below the surface; the shaft
 * comes up to it.
 */
public final class NestStructure extends Structure {
	public static final MapCodec<NestStructure> CODEC = simpleCodec(NestStructure::new);
	static final int DEPTH = 28;

	public NestStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		if (!NestSettings.WORLDGEN.on()) return Optional.empty();
		ChunkPos c = context.chunkPos();
		int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
		var gen = context.chunkGenerator();
		int top = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
		int surface = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
		if (surface > top + 1 || top < 58) return Optional.empty();   // never under water
		var random = context.random();
		int facing = random.nextInt(4);
		long seed = random.nextLong();
		int y = Math.max(context.heightAccessor().getMinY() + 12, top - DEPTH);
		boolean jungle = gen.getBiomeSource().createUncachedResolver(context.randomState()).getNoiseBiome(x >> 2, y >> 2, z >> 2).is(BiomeTags.IS_JUNGLE);
		// The shaft opens on the surface above its own foot.
		NestPlan probe = new NestPlan(new BlockPos(x, y, z), facing, seed, 20, jungle);
		BlockPos foot = probe.shaftFoot();
		int footTop = gen.getBaseHeight(foot.getX(), foot.getZ(), Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
		NestPlan plan = new NestPlan(new BlockPos(x, y, z), facing, seed, Math.max(6, footTop - y + 1), jungle);
		return Optional.of(new GenerationStub(new BlockPos(x, y, z), b -> b.addPiece(new NestPiece(plan))));
	}

	@Override
	public StructureType<?> type() {
		return Nest.STRUCTURE;
	}
}
