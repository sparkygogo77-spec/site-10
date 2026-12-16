package com.sparky.lanternring.boneyard;

import com.sparky.lanternring.moon.life.Hop;
import com.sparky.lanternring.moon.life.Mood;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ossuary lurker: long, flat, many-legged, its back a row of ribs, so folded down it is one more heap of old bones. It only
 * moves while nobody is looking at it. Look at it and it stops dead; look away and it is closer. Within five blocks it springs,
 * bites and hangs on, then scuttles off into the dark to fold down again. It climbs the skeletons' walls like a spider.
 */
public class OssuaryLurker extends Monster {
	public static final int HIDE = 0, CREEP = 1, FREEZE = 2, POUNCE = 3, BITE = 4, SCUTTLE = 5;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(OssuaryLurker.class, EntityDataSerializers.INT);
	/** Being looked at: a view within this cone (cos 35 degrees). */
	private static final double SEEN = Math.cos(Math.toRadians(35));

	public final Mood mood = new Mood(10, 4, 1, 2, 2, 4);
	/** Client: how far the legs are tucked under (1 hidden). */
	public float tuck, tuckBefore;
	private int scuttle;
	private Vec3 lair;

	public OssuaryLurker(EntityType<? extends OssuaryLurker> type, Level level) {
		super(type, level);
		xpReward = 7;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 22).add(Attributes.MOVEMENT_SPEED, 0.34).add(Attributes.ATTACK_DAMAGE, 5)
				.add(Attributes.FOLLOW_RANGE, 26).add(Attributes.ARMOR, 4).add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.SAFE_FALL_DISTANCE, 12);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new Ambush());
		goalSelector.addGoal(2, new Scuttle());
		goalSelector.addGoal(3, new Hide());
		targetSelector.addGoal(1, new HurtByTargetGoal(this));
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(e, level) -> !(e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) && distanceToSqr(e) < Math.pow((state() == HIDE ? 12 : 20) * (e.isCrouching() ? 0.6 : 1), 2)));
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		return new WallClimberNavigation(this, level);
	}

	@Override
	public boolean onClimbable() {
		return horizontalCollision && state() != HIDE && state() != FREEZE;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, HIDE);
	}

	public int state() {
		return entityData.get(STATE);
	}

	void setState(int s) {
		if (state() != s) entityData.set(STATE, s);
	}

	/** Put it down as a heap of bones at once (the skeletons place them so). */
	public void hide() {
		setState(HIDE);
		getNavigation().stop();
		lair = position();
	}

	/** True when any player within 24 has it in view: within 35 degrees of where they look, nothing in between. */
	public boolean watched() {
		for (Player p : level().players()) {
			if (p.isSpectator() || !p.isAlive() || p.distanceToSqr(this) > 24 * 24) continue;
			Vec3 to = getBoundingBox().getCenter().subtract(p.getEyePosition());
			if (to.lengthSqr() < 1e-4) return true;
			if (p.getViewVector(1).dot(to.normalize()) > SEEN && p.hasLineOfSight(this)) return true;
		}
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide()) return;
		mood.tick(state());
		tuckBefore = tuck;
		tuck += ((state() == HIDE ? 1 : state() == FREEZE ? 0.35f : 0) - tuck) * 0.18f;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (lair == null) lair = position();
		setAggressive(getTarget() != null);
		// Frozen or hidden it does not slide an inch.
		if (state() == FREEZE || state() == HIDE) {
			getNavigation().stop();
			setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
		}
		if (state() == HIDE) {
			float square = Math.round(yBodyRot / 90f) * 90f;
			setYRot(Mth.approachDegrees(getYRot(), square, 4));
			yBodyRot = yHeadRot = getYRot();
		}
	}

	private void dust(ServerLevel level, int n) {
		BlockState under = level.getBlockState(getBlockPosBelowThatAffectsMyMovement());
		if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), getX(), getY() + 0.1, getZ(), n, 0.5, 0.05, 0.5, 0.1);
	}

	/** Creep while unseen, freeze when seen, spring from close by. */
	private final class Ambush extends Goal {
		private int t;
		private boolean struck;

		Ambush() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity e = getTarget();
			return e != null && e.isAlive() && scuttle == 0;
		}

		@Override
		public boolean canContinueToUse() {
			return canUse() || state() == POUNCE && !onGround();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			t = 0;
		}

		@Override
		public void tick() {
			LivingEntity e = getTarget();
			if (!(level() instanceof ServerLevel level) || e == null) return;
			t++;
			double d = distanceTo(e);
			int s = state();
			if (s == POUNCE) {
				if (!struck && getBoundingBox().inflate(0.4).intersects(e.getBoundingBox())) {
					struck = true;
					go(BITE);
					getNavigation().stop();
					setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2));
				} else if (onGround() && t > 3 || t > 60) {
					go(CREEP);
				}
				return;
			}
			if (s == BITE) {
				// Latched on: three bites, the victim slowed, then let go and run.
				getNavigation().stop();
				getLookControl().setLookAt(e, 40, 40);
				if (t % 8 == 4 && d < 2.6 && e.hurtServer(level, damageSources().mobAttack(OssuaryLurker.this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE))) {
					playSound(SoundEvents.FOX_BITE, 1, 0.5f);
					playSound(SoundEvents.BONE_BLOCK_HIT, 0.8f, 0.7f);
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 2), OssuaryLurker.this);
				}
				if (t > 26 || d > 3.2) {
					scuttle = 80;
					go(SCUTTLE);
				}
				return;
			}
			boolean seen = watched();
			if (seen) {
				// Caught: stock-still. A hidden one stays a heap of bones.
				if (s != HIDE && s != FREEZE) {
					go(FREEZE);
					playSound(SoundEvents.SKELETON_STEP, 0.35f, 0.6f);
				}
				return;
			}
			if (s == HIDE || s == FREEZE) {
				if (s == HIDE) {
					dust(level, 10);
					playSound(SoundEvents.BONE_BLOCK_BREAK, 0.6f, 0.6f);
				}
				go(CREEP);
			}
			getLookControl().setLookAt(e, 30, 30);
			if (d < 5 && d > 1.6 && onGround() && hasLineOfSight(e)) {
				Hop.leap(OssuaryLurker.this, Hop.launch(OssuaryLurker.this, e.position(), 0.7, 1.4));
				playSound(SoundEvents.SPIDER_AMBIENT, 1.3f, 1.7f);
				dust(level, 14);
				struck = false;
				go(POUNCE);
				return;
			}
			if (t % 4 == 0) getNavigation().moveTo(e, d > 10 ? 1.5 : 1.25);
		}

		@Override
		public void stop() {
			if (state() != SCUTTLE && state() != HIDE) setState(CREEP);
		}

		private void go(int s) {
			setState(s);
			t = 0;
		}
	}

	/** After a bite: off into the dark, fast, then fold down there. */
	private final class Scuttle extends Goal {
		private Vec3 to;

		Scuttle() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return scuttle > 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			setState(SCUTTLE);
			to = darkSpot();
			if (to != null) getNavigation().moveTo(to.x, to.y, to.z, 1.6);
			playSound(SoundEvents.SILVERFISH_AMBIENT, 1, 0.5f);
		}

		@Override
		public void tick() {
			scuttle--;
			if ((to == null || getNavigation().isDone()) && scuttle > 10) {
				to = darkSpot();
				if (to != null) getNavigation().moveTo(to.x, to.y, to.z, 1.6);
			}
		}

		@Override
		public void stop() {
			scuttle = 0;
			lair = position();
			setTarget(null);
			hide();
		}

		/** Of a few spots away from whoever it bit, the darkest. */
		private @Nullable Vec3 darkSpot() {
			Vec3 best = null;
			int dark = 99;
			LivingEntity e = getTarget();
			for (int i = 0; i < 6; i++) {
				Vec3 p = e != null ? DefaultRandomPos.getPosAway(OssuaryLurker.this, 12, 5, e.position()) : DefaultRandomPos.getPos(OssuaryLurker.this, 10, 4);
				if (p == null) continue;
				int light = level().getBrightness(LightLayer.BLOCK, BlockPos.containing(p)) + level().getBrightness(LightLayer.SKY, BlockPos.containing(p)) / 2;
				if (light < dark) {
					dark = light;
					best = p;
				}
			}
			return best;
		}
	}

	/** Nobody about: back to where it lay, and fold down. */
	private final class Hide extends Goal {
		Hide() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return getTarget() == null && state() != HIDE;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			setState(CREEP);
			if (lair != null && distanceToSqr(lair) > 4) getNavigation().moveTo(lair.x, lair.y, lair.z, 1.0);
		}

		@Override
		public void tick() {
			if (lair == null || distanceToSqr(lair) < 4 || getNavigation().isDone()) {
				if (onGround()) {
					hide();
					playSound(SoundEvents.SKELETON_STEP, 0.6f, 0.5f);
				}
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && (state() == HIDE || state() == FREEZE)) setState(CREEP);
		return hurt;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.SILVERFISH_STEP, 0.35f, 0.6f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return state() == HIDE || state() == FREEZE ? null : SoundEvents.SPIDER_AMBIENT;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 240;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.SILVERFISH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.SILVERFISH_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.55f + random.nextFloat() * 0.1f;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return !isPersistenceRequired() && super.removeWhenFarAway(distance);
	}

	static boolean bone(BlockState s) {
		return s.is(Blocks.BONE_BLOCK);
	}
}
