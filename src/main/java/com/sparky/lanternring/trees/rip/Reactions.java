package com.sparky.lanternring.trees.rip;

import com.sparky.lanternring.LanternRing;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP, the reaction system (J, 16 Dec: "whenever it passes or near misses someone you should feel it like a car kind of
 * bringing a gust of wind past you i need the reaction iterations systems"): anything heavy that moves or lands tells this, and
 * whatever is near reacts once: a player passed close feels a gust (his camera is shoved and rolls away from the line, a whoosh
 * goes by, the closer and heavier the more), a mob flinches from the line and turns to look, an animal runs from it, and a
 * heavy landing sends animals running from where it hit. Thrown trees, falling trees and ripped trees use it now; any later
 * power (a thrown car, a beam, a body flung past) calls {@link #passBy} and {@link #impact} the same way.
 */
public final class Reactions {
	public static final int GUST = 1, IMPACT = 2, HIT = 3;

	/** Server to a player: something heavy went by or landed near him (what he feels; the client turns it into camera and sound). */
	public record Felt(int kind, float strength, float x, float y, float z, float dx, float dy, float dz) implements CustomPacketPayload {
		public static final Type<Felt> TYPE = new Type<>(LanternRing.id("react_felt"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Felt> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Felt::kind,
				ByteBufCodecs.FLOAT, Felt::strength, ByteBufCodecs.FLOAT, Felt::x, ByteBufCodecs.FLOAT, Felt::y, ByteBufCodecs.FLOAT, Felt::z,
				ByteBufCodecs.FLOAT, Felt::dx, ByteBufCodecs.FLOAT, Felt::dy, ByteBufCodecs.FLOAT, Felt::dz, Felt::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** What a player last felt (tests and the Lab read it): the kind, how strong, the game time. */
	public record Last(int kind, float strength, long at) {
	}

	private record Flee(Vec3 from, long until, double speed) {
	}

	public static final Map<UUID, Last> LAST_FELT = new ConcurrentHashMap<>();
	/** Who reacted to which mover, and when (one reaction a pass). */
	private static final Map<Long, Long> ONCE = new HashMap<>();
	private static final Map<Mob, Flee> FLEEING = new HashMap<>();
	/** How many mobs ever turned to run (tests). */
	public static int fled;

	private Reactions() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Felt.TYPE, Felt.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Reactions::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			FLEEING.clear();
			ONCE.clear();
			LAST_FELT.clear();
		});
	}

	/** Is {@code e} running from something now? */
	public static synchronized boolean fleeing(Mob e) {
		Flee f = FLEEING.get(e);
		return f != null && f.until > e.level().getGameTime();
	}

	private static synchronized boolean once(Entity source, Entity e, long now, int gap) {
		long key = (long) source.getId() << 32 | (e.getId() & 0xffffffffL);
		Long was = ONCE.get(key);
		if (was != null && now - was < gap) return false;
		ONCE.put(key, now);
		if (ONCE.size() > 4096) ONCE.entrySet().removeIf(en -> now - en.getValue() > 200);
		return true;
	}

	/** The point of segment a-b nearest to p. */
	public static Vec3 nearest(Vec3 a, Vec3 b, Vec3 p) {
		Vec3 ab = b.subtract(a);
		double l = ab.lengthSqr();
		if (l < 1e-9) return a;
		double t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / l));
		return a.add(ab.scale(t));
	}

	/**
	 * Something of {@code tonnes} moving at {@code speed} blocks a tick went from {@code a} to {@code b} this tick: everyone
	 * near the line reacts once ({@code ignore} and {@code skip}, e.g. the thrower and what it carries, do not).
	 */
	public static void passBy(ServerLevel level, Entity source, Vec3 a, Vec3 b, double tonnes, double speed, Entity ignore, Set<Integer> skip) {
		double r = RipTuning.GUST.get() * (0.6 + 0.4 * Math.min(2.5, tonnes / 3));
		if (r <= 0 || speed < 0.4) return;
		long now = level.getGameTime();
		Vec3 dir = b.subtract(a);
		if (dir.lengthSqr() < 1e-6) return;
		dir = dir.normalize();
		AABB box = new AABB(a, b).inflate(r);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> x.isAlive() && x != ignore && !x.isSpectator())) {
			if (skip != null && skip.contains(e.getId())) continue;
			Vec3 c = e.getBoundingBox().getCenter(), at = nearest(a, b, c);
			double d = Math.max(0, c.distanceTo(at) - e.getBbWidth() * 0.5);
			if (d > r || !once(source, e, now, 30)) continue;
			float k = (float) ((1 - d / r) * Math.min(1.6, speed / 2.2) * Math.min(1.6, 0.45 + tonnes / 5) * RipTuning.GUST_FORCE.get());
			if (k <= 0.02f) continue;
			Vec3 away = c.subtract(at);
			away = new Vec3(away.x, 0, away.z);
			away = away.lengthSqr() < 1e-6 ? new Vec3(-dir.z, 0, dir.x) : away.normalize();
			if (e instanceof ServerPlayer sp) {
				felt(sp, GUST, k, at, dir);
				// A light shove along and away from the line, like a lorry going by.
				sp.push(dir.x * 0.18 * k + away.x * 0.22 * k, 0.04 * k, dir.z * 0.18 * k + away.z * 0.22 * k);
				sp.needsSync = true;
			} else {
				double push = RipTuning.FLINCH.get() * k;
				e.push(away.x * push + dir.x * push * 0.4, 0.12 * k, away.z * push + dir.z * push * 0.4);
				e.needsSync = true;
				if (e instanceof Mob m) {
					m.getLookControl().setLookAt(at.x, at.y, at.z);
					if (m instanceof PathfinderMob pm && !(m instanceof Enemy)) flee(pm, at, RipTuning.SCARE_TIME.ticks(), RipTuning.SCARE_SPEED.get());
				}
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WHIRL, SoundSource.NEUTRAL, Math.min(1.5f, 0.4f + k), 0.55f + level.getRandom().nextFloat() * 0.2f);
			}
		}
	}

	/** Something of {@code tonnes} landed at {@code at}: the ground shakes for players near, animals run from it, mobs flinch. */
	public static void impact(ServerLevel level, Vec3 at, double tonnes, Entity source) {
		double r = RipTuning.SCARE.get() * Math.max(0.5, Math.min(3, 0.5 + tonnes / 6));
		if (r <= 0) return;
		long now = level.getGameTime();
		int ticks = (int) Math.round(RipTuning.SCARE_TIME.ticks() * (1 + Math.min(2, tonnes / 20)));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), x -> x.isAlive() && !x.isSpectator())) {
			double d = e.position().distanceTo(at);
			if (d > r || (source != null && !once(source, e, now, 40))) continue;
			float k = (float) ((1 - d / r) * Math.min(1.5, 0.3 + tonnes / 8));
			if (e instanceof ServerPlayer sp) {
				if (k > 0.03f) felt(sp, IMPACT, k, at, Vec3.ZERO);
				continue;
			}
			if (e instanceof PathfinderMob pm && !(e instanceof Enemy)) {
				flee(pm, at, ticks, RipTuning.SCARE_SPEED.get());
				e.push(0, 0.18 * k, 0);
				e.needsSync = true;
			} else if (e instanceof Mob m) {
				m.getLookControl().setLookAt(at.x, at.y, at.z);
			}
		}
	}

	/** The hook a felled tree calls when it lands (🪚 TOOLKIT's FallingTree). */
	public static void felled(ServerLevel level, Vec3 at, int logs, Entity source) {
		impact(level, at, logs * RipTuning.LOG_TONNES.get(), source);
	}

	/** Tells a player what he felt (and keeps it for tests). */
	public static void felt(ServerPlayer p, int kind, float k, Vec3 at, Vec3 dir) {
		LAST_FELT.put(p.getUUID(), new Last(kind, k, p.level().getGameTime()));
		if (ServerPlayNetworking.canSend(p, Felt.TYPE))
			ServerPlayNetworking.send(p, new Felt(kind, k, (float) at.x, (float) at.y, (float) at.z, (float) dir.x, (float) dir.y, (float) dir.z));
	}

	/** {@code m} runs from {@code from} for {@code ticks}. */
	public static synchronized void flee(PathfinderMob m, Vec3 from, int ticks, double speed) {
		Flee was = FLEEING.get(m);
		long until = m.level().getGameTime() + ticks;
		if (was == null) fled++;
		FLEEING.put(m, new Flee(from, Math.max(until, was == null ? 0 : was.until), speed));
		run(m, from, speed);
	}

	private static void run(PathfinderMob m, Vec3 from, double speed) {
		Vec3 to = DefaultRandomPos.getPosAway(m, 16, 7, from);
		if (to == null) {
			Vec3 away = m.position().subtract(from);
			away = new Vec3(away.x, 0, away.z);
			if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
			to = m.position().add(away.normalize().scale(10));
		}
		m.getNavigation().moveTo(to.x, to.y, to.z, speed);
	}

	private static synchronized void tick(MinecraftServer server) {
		if (FLEEING.isEmpty()) return;
		for (Iterator<Map.Entry<Mob, Flee>> it = FLEEING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Mob, Flee> en = it.next();
			Mob m = en.getKey();
			Flee f = en.getValue();
			long now = m.level().getGameTime();
			if (m.isRemoved() || !m.isAlive() || now > f.until) {
				it.remove();
				continue;
			}
			// Its own goals take the legs back now and then: keep it running, away from where the scare was.
			if (m instanceof PathfinderMob pm && (m.getNavigation().isDone() || (now + m.getId()) % 8 == 0)) {
				Vec3 target = m.getNavigation().getTargetPos() == null ? null : Vec3.atCenterOf(m.getNavigation().getTargetPos());
				if (target == null || target.distanceTo(f.from) < m.position().distanceTo(f.from) + 2) run(pm, f.from, f.speed);
			}
		}
	}

	/** Who is a player for the reaction (the thrower) by id, on this level. */
	public static Player player(ServerLevel level, UUID id) {
		return id == null ? null : level.getPlayerByUUID(id);
	}
}
