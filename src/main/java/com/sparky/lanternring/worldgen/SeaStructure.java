package com.sparky.lanternring.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The big finds of the deep seas: too wide for a {@link LandmarkFeature}, so each is a real structure (/locate finds it).
 * A find is drawn once from its own random number into a {@link Plan} by {@link SeaFinds}, then laid down chunk by chunk.
 */
public final class SeaStructure extends Structure {
	public enum Kind implements StringRepresentable {
		/** Half-length, height above and below the start, and how much the floor may differ under it. */
		SUNKEN_SHIP(30, 34, 12, 9), DROWNED_RUINS(26, 22, 10, 9), SEA_GROTTO(30, 10, 34, 14), DROWNED_GATE(34, 40, 12, 99);

		final int reach, up, down, rough;

		Kind(int reach, int up, int down, int rough) {
			this.reach = reach;
			this.up = up;
			this.down = down;
			this.rough = rough;
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public ResourceKey<LootTable> loot() {
			return ResourceKey.create(Registries.LOOT_TABLE, LanternRing.id("chests/" + getSerializedName()));
		}
	}

	public static final MapCodec<SeaStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(settingsCodec(i),
			StringRepresentable.fromEnum(Kind::values).fieldOf("kind").forGetter(s -> s.kind)).apply(i, SeaStructure::new));
	private static final StructureType<SeaStructure> TYPE = () -> CODEC;
	private static final StructurePieceType PIECE = (StructurePieceType.ContextlessType) Piece::new;

	private final Kind kind;

	private SeaStructure(StructureSettings settings, Kind kind) {
		super(settings);
		this.kind = kind;
	}

	static void init() {
		Registry.register(BuiltInRegistries.STRUCTURE_TYPE, LanternRing.id("sea"), TYPE);
		Registry.register(BuiltInRegistries.STRUCTURE_PIECE, LanternRing.id("sea"), PIECE);
	}

	@Override
	public StructureType<?> type() {
		return TYPE;
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
		int x = c.chunkPos().getMiddleBlockX(), z = c.chunkPos().getMiddleBlockZ();
		int low = floor(c, x, z), high = low, bx = x, bz = z;
		int step = kind == Kind.DROWNED_GATE ? 6 : 12, around = kind == Kind.DROWNED_GATE ? 24 : 12;
		for (int a = -around; a <= around; a += step) {
			for (int b = -around; b <= around; b += step) {
				int f = floor(c, x + a, z + b);
				if (f < low) {
					low = f;
					bx = x + a;
					bz = z + b;
				}
				high = Math.max(high, f);
			}
		}
		if (high - low > kind.rough) return Optional.empty();
		int y;
		if (kind == Kind.DROWNED_GATE) {   // only the very bottom will do
			if (low > -41) return Optional.empty();
			x = bx;
			z = bz;
			y = low;
		} else {
			y = kind == Kind.SUNKEN_SHIP ? low : (low + high) / 2;
			if (y > 34) return Optional.empty();   // deep enough to be a dive
			if (kind == Kind.SEA_GROTTO && y < -18) return Optional.empty();   // room for a cave under it
		}
		BlockPos at = new BlockPos(x, y + 1, z);
		long seed = c.random().nextLong();
		return Optional.of(new GenerationStub(at, (StructurePiecesBuilder b) -> b.addPiece(new Piece(kind, at, seed))));
	}

