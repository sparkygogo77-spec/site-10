package com.sparky.lanternring.nest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * What the Queen spits: a ball of web that wraps the player it hits ({@link WebWrap}) and sticks web to what it misses, or a
 * ball of acid that burns the one it hits and pools on the floor (poison to stand in). A solid little ball of cubes, seen by
 * every player (the server moves it, the game syncs it).
 */
public class NestSpit extends ThrowableProjectile {
	private static final EntityDataAccessor<Boolean> ACID = SynchedEntityData.defineId(NestSpit.class, EntityDataSerializers.BOOLEAN);

	public NestSpit(EntityType<? extends NestSpit> type, Level level) {
		super(type, level);
	}

	public NestSpit(Level level, LivingEntity owner, boolean acid) {
		super(Nest.SPIT, level);
		setOwner(owner);
		entityData.set(ACID, acid);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(ACID, false);
	}

	public boolean acid() {
		return entityData.get(ACID);
	}

	@Override
	protected double getDefaultGravity() {
		return acid() ? 0.035 : 0.012;
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level) {
			if (acid()) level.sendParticles(new DustParticleOptions(0x49B81C, 1.2f), getX(), getY(), getZ(), 1, 0.05, 0.05, 0.05, 0);
			else if (tickCount % 2 == 0) level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY(), getZ(), 2, 0.05, 0.05, 0.05, 0);
			if (tickCount > 120) discard();
		}
	}

	@Override
	protected boolean canHitEntity(Entity e) {
		return super.canHitEntity(e) && !(e instanceof BroodQueen) && !(e instanceof WebWrap) && !(e instanceof EggSac) && !(e instanceof SilkCocoon);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (!(level() instanceof ServerLevel level) || !(hit.getEntity() instanceof LivingEntity e)) return;
		Entity owner = getOwner();
		if (acid()) {
			e.hurtServer(level, damageSources().mobProjectile(this, owner instanceof LivingEntity l ? l : null), NestSettings.ACID_DAMAGE.f());
			e.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 1), owner);
		} else if (e instanceof Player p && !p.isSpectator() && !p.getAbilities().instabuild) {
			WebWrap.wrap(level, p);
		} else {
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 80, 4), owner);
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (!(level() instanceof ServerLevel level) || acid()) return;
		// A miss sticks: the hall slowly fills with her web.
		BlockPos at = hit.getBlockPos().relative(hit.getDirection());
		if (level.getBlockState(at).isAir()) level.setBlock(at, Blocks.COBWEB.defaultBlockState(), 3);
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (!(level() instanceof ServerLevel level)) return;
		if (acid()) {
			AreaEffectCloud pool = new AreaEffectCloud(level, getX(), getY(), getZ());
			if (getOwner() instanceof LivingEntity l) pool.setOwner(l);
			pool.setRadius(NestSettings.ACID_RADIUS.f());
			pool.setRadiusOnUse(-0.1f);
			pool.setWaitTime(4);
			pool.setDuration(NestSettings.ACID_POOL.ticks());
			pool.setCustomParticle(new DustParticleOptions(0x7CF23A, 1.4f));
			pool.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 1));
			level.addFreshEntity(pool);
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 0.9f, 1.6f);
		} else {
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1f, 1.4f);
			level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY(), getZ(), 20, 0.4, 0.4, 0.4, 0.02);
		}
		discard();
	}
}
