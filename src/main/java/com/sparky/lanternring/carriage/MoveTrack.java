package com.sparky.lanternring.carriage;

/**
 * Client: which clip of a cube rig an entity plays, and the one it is easing out of. Clip times are in seconds,
 * except walking clips, whose time counts strides (so the feet never slide).
 */
public final class MoveTrack {
	/** Seconds one clip takes to ease into the next. */
	public static final float EASE = 0.2f;

	public String move, from;
	public float time, oldTime, fromTime;
	public boolean stride, fromStride;
	/** 1 just after a change, easing to 0. */
	public float ease, oldEase;
	private float step;
	private int busyTicks;

	public MoveTrack(String first) {
		move = from = first;
	}

	private void change(String next, boolean asStride) {
		from = move;
		fromTime = time;
		fromStride = stride;
		move = next;
		stride = asStride;
		// Between two gaits the feet keep their place in the stride.
		if (!(asStride && fromStride)) time = oldTime = 0;
		ease = oldEase = 1;
	}

	/** Plays a clip in its own time. {@code once}: a short move that holds the stage until it's over. */
	public void play(String next, float speed, boolean once) {
		if (!next.equals(move)) {
			change(next, false);
			busyTicks = once ? length(next) : 0;
		}
		step = speed / 20f;
	}

	/** Plays a walking clip: {@code turns} is how much of a stride this tick covered. */
	public void stride(String next, float turns) {
		if (!next.equals(move)) change(next, true);
		busyTicks = 0;
		step = turns;
	}

	/** Whether {@code clip} is on and not over yet. */
	public boolean busy(String clip) {
		return busyTicks > 0 && move.equals(clip);
	}

	public void tick() {
		oldTime = time;
		oldEase = ease;
		time += step;
		if (busyTicks > 0) busyTicks--;
		ease = Math.max(0, ease - 1 / (20 * EASE));
	}

	/** How long the one-off moves last, in ticks (the clips are in tools/bluevillage). */
	static int length(String clip) {
		return switch (clip) {
			case "death" -> 24;
			case "hurt" -> 10;
			case "pull" -> 16;
			case "board" -> 14;
			case "halt" -> 20;
			case "drive_start" -> 18;
			case "drive_stop" -> 22;
			case "neigh" -> 36;
			case "wave" -> 40;
			case "idle_ring" -> 68;
			case "idle_stretch" -> 60;
			default -> 20;
		};
	}
}
