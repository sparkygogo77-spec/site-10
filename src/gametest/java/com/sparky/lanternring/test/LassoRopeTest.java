package com.sparky.lanternring.test;

import com.sparky.lanternring.Lasso;
import com.sparky.lanternring.LassoRope;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/**
 * 🪢 ROPELASSO on a server with no window: the lantern's lasso string is WEB4's real rope. The rope maths (cast out,
 * hangs slack when still, pulled straight and kept to its length when dragged, a twang when it snaps taut, never gains
 * energy, thrown or set down, wound home), then a real catch: a cow caught by a villager's ring, dragged round in a
 * circle, the rope stepped from the ring to the bubble every tick and kept to its length, then flung and let go.
 */
public class LassoRopeTest {
	private static void near(GameTestHelper h, double got, double want, double tol, String what) {
		h.assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " (want " + want + " ± " + tol + ")");
	}

	@GameTest
	public void ropeCastHangDragTwangLetGo(GameTestHelper h) {
		Vec3 ring = new Vec3(0, 10, 0);
		double radius = 1, hold = 7;
		double rest = LassoRope.lengthFor(hold, radius);
		Vec3 surface = new Vec3(hold - radius, 10, 0);

		// Cast: the first tick says so, the rope flies out and has reached the bubble by CAST_TICKS.
		LassoRope rope = new LassoRope();
		h.assertTrue(rope.hold(ring, surface, rest) == LassoRope.Event.CAST, "the first tick is the cast");
		h.assertTrue(rope.length() < rest * 0.6, "the cast starts short: " + rope.length());
		for (int t = 1; t < LassoRope.CAST_TICKS; t++) rope.hold(ring, surface, rest);
		near(h, rope.length(), rest, 1e-6, "cast reaches the bubble");

		// Held still: it hangs with its slack, its pieces as long as the rope.
		for (int t = 0; t < 80; t++) h.assertTrue(rope.hold(ring, surface, rest) != LassoRope.Event.TAUT, "a still catch never twangs");
		h.assertTrue(rope.sag() > 0.3, "a still catch's rope hangs: sag " + rope.sag());
		near(h, rope.drawnLength(), rest, rest * 0.03, "hanging rope keeps its length");
		h.assertTrue(!rope.taut(), "a still catch's rope is slack");

		// Settling never gains energy (ends still).
		double last = rope.energy();
		for (int t = 0; t < 100; t++) {
			rope.hold(ring, surface, rest);
			double e = rope.energy();
			h.assertTrue(e <= last + 1e-3, "energy grew at tick " + t + ": " + last + " -> " + e);
			last = e;
		}

		// Dragged round fast (a turn a second at the hold distance): under load it pulls straight, twangs once going
		// taut, and is never stretched more than 3 % past its length or more than 3 % short of the gap.
		int twangs = 0;
		double worst = 0;
		for (int t = 0; t < 40; t++) {
			double a = t * Math.PI * 2 / 20;
			Vec3 s = ring.add(new Vec3(Math.cos(a), 0, Math.sin(a)).scale(hold - radius));
			if (rope.hold(ring, s, rest) == LassoRope.Event.TAUT) twangs++;
			worst = Math.max(worst, Math.abs(rope.drawnLength() - rope.length()) / rope.length());
			if (t > 4) h.assertTrue(rope.sag() < 0.15, "dragged rope pulled straight at tick " + t + ": sag " + rope.sag());
		}
		System.out.println(String.format(Locale.ROOT, "[LassoRopeTest] drag: speed %.2f b/t, worst length error %.3f, twangs %d", rope.speed(), worst, twangs));
		h.assertTrue(worst <= 0.03, "dragged rope's length off by " + worst);
		h.assertTrue(twangs == 1, "one twang going taut, got " + twangs);
		h.assertTrue(rope.flare(0) > 0 || rope.taut(), "it flares or stays taut after the twang");

		// Thrown: a fast bubble lets go as thrown; the far end goes no further than the rope, then winds home.
		h.assertTrue(rope.letGo(), "let go at speed " + rope.speed() + " is a throw");
		Vec3 far = ring.add(30, 0, 0);
		rope.retract(ring, far, 0.1);
		h.assertTrue(rope.drawnTip(ring, far, 1, 0.1).distanceTo(ring) <= rope.retractLeft(0.1) + 1e-6, "the rope runs out, it does not stretch to the thrown bubble");
		for (int i = 2; i <= 20; i++) rope.retract(ring, far, i / 20.0);
		h.assertTrue(rope.retractLeft(1) < 1e-6, "wound all the way home: " + rope.retractLeft(1));

		// Set down: a still bubble let go is not a throw.
		LassoRope still = new LassoRope();
		for (int t = 0; t < 20; t++) still.hold(ring, surface, rest);
		h.assertTrue(!still.letGo(), "a still bubble let go is set down, not thrown");
		h.succeed();
	}

	/** A real catch: the server holds a cow on a villager's ring; dragged round, the rope stays its length. */
	@GameTest(maxTicks = 200)
	public void catchDragRelease(GameTestHelper h) {
		Vec3 at = h.absoluteVec(new Vec3(1.5, 61, 1.5));
		Villager holder = h.spawn(EntityTypes.VILLAGER, new Vec3(1.5, 61, 1.5));
		holder.setNoAi(true);
		holder.setNoGravity(true);
		Cow cow = h.spawn(EntityTypes.COW, new Vec3(1.5, 61, 6.5));
		cow.setNoAi(true);
		LassoRope rope = new LassoRope();
		double[] worst = {0};
		int[] tick = {0};
		h.startSequence()
				.thenExecute(() -> {
					if (!Lasso.npcCatch(h.getLevel(), holder, cow)) h.fail("the cow could not be caught");
				})
				// Dragged round the villager in a circle at its hold distance, half a turn a second.
				.thenExecuteFor(60, () -> {
					double[] c = Lasso.npcRope(holder);
					if (c == null) {
						h.fail("the catch was dropped mid-drag");
						return;
					}
					double a = ++tick[0] * Math.PI / 20;
					Vec3 eye = holder.getEyePosition();
					Lasso.npcHold(holder, eye.add(new Vec3(Math.sin(a), 0, Math.cos(a)).scale(c[4])));
					c = Lasso.npcRope(holder);
					Vec3 ring = eye.add(0, -0.4, 0);
					Vec3 surface = LassoRope.surface(ring, new Vec3(c[0], c[1], c[2]), c[3]);
					rope.hold(ring, surface, LassoRope.lengthFor(c[4], c[3]));
					// Measured once the rope has flown out (the cast grows it).
					if (tick[0] > LassoRope.CAST_TICKS) worst[0] = Math.max(worst[0], Math.abs(rope.drawnLength() - rope.length()) / rope.length());
				})
				.thenExecute(() -> {
					System.out.println(String.format(Locale.ROOT, "[LassoRopeTest] caught cow dragged: rope %.2f, worst length error %.3f, speed %.2f",
							rope.length(), worst[0], rope.speed()));
					if (worst[0] > 0.05) h.fail("the dragged rope's length was off by " + worst[0]);
					if (rope.speed() < 0.1) h.fail("the cow did not move with the drag: " + rope.speed());
					Lasso.npcFling(holder, new Vec3(0, 0.6, 1.2));
					if (Lasso.npcRope(holder) != null) h.fail("still held after the fling");
					if (Lasso.flyingCenter(cow) == null) h.fail("the flung cow is not flying");
					if (!rope.letGo()) h.fail("a dragged cow let go is a throw");
				})
				.thenSucceed();
	}
}
