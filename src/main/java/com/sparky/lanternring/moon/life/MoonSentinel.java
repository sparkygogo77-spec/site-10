package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The moon sentinel: a kneeling statue in the far side's ruins until somebody comes close or opens the vault. Its stone
 * turns most blows. Its own hammer is its weakness: after a slam it is stuck in the ground for two seconds and the light in
 * its chest lies open. Left alone, it walks back to its place and kneels again.
 */
public class MoonSentinel extends Monster {
	public static final int STATUE = 0, WAKE = 1, WALK = 2, SLAM = 3, STUCK = 4, SWEEP = 5;
	public static final int SLAM_HITS = 19, SWEEP_HITS = 12;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(MoonSentinel.class, EntityDataSerializers.INT);

	public final Mood mood = new Mood(30, 34, 8, 5, 4, 5);
	private int t, wait, bored;
	private @Nullable BlockPos home;
	private float homeYaw;

	public MoonSentinel(EntityType<? extends MoonSentinel> type, Level level) {
		super(type, level);
		xpReward = 40;
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 90).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.ATTACK_DAMAGE, 14)
				.add(Attributes.FOLLOW_RANGE, 32).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.STEP_HEIGHT, 1.1)
				.add(Attributes.SAFE_FALL_DISTANCE, 60);
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, STATUE);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void setState(int s) {
		entityData.set(STATE, s);
		t = 0;
	}

	/** The vault was opened: up it gets, whoever it was. */
	public void disturb(@Nullable LivingEntity by) {
		if (by != null && !(by instanceof Player p && (p.isCreative() || p.isSpectator()))) setTarget(by);
		if (state() == STATUE) wake();
	}

	private void wake() {
		setState(WAKE);
		playSound(SoundEvents.GRINDSTONE_USE, 1.6f, 0.4f);
		playSound(SoundEvents.BEACON_ACTIVATE, 1.6f, 0.6f);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		t++;
		if (home == null) {
			home = blockPosition();
			homeYaw = getYRot();
		}
		if (wait > 0) wait--;
		LivingEntity e = getTarget();
		if (e != null && (!e.isAlive() || e instanceof Player p && (p.isCreative() || p.isSpectator()) || e.distanceToSqr(this) > 34 * 34)) {
			setTarget(null);
			e = null;
		}
		switch (state()) {
			case STATUE -> {
				getNavigation().stop();
				setYRot(homeYaw);
				yBodyRot = yHeadRot = homeYaw;
				if (tickCount % 10 == 0 && e == null) {
					Player near = level.getNearestPlayer(getX(), getY(), getZ(), 6.5, p -> p instanceof Player q && !q.isCreative() && !q.isSpectator() && hasLineOfSight(q));
					if (near != null) {
						setTarget(near);
						wake();
					}
				}
				if (getHealth() < getMaxHealth() && tickCount % 20 == 0) heal(2);
			}
			case WAKE -> {
				if (t % 4 == 0) crumbs(level, position().add(0, 1 + random.nextDouble() * 2.2, 0), 6, 0.6);
				if (t > 38) {
					setState(WALK);
					wait = 8;
				}
			}
			case WALK -> walk(level, e);
			case SLAM -> {
				if (e != null && t < SLAM_HITS - 6) face(e, 7);
				if (t == 4) playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.5f, 0.4f);
				if (t == SLAM_HITS) slam(level);
				if (t > SLAM_HITS + 3) setState(STUCK);
			}
			case STUCK -> {
				if (t > 42) {
					crumbs(level, hammer(), 14, 0.6);
					playSound(SoundEvents.GRINDSTONE_USE, 0.8f, 0.6f);
					setState(WALK);
					wait = 26;
				}
			}
			case SWEEP -> {
				if (e != null && t < 7) face(e, 12);
				if (t == SWEEP_HITS) sweep(level);
				if (t > 26) {
					setState(WALK);
					wait = 22;
				}
			}
			default -> setState(STATUE);
		}
	}

	private void walk(ServerLevel level, @Nullable LivingEntity e) {
		if (e == null) {
			if (tickCount % 10 == 0) {
				Player near = level.getNearestPlayer(getX(), getY(), getZ(), 14, p -> p instanceof Player q && !q.isCreative() && !q.isSpectator() && hasLineOfSight(q));
				if (near != null) setTarget(near);
			}
			if (++bored < 60) return;
			// Nobody left: home, and down on its knee.
			if (home.distToCenterSqr(position()) > 2.2) {
				if (t % 20 == 1 && !getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1) && bored > 600) home = blockPosition();
			} else {
				bored = 0;
				playSound(SoundEvents.GRINDSTONE_USE, 1.2f, 0.4f);
				setState(STATUE);
			}
			return;
		}
		bored = 0;
		getLookControl().setLookAt(e, 20, 30);
		double d = Math.hypot(e.getX() - getX(), e.getZ() - getZ());
		if (wait == 0 && Math.abs(e.getY() - getY()) < 4) {
			float off = Math.abs(Mth.wrapDegrees((float) (Mth.atan2(e.getZ() - getZ(), e.getX() - getX()) * Mth.RAD_TO_DEG) - 90 - yBodyRot));
			if (d < 2.9 && (off > 50 || random.nextInt(3) == 0)) {
				getNavigation().stop();
				setState(SWEEP);
				playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.2f, 0.6f);
				return;
			}
			if (d < 4.4) {
				getNavigation().stop();
				setState(SLAM);
				return;
			}
		}
		if (d < 2.4) getNavigation().stop();
		else if (t % 8 == 1) getNavigation().moveTo(e, 1);
	}

	private void face(LivingEntity e, float most) {
		float yaw = (float) (Mth.atan2(e.getZ() - getZ(), e.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
		setYRot(Mth.approachDegrees(getYRot(), yaw, most));
		yBodyRot = getYRot();
	}

	/** Where the hammer comes down: a little left of straight ahead, as it is drawn. */
	public Vec3 hammer() {
		float a = yBodyRot * Mth.DEG_TO_RAD;
		return position().add(-Math.sin(a) * 2.7 + Math.cos(a) * 0.5, 0.1, Math.cos(a) * 2.7 + Math.sin(a) * 0.5);
	}

	private void slam(ServerLevel level) {
		Vec3 at = hammer();
		playSound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 2f, 0.6f);
		playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.7f, 0.6f);
		crumbs(level, at, 60, 1.1);
		for (int i = 0; i < 24; i++) {
			double a = i * Math.PI / 12;
			crumbs(level, at.add(Math.cos(a) * 3, 0.1, Math.sin(a) * 3), 3, 0.25);
		}
		for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(6, 2, 6), o -> o != this && !(o instanceof MoonSentinel))) {
			double d = Math.hypot(o.getX() - at.x, o.getZ() - at.z);
			boolean under = d < 1.7 + o.getBbWidth() / 2 && o.getY() < getY() + 2.2;
			if (!under && (d > 4.6 || !o.onGround())) continue;   // off the ground, the shock passes below him
			strike(level, o, under ? 1 : 0.4f, at, under ? 0.35 : 0.6);
		}
	}

	private void sweep(ServerLevel level) {
		playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f, 0.4f);
		for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(2.6, 0, 2.6), o -> o != this && !(o instanceof MoonSentinel))) {
			if (distanceTo(o) < 3.9 && hasLineOfSight(o)) strike(level, o, 0.6f, position(), 0.25);
		}
	}

	private void strike(ServerLevel level, LivingEntity o, float share, Vec3 from, double up) {
		if (o instanceof Player p && p.isSpectator()) return;
		float amount = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * MoonSettings.FIERCE.get()) * share;
		if (!o.hurtServer(level, damageSources().mobAttack(this), amount)) return;
		Vec3 away = o.position().subtract(from).multiply(1, 0, 1);
		away = away.lengthSqr() < 1e-4 ? getViewVector(1) : away.normalize();
		double give = 1 - o.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		o.setDeltaMovement(o.getDeltaMovement().add(away.x * 0.7 * give, up * give, away.z * 0.7 * give));
		RingPowers.syncVelocity(o);
	}

	private void crumbs(ServerLevel level, Vec3 at, int n, double wide) {
		BlockState s = level.getBlockState(BlockPos.containing(at).below());
		if (s.isAir()) s = com.sparky.lanternring.moon.MoonBlocks.BRICKS.defaultBlockState();
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.1, at.z, n, wide, 0.15, wide, 0.15);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (source.is(DamageTypeTags.IS_FALL)) return false;
			if (state() == STUCK) {
				amount *= 1.6f;
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 2.2, getZ(), 14, 0.5, 0.4, 0.5, 0.2);
			} else {
				amount *= 0.35f;
				playSound(SoundEvents.HEAVY_CORE_HIT, 1f, 0.6f);
			}
		}
		Entity by = source.getEntity();
		boolean hurt = super.hurtServer(level, source, amount);
		if (by instanceof LivingEntity l) disturb(l);
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (source.getEntity() instanceof ServerPlayer p) WhatsNew.done(p, "moon.sentinel");
	}

	@Override
	protected void tickDeath() {
		deathTime++;
		if (level() instanceof ServerLevel level) {
			if (deathTime % 3 == 0) crumbs(level, position().add(0, 2.6 - deathTime * 0.05, 0), 12, 0.7);
			if (deathTime >= 46 && !isRemoved()) {
				playSound(SoundEvents.STONE_BREAK, 1.6f, 0.5f);
				crumbs(level, position(), 60, 0.9);
				remove(RemovalReason.KILLED);
			}
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) mood.tick(state());
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double d) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		if (home != null) {
			out.store("Home", BlockPos.CODEC, home);
			out.putFloat("HomeYaw", homeYaw);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		home = in.read("Home", BlockPos.CODEC).orElse(null);
		homeYaw = in.getFloatOr("HomeYaw", getYRot());
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.IRON_GOLEM_STEP, 1.2f, 0.5f);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.IRON_GOLEM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.IRON_GOLEM_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.5f;
	}
}
