package com.sparky.lanternring.test;

import com.sparky.lanternring.MoveGrace;
import com.sparky.lanternring.MpCleanup;
import com.sparky.lanternring.RingTuning;
import com.sparky.lanternring.net.TuningNet;
import java.lang.reflect.Field;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/**
 * 🌐 MPSYNC with two players on one server and no window: the server holds the ring's durations and only its owner or
 * an operator changes them; a ring move carries one player past vanilla's speed check and not the other; a player who
 * leaves takes their leftovers with them and leaves the other player's; every store the cleaner names exists.
 */
public class MpSyncServerTest {
	/** Both players get the same text, it reads back to the same numbers, and a friend who is not an operator changes nothing. */
	@GameTest(maxTicks = 20)
	public void mpTuningIsTheServers(GameTestHelper h) {
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		String sent = TuningNet.write();
		h.assertTrue(TuningNet.read(sent) == RingTuning.entries().size(), "every duration reads back from the text the server sends");
		h.assertTrue(TuningNet.write().equals(sent), "reading the server's own text changed a number");
		h.assertTrue(!TuningNet.mayEdit(a) && !TuningNet.mayEdit(b), "a friend who is not an operator may change the server's durations");
		RingTuning.Entry e = RingTuning.ARM_LEAD;
		double was = e.seconds();
		try {
			TuningNet.edit(a, new TuningNet.Edit("{\"" + e.key + "\": " + (was + 0.05) + "}", false));
			h.assertTrue(Math.abs(e.seconds() - was) < 1e-9, "a friend's edit changed " + e.key + " to " + e.seconds());
			TuningNet.edit(b, new TuningNet.Edit("{}", true));
			h.assertTrue(Math.abs(e.seconds() - was) < 1e-9, "a friend's Reset all put the durations back");
		} finally {
			e.set(was);
		}
		h.assertTrue(TuningNet.read("{ broken") == 0 && TuningNet.read("{\"" + e.key + "\": \"x\"}") == 0, "a broken edit set something");
		h.succeed();
	}

	/** One player's super move switches off the speed check for that player alone, and only for a while. */
	@GameTest(maxTicks = 200)
	public void mpMoveGraceIsPerPlayer(GameTestHelper h) {
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		h.assertTrue(!MoveGrace.active(a) && !MoveGrace.active(b), "nobody is moving yet");
		MoveGrace.give(a, 20);
		h.assertTrue(MoveGrace.active(a), "the move did not switch the check off for its player");
		h.assertTrue(!MoveGrace.active(b), "one player's move switched the check off for the other");
		h.runAfterDelay(30, () -> {
			h.assertTrue(!MoveGrace.active(a), "the check stayed off after the move ended");
			h.succeed();
		});
	}

	/** The player who leaves loses their entries; the one who stays keeps theirs. */
	@GameTest(maxTicks = 20)
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void mpLeaverTakesTheirLeftovers(GameTestHelper h) throws Exception {
		h.assertTrue(MpCleanup.missing().isEmpty(), "the cleaner names stores that are gone: " + MpCleanup.missing());
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		Field f = Class.forName("com.sparky.lanternring.HammerSlams").getDeclaredField("SAFE");
		f.setAccessible(true);
		Map m = (Map) f.get(null);
		m.put(a.getUUID(), 20);
		m.put(b.getUUID(), 20);
		try {
			MpCleanup.forget(a.getUUID());
			h.assertTrue(!m.containsKey(a.getUUID()), "the player who left kept their entry");
			h.assertTrue(m.containsKey(b.getUUID()), "the player who stayed lost their entry");
		} finally {
			m.remove(a.getUUID());
			m.remove(b.getUUID());
		}
		h.succeed();
	}
}
