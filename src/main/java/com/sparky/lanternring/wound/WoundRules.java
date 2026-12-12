package com.sparky.lanternring.wound;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.zombies.Rotwalker;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: one round meeting one body. {@link HitProfile} says what it does: the brain's piece kills at once, every
 * other part takes its hearts (a 1911 up close is one shot's worth; a stronger gun more, a spent round less) and adds what J
 * ticked. Then the body changes: head blocks go along the line, a flank caves in, limbs hang, limp or come off.
 */
public final class WoundRules {
	/** In the zombies rounds one heart is this many of a zombie's points (40 a chest shot, as the rounds were tuned). */
	public static final double ROUND_HEART = 10;
	private static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, LanternRing.id("bullet"));
	private static final Identifier SPEED = LanternRing.id("wound");
	private static int holes;

	/** How a hit went: the hearts it took, whether it killed, whether it was the brain. */
	public record Result(LivingEntity body, BodyPart part, double hearts, boolean killed, boolean brain) {
	}

	private WoundRules() {
	}

	/**
	 * A round meets {@code e} at {@code h}. {@code force} is the gun's strength against a 1911 up close (1), already less for
	 * distance and what it went through; {@code headForce} the same for a head shot.
	 */
	public static Result hit(ServerLevel level, ServerPlayer shooter, LivingEntity e, BodyMap.Hit h, Vec3 dir, double force, double headForce, double power) {
		HitProfile p = HitSettings.SERVER.of(e);
		Wounds w = Wounds.of(e).copy();
		BodyPart part = h.part();
		int flags = p.bleeds ? WoundNet.BLEEDS : 0;
		boolean skull = part.head();

		// A helmet takes the first round: it is knocked off (a player's is only dented) and the brain under it is spared.
		ItemStack hat = e.getItemBySlot(EquipmentSlot.HEAD);
		boolean helmet = skull && !hat.isEmpty();
		double hearts = p.hearts(part) * (skull ? headForce : force);
		if (helmet) {
			flags |= WoundNet.HELMET;
			hearts *= 0.4;
			level.playSound(null, e.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35f, 1.9f);
			if (e instanceof Player) hat.hurtAndBreak(8, e, EquipmentSlot.HEAD);
			else {
				e.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				var it = e.spawnAtLocation(level, hat, e.getEyeHeight());
				if (it != null) it.setDeltaMovement(dir.scale(0.35).add(0, 0.28, 0));
			}
		} else if (!skull) {
			EquipmentSlot slot = part.leg() ? EquipmentSlot.LEGS : EquipmentSlot.CHEST;
			if (!e.getItemBySlot(slot).isEmpty()) {
				hearts *= 0.6;
				e.getItemBySlot(slot).hurtAndBreak(4, e, slot);
			}
		}
		boolean brain = part == p.brain && !helmet;
		if (brain) flags |= WoundNet.BRAIN;

		// The body changes before the damage, so a killing shot is seen on it too.
		long headWas = w.head;
		int offWas = w.off;
		if (!helmet) {
			change(level, e, p, w, h, power);
			hole(e, p, w, h, dir, power);
		}
		if (p.bleeds) {
			w.bleed = Math.min(1, w.bleed + (float) (0.22 * power));
			w.dripsUntil = level.getGameTime() + 80 + (long) (400 * w.bleed);
		}
		Wounds.put(e, w);
		WoundWatch.add(e);
		speed(e, w);

		boolean killed;
		if (e instanceof Rotwalker z && z.game() != null) {
			String rule = skull || part == BodyPart.NECK ? "head" : part.leg() ? part.left() ? "leg_l" : "leg_r" : "body";
			double hp = z.body() == null ? 0 : z.body().hp;
			z.game().shot(z, shooter, rule, brain ? Math.max(hp, 1) : hearts * ROUND_HEART, false);
			if (brain) hearts = hp / ROUND_HEART;
			killed = !z.isAlive();
		} else {
			DamageSource src = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(BULLET), shooter);
			float before = e.getHealth() + e.getAbsorptionAmount();
			float amount = brain ? before * 4 + 40 : (float) (hearts * 2);
			if (amount > 0) e.hurtServer(level, src, amount);
			if (brain) hearts = before / 2;
			killed = !e.isAlive();
		}
		if (killed) flags |= WoundNet.KILLED;
		else adds(e, p, part, dir, power);
		WoundNet.around(level, h.in(), 80, new WoundNet.BodyHit(e.getId(), part.ordinal(), h.in(), dir, headWas, w.head, w.off & ~offWas, flags, (float) power));
		sound(level, p, h.in(), w.head != headWas);
		return new Result(e, part, hearts, killed, brain);
	}

	/* ---------------- what changes on the body ---------------- */

	private static boolean leftOf(BodyMap.Hit h, BodyPart part) {
		if (part.arm() || part.leg() || part.side()) return part.left();
		return BodyMap.unit(h.vol().box(), h.localIn()).x < 0.5f;
	}

	private static void change(ServerLevel level, LivingEntity e, HitProfile p, Wounds w, BodyMap.Hit h, double power) {
		BodyPart part = h.part();
		boolean left = leftOf(h, part);
		if (p.comesApart && (h.vol().limb() == BodyMap.HEAD || h.vol().limb() == BodyMap.JAW)) {
			if (h.vol().limb() == BodyMap.JAW) {
				// The jaw is its own box under the skull: it goes, and the floor of the skull with it.
				w.takeOff(BodyPart.JAW);
				w.head |= HeadGrid.JAW;
			} else {
				Vector3f a = BodyMap.unit(h.vol().box(), h.localIn()), b = BodyMap.unit(h.vol().box(), h.localOut());
				w.head = HeadGrid.carve(w.head, a.x, a.y, a.z, b.x - a.x, b.y - a.y, b.z - a.z, power);
				if (part == BodyPart.JAW || HeadGrid.goneShare(w.head, BodyPart.JAW) > 0.6) {
					w.takeOff(BodyPart.JAW);
					w.head |= HeadGrid.JAW;
				}
			}
		}
		if (part == BodyPart.NECK) w.neck = 1;
		if (part.side()) {
			int deep = power > 1.5 ? 2 : 1;
			if (left) w.dentL = Math.min(2, w.dentL + deep);
			else w.dentR = Math.min(2, w.dentR + deep);
		}
		boolean again = part.arm() ? (left ? w.armL : w.armR) > 0 : part.leg() && (left ? w.legL : w.legR) > 0;
		if (p.has(part, HitProfile.ARM_DROP)) {
			if (left) w.armL = 1;
			else w.armR = 1;
			drop(level, e, left);
		}
		if (p.has(part, HitProfile.LIMP)) {
			if (left) w.legL = Math.max(1, w.legL);
			else w.legR = Math.max(1, w.legR);
		}
		// The second round into a limb, or one strong one, takes it off from there down.
		if (!p.comesApart || !again && power <= 1.6) return;
		switch (part) {
			case LOWER_ARM_LEFT, LOWER_ARM_RIGHT -> w.takeOff(part, left ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT);
			case HAND_LEFT, HAND_RIGHT, FOOT_LEFT, FOOT_RIGHT -> w.takeOff(part);
			case LOWER_LEG_LEFT, LOWER_LEG_RIGHT -> {
				w.takeOff(part, left ? BodyPart.FOOT_LEFT : BodyPart.FOOT_RIGHT);
				if (left) w.legL = 2;
				else w.legR = 2;
			}
			default -> {
			}
		}
	}

	/** It lets go of what that hand held. */
	private static void drop(ServerLevel level, LivingEntity e, boolean left) {
		if (!(e instanceof Mob m)) return;
		EquipmentSlot slot = e.getMainArm() == (left ? HumanoidArm.LEFT : HumanoidArm.RIGHT) ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		ItemStack held = m.getItemBySlot(slot);
		if (held.isEmpty()) return;
		m.stopUsingItem();
		m.setItemSlot(slot, ItemStack.EMPTY);
		e.spawnAtLocation(level, held, e.getBbHeight() * 0.5f);
	}

	private static void hole(LivingEntity e, HitProfile p, Wounds w, BodyMap.Hit h, Vec3 dir, double power) {
		int look = p.bleeds ? Wounds.BLOOD : HitSettings.kind(e) == HitProfile.Kind.ZOMBIE ? Wounds.DRY : Wounds.HARD;
		float size = (float) (0.055 + 0.02 * power);
		if (h.vol().node() >= 0) {
			Vector3f a = h.localIn(), d = new Vector3f(h.localOut()).sub(a);
			if (d.lengthSquared() > 1e-9f) d.normalize();
			w.hole(new Wounds.Hole(++holes, h.vol().node(), a.x, a.y, a.z, d.x, d.y, d.z, look, size));
			return;
		}
		// Where it came in and which way, in the body's own turn; the client finds the drawn part on that line.
		Matrix4f back = BodyMap.stance(e, true).invert();
		Vector3f a = back.transformPosition(h.in().subtract(e.position()).toVector3f()), d = back.transformDirection(dir.toVector3f()).normalize();
		w.hole(new Wounds.Hole(++holes, -1, a.x, a.y, a.z, d.x, d.y, d.z, look, size));
	}

	/** Its walking speed under its wounds; a Rotwalker slows its own steps (Rotwalker.travel). */
	static void speed(LivingEntity e, Wounds w) {
		if (e instanceof Rotwalker z) {
			if (w.drags() && !z.crawling()) z.fall();
			return;
		}
		AttributeInstance a = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		double s = w.speed();
		if (s >= 0.999) a.removeModifier(SPEED);
		else a.addOrUpdateTransientModifier(new AttributeModifier(SPEED, s - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	private static void adds(LivingEntity e, HitProfile p, BodyPart part, Vec3 dir, double power) {
		if (p.has(part, HitProfile.SLOW)) {
			if (e instanceof Rotwalker z) z.slow(60);
			else e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1, false, false));
		}
		if (p.has(part, HitProfile.STAGGER)) {
			if (e instanceof Rotwalker z) z.stagger((int) Math.round(8 + 4 * power), dir);
			else {
				if (e instanceof Mob m) m.getNavigation().stop();
				double k = 0.22 * Math.min(2, power);
				e.push(dir.x * k, 0.04, dir.z * k);
				e.needsSync = true;
				if (!(e instanceof Player)) e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 8, 4, false, false));
			}
		}
	}

	private static void sound(ServerLevel level, HitProfile p, Vec3 at, boolean burst) {
		float v = 0.9f + level.getRandom().nextFloat() * 0.2f;
		level.playSound(null, at.x, at.y, at.z, p.bleeds ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PACKED_MUD_HIT, SoundSource.HOSTILE, 0.8f, 0.7f * v);
		if (burst) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 1f, 0.8f * v);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PACKED_MUD_BREAK, SoundSource.HOSTILE, 0.9f, 0.6f * v);
		}
	}

	/** May this mob still hurt someone with its hands or its teeth? With no arm that reaches and no jaw: no. With some of them: less often. */
	public static boolean canStrike(LivingEntity e) {
		double chance = strikes(Wounds.of(e));
		return chance >= 1 || e.getRandom().nextDouble() < chance;
	}

	/** How many of its blows still land (0 to 1). */
	public static double strikes(Wounds w) {
		if (!w.moves() && w.off == 0) return 1;
		boolean jaw = !w.off(BodyPart.JAW);
		int arms = w.arms();
		return Math.min(1, (arms == 2 ? 1 : arms == 1 ? 0.6 : 0) + (jaw ? 0.25 : 0));
	}
}
