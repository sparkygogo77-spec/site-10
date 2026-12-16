package com.sparky.lanternring;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import net.minecraft.world.entity.player.Player;

/**
 * 🎯 GUNFEEL (J, 16 Dec: "if you can make my sneak ctrl and my slide shift ... the ability controls we have now staying as
 * shift but not being binded to sneak"): Shift is the ring's own key now, apart from sneaking. The client sends when it
 * goes down and up (ZombieGun.SHIFT_DOWN / SHIFT_UP); the ring's abilities ask {@link #held} instead of the sneak state.
 * Sneaking (Ctrl, or the crouch Shift toggles standing still) still counts, so nothing that worked crouched stops working.
 */
public final class ShiftKey {
	private static final Map<UUID, Boolean> HELD = new ConcurrentHashMap<>();
	/** The local player's Shift, set by the client. */
	public static BooleanSupplier local = () -> false;

	private ShiftKey() {
	}

	public static void set(Player p, boolean down) {
		if (down) HELD.put(p.getUUID(), true);
		else HELD.remove(p.getUUID());
	}

	/** Shift for the ring: the ring's Shift key held, or sneaking. */
	public static boolean held(Player p) {
		if (p == null) return false;
		if (p.level().isClientSide()) return local.getAsBoolean() || p.isShiftKeyDown();
		return HELD.getOrDefault(p.getUUID(), false) || p.isShiftKeyDown();
	}
}
