package com.sparky.lanternring.animmap;

import java.util.List;
import java.util.Map;

/**
 * GAMEANIMMAP3: what a mob's map step plays on the mob (plain Java, so the gametest reads it with no window). A mob
 * step's move is {@code MOB} with {@code what} = "MOB:POSE" (for example "HAWK:STOOP", "RUNNER:K2").
 * <ul>
 * <li>The Diving Hawk: its model reads four values, {flap, stoop, perch, pitch (degrees, nose down)}, which the hawk
 * already lets a test hold ({@code DivingHawk.previewPose}); {@link #hawk} gives them for a pose at a point in the step.
 * <li>The Dread Runner: its sprint, or one of its four kill clips (Blender pass 420, K1..K4) played from its first
 * frame to its last over the step ({@link #runnerClip}).
 * </ul>
 */
public final class MobMoves {
	/** Mob step id prefix -> the mob's name in {@code what}. */
	public static final Map<String, String> MOBS = Map.of("hawk-", "HAWK", "runner-", "RUNNER");
	public static final List<String> HAWK_POSES = List.of("GLIDE", "FLAP", "STOOP", "PERCH", "STRIKE");
	public static final List<String> RUNNER_POSES = List.of("SPRINT", "K1", "K2", "K3", "K4");
	/** The registry path of each mob (what the map is picked by and the mob found by). */
	public static final Map<String, String> ENTITY = Map.of("HAWK", "diving_hawk", "RUNNER", "dread_runner");
	/** How much of the way to the step's pose the hawk eases each tick (so a new step never snaps). */
	public static final float EASE = 0.3f;

	private MobMoves() {
	}

	/** The mob a move plays on ("HAWK"), or "" when it is not a mob move. */
	public static String mob(AnimMoves.Move m) {
		if (m.kind() != AnimMoves.Kind.MOB) return "";
		int c = m.what().indexOf(':');
		return c < 0 ? "" : m.what().substring(0, c);
	}

	/** The pose part of a mob move ("STOOP"). */
	public static String pose(AnimMoves.Move m) {
		int c = m.what().indexOf(':');
		return c < 0 ? "" : m.what().substring(c + 1);
	}

	/** The move for a mob step id (and its picked variation), or null when the id is not a mob's. */
	static AnimMoves.Move of(String step, String variant) {
		for (Map.Entry<String, String> e : MOBS.entrySet()) {
			if (!step.startsWith(e.getKey())) continue;
			String mob = e.getValue();
			// A step with variations (the runner's kills) takes the pose from the picked one ("runner-k2" -> K2).
			String id = variant != null && variant.startsWith(e.getKey()) ? variant : step;
			String pose = id.substring(e.getKey().length()).toUpperCase(java.util.Locale.ROOT);
			List<String> poses = mob.equals("HAWK") ? HAWK_POSES : RUNNER_POSES;
			if (!poses.contains(pose)) return AnimMoves.Move.NONE;
			return new AnimMoves.Move(AnimMoves.Kind.MOB, AnimMoves.Phase.LOOP, mob + ":" + pose);
		}
		return null;
	}

	/**
	 * The hawk's {flap, stoop, perch, pitch} for {@code pose} at {@code f} (0..1 through the step). The strike is the
	 * stoop's dive, then the wings open and beat as it pulls up; the others hold one shape.
	 */
	public static float[] hawk(String pose, float f) {
		return switch (pose) {
			case "FLAP" -> new float[] {1f, 0f, 0f, -10f};
			case "STOOP" -> new float[] {0f, 1f, 0f, 65f};
			case "PERCH" -> new float[] {0f, 0f, 1f, 0f};
			case "STRIKE" -> {
				float k = AnimMoves.smooth((f - 0.55f) / 0.2f);
				yield new float[] {k, 1f - k, 0f, 65f + (-25f - 65f) * k};
			}
			default -> new float[] {0f, 0f, 0f, 0f};
		};
	}

	/** One tick of the hawk easing from {@code now} toward {@code want}. */
	public static float[] ease(float[] now, float[] want) {
		float[] out = new float[want.length];
		for (int i = 0; i < want.length; i++) out[i] = now[i] + (want[i] - now[i]) * EASE;
		return out;
	}

	/** The runner's kill clip index for a pose (K1 -> 0), or -1 for the sprint. */
	public static int runnerClip(String pose) {
		return pose.length() == 2 && pose.charAt(0) == 'K' ? pose.charAt(1) - '1' : -1;
	}

	/** Where in a clip of {@code frames} frames the step is at {@code f}: first frame to last. */
	public static float clipFrame(float f, int frames) {
		return Math.max(0f, Math.min(1f, f)) * Math.max(0, frames - 1);
	}
}
