package com.sparky.lanternring.test;

import com.sparky.lanternring.testview.TestScript;
import com.sparky.lanternring.testview.TickStepper;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * TESTVIEW: the script reader and the tick stepper with no game (plain {@code main}; needs only the two classes and
 * Gson). Run: javac then java with {@code -cp <classes>;<gson.jar>} and the folder of livetests as the first argument.
 */
public final class TestViewUnitTest {
	private static int checks, failed;

	private static void ok(boolean c, String what) {
		checks++;
		if (!c) {
			failed++;
			System.out.println("FAIL " + what);
		}
	}

	private static void throwsSaying(String json, String words) {
		try {
			TestScript.parse("bad", json);
			ok(false, "should refuse: " + json);
		} catch (IllegalArgumentException e) {
			ok(e.getMessage().contains(words), "refusal says '" + words + "': " + e.getMessage());
		}
	}

	public static void main(String[] args) throws Exception {
		// The reader: the three real files.
		Path dir = Path.of(args.length > 0 ? args[0] : "src/main/resources/data/lanternring/livetests");
		TestScript slide = TestScript.parse("slide_stairs", Files.readString(dir.resolve("slide_stairs.json")));
		ok(slide.ticks == 40 && slide.scene.size() == 6, "slide: 40 ticks, 6 boxes");
		ok(slide.standIn[1] == 6.05 && slide.yaw == -90, "slide: stand-in on the top step facing +x");
		ok(slide.stepsAt(1).isEmpty() && slide.stepsAt(2).size() == 1 && slide.stepsAt(40).get(0).does().equals("slide"), "slide: slides from tick 2 to 40");
		ok(slide.stepsAt(2).get(0).num("speed", 0) == 0.286, "slide: speed read as a number");
		ok(slide.checksAt(TestScript.END).size() == 3 && slide.checksAt(5).isEmpty(), "slide: three end checks");
		ok(slide.size()[0] == 10 && slide.size()[2] == 7, "slide: size from the boxes " + slide.size()[0] + "x" + slide.size()[2]);
		ok(slide.camera != null && slide.camera.at()[2] == -5, "slide: camera read");

		TestScript web = TestScript.parse("web_swing_cow", Files.readString(dir.resolve("web_swing_cow.json")));
		ok(web.hold.equals("lanternring:web_shooter") && web.mobs.size() == 1 && web.mob("cow") != null, "web: holds a shooter, one cow");
		ok(web.stepsAt(1).get(0).does().equals("grab") && web.stepsAt(1).get(0).mob().equals("cow"), "web: grabs the cow on tick 1");
		ok(web.stepsAt(22).get(0).num("yaw", 0) == 25 && web.stepsAt(28).get(0).does().equals("let_go"), "web: swings 22-27, lets go at 28");
		ok(web.checksAt(21).size() == 2 && web.checksAt(28).size() == 2, "web: checks at 21 and 28");

		TestScript mob = TestScript.parse("egg_mob_walk", Files.readString(dir.resolve("egg_mob_walk.json")));
		ok(mob.mob("cat").egg() && mob.stepsAt(5).get(0).to3()[2] == 6.5, "mob: from its egg, walks to 6.5");

		// The reader refuses bad files in plain words.
		throwsSaying("[1]", "not a JSON object");
		throwsSaying("{}", "\"ticks\" is missing");
		throwsSaying("{\"ticks\": 0}", "1 to 2400");
		throwsSaying("{\"ticks\": 5, \"steps\": [{\"do\": \"fly\"}]}", "unknown step \"fly\"");
		throwsSaying("{\"ticks\": 5, \"steps\": [{\"do\": \"wait\", \"from\": 3, \"to\": 9}]}", "outside 1..5");
		throwsSaying("{\"ticks\": 5, \"steps\": [{\"do\": \"grab\", \"mob\": \"cow\"}]}", "not in \"mobs\"");
		throwsSaying("{\"ticks\": 5, \"checks\": [{\"what\": \"looks_good\"}]}", "unknown check");
		throwsSaying("{\"ticks\": 5, \"scene\": [{\"from\": [0, 0], \"block\": \"stone\"}]}", "has 2 numbers");
		throwsSaying("{\"ticks\": 5, \"mobs\": [{\"name\": \"a\", \"id\": \"x:y\", \"at\": [0,0,0]}, {\"name\": \"a\", \"id\": \"x:y\", \"at\": [0,0,0]}]}", "two mobs");
		throwsSaying("{\"ticks\": 5, \"mobs\": [{\"name\": \"m\", \"id\": \"x:y\", \"at\": [0,0,0]}], \"steps\": [{\"do\": \"mob_walk\", \"mob\": \"m\"}]}", "needs a \"target\"");

		// The stepper: ticks only when the world runs, pauses, steps, stops at the end.
		TickStepper c = new TickStepper(5);
		ok(c.advance(true) && c.tick() == 1, "runs tick 1");
		ok(!c.advance(false) && c.tick() == 1, "a frozen world (F7) stops the test on the same tick");
		ok(c.advance(true) && c.tick() == 2, "thawed, it goes on");
		c.pause();
		ok(!c.advance(true) && !c.advance(true) && c.tick() == 2, "paused: no ticks while the world runs");
		c.step(1);
		ok(c.advance(true) && c.tick() == 3 && !c.advance(true), "step 1 = exactly one tick");
		c.step(10);
		ok(c.pending() == 2, "a step never goes past the end (" + c.pending() + ")");
		ok(!c.advance(false) && c.pending() == 2, "a frozen world keeps the steps asked for");
		ok(c.advance(true) && c.advance(true) && c.done() && !c.advance(true) && c.tick() == 5, "ends on the last tick");
		ok(c.label().equals("tick 5/5 (done)"), "label " + c.label());
		c.restart();
		ok(c.tick() == 0 && !c.paused() && !c.done() && c.advance(true), "restart runs from tick 1 again");
		c.pause();
		c.step(2);
		c.resume();
		ok(c.pending() == 0 && c.advance(true) && c.advance(true) && c.advance(true), "resume runs freely");
		try {
			new TickStepper(0);
			ok(false, "a 0-tick test is refused");
		} catch (IllegalArgumentException e) {
			ok(true, "");
		}

		System.out.println(checks + " checks, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}
