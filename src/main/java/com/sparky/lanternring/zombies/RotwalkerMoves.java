package com.sparky.lanternring.zombies;

import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.wound.WoundPose;
import com.sparky.lanternring.wound.Wounds;

/**
 * 🩸 BULLETWOUND: which clip a Rotwalker is playing and how its wounds change it, worked out the same on the server (where the
 * bullets meet it) and the client (which draws it): one move per state and tier, the next one faded in over the last.
 */
public final class RotwalkerMoves {
	public static final String[] LOOKS = {"zm_cinder", "zm_cinder_b", "zm_cinder_c", "zm_cinder_d"};
	private static final float FADE = 4;

	private String now = "idle", from = "idle";
	private float nowAt, fromAt, changed = -99;
	/** The stride runs on its own clock so a limp can slow it without a jump. */
	private float stride, strideO;
	private int action = -1, actionAt = -99, riseAt = -1;

	static String model(Rotwalker z) {
		return LOOKS[Math.floorMod(z.look(), LOOKS.length)];
	}

	private static boolean loops(String clip) {
		return switch (clip) {
			case "rise", "swipe", "climb_window", "death_a", "death_b", "legs_off_fall", "hit_head", "hit_body" -> false;
			default -> true;
		};
	}

	/** Once a tick on both sides. */
	void tick(Rotwalker z) {
		Wounds w = Wounds.of(z);
		strideO = stride;
		stride += 0.05f * (float) Math.max(0.5, z.crawling() ? 1 : w.speed());
		if (z.action() != action) {
			if (action >= 0) actionAt = z.tickCount;
			action = z.action();
		}
		if (z.state() == Rotwalker.RISE && riseAt < 0) riseAt = z.tickCount;
		if (z.state() != Rotwalker.RISE) riseAt = -1;
		String want = want(z);
		if (!want.equals(now)) {
			from = now;
			fromAt = nowAt;
			now = want;
			nowAt = z.tickCount;
			changed = z.tickCount;
		}
	}

	private static char letter(int v, int n) {
		return (char) ('a' + Math.floorMod(v, n));
	}

	private String want(Rotwalker z) {
		if (z.deathTime > 0) return z.getId() % 2 == 0 ? "death_a" : "death_b";
		if (z.crawling() && z.state() != Rotwalker.RISE) return z.tickCount - actionAt < 14 ? "swipe" : z.tickCount - z.fellAt() < 20 ? "legs_off_fall" : "crawl";
		if (z.tickCount - actionAt < 15 && z.state() != Rotwalker.TEAR) return "swipe";
		return switch (z.state()) {
			case Rotwalker.RISE -> "rise";
			case Rotwalker.TEAR -> "tear_board";
			case Rotwalker.CLIMB -> "climb_window";
			case Rotwalker.IDLE -> "idle";
			default -> switch (z.tierIndex()) {
				case 0 -> "crawl";
				case 1 -> "shamble_" + letter(z.variant(), 2);
				case 3 -> "run_" + letter(z.variant(), 2);
				case 4, 5 -> "sprint_" + letter(z.variant(), 2);
				default -> "walk_" + letter(z.variant(), 3);
			};
		};
	}

	private float time(Rotwalker z, String clip, float at, float partial, Rig rig) {
		float age = z.tickCount + partial - at;
		if (clip.equals("rise")) return Math.min(1, (riseAt < 0 ? 99 : z.tickCount + partial - riseAt) / 20f) * rig.seconds(clip);
		if (clip.startsWith("death")) return Math.max(0, z.deathTime + partial - 1) / 20f;
		if (clip.equals("swipe")) return (z.tickCount + partial - actionAt) / 20f;
		if (!loops(clip)) return age / 20f;
		return strideO + (stride - strideO) * partial + z.getId() * 0.37f % 1;
	}

	public Rig.Play play(Rotwalker z, float partial) {
		Rig rig = Rig.get(model(z));
		float mix = Math.min(1, (z.tickCount + partial - changed) / FADE);
		mix = mix * mix * (3 - 2 * mix);
		return new Rig.Play(now, time(z, now, nowAt, partial, rig), loops(now), from, time(z, from, fromAt, partial, rig), loops(from), mix);
	}

	/** Its wounds over that move. */
	public Rig.Mod mod(Rotwalker z, float partial) {
		Wounds w = Wounds.of(z);
		if (!w.moves()) return null;
		Rig rig = Rig.get(model(z));
		Rig.Play p = play(z, partial);
		float len = Math.max(0.1f, rig.seconds(p.name())), s = p.t() / len;
		float phase = loops(now) ? s - (float) Math.floor(s) : 0;
		float going = z.state() == Rotwalker.WALK ? 1 : 0, dying = z.deathTime > 0 ? Math.max(0, 1 - z.deathTime / 6f) : 1;
		boolean crawl = z.crawling() || z.deathTime > 0;
		WoundPose.Gait g = WoundPose.gait(w, phase, going * dying);
		return (node, name, trs) -> WoundPose.zombie(w, g, phase, going, crawl, rig.rest[node * 10], name, trs);
	}
}
