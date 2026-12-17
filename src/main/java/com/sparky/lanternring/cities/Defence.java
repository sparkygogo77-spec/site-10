package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.CityLife.Town;
import com.sparky.lanternring.cities.Plot.Spot;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * CITIES2: everyone in a city can be a guard. When the bell goes, those whose town can spare them take up what their town
 * can give them (a club in a poor town, a sword, shield and helmet in a rich one) and fight; the rest bar their doors.
 *
 * <p>How well they fight is how well their town thinks. In a poor town they rush. From rank 1 they ring anything big and
 * slow (an iron golem gone wrong, a ravager) and only strike when it looks away: whoever it turns on backs off and draws it,
 * the others step in at its back. From rank 2 the bows go up the towers and across the bridges, and when the thing is failing
 * everyone goes in at once. What they think is said out loud (see {@link Town#call}), and each has his own thought you can read
 * by looking at him.
 */
final class Defence {
	private Defence() {
	}

	/** Who answers the bell: everyone at rank 3, four in five at 2, half at 1, one in three at 0. The wizard always does. */
	static boolean fights(Townsman t, Town town) {
		if (t.isBaby()) return false;
		if (t.role().equals("wizard")) return true;
		int id = Math.floorMod(t.getUUID().hashCode(), 60);
		return switch (town.rank) {
			case 3 -> true;
			case 2 -> id % 5 != 0;
			case 1 -> id % 2 == 0;
			default -> id % 3 == 0;
		};
	}

	/** One in three fights with a bow; the wizard too. */
	static boolean archer(Townsman t) {
		return t.role().equals("wizard") || Math.floorMod(t.getUUID().hashCode() / 60, 3) == 0;
	}

	private static float blade(int rank) {
		return new float[] {3.5f, 5.5f, 6.5f, 8f}[rank];
	}

	/** Takes up arms. Nothing he is given drops if he falls. */
	static void arm(Townsman t, Town town) {
		if (t.armed) return;
		t.armed = true;
		if (t.isSleeping()) t.stopSleeping();
		int r = town.rank;
		t.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(archer(t) ? Items.BOW : new net.minecraft.world.item.Item[] {Items.WOODEN_AXE, Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD}[r]));
		if (r >= 2 && !archer(t)) t.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
		if (r >= 1) t.setItemSlot(EquipmentSlot.HEAD, new ItemStack(r >= 2 ? Items.IRON_HELMET : Items.LEATHER_HELMET));
		if (r >= 3) t.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		for (EquipmentSlot s : EquipmentSlot.values()) t.setDropChance(s, 0);
	}

	static void disarm(Townsman t) {
		if (!t.armed) return;
		t.armed = false;
		for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST}) t.setItemSlot(s, ItemStack.EMPTY);
		t.foe = null;
		t.post = null;
		t.think("Over. Back to it.");
	}

	/** Big and slow: worth ringing rather than rushing. */
	static boolean big(LivingEntity e) {
		return e instanceof IronGolem || e.getBbWidth() > 1.2f || e.getMaxHealth() >= 60;
	}

	/** Whether that thing is set on him, or looking his way. */
	private static boolean onMe(LivingEntity foe, Townsman t) {
		if (foe instanceof Mob m && m.getTarget() == t) return true;
		Vec3 look = foe.getViewVector(1).multiply(1, 0, 1), to = t.position().subtract(foe.position()).multiply(1, 0, 1);
		return to.lengthSqr() < 0.01 || look.normalize().dot(to.normalize()) > 0.55;
	}

	/** One tick of a townsman while the bell is going. True if he is busy with it; false hands him back to his day (he hides). */
	static boolean step(Townsman t, Town town, ServerLevel level) {
		if (SiegeHook.fighter(t, town, level)) return true;
		if (!fights(t, town)) {
			t.think("Inside. Bar the door.");
			return false;
		}
		arm(t, town);
		if (t.guardCd > 0) t.guardCd--;
		if (t.foe == null || !t.foe.isAlive() || t.foe.distanceToSqr(t) > 80 * 80 || t.tickCount % 40 == 0) t.foe = town.foeFor(t);
		LivingEntity foe = t.foe;
		if (foe == null) {
			t.think("Where is it? Eyes on the walls.");
			if (t.post != null) t.walkTo(t.post, 0.6);
			return true;
		}
		t.getLookControl().setLookAt(foe, 30, 30);
		// Hurt: he falls back to his own door and lets the others carry it.
		if (t.getHealth() < t.getMaxHealth() * 0.3f) {
			t.think("I'm cut. Falling back.");
			away(t, foe, 0.8);
			return true;
		}
		if (archer(t)) shootFrom(t, town, level, foe);
		else melee(t, town, level, foe);
		return true;
	}

	private static void away(Townsman t, LivingEntity foe, double speed) {
		Vec3 d = t.position().subtract(foe.position()).multiply(1, 0, 1);
		if (d.lengthSqr() < 0.01) d = new Vec3(1, 0, 0);
		Vec3 to = t.position().add(d.normalize().scale(6));
		t.getNavigation().moveTo(to.x, t.getY(), to.z, speed);
	}

	/** Bows: up a tower or onto a bridge if there is one near, else keep ten blocks off and shoot. */
	private static void shootFrom(Townsman t, Town town, ServerLevel level, LivingEntity foe) {
		if (t.post == null && town.rank >= 1 && t.tickCount % 20 == 0) t.post = town.post(t);
		double far = t.distanceTo(foe);
		boolean up = t.post != null && t.getY() > foe.getY() + 3;
		if (t.post != null && !up && far > 7) {
			t.think("Up the tower. I see further from there.");
			t.walkTo(t.post, 0.7);
			if (t.guardCd == 0 && far < 22 && t.hasLineOfSight(foe)) loose(t, town, level, foe);
			return;
		}
		if (!up) {
			if (far < 7) {
				t.think("Too close for a bow. Back.");
				away(t, foe, 0.75);
			} else if (far > 18) t.getNavigation().moveTo(foe, 0.6);
			else t.getNavigation().stop();
		} else {
			t.getNavigation().stop();
			t.think(foe instanceof IronGolem ? "It can't reach me up here. Aim for its back." : "Clear shot.");
		}
		if (t.guardCd == 0 && far < 40 && t.hasLineOfSight(foe)) loose(t, town, level, foe);
	}

	private static void loose(Townsman t, Town town, ServerLevel level, LivingEntity foe) {
		ItemStack bow = t.getMainHandItem();
		Arrow a = new Arrow(level, t, new ItemStack(Items.ARROW), bow.isEmpty() ? new ItemStack(Items.BOW) : bow);
		double dx = foe.getX() - t.getX(), dz = foe.getZ() - t.getZ(), dy = foe.getY(0.4) - a.getY(), flat = Math.sqrt(dx * dx + dz * dz);
		a.shoot(dx, dy + flat * 0.18, dz, 1.7f + town.rank * 0.15f, Math.max(1f, 7f - t.skill() * 1.5f - town.rank));
		a.pickup = AbstractArrow.Pickup.DISALLOWED;
		a.setBaseDamage(2 + town.rank * 0.5 + t.skill() * 0.5);
		level.addFreshEntity(a);
		t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.9f, 0.9f + t.getRandom().nextFloat() * 0.2f);
		t.guardCd = 32 - t.skill() * 4 - town.rank * 2;
	}

	/**
	 * Close in. Something big gets the ring: each man has his place round it at four blocks, steps in to strike when it looks
	 * away and steps out again; the one it turns on draws it off. When it is failing (rank 2 and up) they all go in.
	 */
	private static void melee(Townsman t, Town town, ServerLevel level, LivingEntity foe) {
		double far = t.distanceTo(foe);
		boolean ready = t.guardCd == 0, smart = town.rank >= 1 && big(foe);
		if (!smart) {
			t.think(big(foe) ? "All at it! Hit it!" : "Get it!");
			if (far > 2.2) t.getNavigation().moveTo(foe, 0.75);
			else t.getNavigation().stop();
			if (ready && far < 2.6) strike(t, town, level, foe);
			return;
		}
		boolean failing = town.rank >= 2 && foe.getHealth() < foe.getMaxHealth() * 0.35f;
		if (failing) {
			town.call("It's failing. All of us, now!");
			t.think("Now!");
			if (far > 2.0) t.getNavigation().moveTo(foe, 0.85);
			if (ready && far < 2.7) strike(t, town, level, foe);
			return;
		}
		if (onMe(foe, t) && far < 6) {
			t.think("It's turned on me. Draw it off, let the others in.");
			town.call("It turned. Draw it off; the rest, at its back.");
			away(t, foe, 0.8);
			return;
		}
		double a = Math.floorMod(t.getUUID().hashCode(), 360) * Mth.DEG_TO_RAD + t.tickCount * 0.004;
		double r = ready ? 1.7 : 4.3;
		Vec3 spot = foe.position().add(Math.cos(a) * r, 0, Math.sin(a) * r);
		t.think(ready ? "It's looking away. In." : "Wait. Keep my place. Watch its arms.");
		t.getNavigation().moveTo(spot.x, foe.getY(), spot.z, ready ? 0.85 : 0.65);
		if (ready && far < 2.8) {
			strike(t, town, level, foe);
			town.call("Circle it. Hit it only when it looks away.");
		}
	}

	private static void strike(Townsman t, Town town, ServerLevel level, LivingEntity foe) {
		float hit = blade(town.rank) + t.skill();
		t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (foe.hurtServer(level, level.damageSources().mobAttack(t), hit)) {
			Vec3 d = foe.position().subtract(t.position());
			foe.knockback(0.25, -d.x, -d.z, level.damageSources().mobAttack(t), 0f);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), town.rank >= 2 ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.8f, 1f);
			level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY(0.6), foe.getZ(), 4, 0.3, 0.3, 0.3, 0.1);
		}
		t.guardCd = 20 - t.skill() * 2 - town.rank;
	}

	/** Where a bowman goes: the nearest tower top or bridge nobody else has taken. */
	static Spot nearestPost(Town town, Townsman t, java.util.Collection<Spot> taken) {
		Spot best = null;
		double d = 50 * 50;
		for (Spot s : town.kind("post")) {
			if (taken.contains(s)) continue;
			double q = town.pos(s).distToCenterSqr(t.position());
			if (q < d) {
				d = q;
				best = s;
			}
		}
		return best;
	}
}
