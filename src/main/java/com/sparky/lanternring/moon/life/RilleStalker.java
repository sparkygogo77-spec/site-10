package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.moon.MoonSettings;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The rille stalker. Its back is moon rock: lying down it is one more boulder, until something walks past. Then it stands up,
 * closes in low, gathers itself and crosses nine blocks in one long jump. It hunts dust hoppers as gladly as people, and
 * eats what it kills before it looks for more.
 */
public class RilleStalker extends Monster {
	public static final int PROWL = 0, LURK = 1, CROUCH = 2, LEAP = 3, BITE = 4, HOWL = 5, EAT = 6;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(RilleStalker.class, EntityDataSerializers.INT);

	public final Mood mood = new Mood(6, 18, 5, 3, 2, 6, 8);
	/** The head's own turn toward what it is after leads the body; the plates lift when it is roused. */
	public float roused, rousedBefore;
	private int meal, rest;

	public RilleStalker(EntityType<? extends RilleStalker> type, Level level) {
		super(type, level);
		xpReward = 8;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 6)
				.add(Attributes.FOLLOW_RANGE, 30).add(Attributes.ARMOR, 5).add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.SAFE_FALL_DISTANCE, 40);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new Hunt());
		goalSelector.addGoal(2, new Meal());
		goalSelector.addGoal(3, new Lurk());
		goalSelector.addGoal(4, new RandomStrollGoal(this, 0.6, 60));
		targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 8, true, false, (e, level) -> near(e, state() == LURK ? 9 : 22)));
		targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, DustHopper.class, 30, true, false, (e, level) -> near(e, state() == LURK ? 7 : 18)));
	}

	private boolean near(LivingEntity e, double range) {
		if (e.isCrouching()) range *= 0.6;
		return distanceToSqr(e) < range * range;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, PROWL);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void setState(int s) {
		entityData.set(STATE, s);
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide()) return;
		mood.tick(state());
		rousedBefore = roused;
		roused += ((state() == PROWL && !isAggressive() || state() == LURK || state() == EAT ? 0 : 1) - roused) * 0.2f;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (rest > 0) rest--;
		setAggressive(getTarget() != null);
		// Lying as a boulder it lies square to the world, as blocks do.
		if (state() == LURK) {
			float square = Math.round(yBodyRot / 90f) * 90f;
			setYRot(Mth.approachDegrees(getYRot(), square, 6));
			yBodyRot = getYRot();
			yHeadRot = getYRot();
		}
	}

	private void dust(ServerLevel level, int n, double wide) {
		BlockState under = level.getBlockState(getBlockPosBelowThatAffectsMyMovement());
		if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), getX(), getY() + 0.1, getZ(), n, wide, 0.05, wide, 0.1);
	}

	private float strength() {
		return (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * MoonSettings.FIERCE.get());
	}

	/** Close in, gather, leap; bite what is within reach; step back and come again. */
	private final class Hunt extends Goal {
		private int t, wait;
		private boolean struck;

		Hunt() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity e = getTarget();
			return e != null && e.isAlive();
		}

		@Override
		public boolean canContinueToUse() {
			return canUse() || state() == LEAP && !onGround();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			t = 0;
			wait = 0;
			boolean first = rest == 0;
			rest = 400;
			// Seen something after a quiet while: it lets the others know.
			if (first && getTarget() instanceof Player) {
				setState(HOWL);
				playSound(SoundEvents.RAVAGER_ROAR, 1.6f, 1.5f);
				for (RilleStalker o : level().getEntitiesOfClass(RilleStalker.class, getBoundingBox().inflate(24))) if (o.getTarget() == null) o.setTarget(getTarget());
			} else {
				setState(PROWL);
			}
		}

		@Override
		public void stop() {
			getNavigation().stop();
			if (state() != EAT) setState(PROWL);
		}

		@Override
		public void tick() {
			LivingEntity e = getTarget();
			if (!(level() instanceof ServerLevel level) || e == null) return;
			t++;
			if (wait > 0) wait--;
			getLookControl().setLookAt(e, 40, 40);
			double d = distanceTo(e);
			switch (state()) {
				case HOWL -> {
					getNavigation().stop();
					if (t > 26) go(PROWL);
				}
				case CROUCH -> {
					getNavigation().stop();
					face(e, 20);
					if (t < 13) return;
					// Where the prey will be when it comes down.
					Vec3 to = e.position().add(e.getKnownMovement().multiply(8, 0, 8));
					Hop.leap(RilleStalker.this, Hop.launch(RilleStalker.this, to, 0.8 + d * 0.12, 1.5));
					playSound(SoundEvents.RAVAGER_ATTACK, 1.1f, 1.6f);
					dust(level, 16, 0.5);
					struck = false;
					go(LEAP);
				}
				case LEAP -> {
					if (!struck && getBoundingBox().inflate(0.35).move(getViewVector(1).multiply(0.5, 0, 0.5)).intersects(e.getBoundingBox())) {
						struck = true;
						hit(level, e, strength() * 1.2f, 0.9);
						setDeltaMovement(getDeltaMovement().multiply(0.25, 1, 0.25));
					}
					if (onGround() && t > 3 || t > 100) {
						dust(level, 12, 0.6);
						playSound(SoundEvents.CAMEL_STEP, 0.8f, 0.7f);
						wait = 24;
						go(PROWL);
					}
				}
				case BITE -> {
					face(e, 25);
					if (t == 5 && d < 2.9 && hasLineOfSight(e)) hit(level, e, strength(), 0.35);
					if (t > 13) {
						wait = 12;
						go(PROWL);
					}
				}
				default -> {
					if (d < 2.5 && wait < 14) {
						getNavigation().stop();
						playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 0.5f, 1.9f);
						go(BITE);
					} else if (wait == 0 && d > 3.5 && d < 9.5 && onGround() && hasLineOfSight(e)) {
						go(CROUCH);
					} else if (wait > 0 && d < 6) {
						// Between leaps it circles, its eyes on him.
						double a = Math.atan2(getZ() - e.getZ(), getX() - e.getX()) + (getId() % 2 == 0 ? 0.9 : -0.9);
						if (t % 8 == 1) getNavigation().moveTo(e.getX() + Math.cos(a) * 5.5, e.getY(), e.getZ() + Math.sin(a) * 5.5, 1.1);
					} else if (t % 8 == 1) {
						getNavigation().moveTo(e, d > 14 ? 1.35 : 1.1);
					}
				}
			}
		}

		private void go(int s) {
			setState(s);
			t = 0;
		}

		private void face(LivingEntity e, float most) {
			float yaw = (float) (Mth.atan2(e.getZ() - getZ(), e.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
			setYRot(Mth.approachDegrees(getYRot(), yaw, most));
			yBodyRot = getYRot();
		}

		private void hit(ServerLevel level, LivingEntity e, float amount, double throwUp) {
			if (!e.hurtServer(level, damageSources().mobAttack(RilleStalker.this), amount)) return;
			playSound(SoundEvents.FOX_BITE, 1.2f, 0.6f);
			Vec3 push = getViewVector(1).multiply(0.35, 0, 0.35);
			e.push(push.x, 0.1 * throwUp, push.z);
			if (!e.isAlive() && DustHopper.prey(e)) meal = 120;
		}
	}

	/** Eats what it killed. */
	private final class Meal extends Goal {
		Meal() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP, Flag.TARGET));
		}

		@Override
		public boolean canUse() {
			return meal > 0 && onGround();
		}

		@Override
		public boolean canContinueToUse() {
			return meal > 0 && hurtTime == 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			getNavigation().stop();
			setState(EAT);
		}

		@Override
		public void tick() {
			if (--meal % 14 == 0) playSound(SoundEvents.GENERIC_EAT.value(), 0.7f, 0.6f);
			if (meal % 30 == 0) heal(2);
		}

		@Override
		public void stop() {
			meal = 0;
			setState(PROWL);
		}
	}

	/** Lies down and is a boulder. */
	private final class Lurk extends Goal {
		private int left;

		Lurk() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return getTarget() == null && onGround() && random.nextInt(reducedTickDelay(140)) == 0;
		}

		@Override
		public boolean canContinueToUse() {
			return left > 0 && getTarget() == null && hurtTime == 0;
		}

		@Override
		public void start() {
			left = 300 + random.nextInt(500);
			getNavigation().stop();
			setState(LURK);
			playSound(SoundEvents.ARMADILLO_LAND, 0.7f, 0.5f);
		}

		@Override
		public void tick() {
			left--;
		}

		@Override
		public void stop() {
			setState(PROWL);
			playSound(SoundEvents.ARMADILLO_UNROLL_START, 0.9f, 0.5f);
			if (level() instanceof ServerLevel level) dust(level, 20, 0.7);
		}
	}

	/** Makes one lie down at once (ruins, tests). */
	public void lieDown() {
		setState(LURK);
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.WOLF_STEP.value(), 0.25f, 0.7f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return state() == LURK ? null : SoundEvents.RAVAGER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 1.45f + random.nextFloat() * 0.15f;
	}
}
