package com.sparky.lanternring.testview;

/**
 * TESTVIEW: the clock of one test run. A tick of the test happens only on a tick the world really runs, so F7 (which
 * freezes the world) freezes the test on the same tick; {@code /tick step} or {@code /lrtest step} moves both on
 * together. Where the world cannot be frozen (a server), the test has its own pause and step. Plain Java, unit-tested.
 */
public final class TickStepper {
	private final int end;
	private int tick;
	private boolean paused;
	private int pending;

	public TickStepper(int end) {
		if (end < 1) throw new IllegalArgumentException("a test runs at least one tick");
		this.end = end;
	}

	/**
	 * Called once per server tick. Returns true when the test moves on one tick (then {@link #tick()} is the tick to
	 * run, 1-based); false when the world stands still, the test is paused with no step asked for, or it is over.
	 */
	public boolean advance(boolean worldRuns) {
		if (done() || !worldRuns) return false;
		if (paused) {
			if (pending <= 0) return false;
			pending--;
		}
		tick++;
		return true;
	}

	public void pause() {
		paused = true;
	}

	public void resume() {
		paused = false;
		pending = 0;
	}

	/** Pauses and lets {@code n} more ticks run (never past the end). */
	public void step(int n) {
		paused = true;
		pending = Math.max(0, Math.min(pending + Math.max(0, n), end - tick));
	}

	/** Back to tick 0, running. */
	public void restart() {
		tick = 0;
		paused = false;
		pending = 0;
	}

	public int tick() {
		return tick;
	}

	public int end() {
		return end;
	}

	public boolean paused() {
		return paused;
	}

	public int pending() {
		return pending;
	}

	public boolean done() {
		return tick >= end;
	}

	/** "tick 12/40", with "paused" when it is. */
	public String label() {
		return "tick " + tick + "/" + end + (done() ? " (done)" : paused ? " (paused)" : "");
	}
}
