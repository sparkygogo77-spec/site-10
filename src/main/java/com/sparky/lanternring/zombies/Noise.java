package com.sparky.lanternring.zombies;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * 🎯 GUNFEEL (J, 15 Dec: "taking steps should not only be louder and we need things like guns to alert monsters from way
 * farther than any non suppressed or non combustion weapon"): a sound out in the world brings the monsters that hear it.
 * Guns are heard as far as their own number says (a suppressed one is short); steps by how you move.
 */
public final class Noise {
	/** Steps: blocks a sprint, a walk and a crouch are heard from. */
	public static final double SPRINT = 16, WALK = 8, CROUCH = 0;

	private Noise() {
	}

	/** Every monster within {@code radius} of the player with nothing to hunt comes for them. Returns how many. */
	public static int alert(ServerLevel level, Player by, double radius) {
		if (radius <= 0 || by.getAbilities().invulnerable || by.isSpectator()) return 0;
		int n = 0;
		for (Monster m : level.getEntitiesOfClass(Monster.class, new AABB(by.blockPosition()).inflate(radius), m -> m.isAlive() && !m.isNoAi())) {
			if (m.getTarget() != null || m.distanceToSqr(by) > radius * radius) continue;
			m.setTarget(by);
			n++;
		}
		return n;
	}

	/** A step: heard by how fast you go. */
	public static void step(ServerLevel level, Player by) {
		alert(level, by, by.isShiftKeyDown() ? CROUCH : by.isSprinting() ? SPRINT : WALK);
	}
}
