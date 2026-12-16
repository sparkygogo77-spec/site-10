package com.sparky.lanternring.boneyard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;

/** One giant skeleton. It keeps only what it was made from (where, which way, how big, the land under it) and redraws its plan. */
public final class SkeletonPiece extends StructurePiece {
	private final int cx, cz, gx0, gz0, step, n;
	private final long seed;
	private final float yaw, scale;
	private final int[] heights;
	private SkeletonPlan plan;

	SkeletonPiece(int cx, int cz, long seed, float yaw, float scale, int gx0, int gz0, int step, int n, int[] heights) {
		super(GiantSkeletons.PIECE, 0, new BoundingBox(cx, 0, cz, cx, 0, cz));
		this.cx = cx;
		this.cz = cz;
		this.seed = seed;
		this.yaw = yaw;
		this.scale = scale;
		this.gx0 = gx0;
		this.gz0 = gz0;
		this.step = step;
		this.n = n;
		this.heights = heights;
		boundingBox = plan().box();
		setOrientation(Direction.NORTH);
	}

	/** A skeleton on level ground at height y (tests, and /place-like tools): its land read as flat. */
	public static SkeletonPiece onFlatGround(int cx, int cz, int y, long seed, float yaw, float scale) {
		int n = GiantSkeletonStructure.N, step = GiantSkeletonStructure.STEP;
		int[] heights = new int[n * n];
		java.util.Arrays.fill(heights, y);
		return new SkeletonPiece(cx, cz, seed, yaw, scale, cx - step * (n - 1) / 2, cz - step * (n - 1) / 2, step, n, heights);
	}

