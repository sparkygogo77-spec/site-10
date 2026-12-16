package com.sparky.lanternring.boneyard;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Where a giant skeleton can lie: dry land, not too steep (it would hang in the air), and never in water. The land under the
 * whole body is read once here, so every chunk later draws it on the same ground.
 */
public final class GiantSkeletonStructure extends Structure {
	public static final MapCodec<GiantSkeletonStructure> CODEC = simpleCodec(GiantSkeletonStructure::new);
	/** Land is read every 12 blocks over 156 x 156, centred on the start. */
	static final int STEP = 12, N = 14;

	public GiantSkeletonStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		ChunkPos c = context.chunkPos();
		int cx = c.getMiddleBlockX(), cz = c.getMiddleBlockZ();
		int gx0 = cx - STEP * (N - 1) / 2, gz0 = cz - STEP * (N - 1) / 2;
		int[] heights = new int[N * N];
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, wet = 0;
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
			int x = gx0 + i * STEP, z = gz0 + j * STEP;
			int top = context.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
			int floor = context.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
			heights[i * N + j] = floor;
			boolean core = Math.abs(i - (N - 1) / 2.0) < 4 && Math.abs(j - (N - 1) / 2.0) < 4;
			if (top > floor) wet += core ? 3 : 1;
			if (core) {
				low = Math.min(low, floor);
				high = Math.max(high, floor);
			}
		}
		if (wet > 10 || high - low > 26) return Optional.empty();
		var random = context.random();
		long seed = random.nextLong();
		float yaw = (float) (random.nextDouble() * Math.PI * 2);
		float scale = 0.85f + random.nextFloat() * 0.3f;
		int y = heights[(N / 2) * N + N / 2];
		SkeletonPiece piece = new SkeletonPiece(cx, cz, seed, yaw, scale, gx0, gz0, STEP, N, heights);
		return Optional.of(new GenerationStub(new BlockPos(cx, y, cz), b -> b.addPiece(piece)));
	}

	@Override
	public StructureType<?> type() {
		return GiantSkeletons.TYPE;
	}
}
