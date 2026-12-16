package com.sparky.lanternring.nest;

import com.sparky.lanternring.mob.MobSounds;
import com.sparky.lanternring.moon.life.Mood;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🕷 The Brood Queen: J's albino orb-weaver (his chosen spider, red fangs, golden-orb-weaver legs) grown into a queen, in a
 * nest under a village or a jungle. Three phases by her health, every move with a tell you can read and dodge:
 * <ol>
 * <li>She stalks and bites, and rears up rattling before she spits web: a player it hits is wrapped and needs a friend.</li>
 * <li>Below two thirds she shrieks a wave of spiderlings out of the roof and spits acid that pools on the floor.</li>
 * <li>Below a third she climbs her thread to the roof; her shadow and a rain of grit mark where she will drop. The drop
 * slams everyone near; then she lies on her back, legs kicking, and takes double damage for a few seconds.</li>
 * </ol>
 * Her health grows with each player in the fight; a boss bar shows everyone near. Every number: {@link NestSettings}.
 */
public class BroodQueen extends Monster {
	public static final int PROWL = 0, BITE = 1, REAR = 2, SPIT = 3, SHRIEK = 4, HANG = 5, DROP = 6, STUNNED = 7;
	/** What a rear is a tell for: web, acid. */
	public static final int WEB = 0, ACID = 1;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(BroodQueen.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(BroodQueen.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> THREAD = SynchedEntityData.defineId(BroodQueen.class, EntityDataSerializers.FLOAT);
	/** Ticks into a bite when the fangs close; into a spit when it leaves the mouth; into a shriek when the brood comes. */
	public static final int BITE_HITS = 9, SPIT_LEAVES = 3, SHRIEK_CALLS = 12;

	public final Mood mood = new Mood(6, 3, 5, 3, 5, 8, 3, 6);
	private final ServerBossEvent bar = new ServerBossEvent(Mth.createInsecureUUID(random), Component.translatable("entity.lanternring.brood_queen"),
			BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
	private int t, spitCd = 60, acidCd = 100, waveCd = 80, dropCd = 60, phase = 1, fighters = 1;
	private boolean fightOn;
	private @Nullable NestPlan plan;
	private double roof = Double.NaN;
	private final List<LivingEntity> spitAt = new ArrayList<>();

	public BroodQueen(EntityType<? extends BroodQueen> type, Level level) {
		super(type, level);
		xpReward = 120;
		setPersistenceRequired();
		bar.setDarkenScreen(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, NestSettings.HEALTH.get()).add(Attributes.MOVEMENT_SPEED, NestSettings.SPEED.get())
				.add(Attributes.ATTACK_DAMAGE, NestSettings.BITE.get()).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.ARMOR, NestSettings.ARMOUR.get())
				.add(Attributes.ARMOR_TOUGHNESS, 3).add(Attributes.KNOCKBACK_RESISTANCE, 0.95).add(Attributes.STEP_HEIGHT, 1.6)
				.add(Attributes.SAFE_FALL_DISTANCE, 64);
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		targetSelector.addGoal(1, new HurtByTargetGoal(this));
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (e, level) -> fighting(e)));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, PROWL);
		builder.define(KIND, WEB);
		builder.define(THREAD, 0f);
	}

	public int state() {
		return entityData.get(STATE);
	}

	/** Web or acid: what her rear is the tell of, as every client sees it. */
	public int kind() {
		return entityData.get(KIND);
	}

	/** How far her thread runs up to the roof (blocks), 0 when she is not on it. */
	public float thread() {
		return entityData.get(THREAD);
	}

	public int phase() {
		return phase;
	}

	public int ticksInState() {
		return t;
	}

	void setState(int s) {
		if (state() != s) {
			entityData.set(STATE, s);
			t = 0;
		}
	}

	/** Home: the nest she was born in, or null if she was summoned on her own. */
	public void home(NestPlan plan) {
		this.plan = plan;
	}

	public @Nullable NestPlan plan() {
		return plan;
	}

	private static boolean fighting(LivingEntity e) {
		return e instanceof Player p && !p.isSpectator() && !p.getAbilities().instabuild;
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		return new WallClimberNavigation(this, level);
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
		applySize();
		bossBar(level);
		LivingEntity target = getTarget();
		if (target != null && !fighting(target)) {
			setTarget(null);
			target = null;
		}
		if (target != null && !fightOn) startFight(level);
		phase = getHealth() <= getMaxHealth() * NestSettings.PHASE3.get() ? 3 : getHealth() <= getMaxHealth() * NestSettings.PHASE2.get() ? 2 : 1;
		if (spitCd > 0) spitCd--;
		if (acidCd > 0) acidCd--;
		if (waveCd > 0) waveCd--;
		if (dropCd > 0) dropCd--;
		int tell = NestSettings.TELL.ticks();
		setAggressive(target != null);
		switch (state()) {
			case PROWL -> prowl(level, target);
			case BITE -> {
				getNavigation().stop();
				if (target != null) getLookControl().setLookAt(target, 30, 30);
				if (t == 2) playSound(SoundEvents.SPIDER_AMBIENT, 1.6f, 0.45f);
				if (t == BITE_HITS && target != null && distanceToSqr(target) < reach() * reach()) {
					if (target.hurtServer(level, damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE))) {
						target.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), this);
						playSound(MobSounds.SPIDER_HURT, 1.4f, 0.55f);
					}
				}
				if (t >= BITE_HITS + 8) setState(PROWL);
			}
			case REAR -> {
				getNavigation().stop();
				if (target != null) getLookControl().setLookAt(target, 30, 30);
				// The tell: she rears up, abdomen high, and rattles (web) or drools green (acid).
				if (t % 4 == 0) playSound(kind() == ACID ? SoundEvents.SLIME_SQUISH_SMALL : SoundEvents.SPIDER_STEP, 1.3f, kind() == ACID ? 0.5f : 1.7f);
				if (kind() == ACID && t % 3 == 0) {
					Vec3 m = mouth();
					level.sendParticles(new DustParticleOptions(0x7CF23A, 1.6f), m.x, m.y - 0.2, m.z, 3, 0.15, 0.05, 0.15, 0);
				}
				if (t >= tell) setState(SPIT);
			}
			case SPIT -> {
				if (t == SPIT_LEAVES) spit(level, kind() == ACID);
				if (t >= SPIT_LEAVES + 8) setState(state() == SPIT && onCeiling() ? HANG : PROWL);
			}
			case SHRIEK -> {
				getNavigation().stop();
				if (t == 2) playSound(SoundEvents.RAVAGER_ROAR, 2.2f, 1.6f);
				if (t == 4) playSound(SoundEvents.SPIDER_DEATH, 2f, 0.4f);
				if (t == SHRIEK_CALLS) wave(level);
				if (t >= 30) setState(onCeiling() ? HANG : PROWL);
			}
			case HANG -> hang(level, target, tell);
			case DROP -> drop(level);
			case STUNNED -> {
				getNavigation().stop();
				if (t % 6 == 0) playSound(SoundEvents.SPIDER_STEP, 1f, 0.6f + random.nextFloat() * 0.3f);
				if (t >= NestSettings.STUN.ticks()) {
					playSound(SoundEvents.SPIDER_AMBIENT, 1.8f, 0.5f);
					setState(PROWL);
				}
			}
			default -> setState(PROWL);
		}
	}

	private double reach() {
		return getBbWidth() * 0.6 + 2.2;
	}

	private void prowl(ServerLevel level, @Nullable LivingEntity target) {
		entityData.set(THREAD, 0f);
		if (target == null) {
			if (plan != null && distanceToSqr(Vec3.atBottomCenterOf(plan.queenSpot())) > 16 && t % 40 == 0)
				getNavigation().moveTo(plan.queenSpot().getX() + 0.5, plan.queenSpot().getY(), plan.queenSpot().getZ() + 0.5, 0.8);
			return;
		}
		getLookControl().setLookAt(target, 30, 30);
		double d = distanceToSqr(target);
		// Phase 3: up to the roof whenever the drop is ready.
		if (phase >= 3 && dropCd <= 0 && findRoof() > getY() + 6) {
			roof = findRoof();
			setNoGravity(true);
			getNavigation().stop();
			playSound(SoundEvents.SPIDER_AMBIENT, 2f, 0.7f);
			setState(HANG);
			return;
		}
		if (phase >= 2 && waveCd <= 0 && NestFights.broodLeft(this)) {
			waveCd = NestSettings.WAVE_EVERY.ticks();
			setState(SHRIEK);
			return;
		}
		if (phase >= 2 && acidCd <= 0 && d > 16 && hasLineOfSight(target)) {
			acidCd = NestSettings.ACID_EVERY.ticks();
			entityData.set(KIND, ACID);
			setState(REAR);
			return;
		}
		if (spitCd <= 0 && d > 9 && hasLineOfSight(target)) {
			spitCd = NestSettings.SPIT_EVERY.ticks();
			entityData.set(KIND, WEB);
			setState(REAR);
			return;
		}
		if (d < reach() * reach()) {
			setState(BITE);
			return;
		}
		if (t % 5 == 0) getNavigation().moveTo(target, phase >= 3 ? 1.25 : 1.05);
	}

	/** On the roof: she crawls above her prey; then the tell (her shadow, falling grit, the thread creaking) and the drop. */
	private void hang(ServerLevel level, @Nullable LivingEntity target, int tell) {
		setNoGravity(true);
		getNavigation().stop();
		if (Double.isNaN(roof)) roof = findRoof();
		double hangY = roof - 3.0 * getScale();
		Vec3 v = getDeltaMovement();
		double up = Math.min(0.32, Math.max(-0.2, hangY - getY()));
		double dx = 0, dz = 0;
		if (target != null && t > 10) {
			dx = Mth.clamp(target.getX() - getX(), -0.18, 0.18);
			dz = Mth.clamp(target.getZ() - getZ(), -0.18, 0.18);
		}
		setDeltaMovement(dx, up, dz);
		entityData.set(THREAD, (float) Math.max(0, roof - getY() - 3.0 * getScale()));
		needsSync = true;
		int climb = 30;
		if (t > climb) {
			// The tell: grit from the roof and her shadow on the floor below.
			BlockPos floor = floorBelow(level);
			if (t % 2 == 0) {
				for (int i = 0; i < 6; i++) {
					double a = random.nextDouble() * Math.PI * 2, r = NestSettings.DROP_RADIUS.get() * Math.sqrt(random.nextDouble());
					level.sendParticles(new DustParticleOptions(0x000000, 2.0f), getX() + Math.cos(a) * r, floor.getY() + 0.15, getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
				}
				BlockState roofBlock = level.getBlockState(BlockPos.containing(getX(), roof, getZ()));
				if (!roofBlock.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, roofBlock), getX(), roof - 0.2, getZ(), 3, 1.2, 0, 1.2, 0);
			}
			if (t % 8 == 0) playSound(SoundEvents.SCAFFOLDING_STEP, 1.6f, 0.5f);
		}
		if (t > climb + Math.round(tell * 1.5f)) {
			setNoGravity(false);
			setDeltaMovement(0, -1.4, 0);
			entityData.set(THREAD, 0f);
			playSound(SoundEvents.SPIDER_AMBIENT, 2.4f, 0.35f);
			setState(DROP);
		}
	}

	private void drop(ServerLevel level) {
		setDeltaMovement(getDeltaMovement().multiply(0, 1, 0).add(0, -0.25, 0));
		needsSync = true;
		if (!onGround() && t < 60) return;
		// The slam: everyone near is hurt and thrown; the floor kicks up.
		dropCd = NestSettings.DROP_EVERY.ticks();
		roof = Double.NaN;
		double r = NestSettings.DROP_RADIUS.get();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, 1.5, r), e -> e != this && !(e instanceof BroodQueen))) {
			double d = Math.sqrt(e.distanceToSqr(getX(), e.getY(), getZ()));
			if (d > r + getBbWidth() / 2) continue;
			float share = (float) Math.max(0.35, 1 - d / (r + 1));
			e.hurtServer(level, damageSources().mobAttack(this), NestSettings.DROP_DAMAGE.f() * share);
			Vec3 away = e.position().subtract(position()).multiply(1, 0, 1).normalize();
			e.push(away.x * 0.9 * share, 0.45 * share, away.z * 0.9 * share);
			e.needsSync = true;
		}
		BlockState under = level.getBlockState(blockPosition().below());
		if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), getX(), getY() + 0.1, getZ(), 80, r * 0.4, 0.2, r * 0.4, 0.25);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.6f, 0.5f);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.SPIDER_DEATH, SoundSource.HOSTILE, 1.4f, 0.35f);
		setState(STUNNED);
	}

	private BlockPos floorBelow(ServerLevel level) {
		BlockPos.MutableBlockPos p = blockPosition().mutable();
		for (int i = 0; i < 30 && level.getBlockState(p.below()).isAir(); i++) p.move(0, -1, 0);
		return p.immutable();
	}

	/** The roof above her: the first solid block up, or her height if open sky is near. */
	double findRoof() {
		BlockPos.MutableBlockPos p = blockPosition().mutable();
		for (int i = 0; i < 24; i++) {
			p.move(0, 1, 0);
			BlockState s = level().getBlockState(p);
			if (!s.isAir() && !s.is(net.minecraft.world.level.block.Blocks.COBWEB)) return p.getY();
		}
		return getY();
	}

	private boolean onCeiling() {
		return !Double.isNaN(roof) && isNoGravity();
	}

	/** Where her fangs are. */
	public Vec3 mouth() {
		float s = getScale();
		Vec3 f = Vec3.directionFromRotation(0, getYRot());
		return position().add(f.x * 1.5 * s, (onCeiling() ? 0.9 : 1.2) * s, f.z * 1.5 * s);
	}

	private void spit(ServerLevel level, boolean acid) {
		spitAt.clear();
		LivingEntity target = getTarget();
		if (target != null) spitAt.add(target);
		// In the last phase she spits at a second player too: the one who is not her target has to dodge as well.
		if (phase >= 3) {
			for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(28), BroodQueen::fighting)) {
				if (spitAt.size() >= 2) break;
				if (!spitAt.contains(p) && hasLineOfSight(p)) spitAt.add(p);
			}
		}
		for (LivingEntity at : spitAt) {
			Vec3 m = mouth();
			NestSpit spit = new NestSpit(level, this, acid);
			spit.setPos(m.x, m.y, m.z);
			double dx = at.getX() - m.x, dy = at.getY(0.5) - m.y, dz = at.getZ() - m.z;
			double flat = Math.sqrt(dx * dx + dz * dz);
			float speed = NestSettings.WEB_SPEED.f() * (acid ? 0.85f : 1f);
			spit.shoot(dx, dy + flat * (acid ? 0.16 : 0.04), dz, speed, acid ? 3f : 1.5f);
			level.addFreshEntity(spit);
		}
		playSound(acid ? SoundEvents.LLAMA_SPIT : SoundEvents.SPIDER_HURT, 1.6f, acid ? 0.45f : 1.4f);
	}

	/** The brood comes: spiderlings drop out of the roof round every fighter, more for more players. */
	private void wave(ServerLevel level) {
		int n = NestSettings.WAVE_SIZE.i() + NestSettings.WAVE_PER_FRIEND.i() * Math.max(0, fighters - 1);
		List<Player> near = level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(32), BroodQueen::fighting);
		if (near.isEmpty() || n <= 0) return;
		for (int i = 0; i < n; i++) {
			Player p = near.get(i % near.size());
			NestDread.dropSpider(level, p.getX() + random.nextGaussian() * 3, p.getZ() + random.nextGaussian() * 3, p.getY());
		}
		if (NestSettings.DARK.on()) for (Player p : near) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0), this);
	}

	private void startFight(ServerLevel level) {
		fightOn = true;
		playSound(SoundEvents.SPIDER_AMBIENT, 2.4f, 0.4f);
		if (plan != null) NestFights.closeBehind(level, plan);
	}

	/** Health for the players in the fight: it grows with each one who joins, never shrinks while they are in it. */
	private void bossBar(ServerLevel level) {
		if (t % 10 != 0 && tickCount > 2) {
			bar.setProgress(getHealth() / getMaxHealth());
			return;
		}
		List<ServerPlayer> near = level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(40), p -> !p.isSpectator());
		for (ServerPlayer p : new ArrayList<>(bar.getPlayers())) if (!near.contains(p) || !p.isAlive()) bar.removePlayer(p);
		for (ServerPlayer p : near) if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
		int n = (int) near.stream().filter(BroodQueen::fighting).count();
		if (n > fighters || tickCount <= 2) {
			fighters = Math.max(1, Math.max(fighters, n));
			double max = Math.min(1024, NestSettings.HEALTH.get() * (1 + NestSettings.PER_FRIEND.get() * (fighters - 1)));
			float share = getHealth() / getMaxHealth();
			var a = getAttribute(Attributes.MAX_HEALTH);
			if (a != null && Math.abs(a.getBaseValue() - max) > 0.5) {
				a.setBaseValue(max);
				setHealth((float) (max * share));
			}
		}
		bar.setProgress(getHealth() / getMaxHealth());
	}

	/** The fighters she scaled her health for. */
	public int fighters() {
		return fighters;
	}

	private void applySize() {
		var a = getAttribute(Attributes.SCALE);
		if (a != null && Math.abs(a.getBaseValue() - NestSettings.SIZE.get()) > 0.001) a.setBaseValue(NestSettings.SIZE.get());
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (state() == STUNNED && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) amount *= NestSettings.STUN_TAKES.f();
		// Her brood's webs and her own acid never hurt her.
		if (source.getDirectEntity() instanceof NestSpit) return false;
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && state() == STUNNED) playSound(MobSounds.SPIDER_HURT, 1.8f, 0.5f);
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			drop(level, new ItemStack(Nest.SILK, NestSettings.SILK_DROP.i()));
			drop(level, new ItemStack(Nest.VENOM, NestSettings.VENOM_DROP.i()));
			if (plan != null) NestFights.queenDead(level, plan);
		}
		bar.removeAllPlayers();
	}

	private void drop(ServerLevel level, ItemStack stack) {
		if (stack.isEmpty()) return;
		ItemEntity e = new ItemEntity(level, getX(), getY() + 1, getZ(), stack);
		e.setDefaultPickUpDelay();
		level.addFreshEntity(e);
	}

	@Override
	public void remove(RemovalReason reason) {
		bar.removeAllPlayers();
		super.remove(reason);
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean onClimbable() {
		return horizontalCollision && state() == PROWL;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		if (plan != null) {
			out.putLong("NestOrigin", plan.origin.asLong());
			out.putInt("NestFacing", plan.facing);
			out.putLong("NestSeed", plan.seed);
			out.putInt("NestShaft", plan.shaft);
			out.putBoolean("NestJungle", plan.jungle);
		}
		out.putInt("Fighters", fighters);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		long o = in.getLongOr("NestOrigin", Long.MIN_VALUE);
		if (o != Long.MIN_VALUE) plan = new NestPlan(BlockPos.of(o), in.getIntOr("NestFacing", 0), in.getLongOr("NestSeed", 0), in.getIntOr("NestShaft", 20),
				in.getBooleanOr("NestJungle", false));
		fighters = in.getIntOr("Fighters", 1);
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.SPIDER_STEP, 0.9f, 0.45f);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return SoundEvents.SPIDER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return MobSounds.SPIDER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.SPIDER_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.42f + random.nextFloat() * 0.08f;
	}

	/** Tests: straight into a move. */
	public void force(int state, int kind) {
		entityData.set(KIND, kind);
		if (state == HANG) {
			roof = findRoof();
			setNoGravity(true);
		}
		setState(state);
	}

	/** Tests: how long until each move is ready, all now. */
	public void ready() {
		spitCd = acidCd = waveCd = dropCd = 0;
	}
}
