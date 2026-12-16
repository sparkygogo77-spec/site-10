package com.sparky.lanternring.boneyard;

import com.sparky.lanternring.moon.life.Hop;
import com.sparky.lanternring.moon.life.Mood;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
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
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bone picker: a hyena's hunch with a vulture's bare neck and a pair of ragged wings it cannot fly with. It lives on what
 * the skeletons left: it tears at bone, and anything that dies near it is eaten. Alone it is a coward and runs; three or more
 * and they cackle, ring their prey and dart in one at a time.
 */
public class BonePicker extends Monster {
	public static final int WANDER = 0, PICK = 1, ALERT = 2, SKULK = 3, BITE = 4, FLEE = 5, CACKLE = 6;
	/** How many make a pack brave. */
	public static final int PACK = 3;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(BonePicker.class, EntityDataSerializers.INT);

	public final Mood mood = new Mood(6, 5, 4, 6, 2, 3, 4);
	/** Wings: 0 folded, 1 flung open. */
	public float wings, wingsBefore;
	/** Server: ticks until it may dart in; true while it is the one darting. */
	private int dartWait = 40;
	boolean darting;

	public BonePicker(EntityType<? extends BonePicker> type, Level level) {
		super(type, level);
		xpReward = 5;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 14).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 3)
				.add(Attributes.FOLLOW_RANGE, 28).add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.SAFE_FALL_DISTANCE, 8);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new Pack());
		goalSelector.addGoal(2, new Scavenge());
		goalSelector.addGoal(3, new PickBone());
		goalSelector.addGoal(4, new RandomStrollGoal(this, 0.8, 50));
		targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (e, level) -> !(e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) && distanceToSqr(e) < (e.isCrouching() ? 81 : 256)));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, WANDER);
	}

	public int state() {
		return entityData.get(STATE);
	}

	void setState(int s) {
		if (state() != s) entityData.set(STATE, s);
	}

	/** Pickers within 16, itself included. */
	public int pack() {
		return level().getEntitiesOfClass(BonePicker.class, getBoundingBox().inflate(16), BonePicker::isAlive).size();
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide()) return;
		mood.tick(state());
		wingsBefore = wings;
		int s = state();
		float want = s == FLEE || s == CACKLE ? 1 : s == BITE ? 0.6f : s == ALERT ? 0.25f : 0;
		wings += (want - wings) * 0.25f;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (dartWait > 0) dartWait--;
		setAggressive(getTarget() != null);
	}

	private void bits(ServerLevel level, BlockState state, int n) {
		Vec3 at = position().add(getViewVector(1).multiply(1, 0, 1).scale(0.9));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, getY() + 0.2, at.z, n, 0.2, 0.15, 0.2, 0.08);
	}

	/** Alone it runs; as a pack it rings its prey and they dart in one at a time. */
	private final class Pack extends Goal {
		private int t, cackled = -1000;
		private Vec3 away;

		Pack() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			LivingEntity e = getTarget();
			return e != null && e.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			t = 0;
			away = null;
		}

		@Override
		public void stop() {
			darting = false;
			getNavigation().stop();
			setState(WANDER);
		}

		@Override
		public void tick() {
			LivingEntity e = getTarget();
			if (!(level() instanceof ServerLevel level) || e == null) return;
			t++;
			getLookControl().setLookAt(e, 30, 30);
			double d = distanceTo(e);
			int n = pack();
			if (state() == CACKLE) {
				getNavigation().stop();
				if (t > 22) setState(SKULK);
				return;
			}
			if (state() == BITE) {
				getNavigation().stop();
				face(e);
				if (t == 4 && d < 2.4 && hasLineOfSight(e) && e.hurtServer(level, damageSources().mobAttack(BonePicker.this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE))) {
					playSound(SoundEvents.FOX_BITE, 1, 0.7f);
					e.push(getViewVector(1).x * 0.25, 0.05, getViewVector(1).z * 0.25);
				}
				if (t > 9) {
					darting = false;
					dartWait = 50 + random.nextInt(50);
					// Back out to the ring with a hop and a flap.
					Vec3 back = position().subtract(e.position()).multiply(1, 0, 1).normalize();
					if (onGround()) Hop.leap(BonePicker.this, back.scale(0.45).add(0, 0.35, 0));
					playSound(SoundEvents.PARROT_FLY, 0.8f, 0.6f);
					go(SKULK);
				}
				return;
			}
			if (n < PACK) {
				// A coward alone: keep well away, flapping and hopping, until it has its pack about it.
				if (d < 11) {
					if (state() != FLEE) {
						go(FLEE);
						playSound(SoundEvents.PHANTOM_HURT, 0.7f, 1.6f);
					}
					if (away == null || t % 20 == 0 || getNavigation().isDone()) {
						away = DefaultRandomPos.getPosAway(BonePicker.this, 16, 7, e.position());
						if (away != null) getNavigation().moveTo(away.x, away.y, away.z, 1.45);
					}
					if (onGround() && t % 14 == 0) {
						Vec3 off = position().subtract(e.position()).multiply(1, 0, 1).normalize();
						Hop.leap(BonePicker.this, off.scale(0.4).add(0, 0.38, 0));
						playSound(SoundEvents.PARROT_FLY, 1, 0.55f);
					}
				} else {
					getNavigation().stop();
					go(ALERT);
				}
				return;
			}
			// Brave now. The first to see it calls the others in.
			if (tickCount - cackled > 300 && state() != SKULK) {
				cackled = tickCount;
				go(CACKLE);
				playSound(SoundEvents.WITCH_CELEBRATE, 1.4f, 1.5f);
				for (BonePicker o : level.getEntitiesOfClass(BonePicker.class, getBoundingBox().inflate(16)))
					if (o != BonePicker.this && o.getTarget() == null) o.setTarget(e);
				return;
			}
			setState(SKULK);
			boolean someoneIn = false;
			for (BonePicker o : level.getEntitiesOfClass(BonePicker.class, getBoundingBox().inflate(16))) someoneIn |= o != BonePicker.this && o.darting;
			if (!someoneIn && dartWait == 0 && hasLineOfSight(e)) darting = true;
			if (darting) {
				if (t % 4 == 0) getNavigation().moveTo(e, 1.55);
				// The path stops a block short of whoever stands there: run the last of it straight in.
				if (getNavigation().isDone()) getMoveControl().setWantedPosition(e.getX(), e.getY(), e.getZ(), 1.55);
				if (d < 2.2) {
					getNavigation().stop();
					playSound(SoundEvents.PHANTOM_HURT, 0.9f, 1.9f);
					go(BITE);
				}
				return;
			}
			// Ring it: each takes its own place round the prey and keeps circling slowly.
			double a = getId() * 2.39996 + tickCount * 0.012, r = 5.5;
			if (t % 10 == 0) getNavigation().moveTo(e.getX() + Math.cos(a) * r, e.getY(), e.getZ() + Math.sin(a) * r, 1.0);
		}

		private void go(int s) {
			setState(s);
			t = 0;
		}

		private void face(LivingEntity e) {
			float yaw = (float) (Mth.atan2(e.getZ() - getZ(), e.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
			setYRot(Mth.approachDegrees(getYRot(), yaw, 30));
			yBodyRot = getYRot();
		}
	}

	/** Meat on the ground, or what something dropped when it died: it goes over and eats it. */
	private final class Scavenge extends Goal {
		private ItemEntity food;
		private int t;

		Scavenge() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (getTarget() != null || tickCount % 10 != 0) return false;
			List<ItemEntity> near = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(12), i -> edible(i) && i.isAlive());
			if (near.isEmpty()) return false;
			food = near.get(0);
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return food != null && food.isAlive() && getTarget() == null && t < 300;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			t = 0;
			setState(WANDER);
			getNavigation().moveTo(food, 1.2);
		}

		@Override
		public void stop() {
			food = null;
			setState(WANDER);
		}

		@Override
		public void tick() {
			t++;
			// Another picker (or a player) may have had the last of it this tick.
			if (food == null || !food.isAlive() || food.getItem().isEmpty()) return;
			getLookControl().setLookAt(food);
			if (distanceToSqr(food) > 2.2) {
				if (t % 10 == 0) getNavigation().moveTo(food, 1.2);
				return;
			}
			getNavigation().stop();
			setState(PICK);
			if (level() instanceof ServerLevel level && t % 6 == 0) {
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food.getItem().getItem()), food.getX(), food.getY() + 0.2, food.getZ(), 4, 0.1, 0.1, 0.1, 0.06);
				playSound(SoundEvents.GENERIC_EAT.value(), 0.6f, 0.8f + random.nextFloat() * 0.2f);
			}
			if (t % 30 == 0) {
				food.getItem().shrink(1);
				heal(2);
				if (food.getItem().isEmpty()) food.discard();
			}
		}
	}

	static boolean edible(ItemEntity i) {
		var s = i.getItem();
		return s.is(ItemTags.MEAT) || s.is(Items.ROTTEN_FLESH) || s.is(Items.BONE) || s.is(Items.COD) || s.is(Items.SALMON);
	}

	/** Stood by bone it stops to tear at it: head down, bobbing, bits flying. */
	private final class PickBone extends Goal {
		private int left;
		private BlockPos bone;

		PickBone() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (getTarget() != null || !onGround() || random.nextInt(reducedTickDelay(60)) != 0) return false;
			bone = null;
			for (BlockPos p : BlockPos.betweenClosed(blockPosition().offset(-2, -1, -2), blockPosition().offset(2, 1, 2)))
				if (level().getBlockState(p).is(Blocks.BONE_BLOCK)) {
					bone = p.immutable();
					break;
				}
			return bone != null;
		}

		@Override
		public boolean canContinueToUse() {
			return left > 0 && getTarget() == null && hurtTime == 0;
		}

		@Override
		public void start() {
			left = 80 + random.nextInt(120);
			getNavigation().stop();
			setState(PICK);
		}

		@Override
		public void tick() {
			left--;
			getLookControl().setLookAt(bone.getX() + 0.5, bone.getY() + 0.5, bone.getZ() + 0.5);
			if (level() instanceof ServerLevel level && left % 9 == 0) {
				bits(level, Blocks.BONE_BLOCK.defaultBlockState(), 3);
				playSound(SoundEvents.BONE_BLOCK_HIT, 0.5f, 1.3f + random.nextFloat() * 0.3f);
			}
		}

		@Override
		public void stop() {
			setState(WANDER);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && pack() < PACK) dartWait = 0;
		return hurt;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.SKELETON_STEP, 0.25f, 1.4f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return state() == CACKLE ? null : random.nextInt(3) == 0 ? SoundEvents.WITCH_CELEBRATE : SoundEvents.PARROT_AMBIENT;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 160;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PHANTOM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.PHANTOM_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 1.25f + random.nextFloat() * 0.2f;
	}
}
