package com.sparky.lanternring.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: a Dread Runner of the horde, the gaunt fear-thing of the Yellow Lantern's blast (its rig and kill clips,
 * drawn by SiegeRunnerRenderer at {@code runner_scale}) turned loose on its own. It comes out of the dark in a smear of black,
 * sprints at the wall, crouches low and snarls (the tell), and bursts through: a hole two wide and three high, cut through
 * the wall and what is behind it. Inside it hunts, and leaps on whoever it reaches with one of its kill clips.
 */
public class SiegeRunner extends Monster implements SiegeMob {
	public static final int RUN = 0, CROUCH = 1, BURST = 2, POUNCE = 3;
	private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(SiegeRunner.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> MODE_AT = SynchedEntityData.defineId(SiegeRunner.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> CLIP = SynchedEntityData.defineId(SiegeRunner.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(SiegeRunner.class, EntityDataSerializers.FLOAT);

	private @Nullable Siege siege;
	private int role = Siege.RUNNER, cd, preyCd, repath;
	private @Nullable LivingEntity prey;
	private @Nullable BlockPos stand;
	private Direction in = Direction.NORTH;
	/** Getting no nearer its stand (rough ground, a house in the way): how long, and the nearest it got. */
	private int stuck;
	private double nearest = Double.MAX_VALUE;
	private @Nullable Vec3 goal;
	private boolean goalDirect;
	/** Its stride for the client: blocks run. */
	public float ran, ranO;

	public SiegeRunner(EntityType<? extends SiegeRunner> type, Level level) {
		super(type, level);
		xpReward = 8;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 44).add(Attributes.ATTACK_DAMAGE, 7).add(Attributes.FOLLOW_RANGE, 64)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.6).add(Attributes.STEP_HEIGHT, 1.1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MODE, RUN);
		builder.define(MODE_AT, 0);
		builder.define(CLIP, 0);
		builder.define(SIZE, 0.72f);
	}

	public int mode() {
		return entityData.get(MODE);
	}

	public int modeAt() {
		return entityData.get(MODE_AT);
	}

	/** Which kill clip its pounce plays. */
	public int clip() {
		return entityData.get(CLIP);
	}

	/** How big it is drawn, against the Yellow Lantern's runner. */
	public float size() {
		return entityData.get(SIZE);
	}

	private void mode(int m) {
		entityData.set(MODE, m);
		entityData.set(MODE_AT, tickCount);
	}

	@Override
	public @Nullable Siege siege() {
		return siege;
	}

	@Override
	public int role() {
		return role;
	}

	@Override
	public void join(Siege siege, int role) {
		this.siege = siege;
		this.role = role;
		var hp = getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.setBaseValue(siege.s.runner_health);
		setHealth((float) siege.s.runner_health);
		var scale = getAttribute(Attributes.SCALE);
		if (scale != null) scale.setBaseValue(siege.s.runner_scale / 0.72);
		entityData.set(SIZE, (float) siege.s.runner_scale);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		Siege g = siege;
		if (g == null || g.phase() == Siege.Phase.ENDED) {
			discard();
			return;
		}
		if (tickCount == 2) {
			level.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 1.4, getZ(), 30, 0.5, 0.9, 0.5, 0.02);
			level.playSound(null, blockPosition(), SiegeSounds.SNARL, SoundSource.HOSTILE, 3f, 1f);
		}
		if (cd > 0) cd--;
		int m = mode(), age = tickCount - modeAt();
		if (m == CROUCH) {
			goal = null;
			if (age >= 22) burst(level, g);
			return;
		}
		if (m == BURST || m == POUNCE) {
			goal = null;
			if (age >= (m == POUNCE ? 18 : 10)) mode(RUN);
			return;
		}
		if (--preyCd <= 0) {
			preyCd = 10;
			prey = g.prey(this, role == Siege.HUNT ? 48 : 9);
		}
		LivingEntity who = prey;
		if (who != null && (role == Siege.HUNT || distanceTo(who) < 9)) {
			double reach = 1.4 + getBbWidth() * 0.5;
			if (distanceTo(who) < reach + 0.6 && Math.abs(who.getY() - getY()) < 2.5 && cd == 0) {
				pounce(level, g, who);
				return;
			}
			go(who.position(), 5);
			return;
		}
		if (role == Siege.HUNT) {
			go(Vec3.atBottomCenterOf(g.site.heart()), 12);
			return;
		}
		// To its stretch of wall, then through it.
		if (stand == null) {
			BlockPos w = g.site.wallCell(blockPosition());
			in = g.site.sideOf(w.getX(), w.getZ()).getOpposite();
			w = w.relative(in.getClockWise(), Math.floorMod(getId() * 5, 11) - 5);
			stand = w.relative(in.getOpposite(), 2).atY(getBlockY());
		}
		Vec3 at = Vec3.atBottomCenterOf(stand);
		double far = horizontal(at);
		if (far < nearest - 0.5) {
			nearest = far;
			stuck = 0;
		} else stuck++;
		// Stuck near the wall: it bursts through whatever is in front of it from here.
		boolean blocked = stuck > 60 && far < 10;
		if (far > 1.5 && !(horizontalCollision && far < 4) && !blocked) {
			go(at, 10);
			return;
		}
		if (cd == 0) {
			mode(CROUCH);
			stuck = 0;
			nearest = Double.MAX_VALUE;
			goal = null;
			faceToward(position().add(Vec3.atLowerCornerOf(in.getUnitVec3i())));
			level.playSound(null, blockPosition(), SiegeSounds.SNARL, SoundSource.HOSTILE, 3f, 0.8f);
		}
	}

