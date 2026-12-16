package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 🩸 BULLETWOUND: a body jerks where a round hits it, the way the round was going, and swings back: a push on that limb that springs out over half a second, on top of whatever the body was doing. */
public final class Flinch {
	private static final float LIFE = 12;

	/** One jerk: the limb, the round's way in the body's own turn (right, up, back), when, how hard. */
	private record Jerk(int limb, float x, float y, float z, float at, float power) {
	}

	private static final Map<Integer, List<Jerk>> LIVE = new HashMap<>();

	private Flinch() {
	}

	static void clear() {
		LIVE.clear();
	}

	static void add(LivingEntity e, BodyPart part, Vec3 dir, float power) {
		float a = (180 - e.yBodyRot) * Mth.DEG_TO_RAD;
		// The world's way turned back into the body's: the other way round from BodyMap.stance.
		float x = (float) (dir.x * Math.cos(-a) + dir.z * Math.sin(-a)), z = (float) (-dir.x * Math.sin(-a) + dir.z * Math.cos(-a));
		int limb = part.head() || part == BodyPart.NECK ? BodyMap.HEAD : part.arm() ? part.left() ? BodyMap.ARM_L : BodyMap.ARM_R : part.leg() ? part.left() ? BodyMap.LEG_L : BodyMap.LEG_R : BodyMap.BODY;
		List<Jerk> l = LIVE.computeIfAbsent(e.getId(), k -> new ArrayList<>());
		// 🤸 BODIES2: each round jerks it harder than the one before (the server's heat, the same for every player).
		com.sparky.lanternring.body.SwayState sway = com.sparky.lanternring.body.SwayState.of(e);
		if (sway != null) power *= 1 + 0.45f * sway.heat();
		l.add(new Jerk(limb, x, (float) dir.y, z, e.tickCount, Math.min(4, power)));
		while (l.size() > 5) l.remove(0);
	}

	/** This body still jerks. */
	static boolean any(int entity) {
		return LIVE.containsKey(entity);
	}

	static void tick(net.minecraft.client.multiplayer.ClientLevel level) {
		LIVE.entrySet().removeIf(en -> level == null || !(level.getEntity(en.getKey()) instanceof LivingEntity e) || en.getValue().removeIf(j -> e.tickCount - j.at > LIFE || e.tickCount < j.at) && en.getValue().isEmpty());
	}

	/** This limb's turn right now: {nod (+ tips its front up), lean (+ to its left)} in radians, in the body's space (y up, face to -z). */
	public static float[] of(int entity, int limb, float age) {
		float[] out = {0, 0};
		List<Jerk> l = LIVE.get(entity);
		if (l == null) return out;
		for (Jerk j : l) {
			float t = age - j.at;
			if (t < 0 || t > LIFE) continue;
			float share = j.limb == limb ? 1 : limb == BodyMap.BODY ? 0.35f : limb == BodyMap.HEAD ? -0.4f : 0.15f;
			float a = j.power * share * 0.5f * (float) (Math.exp(-t / 3.2) * Math.cos(t * 0.75)) * Math.min(1, t + 0.35f);
			// Hit from the front (the round goes back, +z) the top goes back; from its right (toward -x) it leans left. Limbs hang: the other way.
			float up = limb > BodyMap.JAW ? -1 : 1;
			out[0] += a * j.z * up;
			out[1] -= a * j.x * up;
		}
		return out;
	}
}
