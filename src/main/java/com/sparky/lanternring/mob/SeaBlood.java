package com.sparky.lanternring.mob;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * SEAPOLISH (J's brief: "blood in the water draws it"): anything that bleeds and is hurt in the water leaves a cloud of
 * blood that drifts and spreads for {@link SeaSettings#M_BLOOD_TIME}; the megalodon smells the freshest one within
 * {@link SeaSettings#M_BLOOD_RANGE} and comes. The server keeps the clouds; every client sees them as red in the water.
 */
public final class SeaBlood {
	/** A wound in the water: where, when it stops bleeding, how much, and who bled (null once gone). */
	public record Drop(ServerLevel level, Vec3 at, long until, float amount, @Nullable LivingEntity who) {
	}

	private static final List<Drop> DROPS = new ArrayList<>();
	private static final DustParticleOptions BLOOD = new DustParticleOptions(0x7A0E0E, 2.4f);

	private SeaBlood() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((e, source, base, taken, blocked) -> {
			if (taken > 0 && e.level() instanceof ServerLevel level) bleed(level, e, taken);
		});
		ServerTickEvents.END_LEVEL_TICK.register(SeaBlood::tick);
	}

	/** A hurt in the water bleeds (fish and players do; skeletons and the like do not). */
	public static void bleed(ServerLevel level, LivingEntity e, float amount) {
		if (!e.isInWater() || !com.sparky.lanternring.wound.Creatures.of(e).bleeds()) return;
		synchronized (DROPS) {
			DROPS.add(new Drop(level, e.position().add(0, e.getBbHeight() * 0.5, 0), level.getGameTime() + SeaSettings.M_BLOOD_TIME.ticks(), amount, e));
		}
		level.sendParticles(BLOOD, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), (int) Math.min(40, 6 + amount * 3), 0.4, 0.3, 0.4, 0.02);
	}

	private static void tick(ServerLevel level) {
		long now = level.getGameTime();
		synchronized (DROPS) {
			DROPS.removeIf(d -> d.level == level && (d.until < now || d.level.isClientSide()));
			if (now % 4 != 0) return;
			for (Drop d : DROPS) {
				if (d.level != level) continue;
				// the cloud spreads as it ages: wider, thinner
				double age = 1 - (d.until - now) / (double) Math.max(1, SeaSettings.M_BLOOD_TIME.ticks());
				double r = 0.5 + age * 2.5;
				level.sendParticles(BLOOD, d.at.x, d.at.y, d.at.z, (int) Math.max(2, 10 * (1 - age)), r, r * 0.5, r, 0.005);
			}
		}
	}

	/** The freshest blood within range of {@code from} in this level, or null. */
	public static @Nullable Drop smell(ServerLevel level, Vec3 from, double range) {
		Drop best = null;
		synchronized (DROPS) {
			for (Drop d : DROPS) {
				if (d.level != level || d.at.distanceToSqr(from) > range * range) continue;
				if (best == null || d.until > best.until) best = d;
			}
		}
		return best;
	}
}
