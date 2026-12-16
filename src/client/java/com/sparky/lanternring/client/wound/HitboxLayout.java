package com.sparky.lanternring.client.wound;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 🩸 BULLETWOUND: where everything on the hitbox screen goes, for a window of any size from 320 x 240 up. Plain numbers, so a
 * test can try them all: J's rule is that no two panels ever overlap ({@link #wrong}).
 */
public final class HitboxLayout {
	public record Box(int x, int y, int w, int h) {
		public int right() {
			return x + w;
		}

		public int bottom() {
			return y + h;
		}

		public boolean has(double px, double py) {
			return px >= x && py >= y && px < right() && py < bottom();
		}

		public boolean meets(Box o) {
			return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom();
		}
	}

	private static final int PAD = 4, GAP = 2;

	private HitboxLayout() {
	}

	/** What both pages have: the two page buttons on top, the line of words and the buttons at the bottom. Returns the room between (key {@code area}). */
	private static Map<String, Box> frame(int w, int h, boolean guns) {
		return frame(w, h, guns ? new String[] {"reset_all", "count", "done"} : new String[] {"reset", "reset_all", "count", "done"});
	}

	private static Map<String, Box> frame(int w, int h, String[] foot) {
		Map<String, Box> m = new LinkedHashMap<>();
		int bar = h < 300 ? 16 : 20, tab = Math.clamp(w / 5, 70, 120), wide = Math.min(w - PAD * 2, 900), left = (w - wide) / 2;
		// 🤸 BODIES2: pages for bodies, guns, physics; 🧱 CHIPFALL: and holes.
		int tabs = tab * 4 + GAP * 6, tx = w / 2 - tabs / 2;
		m.put("tab.bodies", new Box(tx, PAD, tab, bar));
		m.put("tab.guns", new Box(tx + tab + GAP * 2, PAD, tab, bar));
		m.put("tab.physics", new Box(tx + 2 * (tab + GAP * 2), PAD, tab, bar));
		m.put("tab.holes", new Box(tx + 3 * (tab + GAP * 2), PAD, tab, bar));
		int row = Math.min(wide, 120 * foot.length), each = (row - 4 * (foot.length - 1)) / foot.length, y = h - PAD - bar;
		for (int i = 0; i < foot.length; i++) m.put(foot[i], new Box(w / 2 - row / 2 + i * (each + 4), y, each, bar));
		m.put("words", new Box(left, y - 13, wide, 10));
		int top = PAD + bar + 4;
		m.put("area", new Box(left, top, wide, y - 16 - top));
		return m;
	}

	public static Map<String, Box> bodies(int w, int h) {
		return bodies(w, h, false);
	}

	/** {@code whole}: the right side sets the whole creature (its hide, what it does about a shot), not the picked part. */
	public static Map<String, Box> bodies(int w, int h, boolean whole) {
		Map<String, Box> m = frame(w, h, false);
		Box a = m.remove("area");
		int lw = Math.clamp(a.w * 25 / 100, 80, 150), rw = Math.clamp(a.w * 33 / 100, 118, 200);
		// Left: the kinds, then one creature of that kind, then closer or further.
		int row = Math.clamp((a.h - 12 - 8 * GAP - 8) / 8, 10, 20), y = a.y;
		for (int i = 0; i < 6; i++, y += row + GAP) m.put("kind." + i, new Box(a.x, y, lw, row));
		y += 4;
		m.put("creature", new Box(a.x, y, lw, 12));
		y += 12 + GAP;
		int arrow = Math.max(row, 14);
		m.put("prev", new Box(a.x, y, arrow, row));
		m.put("which", new Box(a.x + arrow + GAP, y, lw - 2 * (arrow + GAP), row));
		m.put("next", new Box(a.x + lw - arrow, y, arrow, row));
		y += row + GAP + 4;
		m.put("zoom", new Box(a.x, y, lw, row));
		// Right: the picked part, or the whole creature.
		int rx = a.right() - rw, half = (rw - GAP) / 2;
		int turn = Math.clamp(a.h / 12, 10, 18);
		y = a.y;
		m.put("side.part", new Box(rx, y, half, turn));
		m.put("side.whole", new Box(rx + rw - half, y, half, turn));
		y += turn + GAP + 2;
		if (whole) {
			row = Math.clamp((a.bottom() - y - 6 - 11 * GAP) / 12, 8, 20);
			for (String s : new String[] {"hide", "flinch"}) {
				m.put(s, new Box(rx, y, rw, row));
				y += row + GAP;
			}
			y += 3;
			for (int i = 0; i < 6; i++, y += row + GAP) m.put("mood." + i, new Box(rx, y, rw, row));
			y += 3;
			for (String s : new String[] {"bleeds", "apart", "blood"}) {
				m.put(s, new Box(rx, y, rw, row));
				y += row + GAP;
			}
			middle(m, a, lw, rw);
			return m;
		}
		row = Math.clamp((a.bottom() - y - 20 - 22 - 9 * GAP) / 7, 8, 20);
		m.put("part", new Box(rx, y, rw, 20));
		y += 20 + GAP;
		m.put("brain", new Box(rx, y, rw, 22));
		y += 22 + GAP;
		m.put("hearts", new Box(rx, y, rw, row));
		y += row + GAP;
		for (int i = 0; i < 5; i++, y += row + GAP) m.put("add." + i, new Box(rx, y, rw, row));
		m.put("mirror", new Box(rx, y, rw, row));
		middle(m, a, lw, rw);
		return m;
	}

