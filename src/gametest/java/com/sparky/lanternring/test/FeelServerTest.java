package com.sparky.lanternring.test;

import com.sparky.lanternring.feel.FeelMath;
import com.sparky.lanternring.feel.FeelTable;
import com.sparky.lanternring.mob.ModMobs;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;

/**
 * 🌬 FEEL on a server with no window (J: no game windows per change): the feel.json table, the event envelope,
 * landings by height, tall creatures' footfalls by distance and weight, the wind streaks' speed line and the water's
 * half-block pieces.
 */
public class FeelServerTest {
	private static void near(GameTestHelper h, double got, double want, double tol, String what) {
		h.assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " (want " + want + ")");
	}

	/** Every event the mod posts has a line in feel.json, snappy (under 3 s) and inside the view limits. */
	@GameTest
	public void tableCoversEveryEvent(GameTestHelper h) {
		FeelTable t = FeelTable.builtIn();
		h.assertTrue(t.size() > 0, "feel.json read from the jar");
		float fovMin = t.num("limits.fov_min", 0) - 1f, fovMax = t.num("limits.fov_max", 0) - 1f;
		h.assertTrue(fovMin < 0 && fovMax > 0, "fov limits read: " + fovMin + " " + fovMax);
		for (String kind : FeelTable.KINDS) {
			FeelTable.Response r = t.event(kind);
			h.assertTrue(r != null, "feel.json has a line for " + kind);
			h.assertTrue(r.life() > 0 && r.life() <= 60, kind + " lasts " + r.life() + " ticks (want 1-60)");
			h.assertTrue(r.fov() >= fovMin && r.fov() <= fovMax, kind + " fov " + r.fov() + " inside the limits");
			h.assertTrue(Math.abs(r.pitch()) <= 12 && Math.abs(r.roll()) <= 12, kind + " tilt under 12 degrees");
			h.assertTrue(r.shake() >= 0 && r.shake() <= t.num("limits.shake_max", 4), kind + " shake in range");
			boolean felt = r.fov() != 0 || r.pitch() != 0 || r.roll() != 0 || r.shake() != 0 || r.streak() != 0;
			h.assertTrue(felt, kind + " does something to the view");
		}
		// The slide's tilt moved onto the system with Pass 444's numbers.
		near(h, t.num("slide.roll", 0), 6, 1e-6, "slide roll");
		near(h, t.num("slide.steer_roll", 0), 90, 1e-6, "slide steer roll");
		near(h, t.num("slide.fov", 0), 0.08, 1e-6, "slide fov");
		near(h, t.num("slide.drop", 0), 0.35, 1e-6, "slide dip");
		near(h, t.num("no.such.path", 7), 7, 1e-6, "missing numbers fall back");
		h.succeed();
	}

	/** An event eases in, holds, eases out to nothing: no snaps, never past 1. */
	@GameTest
	public void envelopeEasesInAndOut(GameTestHelper h) {
		near(h, FeelMath.envelope(-1, 2, 3, 8), 0, 1e-6, "before it starts");
		near(h, FeelMath.envelope(0, 2, 3, 8), 0, 1e-6, "starts at nothing");
		near(h, FeelMath.envelope(1, 2, 3, 8), 0.5, 1e-6, "half way in");
		near(h, FeelMath.envelope(2, 2, 3, 8), 1, 1e-6, "full at the end of the rise");
		near(h, FeelMath.envelope(4, 2, 3, 8), 1, 1e-6, "holds");
		near(h, FeelMath.envelope(9, 2, 3, 8), 0.5, 1e-6, "half way out");
		near(h, FeelMath.envelope(13, 2, 3, 8), 0, 1e-6, "gone at the end");
		near(h, FeelMath.life(2, 3, 8), 13, 1e-6, "life");
		float last = 0, maxStep = 0;
		for (int i = 0; i <= 130; i++) {
			float v = FeelMath.envelope(i / 10f, 2, 3, 8);
			h.assertTrue(v >= 0 && v <= 1, "inside 0-1 at " + i / 10f);
			maxStep = Math.max(maxStep, Math.abs(v - last));
			last = v;
		}
		h.assertTrue(maxStep < 0.1f, "no snap: biggest step " + maxStep + " per 0.1 tick");
		for (int i = 0; i < 400; i++) {
			float s = FeelMath.shake(i * 0.37f, i % 3 + 1);
			h.assertTrue(s >= -1 && s <= 1, "shake stays in -1..1");
		}
		h.succeed();
	}

	/** Landings are felt by height: nothing for a hop, full from a big fall, always growing between. */
	@GameTest
	public void landingByHeight(GameTestHelper h) {
		FeelTable t = FeelTable.builtIn();
		float min = t.num("land.min_blocks", -1), full = t.num("land.full_blocks", -1);
		h.assertTrue(min >= 1 && full > min, "land range read: " + min + " to " + full);
		near(h, FeelMath.fall(1.25f, min, full), 0, 1e-6, "a jump's landing is not shaken");
		near(h, FeelMath.fall(full + 5, min, full), 1, 1e-6, "a big fall is full");
		float last = -1;
		for (float b = min; b <= full; b += 0.5f) {
			float s = FeelMath.fall(b, min, full);
			h.assertTrue(s >= last, "grows with the height at " + b);
			last = s;
		}
		h.assertTrue(FeelMath.fall(8, min, full) > 0.05f, "an 8 block fall is felt");
		h.succeed();
	}

	/** Tall creatures' footfalls: stronger closer and heavier, nothing past the radius or under the height line. */
	@GameTest
	public void footfallByDistanceAndWeight(GameTestHelper h) {
		FeelTable t = FeelTable.builtIn();
		float minH = t.num("footfall.min_height", -1), fullH = t.num("footfall.full_height", -1);
		double radius = t.num("footfall.radius", -1);
		h.assertTrue(minH > 2 && fullH > minH && radius > 8, "footfall numbers read");
		float mammoth = ModMobs.MAMMOTH.getDimensions().height();
		h.assertTrue(mammoth >= minH, "the mammoth (" + mammoth + " tall) is over the line");
		h.assertTrue(EntityTypes.ZOMBIE.getDimensions().height() < minH, "a zombie is not");
		h.assertTrue(EntityTypes.PLAYER.getDimensions().height() < minH, "a player is not");
		h.assertTrue(EntityTypes.IRON_GOLEM.getDimensions().height() >= minH, "an iron golem is");
		float close = FeelMath.footfall(3, radius, mammoth, minH, fullH);
		float mid = FeelMath.footfall(12, radius, mammoth, minH, fullH);
		float far = FeelMath.footfall(radius - 1, radius, mammoth, minH, fullH);
		h.assertTrue(close > mid && mid > far && far > 0, "falls off with distance: " + close + " " + mid + " " + far);
		near(h, FeelMath.footfall(radius, radius, mammoth, minH, fullH), 0, 1e-6, "nothing at the radius");
		near(h, FeelMath.footfall(2, radius, 1.95f, minH, fullH), 0, 1e-6, "a zombie's step shakes nothing");
		float golem = FeelMath.footfall(6, radius, EntityTypes.IRON_GOLEM.getDimensions().height(), minH, fullH);
		float big = FeelMath.footfall(6, radius, mammoth, minH, fullH);
		h.assertTrue(big > golem && golem > 0, "heavier shakes harder: mammoth " + big + " golem " + golem);
		h.assertTrue(FeelMath.footfall(0, radius, 20, minH, fullH) <= 1f + 1e-6, "never past full");
		h.succeed();
	}

	/** Wind streaks start above the sprint and fill in by flight speed; water pieces never under half a block. */
	@GameTest
	public void streaksAndWaterPieces(GameTestHelper h) {
		FeelTable t = FeelTable.builtIn();
		float start = t.num("streaks.start", -1), full = t.num("streaks.full", -1);
		near(h, FeelMath.streaks(5.6f, start, full), 0, 1e-6, "a sprint (5.6 b/s) has no streaks");
		h.assertTrue(FeelMath.streaks(12f, start, full) > 0, "a fast slide or fling has some");
		near(h, FeelMath.streaks(40f, start, full), 1, 1e-6, "flight has all");
		for (double s : new double[] {0, 0.1, 0.24, 0.3, 0.74, 0.76, 1.0, 1.3, 2.6}) {
			float p = FeelMath.halfBlock(s);
			h.assertTrue(p >= 0.5f, "piece " + s + " -> " + p + " is at least half a block");
			near(h, p * 2, Math.round(p * 2), 1e-6, "piece " + s + " is whole half blocks");
		}
		near(h, FeelMath.snapHalf(3.74), 3.5, 1e-9, "snaps to the half-block grid");
		near(h, FeelMath.snapHalf(-0.2), -0.5, 1e-9, "snaps down below zero too");
		h.assertTrue(t.num("water.alpha", 1) <= 0.4f, "water is quiet (alpha " + t.num("water.alpha", 1) + ")");
		h.succeed();
	}
}
