package com.sparky.lanternring.body;

import com.sparky.lanternring.carriage.CarriageHorse;
import com.sparky.lanternring.carriage.HopeCarriage;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.HitProfile;
import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Rotwalker;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BODIES: what a round does to a body past its wounds (J's notes 63, 68, 69): a creeper goes up at once and twice as big; a
 * sniper's round takes off the limb, the head or caves in the trunk of anything; a skeleton loses the bone that is hit, and a
 * skull hit hard bursts into white splinters that fly on into whatever is behind ({@link Fragments}); a spider's leg comes
 * off and it limps; zombies live through any wound but the brain; every hit moves a body by its weight and turns it by where
 * it went in; a horse that is shot throws its rider, bolts and bleeds out, and turns its carriage over.
 */
public final class BodyHits {
	/** A round this strong (against a 1911 up close) takes off whatever it hits: the AWM's is 35, a Deagle's 7. */
	public static final double SNIPER = 10;
	/** A skull hit this hard bursts. */
	public static final double SKULL_BURST = 3;
	/** A head with every block gone. */
	public static final long NO_HEAD = -1L;

	private static final class Bolt {
		AbstractHorse horse;
		int until, next;
		/** Shot in the body: it bleeds out. In a leg it only runs. */
		boolean bleeds;
		Vec3 from;
	}

	private static final List<Bolt> BOLTING = new ArrayList<>();

	private BodyHits() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(s -> BOLTING.clear());
		ServerTickEvents.END_SERVER_TICK.register(BodyHits::tick);
	}

	/* ---------------- creepers ---------------- */

	/** A creeper any round meets goes up there and then, twice as big as it would have (J, note 68). True when it did. */
	public static boolean creeper(ServerLevel level, LivingEntity e) {
		if (!(e instanceof Creeper c) || !c.isAlive()) return false;
		float r = (c.isPowered() ? 6 : 3) * 2;
		level.explode(c, c.getX(), c.getY() + c.getBbHeight() * 0.4, c.getZ(), r, Level.ExplosionInteraction.MOB);
		c.discard();
		return true;
	}

	/* ---------------- what comes off ---------------- */

	/** Changes on the body past what WoundRules did, before its damage. {@code force}: what went in, a 1911 up close 1. */
	public static void tear(ServerLevel level, LivingEntity e, Wounds w, BodyMap.Hit h, double force, Creatures.Creature made) {
		if (e instanceof Player) return;
		BodyPart part = h.part();
		boolean sniper = force >= SNIPER, bone = made.stuff() == Creatures.Stuff.BONE, spider = made.plan() == Creatures.Plan.SPIDER;
		if (part.arm() || part.leg()) {
			if (sniper || bone && force >= 0.6 || spider && force >= 1.2) limbOff(w, part, spider);
		} else if (part.head() || part == BodyPart.NECK) {
			if (sniper || bone && force >= SKULL_BURST) headOff(w);
		} else if (sniper && (part == BodyPart.CHEST || part == BodyPart.BELLY || part.side())) {
			// The trunk is torn open both sides.
			w.dentL = w.dentR = 2;
		} else if (sniper && part.wing()) {
			if (part.left()) w.wingL = 2;
			else w.wingR = 2;
		} else if (sniper && part == BodyPart.TAIL) w.tail = 1;
	}

	/** The limb from the part hit down to its end comes off, and the body goes without it. */
	public static void limbOff(Wounds w, BodyPart part, boolean manyLegs) {
		boolean left = part.left();
		if (part.arm()) {
			BodyPart up = left ? BodyPart.UPPER_ARM_LEFT : BodyPart.UPPER_ARM_RIGHT, low = left ? BodyPart.LOWER_ARM_LEFT : BodyPart.LOWER_ARM_RIGHT,
					hand = left ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
			if (part == up) w.takeOff(up, low, hand);
			else if (part == low) w.takeOff(low, hand);
			else w.takeOff(hand);
			if (w.four) {
				if (left) w.foreL = 2;
				else w.foreR = 2;
			} else if (manyLegs) {
				// One of eight: it limps on the rest.
				if (left) w.legL = Math.max(w.legL, 1);
				else w.legR = Math.max(w.legR, 1);
			} else if (left) w.armL = 1;
			else w.armR = 1;
			return;
		}
		BodyPart up = left ? BodyPart.UPPER_LEG_LEFT : BodyPart.UPPER_LEG_RIGHT, low = left ? BodyPart.LOWER_LEG_LEFT : BodyPart.LOWER_LEG_RIGHT,
				foot = left ? BodyPart.FOOT_LEFT : BodyPart.FOOT_RIGHT;
		if (part == up) w.takeOff(up, low, foot);
		else if (part == low) w.takeOff(low, foot);
		else w.takeOff(foot);
		int lame = manyLegs ? 1 : part == foot ? 1 : 2;
		if (left) w.legL = Math.max(w.legL, lame);
		else w.legR = Math.max(w.legR, lame);
	}

	/** The whole head goes. */
	public static void headOff(Wounds w) {
		w.head = NO_HEAD;
		w.takeOff(BodyPart.JAW);
		w.neck = 1;
	}

	/* ---------------- how much it takes ---------------- */

	/**
	 * Zombies live through anything but the brain (J, note 63: "the zombies should survive even the biggest wounds except
	 * headshots"): a round anywhere else leaves it at least half a heart, however big the hole. With no head left it dies.
	 */
	public static float zombieDamage(LivingEntity e, float amount, boolean brain, Wounds w) {
		if (brain || w.head == NO_HEAD || HitSettings.kind(e) != HitProfile.Kind.ZOMBIE) return amount;
		if (e instanceof Rotwalker z && z.game() != null) return amount;
		return Math.max(0, Math.min(amount, e.getHealth() - 1));
	}

	/* ---------------- after ---------------- */

	/**
	 * After the damage: the body moves by its weight (a sniper throws a man, a pistol hardly sways a cow), turns by the side it
	 * was hit on, and goes down the way it was pushed when that round killed it; a shot skull bursts; a horse bolts.
	 */
	public static void after(ServerLevel level, ServerPlayer shooter, LivingEntity e, BodyMap.Hit h, Vec3 dir, double force, boolean wasAlive, boolean killed, Creatures.Creature made) {
		BodyPart part = h.part();
		if (!wasAlive) Corpses.thrown(e, dir, force * 0.6, false, h.in());
		else if (killed) Corpses.thrown(e, dir, force, true, h.in());
		else if (Balance.has(e)) Balance.hit(e, h, dir, force);
		else if (!(e instanceof Player)) shove(e, part, dir, force);
		if (made.stuff() == Creatures.Stuff.BONE && part.head() && force >= SKULL_BURST)
			Fragments.spray(level, shooter, e, h.out(), dir, 6 + (int) Math.min(8, force / 3), Math.min(1.6, force * 0.12));
		if (wasAlive && e instanceof AbstractHorse horse && made.bleeds())
			bolt(level, horse, shooter, dir, force, killed, part.head() || part == BodyPart.NECK || part == BodyPart.CHEST || part == BodyPart.BELLY || part.side());
	}

	/** A living body pushed by a round: by its weight, along the round, and turned by the side it went into. */
	static void shove(LivingEntity e, BodyPart part, Vec3 dir, double force) {
		double k = MobTraits.moves(e), push = Mth.clamp(force * 0.045 * k, 0, 0.9);
		Vec3 v = dir.multiply(1, 0, 1);
		if (v.lengthSqr() > 1e-6) v = v.normalize().scale(push);
		e.push(v.x, Math.min(0.25, push * 0.25), v.z);
		boolean sided = part.arm() || part.side() || part.wing() || part == BodyPart.HEAD_LEFT || part == BodyPart.HEAD_RIGHT;
		if (sided) {
			// Hit on its left it turns to the left, on the right to the right.
			float turn = (float) Mth.clamp(force * 5 * k, 0, 40) * (part.left() ? -1 : 1);
			e.setYRot(e.getYRot() + turn);
			e.yBodyRot += turn;
			e.setYHeadRot(e.getYHeadRot() + turn * 0.6f);
		}
		e.needsSync = true;
		e.needsSync = true;
	}

	/**
	 * A shot horse (J, note 69: "this horse should be bleeding out or going crazy until it drops dead on the floor and would
	 * flip the carriage attached to it"): it rears, throws its rider, bolts every which way, bleeds out over a few seconds by
	 * how hard it was hit, and a carriage it was pulling goes over.
	 */
	static void bolt(ServerLevel level, AbstractHorse horse, ServerPlayer shooter, Vec3 dir, double force, boolean killed, boolean mortal) {
		if (horse instanceof CarriageHorse ch && ch.carriage() instanceof HopeCarriage c && (killed || force >= 1.5)) {
			Vec3 side = Vec3.directionFromRotation(0, c.getYRot() + 90);
			c.overturn(dir.dot(side) >= 0 ? 1 : -1);
		}
		if (killed) return;
		horse.ejectPassengers();
		horse.makeMad();
		for (Bolt b : BOLTING) if (b.horse == horse) {
			b.until += 40;
			b.bleeds |= mortal;
			return;
		}
		Bolt b = new Bolt();
		b.horse = horse;
		b.bleeds = mortal;
		int now = level.getServer().getTickCount();
		b.until = now + 60 + (int) Math.min(160, 220 / Math.max(0.6, force));
		b.next = now;
		b.from = shooter != null ? shooter.position() : horse.position().subtract(dir.scale(8));
		BOLTING.add(b);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<Bolt> it = BOLTING.iterator(); it.hasNext(); ) {
			Bolt b = it.next();
			AbstractHorse h = b.horse;
			if (!h.isAlive() || !(h.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			if (now >= b.next) {
				b.next = now + 12 + level.getRandom().nextInt(14);
				// Away, then any way at all.
				Vec3 to = level.getRandom().nextFloat() < 0.6 ? DefaultRandomPos.getPosAway(h, 14, 4, b.from) : DefaultRandomPos.getPos(h, 12, 4);
				if (to != null) h.getNavigation().moveTo(to.x, to.y, to.z, 2.4);
				if (level.getRandom().nextFloat() < 0.3) h.makeMad();
				level.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.HORSE_ANGRY, SoundSource.NEUTRAL, 1.2f, 0.8f + level.getRandom().nextFloat() * 0.3f);
			}
			if (!b.bleeds) {
				if (now >= b.until) it.remove();
				continue;
			}
			if (now % 3 == 0) level.sendParticles(new DustParticleOptions(0x8A1512, 1.4f), h.getX(), h.getY() + h.getBbHeight() * 0.55, h.getZ(), 2, 0.2, 0.15, 0.2, 0);
			// It bleeds out: by the end it is down.
			if (now >= b.until) {
				h.hurtServer(level, level.damageSources().generic(), h.getHealth() + 10);
				it.remove();
			} else if (now % 20 == 0) h.hurtServer(level, level.damageSources().generic(), Math.max(0.5f, h.getMaxHealth() / ((b.until - now) / 20f + 2)));
		}
	}
}
