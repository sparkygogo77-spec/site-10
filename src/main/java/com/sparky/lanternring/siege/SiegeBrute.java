package com.sparky.lanternring.siege;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: the brute that leads the last wave: a Rotwalker grown huge (J's zombie rig at {@code brute_scale}, its own
 * plated texture), with two moves, each shown before it lands so a player can read it and get out of the way:
 *
 * <ul>
 * <li>SLAM: arms up over its head ({@code brute_tell_s}, a roar, the ground cracking in a ring round it at the slam's reach),
 * then both fists down: everyone in the ring is hurt and thrown, the blocks at its feet break up, and the screen shakes.</li>
 * <li>CHARGE: head down and a paw at the ground (the tell), then it runs straight at you three times as fast, through
 * anything built in its way, until it has gone its distance or hits what it cannot break.</li>
 * </ul>
 *
 * Its front is plated: blows from in front of it do {@code brute_front_share} of their damage (a clang and sparks say so).
 * Its back is not: while it turns on one player, the other gets behind it. It also smashes a gate's bars with its slam.
 */
public class SiegeBrute extends SiegeWalker {
	public static final int NONE = 0, TELL_SLAM = 1, SLAM = 2, TELL_CHARGE = 3, CHARGE = 4;
	private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(SiegeBrute.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> MOVE_AT = SynchedEntityData.defineId(SiegeBrute.class, EntityDataSerializers.INT);

	private int moveCd = 40;
	private Vec3 chargeDir = Vec3.ZERO;
	private double charged;
	private @Nullable LivingEntity mark;
	private int markCd;

	public SiegeBrute(EntityType<? extends SiegeBrute> type, Level level) {
		super(type, level);
		xpReward = 60;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return SiegeWalker.createAttributes().add(Attributes.MAX_HEALTH, 320).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.STEP_HEIGHT, 1.6);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOVE, NONE);
		builder.define(MOVE_AT, 0);
	}

	/** The move it is in (a tell, the move itself, or none) and the tick it began; the client poses it from these. */
	public int move() {
		return entityData.get(MOVE);
	}

	public int moveAt() {
		return entityData.get(MOVE_AT);
	}

	private void move(int m) {
		entityData.set(MOVE, m);
		entityData.set(MOVE_AT, tickCount);
	}

	@Override
	public void join(Siege siege, int role) {
		super.join(siege, Siege.BRUTE);
		SiegeSettings s = siege.s;
		var scale = getAttribute(Attributes.SCALE);
		if (scale != null) scale.setBaseValue(s.brute_scale);
		var hp = getAttribute(Attributes.MAX_HEALTH);
		double health = s.bruteHealth(siege.players().size());
		if (hp != null) hp.setBaseValue(health);
		setHealth((float) health);
		setRoll("walk", s.brute_speed, "walk_a");
		look(0);
		rise = 46;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		Siege g = siege;
		if (g == null || g.phase() == Siege.Phase.ENDED) {
			discard();
			return;
		}
		if (rise > 0) {
			super.customServerAiStep(level);
			if (rise == 0) {
				level.playSound(null, blockPosition(), SiegeSounds.ROAR, SoundSource.HOSTILE, 8f, 0.75f);
				g.shake(position(), 0.6f);
			}
			return;
		}
		if (actionTicks > 0) actionTicks--;
		if (moveCd > 0) moveCd--;
		int m = move(), age = tickCount - moveAt();
		int tell = g.s.ticks(g.s.brute_tell_s);
		switch (m) {
			case TELL_SLAM -> {
				goal = null;
				setState(IDLE);
				if (age % 4 == 0) ring(level, g.s.brute_slam_radius * Math.min(1, age / (double) tell));
				if (age >= tell) slam(level, g);
				return;
			}
			case SLAM -> {
				setState(IDLE);
				if (age >= 14) move(NONE);
				return;
			}
			case TELL_CHARGE -> {
				goal = null;
				setState(IDLE);
				if (mark != null) {
					Vec3 d = mark.position().subtract(position()).multiply(1, 0, 1);
					if (d.lengthSqr() > 0.01) chargeDir = d.normalize();
					faceToward(position().add(chargeDir));
				}
				if (age % 5 == 0) {
					var below = level.getBlockState(blockPosition().below());
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), getX() + chargeDir.x * -0.8, getY() + 0.1, getZ() + chargeDir.z * -0.8, 10, 0.3, 0.05, 0.3, 0.12);
					level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 1.4f, 0.6f);
				}
				if (age >= (int) (tell * 0.8)) {
					move(CHARGE);
					charged = 0;
					level.playSound(null, blockPosition(), SiegeSounds.ROAR, SoundSource.HOSTILE, 6f, 1.1f);
				}
				return;
			}
			case CHARGE -> {
				setState(WALK);
				goal = null;
				return;
			}
			default -> {
			}
		}
		// Whom it is after: players first, then anyone standing.
		if (--markCd <= 0 || mark == null || !mark.isAlive()) {
			markCd = 20;
			mark = g.prey(this, 64);
		}
		LivingEntity who = mark;
		// Outside, with a gate shut in front of it: it slams the bars.
		if (!g.site.inside(blockPosition())) {
			SiegeSite.Gate gate = nearestGate(g);
			if (gate != null && shut(level, gate) && (who == null || distanceTo(who) > 10)) {
				BlockPos at = gate.ground().relative(gate.out(), 2);
				if (horizontal(Vec3.atBottomCenterOf(at)) > 1.6) {
					setState(WALK);
					walkTo(Vec3.atBottomCenterOf(at), 10, false);
				} else if (moveCd == 0) startSlam(level);
				return;
			}
		}
		if (who != null && moveCd == 0) {
			double d = distanceTo(who);
			if (d < g.s.brute_slam_radius * 0.75) {
				startSlam(level);
				return;
			}
			if (d > 7 && d < 24 && hasLineOfSight(who)) {
				move(TELL_CHARGE);
				chargeDir = who.position().subtract(position()).multiply(1, 0, 1).normalize();
				level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2f, 0.6f);
				g.call("It's lowering its head... it's going to charge!");
				return;
			}
		}
		hunt(level, g, who);
	}

	private boolean shut(ServerLevel level, SiegeSite.Gate gate) {
		for (BlockPos p : gate.opening()) if (p.getY() - gate.ground().getY() <= 1 && !level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return true;
		return false;
	}

	private void startSlam(ServerLevel level) {
		move(TELL_SLAM);
		goal = null;
		level.playSound(null, blockPosition(), SiegeSounds.ROAR, SoundSource.HOSTILE, 6f, 0.9f);
		if (siege != null) siege.call("Its arms are up... get clear!");
	}

	/** The cracks it shows on the ground before a slam: where it will reach. */
	private void ring(ServerLevel level, double r) {
		var below = level.getBlockState(blockPosition().below());
		int n = (int) (6 + r * 5);
		for (int i = 0; i < n; i++) {
			double a = i * Math.PI * 2 / n;
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), getX() + Math.cos(a) * r, getY() + 0.05, getZ() + Math.sin(a) * r, 2, 0.05, 0, 0.05, 0.02);
		}
		level.sendParticles(ParticleTypes.CRIMSON_SPORE, getX(), getY() + getBbHeight() * 0.9, getZ(), 4, 0.6, 0.3, 0.6, 0.01);
	}

	private void slam(ServerLevel level, Siege g) {
		move(SLAM);
		moveCd = 50 + random.nextInt(30);
		act();
		actionTicks = 12;
		double r = g.s.brute_slam_radius;
		level.playSound(null, blockPosition(), SiegeSounds.SLAM, SoundSource.HOSTILE, 8f, 0.9f);
		level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 3, r * 0.3, 0.1, r * 0.3, 0);
		var below = level.getBlockState(blockPosition().below());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), getX(), getY() + 0.2, getZ(), 80, r * 0.4, 0.2, r * 0.4, 0.3);
		g.shake(position(), 1f);
		List<LivingEntity> hit = level.getEntitiesOfClass(LivingEntity.class, new AABB(position(), position()).inflate(r, 3, r), e -> e != this && e.isAlive() && !(e instanceof SiegeMob) && !g.isDowned(e));
		for (LivingEntity e : hit) {
			double d = e.position().distanceTo(position());
			if (d > r) continue;
			float dmg = (float) (g.s.brute_slam_damage * (1 - 0.5 * d / r));
			e.hurtServer(level, damageSources().mobAttack(this), dmg);
			Vec3 push = e.position().subtract(position()).multiply(1, 0, 1);
			push = push.lengthSqr() < 1e-4 ? new Vec3(0, 0, 0) : push.normalize().scale(1.1 * (1 - d / r) + 0.3);
			e.push(push.x, 0.55, push.z);
			if (e instanceof ServerPlayer p) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
		}
		// The ground and anything built round its fists breaks up; a gate's bars give.
		BlockPos at = blockPosition();
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -1; dy <= 3; dy++) {
			BlockPos p = at.offset(dx, dy, dz);
			if (level.getBlockState(p).isAir() || p.equals(at.below())) continue;
			if (dy == -1 && random.nextFloat() < 0.4f || dy >= 0 && Math.abs(dx) + Math.abs(dz) <= 3) for (int k = 0; k < (dy >= 0 ? 3 : 1); k++) g.blow(p, 0.55, this, position().add(0, 1, 0), k == 0 && random.nextInt(8) == 0);
		}
	}

	@Override
	public void travel(Vec3 input) {
		if (!level().isClientSide() && siege != null && move() == CHARGE) {
			charge((ServerLevel) level(), siege);
			return;
		}
		super.travel(input);
	}

	/** One tick of the charge: on along its line, breaking what is built in its way, throwing whoever it meets. */
	private void charge(ServerLevel level, Siege g) {
		double step = g.s.brute_speed * 3 / 20;
		Vec3 ahead = position().add(chargeDir.scale(getBbWidth() * 0.6 + 0.4));
		boolean blocked = false;
		for (int y = 0; y <= Math.ceil(getBbHeight()) - 1; y++) {
			BlockPos p = BlockPos.containing(ahead.x, getY() + y + 0.1, ahead.z);
			var st = level.getBlockState(p);
			if (st.getCollisionShape(level, p).isEmpty()) continue;
			if (y == 0 && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
			if (st.getDestroySpeed(level, p) < 0 || st.getDestroySpeed(level, p) > 20) blocked = true;
			else for (int k = 0; k < 3; k++) g.blow(p, 0.7, this, position().add(0, 1, 0), k == 0 && y == 0);
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.4), e -> e != this && e.isAlive() && !(e instanceof SiegeMob) && !g.isDowned(e))) {
			e.hurtServer(level, damageSources().mobAttack(this), (float) g.s.brute_charge_damage);
			e.push(chargeDir.x * 1.6, 0.5, chargeDir.z * 1.6);
			if (e instanceof ServerPlayer p) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
			blocked = true;
		}
		if (tickCount % 3 == 0) level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 2f, 0.7f);
		faceToward(position().add(chargeDir));
		double vy = getDeltaMovement().y;
		if (onGround() && vy < 0) vy = 0;
		vy = (vy - 0.08) * 0.98;
		move(MoverType.SELF, new Vec3(chargeDir.x * step, vy, chargeDir.z * step));
		setDeltaMovement(0, onGround() ? 0 : vy, 0);
		charged += step;
		if (blocked || charged > 24 || horizontalCollision && charged > 2) {
			move(NONE);
			moveCd = 60;
			g.shake(position(), 0.5f);
			level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 1.5f, 0.7f);
		}
	}

	/** Its plate: from in front, a blow does brute_front_share of its damage. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		Siege g = siege;
		Vec3 from = source.getSourcePosition();
		if (g != null && from != null && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			Vec3 look = Vec3.directionFromRotation(0, getYRot()), to = from.subtract(position()).multiply(1, 0, 1);
			if (to.lengthSqr() > 1e-4 && look.dot(to.normalize()) > 0.35) {
				amount *= (float) g.s.brute_front_share;
				level.playSound(null, getX(), getY() + 2, getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.5f, 1.6f + random.nextFloat() * 0.3f);
				level.sendParticles(ParticleTypes.CRIT, from.x * 0.3 + getX() * 0.7, getY() + getBbHeight() * 0.6, from.z * 0.3 + getZ() * 0.7, 6, 0.2, 0.3, 0.2, 0.2);
			}
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getAmbientSound() {
		return SoundEvents.RAVAGER_AMBIENT;
	}
}
