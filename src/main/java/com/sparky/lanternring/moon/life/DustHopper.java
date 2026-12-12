package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.moon.MoonBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The dust hopper: all ears and hind feet. Small herds graze the moon dust, sit up when somebody comes near, and go in long
 * slow bounds when he comes too near (sneak and they stay). They sleep curled up in the moon's night and love moon ice.
 */
public class DustHopper extends Animal {
	public static final int IDLE = 0, GRAZE = 1, ALERT = 2, SLEEP = 3, GROOM = 4;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(DustHopper.class, EntityDataSerializers.INT);

	/** For the drawing: what it does, how much it is in the air, how it goes up or down. */
	public final Mood mood = new Mood(6, 8, 4, 16, 8);
	public float air, airBefore, lift, liftBefore;
	private int busy;

	public DustHopper(EntityType<? extends DustHopper> type, Level level) {
		super(type, level);
		moveControl = new Hop.Control(this);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.SAFE_FALL_DISTANCE, 40).add(Attributes.STEP_HEIGHT, 1);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new PanicGoal(this, 1.8));
		goalSelector.addGoal(2, new AvoidEntityGoal<>(this, RilleStalker.class, 14, 1.5, 1.8));
		goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class, p -> scary((Player) p), 6, 1.4, 1.7, p -> true));
		goalSelector.addGoal(4, new BreedGoal(this, 1));
		goalSelector.addGoal(5, new TemptGoal(this, 1.1, this::isFood, false));
		goalSelector.addGoal(6, new FollowParentGoal(this, 1.2));
		goalSelector.addGoal(7, new RandomStrollGoal(this, 1, 90) {
			@Override
			public boolean canUse() {
				return state() != SLEEP && super.canUse();
			}
		});
	}

	private boolean scary(Player p) {
		return !p.isSpectator() && !p.isCreative() && !p.isCrouching() && !isFood(p.getMainHandItem()) && !isFood(p.getOffhandItem());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, IDLE);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void setState(int s, int ticks) {
		entityData.set(STATE, s);
		busy = ticks;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (busy > 0) busy--;
		boolean still = getNavigation().isDone() && onGround();
		if (!still || hurtTime > 0) {
			if (state() != IDLE) setState(IDLE, 10);
			return;
		}
		if (tickCount % 10 == 0 && state() != ALERT) {
			Player near = level.getNearestPlayer(getX(), getY(), getZ(), state() == SLEEP ? 5 : 12, p -> p instanceof Player q && scary(q));
			if (near != null) {
				setState(ALERT, 50);
				getLookControl().setLookAt(near, 60, 40);
				playSound(SoundEvents.RABBIT_AMBIENT, 0.7f, 0.7f);
				return;
			}
		}
		if (state() == ALERT) {
			Player near = level.getNearestPlayer(this, 14);
			if (near != null) getLookControl().setLookAt(near, 30, 40);
		}
		if (state() == GRAZE && tickCount % 9 == 0) {
			BlockState under = level.getBlockState(blockPosition().below());
			if (!under.isAir()) {
				var at = position().add(getViewVector(1).multiply(1, 0, 1).scale(0.6));
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), at.x, at.y + 0.05, at.z, 3, 0.08, 0, 0.08, 0.01);
			}
		}
		if (busy > 0) return;
		boolean night = MoonMobs.isNight(level);
		int pick = random.nextInt(10);
		if (night && pick < 7) setState(SLEEP, 400 + random.nextInt(400));
		else if (pick < 5) setState(GRAZE, 40 + random.nextInt(80));
		else if (pick == 5) setState(GROOM, 50);
		else setState(IDLE, 30 + random.nextInt(60));
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide()) return;
		mood.tick(state());
		airBefore = air;
		liftBefore = lift;
		boolean up = !onGround() && Math.abs(getY() - yo) > 0.005;
		air += ((up ? 1 : 0) - air) * (up ? 0.6f : 0.45f);
		lift += ((float) Math.max(-1, Math.min(1, (getY() - yo) * 5)) - lift) * 0.5f;
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(MoonBlocks.ICE.asItem());
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
		return MoonMobs.HOPPER.create(level, EntitySpawnReason.BREEDING);
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.RABBIT_JUMP, 0.12f, 0.8f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return state() == SLEEP ? null : SoundEvents.RABBIT_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RABBIT_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RABBIT_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return isBaby() ? 1.25f : 0.8f;
	}

	/** Stalkers go for the nearest one. */
	public static boolean prey(LivingEntity e) {
		return e instanceof DustHopper;
	}
}
