package com.sparky.lanternring.slide;

import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.net.SlideSlamPayload;
import com.sparky.lanternring.web.WebShooters;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The server's side of Pass 442 (J, 6 Dec): feet-first landings that break nothing and take no fall damage, the
 * speed slam (running into a mob past a speed hurts and throws it), the pin kick (landing on a mob, or slamming it
 * into a wall, pins it there with a fast, very damaging kick) and the dizzy after (it staggers and turns the wrong
 * way). How each body takes it comes from {@link Reactions}: humanoids fold and slide down, quadrupeds buckle and
 * roll, big bodies are not pinned (they rock back a step and you bounce off). Separate from PowerLandings (the super
 * jump's crater). A floor landing past the slam speed reuses the web-shooters' ground slam hit, never breaking blocks.
 * The player's own movement is client-side (SlideSlamClient), which tells this side what it hit.
 */
public final class SlideSlam {
	/** The pin kick: the hurt before the body's scale, plus this per block a second you came in at, and the most. */
	public static final double PIN_DAMAGE = 8, PIN_PER_SPEED = 0.5, PIN_MOST = 24;
	/** The speed slam's hurt: a base plus this per block a second, and the most. */
	public static final double SLAM_BASE = 2, SLAM_PER_SPEED = 0.5, SLAM_MOST = 20;
	/** How near the client may say a mob was (lag room), and the fastest it may say you went (blocks a tick). */
	private static final double REACH = 4.5, FASTEST = 4;
	/** No fall damage for this many ticks after a landing message (it can come a tick early). */
	private static final int SOFT = 6;
	/** Ticks before the same mob can be slammed again. */
	private static final int AGAIN = 8;

	/** A mob being pinned, made dizzy or rocked back. */
	static final class State {
		int pin, pinTotal, dizzy;
		int reaction, surface;
		Vec3 pinAt = Vec3.ZERO, away = new Vec3(1, 0, 0);
		double slideDown, roll;
		float awayYaw;
		long lastHit = -100;
	}

	private static final Map<LivingEntity, State> STATES = new IdentityHashMap<>();
	private static final Map<UUID, Integer> SOFT_LEFT = new HashMap<>();
	/** Counters for tests: landings, pin kicks, slams into mobs, and the last player rebound. */
	public static int landings, pins, impacts;
	public static Vec3 lastRebound = Vec3.ZERO;

	private SlideSlam() {
	}

	public static void register() {
		Reactions.register();
		PayloadTypeRegistry.serverboundPlay().register(SlideSlamPayload.TYPE, SlideSlamPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SlideSlamPayload.TYPE, SlideSlamPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SlideSlamPayload.TYPE, (payload, context) -> {
			com.sparky.lanternring.MoveGrace.give(context.player());
			handle(context.player(), payload);
		});
		ServerTickEvents.END_SERVER_TICK.register(SlideSlam::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SOFT_LEFT.remove(handler.player.getUUID()));
	}

	/** Whether {@code e} is pinned to a surface right now. */
	public static boolean pinned(LivingEntity e) {
		State s = STATES.get(e);
		return s != null && s.pin > 0;
	}

	/** Whether {@code e} is dizzy right now. */
	public static boolean dizzy(LivingEntity e) {
		State s = STATES.get(e);
		return s != null && s.dizzy > 0;
	}

	static void handle(ServerPlayer player, SlideSlamPayload p) {
		switch (p.action()) {
			case SlideSlamPayload.LAND -> {
				LivingEntity target = mob(player, p.entity());
				int surface = Math.max(0, Math.min(2, p.surface()));
				land(player, surface, clamp(p.x(), 0, FASTEST), clamp(p.y(), 0, 256), p.z() > 0.5, target);
			}
			case SlideSlamPayload.IMPACT -> {
				LivingEntity target = mob(player, p.entity());
				Vec3 v = new Vec3(p.x(), p.y(), p.z());
				if (target == null || v.lengthSqr() < 1e-6) return;
				if (v.length() > FASTEST) v = v.normalize().scale(FASTEST);
				impact(player, target, v);
			}
			case SlideSlamPayload.SLIDE -> {
				WhatsNew.done(player, "slide");
				// Pass 444: everyone watching sees the slide pose.
				send(player, null, new SlideSlamPayload(SlideSlamPayload.POSE, player.getId(), SlideSlamPayload.SLIDE_ON, 0, 0, 0));
			}
			case SlideSlamPayload.SLIDE_END -> send(player, null, new SlideSlamPayload(SlideSlamPayload.POSE, player.getId(), SlideSlamPayload.SLIDE_OFF, 0, 0, 0));
			default -> {
			}
		}
	}

	private static LivingEntity mob(ServerPlayer player, int id) {
		if (id < 0) return null;
		Entity e = player.level().getEntity(id);
		if (!(e instanceof LivingEntity l) || e instanceof Player || !l.isAlive() || l.distanceTo(player) > REACH) return null;
		return l;
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	/**
	 * A feet-first landing on {@code surface} at {@code speed} blocks a tick: no fall damage, no blocks touched, the
	 * landing pose for everyone watching; a mob landed on is pin-kicked; a floor landing past the slam speed hits
	 * round you with the web-shooters' ground slam (never breaking blocks).
	 */
	public static void land(ServerPlayer player, int surface, double speed, double fell, boolean slam, LivingEntity target) {
		player.resetFallDistance();
		SOFT_LEFT.put(player.getUUID(), SOFT);
		send(player, player, new SlideSlamPayload(SlideSlamPayload.POSE, player.getId(), surface, speed, 0, 0));
		if (target != null) {
			pinKick(player, target, SlideSlamPayload.FLOOR, speed);
		} else if (surface == SlideSlamPayload.FLOOR && slam && !WebShooters.slamming(player)) {
			WebShooters.slam(player, fell, false);
		}
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 0.7f, 0.7f);
		landings++;
		WhatsNew.done(player, "feet_landing");
	}

	/** Running (or flying) into {@code target} past the slam speed, at velocity {@code v} blocks a tick. */
	public static void impact(ServerPlayer player, LivingEntity target, Vec3 v) {
		ServerLevel level = player.level();
		State st = STATES.get(target);
		if (st != null && level.getGameTime() - st.lastHit < AGAIN) return;
		Vec3 dir = flat(v, player, target);
		// A wall right behind it: pinned to the wall instead of thrown.
		if (!level.noCollision(target, target.getBoundingBox().move(dir.scale(0.6)))) {
			pinKick(player, target, SlideSlamPayload.WALL, v.length());
			return;
		}
		Reactions.Move m = Reactions.of(target, "slam");
		double bps = v.length() * 20;
		float hurt = (float) (Math.min(SLAM_MOST, SLAM_BASE + bps * SLAM_PER_SPEED) * m.damageScale());
		target.hurtServer(level, level.damageSources().playerAttack(player), hurt);
		State s = state(target, level);
		s.away = dir;
		s.awayYaw = yaw(dir);
		s.dizzy = Math.max(s.dizzy, (int) Math.round(m.dizzyS() * 20));
		String type = Reactions.typeOf(target);
		if (Reactions.resists(type)) {
			s.reaction = SlideSlamPayload.R_ROCK;
			step(target, dir);
			rebound(player, dir, m.reboundBlocks());
		} else {
			double kb = kbResist(target);
			double push = (0.4 + v.length() * 0.8) * (0.5 + m.bounce()) * (1 - kb);
			target.setDeltaMovement(target.getDeltaMovement().add(dir.x * push, 0.3, dir.z * push));
			target.needsSync = true;
			s.reaction = type.equals("quadruped") ? SlideSlamPayload.R_ROLL : SlideSlamPayload.R_NONE;
			shake(player, 0.6f);
		}
		react(target, s);
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ(), 12, 0.3, 0.3, 0.3, 0.3);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1f, 0.8f);
		impacts++;
		WhatsNew.done(player, "speed_slam");
	}

	/**
	 * The pin kick: a fast, very damaging kick that pins {@code target} to {@code surface} (J: "pinning them very
	 * quickly with a very damaging kick since you land with your feet in every direction"). Big bodies and bosses
	 * are not pinned: they take it, rock back a step, and you bounce off.
	 */
	public static void pinKick(ServerPlayer player, LivingEntity target, int surface, double speed) {
		ServerLevel level = player.level();
		Reactions.Move m = Reactions.of(target, "pin_kick");
		String type = Reactions.typeOf(target);
		Vec3 dir = flat(target.position().subtract(player.position()), player, target);
		float hurt = (float) (Math.min(PIN_MOST, PIN_DAMAGE + speed * 20 * PIN_PER_SPEED) * m.damageScale());
		target.hurtServer(level, level.damageSources().playerAttack(player), hurt);
		State s = state(target, level);
		s.away = dir;
		s.awayYaw = yaw(dir);
		s.surface = surface;
		// Pinned only against something: the floor under it or the wall behind it (a flyer in the open is batted away).
		boolean against = surface == SlideSlamPayload.WALL || !level.noCollision(target, target.getBoundingBox().move(0, -0.25, 0));
		if (m.pinnable() && against) {
			s.pinTotal = s.pin = Math.max(8, (int) Math.round(m.staggerS() * 20));
			s.dizzy = s.pin + (int) Math.round(m.dizzyS() * 20);
			s.pinAt = target.position();
			s.slideDown = surface == SlideSlamPayload.WALL ? m.slideBlocks() : 0;
			s.roll = m.rollBlocks();
			s.reaction = switch (type) {
				case "humanoid" -> SlideSlamPayload.R_FOLD;
				case "quadruped" -> SlideSlamPayload.R_ROLL;
				default -> SlideSlamPayload.R_FLAT;
			};
			target.setDeltaMovement(Vec3.ZERO);
			target.needsSync = true;
			if (target instanceof Mob mob) mob.setTarget(null);
			shake(player, 1f);
			pins++;
			WhatsNew.done(player, "pin_kick");
		} else {
			s.dizzy = Math.max(s.dizzy, (int) Math.round(m.dizzyS() * 20));
			if (Reactions.resists(type)) {
				s.reaction = SlideSlamPayload.R_ROCK;
				step(target, dir);
				rebound(player, dir, m.reboundBlocks());
			} else {
				s.reaction = SlideSlamPayload.R_NONE;
				double push = 0.6 * (0.5 + m.bounce()) * (1 - kbResist(target));
				target.setDeltaMovement(target.getDeltaMovement().add(dir.x * push, 0.2, dir.z * push));
				target.needsSync = true;
				shake(player, 0.7f);
			}
		}
		react(target, s);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ(), 20, 0.4, 0.4, 0.4, 0.4);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.MACE_SMASH_AIR, SoundSource.PLAYERS, 1.2f, 1.1f);
	}

	/** Mobs made dizzy by the web (tests). */
	public static int dazed;

	/**
	 * WEB4 (WEB3's carry-over): a mob {@code by} slams into the ground or throws with the web comes down staggering and
	 * dizzy, turned away from you and weaving, as long as the reactions table's {@code move} row says ("slam",
	 * "throw"). The same dizzy as a slide slam, so it looks and lasts the same.
	 */
	public static void daze(ServerPlayer by, LivingEntity mob, String move) {
		if (by == null || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) return;
		Reactions.Move m = Reactions.of(mob, move);
		State s = state(mob, level);
		Vec3 dir = flat(mob.position().subtract(by.position()), by, mob);
		s.away = dir;
		s.awayYaw = yaw(dir);
		s.dizzy = Math.max(s.dizzy, (int) Math.round((m.staggerS() + m.dizzyS()) * 20));
		s.reaction = Reactions.resists(Reactions.typeOf(mob)) ? SlideSlamPayload.R_ROCK : SlideSlamPayload.R_NONE;
		react(mob, s);
		dazed++;
	}

	/** The horizontal way from you to it, or your look if you are on top of it. */
	private static Vec3 flat(Vec3 v, ServerPlayer player, LivingEntity target) {
		Vec3 d = new Vec3(v.x, 0, v.z);
		if (d.lengthSqr() < 1e-4) d = new Vec3(target.getX() - player.getX(), 0, target.getZ() - player.getZ());
		if (d.lengthSqr() < 1e-4) d = new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z);
		return d.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : d.normalize();
	}

	/** The game's yaw for facing along {@code d}. */
	private static float yaw(Vec3 d) {
		return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
	}

	private static double kbResist(LivingEntity e) {
		return e.getAttributes().hasAttribute(Attributes.KNOCKBACK_RESISTANCE) ? Math.min(1, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) : 0;
	}

	/** A big body rocks back one step (whatever its knockback resistance: it is a stagger, not a throw). */
	private static void step(LivingEntity target, Vec3 dir) {
		target.setDeltaMovement(target.getDeltaMovement().add(dir.x * 0.3, 0.05, dir.z * 0.3));
		target.needsSync = true;
	}

	/** You bounce off a big body: back the way you came, {@code blocks} far, and up. */
	private static void rebound(ServerPlayer player, Vec3 dir, double blocks) {
		Vec3 v = new Vec3(-dir.x * blocks * 0.18, 0.5, -dir.z * blocks * 0.18);
		player.setDeltaMovement(v);
		lastRebound = v;
		try {
			player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), v));
		} catch (RuntimeException ignored) {
			// A test's mock player has no real connection.
		}
		player.resetFallDistance();
		SOFT_LEFT.put(player.getUUID(), SOFT * 4);
		shake(player, 1.4f);
	}

	private static State state(LivingEntity target, ServerLevel level) {
		State s = STATES.computeIfAbsent(target, t -> new State());
		s.lastHit = level.getGameTime();
		return s;
	}

	private static void shake(ServerPlayer player, float strength) {
		if (ServerPlayNetworking.canSend(player, SlideSlamPayload.TYPE)) ServerPlayNetworking.send(player, new SlideSlamPayload(SlideSlamPayload.SHAKE, player.getId(), 0, strength, 0, 0));
	}

	private static void react(LivingEntity target, State s) {
		send(target, null, new SlideSlamPayload(SlideSlamPayload.REACT, target.getId(), s.reaction, s.pin, s.dizzy, s.surface));
	}

	/** To everyone watching {@code about}, and to {@code also}. */
	private static void send(Entity about, ServerPlayer also, SlideSlamPayload p) {
		if (!(about.level() instanceof ServerLevel)) return;
		for (ServerPlayer viewer : PlayerLookup.tracking(about)) {
			if (viewer != also && ServerPlayNetworking.canSend(viewer, SlideSlamPayload.TYPE)) ServerPlayNetworking.send(viewer, p);
		}
		if (also != null && ServerPlayNetworking.canSend(also, SlideSlamPayload.TYPE)) ServerPlayNetworking.send(also, p);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Integer>> it = SOFT_LEFT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Integer> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p != null) p.resetFallDistance();
			if (p == null || e.getValue() <= 1) it.remove();
			else e.setValue(e.getValue() - 1);
		}
		for (Iterator<Map.Entry<LivingEntity, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, State> e = it.next();
			LivingEntity mob = e.getKey();
			State s = e.getValue();
			if (!mob.isAlive() || mob.isRemoved() || s.pin <= 0 && s.dizzy <= 0) {
				it.remove();
				continue;
			}
			if (mob instanceof Mob m) m.getNavigation().stop();
			if (s.pin > 0) {
				s.pin--;
				// Held to the surface; a humanoid on a wall folds and slides down it.
				mob.setPos(s.pinAt.x, mob.getY(), s.pinAt.z);
				mob.setDeltaMovement(Vec3.ZERO);
				if (s.slideDown > 0) mob.move(MoverType.SELF, new Vec3(0, -s.slideDown / Math.max(1, s.pinTotal), 0));
				if (s.pin == 0 && s.roll > 0) {
					// A quadruped's legs buckle and it rolls on away from you.
					mob.setDeltaMovement(s.away.x * s.roll * 0.22, 0.15, s.away.z * s.roll * 0.22);
					mob.needsSync = true;
				}
				mob.needsSync = true;
			}
			if (s.dizzy > 0) {
				s.dizzy--;
				// Turned the wrong way (away from you), weaving; it forgets who it was after.
				float yaw = s.awayYaw + 40f * (float) Math.sin(s.dizzy * 0.45);
				mob.setYRot(yaw);
				mob.setYHeadRot(yaw + 25f * (float) Math.sin(s.dizzy * 0.8));
				mob.setYBodyRot(yaw);
				if (mob instanceof Mob m) m.setTarget(null);
				if (s.pin <= 0 && mob.onGround() && s.dizzy % 6 == 0) {
					// A stagger step sideways.
					Vec3 side = new Vec3(-s.away.z, 0, s.away.x).scale(0.12 * Math.sin(s.dizzy * 0.5));
					mob.setDeltaMovement(mob.getDeltaMovement().add(side));
					mob.needsSync = true;
				}
			}
		}
	}
}
