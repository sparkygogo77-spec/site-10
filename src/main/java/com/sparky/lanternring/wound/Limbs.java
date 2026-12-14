package com.sparky.lanternring.wound;

import java.util.Locale;

/**
 * 🩹 WOUNDSALL: which limb a part of any creature's model is, told by its name ({@code body/left_wing/left_wing_tip}), so a
 * creature nobody has written rules for still has legs, wings and a tail where it has them.
 */
public final class Limbs {
	/** Both folded arms in one part (a villager's), or both front legs in one (a bee's): told apart by the side it is hit on. */
	public static final int BOTH_ARMS = 20, BOTH_LEGS = 21;

	private Limbs() {
	}

	public static String last(String path) {
		String s = path.substring(path.lastIndexOf('/') + 1);
		int hash = s.indexOf('#');
		return (hash < 0 ? s : s.substring(0, hash)).toLowerCase(Locale.ROOT);
	}

	/** {@code right}: its middle is on the body's right (the name goes first). */
	public static int of(String path, boolean right) {
		String n = last(path);
		boolean r = n.contains("right") || n.endsWith("_r") || n.endsWith("_fr") || n.endsWith("_hr") || n.endsWith("_br");
		boolean l = !r && (n.contains("left") || n.endsWith("_l") || n.endsWith("_fl") || n.endsWith("_hl") || n.endsWith("_bl"));
		boolean sided = r || l, rs = r || !l && right;
		if (has(n, "wing", "primary")) return rs ? BodyMap.WING_R : BodyMap.WING_L;
		if (n.contains("tail") || n.equals("stinger")) return BodyMap.TAIL;
		if (n.contains("fin")) return sided ? rs ? BodyMap.WING_R : BodyMap.WING_L : BodyMap.TAIL;
		if (n.contains("tusk")) return BodyMap.HORN;
		if (n.equals("trunk")) return BodyMap.TRUNK;
		if (has(n, "nose", "snout", "mouth", "beak", "jaw", "red_thing", "tongue", "muzzle")) return BodyMap.JAW;
		if (n.equals("ear") || n.startsWith("ear_") || has(n, "_ear", "horn", "tendril", "antenna", "gill", "feather", "spike", "antler", "mole", "crest")) return BodyMap.HORN;
		if (n.equals("neck") || n.equals("head_parts") || n.matches("neck\\d+")) return BodyMap.NECK;
		if (n.contains("head") || n.contains("eye") || n.equals("skull") || n.equals("face")) return BodyMap.HEAD;
		if (n.equals("arms") || n.equals("left_shoulder") && path.contains("arms/")) return BOTH_ARMS;
		if (n.equals("front_legs")) return BOTH_ARMS;
		if (n.equals("middle_legs") || n.equals("back_legs")) return BOTH_LEGS;
		if (has(n, "leg_f", "shin_f", "front_leg", "front_foot", "frontleg", "middle_front") || n.startsWith("arm") || has(n, "_arm", "fore_", "hand", "claw")) return rs ? BodyMap.ARM_R : BodyMap.ARM_L;
		if (has(n, "leg", "shin", "thigh", "foot", "feet", "haunch", "tentacle", "wheel")) return rs ? BodyMap.LEG_R : BodyMap.LEG_L;
		if (n.equals("shell") || n.equals("lid") || n.equals("base")) return BodyMap.SHELL;
		return BodyMap.BODY;
	}

	/** Which piece of a limb a part is by its name: 0 the upper, 1 below the knee, 2 the foot, -1 the whole limb. */
	public static int seg(String path) {
		String n = last(path);
		if (has(n, "shin", "fore_", "leg_tip")) return 1;
		if (has(n, "foot", "feet", "hand", "claw")) return 2;
		return n.contains("thigh") || n.startsWith("leg_f") || n.startsWith("leg_h") || n.startsWith("arm_") ? 0 : -1;
	}

	private static boolean has(String n, String... words) {
		for (String w : words) if (n.contains(w)) return true;
		return false;
	}
}
