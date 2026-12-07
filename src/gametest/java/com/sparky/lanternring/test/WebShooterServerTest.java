package com.sparky.lanternring.test;

import com.sparky.lanternring.body.ArmMap;
import com.sparky.lanternring.web.RopeSim;
import com.sparky.lanternring.web.WebGrab;
import com.sparky.lanternring.web.WebRope;
import com.sparky.lanternring.web.WebState;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * WEB3 on a server with no window (J: no game windows per change): the arm map for wide and slim arms, the wrist's
 * turn as a function of the slingshot's tension, an animation for every web state, the fling's distance, the
 * weight's tug and Shift-click in the air.
 */
public class WebShooterServerTest {
	private static void near(GameTestHelper h, double got, double want, double tol, String what) {
		h.assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " (want " + want + ")");
	}

	/** Line 2: the ring and the shooter sit on the arm as mapped, for wide and slim, right and left. */
	@GameTest
	public void armMapAnchors(GameTestHelper h) {
		near(h, ArmMap.width(false), 4, 1e-6, "wide arm width");
		near(h, ArmMap.width(true), 3, 1e-6, "slim arm width");
		for (boolean slim : new boolean[] {false, true}) {
			float[] arm = ArmMap.box(slim, false);
			// The ring where it always was: (slim ? -2 : -3) + inset, on the fist face.
			Vector3f ring = ArmMap.ring(slim, false, 1f);
			near(h, ring.x, (slim ? -2 : -3) + 1, 1e-6, "ring x (slim " + slim + ")");
			near(h, ring.y, 10, 1e-6, "ring on the fist face");
			h.assertTrue(ring.x > arm[0] && ring.x < arm[3], "ring over the fist");
			near(h, ArmMap.fistMiddle(slim), slim ? -0.5 : -1, 1e-6, "fist middle");
			float[] cuff = ArmMap.cuff(slim, false);
			h.assertTrue(cuff[0] < arm[0] && cuff[3] > arm[3] && cuff[2] < arm[2] && cuff[5] > arm[5], "the band stands off the arm all round");
			h.assertTrue(cuff[1] > 4 && cuff[4] < ArmMap.FIST, "the band is on the wrist, short of the fist");
			Vector3f noz = ArmMap.nozzle(slim, false);
			h.assertTrue(noz.x > arm[3] && noz.y > cuff[4] && noz.y < ArmMap.FIST, "the nozzle on the palm side, toward the fist");
			// Left arms are the mirror.
			float[] left = ArmMap.box(slim, true);
			near(h, left[0], -arm[3], 1e-6, "left arm mirrored");
			near(h, ArmMap.ring(slim, true, 1f).x, -ring.x, 1e-6, "left ring mirrored");
			near(h, ArmMap.nozzle(slim, true).x, -noz.x, 1e-6, "left nozzle mirrored");
		}
		h.succeed();
	}

	/** Line 3: palm up on the shot, turning in with the pull to nearly palm down, driven by the tension. */
	@GameTest
	public void wristTurnsWithTension(GameTestHelper h) {
		near(h, WebState.FIRED.roll(0), 0, 1e-6, "the shot leaves palm up");
		near(h, WebState.pullRoll(0), 60, 1e-6, "pulling starts with a turn in");
		near(h, WebState.pullRoll(0.5), 110, 1e-6, "half pulled: past palm in");
		near(h, WebState.pullRoll(1), 160, 1e-6, "full pull: nearly palm down, still in");
		double last = -1;
		for (int i = 0; i <= 20; i++) {
			double r = WebState.pullRoll(i / 20.0);
			h.assertTrue(r >= last, "the turn only grows with the pull");
			last = r;
		}
		h.assertTrue(WebState.pull(0.5) == WebState.PULLING && WebState.pull(0.9) == WebState.ARMED, "armed near full");
		h.succeed();
	}

	/** Lines 4-5: every state has its arm animation, its easing in and out, its view and a real sound. */
	@GameTest
	public void everyStateAnimated(GameTestHelper h) {
		for (WebState s : WebState.values()) {
			h.assertTrue(!s.label.isBlank() && !s.arm.isBlank() && !s.view.isBlank(), s + " has words for the table");
			h.assertTrue(s.enter >= 1 && s.leave >= 1, s + " eases in and out (no snap)");
			for (double t : new double[] {0, 0.5, 1}) {
				double r = s.roll(t);
				h.assertTrue(r >= 0 && r <= 180, s + " roll in range: " + r);
				double f = s.fov(t, 1);
				h.assertTrue(f >= 0.9 && f <= 1.12, s + " view in range: " + f);
			}
			if (s.sound != null) h.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(Identifier.parse(s.sound)), s + " sound " + s.sound + " exists");
		}
		near(h, WebState.ARMED.fov(1, 0), WebState.PULL_FOV, 1e-6, "full pull narrows the view");
		near(h, WebState.LAUNCHED.fov(0, 0), 1, 1e-6, "the launch snaps the view back");
		h.succeed();
	}

	/** Line 6: the fling distance (WEBSHOOTER2 read 45 instead of 82 and fixed it, never re-run): wall 9 high, 12 away. */
	@GameTest
	public void flingDistance(GameTestHelper h) {
		Vec3 feet = Vec3.ZERO;
		Vec3 anchor = new Vec3(12, 6, 0);
		for (int lines = 1; lines <= 2; lines++) {
			for (double tension : new double[] {0.15, 0.5, 0.93}) {
				double clear = WebRope.flingClear(9, anchor.y, tension, lines);
				double past = WebRope.flingPast(tension, lines);
				Vec3 go = WebRope.slingshot(feet, anchor, clear, past);
				double[] f = WebRope.flyFling(go, 12);
				double landedPast = f[0] - 12;
				String at = " (tension " + tension + ", " + lines + " line(s))";
				h.assertTrue(landedPast >= 45, "comes down 45+ past the wall: " + landedPast + at);
				h.assertTrue(Math.abs(landedPast - past) <= Math.max(4, past * 0.1) || landedPast > past,
						"comes down near the plan " + past + ": " + landedPast + at);
				h.assertTrue(f[2] >= 9.5, "over the wall top at the wall: " + f[2] + at);
			}
		}
		// J's test 10: one line at 0.93 should land about 82 past.
		Vec3 go = WebRope.slingshot(feet, anchor, WebRope.flingClear(9, 6, 0.93, 1), WebRope.flingPast(0.93, 1));
		double landed = WebRope.flyFling(go, 12)[0] - 12;
		h.assertTrue(landed >= 74, "test 10's fling lands about 82 past, not 45: " + landed);
		h.succeed();
	}

	/** Line 6: the held thing's weight tugs your body, more the heavier; Shift-click globs on the ground, shoots a line in the air. */
	@GameTest
	public void weightTugAndAirShift(GameTestHelper h) {
		Vec3 to = new Vec3(6, 0, 0), still = Vec3.ZERO;
		double chicken = WebGrab.tug(0.4 * 0.4 * 0.7, to, still).length();
		double ravager = WebGrab.tug(1.95 * 1.95 * 2.2, to, still).length();
		h.assertTrue(ravager > chicken * 3, "a ravager tugs far harder than a chicken: " + ravager + " vs " + chicken);
		h.assertTrue(WebGrab.tug(5, new Vec3(2, 0, 0), still).length() < 1e-9, "no tug inside the hold length");
		h.assertTrue(WebGrab.tug(20, new Vec3(40, 0, 0), new Vec3(3, 0, 0)).length() <= WebGrab.TUG_MOST + 1e-9, "the tug has a most");
		h.assertTrue(WebGrab.shiftGlobs(true, false, false), "Shift-click on the ground globs");
		h.assertTrue(!WebGrab.shiftGlobs(false, false, false), "Shift-click in the air shoots a new line");
		h.succeed();
	}

	/** WEB4 line 9: a slack rope sags, a loaded one is straight and its length within 2 %, and left alone it only loses energy. */
	@GameTest
	public void ropeSagsTautAndSettles(GameTestHelper h) {
		Vec3 a = new Vec3(0, 10, 0), b = new Vec3(6, 10, 0);
		// Slack: 8 blocks of rope between ends 6 apart hangs well below the line.
		RopeSim slack = new RopeSim();
		for (int t = 0; t < 120; t++) slack.step(a, b, 8);
		h.assertTrue(slack.sag() > 1, "slack rope sags: " + slack.sag());
		near(h, slack.drawnLength(), 8, 8 * 0.02, "slack rope keeps its length");
		// Taut: as long as its ends are apart, it is straight and no longer than 2 % over.
		RopeSim taut = new RopeSim();
		for (int t = 0; t < 60; t++) taut.step(a, b, 6);
		h.assertTrue(taut.sag() < 0.05, "taut rope is straight: sag " + taut.sag());
		near(h, taut.drawnLength(), 6, 6 * 0.02, "taut rope length");
		// Energy: released from straight with slack, ends still, it never gains energy (beyond rounding).
		RopeSim free = new RopeSim();
		free.step(a, b, 9);
		double first = free.energy(), last = first;
		for (int t = 0; t < 200; t++) {
			free.step(a, b, 9);
			double e = free.energy();
			h.assertTrue(e <= last + 1e-3, "energy grew at tick " + t + ": " + last + " -> " + e);
			last = e;
		}
		h.assertTrue(last < first - 0.1, "it settles, losing energy: " + first + " -> " + last);
		// The swing and whip: an end swept fast round a slack rope leaves the middle behind, then it catches up.
		RopeSim whip = new RopeSim();
		for (int t = 0; t < 40; t++) whip.step(a, b, 7);
		Vec3 mid0 = whip.point(RopeSim.SEGMENTS / 2, 1);
		whip.step(a, new Vec3(0, 10, 6), 7);
		Vec3 mid1 = whip.point(RopeSim.SEGMENTS / 2, 1);
		h.assertTrue(mid1.distanceTo(mid0) < 3, "the middle lags the swept end: moved " + mid1.distanceTo(mid0));
		for (int t = 0; t < 40; t++) whip.step(a, new Vec3(0, 10, 6), 7);
		Vec3 mid2 = whip.point(RopeSim.SEGMENTS / 2, 1);
		h.assertTrue(mid2.z > 1.5, "then swings round after it: z " + mid2.z);
		// Between ticks: drawn half way from last tick to this one.
		Vec3 half = whip.point(3, 0.5), lo = whip.point(3, 0), hi = whip.point(3, 1);
		near(h, half.distanceTo(lo.lerp(hi, 0.5)), 0, 1e-9, "drawn between ticks");
		h.succeed();
	}
}
