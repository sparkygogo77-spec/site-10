package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonBlocks;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The shellback: a slow grazer with a piece of the moon for a back. Three clumps of moonstone grow in its craters; a
 * pickaxe takes one at a time and they grow again. Hit it and it draws in head and legs and drops its shell to the ground,
 * and almost nothing gets through until it looks out again.
 */
public class Shellback extends Animal {
	public static final int IDLE = 0, GRAZE = 1, HIDE = 2, PEEK = 3, SLEEP = 4;
	private static final int REGROW = 5000;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Shellback.class, EntityDataSerializers.INT);
	/** One bit for each clump of moonstone. */
	private static final EntityDataAccessor<Integer> STONES = SynchedEntityData.defineId(Shellback.class, EntityDataSerializers.INT);

	public final Mood mood = new Mood(8, 10, 5, 14, 20);
	private int busy;
	private final int[] regrow = new int[3];

	public Shellback(EntityType<? extends Shellback> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 34).add(Attributes.MOVEMENT_SPEED, 0.13).add(Attributes.ARMOR, 8)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.8).add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.SAFE_FALL_DISTANCE, 20);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new Goal() {
			{
				setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
			}

			@Override
			public boolean canUse() {
				return state() == HIDE || state() == PEEK || state() == SLEEP;
			}

			@Override
			public void start() {
				getNavigation().stop();
			}
		});
		goalSelector.addGoal(2, new BreedGoal(this, 1));
		goalSelector.addGoal(3, new TemptGoal(this, 1.2, this::isFood, false));
		goalSelector.addGoal(4, new FollowParentGoal(this, 1.2));
		goalSelector.addGoal(5, new RandomStrollGoal(this, 1, 120));
		goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 7));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, IDLE);
		builder.define(STONES, 7);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void setState(int s, int ticks) {
		entityData.set(STATE, s);
		busy = ticks;
	}

	public boolean stone(int i) {
		return (entityData.get(STONES) >> i & 1) != 0;
	}

	public int stones() {
		return Integer.bitCount(entityData.get(STONES));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
		entityData.set(STONES, 1 + random.nextInt(7));
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (!isBaby()) {
			for (int i = 0; i < 3; i++) {
				if (stone(i) || ++regrow[i] < REGROW) continue;
				regrow[i] = 0;
				entityData.set(STONES, entityData.get(STONES) | 1 << i);
				playSound(SoundEvents.AMETHYST_CLUSTER_PLACE, 0.8f, 1.2f);
			}
		}
		if (busy > 0 && --busy > 0) {
			if (state() != HIDE && state() != SLEEP && state() != IDLE && !getNavigation().isDone()) setState(IDLE, 20);
			return;
		}
		switch (state()) {
			case HIDE -> {
				Player near = level.getNearestPlayer(this, 4);
				if (near != null && !near.isCrouching() && random.nextInt(3) > 0) busy = 30;
				else {
					setState(PEEK, 50);
					playSound(SoundEvents.ARMADILLO_PEEK, 0.8f, 0.6f);
				}
			}
			case PEEK, SLEEP, GRAZE -> setState(IDLE, 40 + random.nextInt(60));
			default -> {
				if (!getNavigation().isDone() || !onGround()) busy = 20;
				else if (MoonMobs.isNight(level) && random.nextInt(3) > 0) setState(SLEEP, 500 + random.nextInt(500));
				else if (random.nextInt(2) == 0) setState(GRAZE, 80 + random.nextInt(80));
				else busy = 40;
			}
		}
	}

	private void hide(int ticks) {
		if (state() != HIDE) playSound(SoundEvents.ARMADILLO_ROLL, 1, 0.5f);
		setState(HIDE, ticks);
		getNavigation().stop();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean shut = state() == HIDE && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(DamageTypeTags.BYPASSES_ARMOR);
		if (shut) playSound(SoundEvents.ARMADILLO_HURT_REDUCED, 1, 0.6f);
		boolean hurt = super.hurtServer(level, source, shut ? amount * 0.12f : amount);
		if (isAlive() && source.getEntity() != null) hide(120);
		return hurt;
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!isBaby() && stones() > 0 && held.is(ItemTags.PICKAXES)) {
			if (player instanceof ServerPlayer server && level() instanceof ServerLevel level) {
				int i = 0;
				while (!stone(i)) i++;
				entityData.set(STONES, entityData.get(STONES) & ~(1 << i));
				regrow[i] = 0;
				ItemStack shards = new ItemStack(MoonGear.MOONSTONE, 1 + random.nextInt(2));
				spawnAtLocation(level, shards, 1.3f);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(shards)), getX(), getY() + 1.4, getZ(), 18, 0.4, 0.2, 0.4, 0.08);
				playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2f, 0.9f);
				held.hurtAndBreak(1, player, hand.asEquipmentSlot());
				hide(70);
				WhatsNew.done(server, "moon.shellback");
			}
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) mood.tick(state());
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putInt("Stones", entityData.get(STONES));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		entityData.set(STONES, in.getIntOr("Stones", 7) & 7);
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(MoonBlocks.ICE.asItem());
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
		Shellback young = MoonMobs.SHELLBACK.create(level, EntitySpawnReason.BREEDING);
		if (young != null) young.entityData.set(STONES, 0);
		return young;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.TURTLE_SHAMBLE, 0.5f, 0.6f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return state() == HIDE || state() == SLEEP ? null : SoundEvents.CAMEL_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.TURTLE_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.TURTLE_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return isBaby() ? 1.1f : 0.55f;
	}
}
