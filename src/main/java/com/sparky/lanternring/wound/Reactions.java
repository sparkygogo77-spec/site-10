package com.sparky.lanternring.wound;

import com.sparky.lanternring.mixin.LivingVoiceInvoker;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🩹 WOUNDSALL: what a shot creature does about it, each kind its own way ({@link HitProfile} moods): a big one turns on him
 * with a roar, a wolf yelps and its pack comes, a herd runs, an enderman is gone, and what flies on a torn wing comes down.
 */
public final class Reactions {
	/** Something that happens a moment later, so a pack does not turn as one. */
	private record Later(int tick, Runnable what) {
	}

	/** One that has no bite of its own and still goes for the shooter: it runs him down once. */
	private record Charge(Mob mob, LivingEntity at, int until) {
	}

	private static final List<Later> LATER = new ArrayList<>();
	private static final List<Charge> CHARGES = new ArrayList<>();
	/** How fast each grounded flyer is falling. */
	private static final Map<LivingEntity, Double> FALLING = new WeakHashMap<>();
	private static int now;

	private Reactions() {
	}

	static void clear() {
		LATER.clear();
		CHARGES.clear();
		FALLING.clear();
	}

	private static boolean friend(LivingEntity e, LivingEntity shooter) {
		return e instanceof TamableAnimal t && t.isOwnedBy(shooter) || e instanceof com.sparky.lanternring.ally.ConstructAlly;
	}

	static void after(ServerLevel level, ServerPlayer shooter, LivingEntity e, HitProfile p, DamageSource src, Vec3 dir, boolean stopped, boolean killed) {
		if (e instanceof ServerPlayer || !(e instanceof Mob m)) return;
		now = level.getServer().getTickCount();
		float weight = e.getBbWidth() * e.getBbHeight();
		if (!killed && p.mood(HitProfile.YELP) && !stopped) voice(level, e, src, 1, 1.45f + level.getRandom().nextFloat() * 0.2f);
		if (shooter != null && !friend(e, shooter)) {
			if (!killed && p.mood(HitProfile.TURN)) turn(level, m, shooter, src, weight, stopped);
			if (p.mood(HitProfile.PACK)) others(level, m, 26, (o, i) -> LATER.add(new Later(now + 5 + i * 4 + level.getRandom().nextInt(6), () -> {
				if (!o.isAlive() || friend(o, shooter)) return;
				o.getLookControl().setLookAt(m, 60, 60);
				voice(level, o, src, 0.8f, 0.75f);
				anger(o, shooter);
			})));
		}
		Vec3 from = shooter != null ? shooter.position() : e.position().subtract(dir.scale(6));
		if (!killed && p.mood(HitProfile.FLEE)) run(level, m, from, shooter, src);
		if (p.mood(HitProfile.HERD)) others(level, m, 18, (o, i) -> LATER.add(new Later(now + 2 + i * 2 + level.getRandom().nextInt(5), () -> {
			if (o.isAlive()) run(level, o, from, shooter, src);
		})));
		if (!killed && p.mood(HitProfile.BLINK) && level.getRandom().nextFloat() < 0.7f) blink(level, m);
	}

	/** The creature's own cry at another pitch: high a yelp, low a roar. */
	private static void voice(ServerLevel level, LivingEntity e, DamageSource src, float volume, float pitch) {
		SoundEvent s = ((LivingVoiceInvoker) e).lanternring$cry(src);
		if (s != null && !e.isSilent()) level.playSound(null, e.getX(), e.getEyeY(), e.getZ(), s, e.getSoundSource(), volume, pitch);
	}

	private static void turn(ServerLevel level, Mob m, ServerPlayer shooter, DamageSource src, float weight, boolean stopped) {
		m.getLookControl().setLookAt(shooter, 70, 70);
		boolean was = m.getTarget() == shooter;
		anger(m, shooter);
		if (weight > 4 && !was) {
			// A big one says so, and the ground hears it.
			voice(level, m, src, 2.2f, 0.55f);
			dust(level, m, 14);
		}
		if (!shooter.isCreative() && (m.getAttribute(Attributes.ATTACK_DAMAGE) == null || m.getTarget() != shooter && m instanceof PathfinderMob && !(m instanceof NeutralMob)) && CHARGES.stream().noneMatch(c -> c.mob == m))
			CHARGES.add(new Charge(m, shooter, now + 120));
	}

	private static void anger(Mob m, LivingEntity at) {
		if (!m.canAttack(at)) return;
		if (m instanceof NeutralMob n) {
			n.setPersistentAngerTarget(EntityReference.of(at));
			n.startPersistentAngerTimer();
		}
		m.setTarget(at);
	}

	private interface Each {
		void at(Mob o, int i);
	}

