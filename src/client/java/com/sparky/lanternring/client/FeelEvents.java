package com.sparky.lanternring.client;

import com.sparky.lanternring.web.WebState;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hooks for screen feel (WEB3 for 🌬 FEEL, J 6 Dec: "feeling it means fov changes or screen changes like wind streaks
 * or tilting ... screen shaking to feel weight"). The web-shooters say here when they change state and every tick
 * while they are in one; FEEL adds wind, tilt and shake by listening, without touching the web code.
 * Add one with {@link #add}; every method has a do-nothing default.
 */
public interface FeelEvents {
	/** Line {@code hand} (0 = main, 1 = off) went from {@code from} to {@code to}. */
	default void webHand(int hand, WebState from, WebState to) {
	}

	/** The state leading the view and sounds changed (the furthest along of the two hands). */
	default void webLead(WebState from, WebState to) {
	}

	/** Every client tick: the leading state, the slingshot's tension (0..1) and the speed's rush (0..1). */
	default void webTick(WebState lead, double tension, float rush) {
	}

	/** The listeners (FEEL's and tests'). */
	List<FeelEvents> LISTENERS = new CopyOnWriteArrayList<>();

	static void add(FeelEvents listener) {
		LISTENERS.add(listener);
	}

	static void remove(FeelEvents listener) {
		LISTENERS.remove(listener);
	}
}
