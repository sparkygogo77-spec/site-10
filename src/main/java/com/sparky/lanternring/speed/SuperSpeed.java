package com.sparky.lanternring.speed;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingFlight;
import com.sparky.lanternring.SuperJumps;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.net.SpeedFxPayload;
import com.sparky.lanternring.net.SpeedPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ SUPERSPEED, server side. The run is the client's (SuperSpeedClient moves the player, like every move); here: a higher
 * step and safe falls while it is on, mobs in the way sent flying, chunks loaded ahead of a fast run, the slowed world
 * round a time-slow runner (SpeedFields), hunger kept to a sprint's, and the runner's looks told to everyone near.
 */
public final class SuperSpeed {
	public static final Identifier STEP_ID = LanternRing.id("super_speed_step"), FALL_ID = LanternRing.id("super_speed_fall");
	/** A runner's report holds this long without a fresh one. */
	private static final int LAPSE = 40;
	/** A mob hit once is not hit again by the same run for this long. */
	private static final int HIT_AGAIN = 12;

	private static final class Runner {
		SpeedPayload last;
		long seen;
		Vec3 prev;
		double bps;
		final Map<Integer, Long> hits = new HashMap<>();
	}

	private static final Map<UUID, Runner> RUNNERS = new HashMap<>();
	/** Tests: mobs this server sent flying (entity id), newest last. */
	public static final List<Integer> LAUNCHED = new ArrayList<>();
	/** Tests and the handover: chunk tickets placed ahead of runs. */
	public static int ticketsAhead;

