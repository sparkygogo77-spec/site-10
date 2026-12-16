package com.sparky.lanternring.boneyard;

import com.sparky.lanternring.moon.life.Mood;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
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
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The marrow hoarder: a heavy six-limbed beast armoured in bone that sleeps curled on the treasure in a skeleton's skull. It
 * listens in its sleep. Everyone near the hoard adds to the noise it hears: sprinting most, walking some, standing about a
 * little (linger and it stirs), creeping nothing; breaking blocks and opening chests a lot. The noise fades by itself. Over 40 it
 * stirs and opens an eye; at 100, or hurt, it wakes, roars and hunts. With nobody near for ten seconds it goes back and sleeps.
 */
public class MarrowHoarder extends Monster {
	public static final int SLEEP = 0, STIR = 1, WAKE = 2, PROWL = 3, SWIPE = 4, SLAM = 5, BITE = 6, RETURN = 7;
	public static final float STIR_AT = 40, WAKE_AT = 100, FADE = 0.5f, HEARS = 20;
	/** Ticks into a slam when the arms come down; ticks into the wake when it roars. */
	public static final int SLAM_HITS = 18, ROARS = 14;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(MarrowHoarder.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> NOISE = SynchedEntityData.defineId(MarrowHoarder.class, EntityDataSerializers.INT);

	public final Mood mood = new Mood(30, 10, 6, 8, 3, 4, 3, 8);
	private float noise;
	private @Nullable BlockPos hoard;
	private int alone, slamWait, t;
	private final Map<UUID, Vec3> was = new HashMap<>();

	public MarrowHoarder(EntityType<? extends MarrowHoarder> type, Level level) {
		super(type, level);
		xpReward = 60;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 120).add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ATTACK_DAMAGE, 11)
				.add(Attributes.FOLLOW_RANGE, 32).add(Attributes.ARMOR, 12).add(Attributes.ARMOR_TOUGHNESS, 4).add(Attributes.KNOCKBACK_RESISTANCE, 0.9)
				.add(Attributes.STEP_HEIGHT, 1.6).add(Attributes.SAFE_FALL_DISTANCE, 10);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new Fight());
		goalSelector.addGoal(2, new GoHome());
		targetSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal(this));
		targetSelector.addGoal(2, new net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(e, level) -> !asleep() && state() != WAKE));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, SLEEP);
		builder.define(NOISE, 0);
	}

	public int state() {
		return entityData.get(STATE);
	}

	/** What it hears, 0 to 100, as every player's game sees it. */
	public int heard() {
		return entityData.get(NOISE);
	}

	void setState(int s) {
		if (state() != s) {
			entityData.set(STATE, s);
			t = 0;
		}
	}

	public boolean asleep() {
		return state() == SLEEP || state() == STIR;
	}

	/** Asleep on its hoard at once; it remembers the spot and comes back to it. */
	public void sleepOn(BlockPos hoard) {
		this.hoard = hoard.immutable();
		noise = 0;
		setState(SLEEP);
		getNavigation().stop();
	}

	public @Nullable BlockPos hoard() {
		return hoard;
	}

	/** A loud thing at {@code at}: every hoarder asleep within 12 hears {@code amount} of it. */
	public static void noise(ServerLevel level, BlockPos at, float amount) {
		for (MarrowHoarder h : level.getEntitiesOfClass(MarrowHoarder.class, new AABB(at).inflate(12))) h.hear(amount);
	}

	public void hear(float amount) {
		noise = Math.min(WAKE_AT + 10, noise + amount);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) mood.tick(state());
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		t++;
		if (hoard == null) hoard = blockPosition();
		if (slamWait > 0) slamWait--;
		if (asleep()) listen(level);
		entityData.set(NOISE, Math.round(Mth.clamp(noise, 0, 100)));
		setAggressive(getTarget() != null);
		switch (state()) {
			case SLEEP -> {
				hold();
				if (t % 70 == 0) playSound(SoundEvents.FOX_SLEEP, 1.6f, 0.35f);
				if (noise > STIR_AT) {
					setState(STIR);
					playSound(SoundEvents.HOGLIN_ANGRY, 0.6f, 0.45f);
				}
			}
			case STIR -> {
				hold();
				if (t % 40 == 0) playSound(SoundEvents.WARDEN_SNIFF, 1.2f, 0.6f);
				if (noise >= WAKE_AT) wake(level);
				else if (noise < STIR_AT / 2) setState(SLEEP);
			}
			case WAKE -> {
				hold();
				if (t == ROARS) {
					playSound(SoundEvents.RAVAGER_ROAR, 2.4f, 0.55f);
					dust(level, 30, 1.6);
				}
				if (t > 40) setState(PROWL);
			}
			default -> {
			}
		}
	}

	/** Each player near the hoard adds to the noise, all of them together; it fades by itself. */
	private void listen(ServerLevel level) {
		Vec3 home = hoard == null ? position() : Vec3.atCenterOf(hoard);
		for (Player p : level.players()) {
			if (p.isSpectator() || !p.isAlive() || p.distanceToSqr(home) > HEARS * HEARS) continue;
			Vec3 before = was.put(p.getUUID(), p.position());
			double moved = before == null ? 0 : p.position().subtract(before).horizontalDistance();
			noise += p.isSprinting() ? 3 : p.isCrouching() ? 0 : moved > 0.02 ? 1.2f : 0.4f;
		}
		noise = Math.max(0, noise - FADE);
	}

	private void wake(ServerLevel level) {
		setState(WAKE);
		noise = WAKE_AT;
		Player p = level.getNearestPlayer(this, 32);
		if (p != null && !p.isCreative() && !p.isSpectator()) setTarget(p);
	}

	private void hold() {
		getNavigation().stop();
		setDeltaMovement(0, getDeltaMovement().y, 0);
	}

	private void dust(ServerLevel level, int n, double wide) {
		BlockState under = level.getBlockState(getBlockPosBelowThatAffectsMyMovement());
		if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), getX(), getY() + 0.1, getZ(), n, wide, 0.1, wide, 0.15);
	}

	/** Awake: chase, then swipe, bite or rear up and slam; three moves that travel, never standing still to trade blows. */
	private final class Fight extends Goal {
		private boolean landed;
		private int combo;

		Fight() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			int s = state();
			LivingEntity e = getTarget();
			return s != SLEEP && s != STIR && s != WAKE && s != RETURN && e != null && e.isAlive();
		}

		@Override
		public boolean canContinueToUse() {
			return canUse() || state() == SLAM || state() == SWIPE || state() == BITE;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			setState(PROWL);
		}

		@Override
		public void stop() {
			if (state() != SLEEP && state() != RETURN) setState(PROWL);
		}

		@Override
		public void tick() {
			if (!(level() instanceof ServerLevel level)) return;
			LivingEntity e = getTarget();
			if (e != null) getLookControl().setLookAt(e, 20, 30);
			double d = e == null ? 99 : distanceTo(e) - getBbWidth() / 2;
			switch (state()) {
				case SWIPE -> {
					hold();
					if (e != null) face(e, 8);
					if (t == 8) {
						playSound(SoundEvents.RAVAGER_ATTACK, 1.4f, 0.6f);
						if (e != null && d < 3.2) hit(level, e, 1, 0.5, 0.25);
					}
					if (t > 16) setState(PROWL);
				}
				case BITE -> {
					hold();
					if (e != null) face(e, 12);
					if (t == 6) {
						playSound(SoundEvents.RAVAGER_ATTACK, 1.3f, 0.45f);
						if (e != null && d < 3.6) hit(level, e, 1.3f, 0.2, 0.1);
					}
					if (t > 14) setState(PROWL);
				}
				case SLAM -> {
					hold();
					if (t < SLAM_HITS && e != null) face(e, 6);
					if (t == 4) playSound(SoundEvents.RAVAGER_ROAR, 1.5f, 0.75f);
					if (t == SLAM_HITS) {
						landed = true;
						playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 2.4f, 0.55f);
						dust(level, 50, 2.4);
						Vec3 at = position().add(getViewVector(1).multiply(1, 0, 1).normalize().scale(2.2));
						for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(4.5, 2, 4.5), o -> o != MarrowHoarder.this))
							hit(level, o, 1.5f, 0.6, 0.85);
					}
					if (t > SLAM_HITS + 16) {
						slamWait = 120;
						setState(PROWL);
					}
				}
				default -> {
					setState(PROWL);
					if (e == null) return;
					if (d < 2.6) {
						hold();
						setState(combo++ % 3 == 2 ? BITE : SWIPE);
					} else if (slamWait == 0 && d < 5.5 && onGround()) {
						hold();
						landed = false;
						setState(SLAM);
					} else if (t % 6 == 0) {
						getNavigation().moveTo(e, d > 10 ? 1.3 : 1.05);
					}
				}
			}
		}

		private void face(LivingEntity e, float most) {
			float yaw = (float) (Mth.atan2(e.getZ() - getZ(), e.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
			setYRot(Mth.approachDegrees(getYRot(), yaw, most));
			yBodyRot = getYRot();
		}

		private void hit(ServerLevel level, LivingEntity e, float times, double push, double up) {
			if (!e.hurtServer(level, damageSources().mobAttack(MarrowHoarder.this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * times)) return;
			Vec3 away = e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(push);
			e.push(away.x, up, away.z);
			e.needsSync = true;
		}
	}

	/** Nobody near for ten seconds: it walks back to its hoard and lies down on it. */
	private final class GoHome extends Goal {
		GoHome() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			if (asleep() || state() == WAKE || hoard == null) return false;
			Player p = level().getNearestPlayer(MarrowHoarder.this, 24);
			alone = p == null || p.isSpectator() || p.isCreative() ? alone + 1 : 0;
			if (alone > 200) {
				setTarget(null);
				return true;
			}
			return false;
		}

		@Override
		public boolean canContinueToUse() {
			return state() == RETURN;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			setState(RETURN);
			getNavigation().moveTo(hoard.getX() + 0.5, hoard.getY(), hoard.getZ() + 0.5, 0.8);
		}

		@Override
		public void tick() {
			if (getTarget() != null) {
				setState(PROWL);
				return;
			}
			if (distanceToSqr(Vec3.atBottomCenterOf(hoard)) < 2.5 || getNavigation().isDone() && distanceToSqr(Vec3.atBottomCenterOf(hoard)) < 12) {
				alone = 0;
				playSound(SoundEvents.RAVAGER_STEP, 1.2f, 0.5f);
				sleepOn(hoard);
			} else if (getNavigation().isDone()) {
				getNavigation().moveTo(hoard.getX() + 0.5, hoard.getY(), hoard.getZ() + 0.5, 0.8);
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt) {
			noise = Math.min(WAKE_AT + 10, noise + 10);
			if (asleep()) {
				wake(level);
				if (source.getEntity() instanceof LivingEntity l && !(l instanceof Player p && (p.isCreative() || p.isSpectator()))) setTarget(l);
			}
		}
		return hurt;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return !asleep() && super.isPushable();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		if (hoard != null) out.putLong("Hoard", hoard.asLong());
		out.putInt("HoarderState", asleep() ? SLEEP : state());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		long h = in.getLongOr("Hoard", Long.MIN_VALUE);
		if (h != Long.MIN_VALUE) hoard = BlockPos.of(h);
		int s = in.getIntOr("HoarderState", SLEEP);
		entityData.set(STATE, s == WAKE ? PROWL : s);
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.RAVAGER_STEP, 0.9f, 0.6f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return asleep() ? null : SoundEvents.ZOGLIN_ANGRY;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 200;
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
		return 0.55f + random.nextFloat() * 0.08f;
	}
}
