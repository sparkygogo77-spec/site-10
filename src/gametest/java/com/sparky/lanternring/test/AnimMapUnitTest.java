package com.sparky.lanternring.test;

import com.sparky.lanternring.animmap.AnimMap;
import com.sparky.lanternring.animmap.AnimMoves;
import com.sparky.lanternring.animmap.AnimQueue;
import com.sparky.lanternring.web.WebState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * GAMEANIMMAP: the map reader (on the two real files the Builder writes) and the queue (with TESTVIEW's tick stepper)
 * with no game. Run: javac then java with {@code -cp <classes>;<gson.jar>} and the animmap folder as the first argument.
 */
public final class AnimMapUnitTest {
	private static int checks, failed;

	private static void ok(boolean c, String what) {
		checks++;
		if (!c) {
			failed++;
			System.out.println("FAIL " + what);
		}
	}

	private static void refuses(String json, String words) {
		try {
			AnimMap.parse("bad.animmap.json", json);
			ok(false, "should refuse: " + json);
		} catch (IllegalArgumentException e) {
			ok(e.getMessage().contains(words), "refusal says '" + words + "': " + e.getMessage());
		}
	}

	public static void main(String[] args) throws Exception {
		Path dir = Path.of(args.length > 0 ? args[0] : "src/main/resources/assets/lanternring/animmap");
		AnimMap ring = AnimMap.parse("green-ring", Files.readString(dir.resolve("green-ring.animmap.json")));
		AnimMap web = AnimMap.parse("webshooters", Files.readString(dir.resolve("webshooters.animmap.json")));

		// The reader: universal first, the model's own after, chains, variants, sounds, links.
		ok(ring.id.equals("green-ring") && ring.partner.equals("dark-lantern") && ring.fp, "ring: id, partner, first person");
		ok(ring.anims.size() == 6 && ring.firstOwn() == 4, "ring: 4 universal then 2 own");
		for (int i = 0; i < ring.firstOwn(); i++) ok(ring.anims.get(i).universal(), "ring: universal first " + i);
		ok(!ring.anim("idle").made() && ring.anim("charge").made(), "ring: idle not made yet, charging made");
		AnimMap.Anim charge = ring.anim("charge");
		ok(charge.chain().size() == 3 && charge.chain().get(0).roleWord().equals("begins") && charge.chain().get(2).roleWord().equals("ends"), "charge: begins, loop, ends");
		ok(charge.chain().get(1).variants().size() == 4 && charge.chain().get(1).variants().get(1).label().equals("Slow hold-up"), "charge loop: 4 variants");
		ok(charge.chain().get(0).ticks() == 60 && charge.chain().get(2).ticks() == 16, "charge: seconds to ticks");
		ok(charge.chain().get(1).ticks() == (int) Math.round(AnimMap.DEFAULT_SECONDS * 20), "a step with no seconds plays the default");
		ok(charge.chain().get(0).guessed() && !charge.chain().get(1).guessed(), "guessed steps kept");
		ok(charge.chain().get(0).sounds().get(0).name().equals("lantern lift"), "sounds read");
		ok(!charge.explain().isEmpty() && charge.fp(), "charge: explained, first person");
		ok(ring.linksOf(charge).size() == 3, "charge: three links touch it");
		ok(web.anims.get(0).id().equals("idle") && web.anim("shoot").chain().size() == 2, "web: idle first, shot has two steps");
		ok(AnimMap.glyph("charge").equals("+") && AnimMap.glyph("mystery").equals("M"), "one glyph per icon");

		// What he holds or looks at picks the map; ring and lantern share one.
		Map<String, AnimMap> maps = new HashMap<>();
		maps.put(ring.id, ring);
		maps.put(web.id, web);
		ok(AnimMap.pick(maps, "power_ring") == ring && AnimMap.pick(maps, "power_battery") == ring, "ring and lantern -> ring map");
		ok(AnimMap.pick(maps, "web_shooter") == web, "web shooter -> webshooters map");
		ok(AnimMap.pick(maps, "zombie") == null && AnimMap.pick(maps, "") == null, "a mob with no map -> none");

		refuses("[]", "not a JSON object");
		refuses("{\"anims\":[]}", "no \"id\"");
		refuses("{\"id\":\"x\"}", "no \"anims\"");
		refuses("{\"id\":\"x\",\"anims\":[{\"chain\":[]}]}", "animation has no");
		refuses("{\"id\":\"x\",\"anims\":[{\"id\":\"a\",\"chain\":[{\"label\":\"s\"}]}]}", "step of \"a\"");

		// The queue: add, chain, remove, play through with the world freezing and stepping.
		AnimQueue q = new AnimQueue();
		ok(!q.play(), "an empty queue does not play");
		int added = q.addChain(charge, s -> s.variants().get(1));
		ok(added == 3 && q.items().get(1).variant().equals("charge-slow") && q.items().get(1).label().contains("Slow hold-up"), "chain adds 3, the picked variant");
		q.add(AnimQueue.item(ring.anim("construct"), ring.anim("construct").chain().get(0), ring.anim("construct").chain().get(0).variants().get(2)));
		ok(q.items().size() == 4 && q.totalTicks() == 60 + 30 + 16 + 30, "four items, ticks summed");
		q.remove(3);
		ok(q.items().size() == 3, "x takes one out");
		ok(q.play() && q.running(), "Play starts");
		ok(q.tick(true) == 0 && q.playing() == 0 && q.tickInItem() == 1, "tick 1 starts the first");
		for (int i = 0; i < 10; i++) q.tick(false);
		ok(q.clock().tick() == 1, "F7: a frozen world holds the queue");
		int startedSecond = -1;
		for (int i = 0; i < 59; i++) {
			int s = q.tick(true);
			if (s >= 0) startedSecond = s;
		}
		ok(startedSecond == -1 && q.playing() == 0 && q.tickInItem() == 60, "the first runs its 60 ticks");
		ok(q.tick(true) == 1 && q.tickInItem() == 1, "then the second starts");
		q.clock().step(1);
		ok(q.tick(true) == -1 && q.tickInItem() == 2, "paused: a step moves one tick");
		ok(q.tick(true) == -1 && q.tickInItem() == 2, "paused: no more without a step");
		q.clock().resume();
		int last = -1;
		while (q.running()) {
			int s = q.tick(true);
			if (s >= 0) last = s;
		}
		ok(last == 2 && q.clock().done() && q.label().contains("(done)"), "runs to the end, the last item started");
		q.add(AnimQueue.item(charge, charge.chain().get(0), null));
		ok(!q.running() && q.label().isEmpty(), "adding stops the run");
		q.clear();
		ok(q.items().isEmpty(), "clear");
		for (int i = 0; i < AnimQueue.MAX + 3; i++) q.add(AnimQueue.item(charge, charge.chain().get(0), null));
		ok(q.items().size() == AnimQueue.MAX, "the queue is capped");

		// GAMEANIMMAP2: the step id -> real move table.
		ok(AnimMoves.of("charge-in", "").equals(new AnimMoves.Move(AnimMoves.Kind.CHARGE, AnimMoves.Phase.IN, "GAME")), "charge-in: the game's lift");
		ok(AnimMoves.of("charge-out", "").phase() == AnimMoves.Phase.OUT, "charge-out lets go");
		String[][] takes = {{"charge-game", "GAME"}, {"charge-slow", "SLOW"}, {"charge-pump", "L1C"}, {"charge-cradle", "K3C"}};
		for (String[] t : takes) {
			AnimMoves.Move m = AnimMoves.of("charge-loop", t[0]);
			ok(m.kind() == AnimMoves.Kind.CHARGE && m.phase() == AnimMoves.Phase.LOOP && m.what().equals(t[1]), "variant " + t[0] + " -> take " + t[1]);
		}
		ok(AnimMoves.of("charge-loop", "").what().equals("GAME"), "a charge loop with no variant plays the game's take");
		ok(AnimMoves.of("construct-loop", "construct-hammer").equals(new AnimMoves.Move(AnimMoves.Kind.CONSTRUCT, AnimMoves.Phase.LOOP, "HAMMER")), "construct hammer");
		ok(AnimMoves.of("construct-loop", "construct-shield").what().equals("SHIELD") && AnimMoves.of("construct-loop", "").what().equals("WALL"), "construct shield; wall by default");
		for (WebState s : WebState.values()) {
			AnimMoves.Move m = AnimMoves.of("web-" + s.name().toLowerCase(java.util.Locale.ROOT), "");
			ok(m.kind() == AnimMoves.Kind.WEB && m.what().equals(s.name()), "web-" + s + " -> WebState." + s);
		}
		ok(!AnimMoves.of("web-dance", "").plays() && !AnimMoves.of("walk-bob", "").plays() && !AnimMoves.of(null, null).plays(), "unknown steps play nothing");
		// Every step and variation in the two real files has a move (the ring's universal ones have no chain yet).
		for (AnimMap m : new AnimMap[] {ring, web}) {
			for (AnimMap.Anim a : m.anims) {
				for (AnimMap.Step s : a.chain()) {
					if (s.variants().isEmpty()) ok(AnimMoves.of(s.id(), "").plays(), m.id + " " + s.id() + " has a move");
					for (AnimMap.Variant v : s.variants()) {
						AnimMoves.Move mv = AnimMoves.of(s.id(), v.id());
						ok(mv.plays() && (mv.kind() != AnimMoves.Kind.CHARGE || AnimMoves.TAKES.containsKey(v.id()))
								&& (mv.kind() != AnimMoves.Kind.CONSTRUCT || AnimMoves.CONSTRUCTS.containsKey(v.id())), m.id + " " + v.id() + " has its own move");
					}
				}
			}
		}

		System.out.println("AnimMapUnitTest: " + (checks - failed) + "/" + checks + " checks passed");
		if (failed > 0) System.exit(1);
	}
}
