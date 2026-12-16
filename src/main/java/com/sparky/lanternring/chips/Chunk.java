package com.sparky.lanternring.chips;

import com.sparky.lanternring.wound.HitSettings;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL item 4: a real small cuboid a big cut throws out of a block, drawn with the block's own faces. It flies,
 * tumbles, bounces off what it hits (a knock on every bounce, by its material), then lies still for the Holes page's
 * "Chunks lie" seconds and crumbles. 0 seconds: it crumbles where it first lands.
 */
public class Chunk extends Entity {
	private static final EntityDataAccessor<BlockState> STATE = SynchedEntityData.defineId(Chunk.class, EntityDataSerializers.BLOCK_STATE);
	/** Its edge, sixteenths. */
	private static final EntityDataAccessor<Integer> SIZE = SynchedEntityData.defineId(Chunk.class, EntityDataSerializers.INT);
	/** The tick it came to rest (-1 still moving). */
	private static final EntityDataAccessor<Integer> REST = SynchedEntityData.defineId(Chunk.class, EntityDataSerializers.INT);
	/** Most chunks near one spot: past it, a cut throws no more. */
	public static final int MOST_NEAR = 60;
	/** Longest a chunk lives, whatever it does. */
	public static final int MOST_TICKS = 20 * 90;

	/** Its tumble, client side only: angle now and before (degrees) about its own axis. */
	public float roll, rollO;
	private int lieTicks = -1;

	public Chunk(EntityType<? extends Chunk> type, Level level) {
		super(type, level);
	}

	/** Throws one chunk of {@code real} from {@code at} with {@code v}. Null when there are already too many near. */
	public static Chunk throwOut(ServerLevel level, BlockState real, Vec3 at, Vec3 v, int size) {
		if (level.getEntities(Chips.CHUNK, new AABB(at, at).inflate(24), e -> true).size() >= MOST_NEAR) return null;
		Chunk c = new Chunk(Chips.CHUNK, level);
		c.setPos(at.x, at.y - 0.125, at.z);
		c.entityData.set(STATE, real);
		c.entityData.set(SIZE, Math.clamp(size, 1, 8));
		c.setDeltaMovement(v);
		c.lieTicks = (int) Math.round(HitSettings.SERVER.holes.get(HitSettings.Holes.STAY) * 20);
		c.setYRot(level.getRandom().nextFloat() * 360);
		level.addFreshEntity(c);
		return c;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(STATE, Blocks.STONE.defaultBlockState());
		b.define(SIZE, 3);
		b.define(REST, -1);
	}

	public BlockState state() {
		return entityData.get(STATE);
	}

	public int size() {
		return entityData.get(SIZE);
	}

	public boolean resting() {
		return entityData.get(REST) >= 0;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.045;
	}

	@Override
	public void tick() {
		super.tick();
		if (resting()) {
			setDeltaMovement(Vec3.ZERO);
			// It tips over onto a face as it settles (the tumble angle runs down to none).
			roll = net.minecraft.util.Mth.wrapDegrees(roll);
			rollO = roll;
			roll *= 0.6f;
		} else {
			applyGravity();
			Vec3 before = getDeltaMovement();
			move(MoverType.SELF, before);
			Vec3 v = getDeltaMovement();
			// Bounce: what hit turns back, a little of it kept; the ground takes its slide.
			double x = horizontalCollision && Math.abs(v.x) < 1e-4 ? -before.x * 0.35 : v.x;
			double z = horizontalCollision && Math.abs(v.z) < 1e-4 ? -before.z * 0.35 : v.z;
			double y = v.y;
			boolean knock = false;
			if (verticalCollision && before.y < 0) {
				y = before.y < -0.12 ? -before.y * 0.32 : 0;
				x *= 0.62;
				z *= 0.62;
				knock = before.y < -0.12;
			}
			setDeltaMovement(new Vec3(x, y, z).scale(0.985));
			rollO = roll;
			roll += (float) (getDeltaMovement().length() * 160);
			if (level() instanceof ServerLevel level) {
				if (knock || horizontalCollision && before.horizontalDistance() > 0.12) ChipSounds.chunkLand(level, position(), state(), size(), before.length());
				if (onGround() && getDeltaMovement().lengthSqr() < 0.0004) rest(level);
			}
		}
		if (level() instanceof ServerLevel level) {
			int rest = entityData.get(REST);
			if (rest >= 0 && tickCount - rest >= Math.max(0, lieTicks) || tickCount > MOST_TICKS || getY() < level.getMinY() - 32) crumble(level);
		}
	}

	private void rest(ServerLevel level) {
		entityData.set(REST, tickCount);
		if (lieTicks <= 0) crumble(level);
	}

	/** Breaks up into dust where it is. */
	private void crumble(ServerLevel level) {
		if (isRemoved()) return;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state()), getX(), getY() + 0.1, getZ(), 4 + size() * 2, 0.08, 0.05, 0.08, 0.05);
		ChipSounds.crumble(level, position(), state(), size() * size() * size());
		discard();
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
		return d < 48 * 48;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		entityData.set(STATE, in.read("state", BlockState.CODEC).orElse(Blocks.STONE.defaultBlockState()));
		entityData.set(SIZE, in.getIntOr("size", 3));
		lieTicks = in.getIntOr("lie", 200);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.store("state", BlockState.CODEC, state());
		out.putInt("size", size());
		out.putInt("lie", lieTicks);
	}
}
