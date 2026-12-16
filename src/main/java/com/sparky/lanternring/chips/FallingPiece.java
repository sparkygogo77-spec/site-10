package com.sparky.lanternring.chips;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.ChipGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL item 3: a block, or a piece of a cut block, that hangs on nothing any more. It falls as the game's falling sand
 * does (its shape the cuboids left of it, drawn with the real block's own faces), lands on what is under it, and is put back
 * there as a block: a piece sits on its own bottom, so nothing floats inside its cell. A heavy one hurts what it lands on.
 * Nowhere to go (a full spot), it breaks up where it lands. Every player sees the same: the server moves it.
 */
public class FallingPiece extends Entity {
	private static final EntityDataAccessor<BlockState> STATE = SynchedEntityData.defineId(FallingPiece.class, EntityDataSerializers.BLOCK_STATE);
	/** What is left of the block ({@link ChipGrid#text}: "" for a whole one). */
	private static final EntityDataAccessor<String> GRID = SynchedEntityData.defineId(FallingPiece.class, EntityDataSerializers.STRING);
	/** Longest it falls before it is put down where it is. */
	public static final int MOST_TICKS = 600;

	private ChipGrid grid;
	private String gridFrom;
	private double fromY;

	public FallingPiece(EntityType<? extends FallingPiece> type, Level level) {
		super(type, level);
	}

	/** Takes the block at pos off as a falling piece (the block itself is cleared by the caller). */
	public static FallingPiece spawn(ServerLevel level, BlockPos pos, BlockState real, ChipGrid shape) {
		FallingPiece p = new FallingPiece(Chips.FALLING_PIECE, level);
		p.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		p.entityData.set(STATE, real);
		p.entityData.set(GRID, shape.text());
		p.fromY = pos.getY();
		p.setDeltaMovement(Vec3.ZERO);
		p.xo = p.getX();
		p.yo = p.getY();
		p.zo = p.getZ();
		level.addFreshEntity(p);
		return p;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(STATE, Blocks.STONE.defaultBlockState());
		b.define(GRID, "");
	}

	public BlockState state() {
		return entityData.get(STATE);
	}

	public ChipGrid grid() {
		String s = entityData.get(GRID);
		if (grid == null || !s.equals(gridFrom)) {
			grid = ChipGrid.ofText(s);
			gridFrom = s;
		}
		return grid;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.04;
	}

	@Override
	public void tick() {
		applyGravity();
		move(MoverType.SELF, getDeltaMovement());
		setDeltaMovement(getDeltaMovement().scale(0.98));
		if (!(level() instanceof ServerLevel level)) return;
		if (onGround()) land(level);
		else if (tickCount > MOST_TICKS || getY() < level.getMinY() - 64) {
			if (getY() < level.getMinY() - 64) discard();
			else land(level);
		}
	}

	/**
	 * Puts it down where it is, settled in sixteenths: the three blocks around its bottom are a column it drops into until it
	 * rests on something (a cut block of the same stuff takes it in; anything else is solid to it), so a piece fills the
	 * hole it fell into and a whole block landing on a half-cut one ends half in it and half above. Nowhere to go, it breaks up.
	 */
	private void land(ServerLevel level) {
		BlockState real = state();
		ChipGrid g = grid();
		double fell = Math.max(0, fromY - getY());
		Vec3 here = new Vec3(getX(), getY() + 0.3, getZ());
		int origin = (int) Math.round(getY() * ChipGrid.N);
		int base = Math.floorDiv(origin + g.bottom(), ChipGrid.N) - 1;
		BlockPos col = BlockPos.containing(getX(), base, getZ());
		ChipGrid[] cells = new ChipGrid[3];
		boolean[] open = new boolean[3];
		for (int k = 0; k < 3; k++) {
			BlockPos p = col.above(k);
			if (free(level, p)) {
				cells[k] = ChipGrid.empty();
				open[k] = true;
			} else if (level.getBlockEntity(p) instanceof CarvedBlockEntity c && c.real().equals(real)) {
				cells[k] = c.grid();
				open[k] = true;
			} else cells[k] = ChipGrid.full();
		}
		int at = ChipGrid.settle(cells, g, origin - base * ChipGrid.N);
		boolean fits = !ChipGrid.hits(cells, g, at);
		for (int k = 0; k < 3 && fits; k++) {
			ChipGrid part = g.shift(at - k * ChipGrid.N);
			if (part.count() > 0 && !open[k]) fits = false;
		}
		// What sticks out above the column has nowhere to go.
		if (fits && at + ChipGrid.N > 3 * ChipGrid.N && g.shift(at - 3 * ChipGrid.N).count() > 0) fits = false;
		if (fits) {
			for (int k = 0; k < 3; k++) {
				ChipGrid part = g.shift(at - k * ChipGrid.N);
				if (part.count() == 0) continue;
				BlockPos p = col.above(k);
				put(level, p, real, cells[k].plus(part));
				Chips.landed(level, p);
				// What it fell on may hang on nothing now that this sits on it, so it is looked at too.
				Chips.mark(level, p);
			}
		} else {
			// Nowhere to go: it breaks up where it lands; a whole block drops itself.
			if (g.count() == ChipGrid.CELLS) Block.dropResources(real, level, BlockPos.containing(here));
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), here.x, here.y, here.z, 24, 0.3, 0.2, 0.3, 0.15);
		}
		double share = g.left();
		ChipSounds.land(level, here, real, share, fell);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, real), here.x, getY() + 0.05, here.z, (int) (6 + 18 * share * Math.min(1, fell / 4)),
				0.45, 0.05, 0.45, 0.12);
		// A heavy piece hurts what it lands on, by how far it fell and how much of it there is.
		if (fell > 1.5 && share > 0.2) {
			float hurt = (float) Math.min(12, fell * share * 1.2);
			DamageSource src = level.damageSources().fallingBlock(this);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.05, 0.4, 0.05))) e.hurtServer(level, src, hurt);
		}
		discard();
	}

	/** Sets the block at p to what is left of {@code real}: the real block when whole, a cut block otherwise. */
	static void put(ServerLevel level, BlockPos p, BlockState real, ChipGrid g) {
		if (g.count() == ChipGrid.CELLS) level.setBlock(p, real, Block.UPDATE_ALL);
		else {
			if (!(level.getBlockState(p).getBlock() instanceof com.sparky.lanternring.block.CarvedBlock))
				level.setBlock(p, ModRegistry.CARVED.defaultBlockState(), Block.UPDATE_ALL);
			if (level.getBlockEntity(p) instanceof CarvedBlockEntity c) c.set(real, g);
		}
	}

	private static boolean free(ServerLevel level, BlockPos at) {
		BlockState s = level.getBlockState(at);
		return s.isAir() || s.canBeReplaced() && level.getFluidState(at).isEmpty();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 160 * 160;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		entityData.set(STATE, in.read("state", BlockState.CODEC).orElse(Blocks.STONE.defaultBlockState()));
		entityData.set(GRID, in.getStringOr("grid", ""));
		fromY = in.getDoubleOr("from_y", getY());
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.store("state", BlockState.CODEC, state());
		out.putString("grid", entityData.get(GRID));
		out.putDouble("from_y", fromY);
	}

	/** A falling piece small enough to crumble instead (used by tests and blasts). */
	public static boolean crumbles(ChipGrid g) {
		return g.left() < BlockChips.CRUMBLE;
	}
}
