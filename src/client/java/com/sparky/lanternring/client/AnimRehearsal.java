package com.sparky.lanternring.client;

import com.sparky.lanternring.LanternCharge;
import com.sparky.lanternring.animmap.AnimMoves;
import com.sparky.lanternring.web.WebState;
import net.minecraft.util.Mth;

/**
 * GAMEANIMMAP2: a map step playing its real move on the local player for the step's ticks. The charge poses
 * ({@link ChargeMotion#local}, {@link TakePoses}) read a stand-in charge clock from here instead of a held right-click,
 * and {@link WebFeel} reads the step's {@link WebState} instead of the lines' own. The clock is the queue's
 * (TESTVIEW's TickStepper, so F7 freezes it) or, for one step clicked in the map, its own, counted only while the
 * world runs.
 */
public final class AnimRehearsal {
	private static AnimMoves.Move move = AnimMoves.Move.NONE;
	private static int len = 1, tick;
	private static boolean byQueue;

	private AnimRehearsal() {
	}

	/** Starts {@code m} for {@code ticks}; {@code queue}: the queue's clock drives it ({@link #at}). */
	static void start(AnimMoves.Move m, int ticks, boolean queue) {
		move = m == null ? AnimMoves.Move.NONE : m;
		len = Math.max(1, ticks);
		tick = 0;
		byQueue = queue;
	}

	/** The queue's tick inside its playing item. */
	static void at(int t) {
		tick = t;
	}

	static void stop() {
		move = AnimMoves.Move.NONE;
		tick = 0;
	}

	static boolean byQueue() {
		return byQueue && move.plays();
	}

	/** One client tick: a clicked step counts itself while the world runs and ends on its last tick. */
	static void tick(boolean worldRuns) {
		if (byQueue || !move.plays() || !worldRuns) return;
		if (++tick > len) stop();
	}

	public static AnimMoves.Move move() {
		return move;
	}

	/** How far through the step, 0..1. */
	public static float progress(float partial) {
		return Mth.clamp((tick + partial) / len, 0f, 1f);
	}

	// ---- the charge

	static boolean charging() {
		return move.kind() == AnimMoves.Kind.CHARGE;
	}

	static boolean releasing() {
		return charging() && move.phase() == AnimMoves.Phase.OUT;
	}

	/**
	 * Stand-in ticks since the charging right-click: the lift runs up to the ring meeting the port, the loop through
	 * the fill (the slow hold-up eased in, slow first), -1 when no charge step plays (or it is letting go).
	 */
	static float chargeTicks(float partial) {
		if (!charging() || releasing()) return -1f;
		float f = progress(partial);
		int seat = LanternCharge.hold() + LanternCharge.reach(), done = LanternCharge.done();
		if (move.phase() == AnimMoves.Phase.IN) return seat * f;
		if (move.what().equals("SLOW")) f = f * f;
		return seat + (done - seat) * f;
	}

	/**
	 * GAMEANIMMAP3: ticks into the whole-body take's own timeline: a pump or cradle loop plays the take from its first
	 * frame over the step (not from the charge's middle, where the charge clock above stands when the loop starts).
	 */
	static float takeTicks(float partial) {
		return AnimMoves.takeClock(progress(partial), LanternCharge.done());
	}

	/** How much of the take is on him: eased in from the step's start, so the charge-in arms blend into it. */
	static float takeBlend(float partial) {
		return AnimMoves.blendIn(tick + partial);
	}

	// ---- the constructs (GAMEANIMMAP3: their own poses)

	static boolean wall() {
		return AnimMoves.wall(move);
	}

	static boolean shield() {
		return AnimMoves.shield(move);
	}

	// ---- a mob's step (GAMEANIMMAP3)

	private static int mobId = -1;

	/** The mob the playing step moves (its entity id), or -1. */
	public static int mob() {
		return move.kind() == AnimMoves.Kind.MOB ? mobId : -1;
	}

	static void mob(int id) {
		mobId = id;
	}

	/** The whole-body take a charge loop plays (L1c or K3c), or null for the arm-only ones. */
	static ChargeTakes.Take take() {
		if (!charging() || move.phase() != AnimMoves.Phase.LOOP) return null;
		return switch (move.what()) {
			case "L1C" -> ChargeTakes.Take.L1C;
			case "K3C" -> ChargeTakes.Take.K3C;
			default -> null;
		};
	}

	// ---- the web-shooters

	/** The web state the step sets on both hands, or null. */
	static WebState web() {
		if (move.kind() != AnimMoves.Kind.WEB) return null;
		try {
			return WebState.valueOf(move.what());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** A stand-in slingshot tension: pulling builds to just short of armed over the step, armed builds on to full. */
	static double webTension() {
		WebState s = web();
		if (s == WebState.PULLING) return WebState.ARMED_AT * 0.98 * progress(0f);
		if (s == WebState.ARMED) return WebState.ARMED_AT + (1 - WebState.ARMED_AT) * progress(0f);
		return 0;
	}
}