	/** Through the wall: a hole two wide and three high, three deep, and on in. */
	private void burst(ServerLevel level, Siege g) {
		mode(BURST);
		cd = 50;
		Direction side = in.getClockWise();
		BlockPos base = blockPosition();
		boolean through = true;
		for (int k = 1; k <= 4; k++) for (int a = 0; a <= 1; a++) for (int h = 0; h <= 2; h++) {
			BlockPos p = base.relative(in, k).relative(side, a).above(h);
			if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
			for (int n = 0; n < 4; n++) g.blow(p, 0.9, this, position().add(0, 1, 0), n == 0 && h == 1 && a == 0);
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) through = false;
		}
		level.playSound(null, blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 2f, 0.5f);
		level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2f, 1.4f);
		level.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 1.2, getZ(), 20, 0.6, 0.8, 0.6, 0.05);
		g.shake(position(), 0.5f);
		Vec3 push = Vec3.atLowerCornerOf(in.getUnitVec3i()).scale(0.9);
		setDeltaMovement(push.x, 0.1, push.z);
		if (through) {
			role = Siege.HUNT;
			g.call("A Dread Runner's burst through the wall!");
		}
	}

	private void pounce(ServerLevel level, Siege g, LivingEntity who) {
		mode(POUNCE);
		entityData.set(CLIP, random.nextInt(4));
		cd = 26;
		faceToward(who.position());
		if (who.hurtServer(level, damageSources().mobAttack(this), (float) g.s.runner_damage)) {
			Vec3 d = who.position().subtract(position()).multiply(1, 0, 1).normalize();
			who.push(d.x * 0.7, 0.35, d.z * 0.7);
		}
		level.playSound(null, blockPosition(), SoundEvents.PHANTOM_BITE, SoundSource.HOSTILE, 1.5f, 0.6f);
	}

	// ---- moving ---------------------------------------------------------------------------------------------------------

	private void go(Vec3 to, int every) {
		if (goal == null || goalDirect || --repath <= 0 || goal.distanceToSqr(to) > 1) {
			goal = to;
			goalDirect = false;
			repath = every;
			getNavigation().moveTo(to.x, to.y, to.z, 1.0);
		}
	}

	private double horizontal(Vec3 p) {
		double dx = p.x - getX(), dz = p.z - getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	private void faceToward(Vec3 at) {
		double dx = at.x - getX(), dz = at.z - getZ();
		if (dx * dx + dz * dz < 1e-6) return;
		float yaw = (float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90f;
		setYRot(yaw);
		yBodyRot = yaw;
		setYHeadRot(yaw);
	}

	@Override
	public void travel(Vec3 input) {
		ranO = ran;
		if (level().isClientSide() || siege == null) {
			super.travel(input);
			return;
		}
		double vy = getDeltaMovement().y, hx = getDeltaMovement().x * 0.6, hz = getDeltaMovement().z * 0.6;
		Vec3 want = null;
		if (goal != null && mode() == RUN) {
			Path p = getNavigation().getPath();
			want = p != null && !p.isDone() && horizontal(goal) > 1.2 ? p.getNextEntityPos(this) : goal;
		}
		double step = siege.s.runner_speed / 20.0;
		if (want != null) {
			double dx = want.x - getX(), dz = want.z - getZ(), len = Math.sqrt(dx * dx + dz * dz);
			if (len > 1e-4) {
				double s = Math.min(step, len);
				hx = dx / len * s;
				hz = dz / len * s;
				faceToward(new Vec3(want.x, getY(), want.z));
			}
		}
		if (onGround() && vy < 0) vy = 0;
		vy = (vy - 0.08) * 0.98;
		Vec3 before = position();
		move(MoverType.SELF, new Vec3(hx, vy, hz));
		Vec3 moved = position().subtract(before);
		ran += (float) Math.sqrt(moved.x * moved.x + moved.z * moved.z);
		boolean blocked = want != null && horizontalCollision && onGround();
		setDeltaMovement(Math.abs(hx) > step * 1.05 ? hx : 0, onGround() || verticalCollision ? 0 : vy, Math.abs(hz) > step * 1.05 ? hz : 0);
		if (blocked) setDeltaMovement(0, 0.46, 0);
	}

	@Override
	public void tick() {
		if (level().isClientSide()) ranO = ran;
		super.tick();
		if (level().isClientSide()) {
			double dx = getX() - xo, dz = getZ() - zo;
			ran += (float) Math.sqrt(dx * dx + dz * dz);
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getAmbientSound() {
		return SoundEvents.PHANTOM_AMBIENT;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PHANTOM_HURT;
	}

	@Override
	protected net.minecraft.sounds.SoundEvent getDeathSound() {
		return SoundEvents.PHANTOM_DEATH;
	}
}
