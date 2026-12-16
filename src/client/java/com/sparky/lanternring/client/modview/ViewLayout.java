package com.sparky.lanternring.client.modview;

import com.sparky.lanternring.client.wound.HitboxLayout;
import com.sparky.lanternring.client.wound.HitboxLayout.Box;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 🗺 MODVIEW: where everything on the viewer goes, for a window of any size from 320 x 240 up. The model takes the left, open to
 * the world behind it; the facts stand in a panel on the right: its name, what it is, the hand or the look, the facts, what can
 * play, and Turn and Close at the foot. Plain numbers, so a test can try every size ({@link HitboxLayout#wrong}).
 */
public final class ViewLayout {
	public static final int PLAYS = 3;
	private static final int PAD = 6, GAP = 2;

	private ViewLayout() {
	}

	public static Map<String, Box> of(int w, int h) {
		Map<String, Box> m = new LinkedHashMap<>();
		int bar = h < 300 ? 14 : 18, rw = Math.clamp(w * 34 / 100, 150, 300), rx = w - PAD - rw, y = PAD;
		m.put("view", new Box(PAD, PAD, rx - PAD * 2, h - PAD * 2 - 12));
		m.put("words", new Box(PAD, h - PAD - 10, rx - PAD * 2, 10));
		m.put("panel", new Box(rx, PAD, rw, h - PAD * 2));
		int in = rx + 4, iw = rw - 8;
		y += 4;
		m.put("name", new Box(in, y, iw, bar));
		y += bar;
		m.put("kind", new Box(in, y, iw, 10));
		y += 10 + GAP + 2;
		int half = (iw - GAP) / 2;
		m.put("from.look", new Box(in, y, half, bar));
		m.put("from.hand", new Box(in + half + GAP, y, iw - half - GAP, bar));
		y += bar + GAP + 2;
		int foot = h - PAD - 4 - bar, plays = foot - GAP - bar;
		m.put("turn", new Box(in, foot, half, bar));
		m.put("done", new Box(in + half + GAP, foot, iw - half - GAP, bar));
		int each = (iw - (PLAYS - 1) * GAP) / PLAYS;
		for (int i = 0; i < PLAYS; i++) m.put("play." + i, new Box(in + i * (each + GAP), plays, i == PLAYS - 1 ? iw - (PLAYS - 1) * (each + GAP) : each, bar));
		m.put("facts", new Box(in, y, iw, plays - GAP - 2 - y));
		return m;
	}

	/** Every box that should sit apart (the panel holds the rest, so it is left out). */
	public static Map<String, Box> apart(int w, int h) {
		Map<String, Box> m = of(w, h);
		m.remove("panel");
		return m;
	}
}
