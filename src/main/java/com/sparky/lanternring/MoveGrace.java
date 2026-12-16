package com.sparky.lanternring;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

/**
 * 🌐 MPSYNC: while one of the ring's moves carries a player (super sprint, super jump, slide slam, web swing and pull),
 * the server does not hold them to vanilla's walking speed. Vanilla checks every move a client reports: more than 10
 * blocks a tick is "moved too quickly" and snaps you back, and four seconds off the ground without flight on is a
 * "Flying is not enabled" kick. The world's owner is never checked, so this only ever showed on a real server with
 * friends. {@link com.sparky.lanternring.mixin.MoveGraceMixin} asks {@link #active} before both checks.
 */
public final class MoveGrace {
	/** How long one move's message from the client keeps the checks off: long enough for the longest swing or slide. */
	public static final int TICKS = 100;
	private static final Map<UUID, Integer> UNTIL = new HashMap<>();

	private MoveGrace() {
	}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UNTIL.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> UNTIL.clear());
	}

	/** A ring move just started or went on: no speed or floating check for {@link #TICKS}. */
	public static void give(ServerPlayer p) {
		give(p, TICKS);
	}

	public static void give(ServerPlayer p, int ticks) {
		int until = p.level().getServer().getTickCount() + ticks;
		UNTIL.merge(p.getUUID(), until, Math::max);
	}

	public static boolean active(ServerPlayer p) {
		if (p == null) return false;
		Integer until = UNTIL.get(p.getUUID());
		if (until != null && p.level().getServer().getTickCount() <= until) return true;
		return SuperJumps.carrying(p);
	}
}
