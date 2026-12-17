package com.sparky.lanternring.mob;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * MODPOLISH: one of J's creatures from the Builder in his game, played from its row in lanternring/beasts.json
 * ({@link BeastKind}). Every state the game knows has its own clip from the model he rated highest (idle, walk, run,
 * attack, hurt, death, special, swim, eat); size and weight drive its speed and push; water creatures never beach, land
 * ones carry their weight on their legs. Minds: stalk at a walk, close at a run, strike with a wind-up its clip shows,
 * eat what it killed, run when badly hurt. Bigfoot keeps away unless cornered and throws rocks; the boss (Cthulhu) has
 * three phases, a bar, minions and attacks on the sea, the sky and the player's mind.
 */
public class Beast extends PathfinderMob {
	public static final int IDLE = 0, ATTACK = 1, SPECIAL = 2, EAT = 3, FLEE = 4;
	/** Clip slots the client plays, in this order; {@link #SHOW} forces one (pictures, the Builder's state buttons). */
	public static final String[] SLOTS = {"idle", "walk", "run", "attack", "hurt", "death", "special", "swim", "eat"};
	public static final int S_IDLE = 0, S_WALK = 1, S_RUN = 2, S_ATTACK = 3, S_HURT = 4, S_DEATH = 5, S_SPECIAL = 6, S_SWIM = 7, S_EAT = 8;

	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Beast.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Beast.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> SHOW = SynchedEntityData.defineId(Beast.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(Beast.class, EntityDataSerializers.INT);

	public final BeastKind kind;
	public int stateTicks;
	private int dry, hunger = 600, specialCooldown = 200;
	private @Nullable ServerBossEvent bar;
	/** Co-op (J 16 Dec, "require you and whoever youre playing with"): whom the boss's gaze is on. */
	private @Nullable UUID gazed;
	private int gazeTicks;

	/** Client animation clock (the renderer reads it). */
	public int slot = -1, fromSlot = -1;
	public float clipTime, prevClipTime, fromTime, fade;

	/**
	 * The big ones loaded on the server. A lookup by area finds a creature by where its feet are, so a round into
	 * Cthulhu's head, 100 blocks above them, or the far end of a T-rex found nothing (WoundsAll, 15 Dec): rounds and
	 * blows check these as well.
	 */
	private static final java.util.Set<Beast> GIANTS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

	/** The big creatures loaded in this level whose bodies may reach far from their feet. */
	public static List<Beast> giants(Level level) {
		synchronized (GIANTS) {
			return GIANTS.stream().filter(b -> b.level() == level && !b.isRemoved()).toList();
		}
	}

	/** Joining a level (on the server) puts a big one on the list; leaving takes it off. */
	@Override
	public void setLevelCallback(net.minecraft.world.level.entity.EntityInLevelCallback callback) {
		super.setLevelCallback(callback);
		if (level().isClientSide() || (kind.height < 8 && kind.width < 8)) return;
		synchronized (GIANTS) {
			if (callback == net.minecraft.world.level.entity.EntityInLevelCallback.NULL) GIANTS.remove(this);
			else GIANTS.add(this);
		}
	}

	public Beast(EntityType<? extends Beast> type, Level level) {
		super(type, level);
		kind = Beasts.kindOf(type);
		if (kind.home == BeastKind.Home.WATER) {
			moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 0.06f, 0.1f, true);
			lookControl = new SmoothSwimmingLookControl(this, 10);
		}
		xpReward = (int) Math.min(500, 5 + kind.health / 4);
		if (kind.boss) {
			bar = new ServerBossEvent(Mth.createInsecureUUID(random), Component.translatable("entity.lanternring." + kind.id),
					BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
			bar.setDarkenScreen(true).setCreateWorldFog(true);
			setPersistenceRequired();
		}
	}

	public static AttributeSupplier.Builder attributes(BeastKind k) {
		return PathfinderMob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, k.health)
				.add(Attributes.MOVEMENT_SPEED, k.speed)
				.add(Attributes.ARMOR, k.armour)
				.add(Attributes.ARMOR_TOUGHNESS, k.toughness)
				.add(Attributes.ATTACK_DAMAGE, k.attack)
				.add(Attributes.ATTACK_KNOCKBACK, k.knockback)
				.add(Attributes.KNOCKBACK_RESISTANCE, Mth.clamp(k.weightKg / 4000.0, 0, 1))
				.add(Attributes.STEP_HEIGHT, Math.max(0.6, Math.min(3, k.height / 4)))
				.add(Attributes.FOLLOW_RANGE, k.boss ? 96 : 32)
				.add(Attributes.WATER_MOVEMENT_EFFICIENCY, k.home == BeastKind.Home.LAND ? 0.2 : 1.0);
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		BeastKind k = Beasts.kindOf(getType());
		if (k.home == BeastKind.Home.WATER) return new WaterBoundPathNavigation(this, level);
		if (k.home == BeastKind.Home.BOTH) return new AmphibiousPathNavigation(this, level);
		return super.createNavigation(level);
	}