	private static void middle(Map<String, Box> m, Box a, int lw, int rw) {
		// The middle: the body, and under it what the colours mean.
		int bx = a.x + lw + PAD, bw = a.w - lw - rw - 2 * PAD;
		m.put("body", new Box(bx, a.y, bw, a.h - 12));
		m.put("colours", new Box(bx, a.bottom() - 10, bw, 10));
	}

	/**
	 * 🤸 BODIES2: the Physics page: one slider a row for how bodies take a round (push, weight, balance, build-up, death throw,
	 * slide, free arms), then whether they go over, in one column down the middle.
	 */
	public static Map<String, Box> physics(int w, int h) {
		return column(w, h, "phys.", com.sparky.lanternring.wound.HitSettings.Physics.KEYS.length, "phys.knockdowns");
	}

	/** 🧱 CHIPFALL: the Holes page: bore, craters by material, exit, chip size, chunks and how long they lie, then whether loose bits fall. */
	public static Map<String, Box> holes(int w, int h) {
		return column(w, h, "hole.", com.sparky.lanternring.wound.HitSettings.Holes.KEYS.length, "hole.falls");
	}

	/** One slider a row down the middle, then one switch. */
	private static Map<String, Box> column(int w, int h, String prefix, int sliders, String toggle) {
		Map<String, Box> m = frame(w, h, new String[] {"reset_all", "count", "done"});
		Box a = m.remove("area");
		int n = sliders + 1;
		int row = Math.clamp((a.h - (n - 1) * GAP - 4) / n, 9, 22), wide = Math.min(a.w, 460), x = (w - wide) / 2, y = a.y + Math.max(0, (a.h - n * (row + GAP)) / 3);
		for (int i = 0; i < n - 1; i++, y += row + GAP) m.put(prefix + i, new Box(x, y, wide, row));
		m.put(toggle, new Box(x, y + 2, wide, row));
		return m;
	}

	/** How many gun rows fit at once; the wheel brings the rest. */
	public static int gunRows(int w, int h, int guns) {
		return Math.clamp(frame(w, h, true).get("area").h / 18, 1, Math.max(1, guns));
	}

	public static Map<String, Box> guns(int w, int h, int guns) {
		Map<String, Box> m = frame(w, h, true);
		Box a = m.remove("area");
		int rows = gunRows(w, h, guns), row = Math.clamp(a.h / rows - GAP, 16, 22), wide = Math.min(a.w, 560), x = (w - wide) / 2;
		int name = wide * 29 / 100, mode = wide * 19 / 100, reset = wide * 15 / 100, rate = wide - name - mode - reset - 3 * PAD;
		for (int i = 0; i < rows; i++) {
			int y = a.y + i * (row + GAP);
			m.put("name." + i, new Box(x, y, name, row));
			m.put("rate." + i, new Box(x + name + PAD, y, rate, row));
			m.put("mode." + i, new Box(x + name + rate + 2 * PAD, y, mode, row));
			m.put("gun_reset." + i, new Box(x + wide - reset, y, reset, row));
		}
		return m;
	}

	/** Every pair that overlaps and every box that leaves the window or has no room; empty when all is well. */
	public static List<String> wrong(Map<String, Box> m, int w, int h) {
		List<String> out = new ArrayList<>();
		List<Map.Entry<String, Box>> all = new ArrayList<>(m.entrySet());
		for (int i = 0; i < all.size(); i++) {
			Box b = all.get(i).getValue();
			if (b.x < 0 || b.y < 0 || b.right() > w || b.bottom() > h || b.w < 12 || b.h < 9) out.add(w + "x" + h + " " + all.get(i));
			for (int k = i + 1; k < all.size(); k++) if (b.meets(all.get(k).getValue())) out.add(w + "x" + h + " " + all.get(i) + " on " + all.get(k));
		}
		return out;
	}
}