	private static void others(ServerLevel level, Mob m, double range, Each each) {
		int i = 0;
		for (Mob o : level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(range, range / 2, range), x -> x != m && x.isAlive() && x.getType() == m.getType())) {
			if (++i > 12) return;
			each.at(o, i);
		}
	}

	private static void run(ServerLevel level, Mob m, Vec3 from, ServerPlayer shooter, DamageSource src) {
		if (m instanceof Villager v) {
			// Villagers have a head of their own: told they were hurt, they panic the way they always do.
			v.getBrain().setMemoryWithExpiry(MemoryModuleType.HURT_BY, src, 120);
			if (shooter != null) v.getBrain().setMemoryWithExpiry(MemoryModuleType.HURT_BY_ENTITY, shooter, 120);
			return;
		}
		if (m.isVehicle() || m.isPassenger() || !(m instanceof PathfinderMob p)) return;
		if (m.isInWater() && !m.onGround()) {
			Vec3 away = m.position().subtract(from).multiply(1, 0.3, 1);
			if (away.lengthSqr() > 1e-4) m.push(away.normalize().scale(0.35));
			return;
		}
		Vec3 to = null;
		for (int i = 0; i < 6 && to == null; i++) to = i % 2 == 0 ? LandRandomPos.getPosAway(p, 14, 2, from) : DefaultRandomPos.getPosAway(p, 10, 3, from);
		if (to != null) m.getNavigation().moveTo(to.x, to.y, to.z, 1.6);
	}

	private static void blink(ServerLevel level, Mob m) {
		RandomSource r = level.getRandom();
		Vec3 was = m.position();
		for (int i = 0; i < 12; i++) {
			double x = m.getX() + (r.nextDouble() - 0.5) * 24, y = m.getY() + r.nextInt(8) - 4, z = m.getZ() + (r.nextDouble() - 0.5) * 24;
			if (m instanceof net.minecraft.world.entity.monster.Shulker) return;
			if (!m.randomTeleport(x, y, z, true, (BlockState s) -> s.isSolid())) continue;
			level.playSound(null, was.x, was.y, was.z, SoundEvents.ENDERMAN_TELEPORT, m.getSoundSource(), 1, 1);
			return;
		}
	}

	private static void dust(ServerLevel level, LivingEntity e, int n) {
		BlockPos under = e.getOnPos();
		BlockState s = level.getBlockState(under);
		if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), e.getX(), e.getY() + 0.1, e.getZ(), n, e.getBbWidth() * 0.5, 0.05, e.getBbWidth() * 0.5, 0.1);
	}

	static void tick(MinecraftServer server) {
		now = server.getTickCount();
		List<Runnable> due = new ArrayList<>();
		LATER.removeIf(l -> {
			if (l.tick > now) return false;
			due.add(l.what);
			return true;
		});
		due.forEach(Runnable::run);
		for (Iterator<Charge> it = CHARGES.iterator(); it.hasNext(); ) {
			Charge c = it.next();
			if (now > c.until || !c.mob.isAlive() || !c.at.isAlive() || c.mob.level() != c.at.level() || c.mob.distanceToSqr(c.at) > 40 * 40 || Wounds.of(c.mob).drags()) {
				it.remove();
				continue;
			}
			c.mob.getLookControl().setLookAt(c.at, 60, 60);
			if (now % 5 == 0) c.mob.getNavigation().moveTo(c.at, 1.5);
			if (!c.mob.getBoundingBox().inflate(0.5, 0.2, 0.5).intersects(c.at.getBoundingBox())) continue;
			float hit = Mth.clamp(c.mob.getBbWidth() * c.mob.getBbHeight() * 2, 2, 14);
			if (c.at.level() instanceof ServerLevel level) c.at.hurtServer(level, level.damageSources().mobAttack(c.mob), hit);
			Vec3 way = c.at.position().subtract(c.mob.position()).multiply(1, 0, 1);
			if (way.lengthSqr() > 1e-4) c.at.push(way.normalize().scale(0.3 + hit * 0.05).add(0, 0.25, 0));
			c.at.needsSync = true;
			it.remove();
		}
	}

	/** One whose wings no longer carry it, every tick: it comes down, lands hard, and from then on only flops along. */
	static void grounded(ServerLevel level, LivingEntity e) {
		if (!Creatures.of(e).plan().flies() || e instanceof EnderDragon || e.isInWater()) return;
		Vec3 v = e.getDeltaMovement();
		boolean down = e.onGround() || !level.noCollision(e, e.getBoundingBox().move(0, -0.06, 0));
		if (!down) {
			double fall = Math.min(1.1, FALLING.getOrDefault(e, 0.05) + 0.055);
			FALLING.put(e, fall);
			// Round and round the side that still beats.
			e.yBodyRot += Wounds.of(e).wingL > Wounds.of(e).wingR ? -16 : 16;
			e.setYRot(e.yBodyRot);
			e.setDeltaMovement(v.x * 0.85, -fall, v.z * 0.85);
		} else {
			Double fell = FALLING.remove(e);
			if (fell != null && fell > 0.3) {
				dust(level, e, 10 + (int) (e.getBbWidth() * 8));
				level.playSound(null, e.getX(), e.getY(), e.getZ(), e.getBbWidth() > 2 ? SoundEvents.PLAYER_BIG_FALL : SoundEvents.PLAYER_SMALL_FALL, e.getSoundSource(), Math.min(2, 0.6f + e.getBbWidth() * 0.4f), e.getBbWidth() > 2 ? 0.5f : 0.9f);
			}
			boolean flop = (e.tickCount + e.getId()) % 26 == 0;
			double a = level.getRandom().nextDouble() * Math.PI * 2;
			if (flop) e.setDeltaMovement(Math.cos(a) * 0.14, 0.2, Math.sin(a) * 0.14);
			else e.setDeltaMovement(v.x * 0.5, Math.min(v.y - 0.06, v.y > 0.05 ? v.y - 0.06 : -0.08), v.z * 0.5);
		}
		e.needsSync = true;
	}
}
