package com.sparky.lanternring.client.ally;

import net.minecraft.util.Mth;

/** Shared by the Army construct renderers. */
final class ConstructLook {
	static final int FULL_BRIGHT = 0xF000F0;

	private ConstructLook() {
	}

	/** Solid while it has charge to spare; breathes, slower than a heartbeat, as the last of it runs out (it used to flicker). */
	static int tint(float life, float age) {
		float alpha = 1f;
		if (life < 0.15f) alpha = 0.78f + 0.22f * Mth.cos(age * 0.16f);
		return Math.round(alpha * 255) << 24 | 0xFFFFFF;
	}
}
