package com.sparky.lanternring.zombies;

import net.minecraft.world.phys.Vec3;

/** 🧟 ZOMBIEMOD: what the live tests' zombies words (testview.ZombieWords) may reach inside a game and its zombies. */
public final class ZombieGameAccess {
	private ZombieGameAccess() {
	}

	/** A test's zombie: made at a spot with its tier, speed and health, counted alive by the director. */
	public static Rotwalker make(ZombieGame g, Vec3 at, String tier, double speed, String clip, double hp, int round, String name, boolean idle) {
		Rotwalker z = g.make(at, tier, speed, clip, hp, round, name);
		if (z == null) return null;
		z.idle = idle;
		g.counted();
		return z;
	}

	/** Ticks it has hung off the ground without falling. */
	public static int hang(Rotwalker z) {
		return z.hangTicks;
	}

	/** Ticks from when it started moving to when it first got within reach, or -1. */
	public static int took(Rotwalker z) {
		return z.arrived < 0 || z.startedMoving < 0 ? -1 : z.arrived - z.startedMoving;
	}
}
