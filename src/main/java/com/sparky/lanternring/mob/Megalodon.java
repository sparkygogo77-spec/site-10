package com.sparky.lanternring.mob;

import com.sparky.lanternring.RingPowers;
import java.util.EnumSet;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * SEAPOLISH: the megalodon hunts like a great shark. Blood in the water brings it from far off ({@link SeaBlood}); it
 * circles its prey first, close under the surface (the tell: a wide ring, bubbles in its wake, the tail beating), then
 * charges and bites. A swimmer on the surface or a boat it takes from below: it dives, then breaches, out of the water,
 * its jaws through the hull, the rider thrown, and it falls back in a burst of spray. Server state, seen by every client;
 * every number in {@link SeaSettings}.
 */
public class Megalodon extends Beast {
	/** What the hunt is doing now (also read by the tests and pictures). */
	public static final int CRUISE = 0, APPROACH = 1, CIRCLE = 2, CHARGE = 3, DIVE = 4, RISE = 5, BITE = 6, RETREAT = 7;
	public int hunt;
	boolean breaching, leftWater;
	private int swimSound;

	public Megalodon(EntityType<? extends Beast> type, Level level) {
		super(type, level);
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		goalSelector.addGoal(2, new HuntGoal(this));
	}

	@Override
	protected boolean leaping() {
		return breaching;
	}

