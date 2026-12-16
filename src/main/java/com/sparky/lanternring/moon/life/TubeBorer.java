package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.moon.MoonBlocks;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonTerrain;
import com.sparky.lanternring.moon.MoonWorld;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The tube borer: thirty blocks of worm that live in the lava tubes. It is blind and hears through the rock: sprinting,
 * landing, digging and fighting call it, sneaking does not. It comes along the middle of the tube, opens its four petals,
 * and throws itself at the noise. If that misses, the drill jams and its throat lies open. Thrown helium crystals make it
 * swallow and sit there glowing. Badly hurt, it goes down through the floor and comes up under you.
 *
 * <p>It moves through the moon's own rock and never through anything a player has built: that stops it dead.
 * The head leads, {@link BorerSegment}s follow in its track.
 */
public class TubeBorer extends Monster {
	public static final int SLEEP = 0, LISTEN = 1, HUNT = 2, LUNGE = 3, CHEW = 4, STUNNED = 5, DIVE = 6;
	/** How much bigger than its model it is drawn, and how far apart its rings are. */
	public static final float SCALE = 1.25f;
	public static final double SPACING = 1.95;
	public static final int OPENS = 14;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(TubeBorer.class, EntityDataSerializers.INT);

	public final Mood mood = new Mood(40, 14, 12, 9, 4, 8, 12);
	private final List<Vec3> trail = new ArrayList<>();
	private final List<BorerSegment> body = new ArrayList<>();
	private final ServerBossEvent bar = new ServerBossEvent(Mth.createInsecureUUID(random), Component.translatable("entity.lanternring.tube_borer"),
			BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
	private @Nullable Vec3 nest;
	private Vec3 heading = new Vec3(0, 0, 1);
	private double speed;
	private int t, wait, unheard, stun = 70;
	private boolean dived, struck;
	private @Nullable ServerPlayer prey;

	public TubeBorer(EntityType<? extends TubeBorer> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
		xpReward = 80;
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 160).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 16)
				.add(Attributes.FOLLOW_RANGE, 40).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ARMOR, 6);
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, SLEEP);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void setState(int s) {
		entityData.set(STATE, s);
		t = 0;
	}

	/** Its body, front to back. */
	public List<BorerSegment> body() {
		return body;
	}

	// ---- the way it goes ----

	@Override
	public void travel(Vec3 input) {
		// It is moved along its track below, not by walking.
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	/**
	 * The floor of the tube here; off the moon's tubes (an egg in the overworld, a summon) the top of the ground, so it
	 * lies on it and never hangs in the air (MODPOLISH, J 15 Dec: "still floats in game").
	 */
	private double floor(double x, double z) {
		double[] tube = tube(x, z);
		if (tube != null) return tube[0] < tube[4] ? Math.floor(tube[3] - 5.5) + 1 : getY();
		return level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
	}

	private double @Nullable [] tube(double x, double z) {
		return MoonWorld.is(level()) ? MoonTerrain.tubeNear(x, z) : null;
	}

	/** Along the tube toward a place, drawn to its middle; straight there once it is near. */
	private Vec3 way(Vec3 to) {
		Vec3 d = new Vec3(to.x - getX(), 0, to.z - getZ());
		if (d.lengthSqr() < 0.01) return heading;
		double[] tube = tube(getX(), getZ());
		if (tube == null || d.length() < 13) return d.normalize();
		Vec3 along = new Vec3(-tube[2], 0, tube[1]);
		if (along.dot(d) < 0) along = along.scale(-1);
		double back = Math.min(1.5, tube[0] / Math.max(1, tube[4]));
		return along.add(tube[1] * back, 0, tube[2] * back).normalize();
	}

	private void turn(Vec3 to, float most) {
		float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
		float now = Mth.approachDegrees(getYRot(), yaw, most);
		setYRot(now);
		yBodyRot = yHeadRot = now;
		heading = new Vec3(-Math.sin(now * Mth.DEG_TO_RAD), 0, Math.cos(now * Mth.DEG_TO_RAD));
	}

	private void step(ServerLevel level, double up) {
		Vec3 was = position();
		setPos(getX() + heading.x * speed, getY() + up, getZ() + heading.z * speed);
		double moved = position().distanceTo(was);
		float pitch = moved < 0.02 ? 0 : (float) (-Math.atan2(getY() - was.y, Math.hypot(getX() - was.x, getZ() - was.z)) * Mth.RAD_TO_DEG);
		setXRot(Mth.approachDegrees(getXRot(), Mth.clamp(pitch, -80, 80), 9));
		if (trail.isEmpty() || trail.getFirst().distanceTo(position()) > 0.15) {
			trail.addFirst(position());
			while (trail.size() > 400) trail.removeLast();
		}
		if (speed > 0.1 && tickCount % 3 == 0) dust(level, position().add(heading.scale(1.5)), 8, 1.4);
	}

	private double toFloor() {
		return Mth.clamp(floor(getX(), getZ()) - getY(), -0.35, 0.35);
	}

	// ---- the body ----

	private void follow(ServerLevel level) {
		if (trail.isEmpty()) lay();
		int want = (int) MoonSettings.BORER.get();
		body.removeIf(Entity::isRemoved);
		while (body.size() < want && isAlive()) {
			BorerSegment s = MoonMobs.SEGMENT.create(level, EntitySpawnReason.TRIGGERED);
			if (s == null) return;
			s.setup(this, body.size(), want);
			Vec3 at = along((body.size() + 1) * SPACING);
			s.snapTo(at.x, at.y, at.z, getYRot(), 0);
			body.add(s);
			level.addFreshEntity(s);
		}
		Vec3 front = position();
		for (int i = 0; i < body.size(); i++) {
			BorerSegment s = body.get(i);
			s.setup(this, i, body.size());
			Vec3 at = along((i + 1) * SPACING), d = front.subtract(at);
			s.setPos(at);
			if (d.lengthSqr() > 0.01) {
				float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90;
				s.turn(yaw, (float) (-Math.atan2(d.y, Math.hypot(d.x, d.z)) * Mth.RAD_TO_DEG));
			}
			front = at;
		}
	}

	/** The place {@code far} blocks back along its track. */
	private Vec3 along(double far) {
		Vec3 from = position();
		for (Vec3 p : trail) {
			double d = from.distanceTo(p);
			if (d >= far) return d < 1e-6 ? p : from.lerp(p, far / d);
			far -= d;
			from = p;
		}
		return from.subtract(heading.scale(far));
	}

	/** A body that has not moved yet lies back along the tube. */
	private void lay() {
		trail.clear();
		Vec3 p = position(), dir = heading.scale(-1);
		for (int i = 0; i < 180; i++) {
			trail.addLast(p);
			double[] tube = tube(p.x, p.z);
			if (tube != null) {
				Vec3 a = new Vec3(-tube[2], 0, tube[1]);
				if (a.dot(dir) < 0) a = a.scale(-1);
				double back = Math.min(1, tube[0] / Math.max(1, tube[4]));
				dir = dir.scale(3).add(a.add(tube[1] * back, 0, tube[2] * back)).normalize();
			}
			double y = p.y + Mth.clamp(floor(p.x, p.z) - p.y, -0.2, 0.2);
			p = new Vec3(p.x + dir.x * 0.3, y, p.z + dir.z * 0.3);
		}
	}

	/** Puts it to sleep in its nest, lying along the tube. */
	public void settle(Vec3 at) {
		nest = at;
		setPos(at);
		double[] tube = tube(at.x, at.z);
		if (tube != null) turn(new Vec3(-tube[2], 0, tube[1]), 360);
		lay();
	}

	// ---- what it hears ----

	/** How far off a player can be heard. */
	private static double loud(ServerPlayer p) {
		Vec3 v = p.getKnownMovement();
		double going = Math.hypot(v.x, v.z);
		double n = p.isCrouching() ? going > 0.02 ? 4 : 2 : p.isSprinting() ? 30 : going > 0.03 ? 17 : 5;
		if (p.isSwinging()) n = Math.max(n, 24);
		if (!p.onGround() && !p.getAbilities().flying && v.y < -0.2) n = Math.max(n, 22);
		return n;
	}

	private @Nullable ServerPlayer hear(ServerLevel level) {
		ServerPlayer best = null;
		double most = 0;
		for (ServerPlayer p : level.players()) {
			if (p.isCreative() || p.isSpectator() || !p.isAlive() || Math.abs(p.getY() - getY()) > 14) continue;
			double n = loud(p) - Math.sqrt(p.distanceToSqr(this));
			if (n > most) {
				most = n;
				best = p;
			}
		}
		return best;
	}

	// ---- its life ----

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		t++;
		if (nest == null) nest = position();
		if (wait > 0) wait--;
		if (prey != null && (prey.isRemoved() || !prey.isAlive() || prey.level() != level || prey.isCreative() || prey.isSpectator())) prey = null;
		ServerPlayer heard = tickCount % 4 == 0 ? hear(level) : null;
		if (heard != null) {
			prey = heard;
			unheard = 0;
		} else {
			unheard++;
		}
		switch (state()) {
			case SLEEP -> {
				speed = 0;
				step(level, toFloor());
				if (tickCount % 20 == 0) heal(2);
				if (heard != null) {
					setState(LISTEN);
					playSound(SoundEvents.WARDEN_LISTENING, 2.5f, 0.5f);
				}
			}
			case LISTEN -> {
				speed = 0;
				step(level, toFloor());
				if (prey != null) turn(way(prey.position()), 2);
				if (swallow(level)) break;
				if (t > 34 && prey != null && unheard < 30) {
					setState(HUNT);
					playSound(SoundEvents.WARDEN_ROAR, 3f, 0.55f);
				} else if (t > 140) {
					prey = null;
					setState(SLEEP);
				}
			}
			case HUNT -> hunt(level);
			case LUNGE -> lunge(level);
			case CHEW -> {
				speed = Math.max(0.05, speed * 0.85);
				step(level, toFloor());
				if (t % 8 == 2) playSound(SoundEvents.GENERIC_EAT.value(), 2f, 0.4f);
				if (t > 28) {
					wait = 45;
					setState(HUNT);
				}
			}
			case STUNNED -> {
				speed = 0;
				step(level, toFloor());
				if (t % 10 == 0) level.sendParticles(ParticleTypes.GLOW, getX(), getY() + 2, getZ(), 6, 1.4, 1, 1.4, 0);
				if (t > stun) {
					wait = 30;
					stun = 70;
					playSound(SoundEvents.WARDEN_AGITATED, 2.5f, 0.5f);
					setState(HUNT);
				}
			}
			case DIVE -> dive(level);
			default -> setState(SLEEP);
		}
		crush(level);
		follow(level);
		bar(level);
	}

	private void hunt(ServerLevel level) {
		if (swallow(level)) return;
		boolean lost = prey == null || unheard > 140;
		Vec3 to = lost ? nest : prey.position();
		double d = Math.hypot(to.x - getX(), to.z - getZ());
		if (lost && d < 3) {
			prey = null;
			setState(SLEEP);
			return;
		}
		turn(way(to), 4.5f);
		speed = Math.min(speed + 0.012, (lost ? 0.16 : 0.31) * (getHealth() < getMaxHealth() * 0.4 ? 1.15 : 1));
		if (blocked(level, 2.4)) {
			jam(level, 60);
			return;
		}
		step(level, toFloor());
		if (tickCount % 24 == 0) playSound(SoundEvents.RAVAGER_STEP, 2.4f, 0.4f);
		if (tickCount % 70 == 0) playSound(SoundEvents.WARDEN_AGITATED, 2.4f, 0.5f);
		if (lost || wait > 0) return;
		// Off the moon's tubes it goes under: far prey is reached through the ground, and it comes up beneath it.
		if (tube(getX(), getZ()) == null && d > 14 && t > 40 && random.nextInt(30) == 0) {
			setState(DIVE);
			return;
		}
		float off = Math.abs(Mth.wrapDegrees((float) (Mth.atan2(to.z - getZ(), to.x - getX()) * Mth.RAD_TO_DEG) - 90 - getYRot()));
		if (d < 10.5 && off < 28 && Math.abs(to.y - getY()) < 7) {
			setState(LUNGE);
			struck = false;
			playSound(SoundEvents.RAVAGER_ROAR, 3f, 0.45f);
		}
	}

	private void lunge(ServerLevel level) {
		if (t <= OPENS) {
			// Draws back, opens, and takes aim; the last ticks it is committed.
			speed = t < 6 ? -0.06 : 0;
			if (prey != null && t < OPENS - 4) turn(prey.position().subtract(position()), 8);
			step(level, toFloor());
			return;
		}
		if (t == OPENS + 1) playSound(SoundEvents.RAVAGER_ATTACK, 3f, 0.4f);
		speed = t < OPENS + 10 ? 0.95 : speed * 0.8;
		if (blocked(level, 3.2)) {
			jam(level, 80);
			return;
		}
		step(level, toFloor());
		Vec3 mouth = position().add(heading.scale(2.6)).add(0, 1.5, 0);
		for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(mouth, 3.4, 3.6, 3.4), this::bites)) {
			if (struck || !o.hurtServer(level, damageSources().mobAttack(this), strength())) continue;
			struck = true;
			o.setDeltaMovement(heading.x * 0.9, 0.4, heading.z * 0.9);
			RingPowers.syncVelocity(o);
		}
		if (struck) {
			playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 2.5f, 0.5f);
			setState(CHEW);
			return;
		}
		double[] tube = tube(mouth.x, mouth.z);
		boolean wall = tube != null && tube[0] > tube[4] - 1.5;
		if (wall && t > OPENS + 3) jam(level, 80);
		else if (t > OPENS + 17) jam(level, 50);   // a miss: the drill goes into the floor
	}

	private float strength() {
		return (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * MoonSettings.FIERCE.get());
	}

	private boolean bites(LivingEntity o) {
		return o != this && o.isAlive() && !(o instanceof TubeBorer) && !(o instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()));
	}

	/** Stuck fast, its throat open. */
	private void jam(ServerLevel level, int ticks) {
		stun = ticks;
		speed = 0;
		setState(STUNNED);
		dust(level, position().add(heading.scale(3)).add(0, 1, 0), 50, 1.2);
		playSound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 2.5f, 0.5f);
		playSound(SoundEvents.RAVAGER_STUNNED, 3f, 0.5f);
	}

	/** Helium crystals on the ground before it: it cannot help itself. */
	private boolean swallow(ServerLevel level) {
		if (tickCount % 5 != 0) return false;
		for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(4, 2, 4), i -> i.getItem().is(MoonBlocks.HELIUM))) {
			i.getItem().shrink(1);
			if (i.getItem().isEmpty()) i.discard();
			stun = 130;
			setState(STUNNED);
			playSound(SoundEvents.PLAYER_BURP, 3f, 0.4f);
			playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 3f, 0.5f);
			level.sendParticles(ParticleTypes.GLOW, getX(), getY() + 2, getZ(), 60, 1.6, 1.4, 1.6, 0);
			return true;
		}
		return false;
	}

	private void dive(ServerLevel level) {
		if (t == 1) playSound(SoundEvents.WARDEN_DIG, 3f, 0.6f);
		if (t < 34) {
			speed = 0.2;
			step(level, -0.28);
			dust(level, new Vec3(getX(), floor(getX(), getZ()), getZ()), 12, 1.6);
			return;
		}
		Vec3 to = prey != null && (inTube(prey.position()) || tube(prey.getX(), prey.getZ()) == null) ? prey.position() : nest;
		if (t < 80) {
			// Under him, unseen; the floor trembles where it will come up.
			Vec3 d = new Vec3(to.x - getX(), 0, to.z - getZ());
			if (d.length() > 0.8) turn(d, 14);
			speed = Math.min(0.75, d.length() * 0.2);
			step(level, 0);
			if (t > 55) {
				Vec3 up = new Vec3(getX(), floor(getX(), getZ()), getZ());
				dust(level, up, 10, 1.3);
				if (t % 6 == 0) level.playSound(null, up.x, up.y, up.z, SoundEvents.RAVAGER_STEP, getSoundSource(), 2f, 0.4f);
			}
			struck = false;
			return;
		}
		speed = 0.12;
		double ground = floor(getX(), getZ());
		if (t < 98) {
			step(level, Math.min(0.85, ground + 2.6 - getY()));
			if (t == 88) playSound(SoundEvents.RAVAGER_ROAR, 3f, 0.5f);
			dust(level, new Vec3(getX(), ground, getZ()), 16, 1.5);
			for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.3, 1, 0.3), this::bites)) {
				if (struck || !o.hurtServer(level, damageSources().mobAttack(this), strength() * 0.8f)) continue;
				struck = true;
				o.setDeltaMovement(o.getDeltaMovement().add(0, 0.6, 0));
				RingPowers.syncVelocity(o);
			}
			return;
		}
		step(level, toFloor());
		if (t > 110) {
			wait = 40;
			setState(HUNT);
		}
	}

	private boolean inTube(Vec3 p) {
		double[] tube = tube(p.x, p.z);
		return tube != null && tube[0] < tube[4] - 1 && Math.abs(p.y - tube[3]) < 12;
	}

	/** Something a player built stands {@code ahead} of it. It never breaks it. */
	private boolean blocked(ServerLevel level, double ahead) {
		Vec3 at = position().add(heading.scale(ahead));
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(at.x - 1.2, at.y + 0.1, at.z - 1.2), BlockPos.containing(at.x + 1.2, at.y + 2.6, at.z + 1.2))) {
			BlockState s = level.getBlockState(p);
			if (!s.isAir() && !MoonBlocks.natural(s) && !s.getCollisionShape(level, p).isEmpty()) return true;
		}
		return false;
	}

	/** Anybody in the way of that weight is shoved aside. */
	private void crush(ServerLevel level) {
		if (speed < 0.12 || tickCount % 5 != 0) return;
		List<Entity> parts = new ArrayList<>(body);
		parts.add(this);
		for (Entity part : parts) {
			for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, part.getBoundingBox().deflate(0.5), this::bites)) {
				Vec3 away = o.position().subtract(part.position()).multiply(1, 0, 1);
				away = away.lengthSqr() < 1e-3 ? new Vec3(heading.z, 0, -heading.x) : away.normalize();
				if (o.hurtServer(level, damageSources().mobAttack(this), strength() * 0.25f)) {
					o.setDeltaMovement(away.x * 0.6, 0.25, away.z * 0.6);
					RingPowers.syncVelocity(o);
				}
			}
		}
	}

	private void dust(ServerLevel level, Vec3 at, int n, double wide) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, MoonBlocks.SEA_ROCK.defaultBlockState()), at.x, at.y + 0.2, at.z, n, wide, 0.2, wide, 0.12);
	}

	private void bar(ServerLevel level) {
		bar.setProgress(getHealth() / getMaxHealth());
		if (tickCount % 10 != 0) return;
		for (ServerPlayer p : level.players()) {
			if (state() != SLEEP && p.distanceToSqr(this) < 45 * 45) bar.addPlayer(p);
			else bar.removePlayer(p);
		}
	}

	// ---- being hurt ----

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.IN_WALL) || state() == DIVE) return false;
			amount *= state() == STUNNED ? 1.8f : state() == LUNGE ? 1 : 0.4f;
			if (state() != STUNNED) playSound(SoundEvents.ARMADILLO_HURT_REDUCED, 1.4f, 0.4f);
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && isAlive()) {
			if (source.getEntity() instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
				prey = p;
				unheard = 0;
			}
			if (state() == SLEEP) setState(LISTEN);
			if (!dived && getHealth() < getMaxHealth() * 0.4f && state() != STUNNED) {
				dived = true;
				setState(DIVE);
			}
		}
		return hurt;
	}

	/** A hit on one of its rings. */
	boolean hurtRing(ServerLevel level, DamageSource source, float amount) {
		return hurtServer(level, source, amount * 0.8f);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			bar.removeAllPlayers();
			MoonDwellers.gone(level, nest == null ? blockPosition() : BlockPos.containing(nest));
			if (source.getEntity() instanceof ServerPlayer p) WhatsNew.done(p, "moon.borer");
		}
	}

	@Override
	protected void tickDeath() {
		deathTime++;
		if (!(level() instanceof ServerLevel level)) return;
		// It goes out from the tail forward, ring by ring.
		int left = body.size();
		if (deathTime > 40 && deathTime % 3 == 0 && left > 0) {
			BorerSegment s = body.removeLast();
			dust(level, s.position().add(0, 1, 0), 26, 1.2);
			level.sendParticles(ParticleTypes.GLOW, s.getX(), s.getY() + 1.6, s.getZ(), 8, 0.9, 0.9, 0.9, 0);
			s.playSound(SoundEvents.RAVAGER_STEP, 1.5f, 0.5f);
			s.discard();
		}
		for (BorerSegment s : body) s.setup(this, body.indexOf(s), body.size());
		if (deathTime > 46 && left == 0 && !isRemoved()) {
			dust(level, position().add(0, 1, 0), 60, 1.6);
			remove(RemovalReason.KILLED);
		}
	}

	@Override
	public void remove(RemovalReason reason) {
		bar.removeAllPlayers();
		for (BorerSegment s : body) s.discard();
		body.clear();
		super.remove(reason);
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer p) {
		super.stopSeenByPlayer(p);
		bar.removePlayer(p);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) mood.tick(state());
	}

	@Override
	public boolean removeWhenFarAway(double d) {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 120 * 120;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		if (nest != null) out.store("Nest", Vec3.CODEC, nest);
		out.putBoolean("Dived", dived);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		nest = in.read("Nest", Vec3.CODEC).orElse(null);
		dived = in.getBooleanOr("Dived", false);
		float yaw = getYRot() * Mth.DEG_TO_RAD;
		heading = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return state() == SLEEP ? SoundEvents.WARDEN_HEARTBEAT : null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WARDEN_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WARDEN_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.5f;
	}

	@Override
	protected float getSoundVolume() {
		return 2f;
	}
}
