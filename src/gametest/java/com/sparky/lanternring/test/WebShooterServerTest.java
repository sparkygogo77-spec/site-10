package com.sparky.lanternring.test;

import com.sparky.lanternring.body.ArmMap;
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
}
