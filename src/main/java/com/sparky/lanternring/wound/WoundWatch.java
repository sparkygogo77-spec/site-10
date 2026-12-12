package com.sparky.lanternring.wound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;

/** 🩸 BULLETWOUND: looks after the wounded: the living heal (back at full health and no longer bleeding, a body loses a hole every three seconds, then the rest); a zombie keeps its wounds for good. */
final class WoundWatch {
	private static final Set<LivingEntity> HURT = Collections.newSetFromMap(new WeakHashMap<>());

	private WoundWatch() {
	}

	static void add(LivingEntity e) {
		HURT.add(e);
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % 60 != 0) return;
		for (LivingEntity e : new ArrayList<>(HURT)) {
			Wounds w = Wounds.of(e);
			if (e.isRemoved() || w.none()) {
				HURT.remove(e);
				continue;
			}
			if (!e.isAlive() || HitSettings.kind(e) == HitProfile.Kind.ZOMBIE || e.getHealth() < e.getMaxHealth() || e.level().getGameTime() < w.dripsUntil) continue;
			Wounds n = w.copy();
			if (!n.holes.isEmpty()) n.holes.remove(0);
			n.bleed = Math.max(0, n.bleed - 0.25f);
			if (n.holes.isEmpty()) n = new Wounds();
			Wounds.put(e, n);
			WoundRules.speed(e, n);
		}
	}
}
