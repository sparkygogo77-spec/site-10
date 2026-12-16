package com.sparky.lanternring.body;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Rotwalker;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🤸 BODIES2 (J 16 Dec: "I WANT mobs to react harshly to each shot more than the one previously so damage looks real ... i want
 * things to struggle to keep their balance based on how high i shot them with how much velocity and how much power and weight
 * they have to oppose the force toppling them from a bullet"). Every living body is a standing pendulum on its feet. A round
 * tips it by where it went in (high up tips the top away, in the legs sweeps the feet so the top comes toward the shooter, off
 * to one side turns it), by the round's strength, against the body's weight and sturdiness; each round in a short while does
 * more than the last, and a hurt body less able to hold itself. Pushed past a point it stumbles, its feet running under it
 * to catch itself; past another it goes over, lies a moment and gets up. All of it lives here on the server and goes to
 * every player as a {@link SwayState}; the numbers are J's Physics page ({@link HitSettings.Physics}).
 */
public final class Balance {
	/** Its heat goes no higher. */
	public static final float MOST_HEAT = 6;
	/** Below this share of its height a round sweeps the feet; above, it tips the top. */
	static final double PIVOT = 0.33;
	private static final Identifier SPEED = LanternRing.id("sway");

	/** One body's balance: lean and how fast it is going over (radians, radians a tick, in the world's x and z). */
	static final class Body {
		double lx, lz, wx, wz, heat;
		int phase, timer, weak, step;
		/** What was last sent, so a body at rest sends nothing. */
		SwayState sent;
	}

	private static final Map<LivingEntity, Body> LIVE = new WeakHashMap<>();

	private Balance() {
	}

	public static void register() {
		SwayState.init();
		ServerLifecycleEvents.SERVER_STARTING.register(s -> LIVE.clear());
		ServerTickEvents.END_SERVER_TICK.register(Balance::tick);
	}

	/** Who has a balance of its own: every living thing but players and the two great bosses. */
	public static boolean has(LivingEntity e) {
		return !(e instanceof Player) && e instanceof Mob && !(e instanceof EnderDragon) && !(e instanceof WitherBoss);
	}

	private static HitSettings.Physics physics() {
		return HitSettings.SERVER.physics;
	}

	/** How sturdy it is apart from its weight: by the life in it, a chicken 0.7, a man 1, a golem 1.6. */
	static double sturdy(LivingEntity e) {
		return Mth.clamp(Math.pow(e.getMaxHealth() / 20.0, 0.3), 0.7, 2.2);
	}

	/** How much a round moves it for its weight: 1 for a man, more the lighter, less the heavier; J's weight slider bends it. */
	static double light(LivingEntity e) {
		return Math.pow(MobTraits.moves(e), physics().weight);
	}

	static boolean four(LivingEntity e) {
		return Corpses.four(e);
	}

	private static boolean flies(LivingEntity e) {
		return Creatures.of(e).plan().flies() && !e.onGround();
	}

	/** It can take steps to catch itself. */
	private static boolean steps(LivingEntity e) {
		return e.onGround() && !e.isInWater() && !flies(e) && !e.isPassenger();
	}

	/** It can go over. */
	private static boolean topples(LivingEntity e) {
		if (!physics().knockdowns || e.isInWater() || flies(e) || e.isPassenger()) return false;
		return !(e instanceof Rotwalker z && z.game() != null);
	}

	/** How much more this round does for the rounds just before it and for the hurt already in the body. */
	static double buildup(LivingEntity e, double heat) {
		double b = physics().buildup, hurt = 1 - Mth.clamp(e.getHealth() / Math.max(1, e.getMaxHealth()), 0, 1);
		return (1 + 0.55 * heat * b) * (1 + 0.8 * hurt * b);
	}

	/**
	 * A round went into a living body: at {@code h} along {@code dir}, {@code force} strong (a 1911 up close 1, a Deagle 7, the
	 * AWM 35). It is pushed, turned by how far off its middle it went in, and tipped by how high, all by its weight, and more
	 * for each round before it.
	 */
	public static void hit(LivingEntity e, BodyMap.Hit h, Vec3 dir, double force) {
		if (!has(e) || !(e.level() instanceof ServerLevel level) || force <= 0) return;
		HitSettings.Physics ph = physics();
		Body b = LIVE.computeIfAbsent(e, k -> new Body());
		RandomSource r = level.getRandom();
		double light = light(e), sturdy = sturdy(e), more = buildup(e, b.heat), root = Math.sqrt(force);
		Vec3 flat = dir.multiply(1, 0, 1);
		if (flat.lengthSqr() < 1e-6) {
			double a = r.nextDouble() * Math.PI * 2;
			flat = new Vec3(Math.cos(a), 0, Math.sin(a));
		}
		flat = flat.normalize();
		Vec3 side = new Vec3(-flat.z, 0, flat.x);
		double tall = Math.max(0.2, e.getBbHeight()), wide = Math.max(0.2, e.getBbWidth());
		double up = Mth.clamp((h.in().y - e.getY()) / tall, 0, 1);
		// How far off its middle, -1 to 1 across: off-middle turns it and tips it a little sideways too.
		double off = Mth.clamp(h.in().subtract(e.position()).dot(side) / (wide * 0.5), -1, 1);
		double lever = up >= PIVOT ? (up - PIVOT) / (1 - PIVOT) : -0.8 * (PIVOT - up) / PIVOT;
		// Never twice the same: a little this way or that, a little more or less.
		double jitter = (r.nextDouble() - 0.5) * 0.6, size = 0.9 + r.nextDouble() * 0.2;
		Vec3 way = flat.add(side.scale(0.3 * off + jitter)).normalize();
		if (four(e)) {
			// Long on four legs: hard to tip end over end, easy to roll.
			Vec3 face = Vec3.directionFromRotation(0, e.yBodyRot);
			double along = way.dot(face);
			way = way.subtract(face.scale(along * 0.55));
		}
		double kick = Mth.clamp(0.165 * Math.pow(force, 0.55) * ph.push * more * light / Math.sqrt(sturdy) * size * lever, -1.2, 1.2);
		// A hip shot still rocks it a little.
		if (Math.abs(lever) < 0.15) kick += 0.02 * root * ph.push * light * Math.signum(lever == 0 ? 1 : lever);
		b.wx += way.x * kick;
		b.wz += way.z * kick;
		if (b.phase == SwayState.FALLS || b.phase >= SwayState.DOWN) {
			// Already going or gone over: it only hurries along the way it goes.
			double a = Math.hypot(b.lx, b.lz);
			if (a > 1e-3) {
				b.wx += b.lx / a * Math.abs(kick) * 0.3;
				b.wz += b.lz / a * Math.abs(kick) * 0.3;
			}
		}
		BodyPart part = h.part();
		if (part.leg()) b.weak = Math.max(b.weak, 24 + (int) (12 * root));
		b.heat = Math.min(MOST_HEAT, b.heat + 0.7 + 0.3 * Math.min(4, root));
		// Pushed along: the lighter and the harder hit, the further.
		double push = Mth.clamp(0.035 * root * ph.push * more * light, 0, 0.9);
		e.push(flat.x * push, 0, flat.z * push);
		// Turned about its middle: in on its left side it swings its left back.
		float turn = (float) Mth.clamp(-off * 11 * root * ph.push * light * more, -55, 55);
		if (Math.abs(turn) > 0.5f && b.phase < SwayState.FALLS) {
			e.setYRot(e.getYRot() + turn);
			e.yBodyRot += turn;
			e.setYHeadRot(e.getYHeadRot() + turn * (part.head() ? 1.4f : 0.6f));
		}
		e.needsSync = true;
		send(e, b);
	}

	/** Where it was leaning and how fast it was going, as it died: {lean x, lean z, speed}; null when standing still. */
	public static double[] dying(LivingEntity e) {
		Body b = LIVE.remove(e);
		if (b == null) return null;
		speed(e, 1);
		double a = Math.hypot(b.lx, b.lz);
		return a < 0.05 ? null : new double[] {b.lx, b.lz, Math.hypot(b.wx, b.wz)};
	}

	private static void tick(MinecraftServer server) {
		if (LIVE.isEmpty()) return;
		HitSettings.Physics ph = physics();
		for (LivingEntity e : new ArrayList<>(LIVE.keySet())) {
			Body b = LIVE.get(e);
			if (b == null) continue;
			if (e.isRemoved() || !e.isAlive() || !(e.level() instanceof ServerLevel level)) {
				LIVE.remove(e);
				continue;
			}
			step(level, e, b, ph);
			b.heat *= 0.992;
			if (b.weak > 0) b.weak--;
			if (b.phase == SwayState.STANDS && Math.hypot(b.lx, b.lz) < 0.004 && Math.hypot(b.wx, b.wz) < 0.002 && b.heat < 0.04) {
				LIVE.remove(e);
				speed(e, 1);
				e.removeAttached(SwayState.TYPE);
				continue;
			}
			send(e, b);
		}
	}

	private static void step(ServerLevel level, LivingEntity e, Body b, HitSettings.Physics ph) {
		double a = Math.hypot(b.lx, b.lz);
		switch (b.phase) {
			case SwayState.FALLS -> {
				double ux = a < 1e-4 ? b.wx : b.lx / a, uz = a < 1e-4 ? b.wz : b.lz / a, n = Math.hypot(ux, uz);
				if (n < 1e-6) {
					ux = 1;
					n = 1;
				}
				ux /= n;
				uz /= n;
				double w = b.wx * ux + b.wz * uz;
				// Gravity has it: faster the further over.
				w += 0.045 * Math.sin(a) + 0.008;
				a += w;
				if (a >= Mth.HALF_PI) {
					a = Mth.HALF_PI;
					if (w > 0.14) w = -w * 0.22;
					else {
						w = 0;
						b.phase = SwayState.DOWN;
						b.timer = (int) Mth.clamp((26 + 10 * b.heat) / Math.sqrt(ph.balance), 20, 110);
						land(level, e);
					}
				}
				b.lx = ux * a;
				b.lz = uz * a;
				b.wx = ux * w;
				b.wz = uz * w;
				speed(e, 0);
				stop(e);
				e.setDeltaMovement(e.getDeltaMovement().multiply(0.7, 1, 0.7));
			}
			case SwayState.DOWN -> {
				speed(e, 0);
				stop(e);
				e.setDeltaMovement(e.getDeltaMovement().multiply(0.6, 1, 0.6));
				if (--b.timer <= 0) {
					b.phase = SwayState.GETS_UP;
					b.timer = 18;
					level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), e.getSoundSource(), 0.6f, 0.7f);
				}
			}
			case SwayState.GETS_UP -> {
				speed(e, 0);
				stop(e);
				double share = Mth.clamp(--b.timer / 18.0, 0, 1);
				// Slowly off the ground, then the last of it at once.
				share = share * share * (3 - 2 * share);
				double was = Math.max(a, 1e-4), now = Mth.HALF_PI * share;
				b.lx *= now / was;
				b.lz *= now / was;
				b.wx = b.wz = 0;
				if (b.timer <= 0) {
					b.phase = SwayState.STANDS;
					b.lx = b.lz = 0;
					b.heat *= 0.6;
				}
			}
			default -> stand(level, e, b, ph, a);
		}
	}

	/** On its feet: it springs back, a hurt or leg-shot body less, and steps to catch itself, or goes over. */
	private static void stand(ServerLevel level, LivingEntity e, Body b, HitSettings.Physics ph, double a) {
		double hp = Mth.clamp(e.getHealth() / Math.max(1, e.getMaxHealth()), 0, 1);
		Wounds w = Wounds.of(e);
		double legs = Math.max(0.3, 1 - 0.22 * (w.legL + w.legR));
		double stiff = 0.16 * ph.balance * Math.sqrt(sturdy(e)) * (0.5 + 0.5 * hp) * legs * (b.weak > 0 ? 0.5 : 1) * (four(e) ? 1.35 : 1);
		// Over it is, the more gravity pulls it further.
		double fall = 0.022;
		b.wx += (fall - stiff) * b.lx - 0.16 * b.wx;
		b.wz += (fall - stiff) * b.lz - 0.16 * b.wz;
		b.lx += b.wx;
		b.lz += b.wz;
		a = Math.hypot(b.lx, b.lz);
		double catches = 0.24 * Math.pow(ph.balance, 0.4), over = (four(e) ? 0.95 : 0.62) * Math.pow(ph.balance, 0.3) * (b.weak > 0 ? 0.8 : 1);
		if (a > over && topples(e)) {
			b.phase = SwayState.FALLS;
			double ws = Math.max(0.04, Math.hypot(b.wx, b.wz));
			b.wx = b.lx / a * ws;
			b.wz = b.lz / a * ws;
			e.ejectPassengers();
			if (e.getVehicle() != null) e.stopRiding();
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, e.getSoundSource(), 0.7f, 0.6f + level.getRandom().nextFloat() * 0.2f);
			return;
		}
		if (a > catches && steps(e)) {
			// Its feet run under it, the way it leans, and bring it back over them.
			b.phase = SwayState.STUMBLES;
			double go = Mth.clamp(0.07 + 0.32 * (a - catches), 0, 0.34);
			Vec3 v = e.getDeltaMovement();
			e.setDeltaMovement(b.lx / a * go, v.y, b.lz / a * go);
			e.needsSync = true;
			// Feet can only catch a body going over slowly enough: hit too hard, it goes on over.
			double out = (b.wx * b.lx + b.wz * b.lz) / a;
			if (out < 0.05) {
				b.lx *= 0.92;
				b.lz *= 0.92;
			}
			stop(e);
			speed(e, 0.35);
			if (b.step++ % 6 == 0) {
				BlockState s = level.getBlockState(e.getOnPos());
				if (!s.isAir()) level.playSound(null, e.getX(), e.getY(), e.getZ(), s.getSoundType().getStepSound(), e.getSoundSource(), 0.5f, 0.8f + level.getRandom().nextFloat() * 0.3f);
			}
			return;
		}
		b.phase = SwayState.STANDS;
		b.step = 0;
		// Shaken, it goes slower until it has got its breath back.
		speed(e, 1 - Math.min(0.55, 0.09 * b.heat * ph.buildup));
	}

	private static void land(ServerLevel level, LivingEntity e) {
		BlockState s = level.getBlockState(e.getOnPos());
		float big = Math.min(2, 0.5f + e.getBbWidth() * e.getBbHeight() * 0.25f);
		level.playSound(null, e.getX(), e.getY(), e.getZ(), e.getBbWidth() * e.getBbHeight() > 3 ? SoundEvents.PLAYER_BIG_FALL : SoundEvents.PLAYER_SMALL_FALL, e.getSoundSource(), big, 0.8f);
		if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), e.getX(), e.getY() + 0.1, e.getZ(), 8 + (int) (e.getBbWidth() * 10), e.getBbHeight() * 0.4, 0.05, e.getBbHeight() * 0.4, 0.12);
	}

	private static void stop(LivingEntity e) {
		if (e instanceof Mob m) m.getNavigation().stop();
		e.setJumping(false);
	}

	/** Its walking speed, this share of what it would be. */
	private static void speed(LivingEntity e, double share) {
		AttributeInstance a = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		if (share >= 0.999) a.removeModifier(SPEED);
		else a.addOrUpdateTransientModifier(new AttributeModifier(SPEED, Math.max(-1, share - 1), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	private static float q(double v) {
		return Math.round(v * 512) / 512f;
	}

	/** Its state to everyone who sees it, when it has changed. */
	private static void send(LivingEntity e, Body b) {
		SwayState s = new SwayState(q(b.lx), q(b.lz), Math.round(b.heat * 20) / 20f, b.phase);
		if (s.equals(b.sent)) return;
		b.sent = s;
		e.setAttached(SwayState.TYPE, s);
	}
}
