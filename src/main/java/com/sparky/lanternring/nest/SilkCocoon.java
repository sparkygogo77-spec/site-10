package com.sparky.lanternring.nest;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A villager the brood has wrapped in silk and hung in an alcove, alive: the face shows through a tear and the cocoon jerks
 * when someone comes near. Cut it (any blow, or shears) and it splits; the villager steps out and is grateful.
 */
public class SilkCocoon extends Mob {
	public static final int HANGING = 0, STRUGGLING = 1, SPLIT = 2;
	/** The state as this client eases between them (the drawing's weights). */
	public final com.sparky.lanternring.moon.life.Mood mood = new com.sparky.lanternring.moon.life.Mood(4, 4, 3);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(SilkCocoon.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> CUTS = SynchedEntityData.defineId(SilkCocoon.class, EntityDataSerializers.INT);
	private int t;
	private @Nullable Villager freed;

	public SilkCocoon(EntityType<? extends SilkCocoon> type, Level level) {
		super(type, level);
		setNoAi(true);
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 10).add(Attributes.KNOCKBACK_RESISTANCE, 1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, HANGING);
		builder.define(CUTS, 0);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public int cuts() {
		return entityData.get(CUTS);
	}

	public int ticksInState() {
		return t;
	}

	/** The villager it let go (tests). */
	public @Nullable Villager freed() {
		return freed;
	}

	private void setState(int s) {
		if (state() != s) {
			entityData.set(STATE, s);
			t = 0;
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) mood.tick(Math.max(0, Math.min(2, state())));
		if (!(level() instanceof ServerLevel level)) return;
		t++;
		switch (state()) {
			case HANGING -> {
				Player p = level.getNearestPlayer(this, 6);
				if (p != null && !p.isSpectator()) setState(STRUGGLING);
			}
			case STRUGGLING -> {
				if (t % 30 == 0) playSound(SoundEvents.VILLAGER_HURT, 0.7f, 0.7f);   // muffled, through the silk
				Player p = level.getNearestPlayer(this, 9);
				if (p == null && t > 60) setState(HANGING);
			}
			case SPLIT -> {
				if (t == 12) {
					Villager v = EntityTypes.VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (v != null) {
						v.snapTo(getX(), getY(), getZ(), getYRot(), 0);
						v.setPersistenceRequired();
						level.addFreshEntity(v);
						freed = v;
						level.playSound(null, getX(), getY(), getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.2f, 1f);
						level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.6, getZ(), 12, 0.4, 0.4, 0.4, 0);
						NestFights.rescued(level, this, v);
					}
				}
				if (t >= 40) discard();
			}
			default -> {
			}
		}
	}

	/** One stroke of a blade or the shears. */
	public void cut(Player by) {
		if (!(level() instanceof ServerLevel level) || state() == SPLIT) return;
		entityData.set(CUTS, cuts() + 1);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1f, 0.7f + 0.15f * cuts());
		level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 1.2, getZ(), 14, 0.3, 0.6, 0.3, 0.02);
		if (cuts() >= NestSettings.COCOON_CUTS.i()) {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.4f, 0.6f);
			setState(SPLIT);
		} else {
			setState(STRUGGLING);
		}
	}

	@Override
	protected InteractionResult mobInteract(Player by, InteractionHand hand) {
		if (!by.getItemInHand(hand).is(net.minecraft.world.item.Items.SHEARS)) return InteractionResult.PASS;
		if (!level().isClientSide()) cut(by);
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
		if (source.getEntity() instanceof Player by) cut(by);
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
