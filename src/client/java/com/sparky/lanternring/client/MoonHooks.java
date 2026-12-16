package com.sparky.lanternring.client;

import net.minecraft.world.entity.player.Player;

/** The few things the moon flight (client/moon) asks of the ring's own classes. */
public final class MoonHooks {
	private MoonHooks() {
	}

	public static boolean carriesRing(Player p) {
		return FlightPoses.carriesRing(p);
	}
}
