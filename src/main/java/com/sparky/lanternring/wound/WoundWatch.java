package com.sparky.lanternring.wound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * 🩸 BULLETWOUND, 🩹 WOUNDSALL: looks after the wounded. The living heal once they no longer bleed, the worst first: a player a
 * step every 20 seconds (10 when well fed), an animal every 30; made of light or jelly it closes in seconds; a zombie, a
 * skeleton, a golem keep their wounds for good.
 */
public final class WoundWatch {
	private static final Set<LivingEntity> HURT = Collections.newSetFromMap(new WeakHashMap<>());

	private WoundWatch() {
	}

	static void register() {
		// Its wounds come back with it from the save: so must its limp.
		ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
			if (!(e instanceof LivingEntity l) || Wounds.of(l).none()) return;
			add(l);
			WoundRules.speed(l, Wounds.of(l));
		});
	}

	static void add(LivingEntity e) {
		HURT.add(e);
	}

	/** Ticks between two steps of healing; 0 never. */
	static int pace(LivingEntity e) {
		if (e instanceof Player p) return p.getFoodData().getFoodLevel() >= 18 ? 200 : 400;
		if (HitSettings.kind(e) == HitProfile.Kind.ZOMBIE) return 0;
		return switch (Creatures.of(e).stuff()) {
			case FLESH, CHITIN -> 600;
			case LIGHT -> 60;
			case SLIME -> 40;
			default -> 0;
		};
	}

	/** One step better: what cripples it most first, then the holes, then the blood. False when nothing was left to heal. */
	public static boolean heal(Wounds n) {
		if (n.legL == 2) n.legL = 1;
		else if (n.legR == 2) n.legR = 1;
		else if (n.foreL == 2) n.foreL = 1;
		else if (n.foreR == 2) n.foreR = 1;
		else if (n.wingL == 2) n.wingL = 1;
		else if (n.wingR == 2) n.wingR = 1;
		else if (n.legL + n.legR > 0) {
			if (n.legL > 0) n.legL = 0;
			else n.legR = 0;
		} else if (n.foreL + n.foreR > 0) {
			if (n.foreL > 0) n.foreL = 0;
			else n.foreR = 0;
		} else if (n.armL + n.armR > 0) {
			if (n.armL > 0) n.armL = 0;
			else n.armR = 0;
		} else if (n.wingL + n.wingR > 0) {
			if (n.wingL > 0) n.wingL = 0;
			else n.wingR = 0;
		} else if (n.dentL + n.dentR > 0) {
			if (n.dentL > 0) n.dentL--;
			else n.dentR--;
		} else if (n.neck + n.tail + n.trunk > 0) n.neck = n.tail = n.trunk = 0;
		else if (n.holes.isEmpty() && n.head == 0 && n.off == 0) return false;
		if (!n.holes.isEmpty()) n.holes.remove(0);
		n.bleed = Math.max(0, n.bleed - 0.25f);
		if (!n.moves() && n.holes.isEmpty()) {
			n.head = 0;
			n.off = 0;
			n.bleed = 0;
		}
		return true;
	}

	static void tick(MinecraftServer server) {
		if (HURT.isEmpty()) return;
		for (LivingEntity e : new ArrayList<>(HURT)) {
			Wounds w = Wounds.of(e);
			if (e.isRemoved() || w.none()) {
				HURT.remove(e);
				continue;
			}
			if (!e.isAlive() || !(e.level() instanceof ServerLevel level)) continue;
			if (w.grounded()) Reactions.grounded(level, e);
			int pace = pace(e);
			if (pace == 0 || (e.tickCount + e.getId()) % pace != 0 || level.getGameTime() < w.dripsUntil) continue;
			Wounds n = w.copy();
			heal(n);
			if (n.bleed < 0.01f) n.bleed = 0;
			Wounds.put(e, n);
			WoundRules.speed(e, n);
		}
	}
}