	private static int floor(GenerationContext c, int x, int z) {
		return c.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, c.heightAccessor(), c.randomState());
	}

	/** What goes where, in world blocks. Later puts win. */
	static final class Plan {
		/** How a block takes its place. */
		enum How {
			/** Whatever was there. */ FORCE,
			/** Only in water, air or plants. */ FILL,
			/** As FORCE, and on down to firm ground. */ FOOT,
			/** Only if solid or water: a wall that keeps a cave dry. */ SEAL,
			/** A chest with this find's loot. */ CHEST
		}

		record Put(BlockPos pos, BlockState state, How how) {
		}

		private final Map<Long, Put> puts = new LinkedHashMap<>();
		private final Long2ObjectOpenHashMap<List<Put>> byChunk = new Long2ObjectOpenHashMap<>();

		void put(BlockPos p, BlockState s, How how) {
			puts.remove(p.asLong());
			puts.put(p.asLong(), new Put(p.immutable(), s, how));
		}

		boolean has(BlockPos p) {
			return puts.containsKey(p.asLong());
		}

		Plan done() {
			for (Put p : puts.values()) byChunk.computeIfAbsent(ChunkPos.pack(p.pos.getX() >> 4, p.pos.getZ() >> 4), k -> new ArrayList<>()).add(p);
			puts.clear();
			return this;
		}

		List<Put> in(int cx, int cz) {
			List<Put> l = byChunk.get(ChunkPos.pack(cx, cz));
			return l == null ? List.of() : l;
		}
	}

	/** The last few plans, so a find that covers 16 chunks is drawn once, not 16 times. */
	private static final Map<String, Plan> PLANS = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Plan> eldest) {
			return size() > 12;
		}
	};

	private static Plan plan(Kind kind, BlockPos at, long seed) {
		synchronized (PLANS) {
			return PLANS.computeIfAbsent(kind + " " + at.asLong() + " " + seed, k -> {
				Plan p = new Plan();
				SeaFinds.draw(kind, p, at, RandomSource.create(seed));
				return p.done();
			});
		}
	}

	public static final class Piece extends StructurePiece {
		private final Kind kind;
		private final BlockPos at;
		private final long seed;

		Piece(Kind kind, BlockPos at, long seed) {
			super(PIECE, 0, new BoundingBox(at.getX() - kind.reach, at.getY() - kind.down, at.getZ() - kind.reach,
					at.getX() + kind.reach, at.getY() + kind.up, at.getZ() + kind.reach));
			this.kind = kind;
			this.at = at;
			this.seed = seed;
		}

		Piece(CompoundTag tag) {
			super(PIECE, tag);
			kind = Kind.values()[Math.clamp(tag.getIntOr("Kind", 0), 0, Kind.values().length - 1)];
			at = new BlockPos(tag.getIntOr("AtX", 0), tag.getIntOr("AtY", 0), tag.getIntOr("AtZ", 0));
			seed = tag.getLongOr("Seed", 0);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putInt("Kind", kind.ordinal());
			tag.putInt("AtX", at.getX());
			tag.putInt("AtY", at.getY());
			tag.putInt("AtZ", at.getZ());
			tag.putLong("Seed", seed);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator gen, RandomSource r, BoundingBox box, ChunkPos chunk, BlockPos ref) {
			Plan plan = plan(kind, at, seed);
			for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
				for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
					for (Plan.Put p : plan.in(cx, cz)) if (box.isInside(p.pos)) lay(level, r, p);
				}
			}
		}

		private void lay(WorldGenLevel level, RandomSource r, Plan.Put p) {
			BlockPos pos = p.pos;
			if (level.isOutsideBuildHeight(pos) || pos.getY() < level.getMinY() + 5) return;
			BlockState old = level.getBlockState(pos);
			boolean soft = old.isAir() || old.canBeReplaced();
			switch (p.how) {
				case FILL -> {
					if (soft) set(level, pos, p.state);
				}
				case SEAL -> {
					if (soft || !old.isCollisionShapeFullBlock(level, pos)) set(level, pos, p.state);
				}
				case CHEST -> {
					set(level, pos, p.state);
					RandomizableContainer.setBlockEntityLootTable(level, r, pos, kind.loot());
				}
				case FOOT -> {
					set(level, pos, p.state);
					BlockPos.MutableBlockPos down = pos.mutable().move(0, -1, 0);
					for (int i = 0; i < 24 && down.getY() > level.getMinY() + 5; i++, down.move(0, -1, 0)) {
						BlockState b = level.getBlockState(down);
						if (!b.isAir() && !b.canBeReplaced()) break;
						set(level, down.immutable(), p.state);
					}
				}
				case FORCE -> set(level, pos, p.state);
			}
		}

		private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
			if (s.hasProperty(BlockStateProperties.WATERLOGGED)) s = s.setValue(BlockStateProperties.WATERLOGGED, s.getValue(BlockStateProperties.WATERLOGGED) || level.getFluidState(p).is(Fluids.WATER));
			level.setBlock(p, s, Block.UPDATE_CLIENTS);
			if (s.is(Blocks.WATER)) level.scheduleTick(p, Fluids.WATER, 0);
		}
	}

	static BlockState chest(net.minecraft.core.Direction facing) {
		return Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing);
	}
}
