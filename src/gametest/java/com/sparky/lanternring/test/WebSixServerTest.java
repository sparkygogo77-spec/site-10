package com.sparky.lanternring.test;

import com.sparky.lanternring.web.WebPosePlayer;
import com.sparky.lanternring.web.WebPoses;
import com.sparky.lanternring.web.WebState;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * WEB6 on a server with no window: WEBPOSES' takes played on the body by web state (WebPosePlayer, the part of the
 * player WebShooterPoses lays on the model): each state starts its take from the first tick and eases it in, holds
 * the last tick while the state lasts, keeps the clock from pulling to armed, and fades out when the lines end.
 */
public class WebSixServerTest {
	private static void near(GameTestHelper h, double got, double want, double tol, String what) {
		h.assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " (want " + want + ")");
	}

	private static float[] at(WebPoses.Take t, int tick, int part) {
		return t.parts()[tick][part];
	}

	/** Every state with a move plays its own packed take, eased in, held at its end, and gone after its leave. */
	@GameTest(maxTicks = 20)
	public void posesPlayOnTheBody(GameTestHelper h) {
		for (WebState s : WebState.values()) {
			WebPosePlayer p = new WebPosePlayer();
			p.tick(WebState.IDLE);
			h.assertTrue(p.pose(1f) == null, "idle puts no take on the body");
			p.tick(s);
			if (s.poseTake() == null) {
				h.assertTrue(p.code() == null && p.pose(1f) == null, s + " has no move but a take played");
				continue;
			}
			WebPoses.Take t = WebPoses.forState(s);
			h.assertTrue(t != null, s + "'s take " + s.poseTake() + " is not packed");
			h.assertTrue(s.poseTake().equals(p.code()), s + " plays " + p.code());
			near(h, p.age(), 0, 0, s + " starts at its take's first tick");
			// Eased in over the state's enter ticks, never a snap.
			near(h, p.weight(1f), Math.min(1f, 1f / s.enter), 1e-5, s + " weight after one tick");
			near(h, p.weight(0f), 0, 1e-5, s + " weight before its first tick");
			for (int i = 1; i < s.enter; i++) p.tick(s);
			near(h, p.weight(1f), 1, 1e-5, s + " fully on after " + s.enter + " ticks");
			// Between ticks it reads between the take's frames.
			int age = p.age();
			p.tick(s);
			float[] mid = p.pose(0.5f)[WebPosePlayer.BODY];
			for (int k = 0; k < 6; k++)
				near(h, mid[k], (at(t, age, WebPosePlayer.BODY)[k] + at(t, age + 1, WebPosePlayer.BODY)[k]) / 2, 1e-4, s + " body half way between ticks " + age + " and " + (age + 1));
			// Held at the take's last tick however long the state lasts.
			for (int i = 0; i < t.ticks() + 40; i++) p.tick(s);
			near(h, p.age(), t.ticks() - 1, 0, s + " holds its last tick");
			float[] end = p.pose(1f)[WebPosePlayer.HEAD];
			for (int k = 0; k < 6; k++) near(h, end[k], at(t, t.ticks() - 1, WebPosePlayer.HEAD)[k], 1e-5, s + " held head");
			// The lines end: it fades from where it stood and is gone after the state's leave.
			p.tick(WebState.IDLE);
			h.assertTrue(p.weight(1f) > 0f && p.weight(1f) < 1f, s + " fading, weight " + p.weight(1f));
			// The longest leave of the states sharing its take (pulled and armed share the slingshot's).
			int leave = 1;
			for (WebState o : WebState.values()) if (s.poseTake().equals(o.poseTake())) leave = Math.max(leave, o.leave);
			for (int i = 0; i < leave + 1; i++) p.tick(WebState.IDLE);
			h.assertTrue(p.pose(1f) == null && p.weight(1f) == 0f, s + " still on the body " + leave + " ticks after the lines ended");
		}
		h.succeed();
	}

	/** Pulled then armed (the same slingshot take) keeps its clock; a new move starts its own take under the old one. */
	@GameTest(maxTicks = 20)
	public void slingshotKeepsItsClock(GameTestHelper h) {
		WebPosePlayer p = new WebPosePlayer();
		for (int i = 0; i < 10; i++) p.tick(WebState.PULLING);
		int age = p.age();
		p.tick(WebState.ARMED);
		near(h, p.age(), age + 1, 0, "armed carries on the pull's take");
		h.assertTrue(p.started == 1, "takes started " + p.started);
		// Let go: the boost starts from its first tick, blended in under the slingshot fading out.
		p.tick(WebState.LAUNCHED);
		h.assertTrue("B1".equals(p.code()) && p.age() == 0 && p.started == 2, "launched plays " + p.code() + " at " + p.age());
		WebPoses.Take sling = WebPoses.forState(WebState.ARMED), boost = WebPoses.forState(WebState.LAUNCHED);
		float got = p.pose(1f)[WebPosePlayer.BODY][4], s = sling.parts()[age + 1][WebPosePlayer.BODY][4], b = boost.parts()[0][WebPosePlayer.BODY][4];
		h.assertTrue(got >= Math.min(s, b) - 1e-4 && got <= Math.max(s, b) + 1e-4 && Math.abs(got - b) > 1e-4, "the body is between the sling (" + s + ") and the boost (" + b + "): " + got);
		h.succeed();
	}
}
