package com.sparky.lanternring.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternCharge;
import com.sparky.lanternring.LanternPorts;
import com.sparky.lanternring.ally.RunnerKills;
import com.sparky.lanternring.animmap.AnimMap;
import com.sparky.lanternring.animmap.AnimMoves;
import com.sparky.lanternring.animmap.MobMoves;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * 🎮 GAMEANIMMAP3 on a server with no window (J: no game windows per change), one test per job: the charge loop's
 * whole-body takes blend in from their start, the Wall and Shield steps raise their own poses, the hawk and the
 * runner have maps whose every step plays, and every lantern's port sits on its model (Red battery and Blue moved).
 */
public class AnimMap3ServerTest {
	private static final String MAPS = "/assets/lanternring/animmap/", MODELS = "/assets/lanternring/bbmodel/";

	private static void near(GameTestHelper h, double got, double want, double tol, String what) {
		h.assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " (want " + want + ")");
	}

	private static String read(String path) {
		try (InputStream in = AnimMap3ServerTest.class.getResourceAsStream(path)) {
			if (in == null) return null;
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (Exception e) {
			return null;
		}
	}

	/** Job 1: a pump or cradle loop starts at the take's first frame with none of it on the body, and eases in smoothly. */
	@GameTest
	public void chargeLoopBlendsFromStart(GameTestHelper h) {
		int done = LanternCharge.done(), seat = LanternCharge.hold() + LanternCharge.reach();
		for (String v : new String[] {"charge-pump", "charge-cradle"}) {
			AnimMoves.Move m = AnimMoves.of("charge-loop", v);
			h.assertTrue(AnimMoves.bodyTake(m), v + " plays a whole-body take");
			near(h, AnimMoves.takeClock(0f, done), 0, 1e-6, v + ": the take starts at its first frame (the old clock stood at " + seat + ")");
			near(h, AnimMoves.takeClock(1f, done), done, 1e-6, v + ": ends with the ring full");
		}
		h.assertFalse(AnimMoves.bodyTake(AnimMoves.of("charge-loop", "charge-game")), "the game take is arms only");
		h.assertFalse(AnimMoves.bodyTake(AnimMoves.of("charge-in", "charge-pump")), "charge-in stays the game's arms");
		near(h, AnimMoves.blendIn(0f), 0, 1e-6, "nothing of the take on the body at the loop's first tick");
		near(h, AnimMoves.blendIn(AnimMoves.BLEND_IN), 1, 1e-6, "all of it by the blend's end");
		float last = 0f, worst = 0f;
		for (int i = 1; i <= 40; i++) {
			float w = AnimMoves.blendIn(i * 0.5f);
			h.assertTrue(w >= last - 1e-6f, "the blend never drops back");
			worst = Math.max(worst, w - last);
			last = w;
		}
		// Half a tick may move at most 12% of the way: no jump at 60 fps either.
		h.assertTrue(worst <= 0.12f, "blend step per half tick " + worst);
		h.succeed();
	}

	/** Job 2: the Wall step raises the Wall pose and the Shield step the shield on the arm; the hammer neither. */
	@GameTest
	public void wallAndShieldHaveTheirOwnPoses(GameTestHelper h) {
		AnimMoves.Move wall = AnimMoves.of("construct-loop", "construct-wall"), shield = AnimMoves.of("construct-loop", "construct-shield"),
				hammer = AnimMoves.of("construct-loop", "construct-hammer");
		h.assertTrue(AnimMoves.wall(wall) && !AnimMoves.shield(wall), "construct-wall plays the Wall pose");
		h.assertTrue(AnimMoves.shield(shield) && !AnimMoves.wall(shield), "construct-shield raises the shield");
		h.assertFalse(AnimMoves.wall(hammer) || AnimMoves.shield(hammer), "the hammer keeps its own swing");
		h.assertFalse(AnimMoves.wall(AnimMoves.of("charge-loop", "construct-wall")), "a charge step is no wall");
		h.succeed();
	}

	/** Job 3: the hawk and the runner each have a map, picked by looking at them, and every step plays on the mob. */
	@GameTest
	public void mobsHaveMaps(GameTestHelper h) {
		Map<String, AnimMap> maps = new HashMap<>();
		for (String f : new String[] {"green-ring", "webshooters", "diving-hawk", "dread-runner"}) {
			String json = read(MAPS + f + ".animmap.json");
			h.assertTrue(json != null, f + " map shipped");
			AnimMap m = AnimMap.parse(f, json);
			maps.put(m.id, m);
		}
		h.assertTrue(AnimMap.pick(maps, "diving_hawk") == maps.get("diving-hawk"), "looking at a hawk opens its map");
		h.assertTrue(AnimMap.pick(maps, "dread_runner") == maps.get("dread-runner"), "looking at a runner opens its map");
		int steps = 0;
		for (String id : new String[] {"diving-hawk", "dread-runner"}) {
			AnimMap m = maps.get(id);
			String mob = id.equals("diving-hawk") ? "HAWK" : "RUNNER";
			for (AnimMap.Anim a : m.anims) {
				for (AnimMap.Step s : a.chain()) {
					if (s.variants().isEmpty()) {
						AnimMoves.Move mv = AnimMoves.of(s.id(), "");
						h.assertTrue(MobMoves.mob(mv).equals(mob), id + " " + s.id() + " plays on the " + mob + ": " + mv);
						steps++;
					}
					for (AnimMap.Variant v : s.variants()) {
						AnimMoves.Move mv = AnimMoves.of(s.id(), v.id());
						h.assertTrue(MobMoves.mob(mv).equals(mob), id + " " + v.id() + " plays on the " + mob + ": " + mv);
						steps++;
					}
				}
			}
			h.assertTrue(MobMoves.ENTITY.get(mob).equals(id.replace('-', '_')), id + " finds its mob by registry path");
		}
		h.assertTrue(steps >= 12, "steps that play: " + steps);
		// The hawk: the stoop folds and points down, the perch folds, the strike opens out of the dive smoothly.
		float[] stoop = MobMoves.hawk("STOOP", 0.5f), perch = MobMoves.hawk("PERCH", 0.5f);
		h.assertTrue(stoop[1] == 1f && stoop[3] > 45f, "stoop: folded, nose down");
		h.assertTrue(perch[2] == 1f, "perch: folded on the back");
		float[] a = MobMoves.hawk("STRIKE", 0f), b = MobMoves.hawk("STRIKE", 1f);
		h.assertTrue(a[1] == 1f && b[0] == 1f && b[3] < 0f, "strike: from the dive to beating, nose up");
		float[] prev = a;
		for (int i = 1; i <= 40; i++) {
			float[] q = MobMoves.hawk("STRIKE", i / 40f);
			h.assertTrue(Math.abs(q[3] - prev[3]) < 20f, "strike pitch moves smoothly at " + i);
			prev = q;
		}
		// Easing never snaps: one tick goes 30% of the way.
		float[] eased = MobMoves.ease(new float[] {0, 0, 0, 0}, stoop);
		near(h, eased[3], stoop[3] * MobMoves.EASE, 1e-4, "the hawk eases into a new pose");
		// The runner: K1..K4 are its four kill clips, played first frame to last; the sprint is its run.
		h.assertTrue(RunnerKills.clips().size() == 4, "the runner has four kill clips: " + RunnerKills.clips().size());
		for (int k = 1; k <= 4; k++) {
			AnimMoves.Move mv = AnimMoves.of("runner-kill", "runner-k" + k);
			h.assertTrue(MobMoves.runnerClip(MobMoves.pose(mv)) == k - 1, "runner-k" + k + " plays clip " + (k - 1));
		}
		h.assertTrue(MobMoves.runnerClip("SPRINT") == -1, "the sprint is no kill");
		int n = RunnerKills.clips().get(0).frames().size();
		near(h, MobMoves.clipFrame(0f, n), 0, 1e-6, "the kill starts at its first frame");
		near(h, MobMoves.clipFrame(1f, n), n - 1, 1e-6, "and ends on its last");
		h.assertTrue(AnimMoves.of("hawk-dance", "") == AnimMoves.Move.NONE, "an unknown hawk step plays nothing");
		h.succeed();
	}

	/**
	 * Job 4 (PORTFIT): a ray from in front through each lantern's port lands on its model's face. The Red battery's port
	 * is the lit port behind the cover (-11.5) and the Blue's sits on the emblem dome (-8.5). Lanterns whose port column
	 * is only rotated cubes are skipped (PORTFIT measured those in Blender).
	 */
	@GameTest
	public void lanternPortsSitOnTheirModels(GameTestHelper h) {
		int checked = 0;
		StringBuilder log = new StringBuilder();
		for (Map.Entry<String, float[]> e : LanternPorts.PORTS.entrySet()) {
			String json = read(MODELS + e.getKey() + ".bbmodel");
			h.assertTrue(json != null, e.getKey() + " model shipped");
			float[] p = e.getValue();
			double front = Double.POSITIVE_INFINITY;
			String hit = "";
			for (JsonElement el : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("elements")) {
				JsonObject c = el.getAsJsonObject();
				if (c.has("type") && !c.get("type").getAsString().equals("cube")) continue;
				double inf = c.has("inflate") ? c.get("inflate").getAsDouble() : 0;
				double[] f = xyz(c, "from"), t = xyz(c, "to");
				if (p[0] < Math.min(f[0], t[0]) - inf || p[0] > Math.max(f[0], t[0]) + inf
						|| p[1] < Math.min(f[1], t[1]) - inf || p[1] > Math.max(f[1], t[1]) + inf) continue;
				if (c.has("rotation")) {
					double[] r = xyz(c, "rotation");
					if (Math.abs(r[0]) + Math.abs(r[1]) + Math.abs(r[2]) > 1e-6) continue;
				}
				double z = Math.min(f[2], t[2]) - inf;
				if (z < front) {
					front = z;
					hit = c.has("name") ? c.get("name").getAsString() : "?";
				}
			}
			log.append(e.getKey()).append(' ').append(p[2]).append(" vs ").append(front).append("; ");
			if (Double.isInfinite(front)) continue;
			checked++;
			near(h, p[2], front, 0.3, e.getKey() + " port on the face (" + hit + ")");
			if (e.getKey().equals("red_battery")) h.assertTrue(hit.startsWith("glow_port"), "red battery docks on the lit port: " + hit);
			if (e.getKey().equals("blue_lantern")) h.assertTrue(hit.startsWith("glow_emblem"), "blue docks on the emblem dome: " + hit);
		}
		h.assertTrue(checked >= 10, "lanterns checked " + checked + ": " + log);
		h.succeed();
	}

	private static double[] xyz(JsonObject c, String key) {
		var a = c.getAsJsonArray(key);
		return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
	}
}