	private SuperSpeed() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(SpeedPayload.TYPE, SpeedPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SpeedFxPayload.TYPE, SpeedFxPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SpeedPayload.TYPE, (payload, context) -> report(context.player(), payload));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Runner r = RUNNERS.remove(handler.player.getUUID());
			if (r != null) off(handler.player);
		});
		ServerTickEvents.END_SERVER_TICK.register(SuperSpeed::tick);
	}

	private static void report(ServerPlayer player, SpeedPayload p) {
		if (!p.has(SpeedPayload.ON)) {
			if (RUNNERS.remove(player.getUUID()) != null) off(player);
			return;
		}
		Runner r = RUNNERS.computeIfAbsent(player.getUUID(), k -> {
			WhatsNew.done(player, "super_speed");
			return new Runner();
		});
		r.last = p;
		r.seen = player.level().getGameTime();
		if (p.feel() == SpeedNumbers.Feel.LIGHTNING.ordinal() && p.share() > 0.6f) WhatsNew.done(player, "super_speed.lightning");
		if (p.period() > 1) WhatsNew.done(player, "super_speed.time_slow");
		if (p.has(SpeedPayload.WALL)) WhatsNew.done(player, "super_speed.wall");
		if (p.has(SpeedPayload.WATER)) WhatsNew.done(player, "super_speed.water");
	}

	/** Whether the server has this player running (tests, the hunger mixin). */
	public static boolean running(Player p) {
		return p instanceof ServerPlayer && RUNNERS.containsKey(p.getUUID());
	}

	/** The run's measured speed on the server, blocks a second (0 when not running). */
	public static double speed(Player p) {
		Runner r = p instanceof ServerPlayer ? RUNNERS.get(p.getUUID()) : null;
		return r == null ? 0 : r.bps;
	}

	/** Food: a second of super speed costs what a second of sprinting does (PlayerHungerMixin). */
	public static float hunger(Player p, float amount) {
		Runner r = p instanceof ServerPlayer ? RUNNERS.get(p.getUUID()) : null;
		return r == null ? amount : (float) (amount * SpeedMath.hungerScale(r.bps));
	}

	private static void off(ServerPlayer player) {
		modifier(player.getAttribute(Attributes.STEP_HEIGHT), STEP_ID, 0);
		modifier(player.getAttribute(Attributes.SAFE_FALL_DISTANCE), FALL_ID, 0);
		SpeedFxPayload fx = new SpeedFxPayload(SpeedFxPayload.STATE, player.getId(), 0, 0, 1, 0f, 0f, 0, 0, 0);
		for (ServerPlayer near : PlayerLookup.tracking(player)) if (near != player) ServerPlayNetworking.send(near, fx);
	}

	/** Puts a value-adding modifier on (amount 0 takes it off), only when it changes. */
	private static void modifier(AttributeInstance attr, Identifier id, double amount) {
		if (attr == null) return;
		AttributeModifier now = attr.getModifier(id);
		if (amount == 0) {
			if (now != null) attr.removeModifier(id);
			return;
		}
		if (now != null && Math.abs(now.amount() - amount) < 1e-4) return;
		if (now != null) attr.removeModifier(id);
		attr.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
	}

	private static void tick(MinecraftServer server) {
		List<SpeedFields.Field> fields = new ArrayList<>();
		for (Iterator<Map.Entry<UUID, Runner>> it = RUNNERS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Runner> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Runner r = e.getValue();
			if (p == null) {
				it.remove();
				continue;
			}
			long now = p.level().getGameTime();
			if (!p.isAlive() || p.isSpectator() || now - r.seen > LAPSE || now < r.seen) {
				it.remove();
				off(p);
				continue;
			}
			run(p, r, now, fields);
		}
		SpeedFields.setServer(fields);
	}

	private static void run(ServerPlayer p, Runner r, long now, List<SpeedFields.Field> fields) {
		SpeedPayload s = r.last;
		boolean able = SuperJumps.canUse(p, RingFlight.findRing(p));
		Vec3 pos = p.position();
		Vec3 move = r.prev == null ? Vec3.ZERO : pos.subtract(r.prev);
		// A teleport is not a run.
		if (move.lengthSqr() > 400) move = Vec3.ZERO;
		r.prev = pos;
		double flat = Math.hypot(move.x, move.z);
		r.bps = r.bps * 0.5 + flat * 20 * 0.5;
		// The run's step and safe falls: what the client climbs, the server lets it climb.
		double step = Math.max(0, s.num(SpeedPayload.STEP) - 0.6);
		modifier(p.getAttribute(Attributes.STEP_HEIGHT), STEP_ID, able && s.bps() > 9 ? step : 0);
		modifier(p.getAttribute(Attributes.SAFE_FALL_DISTANCE), FALL_ID, able ? s.num(SpeedPayload.SAFE_FALL) : 0);
		if (!able) return;
		ServerLevel level = p.level();
		if (flat * 20 >= s.num(SpeedPayload.HIT_FROM) && s.num(SpeedPayload.HIT_FROM) < SpeedNumbers.num(SpeedNumbers.HIT_FROM).max() - 1e-3) hits(p, r, level, move, now);
		// Chunks: a ticket ahead of the run, so the ground there is made before you get to it.
		double ahead = s.num(SpeedPayload.AHEAD);
		if (ahead > 0 && r.bps > 12 && now % 10 == 0 && flat > 1e-3) {
			Vec3 dir = new Vec3(move.x, 0, move.z).normalize();
			Vec3 at = pos.add(dir.scale(Math.max(32, r.bps * ahead)));
			level.getChunkSource().addTicketWithRadius(TicketType.ENDER_PEARL, ChunkPos.containing(BlockPos.containing(at)), 2);
			ticketsAhead++;
		}
		if (s.period() > 1) fields.add(new SpeedFields.Field(p.getId(), pos.x, pos.y, pos.z, s.num(SpeedPayload.RADIUS), s.period()));
		// Everyone near sees the run (the runner's own client draws its own).
		if (now % 4 == 0) {
			SpeedFxPayload fx = new SpeedFxPayload(SpeedFxPayload.STATE, p.getId(), s.flags(), s.feel(), s.period(), (float) r.bps, s.num(SpeedPayload.RADIUS), 0, 0, 0);
			for (ServerPlayer near : PlayerLookup.tracking(p)) if (near != p) ServerPlayNetworking.send(near, fx);
		}
	}

	/** Mobs in the way of a run (everything the body swept through this tick) fly off ahead and up. */
	private static void hits(ServerPlayer p, Runner r, ServerLevel level, Vec3 move, long now) {
		r.hits.values().removeIf(t -> now - t > HIT_AGAIN);
		Vec3 from = p.position().subtract(move);
		AABB swept = p.getBoundingBox().move(move.scale(-1)).expandTowards(move).inflate(0.45, 0.2, 0.45);
		double perTick = Math.hypot(move.x, move.z);
		Vec3 dir = new Vec3(move.x, 0, move.z).normalize();
		SpeedPayload s = r.last;
		for (Entity e : level.getEntities(p, swept, SuperSpeed::canHit)) {
			if (e instanceof OwnableEntity own && own.getOwner() == p) continue;
			if (r.hits.containsKey(e.getId())) continue;
			r.hits.put(e.getId(), now);
			LivingEntity mob = (LivingEntity) e;
			double bps = perTick * 20;
			float damage = (float) SpeedMath.hitDamage(bps, s.num(SpeedPayload.HIT_FROM), Math.max(bps, s.num(SpeedPayload.TOP)), s.num(SpeedPayload.HEARTS));
			if (damage > 0) mob.hurtServer(level, level.damageSources().playerAttack(p), damage);
			double[] k = SpeedMath.knock(perTick, s.num(SpeedPayload.LAUNCH));
			// Off ahead of the run, a little to the side it was on, and up.
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			double which = Math.signum(e.position().subtract(from).dot(side));
			Vec3 fly = dir.scale(k[0]).add(side.scale(which * k[0] * 0.25)).add(0, k[1], 0);
			mob.setDeltaMovement(fly);
			mob.needsSync = true;
			LAUNCHED.add(e.getId());
			if (LAUNCHED.size() > 64) LAUNCHED.remove(0);
			float loud = (float) Math.min(1.4, 0.6 + bps / 60);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, loud, 0.8f);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, loud * 0.7f, 0.6f);
			WhatsNew.done(p, "super_speed.hit");
			SpeedFxPayload fx = new SpeedFxPayload(SpeedFxPayload.HIT, p.getId(), 0, s.feel(), 1, (float) bps, 0f, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ());
			for (ServerPlayer near : PlayerLookup.tracking(e)) ServerPlayNetworking.send(near, fx);
			if (!PlayerLookup.tracking(e).contains(p)) ServerPlayNetworking.send(p, fx);
		}
	}

	private static boolean canHit(Entity e) {
		return e instanceof LivingEntity l && l.isAlive() && !(e instanceof Player) && !(e instanceof ArmorStand) && !(e instanceof AbstractVillager)
				&& !e.isPassenger() && !e.isSpectator() && !l.isInvulnerable();
	}
}
