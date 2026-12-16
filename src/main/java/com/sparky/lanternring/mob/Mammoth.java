package com.sparky.lanternring.mob;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * MODMOBS: the Builder's woolly mammoth as a real mob. A proud, territorial walker (0.9 blocks a second, the
 * Builder's walk clip): anything it can see inside {@link #WARN_RANGE} blocks gets a trumpet (the wind-up),
 * then a straight charge, a heavy hit that throws the target, and a winded rest.
 *
 * <p>Timings are MOBMOVE2's mammoth 20 / run / 40 ticks (wind-up, run, recovery); the run is capped at 65 ticks
 * (3.26 s). Speeds: attribute 0.05 walks at about 0.9 blocks/s, times {@link #CHARGE_MOD} runs at about 5.2
 * (the ravager's 0.35 is 5.3). The model is drawn by the client from a packed copy of the Builder's .glb.
 */
public class Mammoth extends PathfinderMob {
	public static final int IDLE = 0, WARN = 1, CHARGE = 2, RECOVER = 3;
	public static final int WARN_TICKS = 20, MAX_RUN_TICKS = 65, RECOVER_TICKS = 40;
	public static final double WARN_RANGE = 12, CHARGE_RANGE = 18;
	public static final double CHARGE_MOD = 6.0;
	public static final float CHARGE_DAMAGE = 14f;
	/** The model's own blocks: 1 to 1, a mammoth is 4.56 blocks to the shoulder. */
	public static final int STEPPE = 0, SCARRED = 1, SNOW = 2;
	public static final int DEATH_TICKS = 75;

	private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(Mammoth.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Mammoth.class, EntityDataSerializers.INT);

	/** Ticks in the current state (both sides count). */
	public int stateTicks;
	/** Client animation: what is playing, how far in (seconds), and what it fades from. */
	public int clip = -1, fromClip = -1;
	public float clipTime, fromTime, prevClipTime, fade;

	public Mammoth(EntityType<? extends Mammoth> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 120)
				.add(Attributes.MOVEMENT_SPEED, 0.05)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.9)
				.add(Attributes.ATTACK_DAMAGE, CHARGE_DAMAGE)
				.add(Attributes.ARMOR, 4)
				.add(Attributes.STEP_HEIGHT, 1.5)
				.add(Attributes.FOLLOW_RANGE, CHARGE_RANGE);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new ChargeGoal(this));
		goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1.0));
		goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10f));
		goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		targetSelector.addGoal(1, new HurtByTargetGoal(this));
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(target, level) -> !((Player) target).isCreative() && !target.isSpectator() && target.distanceToSqr(this) <= WARN_RANGE * WARN_RANGE));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(VARIANT, STEPPE);
		builder.define(STATE, IDLE);
	}

	public int variant() {
		return entityData.get(VARIANT);
	}

	public int state() {
		return entityData.get(STATE);
	}

	void setState(int s) {
		if (entityData.get(STATE) != s) {
			entityData.set(STATE, s);
			stateTicks = 0;
		}
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (STATE.equals(accessor)) stateTicks = 0;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putInt("Variant", variant());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		entityData.set(VARIANT, in.getIntOr("Variant", STEPPE));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
			@Nullable SpawnGroupData data) {
		var biome = level.getBiome(blockPosition());
		boolean snowy = biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.ICE_SPIKES) || biome.is(Biomes.SNOWY_TAIGA)
				|| biome.is(Biomes.SNOWY_SLOPES) || biome.is(Biomes.GROVE);
		entityData.set(VARIANT, snowy ? SNOW : random.nextInt(8) == 0 ? SCARRED : STEPPE);
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	/** Only on grass, dirt or snow in daylight, like the cows. */
	public static boolean checkSpawn(EntityType<Mammoth> type, LevelAccessor level, EntitySpawnReason reason, BlockPos pos, net.minecraft.util.RandomSource random) {
		BlockState below = level.getBlockState(pos.below());
		boolean ground = below.is(BlockTags.DIRT) || below.is(BlockTags.SNOW) || below.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
				|| below.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
		return ground && level.getRawBrightness(pos, 0) > 8;
	}

	@Override
	public void tick() {
		super.tick();
		stateTicks++;
		if (level().isClientSide()) tickAnimation();
	}

	// ---- the client's animation clock (the renderer reads it) ----

	public static final int C_IDLE = 0, C_WALK = 1, C_CHARGE = 2, C_TRUMPET = 3, C_SWING = 4, C_DEATH = 5;
	/** Blocks a clip walks per second at 1x: the Builder's cards give 0.9 walk, 3.23 charge. */
	private static final float WALK_BPS = 0.9f, CHARGE_BPS = 3.23f;
	private static final float FADE_SECONDS = 0.3f;

	private void tickAnimation() {
		double dx = getX() - xo, dz = getZ() - zo;
		float moved = (float) Math.sqrt(dx * dx + dz * dz);
		int want;
		if (!isAlive() || deathTime > 0) want = C_DEATH;
		else if (state() == WARN) want = C_TRUMPET;
		else if (state() == CHARGE) want = C_CHARGE;
		else if (state() == RECOVER) want = C_SWING;
		else want = moved > 0.012f ? C_WALK : C_IDLE;
		if (want != clip) {
			if (clip >= 0) {
				fromClip = clip;
				fromTime = clipTime;
				fade = FADE_SECONDS;
			}
			clip = want;
			clipTime = 0;
		}
		prevClipTime = clipTime;
		if (clip == C_WALK) clipTime += moved / WALK_BPS;
		else if (clip == C_CHARGE) clipTime += moved / CHARGE_BPS;
		else clipTime += 0.05f;
		if (fade > 0) {
			fade = Math.max(0, fade - 0.05f);
			fromTime += 0.05f;
		}
	}

	// ---- sounds ----

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return SoundEvents.RAVAGER_AMBIENT;
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.RAVAGER_STEP, 0.6f, 0.6f);
	}

	@Override
	public float getVoicePitch() {
		return 0.55f;
	}

	@Override
	protected void tickDeath() {
		// 🩸 BODIES: its body stays.
		if (com.sparky.lanternring.body.Corpses.hold(this)) return;
		deathTime++;
		if (deathTime >= DEATH_TICKS && !level().isClientSide() && !isRemoved()) {
			level().broadcastEntityEvent(this, (byte) 60);
			remove(Entity.RemovalReason.KILLED);
		}
	}

	/** Trumpet, run, hit, rest. */
	static final class ChargeGoal extends Goal {
		private final Mammoth m;
		private int phase, t, cooldown;
		private Vec3 dir = Vec3.ZERO;
		private boolean hit;

		ChargeGoal(Mammoth m) {
			this.m = m;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			if (cooldown > 0) {
				cooldown--;
				return false;
			}
			LivingEntity target = m.getTarget();
			return target != null && target.isAlive() && m.onGround() && m.distanceToSqr(target) <= CHARGE_RANGE * CHARGE_RANGE;
		}

		@Override
		public boolean canContinueToUse() {
			return phase != 3 && m.isAlive();
		}

		@Override
		public void start() {
			phase = 0;
			t = 0;
			hit = false;
			m.getNavigation().stop();
			m.setState(WARN);
			m.playSound(SoundEvents.RAVAGER_ROAR, 4f, 0.55f);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			t++;
			LivingEntity target = m.getTarget();
			if (phase == 0) {
				if (target != null) m.getLookControl().setLookAt(target, 30f, 30f);
				m.getNavigation().stop();
				if (t >= WARN_TICKS) {
					if (target == null) {
						phase = 3;
						return;
					}
					Vec3 d = new Vec3(target.getX() - m.getX(), 0, target.getZ() - m.getZ());
					dir = d.lengthSqr() < 1e-4 ? m.getLookAngle().multiply(1, 0, 1).normalize() : d.normalize();
					phase = 1;
					t = 0;
					m.setState(CHARGE);
				}
			} else if (phase == 1) {
				m.getMoveControl().setWantedPosition(m.getX() + dir.x * 10, m.getY(), m.getZ() + dir.z * 10, CHARGE_MOD);
				if (m.level() instanceof ServerLevel level) hitAhead(level);
				if (hit || t >= MAX_RUN_TICKS || (t > 8 && m.horizontalCollision)) {
					phase = 2;
					t = 0;
					m.setState(RECOVER);
					m.getNavigation().stop();
					m.setDeltaMovement(m.getDeltaMovement().multiply(0.2, 1, 0.2));
				}
			} else if (phase == 2) {
				if (t >= RECOVER_TICKS) phase = 3;
			}
		}

		private void hitAhead(ServerLevel level) {
			AABB box = m.getBoundingBox().move(dir.x * 1.2, 0, dir.z * 1.2).inflate(0.4, 0, 0.4);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> x != m && !(x instanceof Mammoth))) {
				if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
				e.hurtServer(level, level.damageSources().mobAttack(m), CHARGE_DAMAGE);
				double kb = Math.max(0, 1.0 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
				e.setDeltaMovement(e.getDeltaMovement().add(dir.x * 1.8 * kb, 0.55 * kb + 0.15, dir.z * 1.8 * kb));
				com.sparky.lanternring.RingPowers.syncVelocity(e);
				hit = true;
			}
			if (hit) m.playSound(SoundEvents.RAVAGER_ATTACK, 3f, 0.6f);
		}

		@Override
		public void stop() {
			m.setState(IDLE);
			m.getNavigation().stop();
			cooldown = 80;
			phase = 0;
		}
	}
}