	@Override
	protected void registerGoals() {
		BeastKind k = Beasts.kindOf(getType());
		if (k.home == BeastKind.Home.LAND) goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new FleeGoal(this));
		if (k.shy) goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, 18f, 1.0, k.runFactor, p -> getTarget() != p && !isCornered()));
		goalSelector.addGoal(3, new StrikeGoal(this));
		goalSelector.addGoal(4, new EatGoal(this));
		if (k.home == BeastKind.Home.WATER) goalSelector.addGoal(6, new RandomSwimmingGoal(this, 1.0, 40));
		else goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8, k.home == BeastKind.Home.BOTH ? 0.01f : 0.001f));
		goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12f));
		goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		targetSelector.addGoal(1, new HurtByTargetGoal(this));
		if (k.hostile) targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(target, level) -> !((Player) target).isCreative() && !target.isSpectator() && reachable(target)));
		if (!k.eats.isEmpty()) targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 20, true, false,
				(target, level) -> hunger <= 0 && eats(target) && reachable(target)));
	}

	/** Water creatures only go for what is in the water (they never beach to bite); land ones for what is not deep under. */
	boolean reachable(LivingEntity t) {
		if (kind.home == BeastKind.Home.WATER) return t.isInWater() || level().getFluidState(t.blockPosition().below()).is(FluidTags.WATER);
		return true;
	}

	boolean eats(LivingEntity t) {
		if (t instanceof Beast b && b.getType() == getType()) return false;
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(t.getType()).toString();
		for (String e : kind.eats) if (e.equals(id) || (e.equals("player") && t instanceof Player)) return true;
		return false;
	}

	boolean isCornered() {
		return getHealth() < getMaxHealth() * 0.98f || (getTarget() != null && distanceToSqr(getTarget()) < 25);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, IDLE);
		builder.define(LOOK, 0);
		builder.define(SHOW, -1);
		builder.define(PHASE, 1);
	}

	public int state() {
		return entityData.get(STATE);
	}

	void setState(int s) {
		if (entityData.get(STATE) != s) {
			entityData.set(STATE, s);
			stateTicks = 0;
		}
	}

	public int look() {
		return entityData.get(LOOK);
	}

	/** A slot forced for pictures (-1: none). */
	public int shown() {
		return entityData.get(SHOW);
	}

	public void show(int s) {
		entityData.set(SHOW, s);
	}

	public int phase() {
		return entityData.get(PHASE);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (STATE.equals(accessor)) stateTicks = 0;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putInt("Look", look());
		out.putInt("ShowState", shown());
		out.putInt("Phase", phase());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		entityData.set(LOOK, Mth.clamp(in.getIntOr("Look", 0), 0, Math.max(0, kind.looks.size() - 1)));
		entityData.set(SHOW, in.getIntOr("ShowState", -1));
		entityData.set(PHASE, in.getIntOr("Phase", 1));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
			@Nullable SpawnGroupData data) {
		entityData.set(LOOK, kind.looks.size() > 1 ? random.nextInt(kind.looks.size()) : 0);
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	public boolean canBreatheUnderwater() {
		return kind.home != BeastKind.Home.LAND;
	}

	@Override
	public boolean isPushedByFluid() {
		return kind.home == BeastKind.Home.LAND;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return !kind.boss && distance > 128 * 128;
	}

	/** In water a swimmer glides like a dolphin: its own push, a little drag, no sinking. */
	@Override
	protected void travelInWater(Vec3 input, double gravity, boolean falling, double oldY) {
		if (kind.home != BeastKind.Home.WATER) {
			super.travelInWater(input, gravity, falling, oldY);
			return;
		}
		moveRelative(getSpeed(), input);
		Vec3 v = getDeltaMovement();
		if (!leaping()) {
			// SEAPOLISH (J 7 Dec, "floating damn kraken wth"): block water holds it. Its back never stands out of the sea
			// (shallower than its body, it lies on the seabed), and a heavy one settles to the bottom when it is not swimming.
			double surface = surface();
			if (getY() + getBbHeight() > surface - 0.2) v = v.add(0, -SeaSettings.SINK.get() / 20, 0);
			v = v.add(0, -sinks() / 20, 0);
		}
		move(MoverType.SELF, v);
		setDeltaMovement(v.scale(leaping() ? 0.98 : 0.9));
	}

	/** Water above its feet: the height where its column of water ends (its feet when it is out of the water). */
	public double surface() {
		BlockPos.MutableBlockPos p = BlockPos.containing(getX(), getY() + 0.01, getZ()).mutable();
		int top = Mth.floor(getY() + getBbHeight()) + 6;
		while (p.getY() <= top && level().getFluidState(p).is(FluidTags.WATER)) p.move(0, 1, 0);
		return p.getY();
	}

	/** SEAPOLISH: true while it throws itself out of the water on purpose (the megalodon's breach): no push under then. */
	protected boolean leaping() {
		return false;
	}

	/** SEAPOLISH: how fast it settles in still water, blocks a second (0: it hangs where it is). */
	protected double sinks() {
		return 0;
	}

	// ---- its life ----

	@Override
	public void tick() {
		super.tick();
		stateTicks++;
		if (level().isClientSide()) tickAnimation();
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (hunger > 0) hunger--;
		if (specialCooldown > 0) specialCooldown--;
		if (kind.home == BeastKind.Home.WATER) beached(level);
		if (kind.boss) boss(level);
		// Heavy feet: tall creatures shake the ground they walk on.
		if (kind.height > 5 && onGround() && getDeltaMovement().horizontalDistanceSqr() > 0.004 && tickCount % Math.max(6, (int) (40 / Math.max(1, kind.walkBps))) == 0) {
			BlockState under = level.getBlockState(blockPosition().below());
			if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), getX(), getY() + 0.1, getZ(), (int) Math.min(40, kind.width * 4), kind.width * 0.4, 0.05, kind.width * 0.4, 0.1);
			playSound(sound("step", SoundEvents.RAVAGER_STEP), Math.min(4f, kind.volume), kind.pitch);
		}
	}

	/** Out of the water a sea creature flops toward the nearest water and dries out; it never chooses to beach. */
	private void beached(ServerLevel level) {
		if (isInWater()) {
			dry = 0;
			return;
		}
		dry++;
		if (dry > 60 && dry % 20 == 0) hurtServer(level, damageSources().dryOut(), 2f);
		if (onGround() && dry % 15 == 0) {
			BlockPos best = null;
			for (BlockPos p : BlockPos.betweenClosed(blockPosition().offset(-12, -4, -12), blockPosition().offset(12, 2, 12))) {
				if (level.getFluidState(p).is(FluidTags.WATER) && (best == null || p.distSqr(blockPosition()) < best.distSqr(blockPosition()))) best = p.immutable();
			}
			Vec3 d = best == null ? new Vec3(random.nextGaussian(), 0, random.nextGaussian()) : Vec3.atCenterOf(best).subtract(position());
			d = d.multiply(1, 0, 1).normalize();
			setDeltaMovement(d.x * 0.45, 0.45, d.z * 0.45);
		}
	}

	// ---- Cthulhu: the ultimate boss ----

	/** The player the gaze is on, or null. */
	public @Nullable UUID gazed() {
		return gazed;
	}

	/**
	 * Its gaze settles on one player: the tell is a glow on him, a sound only near him and a line on his screen. While it
	 * lasts his blows barely reach it if anyone else is near, so one draws its eye and the other strikes; then it moves on.
	 * Alone, the gaze only blunts the blows, so a single player can still win, slowly.
	 */
	public void gaze(ServerPlayer p) {
		gazed = p.getUUID();
		gazeTicks = phase() == 3 ? 200 : 300;
		p.addEffect(new MobEffectInstance(MobEffects.GLOWING, gazeTicks, 0));
		p.sendOverlayMessage(Component.translatable("entity.lanternring.cthulhu.gaze"));
		((ServerLevel) level()).playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, getSoundSource(), 1.5f, 0.5f);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (kind.boss && gazed != null && source.getEntity() instanceof ServerPlayer p && p.getUUID().equals(gazed)) {
			// anyone else alive and playing within 96 blocks (sideways: it is 120 tall) counts as company
			boolean company = level.players().stream().anyMatch(o -> o != p && o.isAlive() && !o.isSpectator()
					&& Mth.square(o.getX() - getX()) + Mth.square(o.getZ() - getZ()) < 96 * 96);
			amount *= company ? 0.15f : 0.6f;
		}
		return super.hurtServer(level, source, amount);
	}

	private void boss(ServerLevel level) {
		if (bar == null) return;
		bar.setProgress(getHealth() / getMaxHealth());
		if (gazeTicks > 0 && --gazeTicks == 0) gazed = null;
		if (gazed == null && isAlive() && tickCount % 40 == 0) {
			List<ServerPlayer> them = near(level, 96);
			if (!them.isEmpty()) gaze(getTarget() instanceof ServerPlayer t && them.contains(t) ? t : them.get(random.nextInt(them.size())));
		}
		int want = getHealth() > getMaxHealth() * 0.66f ? 1 : getHealth() > getMaxHealth() * 0.33f ? 2 : 3;
		if (want > phase()) {
			entityData.set(PHASE, want);
			bar.setColor(want == 2 ? BossEvent.BossBarColor.BLUE : BossEvent.BossBarColor.RED);
			setState(SPECIAL);
			specialCooldown = 0;
			playSound(sound("special", SoundEvents.ELDER_GUARDIAN_CURSE), 6f, 0.4f);
			if (want == 2) storm(level, true);
			if (want == 3) {
				getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(kind.speed * 1.35);
				getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(kind.attack * 1.4);
			}
			for (ServerPlayer p : near(level, 96)) p.sendOverlayMessage(Component.translatable("entity.lanternring.cthulhu.phase" + want));
		}
		if (tickCount % 10 == 0) for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(this) < 160 * 160 && isAlive()) bar.addPlayer(p);
			else bar.removePlayer(p);
		}
		if (state() != IDLE || specialCooldown > 0 || getTarget() == null || !isAlive()) return;
		specialCooldown = phase() == 3 ? 160 : 240;
		setState(SPECIAL);
		List<ServerPlayer> them = near(level, 80);
		switch (phase() == 1 ? random.nextInt(2) : phase() == 2 ? 1 + random.nextInt(3) : random.nextInt(5)) {
			// The view bends: the deep whispers to everyone near.
			case 0, 1 -> {
				for (ServerPlayer p : them) {
					p.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 200, 0));
					p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0));
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_NEARBY_CLOSER, getSoundSource(), 2f, 0.4f);
				}
			}
			// Its children come up out of the water.
			case 2 -> {
				for (int i = 0; i < 2 + phase(); i++) {
					var m = net.minecraft.world.entity.EntityTypes.DROWNED.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (m == null) continue;
					double a = random.nextDouble() * Math.PI * 2, r = 10 + random.nextDouble() * 14;
					m.snapTo(getX() + Math.cos(a) * r, getY(), getZ() + Math.sin(a) * r, random.nextFloat() * 360, 0);
					m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.TRIDENT));
					level.addFreshEntity(m);
				}
			}
			// The sky: lightning on whoever stands against it.
			case 3 -> {
				for (ServerPlayer p : them) {
					var bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
					if (bolt == null) continue;
					bolt.snapTo(p.getX(), p.getY(), p.getZ());
					level.addFreshEntity(bolt);
				}
			}
			// The sea: a wave that throws everyone off their feet.
			default -> {
				for (ServerPlayer p : them) {
					Vec3 away = p.position().subtract(position()).multiply(1, 0, 1).normalize();
					p.setDeltaMovement(away.x * 2.2, 1.1, away.z * 2.2);
					com.sparky.lanternring.RingPowers.syncVelocity(p);
					p.hurtServer(level, damageSources().mobAttack(this), (float) kind.attack * 0.4f);
				}
				level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 2, getZ(), 400, 20, 2, 20, 0.6);
			}
		}
	}

	/** A storm for the boss (true) or clear skies again (false). */
	public static void storm(ServerLevel level, boolean on) {
		var w = level.getWeatherData();
		w.setClearWeatherTime(on ? 0 : 6000);
		w.setRaining(on);
		w.setRainTime(on ? 6000 : 0);
		w.setThundering(on);
		w.setThunderTime(on ? 6000 : 0);
		w.setDirty();
	}

	private List<ServerPlayer> near(ServerLevel level, double r) {
		return level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(r), p -> !p.isCreative() && !p.isSpectator() && p.isAlive());
	}

	@Override
	public void remove(RemovalReason reason) {
		synchronized (GIANTS) {
			GIANTS.remove(this);
		}
		if (bar != null) bar.removeAllPlayers();
		super.remove(reason);
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer p) {
		super.stopSeenByPlayer(p);
		if (bar != null) bar.removePlayer(p);
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean hit) {
		super.dropCustomDeathLoot(level, source, hit);
		for (Object[] d : kind.drops) {
			var item = BuiltInRegistries.ITEM.getOptional(Identifier.parse((String) d[0]));
			if (item.isEmpty()) continue;
			int n = (int) d[1] + random.nextInt(Math.max(1, (int) d[2] - (int) d[1] + 1));
			if (n > 0) spawnAtLocation(level, new ItemStack(item.get(), n));
		}
	}

	@Override
	protected void tickDeath() {
		// 🩸 BODIES: its body stays where it fell.
		if (com.sparky.lanternring.body.Corpses.hold(this)) return;
		deathTime++;
		if (deathTime >= 60 && !level().isClientSide() && !isRemoved()) {
			level().broadcastEntityEvent(this, (byte) 60);
			remove(Entity.RemovalReason.KILLED);
		}
	}

	// ---- the client's animation clock ----

	private void tickAnimation() {
		double dx = getX() - xo, dy = getY() - yo, dz = getZ() - zo;
		float moved = (float) Math.sqrt(dx * dx + dz * dz + (kind.home == BeastKind.Home.WATER ? dy * dy : 0));
		int want;
		if (shown() >= 0) want = shown();
		else if (!isAlive() || deathTime > 0) want = S_DEATH;
		else if (state() == ATTACK) want = S_ATTACK;
		else if (state() == SPECIAL) want = S_SPECIAL;
		else if (state() == EAT) want = S_EAT;
		else if (hurtTime > 0 && kind.clips.containsKey("hurt")) want = S_HURT;
		else if (isInWater() && kind.home != BeastKind.Home.LAND && kind.clips.containsKey("swim") && moved > 0.01f) want = moved > kind.runBps * 0.03f && kind.clips.containsKey("run") && kind.home == BeastKind.Home.WATER ? S_RUN : S_SWIM;
		else if (moved > Math.max(0.012f, (float) (kind.walkBps + kind.runBps) * 0.5f * 0.05f)) want = S_RUN;
		else if (moved > 0.012f) want = S_WALK;
		else want = S_IDLE;
		if (!kind.clips.containsKey(SLOTS[want])) want = want == S_RUN ? S_WALK : want == S_SWIM ? S_WALK : want == S_EAT ? S_IDLE : want;
		if (want != slot) {
			if (slot >= 0) {
				fromSlot = slot;
				fromTime = clipTime;
				fade = 0.25f;
			}
			slot = want;
			clipTime = 0;
		}
		prevClipTime = clipTime;
		if (shown() < 0 && (slot == S_WALK || slot == S_RUN)) clipTime += moved / (float) (slot == S_WALK ? kind.walkBps : kind.runBps) * 0.6f + 0.02f;
		else clipTime += 0.05f;
		if (fade > 0) {
			fade = Math.max(0, fade - 0.05f);
			fromTime += 0.05f;
		}
	}

	// ---- sounds ----

	SoundEvent sound(String what, SoundEvent fallback) {
		String id = kind.sounds.get(what);
		if (id == null) return fallback;
		SoundEvent s = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		return s == null ? fallback : s;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return sound("ambient", null);
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return sound("hurt", SoundEvents.RAVAGER_HURT);
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return sound("death", SoundEvents.RAVAGER_DEATH);
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		if (kind.height <= 5) playSound(sound("step", SoundEvents.WOLF_STEP.value()), 0.5f, kind.pitch);
	}

	@Override
	public float getVoicePitch() {
		return kind.pitch * (0.92f + random.nextFloat() * 0.16f);
	}

	@Override
	protected float getSoundVolume() {
		return kind.volume;
	}

	@Override
	public int getAmbientSoundInterval() {
		return kind.boss ? 160 : 260;
	}

	// ---- minds ----

	/** Stalk at a walk, close at a run, then a wind-up the clip shows and the blow on its beat. Bigfoot throws from range. */
	static final class StrikeGoal extends Goal {
		private final Beast b;
		private int t, cooldown;
		private boolean struck, throwing;

		StrikeGoal(Beast b) {
			this.b = b;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = b.getTarget();
			return target != null && target.isAlive() && b.state() != FLEE && b.reachable(target);
		}

		@Override
		public boolean canContinueToUse() {
			return (b.state() == ATTACK || canUse()) && b.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			if (b.state() == ATTACK) b.setState(IDLE);
			b.getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity target = b.getTarget();
			if (cooldown > 0) cooldown--;
			if (b.state() == ATTACK) {
				t++;
				if (target != null) b.getLookControl().setLookAt(target, 30f, 30f);
				int hitAt = (int) (b.kind.attackSeconds * b.kind.attackHitAt * 20);
				if (t == hitAt && !struck && target != null && b.level() instanceof ServerLevel level) {
					struck = true;
					if (throwing) throwRock(level, target);
					else if (b.distanceTo(target) <= reach(target) + 1.5) {
						b.doHurtTarget(level, target);
						b.playSound(b.sound("attack", SoundEvents.RAVAGER_ATTACK), Math.min(4f, b.kind.volume), b.kind.pitch);
					}
				}
				if (t >= b.kind.attackSeconds * 20) {
					b.setState(IDLE);
					cooldown = 10 + (int) (b.kind.attackSeconds * 10);
				}
				return;
			}
			if (target == null) return;
			double d = b.distanceTo(target);
			b.getLookControl().setLookAt(target, 30f, 30f);
			if (d <= reach(target) && cooldown == 0) {
				begin(false);
				return;
			}
			// Bigfoot throws what it finds at whoever keeps their distance.
			if (b.kind.shy && d > 8 && d < 22 && cooldown == 0 && b.random.nextInt(30) == 0 && b.hasLineOfSight(target)) {
				begin(true);
				return;
			}
			double speed = d > 14 && !b.kind.shy ? 0.85 : b.kind.runFactor;
			if (b.tickCount % 5 == 0) b.getNavigation().moveTo(target, speed);
		}

		private double reach(LivingEntity target) {
			return b.kind.reach + target.getBbWidth() * 0.5;
		}

		private void begin(boolean rock) {
			b.getNavigation().stop();
			b.setState(ATTACK);
			t = 0;
			struck = false;
			throwing = rock;
		}

		private void throwRock(ServerLevel level, LivingEntity target) {
			Vec3 from = b.getEyePosition(), to = target.getEyePosition();
			for (int i = 0; i < 12; i++) {
				Vec3 p = from.lerp(to, i / 12.0).add(0, Math.sin(Math.PI * i / 12.0) * 2, 0);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState()), p.x, p.y, p.z, 4, 0.15, 0.15, 0.15, 0);
			}
			b.playSound(SoundEvents.WITCH_THROW, 1.5f, 0.6f);
			target.hurtServer(level, b.damageSources().mobAttack(b), (float) b.kind.attack * 0.6f);
			Vec3 push = target.position().subtract(b.position()).multiply(1, 0, 1).normalize().scale(0.6);
			target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.25, push.z));
			com.sparky.lanternring.RingPowers.syncVelocity(target);
		}
	}

	/** Badly hurt, it runs from what hurt it and comes back once it has its breath. */
	static final class FleeGoal extends Goal {
		private final Beast b;

		FleeGoal(Beast b) {
			this.b = b;
			setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return b.kind.flee > 0 && b.getHealth() < b.getMaxHealth() * b.kind.flee && b.getLastHurtByMob() != null && b.tickCount - b.getLastHurtByMobTimestamp() < 200;
		}

		@Override
		public void start() {
			b.setState(FLEE);
			LivingEntity from = b.getLastHurtByMob();
			if (from == null) return;
			Vec3 away = b.position().subtract(from.position()).multiply(1, 0, 1).normalize().scale(24);
			b.getNavigation().moveTo(b.getX() + away.x, b.getY(), b.getZ() + away.z, b.kind.runFactor * 1.1);
		}

		@Override
		public boolean canContinueToUse() {
			return canUse() && !b.getNavigation().isDone();
		}

		@Override
		public void stop() {
			b.setState(IDLE);
		}
	}

	/** What it killed, it eats: head down, the eat clip, and its health back. */
	static final class EatGoal extends Goal {
		private final Beast b;
		private @Nullable Vec3 meal;
		private int t;

		EatGoal(Beast b) {
			this.b = b;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity last = b.getLastHurtMob();
			if (last == null || last.isAlive() || b.tickCount - b.getLastHurtMobTimestamp() > 100 || !b.eats(last)) return false;
			meal = last.position();
			return true;
		}

		@Override
		public void start() {
			t = 0;
			b.getNavigation().moveTo(meal.x, meal.y, meal.z, 1.0);
		}

		@Override
		public boolean canContinueToUse() {
			return t < 90;
		}

		@Override
		public void tick() {
			t++;
			if (meal != null && b.position().distanceTo(meal) < b.kind.reach + 1.5) {
				b.getNavigation().stop();
				if (b.state() != EAT) b.setState(EAT);
				if (t % 10 == 0) {
					b.heal((float) (b.getMaxHealth() * 0.02));
					b.playSound(SoundEvents.GENERIC_EAT.value(), 1.4f, b.kind.pitch);
				}
			}
		}

		@Override
		public void stop() {
			b.setState(IDLE);
			b.hunger = 2400;
			b.setLastHurtMob(null);
		}
	}

	// ---- the boss's dead ----

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (bar != null) bar.removeAllPlayers();
		if (kind.boss && level() instanceof ServerLevel level) storm(level, false);
	}

	// ---- clips the client needs to know about on the server too (the special's length) ----

	@Override
	public void aiStep() {
		super.aiStep();
		if (!level().isClientSide() && state() == SPECIAL && stateTicks > kind.specialSeconds * 20) setState(IDLE);
	}

	/** The boxes of this creature, for the tests. */
	public AABB box() {
		return getBoundingBox();
	}
}