	/** Draws the whole skeleton into a loaded level, chunk by chunk, the way world generation does. */
	public void placeAll(net.minecraft.server.level.ServerLevel level) {
		BoundingBox b = getBoundingBox();
		for (int cx = b.minX() >> 4; cx <= b.maxX() >> 4; cx++) for (int cz = b.minZ() >> 4; cz <= b.maxZ() >> 4; cz++) {
			ChunkPos c = new ChunkPos(cx, cz);
			BoundingBox chunk = new BoundingBox(c.getMinBlockX(), level.getMinY(), c.getMinBlockZ(), c.getMaxBlockX(), level.getMaxY(), c.getMaxBlockZ());
			postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(seed ^ ((long) c.x() << 32 | c.z() & 0xffffffffL)), chunk, c, BlockPos.ZERO);
		}
	}

	public SkeletonPiece(CompoundTag tag) {
		super(GiantSkeletons.PIECE, tag);
		cx = tag.getIntOr("cx", 0);
		cz = tag.getIntOr("cz", 0);
		seed = tag.getLongOr("seed", 0);
		yaw = tag.getFloatOr("yaw", 0);
		scale = tag.getFloatOr("scale", 1);
		gx0 = tag.getIntOr("gx0", 0);
		gz0 = tag.getIntOr("gz0", 0);
		step = tag.getIntOr("step", 12);
		n = tag.getIntOr("n", 2);
		heights = tag.getIntArray("heights").orElse(new int[n * n]);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putInt("cx", cx);
		tag.putInt("cz", cz);
		tag.putLong("seed", seed);
		tag.putFloat("yaw", yaw);
		tag.putFloat("scale", scale);
		tag.putInt("gx0", gx0);
		tag.putInt("gz0", gz0);
		tag.putInt("step", step);
		tag.putInt("n", n);
		tag.putIntArray("heights", heights);
	}

	/** A camera: where to stand and which way to look (Minecraft yaw and pitch). */
	public record View(double x, double y, double z, float yaw, float pitch) {
	}

	/**
	 * Places to stand for a picture or a test walk: outside (the whole beast from the side, high), hall (under the ribs),
	 * mouth (in front of the teeth), skull (inside it), canal (inside the spine over the ribs), vault (by the hoard),
	 * pit (the belly pit floor), vaultFloor (a point on the vault floor), pitTop (the top of the pit's ramp).
	 */
	public View view(String what) {
		SkeletonPlan p = plan();
		double[] from, to;
		switch (what) {
			case "outside" -> {
				from = p.at(4, -78, 42);
				to = p.at(4, 0, 6);
			}
			case "hall" -> {
				from = p.here(-8, 9.5, 0);
				to = p.at(18, -2, 10);
			}
			case "mouth" -> {
				from = p.here(84, 3, 0);
				to = p.at(55, 0, 4);
			}
			case "skull" -> {
				from = p.at(44, 0, 0);
				to = p.at(60, 0, 3);
			}
			case "canal" -> {
				from = p.spine(14, -0.8);
				to = p.spine(-6, -0.8);
			}
			case "vault" -> {
				from = p.at(-9, -3, -18.6);
				to = p.at(-18, 0, -17);
			}
			case "pit" -> {
				from = p.at(12, 3, -7.6);
				to = p.at(-6, 0, -6);
			}
			case "vaultFloor" -> {
				from = p.at(-11.5, 2, -18.6);
				to = p.at(-18, 0, -18.6);
			}
			default -> {   // pitTop
				from = p.here(-15, 6.5, 0);
				to = p.at(-6, 0, -7);
			}
		}
		double dx = to[0] - from[0], dy = to[1] - from[1], dz = to[2] - from[2];
		float yaw = (float) Math.toDegrees(-Math.atan2(dx, dz)), pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)));
		return new View(from[0], from[1], from[2], yaw, pitch);
	}

	/** A point on the line of the spine, {@code u} along the body (skull end high): for tests and pictures. */
	public double[] spine(double u) {
		return plan().spine(u, 0);
	}

	SkeletonPlan plan() {
		if (plan == null) plan = new SkeletonPlan(cx, cz, seed, yaw, scale, gx0, gz0, step, n, heights);
		return plan;
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos chunkPos,
			BlockPos pivot) {
		SkeletonPlan p = plan();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (SkeletonPlan.Op o : p.ops) {
			if (o.kind == SkeletonPlan.POINT || !o.touches(chunk)) continue;
			int x0 = Math.max(o.x0, chunk.minX()), x1 = Math.min(o.x1, chunk.maxX()), z0 = Math.max(o.z0, chunk.minZ()), z1 = Math.min(o.z1, chunk.maxZ());
			int y0 = Math.max(o.y0, level.getMinY() + 1), y1 = Math.min(o.y1, level.getMaxY() - 1);
			BlockState grain = o.kind == SkeletonPlan.BONE ? Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, o.axis()) : null;
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
				if (!o.inside(x, y, z)) continue;
				at.set(x, y, z);
				switch (o.kind) {
					case SkeletonPlan.BONE -> level.setBlock(at, weathered(p, grain, x, y, z), 2);
					case SkeletonPlan.AIR -> {
						if (!level.getBlockState(at).is(Blocks.BEDROCK)) level.setBlock(at, Blocks.CAVE_AIR.defaultBlockState(), 2);
					}
					case SkeletonPlan.HOARD -> level.setBlock(at, hoard(p, x, y, z), 2);
					default -> {
					}
				}
			}
		}
		for (SkeletonPlan.Op o : p.ops) {
			if (o.kind != SkeletonPlan.POINT) continue;
			BlockPos pos = o.at();
			if (!chunk.isInside(pos)) continue;
			point(level, chunk, random, p, o.what, pos);
		}
	}

	/** Old bone: mostly bone block along its grain, some chalky, some stained where it lay in the earth. */
	private static BlockState weathered(SkeletonPlan p, BlockState grain, int x, int y, int z) {
		double k = SkeletonPlan.hash(p.seed, x, y, z);
		if (k < 0.07) return Blocks.CALCITE.defaultBlockState();
		if (k < 0.095) return Blocks.DRIPSTONE_BLOCK.defaultBlockState();
		if (k < 0.11 && y < p.ground(x, z) + 1.5) return Blocks.MOSS_BLOCK.defaultBlockState();
		return grain;
	}

	private static BlockState hoard(SkeletonPlan p, int x, int y, int z) {
		double k = SkeletonPlan.hash(p.seed ^ 77, x, y, z);
		if (k < 0.34) return Blocks.GOLD_BLOCK.defaultBlockState();
		if (k < 0.58) return Blocks.RAW_GOLD_BLOCK.defaultBlockState();
		if (k < 0.70) return Blocks.GILDED_BLACKSTONE.defaultBlockState();
		if (k < 0.74) return Blocks.EMERALD_BLOCK.defaultBlockState();
		if (k < 0.76) return Blocks.DIAMOND_BLOCK.defaultBlockState();
		return Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, k < 0.88 ? Direction.Axis.X : Direction.Axis.Z);
	}

	private void point(WorldGenLevel level, BoundingBox chunk, RandomSource random, SkeletonPlan p, int what, BlockPos pos) {
		double k = SkeletonPlan.hash(p.seed ^ 5, pos.getX(), pos.getY(), pos.getZ());
		switch (what) {
			case SkeletonPlan.CHEST_SKULL -> chest(level, chunk, random, pos, GiantSkeletons.SKULL_LOOT);
			case SkeletonPlan.CHEST_BELLY -> chest(level, chunk, random, pos, GiantSkeletons.BELLY_LOOT);
			case SkeletonPlan.CHEST_HOARD -> chest(level, chunk, random, pos, GiantSkeletons.HOARD_LOOT);
			case SkeletonPlan.SKULL -> {
				if (open(level, pos)) level.setBlock(pos, Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, (int) (k * 16)), 2);
			}
			case SkeletonPlan.WEB -> {
				if (open(level, pos)) level.setBlock(pos, Blocks.COBWEB.defaultBlockState(), 2);
			}
			case SkeletonPlan.CANDLE -> {
				if (open(level, pos) && !level.getBlockState(pos.below()).isAir())
					level.setBlock(pos, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + (int) (k * 4)).setValue(CandleBlock.LIT, true), 2);
			}
			case SkeletonPlan.SOUL_LANTERN -> {
				if (open(level, pos)) level.setBlock(pos, Blocks.SOUL_LANTERN.defaultBlockState(), 2);
			}
			case SkeletonPlan.BONE_PILE -> {
				for (int i = 0; i < 4; i++) {
					BlockPos b = pos.offset(i & 1, 0, i >> 1);
					double q = SkeletonPlan.hash(p.seed ^ 9, b.getX(), b.getY(), b.getZ());
					if (q < 0.7 && chunk.isInside(b) && open(level, b))
						level.setBlock(b, Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, q < 0.35 ? Direction.Axis.X : Direction.Axis.Z), 2);
				}
			}
			case SkeletonPlan.COARSE -> {
				BlockPos b = pos.below();
				if (!level.getBlockState(b).isAir()) level.setBlock(b, k < 0.5 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.ROOTED_DIRT.defaultBlockState(), 2);
			}
			default -> spawn(level, what, pos);
		}
	}

	private static boolean open(WorldGenLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return s.isAir() || s.canBeReplaced();
	}

	private void chest(WorldGenLevel level, BoundingBox chunk, RandomSource random, BlockPos pos, ResourceKey<LootTable> loot) {
		if (!level.getBlockState(pos.below()).isSolid()) level.setBlock(pos.below(), Blocks.BONE_BLOCK.defaultBlockState(), 2);
		createChest(level, chunk, random, pos, loot, null);
	}

	private static void spawn(WorldGenLevel level, int what, BlockPos pos) {
		var type = SkeletonPlan.mob(what);
		if (!(type.create(level.getLevel(), EntitySpawnReason.STRUCTURE) instanceof Mob mob)) return;
		mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, (float) (SkeletonPlan.hash(pos.asLong(), 1, 2, 3) * 360), 0);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
		mob.setPersistenceRequired();
		if (mob instanceof OssuaryLurker lurker) lurker.hide();
		if (mob instanceof MarrowHoarder hoarder) hoarder.sleepOn(pos.below());
		level.addFreshEntityWithPassengers(mob);
	}
}
