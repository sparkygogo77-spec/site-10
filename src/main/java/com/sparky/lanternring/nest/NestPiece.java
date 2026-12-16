package com.sparky.lanternring.nest;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** One Brood Queen's nest, drawn into each chunk it crosses from its {@link NestPlan}; its creatures placed where they live. */
public class NestPiece extends StructurePiece {
	private final int ox, oy, oz, facing, shaft;
	private final long seed;
	private final boolean jungle;
	private NestPlan plan;

	public NestPiece(NestPlan plan) {
		super(Nest.PIECE, 0, plan.box());
		this.plan = plan;
		ox = plan.origin.getX();
		oy = plan.origin.getY();
		oz = plan.origin.getZ();
		facing = plan.facing;
		seed = plan.seed;
		shaft = plan.shaft;
		jungle = plan.jungle;
		setOrientation(Direction.NORTH);
	}

	public NestPiece(CompoundTag tag) {
		super(Nest.PIECE, tag);
		ox = tag.getIntOr("ox", 0);
		oy = tag.getIntOr("oy", 0);
		oz = tag.getIntOr("oz", 0);
		facing = tag.getIntOr("facing", 0);
		seed = tag.getLongOr("seed", 0);
		shaft = tag.getIntOr("shaft", 20);
		jungle = tag.getBooleanOr("jungle", false);
	}

	public NestPlan plan() {
		if (plan == null) plan = new NestPlan(new BlockPos(ox, oy, oz), facing, seed, shaft, jungle);
		return plan;
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putInt("ox", ox);
		tag.putInt("oy", oy);
		tag.putInt("oz", oz);
		tag.putInt("facing", facing);
		tag.putLong("seed", seed);
		tag.putInt("shaft", shaft);
		tag.putBoolean("jungle", jungle);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos chunkPos,
			BlockPos pivot) {
		NestPlan p = plan();
		draw(level, p, chunk);
		populate(level, p, chunk);
	}

	/** The hollow, its webs and the silk on its walls, inside {@code area}. */
	static void draw(net.minecraft.world.level.LevelAccessor level, NestPlan p, BoundingBox area) {
		BoundingBox b = p.box();
		int x0 = Math.max(b.minX(), area.minX()), x1 = Math.min(b.maxX(), area.maxX());
		int z0 = Math.max(b.minZ(), area.minZ()), z1 = Math.min(b.maxZ(), area.maxZ());
		int y0 = Math.max(b.minY(), level.getMinY() + 1), y1 = Math.min(b.maxY(), level.getMaxY() - 1);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
			at.set(x, y, z);
			if (p.hollow(x, y, z)) {
				if (!level.getBlockState(at).is(Blocks.BEDROCK)) level.setBlock(at, p.hollowBlock(x, y, z), 2);
			} else {
				BlockState w = p.wallBlock(x, y, z);
				BlockState was = level.getBlockState(at);
				if (w != null && !was.isAir() && was.getFluidState().isEmpty() && !was.is(Blocks.BEDROCK)) level.setBlock(at, w, 2);
			}
		}
	}

	/** The Queen, the sacs and the cocoons whose spots are inside {@code area}. */
	static void populate(ServerLevelAccessor level, NestPlan p, BoundingBox area) {
		long key = p.origin.asLong();
		if (area.isInside(p.queenSpot())) {
			BroodQueen q = spawn(level, Nest.QUEEN, p.queenSpot(), p.facing * 90f + 90);
			if (q != null) q.home(p);
		}
		List<BlockPos> sacs = p.sacs();
		for (int i = 0; i < sacs.size(); i++) {
			if (!area.isInside(sacs.get(i))) continue;
			EggSac s = spawn(level, Nest.SAC, sacs.get(i), 0);
			if (s != null) s.place(key, i / 3, i % 3 == 0);
		}
		for (BlockPos c : p.cocoons()) if (area.isInside(c)) spawn(level, Nest.COCOON, c, (float) (p.hash(c.getX(), 0, c.getZ(), 9) * 360));
	}

	private static <T extends Mob> T spawn(ServerLevelAccessor level, net.minecraft.world.entity.EntityType<T> type, BlockPos pos, float yaw) {
		ServerLevel server = level.getLevel();
		T mob = type.create(server, EntitySpawnReason.STRUCTURE);
		if (mob == null) return null;
		mob.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0);
		mob.setPersistenceRequired();
		level.addFreshEntityWithPassengers(mob);
		return mob;
	}
}
