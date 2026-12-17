package com.sparky.lanternring.doom;

import com.sparky.lanternring.body.BodyHits;
import com.sparky.lanternring.body.CorpseState;
import com.sparky.lanternring.body.Corpses;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.Wounds;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 🎭 DOOMGAME, the beam's force (J, 16 Dec: "allow dooms beam to push things basically hundreds of blocks away as it forms
 * and expands and someones on the end of it otherwise it should cut mobs and seperate their body ... with a singed line").
 * <ul>
 * <li>Whatever is on the beam's end while it is still forming is thrown along it: a speed kept every tick, gliding down,
 * so it goes hundreds of blocks (every number a {@link DoomTuning} setting). A wall stops it, hard.</li>
 * <li>A player flying when the beam meets them is thrown the same way at any time, and their view tumbles: front flips when
 * hit from behind, back flips from the front, control coming back sooner the faster they were flying (DoomTumble on the
 * client).</li>
 * <li>Otherwise a creature the beam meets is cut in two: BODIES' wounds take the top off one body and the legs off a second,
 * both lie as bodies (Corpses), thrown apart, the cut singed black (the client darkens their stumps).</li>
 * </ul>
 */
public final class DoomHurl {
	private static final class Flight {
		final LivingEntity e;
		Vec3 dir;
		double speed;
		int age;

		Flight(LivingEntity e, Vec3 dir, double speed) {
			this.e = e;
			this.dir = dir;
			this.speed = speed;
		}
	}

	private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();

	private DoomHurl() {
	}

	public static boolean flying(Entity e) {
		return FLIGHTS.containsKey(e.getUUID());
	}

	/** Whether a player is up in the air under their own power (creative flight, elytra, a ring's flight). */
	public static boolean airborne(LivingEntity e) {
		if (!(e instanceof Player p)) return false;
		return p.getAbilities().flying || p.isFallFlying() || !p.onGround() && !p.isInWater() && p.getKnownMovement().lengthSqr() > 0.04 && p.fallDistance < 1;
	}

	/** Throws {@code e} along {@code dir} from the beam of {@code caster}. A second hit while it flies only steers it. */
	public static void hurl(ServerLevel level, LivingEntity caster, LivingEntity e, Vec3 dir) {
		if (e instanceof DoomBoss && caster instanceof DoomBoss) return;
		Flight f = FLIGHTS.get(e.getUUID());
		double speed = DoomTuning.PUSH_SPEED.get() / Math.max(0.5, Math.sqrt(e.getBbWidth() * e.getBbHeight() / 1.08));
		if (e instanceof DoomBoss) speed *= 0.35;
		if (speed <= 0.01) return;
		if (f != null) {
			f.dir = dir;
			f.speed = Math.max(f.speed, speed);
			return;
		}
		double before = e.getKnownMovement().length();
		FLIGHTS.put(e.getUUID(), new Flight(e, dir, speed));
		e.hurtServer(level, DoomPowers.source(level, caster), (float) (DoomTuning.PUSH_DAMAGE.get() * (caster instanceof DoomBoss ? DoomTuning.BOSS_DAMAGE.get() : 1)));
		DoomPowers.play(level, e.position(), SoundEvents.WARDEN_SONIC_BOOM, 1.2f, 0.7f);
		DoomPowers.play(level, e.position(), SoundEvents.GENERIC_EXPLODE.value(), 0.8f, 1.2f);
		level.sendParticles(ParticleTypes.SONIC_BOOM, e.getX(), e.getY(0.5), e.getZ(), 1, 0, 0, 0, 0);
		if (e instanceof ServerPlayer sp) {
			// Hit from behind (the beam going the way he faces) he goes head over heels forwards; from in front, backwards.
			Vec3 face = sp.getViewVector(1f);
			int sign = face.dot(dir) >= 0 ? 1 : -1;
			double rest = DoomTuning.TUMBLE.get() / (1 + DoomTuning.RECOVER.get() * before);
			DoomNet.to(sp, new DoomNet.Fx(DoomNet.Fx.TUMBLE, sp.getId(), dir, new Vec3(sign, rest, DoomTuning.TUMBLE_SPIN.get()), (float) before));
		}
	}

	static void tick() {
		for (Iterator<Flight> it = FLIGHTS.values().iterator(); it.hasNext(); ) {
			Flight f = it.next();
			LivingEntity e = f.e;
			if (e.isRemoved() || !(e.level() instanceof ServerLevel level) || e instanceof Player p && (p.isSpectator() || !p.isAlive())) {
				it.remove();
				continue;
			}
			f.age++;
			if (f.age > 3 && (e.horizontalCollision || e.verticalCollision && f.dir.y < -0.3)) {
				// Into a wall at speed: it stops there, and that hurts.
				double hit = DoomTuning.IMPACT.get() * Math.min(1, f.speed / 2);
				if (hit > 0 && e.isAlive()) e.hurtServer(level, level.damageSources().flyIntoWall(), (float) hit);
				level.sendParticles(ParticleTypes.EXPLOSION, e.getX(), e.getY(0.5), e.getZ(), 2, 0.3, 0.3, 0.3, 0);
				DoomPowers.play(level, e.position(), SoundEvents.GENERIC_EXPLODE.value(), 0.7f, 0.8f);
				e.setDeltaMovement(Vec3.ZERO);
				e.needsSync = true;
				it.remove();
				continue;
			}
			e.setDeltaMovement(f.dir.scale(f.speed));
			// A creature without a mind (summoned NoAI, a statue) never moves itself: it is carried here.
			if (e instanceof Mob m && m.isNoAi()) e.move(net.minecraft.world.entity.MoverType.SELF, f.dir.scale(f.speed));
			e.needsSync = true;
			e.resetFallDistance();
			if (f.age % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY(0.5), e.getZ(), 1, 0.1, 0.1, 0.1, 0.01);
			if (f.age % 3 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY(0.5), e.getZ(), 3, 0.3, 0.3, 0.3, 0.1);
			f.speed *= DoomTuning.PUSH_GLIDE.get();
			if (f.age >= DoomTuning.PUSH_TICKS.i() || f.speed < 0.25) it.remove();
		}
	}

