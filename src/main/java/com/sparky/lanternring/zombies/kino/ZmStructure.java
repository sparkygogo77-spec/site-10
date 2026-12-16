package com.sparky.lanternring.zombies.kino;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * 🧟 ZOMBIEPOI: the places grow in the world as real structures ({@code /locate structure lanternring:playhouse},
 * {@code thornhold}, {@code shearline}). One piece covers the whole plan and puts its part of it in each chunk as the chunk is
 * made: the plan's blocks, its ground filled in under the floor line and its air cleared above it. The props (box, machines,
 * guns) are not made with the world: a right click on the start block puts them in and the rounds begin.
 */
public final class ZmStructure extends Structure {
	public static final MapCodec<ZmStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(settingsCodec(i),
			Codec.STRING.fieldOf("place").forGetter(s -> s.place)).apply(i, ZmStructure::new));
	public static final StructureType<ZmStructure> TYPE = () -> CODEC;

	final String place;

	public ZmStructure(StructureSettings settings, String place) {
		super(settings);
		this.place = place;
	}

	public static void register() {
		Registry.register(BuiltInRegistries.STRUCTURE_TYPE, LanternRing.id("zm_place"), TYPE);
		Registry.register(BuiltInRegistries.STRUCTURE_PIECE, LanternRing.id("zm_place"), Piece.TYPE);
	}

	@Override
	public StructureType<?> type() {
		return TYPE;
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		ZmPlan p = ZmPlaces.plan(place);
		ChunkPos c = ctx.chunkPos();
		int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
		// The floor line: the mean ground height over the middle of the place (not its far corners).
		int y = getMeanFirstOccupiedHeight(ctx, x - 24, 48, z - 24, 48);
		BlockPos o = new BlockPos(x, y, z);
		if (y + p.Y1 >= ctx.heightAccessor().getMaxY() || y + p.Y0 <= ctx.heightAccessor().getMinY()) return Optional.empty();
		GenerationStub stub = new GenerationStub(o, b -> b.addPiece(new Piece(place, o)));
		return ctx.isValidBiome(stub) ? Optional.of(stub) : Optional.empty();
	}

	/** Where a place that grew here stands, if {@code at} is in one. */
	public record Site(ZmPlan plan, BlockPos origin) {
	}

	/** The place and its start block if {@code at} is that start block (or right beside it). */
	static Site siteAt(ServerLevel level, BlockPos at) {
		StructureStart s = level.structureManager().getStructureWithPieceAt(at, h -> h.value() instanceof ZmStructure);
		if (s == null || !s.isValid()) return null;
		for (StructurePiece p : s.getPieces()) if (p instanceof Piece q && at.distManhattan(q.origin.below()) <= 2) return new Site(ZmPlaces.plan(q.place), q.origin);
		return null;
	}

	/** The whole place, as one piece. */
	public static final class Piece extends StructurePiece {
		public static final StructurePieceType.ContextlessType TYPE = Piece::new;
		private static final int FLAGS = Block.UPDATE_CLIENTS;
		final String place;
		final BlockPos origin;

		Piece(String place, BlockPos o) {
			super(TYPE, 0, box(ZmPlaces.plan(place), o));
			this.place = place;
			this.origin = o;
		}

		public Piece(CompoundTag tag) {
			super(TYPE, tag);
			this.place = tag.getStringOr("Place", "playhouse");
			this.origin = new BlockPos(tag.getIntOr("OX", 0), tag.getIntOr("OY", 0), tag.getIntOr("OZ", 0));
		}

		static BoundingBox box(ZmPlan p, BlockPos o) {
			return new BoundingBox(o.getX() + p.X0, o.getY() + p.Y0, o.getZ() + p.Z0, o.getX() + p.X1, o.getY() + p.Y1, o.getZ() + p.Z1);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
			tag.putString("Place", place);
			tag.putInt("OX", origin.getX());
			tag.putInt("OY", origin.getY());
			tag.putInt("OZ", origin.getZ());
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator gen, RandomSource random, BoundingBox chunk, ChunkPos pos, BlockPos pivot) {
			ZmPlan p = ZmPlaces.plan(place);
			BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
			int x0 = Math.max(chunk.minX(), origin.getX() + p.X0), x1 = Math.min(chunk.maxX(), origin.getX() + p.X1);
			int z0 = Math.max(chunk.minZ(), origin.getZ() + p.Z0), z1 = Math.min(chunk.maxZ(), origin.getZ() + p.Z1);
			for (int wz = z0; wz <= z1; wz++) for (int wx = x0; wx <= x1; wx++) {
				int px = wx - origin.getX(), pz = wz - origin.getZ();
				for (int py = p.Y0; py <= p.Y1; py++) {
					BlockState s = KinoMap.fill(p, px, py, pz);
					if (s == null) continue;
					int wy = origin.getY() + py;
					if (wy < level.getMinY() || wy > level.getMaxY()) continue;
					level.setBlock(q.set(wx, wy, wz), s, FLAGS);
				}
				// Under the plan, its ground goes on down to the world's (no floating floors over a valley).
				BlockState g = KinoMap.groundOf(p);
				if (g == null) continue;
				for (int wy = origin.getY() + p.Y0 - 1, n = 0; n < 48 && wy > level.getMinY(); wy--, n++) {
					q.set(wx, wy, wz);
					if (!level.getBlockState(q).canBeReplaced()) break;
					level.setBlock(q, g, FLAGS);
				}
			}
		}
	}
}
