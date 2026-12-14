package com.sparky.lanternring.zombies.kino;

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

/**
 * 🧟 KINO: a thing of the map that is drawn, not built: the mystery box, a wall gun, a perk machine, the upgrade machine, a
 * turret. It only carries what the client draws (its kind, what it holds, its state and when that began); {@link KinoGame}
 * decides everything. Saved with the world, so the theatre looks whole between games.
 */
public class KinoProp extends Entity {
	public static final int BOX = 0, GUN = 1, PERK = 2, UPGRADE = 3, TURRET = 4;
	/** Box states: not here, shut, guns flying by, one offered, shutting, leaving for another spot. */
	public static final int AWAY = 0, SHUT = 1, ROLL = 2, OFFER = 3, SHUTTING = 4, LEAVING = 5;
	/** Turret states: quiet, firing. */
	public static final int QUIET = 0, FIRING = 1;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(KinoProp.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<String> WHAT = SynchedEntityData.defineId(KinoProp.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(KinoProp.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> LIT = SynchedEntityData.defineId(KinoProp.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> TURN = SynchedEntityData.defineId(KinoProp.class, EntityDataSerializers.FLOAT);

	/** The plan's name for its spot. */
	public String spot = "";
	/** Client: the state last seen and the tick it began. */
	public int seenState = -1, stateAt, fromState = -1;
	public float turnO, turnP;
	private boolean turned;

	public KinoProp(EntityType<? extends KinoProp> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder b) {
		b.define(KIND, 0);
		b.define(WHAT, "");
		b.define(STATE, 0);
		b.define(LIT, false);
		b.define(TURN, 0f);
	}

	public void set(int kind, String what, String spot) {
		entityData.set(KIND, kind);
		entityData.set(WHAT, what);
		this.spot = spot;
	}

	public int kind() {
		return entityData.get(KIND);
	}

	public String what() {
		return entityData.get(WHAT);
	}

	public void what(String w) {
		entityData.set(WHAT, w);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void state(int s) {
		entityData.set(STATE, s);
	}

	public boolean lit() {
		return entityData.get(LIT);
	}

	public void lit(boolean on) {
		entityData.set(LIT, on);
	}

	/** Client: a turret's aim between two ticks. */
	public float turnAt(float partial) {
		return turnP + (turnO - turnP) * partial;
	}

	/** A turret's aim, a yaw in the world. */
	public float turn() {
		return entityData.get(TURN);
	}

	public void turn(float t) {
		entityData.set(TURN, t);
	}

	@Override
	public void tick() {
		if (level().isClientSide()) {
			turnO = turned ? turnO : turn();
			turned = true;
			turnP = turnO;
			turnO += net.minecraft.util.Mth.wrapDegrees(turn() - turnO) * 0.4f;
			if (seenState != state()) {
				fromState = seenState;
				seenState = state();
				stateAt = tickCount;
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	/** It is a hand's breadth wide to the world, but drawn as big as a wardrobe: seen from across the theatre. */
	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 96 * 96;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		set(in.getIntOr("kind", 0), in.getStringOr("what", ""), in.getStringOr("spot", ""));
		state(in.getIntOr("state", 0));
		lit(in.getBooleanOr("lit", false));
		turn(in.getFloatOr("turn", 0));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putInt("kind", kind());
		out.putString("what", what());
		out.putString("spot", spot);
		out.putInt("state", state());
		out.putBoolean("lit", lit());
		out.putFloat("turn", turn());
	}
}
