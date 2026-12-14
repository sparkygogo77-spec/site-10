package com.sparky.lanternring.sea;

import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.sea.SeaKind.Act;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.dolphin.Dolphin;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One animal of the deep seas. They share a body that swims or walks like something with weight (it turns at its own rate,
 * gathers speed, looks where it is going and steers round rock) and differ in what they want: see {@link #think}.
 */
public class SeaCreature extends WaterAnimal {
	public static final int IDLE = 0, CRUISE = 1, FAST = 2, SLEEP = 3;
	private static final EntityDataAccessor<Integer> ACT = SynchedEntityData.defineId(SeaCreature.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> GAIT = SynchedEntityData.defineId(SeaCreature.class, EntityDataSerializers.INT);
	/** The kraken's phase while it flees with its ink behind it. */
	private static final int JETTING = 9;

	public final SeaKind kind;

	// ---- server mind
	private int actTicks, cooldown, phase, phaseTicks, awake, misses, hungry = 400;
	private double speed, wantSpeed;
	private Vec3 aim = Vec3.ZERO;
	private @Nullable Vec3 goal, detour;
	private int goalTicks, detourTicks;
	private @Nullable LivingEntity prey;
	private boolean landed, inked;
	private float heldHurt;

	// ---- client picture (the renderer reads it)
	public String clip = "", fromClip = "";
	public float clipTime, prevClipTime, fromTime, fade, roll, rollO, pitch, pitchO;
	private int shownAct = -1;

	public SeaCreature(EntityType<? extends SeaCreature> type, Level level, SeaKind kind) {
		super(type, level);
		this.kind = kind;
		xpReward = (int) Math.min(60, 2 + kind.health / 8);
	}

	public static AttributeSupplier.Builder attributes(SeaKind kind) {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, kind.health).add(Attributes.MOVEMENT_SPEED, 0.2)
				.add(Attributes.KNOCKBACK_RESISTANCE, kind.health > 80 ? 1 : kind.health > 25 ? 0.4 : 0)
				.add(Attributes.STEP_HEIGHT, kind.crawls ? Math.max(1.1, kind.height * 0.6) : 0.6)
				.add(Attributes.ARMOR, kind.crawls && kind.health > 80 ? 10 : kind == SeaKind.ISOPOD ? 8 : 0).add(Attributes.FOLLOW_RANGE, 48);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ACT, -1);
		builder.define(GAIT, IDLE);
	}

	public @Nullable Act act() {
		int a = entityData.get(ACT);
		return a < 0 ? null : Act.values()[a];
	}

	public int gait() {
		return entityData.get(GAIT);
	}

	/** Starts a move, unless another one is still running. */
	public void begin(Act a) {
		if (act() != null && act() != Act.HURT) return;
		entityData.set(ACT, a.ordinal());
		actTicks = 0;
		landed = false;
		heldHurt = 0;
		SoundEvent s = SeaSounds.of(a, kind);
		if (s != null) playSound(s, big() ? 3f : 1f, 0.92f + random.nextFloat() * 0.16f);
	}

	private boolean big() {
		return kind.health > 80;
	}

	// ---- mind -------------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (cooldown > 0) cooldown--;
		if (awake > 0) awake--;
		if (hungry > 0) hungry--;
		phaseTicks++;
		Act a = act();
		if (a != null) {
			actTicks++;
			during(level, a);
			if (act() == a && actTicks >= a.ticks) {
				entityData.set(ACT, -1);
				ended(a);
			}
		}
		if (getTarget() != null && !huntable(getTarget())) setTarget(null);
		if (prey != null && (!prey.isAlive() || prey.isRemoved() || distanceToSqr(prey) > 60 * 60)) prey = null;
		wantSpeed = -1;
		think(level);
		if (wantSpeed < 0) wander(level);
		steer(level);
	}

	private void think(ServerLevel level) {
		Act a = act();
		switch (kind) {
			case MANTA -> {
				Player p = watched(level, 14);
				if (awake > 0) flee(p != null ? p.position() : position().subtract(getLookAngle().scale(4)));
				else if (p != null && p.isInWater()) circle(p, 8, kind.cruise * 1.15);   // a curious animal: it comes to look, keeping its distance
			}
			case HATCHETFISH -> school(level);
			case LIONS_MANE -> sting(level);
			case GLOW_MOSASAUR -> {
				if (getTarget() != null) strike(level, getTarget(), Act.JAWS, 15, 4.2);
				else if (!hunt(level, 34, Act.JAWS)) {
					Player p = watched(level, 24);
					if (p != null && p.isInWater() && phaseTicks % 1200 < 500) circle(p, 15, kind.cruise);
				}
			}
			case MEGALODON -> megalodon(level);
			case ANGLER -> angler(level);
			case GULPER -> gulper(level);
			case ISOPOD, VENT_CRAB -> scavenger(level);
			case REEF_CRAB -> {
				notice(level, getLastHurtByMob() != null ? 20 : 6.5);
				if (getTarget() == null) break;
				Vec3 at = getTarget().position();
				if (a != null) hold(at);
				else if (cooldown == 0 && awake <= 0) {
					begin(Act.THREAT);
					awake = 400;
					hold(at);
				} else if (cooldown == 0 && flat(getTarget()) < 5.2) begin(Act.CRUSH);
				else toward(at, kind.fast);
			}
			case WRECK_CRAB -> wreck(level);
			case KRAKEN -> kraken(level);
		}
	}

	private void megalodon(ServerLevel level) {
		Player p = getTarget() instanceof Player t ? t : awake > 0 ? null : watched(level, 34);
		if (p != null && !p.isInWater() && phase != 2) p = null;
		if (p == null) {
			phase = 0;
			misses = 0;
			setTarget(null);
			hunt(level, 44, Act.LUNGE);
			return;
		}
		setTarget(p);
		if (phase == 0) {   // seen: it comes in and goes round you, closer each time
			phase = 1;
			phaseTicks = 0;
			playSound(SeaSounds.MEGALODON_NEAR, 4f, 1f);
		}
		if (phase == 1) {
			circle(p, 16 - Math.min(5, phaseTicks / 60.0), phaseTicks > 120 ? 6 : 4);
			int wait = level.getDifficulty().getId() < 3 ? 150 : 80;
			if (phaseTicks > wait && act() == null && (facing(p.position()) > 0.2 || phaseTicks > wait + 100) && open(level, p.position())) {
				phase = 2;
				phaseTicks = 0;
				begin(Act.LUNGE);
			}
		} else if (phase == 2) {
			toward(p.getEyePosition(), act() == Act.LUNGE && actTicks < 14 ? 5 : kind.fast);
			if (bite(level, p, 16, 3.4)) {
				entityData.set(ACT, -1);
				begin(Act.SHAKE);
				misses = 0;
				phase = 3;
				phaseTicks = 0;
			} else if (phaseTicks > 70) {
				phase = 3;
				phaseTicks = 0;
				misses++;
			}
		} else {   // carries on past, then turns for another look
			toward(position().add(getLookAngle().multiply(1, 0, 1).normalize().scale(20)).add(0, p.getY() - getY(), 0), kind.fast * 0.6);
			if (phaseTicks > 60) {
				phase = 1;
				phaseTicks = 0;
				if (misses >= 4) {   // not worth it
					setTarget(null);
					awake = 600;
				}
			}
		}
	}

	/** It waits with its lamp out. Your light brings it from far off; inside seven blocks it opens and is on you. */
	private void angler(ServerLevel level) {
		LivingEntity t = getTarget();
		if (t == null && tickCount % 10 == 0) {
			Player p = watched(level, 30);
			if (p != null && (DiveLight.level(p) >= 7 || distanceTo(p) < 11)) setTarget(t = p);
		}
		if (t == null) {
			hunt(level, 10, Act.BITE);
			return;
		}
		double d = distanceTo(t);
		if (act() == Act.BITE) toward(t.getEyePosition(), actTicks < 5 ? 0.6 : kind.fast);
		else if (cooldown > 20) toward(position().scale(2).subtract(t.position()), 2);
		else if (d < 6.5 && cooldown == 0 && facing(t.position()) > 0.7 && hasLineOfSight(t)) begin(Act.BITE);
		else toward(t.getEyePosition(), d > 14 ? 2 : 1.1);
		if (act() == Act.BITE && bite(level, t, 7, 1.5)) cooldown = 60;
	}

	/** All mouth and no courage: it comes at you out of the dark, but a good light turns it round. */
	private void gulper(ServerLevel level) {
		LivingEntity t = getTarget();
		if (t == null && tickCount % 10 == 0 && awake == 0) setTarget(t = watched(level, 22));
		if (t == null) {
			if (awake > 0 && goal == null) flee(position().subtract(getLookAngle().scale(4)));
			else hunt(level, 14, Act.SNAP);
			return;
		}
		double d = distanceTo(t);
		if (d < 9 && DiveLight.level(t) >= 9 && act() != Act.SNAP) {
			awake = 80;
			goal = null;
			setTarget(null);
			playSound(SeaSounds.GULPER, 1f, 1.4f);
			flee(t.position());
			return;
		}
		if (act() == null && d < 3.6 && cooldown == 0) begin(Act.SNAP);
		toward(t.getEyePosition(), act() == Act.SNAP ? 5 : d < 10 ? kind.fast * 0.8 : 2.2);
		if (act() == Act.SNAP && bite(level, t, 6, 1.6)) {
			cooldown = 70;
			t.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0), this);
			t.setAirSupply(Math.max(0, t.getAirSupply() - 60));   // it takes your breath with the water
		}
	}

	private void sting(ServerLevel level) {
		if (tickCount % 8 == 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.4, 0.8, 0.4), e -> e != this && !spared(e))) {
				if (e instanceof SeaCreature s && (s.kind == kind || s.big())) continue;
				if (e.hurtServer(level, damageSources().mobAttack(this), 3)) {
					e.addEffect(new MobEffectInstance(MobEffects.POISON, 90, 0), this);
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), this);
					playSound(SeaSounds.STING, 1f, 1f);
				}
			}
		}
		if (cooldown == 0 && watched(level, 9) != null) {
			begin(Act.STING);
			cooldown = 360;
		}
	}

	private void scavenger(ServerLevel level) {
		if (act() == Act.CURL) {
			hold(position().add(forward()));
			return;
		}
		Player p = watched(level, 4.5);
		if (kind == SeaKind.VENT_CRAB && p != null) {
			flee(p.position());
			return;
		}
		if (kind == SeaKind.ISOPOD && p != null && cooldown == 0 && p.getKnownMovement().lengthSqr() > 0.01) {
			begin(Act.CURL);
			cooldown = 240;
			return;
		}
		if (tickCount % 20 == 3) {   // whatever sinks is food
			List<ItemEntity> food = level.getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(9, 3, 9), i -> i.getItem().has(DataComponents.FOOD));
			if (!food.isEmpty()) {
				ItemEntity f = food.getFirst();
				goal = f.position();
				goalTicks = 60;
				if (distanceToSqr(f) < 2.5) {
					playSound(SeaSounds.CRAB, 0.6f, 1.6f);
					f.getItem().shrink(1);
					if (f.getItem().isEmpty()) f.discard();
					heal(4);
				}
			}
		}
	}

	/** A wreck on the sea floor, until you are close enough to see that it breathes. */
	private void wreck(ServerLevel level) {
		Act a = act();
		if (awake == 0 && a == null) {
			if (gait() != SLEEP) {
				entityData.set(GAIT, SLEEP);
				setTarget(null);
				playSound(SeaSounds.CREAK, 2f, 0.7f);
			}
			hold(position().add(forward()));
			if (watched(level, 9.5) != null) {
				entityData.set(GAIT, IDLE);
				awake = 900;
				begin(Act.THREAT);
				SeaMobs.quake(level, position(), 0.7f, 26);
			}
			return;
		}
		notice(level, 18);
		if (a == Act.SETTLE) hold(position().add(forward()));
		else if (getTarget() == null) {
			if (awake < 500 && awake > 10 && a == null) {
				begin(Act.SETTLE);
				awake = Act.SETTLE.ticks - 2;
				hold(position().add(forward()));
			}
		} else {
			awake = Math.max(awake, 600);
			if (a == null && flat(getTarget()) < 9.5 && cooldown == 0) begin(Act.FIGHT);
			if (act() != null) hold(getTarget().position());
			else toward(getTarget().position(), kind.fast);
		}
	}

	private void kraken(ServerLevel level) {
		Act a = act();
		if (phase == JETTING) {   // hurt badly: it left its ink behind and jets off into the dark
			if (phaseTicks > 130) phase = 0;
			else if (a == Act.INK && actTicks < 14 || goal == null) hold(position().add(forward()));
			else toward(goal, kind.fast);
			return;
		}
		notice(level, awake > 0 ? 30 : 17);
		if (getTarget() == null && a == null && tickCount % 40 == 0) {   // it strangles sharks: J's own clip
			for (SeaCreature s : level.getEntitiesOfClass(SeaCreature.class, getBoundingBox().inflate(13, 10, 13), s -> s.kind == SeaKind.MEGALODON && s.isAlive())) setTarget(s);
		}
		LivingEntity t = getTarget();
		if (t == null) {
			if (a != null) hold(position().add(forward()));
			else if (awake == 0 && (tickCount + getId() * 97) % 2400 < 1500) {
				entityData.set(GAIT, SLEEP);
				hold(position().add(forward()));
			}
			return;
		}
		if (awake == 0 && a == null) begin(Act.THREAT);
		awake = Math.max(awake, 900);
		double d = flat(t), up = t.getY() - getY();
		if (act() == null && cooldown == 0 && d < 15 && up < 17) begin(random.nextBoolean() || d > 12 ? Act.GRAB : Act.SLAM);
		if (act() != null) hold(t.position());
		else toward(t.position(), d > 12 ? 2.6 : 1.2);
	}

	/** What a move does while it runs. */
	private void during(ServerLevel level, Act a) {
		LivingEntity t = getTarget() != null ? getTarget() : prey;
		if (kind == SeaKind.KRAKEN && a == Act.GRAB && t != null && actTicks >= a.hit && actTicks < 118) {
			Vec3 mouth = position().add(forward().scale(8.5 - 2.5 * Math.min(1, (actTicks - a.hit) / 50.0))).add(0, 5, 0);
			Vec3 pull = mouth.subtract(t.position());
			if (!landed && pull.length() > 13) return;   // the arm closed on water
			landed = true;
			if (heldHurt >= 14) {   // hit it hard enough and it lets go
				entityData.set(ACT, -1);
				cooldown = 50;
				begin(Act.HURT);
				return;
			}
			t.setDeltaMovement(pull.scale(0.9 / Math.max(0.9, pull.length())));
			t.setAirSupply(Math.max(0, t.getAirSupply() - 2));
			RingPowers.syncVelocity(t);
			if (actTicks % 15 == 0) {
				t.hurtServer(level, damageSources().mobAttack(this), 5);
				playSound(SeaSounds.CREAK, 1.6f, 1.1f);
			}
		}
		if (landed || actTicks != a.hit) return;
		if (a == Act.SLAM || a == Act.CRUSH || a == Act.FIGHT) {
			landed = true;
			double reach = a == Act.SLAM ? 15 : kind.reach + (a == Act.FIGHT ? 4.5 : 2.4);
			Vec3 f = forward();
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach, 3, reach), e -> e != this && !spared(e))) {
				Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
				if (to.length() > reach + 1 || to.length() > 2 && to.normalize().dot(f) < 0.25) continue;
				if (e.hurtServer(level, damageSources().mobAttack(this), a == Act.SLAM ? 13 : a == Act.FIGHT ? 12 : 9)) {
					Vec3 away = to.lengthSqr() < 0.01 ? f : to.normalize();
					e.setDeltaMovement(away.scale(a == Act.CRUSH ? 0.4 : 0.9).add(0, 0.45, 0));
					RingPowers.syncVelocity(e);
				}
			}
			Vec3 at = position().add(f.scale(Math.min(reach, 8) * 0.8));
			level.sendParticles(ParticleTypes.BUBBLE, at.x, at.y + 0.5, at.z, a == Act.CRUSH ? 25 : 110, 2.5, 0.6, 2.5, 0.25);
			playSound(SeaSounds.SLAM, a == Act.CRUSH ? 1f : 3f, a == Act.CRUSH ? 1.5f : 0.9f);
			if (a != Act.CRUSH) SeaMobs.quake(level, position(), a == Act.SLAM ? 1.1f : 0.8f, 30);
		} else if (a == Act.INK) {
			landed = true;
			level.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 4, getZ(), 400, 4, 3, 4, 0.12);
			for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(9), p -> !spared(p))) p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 70, 0), this);
		}
	}

	private void ended(Act a) {
		switch (a) {
			case GRAB, SLAM -> cooldown = 60 + random.nextInt(50);
			case CRUSH, FIGHT -> cooldown = 25 + random.nextInt(25);
			case BITE, SNAP, JAWS -> cooldown = Math.max(cooldown, 30);
			case THREAT -> cooldown = 10;
			case SETTLE -> entityData.set(GAIT, SLEEP);
			default -> {
			}
		}
	}

	/** Small food, when it has not eaten for a while. True while it is after something. */
	private boolean hunt(ServerLevel level, double range, Act with) {
		if (prey == null) {
			if (hungry > 0 || tickCount % 20 != 0) return false;
			double near = range * range;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(range, range * 0.6, range), this::eats)) {
				if (e.isInWater() && distanceToSqr(e) < near && open(level, e.position())) {
					near = distanceToSqr(e);
					prey = e;
				}
			}
			if (prey == null) return false;
			phaseTicks = 0;
		}
		strike(level, prey, with, big() ? 22 : 5, kind.reach * 0.35 + 1);
		if (prey != null && !prey.isAlive()) {
			prey = null;
			hungry = 1200 + random.nextInt(1200);
			heal(10);
		} else if (phaseTicks > 400) {
			prey = null;
			hungry = 300;
		}
		return true;
	}

	private boolean eats(LivingEntity e) {
		SeaKind k = e instanceof SeaCreature s ? s.kind : null;
		return switch (kind) {
			case MEGALODON -> k == SeaKind.MANTA || k == SeaKind.REEF_CRAB || k == SeaKind.GULPER || e instanceof Squid || e instanceof Dolphin;
			case GLOW_MOSASAUR -> k == SeaKind.ANGLER || k == SeaKind.HATCHETFISH || e instanceof Squid;
			case ANGLER, GULPER -> k == SeaKind.HATCHETFISH || e instanceof AbstractFish;
			default -> false;
		};
	}

	/** Goes for it, opens up when close, bites once. */
	private void strike(ServerLevel level, LivingEntity t, Act with, float damage, double near) {
		double d = distanceTo(t);
		if (act() == null && cooldown == 0 && d < kind.reach + 5 && facing(t.position()) > 0.6) begin(with);
		toward(t.getEyePosition(), d > 12 || act() != null ? kind.fast : kind.fast * 0.6);
		if (act() == with && bite(level, t, damage, near)) cooldown = 50;
	}

	/** The teeth: only what is really in front of the mouth while it shuts is bitten. */
	private boolean bite(ServerLevel level, LivingEntity t, float damage, double near) {
		Act a = act();
		if (a == null || landed || a.hit < 0 || actTicks < a.hit - 5 || actTicks > a.hit + 14) return false;
		Vec3 mouth = getBoundingBox().getCenter().add(getLookAngle().scale(kind.reach));
		if (t.getBoundingBox().distanceToSqr(mouth) > near * near) return false;
		landed = true;
		boolean hit = t.hurtServer(level, damageSources().mobAttack(this), damage);
		if (hit && big()) {
			t.setDeltaMovement(getLookAngle().scale(0.9));
			RingPowers.syncVelocity(t);
			level.sendParticles(ParticleTypes.BUBBLE, mouth.x, mouth.y, mouth.z, 40, 1, 1, 1, 0.3);
		}
		playSound(SeaSounds.SNAP, big() ? 3f : 1.2f, big() ? 0.6f : 1.1f);
		return hit;
	}

	private void school(ServerLevel level) {
		Player p = watched(level, 5);
		if (p != null || awake > 0) {
			flee(p != null ? p.position() : position().subtract(getLookAngle().scale(3)));
			return;
		}
		if (tickCount % 15 == getId() % 15) {
			prey = null;
			for (SeaCreature s : level.getEntitiesOfClass(SeaCreature.class, getBoundingBox().inflate(14), s -> s.kind == kind && s.getId() < getId()))
				if (prey == null || s.getId() < prey.getId()) prey = s;
			for (SeaCreature s : level.getEntitiesOfClass(SeaCreature.class, getBoundingBox().inflate(7), s -> s.kind.health > 25 && !s.kind.crawls && s.kind != SeaKind.MANTA))
				if (s.gait() == FAST || s.act() == Act.BITE || s.act() == Act.SNAP) awake = 40;
		}
		if (prey != null) {   // the lowest number leads; everyone else has a place of their own round it
			double turn = getId() * 2.399, r = 0.8 + getId() % 5 * 0.45;
			Vec3 place = prey.position().add(Math.cos(turn) * r, (getId() % 7 - 3) * 0.28, Math.sin(turn) * r).add(prey.getLookAngle().scale(1.2));
			toward(place, Mth.clamp(place.distanceTo(position()) * 1.3, 0.8, kind.fast));
		}
	}

	// ---- wanting ----------------------------------------------------------------------------------------------------

	/** The nearest player it could care about. */
	private @Nullable Player watched(ServerLevel level, double range) {
		return level.getNearestPlayer(getX(), getY() + getBbHeight() / 2, getZ(), range + getBbWidth() / 2, e -> e instanceof Player q && q.isAlive() && !spared(q));
	}

	private void notice(ServerLevel level, double range) {
		if (getTarget() == null && tickCount % 10 == 0) {
			Player p = watched(level, range);
			if (p != null && (p.isInWater() || p.getY() < getY() + getBbHeight() + 2)) setTarget(p);
		}
		if (getTarget() != null && distanceTo(getTarget()) > Math.max(34, range * 1.6)) setTarget(null);
	}

	private static boolean huntable(LivingEntity t) {
		return t.isAlive() && !t.isRemoved() && !spared(t);
	}

	private static boolean spared(LivingEntity e) {
		return e instanceof Player p && (p.isCreative() || p.isSpectator());
	}

	private void toward(Vec3 at, double blocksPerSecond) {
		aim = at.subtract(position());
		wantSpeed = blocksPerSecond;
	}

	/** Stands and turns to face it. */
	private void hold(Vec3 at) {
		aim = at.subtract(position());
		wantSpeed = 0;
	}

	private void flee(Vec3 from) {
		Vec3 away = position().subtract(from);
		if (away.lengthSqr() < 0.01) away = getLookAngle();
		aim = away.normalize().add(0, (random.nextDouble() - 0.5) * 0.3, 0).scale(10);
		wantSpeed = kind.fast;
	}

	private void circle(Entity round, double radius, double v) {
		Vec3 off = position().subtract(round.position()).multiply(1, 0, 1);
		double now = Math.atan2(off.z, off.x) + (getId() % 2 == 0 ? 0.5 : -0.5);
		toward(round.position().add(Math.cos(now) * radius, 1.5 + Math.sin(tickCount * 0.02) * 2, Math.sin(now) * radius), v);
	}

	private double flat(Entity e) {
		return Math.hypot(e.getX() - getX(), e.getZ() - getZ());
	}

	private Vec3 forward() {
		return Vec3.directionFromRotation(0, getYRot());
	}

	/** 1 straight ahead, -1 behind. */
	private double facing(Vec3 at) {
		return at.subtract(position()).normalize().dot(getLookAngle());
	}

	private void wander(ServerLevel level) {
		if (act() != null) {
			hold(position().add(forward()));
			return;
		}
		if (goal != null && (goalTicks-- <= 0 || position().distanceToSqr(goal) < 4 + kind.reach * kind.reach)) goal = null;
		if (goal == null) {
			if (kind.crawls && random.nextInt(60) != 0) {
				hold(position().add(forward()));
				return;
			}
			goal = somewhere(level);
			goalTicks = 160 + random.nextInt(200);
			if (goal == null) {
				toward(position().add(forward().yRot(0.8f).scale(10)), kind.crawls ? 0 : kind.cruise * 0.5);
				return;
			}
		}
		double lazy = kind == SeaKind.LIONS_MANE ? 0.55 + 0.45 * Math.sin(tickCount * 0.14) : kind == SeaKind.MANTA ? 1 + 0.25 * Math.sin(tickCount * 0.013 + getId()) : 1;
		toward(goal, kind.cruise * lazy);
	}

	private @Nullable Vec3 somewhere(ServerLevel level) {
		double far = kind.crawls ? 6 + kind.width * 2.5 : kind == SeaKind.LIONS_MANE ? 12 : 14 + kind.reach * 5;
		for (int i = 0; i < 10; i++) {
			double yaw = Math.toRadians(getYRot()) + (random.nextDouble() - 0.5) * (i < 6 ? 2.4 : 6.2), d = far * (0.4 + random.nextDouble() * 0.6);
			int x = Mth.floor(getX() - Math.sin(yaw) * d), z = Mth.floor(getZ() + Math.cos(yaw) * d);
			if (!level.hasChunk(x >> 4, z >> 4)) continue;
			int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
			if (floor > level.getSeaLevel() - 3) continue;
			if (kind.crawls) {
				if (Math.abs(floor - getY()) < 3 + kind.height) return new Vec3(x + 0.5, floor, z + 0.5);
				continue;
			}
			double clear = kind.height * 0.5 + 1.5, low = Math.max(kind.low, floor + clear), high = Math.min(kind.high, level.getSeaLevel() - 2 - kind.height);
			if (low > high) continue;
			double y = Mth.clamp(getY() + (random.nextDouble() - 0.5) * 10, low, high);
			if (wet(level, x, Mth.floor(y), z)) return new Vec3(x + 0.5, y, z + 0.5);
		}
		return null;
	}

	// ---- body -------------------------------------------------------------------------------------------------------

	static boolean wet(Level level, int x, int y, int z) {
		BlockPos p = new BlockPos(x, y, z);
		return level.getFluidState(p).is(FluidTags.WATER) && level.getBlockState(p).getCollisionShape(level, p).isEmpty();
	}

	private static boolean wetAt(Level level, Vec3 v) {
		return wet(level, Mth.floor(v.x), Mth.floor(v.y), Mth.floor(v.z));
	}

	/** Room for the whole body {@code ahead} blocks further along {@code dir}. */
	private boolean clear(Level level, Vec3 dir, double ahead) {
		Vec3 mid = position().add(0, getBbHeight() / 2, 0), side = new Vec3(-dir.z, 0, dir.x).normalize();
		double w = kind.width * 0.45, h = kind.height * 0.45;
		for (double d = Math.min(1, ahead); ; d = Math.min(ahead, d + 1.6)) {
			Vec3 c = mid.add(dir.scale(d));
			if (!wetAt(level, c)) return false;
			if (w > 0.4 && (!wetAt(level, c.add(side.scale(w))) || !wetAt(level, c.subtract(side.scale(w))) || !wetAt(level, c.add(0, -h, 0)) || !wetAt(level, c.add(0, h, 0)))) return false;
			if (d >= ahead) return true;
		}
	}

	private boolean open(Level level, Vec3 to) {
		Vec3 from = getBoundingBox().getCenter(), d = to.subtract(from);
		for (double s = 0; s < 1; s += 1.5 / Math.max(1.5, d.length())) if (!wetAt(level, from.add(d.scale(s)))) return false;
		return true;
	}

	/** Turns toward {@link #aim} at the body's own rate and gathers or loses speed. */
	private void steer(ServerLevel level) {
		if (!isInWater()) {
			speed *= 0.8;
			return;
		}
		boolean onFloor = kind.crawls && phase != JETTING, upright = onFloor || kind == SeaKind.LIONS_MANE;
		Vec3 dir = aim.lengthSqr() < 1e-6 ? getLookAngle() : aim.normalize();
		if (onFloor) {
			dir = dir.multiply(1, 0, 1);
			dir = dir.lengthSqr() < 1e-6 ? forward() : dir.normalize();
		} else if (detourTicks > 0 && detour != null) {
			detourTicks--;
			dir = detour;
		} else if (tickCount % 3 == 0 && wantSpeed > 0.2) {
			double look = kind.reach + 1.5 + speed * 0.45;
			Vec3 now = getLookAngle();
			if (!clear(level, now, look) || !clear(level, dir, Math.min(look, Math.max(1, aim.length())))) {
				Vec3 best = null;
				double score = -9;
				for (int yaw = -150; yaw <= 150; yaw += 30) {
					for (int up = -50; up <= 50; up += 50) {
						Vec3 d = Vec3.directionFromRotation(getXRot() * 0.3f + up, getYRot() + yaw);
						double s = d.dot(dir) + 0.6 * d.dot(now) - Math.abs(up) * 0.004;
						if (s > score && clear(level, d, look)) {
							score = s;
							best = d;
						}
					}
				}
				if (best != null) {
					detour = dir = best;
					detourTicks = 8;
				} else wantSpeed *= 0.2;
			}
		}
		float yawWant = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90f, pitchWant = (float) (-Math.asin(Mth.clamp(dir.y, -1, 1)) * Mth.RAD_TO_DEG);
		boolean idling = wantSpeed == 0 && act() == null && getTarget() == null;
		float rate = kind.turn * (act() != null && wantSpeed > 0 ? 1.7f : wantSpeed > kind.cruise * 1.5 ? 1.4f : idling ? 0.3f : 1f);
		float yaw = getYRot() + Mth.clamp(Mth.wrapDegrees(yawWant - getYRot()), -rate, rate);
		setYRot(yaw);
		setYBodyRot(yaw);
		setYHeadRot(yaw);
		setXRot(upright ? 0 : Mth.clamp(getXRot() + Mth.clamp(pitchWant - getXRot(), -rate, rate), -60, 60));
		double turnLeft = Math.abs(Mth.wrapDegrees(yawWant - yaw)), go = wantSpeed * (kind.crawls || big() ? Mth.clamp(1.3 - turnLeft / 90, 0.15, 1) : 1);
		speed += Mth.clamp(go - speed, -kind.fast * 0.06, kind.fast * 0.045);
		if (gait() != SLEEP || wantSpeed > 0.05) entityData.set(GAIT, speed < 0.12 ? IDLE : speed > kind.cruise * 1.7 + 0.4 ? FAST : CRUISE);
		Vec3 v;
		if (onFloor) v = forward().scale(speed / 20).add(0, onGround() ? -0.08 : Math.max(-0.35, getDeltaMovement().y - 0.03), 0);
		else if (upright) v = dir.scale(speed / 20).add(0, 0.012 * Math.sin(tickCount * 0.14), 0);   // pulses: up with each squeeze of the bell, a slow sink between
		else v = getLookAngle().scale(speed / 20);
		setDeltaMovement(v);
	}

	@Override
	public void travel(Vec3 input) {
		Vec3 v = getDeltaMovement();
		if (!isInWater()) {   // stranded: it falls, and flops
			v = new Vec3(v.x * 0.9, v.y - 0.07, v.z * 0.9);
			if (onGround() && isAlive() && !kind.crawls && !big() && random.nextInt(12) == 0) v = new Vec3((random.nextDouble() - 0.5) * 0.3, 0.35, (random.nextDouble() - 0.5) * 0.3);
		} else if (!isAlive()) v = new Vec3(v.x * 0.94, Math.max(-0.12, v.y - 0.006), v.z * 0.94);
		setDeltaMovement(v);
		move(MoverType.SELF, v);
		if (horizontalCollision && isAlive()) {
			goal = null;
			detourTicks = 0;
			if (kind.crawls) speed *= 0.6;
		}
	}

	/** A long body: the box reaches along it, so the head and the root of the tail can both be hit and there is little air at its sides. */
	@Override
	protected AABB makeBoundingBox(Vec3 at) {
		AABB box = super.makeBoundingBox(at);
		if (kind != SeaKind.MEGALODON && kind != SeaKind.GLOW_MOSASAUR) return box;   // also while the parent is still being built, when kind is not known yet
		double half = kind == SeaKind.MEGALODON ? 2.6 : 3.4, yaw = Math.toRadians(getYRot());
		return box.inflate(Math.abs(Math.sin(yaw)) * half, 0, Math.abs(Math.cos(yaw)) * half);
	}

	@Override
	public boolean isPushable() {
		return kind != null && !big();
	}

	@Override
	protected void doPush(Entity e) {
		if (!big()) super.doPush(e);
	}

	@Override
	public boolean canBeLeashed() {
		return !big();
	}

	@Override
	protected void handleAirSupply(ServerLevel level, int air) {
		if (!big()) super.handleAirSupply(level, air);   // the giants only lie there; they do not die on a beach in 15 seconds
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (kind == SeaKind.ISOPOD && act() == Act.CURL) amount *= 0.15f;
		if (!super.hurtServer(level, source, amount)) return false;
		if (!isAlive()) return true;
		awake = Math.max(awake, 120);
		heldHurt += amount;
		if (gait() == SLEEP) entityData.set(GAIT, IDLE);
		if (source.getEntity() instanceof LivingEntity by && huntable(by) && kind.health > 25 && kind != SeaKind.MANTA && kind != SeaKind.LIONS_MANE) {
			setTarget(by);
			awake = kind == SeaKind.MEGALODON ? 0 : Math.max(awake, 600);
		}
		if (kind == SeaKind.ISOPOD) begin(Act.CURL);
		else if (kind == SeaKind.KRAKEN && !inked && getHealth() < getMaxHealth() * 0.5f) {
			inked = true;
			entityData.set(ACT, -1);
			begin(Act.INK);
			phase = JETTING;
			phaseTicks = 0;
			Vec3 from = source.getSourcePosition(), away = from == null ? forward() : position().subtract(from).multiply(1, 0, 1).normalize();
			goal = position().add(away.scale(40)).add(0, 9, 0);
			goalTicks = 200;
		} else if (act() == null && kind != SeaKind.WRECK_CRAB && kind != SeaKind.LIONS_MANE && kind != SeaKind.VENT_CRAB) begin(Act.HURT);
		return true;
	}

	@Override
	protected void tickDeath() {
		deathTime++;
		if (deathTime >= kind.deathTicks() && !level().isClientSide() && !isRemoved()) {
			level().broadcastEntityEvent(this, (byte) 60);
			remove(Entity.RemovalReason.KILLED);
		}
	}

	@Override
	public int getAmbientSoundInterval() {
		return kind != null && big() ? 260 : 160;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return gait() == SLEEP ? null : SeaSounds.ambient(kind);
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return SeaSounds.hurt(kind);
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return SeaSounds.hurt(kind);
	}

	@Override
	protected float getSoundVolume() {
		return big() ? 2.6f : 0.8f;
	}

	@Override
	public float getVoicePitch() {
		return (isDeadOrDying() ? 0.7f : 1f) * (0.94f + random.nextFloat() * 0.12f);
	}

	@Override
	public boolean removeWhenFarAway(double distanceSqr) {
		return true;
	}

	// ---- client picture ----------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) animate();
		if (kind == SeaKind.MEGALODON || kind == SeaKind.GLOW_MOSASAUR) setBoundingBox(makeBoundingBox(position()));
	}

	private void animate() {
		Act a = act();
		int now = entityData.get(ACT);
		boolean dead = isDeadOrDying();
		float v = (float) (position().distanceTo(new Vec3(xo, yo, zo)) * 20);
		String want = dead ? "death" : a != null ? a.clip : switch (gait()) {
			case SLEEP -> "sleep";
			case FAST -> !kind.crawls ? "fast" : kind == SeaKind.KRAKEN ? "swim" : "walk";
			case CRUISE -> kind == SeaKind.KRAKEN ? "crawl" : kind.crawls ? "walk" : "swim";
			default -> kind == SeaKind.MANTA ? "glide" : "idle";
		};
		if (!want.equals(clip) || now != shownAct && a != null) {
			fromClip = clip;
			fromTime = clipTime;
			fade = fromClip.isEmpty() ? 0 : 1;
			clip = want;
			clipTime = 0;
		}
		shownAct = now;
		prevClipTime = clipTime;
		boolean moving = a == null && !dead && gait() != SLEEP && gait() != IDLE;
		clipTime += 0.05f * (moving ? Mth.clamp(v / Math.max(0.05f, kind.clipSpeed(clip.equals("fast"))), 0.6f, 2.4f) : 1f);
		if (fade > 0) {
			fade = Math.max(0, fade - (big() ? 0.11f : 0.2f));
			fromTime += 0.05f;
		}
		rollO = roll;
		float lean = kind.crawls || kind == SeaKind.LIONS_MANE ? 0 : Mth.clamp(Mth.wrapDegrees(getYRot() - yRotO) * (big() ? 7f : 4f), -38, 38);
		roll += (lean - roll) * 0.12f;
		pitchO = pitch;
		pitch += (getXRot() - pitch) * 0.35f;
	}
}