	static void clear() {
		FLIGHTS.clear();
	}

	// ---- the cut ---------------------------------------------------------------------------------------------------

	/** Whether the beam cuts this one in two (a creature that keeps its body; never a player, never the boss). */
	public static boolean cuts(LivingEntity e) {
		return DoomTuning.SLICE.on() && e instanceof Mob && !(e instanceof DoomBoss) && Corpses.keeps(e) && e.isAlive();
	}

	/**
	 * Cuts {@code mob} in two along the beam: the mob keeps its legs (its head, body and arms are taken off), a second body
	 * of the same kind keeps the rest (its legs off). Both lie as bodies, thrown apart, and the client singes the cut black.
	 */
	public static void slice(ServerLevel level, LivingEntity caster, LivingEntity mob, Vec3 dir) {
		Vec3 cut = new Vec3(mob.getX(), mob.getY() + mob.getBbHeight() * 0.48, mob.getZ());
		Entity made = mob.getType().create(level, EntitySpawnReason.TRIGGERED);
		LivingEntity top = made instanceof LivingEntity l ? l : null;
		if (top != null) {
			top.snapTo(mob.getX(), mob.getY() + mob.getBbHeight() * 0.25, mob.getZ(), mob.getYRot(), mob.getXRot());
			top.yBodyRot = top.yBodyRotO = mob.yBodyRot;
			top.setYHeadRot(mob.getYHeadRot());
			if (top instanceof Mob m && mob instanceof Mob was && was.isBaby()) m.setBaby(true);
			if (top instanceof Mob m) m.setPersistenceRequired();
			Wounds w = Wounds.of(top).copy();
			w.takeOff(BodyPart.UPPER_LEG_LEFT, BodyPart.UPPER_LEG_RIGHT, BodyPart.LOWER_LEG_LEFT, BodyPart.LOWER_LEG_RIGHT, BodyPart.FOOT_LEFT, BodyPart.FOOT_RIGHT);
			Wounds.put(top, w);
			if (level.addFreshEntity(top)) {
				// A body already: dead without dying, so it drops nothing a second time (Corpses keeps it from here).
				boolean four = Creatures.of(top).plan() != Creatures.Plan.PERSON;
				Vector3f b = Corpses.toBody(top.yBodyRot, dir);
				float[] fall = CorpseState.fall(four, b.x, b.z, level.getRandom().nextBoolean());
				top.setAttached(CorpseState.TYPE, new CorpseState((int) fall[0], fall[1], 0.6f, top.yBodyRot, level.getGameTime(), 0, 0f));
				top.setHealth(0);
				top.setNoGravity(false);
				top.refreshDimensions();
				Vec3 up = dir.add(0, 0.6, 0).normalize();
				top.setDeltaMovement(up.scale(0.55 + DoomTuning.SLICE_THROW.get() * 0.5));
				top.needsSync = true;
			} else top = null;
		}
		Wounds w = Wounds.of(mob).copy();
		w.head = BodyHits.NO_HEAD;
		w.takeOff(BodyPart.CHEST, BodyPart.JAW, BodyPart.UPPER_ARM_LEFT, BodyPart.UPPER_ARM_RIGHT, BodyPart.LOWER_ARM_LEFT, BodyPart.LOWER_ARM_RIGHT,
				BodyPart.HAND_LEFT, BodyPart.HAND_RIGHT);
		Wounds.put(mob, w);
		mob.hurtServer(level, DoomPowers.source(level, caster), Float.MAX_VALUE / 4);
		if (!mob.isAlive()) Corpses.thrown(mob, dir, 2 + DoomTuning.SLICE_THROW.get() * 4, true);
		// The singed line: smoke and embers along the cut, a hiss.
		Vec3 side = dir.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
		for (int i = -3; i <= 3; i++) {
			Vec3 p = cut.add(side.scale(i * mob.getBbWidth() / 6));
			level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.01);
			level.sendParticles(ParticleTypes.SMALL_FLAME, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.01);
		}
		DoomPowers.play(level, cut, SoundEvents.FIRE_EXTINGUISH, 1.2f, 0.5f);
		DoomPowers.play(level, cut, SoundEvents.PLAYER_ATTACK_SWEEP, 1f, 0.6f);
		DoomNet.around(level, cut, new DoomNet.Fx(DoomNet.Fx.SLICE, mob.getId(), cut, dir, top == null ? -1 : top.getId()));
	}
}