	/** Its tail when it swims hard, the blood it smells, and the splash it lands with. */
	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		var follow = getAttribute(Attributes.FOLLOW_RANGE);
		if (follow != null && follow.getBaseValue() < SeaSettings.M_BLOOD_RANGE.get()) follow.setBaseValue(Math.max(32, SeaSettings.M_BLOOD_RANGE.get()));
		double speed = getDeltaMovement().length();
		if (isInWater() && speed > 0.12 && --swimSound <= 0) {
			swimSound = Math.max(6, (int) (SeaSettings.M_SWIM_SOUND.ticks() / Math.min(2.5, speed * 4)));
			playSound(sound("swim", SoundEvents.DOLPHIN_SWIM), Math.min(4f, kind.volume), kind.pitch * (0.9f + random.nextFloat() * 0.2f));
		}
		// blood: the freshest within range brings it, and makes it quicker
		if (getTarget() == null && tickCount % 10 == 0) {
			SeaBlood.Drop d = SeaBlood.smell(level, position(), SeaSettings.M_BLOOD_RANGE.get());
			if (d != null) {
				if (d.who() != null && d.who().isAlive() && d.who() != this && d.who().position().distanceTo(d.at()) < 12 && reachable(d.who())) setTarget(d.who());
				else getMoveControl().setWantedPosition(d.at().x, d.at().y, d.at().z, kind.runFactor * SeaSettings.M_FRENZY.get());
			}
		}
	}

	/** Whether blood is in the water near it now (it swims faster). */
	boolean frenzy() {
		return level() instanceof ServerLevel l && SeaBlood.smell(l, position(), SeaSettings.M_BLOOD_RANGE.get()) != null;
	}

	/** On the surface: in a boat, or a swimmer whose head is out of the water. */
	static boolean atSurface(LivingEntity t) {
		return t.getVehicle() instanceof AbstractBoat || !t.isUnderWater();
	}

	/** Its jaws on him: the bite, a boat bitten through and its rider thrown, blood in the water. */
	void bite(ServerLevel level, LivingEntity t) {
		Entity boat = t.getVehicle();
		if (boat instanceof AbstractBoat b && SeaSettings.M_BITE_BOATS.on()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), b.getX(), b.getY() + 0.4, b.getZ(), 120, 1.0, 0.5, 1.0, 0.25);
			playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 3f, 0.55f);
			b.ejectPassengers();
			b.hurtServer(level, damageSources().mobAttack(this), 1000f);
			if (!b.isRemoved()) b.discard();
			Vec3 away = t.position().subtract(position()).multiply(1, 0, 1);
			away = away.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : away.normalize();
			double thr = SeaSettings.M_THROW.get() / 20;
			t.setDeltaMovement(away.x * thr * 0.5, thr, away.z * thr * 0.5);
			RingPowers.syncVelocity(t);
		}
		doHurtTarget(level, t);
		playSound(sound("attack", SoundEvents.EVOKER_FANGS_ATTACK), Math.min(4f, kind.volume), kind.pitch);
		playSound(SoundEvents.PLAYER_ATTACK_CRIT, 2f, 0.5f);
	}

	private void splash(ServerLevel level, double y) {
		level.sendParticles(ParticleTypes.SPLASH, getX(), y, getZ(), 220, kind.width * 0.6, 0.4, kind.width * 0.6, 0.6);
		level.sendParticles(ParticleTypes.BUBBLE, getX(), y - 1, getZ(), 80, kind.width * 0.5, 0.8, kind.width * 0.5, 0.2);
		level.sendParticles(ParticleTypes.CLOUD, getX(), y + 0.5, getZ(), 30, kind.width * 0.5, 0.3, kind.width * 0.5, 0.05);
		playSound(sound("special", SoundEvents.GENERIC_SPLASH), 4f, 0.5f);
		playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 3f, 0.6f);
	}

	/**
	 * Close in, circle (the tell), then a charge, or a dive and a breach for what floats on the surface; after a bite it
	 * swims off and comes round again.
	 */
	static final class HuntGoal extends Goal {
		private final Megalodon m;
		private int t;
		private double angle, turned;
		private int dir = 1;
		private boolean bitten;

		HuntGoal(Megalodon m) {
			this.m = m;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		private @Nullable LivingEntity target() {
			LivingEntity t = m.getTarget();
			return t != null && t.isAlive() && (m.reachable(t) || t.getVehicle() instanceof AbstractBoat) ? t : null;
		}

		@Override
		public boolean canUse() {
			return target() != null && m.state() != FLEE;
		}

		@Override
		public boolean canContinueToUse() {
			return m.isAlive() && (target() != null || m.hunt == RISE);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			go(APPROACH);
		}

		@Override
		public void stop() {
			m.hunt = CRUISE;
			m.breaching = false;
			if (m.state() == ATTACK || m.state() == SPECIAL) m.setState(IDLE);
		}

		private void go(int phase) {
			m.hunt = phase;
			t = 0;
		}

		private double speed(double x) {
			return x * (m.frenzy() ? SeaSettings.M_FRENZY.get() : 1);
		}

		@Override
		public void tick() {
			if (!(m.level() instanceof ServerLevel level)) return;
			LivingEntity p = target();
			t++;
			if (p == null && m.hunt != RISE) return;
			Vec3 me = m.position();
			double r = SeaSettings.M_CIRCLE_RADIUS.get();
			switch (m.hunt) {
				case APPROACH -> {
					double flat = Math.hypot(p.getX() - m.getX(), p.getZ() - m.getZ());
					aim(p.getX(), under(p), p.getZ(), speed(m.kind.runFactor));
					if (flat < r + 4) {
						angle = Math.atan2(m.getZ() - p.getZ(), m.getX() - p.getX());
						turned = 0;
						dir = m.random.nextBoolean() ? 1 : -1;
						go(SeaSettings.M_CIRCLE_TIME.ticks() > 0 ? CIRCLE : CHARGE);
					}
				}
				case CIRCLE -> {
					// round him at the circling speed, just under the surface, its wake bubbling
					double step = SeaSettings.M_CIRCLE_SPEED.get() / 20 / r;
					angle += step * dir;
					turned += step;
					double x = p.getX() + Math.cos(angle) * r, z = p.getZ() + Math.sin(angle) * r;
					aim(x, under(p), z, speed(1.0 + SeaSettings.M_CIRCLE_SPEED.get() / 8));
					if (t % 3 == 0) level.sendParticles(ParticleTypes.BUBBLE, m.getX(), m.getY() + m.kind.height * 0.8, m.getZ(), 6, 0.6, 0.3, 0.6, 0.05);
					if (t % 30 == 0) m.playSound(m.sound("circle", SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT), 2.5f, 0.6f);
					if (t >= SeaSettings.M_CIRCLE_TIME.ticks()) {
						double chance = p.getVehicle() instanceof AbstractBoat ? SeaSettings.M_BREACH_BOAT.get() : atSurface(p) ? SeaSettings.M_BREACH_SWIMMER.get() : 0;
						go(m.random.nextDouble() < chance ? DIVE : CHARGE);
						m.playSound(m.sound("charge", SoundEvents.RAVAGER_ROAR), 2.5f, 0.45f);
					}
				}
				case CHARGE -> {
					Vec3 lead = p.position().add(p.getDeltaMovement().scale(6));
					aim(lead.x, p.getY() + p.getBbHeight() * 0.5 - m.kind.height * 0.5, lead.z, speed(SeaSettings.M_CHARGE.get()));
					if (m.distanceTo(p) <= m.kind.reach + p.getBbWidth() * 0.5) {
						go(BITE);
						bitten = false;
						m.setState(ATTACK);
					} else if (t > 120) go(CIRCLE);
				}
				case DIVE -> {
					// straight under him, deep, then up
					double y = Math.max(seabed(level) + 1, p.getY() - SeaSettings.M_BREACH_DEPTH.get());
					aim(p.getX(), y, p.getZ(), speed(m.kind.runFactor));
					if (Math.hypot(p.getX() - m.getX(), p.getZ() - m.getZ()) < 2.5 && Math.abs(m.getY() - y) < 2.5 || t > 80) {
						go(RISE);
						bitten = false;
						m.breaching = true;
						m.leftWater = false;
						m.setState(SPECIAL);
					}
				}
				case RISE -> {
					double lift = SeaSettings.M_BREACH_LIFT.get() / 20;
					if (p != null) aim(p.getX(), p.getY() + 6, p.getZ(), m.kind.runFactor);
					if (p != null && !m.leftWater) {
						Vec3 to = new Vec3(p.getX() - m.getX(), 0, p.getZ() - m.getZ());
						Vec3 side = to.lengthSqr() > 0.25 ? to.normalize().scale(Math.min(0.3, to.length() * 0.2)) : Vec3.ZERO;
						if (m.isInWater()) m.setDeltaMovement(side.x, lift, side.z);
					}
					if (!m.leftWater && !m.isInWater()) {
						m.leftWater = true;
						m.splash(level, m.getY());
					}
					if (p != null && !bitten && m.getBoundingBox().inflate(m.kind.reach * 0.4).intersects(p.getBoundingBox())) {
						bitten = true;
						m.bite(level, p);
					}
					if (m.leftWater && m.isInWater() || t > 120) {
						m.breaching = false;
						m.splash(level, m.surface());
						m.setState(IDLE);
						go(RETREAT);
					}
				}
				case BITE -> {
					m.getLookControl().setLookAt(p, 30f, 30f);
					int hit = Math.max(2, (int) (m.kind.attackSeconds * m.kind.attackHitAt * 20));
					if (t == hit && !bitten) {
						bitten = true;
						if (m.distanceTo(p) <= m.kind.reach + p.getBbWidth() * 0.5 + 2) m.bite(level, p);
					}
					if (t >= m.kind.attackSeconds * 20) {
						m.setState(IDLE);
						go(RETREAT);
					}
				}
				case RETREAT -> {
					Vec3 away = me.subtract(p.position()).multiply(1, 0, 1);
					away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
					aim(m.getX() + away.x * 8, under(p) - 2, m.getZ() + away.z * 8, speed(m.kind.runFactor));
					if (t > 40) go(APPROACH);
				}
				default -> go(APPROACH);
			}
		}

		/** Just under the surface over him (its back a block under), or level with him if he is deeper. */
		private double under(LivingEntity p) {
			double surface = p.getVehicle() != null ? p.getVehicle().getY() + 0.5 : p.getY() + p.getBbHeight();
			return Math.min(p.getY() - m.kind.height * 0.4, surface - m.kind.height - 1.2);
		}

		private double seabed(ServerLevel level) {
			var pos = net.minecraft.core.BlockPos.containing(m.getX(), m.getY(), m.getZ()).mutable();
			while (pos.getY() > level.getMinY() && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) pos.move(0, -1, 0);
			return pos.getY() + 1;
		}

		/**
		 * Steers straight at a point at {@code speed} times its run (blocks a second from its row): the game's swim control
		 * only moves along a path, and open water needs none. It turns as a heavy body does, a few degrees a tick.
		 */
		private void aim(double x, double y, double z, double speed) {
			m.getNavigation().stop();
			Vec3 d = new Vec3(x - m.getX(), y - m.getY(), z - m.getZ());
			double len = d.length();
			if (len < 0.3) return;
			double sp = m.kind.runBps * speed / 1.8 / 20;
			Vec3 want = d.scale(Math.min(sp, len * 0.5) / len);
			if (!m.isInWater()) return;
			m.setDeltaMovement(m.getDeltaMovement().lerp(want, 0.25));
			float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
			float turn = net.minecraft.util.Mth.approachDegrees(m.getYRot(), yaw, 9f);
			m.setYRot(turn);
			m.setYBodyRot(turn);
			m.setYHeadRot(turn);
			m.setXRot(net.minecraft.util.Mth.approach(m.getXRot(), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))), 4f));
		}
	}
}
