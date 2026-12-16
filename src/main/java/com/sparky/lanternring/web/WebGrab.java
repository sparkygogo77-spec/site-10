package com.sparky.lanternring.web;

import com.sparky.lanternring.Lasso;
import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.item.WebShooterItem;
import com.sparky.lanternring.net.WebGrabPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Web grab (Pass 443, J, 6 Dec: "if i grab objects or things not anchored to the ground i can swing it around by
 * moving my camera and the lasso trails my hand and camera movement has momentum and wait on my arm from the weight
 * of the attached web so momentums a little delayed and natural/real before throwing something up to 80 blocks and
 * slamming things with an animation for that too").
 * <p>
 * A web line shot at anything not fixed to the world (mobs, items, falling blocks, boats, minecarts) holds it. The
 * server swings it: the hold point is your eyes plus a look that trails your real look, slower the heavier the thing
 * is (the weight on your arm), and a Lasso-style spring pulls the thing to that point (softer and with more of its
 * own momentum the heavier it is). Let go after a swing and it flies where you look, as hard as the swing was, up to
 * 80 blocks. Shift while holding: an overhead slam, the thing lifted over your head and brought down into the ground
 * in front of you, hurting it and everything round it. The thing is moved by the game's own collision ({@code move}),
 * so it stops at walls and smashes into them when it hits fast.
 */
public final class WebGrab {
	/** How far a grab reaches (the web line's range) and the room allowed for lag. */
	public static final double RANGE = WebRope.RANGE, SLACK = 8;
	/** A grabbed thing is reeled in to this far from the eyes (plus half its width), this many blocks a tick. */
	public static final double HOLD = 3.5, REEL = 1.5;
	/** The spring and how much speed survives a tick, for a thing of mass 1 (Lasso's 0.22 / 0.4). */
	public static final double SPRING = 0.24, DAMPING = 0.4, MAX_SPEED = 4;
	/** How fast the hold point catches up with your look, for mass 1 (the weight on the arm). */
	public static final double ARM_LAG = 0.6;
	/** The throw: speed = swing speed x BOOST, at most THROW_MAX blocks/tick (80 blocks at 40-45 degrees). */
	public static final double THROW_BOOST = 3.0, THROW_MAX = 2.9, THROW_MIN = 0.3;
	/** A thrown thing's air: speed kept a tick and gravity (blocks/tick and /tick²). */
	public static final double AIR = 0.99, GRAVITY = 0.08;
	/** Held this many ticks or more before a let-go throws (a quick tap just lets go). */
	public static final int THROW_HOLD = 5;
	/** The swing speed remembered for a throw: the fastest of the last this-many ticks. */
	private static final int MEMORY = 8;
	/** Hitting a block faster than this hurts the thing (blocks/tick). */
	public static final double SMASH_SPEED = 0.8;
	/** The overhead slam: ticks lifting it over your head, speed brought down, the ground hit's reach and damage. */
	public static final int SLAM_LIFT = 6, SLAM_TIMEOUT = 40;
	public static final double SLAM_SPEED = 2.4, SLAM_REACH = 3.5, SLAM_DAMAGE = 8, SLAM_AROUND = 5;
	/**
	 * WEB4 line 9: the held thing hangs on a real rope, not a stiff rod. It falls with the game's gravity like anything
	 * loose, and the rope only pulls: never farther from your eyes than the rope's length plus this give, blocks.
	 */
	public static final double ROPE_GIVE = 0.1;
	/** A throw is given up after this many ticks in the air. */
	private static final int FLIGHT_MAX = 300;

	private static final class Grab {
		final ServerPlayer player;
		final int hand;
		final Entity thing;
		final double mass;
		final boolean hadNoGravity;
		Vec3 pos, vel, lag;
		double dist, stretch;
		int ticks, slamT = -1, smashCooldown;
		final double[] recent = new double[MEMORY];

		Grab(ServerPlayer player, int hand, Entity thing) {
			this.player = player;
			this.hand = hand;
			this.thing = thing;
			this.mass = mass(thing);
			this.hadNoGravity = thing.isNoGravity();
			this.pos = thing.position();
			this.vel = thing.getDeltaMovement();
			this.lag = player.getLookAngle();
			this.dist = center(thing, pos).distanceTo(player.getEyePosition());
		}

		double swing() {
			double best = 0;
			for (double r : recent) best = Math.max(best, r);
			return best;
		}
	}

	private static final class Thrown {
		final Entity thing;
		final ServerPlayer by;
		final boolean hadNoGravity;
		final Vec3 from;
		final Set<Integer> bowled = new HashSet<>();
		Vec3 pos, vel;
		int ticks;

		Thrown(Grab g, Vec3 vel) {
			this.thing = g.thing;
			this.by = g.player;
			this.hadNoGravity = g.hadNoGravity;
			this.from = g.pos;
			this.pos = g.pos;
			this.vel = vel;
		}
	}

	private static final Map<UUID, Grab[]> HELD = new HashMap<>();
	private static final List<Thrown> FLYING = new ArrayList<>();
	/** Tests: the last throw's speed, where it came down and how far it went; slams landed and the last one's hits. */
	public static double lastThrowSpeed, lastThrowRange;
	public static Vec3 lastLanding;
	public static int throwsLanded, slamsLanded, lastSlamHits;

	private WebGrab() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(WebGrabPayload.TYPE, WebGrabPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WebGrabPayload.TYPE, WebGrabPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(WebGrabPayload.TYPE, (p, context) -> {
			com.sparky.lanternring.MoveGrace.give(context.player());
			handle(context.player(), p);
		});
		ServerTickEvents.END_SERVER_TICK.register(WebGrab::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Grab[] g = HELD.remove(handler.player.getUUID());
			if (g != null) for (Grab x : g) if (x != null) restore(x.thing, x.hadNoGravity, x.vel);
		});
		WebGlob.register();
	}

	static void handle(ServerPlayer player, WebGrabPayload p) {
		int hand = p.hand();
		if (hand != 0 && hand != 1) return;
		switch (p.action()) {
			case WebGrabPayload.GRAB -> {
				Entity e = player.level().getEntity(p.target());
				if (e != null && WebShooterItem.canShoot(player, hand)) grab(player, hand, e);
			}
			case WebGrabPayload.LET_GO -> letGo(player, hand, true);
			case WebGrabPayload.SLAM -> slam(player, hand);
			case WebGrabPayload.GLOB -> {
				if (WebShooterItem.canShoot(player, hand)) WebGlob.fire(player, hand, p.target(), new Vec3(p.x(), p.y(), p.z()));
			}
			default -> {
			}
		}
	}

	/** Whether {@code e} can be grabbed by {@code by}: anything not fixed to the world, not a player, not a boss. */
	public static boolean grabbable(Entity e, Player by) {
		if (e == null || e == by || !e.isAlive() || e.isRemoved() || e instanceof Player) return false;
		if (e instanceof BlockAttachedEntity || e instanceof Display || e instanceof Marker || e instanceof Interaction) return false;
		if (e instanceof EnderDragon || e instanceof EnderDragonPart || e instanceof WitherBoss) return false;
		if (e.isPassenger() || held(e) != null) return false;
		return !(e instanceof LivingEntity l && Lasso.isCaught(l));
	}

	/** How heavy {@code e} is for the swing: its box's volume, items light. */
	public static double mass(Entity e) {
		if (e instanceof ItemEntity) return 0.2;
		double v = e.getBbWidth() * e.getBbWidth() * e.getBbHeight();
		return Mth.clamp(v, 0.15, 20);
	}

	/** A player's own mass on this scale (0.6 × 0.6 × 1.8): a thing this heavy tugs you half as hard as it moves. */
	public static final double PLAYER_MASS = 0.648;
	/** The tug's spring past the hold length, and how much of the held thing's own speed reaches you, at an even match. */
	public static final double TUG_SPRING = 0.05, TUG_CARRY = 0.2, TUG_MOST = 0.25;

	/**
	 * WEB3 (WEBGRAB's carry-over, "body tug by weight"): what a held thing of {@code mass} does to your own speed in a
	 * tick, blocks/tick. {@code toThing} runs from your hand to it; past {@link #HOLD} the line pulls you toward it, and
	 * its own speed {@code thingVelocity} drags you along; both scale with its share of the two masses, so a chicken
	 * barely moves you and a ravager swings you about. Never more than {@link #TUG_MOST}.
	 */
	public static Vec3 tug(double mass, Vec3 toThing, Vec3 thingVelocity) {
		double share = mass / (mass + PLAYER_MASS);
		double d = toThing.length();
		Vec3 out = Vec3.ZERO;
		if (d > HOLD) out = toThing.scale((d - HOLD) / d * TUG_SPRING * share);
		out = out.add(thingVelocity.scale(TUG_CARRY * share));
		double len = out.length();
		return len > TUG_MOST ? out.scale(TUG_MOST / len) : out;
	}

	/** WEB3: Shift + click globs on the ground, in water or flying; falling or swinging through the air it shoots a new line. */
	public static boolean shiftGlobs(boolean onGround, boolean inWater, boolean flying) {
		return onGround || inWater || flying;
	}

	private static Vec3 center(Entity e, Vec3 feet) {
		return feet.add(0, e.getBbHeight() / 2, 0);
	}

	/** The grab holding {@code e}, or null. */
	private static Grab held(Entity e) {
		for (Grab[] gs : HELD.values()) for (Grab g : gs) if (g != null && g.thing == e) return g;
		return null;
	}

	/** Whether {@code player} holds something on line {@code hand} (tests, client sync). */
	public static Entity holding(ServerPlayer player, int hand) {
		Grab[] gs = HELD.get(player.getUUID());
		return gs == null || gs[hand] == null ? null : gs[hand].thing;
	}

	/** The rope's length on line {@code hand}, from the eyes to the held thing's middle, blocks; 0 when nothing is held (tests). */
	public static double ropeLength(ServerPlayer player, int hand) {
		Grab[] gs = HELD.get(player.getUUID());
		return gs == null || gs[hand] == null ? 0 : gs[hand].dist + ROPE_GIVE;
	}

	/** The held thing's distance from the eyes over the rope's length after its last tick, 0 when nothing is held (tests). */
	public static double ropeStretch(ServerPlayer player, int hand) {
		Grab[] gs = HELD.get(player.getUUID());
		return gs == null || gs[hand] == null ? 0 : gs[hand].stretch;
	}

	/** Whether {@code e} is in the air after a throw (tests). */
	public static boolean flying(Entity e) {
		for (Thrown t : FLYING) if (t.thing == e) return true;
		return false;
	}

	/** Grabs {@code e} on line {@code hand}. Returns false when it can't be (too far, fixed, a player). */
	public static boolean grab(ServerPlayer player, int hand, Entity e) {
		if (!grabbable(e, player) || e.level() != player.level()) return false;
		if (center(e, e.position()).distanceTo(player.getEyePosition()) > RANGE + SLACK) return false;
		letGo(player, hand, false);
		// Caught again in the air: it keeps flying on the line from where it is.
		Vec3 flyingVel = null;
		for (Iterator<Thrown> it = FLYING.iterator(); it.hasNext(); ) {
			Thrown t = it.next();
			if (t.thing == e) {
				flyingVel = t.vel;
				it.remove();
			}
		}
		Grab g = new Grab(player, hand, e);
		if (flyingVel != null) g.vel = flyingVel;
		HELD.computeIfAbsent(player.getUUID(), u -> new Grab[2])[hand] = g;
		e.setNoGravity(true);
		if (e instanceof ItemEntity item) item.setPickUpDelay(40);
		if (e instanceof Mob mob) mob.getNavigation().stop();
		ServerLevel level = player.level();
		Vec3 c = center(e, e.position());
		level.playSound(null, c.x, c.y, c.z, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.8f, 1.2f);
		tell(player, WebGrabPayload.GRABBED, hand, e.getId());
		WhatsNew.done(player, "web_grab");
		return true;
	}

	/** Lets go of line {@code hand}: thrown where you look as hard as you swung it, or just dropped. */
	public static void letGo(ServerPlayer player, int hand, boolean mayThrow) {
		Grab[] gs = HELD.get(player.getUUID());
		if (gs == null || gs[hand] == null) return;
		Grab g = gs[hand];
		gs[hand] = null;
		tell(player, WebGrabPayload.DROPPED, hand, g.thing.getId());
		if (!g.thing.isAlive() || g.thing.isRemoved()) return;
		double speed = Math.min(THROW_MAX, g.swing() * THROW_BOOST);
		if (mayThrow && g.slamT < 0 && g.ticks >= THROW_HOLD && speed >= THROW_MIN) {
			Vec3 v = player.getLookAngle().normalize().scale(speed);
			FLYING.add(new Thrown(g, v));
			lastThrowSpeed = speed;
			ServerLevel level = player.level();
			level.playSound(null, g.pos.x, g.pos.y, g.pos.z, SoundEvents.WIND_CHARGE_THROW, SoundSource.PLAYERS, 1.0f, 0.8f);
			WhatsNew.done(player, "web_throw");
			return;
		}
		restore(g.thing, g.hadNoGravity, g.vel);
	}

	/** Shift while holding: the overhead slam. */
	public static void slam(ServerPlayer player, int hand) {
		Grab[] gs = HELD.get(player.getUUID());
		if (gs == null || gs[hand] == null || gs[hand].slamT >= 0) return;
		gs[hand].slamT = 0;
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8f, 0.6f);
	}

	private static void restore(Entity e, boolean hadNoGravity, Vec3 vel) {
		e.setNoGravity(hadNoGravity);
		e.setDeltaMovement(vel);
		e.resetFallDistance();
		RingPowers.syncVelocity(e);
	}

	private static void tell(ServerPlayer player, int action, int hand, int target) {
		WebGrabPayload p = new WebGrabPayload(action, player.getId(), hand, target, 0, 0, 0, 0, 0);
		if (player.connection != null && ServerPlayNetworking.canSend(player, WebGrabPayload.TYPE)) ServerPlayNetworking.send(player, p);
		for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
			if (viewer != player && ServerPlayNetworking.canSend(viewer, WebGrabPayload.TYPE)) ServerPlayNetworking.send(viewer, p);
		}
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Grab[]>> it = HELD.entrySet().iterator(); it.hasNext(); ) {
			Grab[] gs = it.next().getValue();
			for (int h = 0; h < 2; h++) {
				Grab g = gs[h];
				if (g == null) continue;
				ServerPlayer p = g.player;
				boolean gone = p.isRemoved() || !p.isAlive() || !g.thing.isAlive() || g.thing.isRemoved() || g.thing.level() != p.level()
						|| !WebShooterItem.canShoot(p, h);
				if (gone) {
					gs[h] = null;
					tell(p, WebGrabPayload.DROPPED, h, g.thing.getId());
					if (g.thing.isAlive()) restore(g.thing, g.hadNoGravity, g.vel);
					continue;
				}
				if (!hold(g)) {
					gs[h] = null;
					tell(p, WebGrabPayload.DROPPED, h, g.thing.getId());
					restore(g.thing, g.hadNoGravity, g.vel.scale(0.3).add(0, 0.2, 0));
				}
			}
			if (gs[0] == null && gs[1] == null) it.remove();
		}
		for (Iterator<Thrown> it = FLYING.iterator(); it.hasNext(); ) {
			Thrown t = it.next();
			if (!fly(t)) {
				it.remove();
				restore(t.thing, t.hadNoGravity, t.vel.multiply(0.3, 0, 0.3));
			}
		}
	}

	/** One tick of a held thing. Returns false once a slam has landed (or given up). */
	private static boolean hold(Grab g) {
		ServerPlayer player = g.player;
		Entity e = g.thing;
		g.ticks++;
		if (g.smashCooldown > 0) g.smashCooldown--;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		double root = Math.sqrt(g.mass);
		// The weight on the arm: the hold point trails your look, more for heavy things.
		g.lag = g.lag.lerp(look, Mth.clamp(ARM_LAG / root, 0.12, 0.8)).normalize();
		double hold = HOLD + e.getBbWidth() / 2;
		if (g.dist > hold) g.dist = Math.max(hold, g.dist - REEL);
		Vec3 c = center(e, g.pos);
		if (g.slamT >= 0) {
			g.slamT++;
			Vec3 flat = new Vec3(look.x, 0, look.z);
			flat = flat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : flat.normalize();
			if (g.slamT <= SLAM_LIFT) {
				// Up over your head, a little behind: the overhead wind-up.
				Vec3 top = eye.add(0, 1.6 + e.getBbHeight() / 2, 0).add(flat.scale(-0.4));
				double k = Mth.clamp(0.5 / root, 0.15, 0.6);
				g.vel = g.vel.scale(0.35).add(top.subtract(c).scale(k));
			} else {
				// Brought down hard into the ground in front of you.
				Vec3 ground = player.position().add(flat.scale(2.5 + e.getBbWidth() / 2)).add(0, e.getBbHeight() / 2, 0);
				Vec3 to = ground.subtract(c);
				g.vel = to.lengthSqr() < 1e-4 ? new Vec3(0, -SLAM_SPEED, 0) : to.normalize().scale(SLAM_SPEED).add(0, -0.4, 0);
			}
		} else {
			Vec3 target = eye.add(g.lag.scale(g.dist));
			double k = Mth.clamp(SPRING / root, 0.07, 0.4);
			double damp = Mth.clamp(DAMPING + 0.12 * root - 0.12, 0.3, 0.75);
			g.vel = g.vel.scale(damp).add(target.subtract(c).scale(k)).add(0, -GRAVITY, 0);
		}
		if (g.vel.length() > MAX_SPEED) g.vel = g.vel.normalize().scale(MAX_SPEED);
		if (g.slamT < 0) {
			// The rope only pulls: a move that would take it past the rope's length is put back on the rope's
			// sphere round your eyes, so what flew outward turns into a swing round you (the whip).
			Vec3 next = c.add(g.vel).subtract(eye);
			double rope = g.dist + ROPE_GIVE, d = next.length();
			if (d > rope && d > 1e-6) g.vel = eye.add(next.scale(rope / d)).subtract(c);
		}
		Vec3 asked = g.vel;
		Vec3 moved = move(e, g.pos, asked);
		g.pos = e.position();
		if (g.slamT < 0) g.stretch = center(e, g.pos).distanceTo(eye) / (g.dist + ROPE_GIVE);
		double impact = impact(asked, moved);
		System.arraycopy(g.recent, 1, g.recent, 0, MEMORY - 1);
		g.recent[MEMORY - 1] = moved.length();
		if (g.slamT > SLAM_LIFT && (impact > 0.2 || e.onGround() || g.slamT > SLAM_TIMEOUT)) {
			if (g.slamT <= SLAM_TIMEOUT) slamLands(g, Math.max(impact, asked.length()));
			return false;
		}
		if (impact > 0) g.vel = stopped(asked, moved);
		if (impact > SMASH_SPEED && g.smashCooldown == 0) {
			smash(e, player, impact);
			g.smashCooldown = 10;
		}
		e.setDeltaMovement(Vec3.ZERO);
		e.resetFallDistance();
		e.needsSync = true;
		return true;
	}

	/** One tick of a thrown thing. Returns false once it has come down. */
	private static boolean fly(Thrown t) {
		Entity e = t.thing;
		if (!e.isAlive() || e.isRemoved()) return false;
		t.ticks++;
		t.vel = t.vel.scale(AIR).add(0, -GRAVITY, 0);
		Vec3 asked = t.vel;
		Vec3 moved = move(e, t.pos, asked);
		t.pos = e.position();
		bowl(t);
		double impact = impact(asked, moved);
		boolean down = e.onGround() || e.verticalCollisionBelow || moved.y > asked.y + 1e-6 && asked.y < 0;
		if (impact > 0 && !down) {
			if (impact > SMASH_SPEED) smash(e, t.by, impact);
			t.vel = stopped(asked, moved);
		}
		if (down || t.ticks > FLIGHT_MAX) {
			lastLanding = e.position();
			lastThrowRange = Math.sqrt(Math.pow(lastLanding.x - t.from.x, 2) + Math.pow(lastLanding.z - t.from.z, 2));
			throwsLanded++;
			if (down && asked.length() > SMASH_SPEED) smash(e, t.by, asked.length());
			if (down && e instanceof LivingEntity l) com.sparky.lanternring.slide.SlideSlam.daze(t.by, l, "throw");
			return false;
		}
		e.setDeltaMovement(Vec3.ZERO);
		e.resetFallDistance();
		e.needsSync = true;
		return true;
	}

	/** Moves {@code e} from {@code from} by {@code v} with the game's collision; returns how far it really went. */
	private static Vec3 move(Entity e, Vec3 from, Vec3 v) {
		e.setPos(from.x, from.y, from.z);
		e.move(MoverType.SELF, v);
		return e.position().subtract(from);
	}

	/** How much speed a block took away (blocks/tick), on the axis that lost the most. */
	private static double impact(Vec3 asked, Vec3 moved) {
		double best = 0;
		if (Math.abs(asked.x) - Math.abs(moved.x) > 1e-3) best = Math.max(best, Math.abs(asked.x - moved.x));
		if (Math.abs(asked.y) - Math.abs(moved.y) > 1e-3) best = Math.max(best, Math.abs(asked.y - moved.y));
		if (Math.abs(asked.z) - Math.abs(moved.z) > 1e-3) best = Math.max(best, Math.abs(asked.z - moved.z));
		return best;
	}

	/** The speed left after hitting a block: the blocked axes stop, the rest scrape on. */
	private static Vec3 stopped(Vec3 asked, Vec3 moved) {
		double x = Math.abs(asked.x) - Math.abs(moved.x) > 1e-3 ? 0 : asked.x * 0.85;
		double y = Math.abs(asked.y) - Math.abs(moved.y) > 1e-3 ? 0 : asked.y;
		double z = Math.abs(asked.z) - Math.abs(moved.z) > 1e-3 ? 0 : asked.z * 0.85;
		return new Vec3(x, y, z);
	}

	/** The thing hit a block hard: it is hurt (Lasso's smash numbers, gentler), dust and a thud. */
	private static void smash(Entity e, ServerPlayer by, double speed) {
		ServerLevel level = (ServerLevel) e.level();
		if (e instanceof LivingEntity l) l.hurtServer(level, level.damageSources().fall(), (float) ((speed - SMASH_SPEED + 0.2) * 8));
		Vec3 c = center(e, e.position());
		level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 8, 0.4, 0.4, 0.4, 0.05);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.MACE_SMASH_AIR, SoundSource.PLAYERS, 0.8f, 0.8f);
	}

	/** A fast thrown thing bowls over the mobs it flies through, each once. */
	private static void bowl(Thrown t) {
		double speed = t.vel.length();
		if (speed < 0.6) return;
		ServerLevel level = (ServerLevel) t.thing.level();
		for (Entity o : level.getEntities(t.thing, t.thing.getBoundingBox().inflate(0.3), o -> o instanceof LivingEntity && o != t.by && o.isAlive())) {
			if (!t.bowled.add(o.getId())) continue;
			LivingEntity mob = (LivingEntity) o;
			mob.hurtServer(level, level.damageSources().thrown(t.thing, t.by), (float) (2 + speed * 3));
			mob.setDeltaMovement(t.vel.scale(0.6).add(0, 0.35, 0));
			RingPowers.syncVelocity(mob);
		}
	}

	/** The overhead slam hits the ground: the thing is hurt, everything round it hurt and thrown out. */
	private static void slamLands(Grab g, double speed) {
		Entity e = g.thing;
		ServerPlayer player = g.player;
		ServerLevel level = player.level();
		Vec3 at = e.position();
		if (e instanceof LivingEntity l) {
			l.hurtServer(level, level.damageSources().playerAttack(player), (float) SLAM_DAMAGE);
			com.sparky.lanternring.slide.SlideSlam.daze(player, l, "slam");
		}
		int hits = 0;
		for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(SLAM_REACH, 1.5, SLAM_REACH),
				o -> o != player && o != e && o.isAlive())) {
			double d = o.position().distanceTo(at);
			if (d > SLAM_REACH) continue;
			double near = 1 - d / (SLAM_REACH + 1);
			double[] r = WebShooters.slamReaction(o);
			o.hurtServer(level, level.damageSources().playerAttack(player), (float) (SLAM_AROUND * near * r[0]));
			Vec3 away = new Vec3(o.getX() - at.x, 0, o.getZ() - at.z);
			away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
			double push = (0.4 + near * (0.5 + r[1])) * (1 - o.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			o.setDeltaMovement(o.getDeltaMovement().add(away.x * push, 0.3 + 0.2 * near, away.z * push));
			RingPowers.syncVelocity(o);
			com.sparky.lanternring.slide.SlideSlam.daze(player, o, "slam");
			hits++;
		}
		BlockPos under = BlockPos.containing(at.x, at.y - 0.2, at.z);
		BlockState ground = level.getBlockState(under);
		if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, 40, 1.2, 0.1, 1.2, 0.3);
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 12, 1.0, 0.05, 1.0, 0.08);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.3f, 0.8f);
		slamsLanded++;
		lastSlamHits = hits;
		WhatsNew.done(player, "web_grab_slam");
	}
}
