package com.sparky.lanternring.client.doom;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * 🎭 DOOMGAME (J, 16 Dec: "while theyre flying and theyre hit with such a force they shouldnt be able to have too much control
 * of their camera while they do flips in the direction the beam hit them, either their camera does front flips or back flips
 * depending on angle and orientation of the hit ... depending on their flight speed gain back control sooner").
 * The server says how long ({@code DoomHurl}: shorter the faster they flew) and which way; here the view turns over and over
 * about its own side, easing out to land level, and the mouse turns it hardly at all until the end. Also the singed cuts:
 * which bodies' stumps are drawn burnt black.
 */
public final class DoomTumble {
	private static long start = -1;
	private static float ticks, spin, sign, total;
	private static final Map<Integer, Long> SINGED = new HashMap<>();

	private DoomTumble() {
	}

	static void begin(float sign, float ticks, float spin) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || ticks < 1 || spin <= 0) return;
		DoomTumble.sign = Math.signum(sign) == 0 ? 1 : Math.signum(sign);
		DoomTumble.ticks = ticks;
		DoomTumble.spin = spin;
		// Whole turns only, so the view lands level: at least one.
		total = Math.max(1, Math.round(spin * ticks * 0.5f / 360f)) * 360f;
		start = mc.level.getGameTime();
	}

	private static float t(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (start < 0 || mc.level == null) return -1;
		float t = mc.level.getGameTime() - start + partial;
		if (t > ticks || t < 0) {
			start = -1;
			return -1;
		}
		return t / ticks;
	}

	/** Degrees added to the view's pitch now (front flips go forwards, down past the feet). */
	public static float pitch(float partial) {
		float k = t(partial);
		if (k < 0) return 0;
		// Fast at first, easing out (1 - (1-k)^2 has slope 2 at the start: spin * ticks / 2 degrees in all).
		float eased = 1 - (1 - k) * (1 - k);
		return sign * total * eased;
	}

	/** How much of the mouse turns the view: hardly any at the hit, all of it again by the end. */
	public static double control() {
		Minecraft mc = Minecraft.getInstance();
		float k = t(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (k < 0) return 1;
		return 0.05 + 0.95 * k * k * k;
	}

	public static boolean tumbling() {
		return start >= 0;
	}

	static void singe(int entity) {
		Minecraft mc = Minecraft.getInstance();
		if (entity >= 0 && mc.level != null) SINGED.put(entity, mc.level.getGameTime());
	}

	/** Whether a body's cut is the beam's, burnt black (BODIES' WoundedModel asks, drawing its stumps). */
	public static boolean singed(int entity) {
		return SINGED.containsKey(entity);
	}

	/** The stumps' tint: black-brown char, a little ember glow the first seconds. */
	public static int singeTint(int entity) {
		Minecraft mc = Minecraft.getInstance();
		Long at = SINGED.get(entity);
		if (at == null || mc.level == null) return 0xFFFFFFFF;
		float hot = Mth.clamp(1 - (mc.level.getGameTime() - at) / 120f, 0, 1);
		int r = (int) (58 + 120 * hot), g = (int) (40 + 30 * hot), b = 30;
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** The cut smokes and glows its first seconds. */
	static void tick(Minecraft mc) {
		if (mc.level == null || SINGED.isEmpty()) return;
		long now = mc.level.getGameTime();
		SINGED.entrySet().removeIf(en -> now - en.getValue() > 20 * 600 || mc.level.getEntity(en.getKey()) == null && now - en.getValue() > 40);
		for (Map.Entry<Integer, Long> en : SINGED.entrySet()) {
			long age = now - en.getValue();
			if (age > 80 || age % 3 != 0) continue;
			net.minecraft.world.entity.Entity e = mc.level.getEntity(en.getKey());
			if (e == null) continue;
			double y = e.getY() + e.getBbHeight() * 0.5;
			mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, e.getX(), y, e.getZ(), 0, 0.03, 0);
			if (age < 40) mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, e.getX(), y, e.getZ(), 0, 0.01, 0);
		}
	}

	static void clear() {
		start = -1;
		SINGED.clear();
	}
}
