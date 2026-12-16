package com.sparky.lanternring.body;

import com.sparky.lanternring.zombies.Rotwalker;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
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

	private Corpses() {
	}

	public static void register() {
		CorpseState.init();
		ServerLifecycleEvents.SERVER_STARTING.register(s -> {
			KEPT.clear();
			SEEN.clear();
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
		Vector3f b = toBody(e.yBodyRot, push);
		float[] f = CorpseState.fall(four(e), b.x, b.z, level.getRandom().nextBoolean());
		e.setAttached(CorpseState.TYPE, new CorpseState((int) f[0], f[1], 0, e.yBodyRot, level.getGameTime(), 0));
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
		if (e.level() instanceof ServerLevel) {
			keep(e);
			// On the ground it drags to a stop rather than skating.
			if (e.onGround()) e.setDeltaMovement(e.getDeltaMovement().multiply(0.55, 1, 0.55));
		}
		return true;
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
		double k = MobTraits.moves(e), speed = Mth.clamp(force * 0.16 * k, 0.05, 1.7);
		Vec3 v = dir.multiply(1, 0, 1);
		if (v.lengthSqr() < 1e-6) v = dir;
		v = v.normalize().scale(speed);
		// Strong ones lift it off its feet and send it tumbling; a pistol only knocks it back.
		double up = Mth.clamp((force * k - 2.5) * 0.05, 0, 0.55);
		e.setDeltaMovement(e.getDeltaMovement().add(v.x, up, v.z));
		e.needsSync = true;
		e.needsSync = true;
		CorpseState s = CorpseState.of(e);
		if (s == null || !justDied) return;
		Vector3f b = toBody(s.yaw(), dir);
		float[] f = CorpseState.fall(four(e), b.x, b.z, e.getRandom().nextBoolean());
		float spin = (float) Mth.clamp((force * k - 1.5) * 0.06, 0, 0.9);
		e.setAttached(CorpseState.TYPE, s.thrown((int) f[0], f[1], spin));
	}
}
