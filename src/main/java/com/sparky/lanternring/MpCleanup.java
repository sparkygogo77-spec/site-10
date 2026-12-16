package com.sparky.lanternring;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.entity.Entity;

/**
 * 🌐 MPSYNC: the stores the static-map audit found left behind (handovers/open/mpsync.md, "Static maps"). A player who
 * leaves takes their own entries with them (a held trigger, an aimed leap, a mind link's target), and a world that stops
 * leaves nothing for the next world opened in the same game. Each store is named here as "class#FIELD", so the owning
 * classes need no new code; {@code MpCleanupTest} fails if a name no longer finds its store.
 */
public final class MpCleanup {
	/** Keyed by a player (their UUID or the player): that player's entry goes when they leave. Also emptied on stop. */
	public static final String[] PER_PLAYER = {
			"com.sparky.lanternring.ConstructHammers#STRIKES",
			"com.sparky.lanternring.corps.AerialDrops#AIMS",
			"com.sparky.lanternring.corps.AerialDrops#NOTE",
			"com.sparky.lanternring.DashStrikes#DASHES",
			"com.sparky.lanternring.DashStrikes#PUNCHED",
			"com.sparky.lanternring.HammerSlams#AIMS",
			"com.sparky.lanternring.HammerSlams#LEAPS",
			"com.sparky.lanternring.HammerSlams#SAFE",
			"com.sparky.lanternring.zombies.ZombieGun#FINGERS",
			"com.sparky.lanternring.MindLinks#TARGETS",
	};
	/** Lists and entity-keyed stores that only time empties: emptied when the world stops. */
	public static final String[] ON_STOP = {
			"com.sparky.lanternring.AbsorbBlasts#BLASTS",
			"com.sparky.lanternring.CombatMoves#PENDING",
			"com.sparky.lanternring.FlightSlams#LAUNCHES",
			"com.sparky.lanternring.item.SwordSweeps#PENDING",
			"com.sparky.lanternring.PowerLandings#PENDING",
			"com.sparky.lanternring.PrimedSlams#CRATERS",
			"com.sparky.lanternring.PrimedSlams#REBUILDS",
			"com.sparky.lanternring.SuperJumps#QUAKES",
			"com.sparky.lanternring.SuperJumps#DEBRIS",
			"com.sparky.lanternring.OmegaBeams#BURNING",
			"com.sparky.lanternring.web.WebGlob#WEBBED",
			"com.sparky.lanternring.web.WebGlob#PENDING",
			"com.sparky.lanternring.web.WebGrab#FLYING",
			"com.sparky.lanternring.warren.WarrenEntrance#MADE",
			"com.sparky.lanternring.MindLinks#LINKS",
			"com.sparky.lanternring.slide.SlideSlam#STATES",
			"com.sparky.lanternring.RamBarrier#LAUNCHED",
	};

	private MpCleanup() {
	}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> clearAll());
	}

	/** Every store's entries for this player. */
	public static void forget(UUID player) {
		for (String name : PER_PLAYER) {
			Object store = store(name);
			if (store instanceof Map<?, ?> m) m.keySet().removeIf(k -> isPlayer(k, player));
			else if (store instanceof Collection<?> c) c.removeIf(k -> isPlayer(k, player));
		}
	}

	public static void clearAll() {
		for (String[] names : new String[][] {PER_PLAYER, ON_STOP}) {
			for (String name : names) {
				Object store = store(name);
				if (store instanceof Map<?, ?> m) m.clear();
				else if (store instanceof Collection<?> c) c.clear();
			}
		}
	}

	private static boolean isPlayer(Object key, UUID player) {
		return player.equals(key) || key instanceof Entity e && player.equals(e.getUUID());
	}

	/** The names that find no static Map or Collection (for the test). */
	public static List<String> missing() {
		List<String> out = new ArrayList<>();
		for (String[] names : new String[][] {PER_PLAYER, ON_STOP}) {
			for (String name : names) {
				Object store = store(name);
				if (!(store instanceof Map<?, ?>) && !(store instanceof Collection<?>)) out.add(name);
			}
		}
		return out;
	}

	private static Object store(String name) {
		int hash = name.indexOf('#');
		try {
			Field f = Class.forName(name.substring(0, hash)).getDeclaredField(name.substring(hash + 1));
			if (!Modifier.isStatic(f.getModifiers())) return null;
			f.setAccessible(true);
			return f.get(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LanternRing.LOGGER.warn("MpCleanup: no store {}: {}", name, e.toString());
			return null;
		}
	}
}
