package com.sparky.lanternring.body;

import com.sparky.lanternring.zombies.Rotwalker;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import com.sparky.lanternring.wound.HitSettings;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BODIES (J 15 Dec, note 68: "instead of all types of bodies immediately turned over and red and dying and evaporating when
 * dead or being shot, keep their body, create almost ragdoll physics"; note 67: "I dont want deadbodies to vanish anymore").
 * A creature that dies stays where it fell: the game's death (red, tipped over, a puff) never runs. It goes down the way it
 * was hit, tumbles as far as the round threw it, lies flat with a lying-down box others bump into and walk over, and can
 * still be shot (its limbs come off, it is shoved along) and skinned ({@link Skinning}). At most {@link #MAX} bodies are
 * kept; past that the oldest goes, so the world never fills up.
 */
public final class Corpses {
	public static boolean enabled = true;
	public static final int MAX = 160;
	private static final Deque<LivingEntity> KEPT = new ArrayDeque<>();
	private static final Set<LivingEntity> SEEN = Collections.newSetFromMap(new IdentityHashMap<>());
	/** 🤸 BODIES2: a body on the move, server side: {x speed, z speed, turn a tick, last x, last z, ticks}. */
	private static final Map<LivingEntity, double[]> SLIDE = new WeakHashMap<>();
	/** 🤸 BODIES2: where a body was leaning as it died ({@link Balance#dying}): {x, z, how fast}. */
	private static final Map<LivingEntity, double[]> LEAN = new WeakHashMap<>();

	private Corpses() {
	}

	public static void register() {
		CorpseState.init();
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			KEPT.clear();
			SEEN.clear();
			SLIDE.clear();
			LEAN.clear();
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(Corpses::died);
	}

	/** Whether this one keeps its body when it dies. */
	public static boolean keeps(LivingEntity e) {
		if (!enabled || e instanceof Player || !(e instanceof Mob) || e instanceof EnderDragon || e instanceof WitherBoss) return false;
		if (e instanceof Rotwalker z && z.game() != null) return false;
		return e.getType() != net.minecraft.world.entity.EntityTypes.ARMOR_STAND;
	}

	/** A body that stays: dead, with its state on it. */
	public static boolean is(Entity e) {
		return e instanceof LivingEntity l && l.isDeadOrDying() && !l.isRemoved() && CorpseState.of(l) != null;
	}

	private static void died(LivingEntity e, DamageSource src) {
		if (!(e.level() instanceof ServerLevel level) || !keeps(e) || CorpseState.of(e) != null) return;
		Vec3 from = src.getSourcePosition();
		Vec3 push = from == null ? Vec3.ZERO : e.position().subtract(from).multiply(1, 0, 1);
		// 🤸 BODIES2: one already going over goes on over the same way, as fast as it was going.
		double[] lean = Balance.dying(e);
		float kick = 0;
		if (lean != null) {
			LEAN.put(e, lean);
			push = new Vec3(lean[0], 0, lean[1]);
			kick = (float) Math.min(0.3, lean[2] / Mth.HALF_PI);
		}
		Vector3f b = toBody(e.yBodyRot, push);
		float[] f = CorpseState.fall(four(e), b.x, b.z, level.getRandom().nextBoolean());
		e.setAttached(CorpseState.TYPE, new CorpseState((int) f[0], f[1], 0, e.yBodyRot, level.getGameTime(), 0, kick));
		e.ejectPassengers();
		e.stopRiding();
		// A body falls and is thrown whatever it was told in life: one summoned without a mind still drops.
		if (e instanceof Mob m) m.setNoAi(false);
		e.setNoGravity(false);
		e.refreshDimensions();
		keep(e);
	}

	static boolean four(Entity e) {
		return com.sparky.lanternring.wound.Creatures.of(e).plan() != com.sparky.lanternring.wound.Creatures.Plan.PERSON;
	}

	/** A direction in the world in a body's own space (+x its right, +z its back). */
	public static Vector3f toBody(float yaw, Vec3 dir) {
		return new Matrix4f().rotateY((180 - yaw) * Mth.DEG_TO_RAD).invert().transformDirection(dir.toVector3f());
	}

	private static void keep(LivingEntity e) {
		if (!SEEN.add(e)) return;
		KEPT.addLast(e);
		for (Iterator<LivingEntity> it = KEPT.iterator(); it.hasNext(); ) {
			LivingEntity k = it.next();
			if (k.isRemoved()) {
				it.remove();
				SEEN.remove(k);
			}
		}
		while (KEPT.size() > MAX) {
			LivingEntity old = KEPT.removeFirst();
			SEEN.remove(old);
			old.discard();
		}
	}

	/**
	 * The game's own death tick, for a body that stays: called instead of it (LivingDeathMixin). It lies as it fell: still
	 * turned the way it died facing; the clock goes on so the client knows how long it has lain.
	 */
	public static boolean hold(LivingEntity e) {
		CorpseState s = CorpseState.of(e);
		if (s == null) return false;
		if (e.deathTime < 30000) e.deathTime++;
		e.yBodyRot = e.yBodyRotO = s.yaw();
		e.setYRot(s.yaw());
		e.yRotO = s.yaw();
		e.setYHeadRot(s.yaw());
		e.hurtTime = 0;
		if (e.level() instanceof ServerLevel level) {
			keep(e);
			slide(level, e, s);
		}
		return true;
	}

	/**
	 * 🤸 BODIES2 (J 16 Dec: "there is not enough momentum to the bodies after i kill them for some reason at all"): a thrown body
	 * keeps its way. In the air it hardly slows, on the ground it slides and slows by J's slide number instead of stopping dead
	 * (the game's own ground friction would stop it in three ticks), turns about as it goes by how far off its middle the round
	 * went in, and comes off a wall with a thud.
	 */
	private static void slide(ServerLevel level, LivingEntity e, CorpseState s) {
		double[] m = SLIDE.get(e);
		if (m == null) {
			// On the ground it drags to a stop rather than skating.
			if (e.onGround()) e.setDeltaMovement(e.getDeltaMovement().multiply(0.55, 1, 0.55));
			return;
		}
		HitSettings.Physics ph = HitSettings.SERVER.physics;
		double want = Math.hypot(m[0], m[1]);
		if (m[5] > 0 && want > 0.06 && Math.hypot(e.getX() - m[3], e.getZ() - m[4]) < want * 0.3) {
			// Into something: it stops short and comes back off it a little.
			m[0] *= -0.15;
			m[1] *= -0.15;
			m[2] *= 0.5;
			level.playSound(null, e.getX(), e.getY(), e.getZ(), want > 0.4 ? SoundEvents.PLAYER_BIG_FALL : SoundEvents.PLAYER_SMALL_FALL, e.getSoundSource(), (float) Math.min(1.5, 0.4 + want), 0.75f);
		}
		boolean ground = e.onGround();
		double keep = ground ? Mth.clamp(0.72 + 0.13 * ph.slide, 0.3, 0.97) : 0.985;
		m[0] *= keep;
		m[1] *= keep;
		e.setDeltaMovement(m[0], e.getDeltaMovement().y, m[1]);
		if (Math.abs(m[2]) > 0.3) {
			e.setAttached(CorpseState.TYPE, s.turned(s.yaw() + (float) m[2]));
			m[2] *= ground ? 0.8 : 0.96;
		}
		m[3] = e.getX();
		m[4] = e.getZ();
		m[5]++;
		if (ground && want < 0.008 && Math.abs(m[2]) <= 0.3 || m[5] > 400) SLIDE.remove(e);
	}

	/** Lying down it takes the room a lying body does: as long as it was tall, as high as it was wide. */
	public static EntityDimensions lying(EntityDimensions d) {
		return EntityDimensions.scalable(Math.max(d.width(), d.height() * 0.8f), Math.max(0.2f, Math.min(d.height(), d.width()) * 0.75f));
	}

	/**
	 * A round (or a blow) just went into it along {@code dir} with {@code force} (a 1911 up close is 1, a sniper's 35): the
	 * body is thrown by its weight, and one that has just died goes down the way it was pushed and tumbles by how hard.
	 */
	public static void thrown(LivingEntity e, Vec3 dir, double force, boolean justDied) {
		thrown(e, dir, force, justDied, null);
	}

	/**
	 * 🤸 BODIES2: thrown by the round's momentum against its weight (J's death number): a pistol shoves a man a couple of blocks
	 * along the ground, a Deagle knocks him off his feet, the AWM throws him; a chicken goes flying from anything. What it was
	 * already doing goes on too: a body running at you keeps coming, one already going over goes over faster. {@code at}, where
	 * the round went in, turns it about as it goes (null: no turn).
	 */
	public static void thrown(LivingEntity e, Vec3 dir, double force, boolean justDied, Vec3 at) {
		HitSettings.Physics ph = HitSettings.SERVER.physics;
		double k = MobTraits.moves(e), root = Math.sqrt(Math.max(0, force) * k), speed = Mth.clamp(0.2 * root * ph.death, 0, 2.4);
		Vec3 v = dir.multiply(1, 0, 1);
		if (v.lengthSqr() < 1e-6) v = dir;
		v = v.normalize().scale(speed);
		// Strong ones lift it off its feet and send it tumbling; a pistol only knocks it off them.
		double up = Mth.clamp(0.035 * Math.pow(Math.max(0, force) * k, 0.6) * ph.death, 0, 0.75);
		Vec3 now = e.getDeltaMovement().add(v.x, up, v.z);
		e.setDeltaMovement(now);
		e.needsSync = true;
		double turn = 0;
		if (at != null) {
			Vec3 flat = dir.multiply(1, 0, 1);
			if (flat.lengthSqr() > 1e-6) {
				flat = flat.normalize();
				double off = Mth.clamp(at.subtract(e.position()).dot(new Vec3(-flat.z, 0, flat.x)) / Math.max(0.2, e.getBbWidth() * 0.5), -1, 1);
				turn = Mth.clamp(-off * 9 * root * ph.death, -40, 40);
			}
		}
		double[] m = SLIDE.get(e);
		if (m == null) SLIDE.put(e, new double[] {now.x, now.z, turn, e.getX(), e.getZ(), 0});
		else {
			m[0] = now.x;
			m[1] = now.z;
			m[2] += turn;
		}
		CorpseState s = CorpseState.of(e);
		if (s == null || !justDied) return;
		double[] lean = LEAN.remove(e);
		// It goes over the way it was already going over if it was well on its way; else the way the round pushed it.
		Vec3 way = lean != null && Math.hypot(lean[0], lean[1]) > 0.3 ? new Vec3(lean[0], 0, lean[1]) : dir;
		Vector3f b = toBody(s.yaw(), way);
		float[] f = CorpseState.fall(four(e), b.x, b.z, e.getRandom().nextBoolean());
		float spin = (float) Mth.clamp((force * k - 1.5) * 0.06 * ph.death, 0, 0.9);
		float kick = (float) Math.max(s.kick(), Mth.clamp(0.018 * root * ph.death, 0, 0.3));
		e.setAttached(CorpseState.TYPE, s.thrown((int) f[0], f[1], spin).kicked(kick));
	}
}
