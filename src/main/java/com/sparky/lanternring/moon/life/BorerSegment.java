package com.sparky.lanternring.moon.life;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** One ring of the tube borer. It is put in its place by the head every tick and passes every blow on to it. */
public class BorerSegment extends Entity {
	private static final EntityDataAccessor<Integer> HEAD = SynchedEntityData.defineId(BorerSegment.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> PLACE = SynchedEntityData.defineId(BorerSegment.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> OF = SynchedEntityData.defineId(BorerSegment.class, EntityDataSerializers.INT);

	private int placed;

	public BorerSegment(EntityType<? extends BorerSegment> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(HEAD, -1);
		builder.define(PLACE, 0);
		builder.define(OF, 1);
	}

	void setup(TubeBorer head, int place, int of) {
		entityData.set(HEAD, head.getId());
		entityData.set(PLACE, place);
		entityData.set(OF, of);
		placed = tickCount;
	}

	void turn(float yaw, float pitch) {
		setYRot(yaw);
		setXRot(pitch);
	}

	public @Nullable TubeBorer head() {
		return level().getEntity(entityData.get(HEAD)) instanceof TubeBorer b ? b : null;
	}

	public int place() {
		return entityData.get(PLACE);
	}

	public boolean last() {
		return place() >= entityData.get(OF) - 1;
	}

	/** Thinner toward the tail. */
	public float thick() {
		float k = place() / (float) Math.max(1, entityData.get(OF) - 1);
		return 1 - 0.34f * k * k;
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide() && tickCount - placed > 40) discard();   // its head is gone
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		TubeBorer head = head();
		return head != null && head.hurtRing(level, source, amount);
	}

	@Override
	public boolean isPickable() {
		return true;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 120 * 120;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
	}
}
