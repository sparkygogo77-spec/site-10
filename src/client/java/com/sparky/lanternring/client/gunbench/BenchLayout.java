package com.sparky.lanternring.client.gunbench;

import com.sparky.lanternring.client.wound.HitboxLayout;
import com.sparky.lanternring.client.wound.HitboxLayout.Box;
import com.sparky.lanternring.gunbench.GunNum;
import com.sparky.lanternring.gunbench.GunParts;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 🔧 GUNBENCH: where everything on the bench's screen goes, for a window of any size from 320 x 240 up: plain numbers, so a test can try them all ({@link HitboxLayout#wrong}). */
public final class BenchLayout {
	public enum Tab {
		PARTS, NUMBERS, PRESETS;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public static final String[] FOOT = {"take", "shoot", "lane", "dark", "done"};
	/** How wide each of them is against the others: as its words are. */
	private static final int[] SHARE = {4, 8, 7, 5, 4};
	private static final int PAD = 4, GAP = 2;

	private BenchLayout() {
	}

	public static Map<String, Box> of(int w, int h, Tab tab, GunNum.Group group) {
		Map<String, Box> m = new LinkedHashMap<>();
		int bar = h < 300 ? 16 : 20, wide = Math.min(w - PAD * 2, 1000), x = (w - wide) / 2, rw = Math.clamp(wide * 41 / 100, 150, 320), lw = wide - rw - PAD, rx = x + lw + PAD;
		m.put("gun_name", new Box(x, PAD, lw, bar));
		int each = (rw - 2 * GAP) / 3;
		for (Tab t : Tab.values()) m.put("tab." + t.key(), new Box(rx + t.ordinal() * (each + GAP), PAD, t == Tab.PRESETS ? rw - 2 * (each + GAP) : each, bar));
		int row = Math.min(wide, 640), foot = h - PAD - bar, sum = 0;
		for (int i = 0; i < FOOT.length; i++) {
			int from = sum * (row + PAD) / 28, to = (sum += SHARE[i]) * (row + PAD) / 28;
			m.put(FOOT[i], new Box(w / 2 - row / 2 + from, foot, to - from - PAD, bar));
		}
		m.put("words", new Box(x, foot - 13, wide, 10));
		int top = PAD * 2 + bar, high = foot - 16 - top;

		// Left: the gun, and under it what one shot of it is like.
		int feel = Math.clamp(Math.min(high * 27 / 100, lw * 35 / 100), 46, 110), fy = top + high - feel, bw = Math.clamp(lw * 26 / 100, 42, 110), fire = (feel - GAP) * 58 / 100;
		m.put("gun", new Box(x, top, lw, high - feel - PAD));
		m.put("fire", new Box(x, fy, bw, fire));
		m.put("aim", new Box(x, fy + fire + GAP, bw, feel - GAP - fire));
		m.put("target", new Box(x + bw + PAD, fy, feel, feel));
		m.put("curve", new Box(x + bw + feel + 2 * PAD, fy, lw - bw - feel - 2 * PAD, feel));

		switch (tab) {
			case PARTS -> parts(m, rx, top, rw, high);
			case NUMBERS -> numbers(m, rx, top, rw, high, group);
			case PRESETS -> presets(m, rx, top, rw, high);
		}
		return m;
	}

	private static void parts(Map<String, Box> m, int x, int y, int w, int h) {
		List<String> slots = GunParts.SLOTS;
		int row = Math.clamp((h - 60) / slots.size() - GAP, 12, 22), name = w * 27 / 100, arrow = Math.clamp(row, 12, 18);
		for (String s : slots) {
			m.put("slot." + s, new Box(x, y, name, row));
			m.put("prev." + s, new Box(x + name + GAP, y, arrow, row));
			m.put("part." + s, new Box(x + name + arrow + 2 * GAP, y, w - name - 2 * arrow - 3 * GAP, row));
			m.put("next." + s, new Box(x + w - arrow, y, arrow, row));
			y += row + GAP;
			h -= row + GAP;
		}
		m.put("does", new Box(x, y + GAP, w, h - GAP));
	}

	private static void numbers(Map<String, Box> m, int x, int y, int w, int h, GunNum.Group group) {
		int n = GunNum.Group.values().length, each = (w - (n - 1) * GAP) / n, row = Math.clamp(h / 12, 14, 20);
		for (GunNum.Group g : GunNum.Group.values()) m.put("group." + g.key(), new Box(x + g.ordinal() * (each + GAP), y, g.ordinal() == n - 1 ? w - (n - 1) * (each + GAP) : each, row));
		int reset = w * 22 / 100, half = (w - reset - 2 * GAP) / 2, sy = y + row + GAP;
		m.put("every", new Box(x, sy, half, row));
		m.put("alone", new Box(x + half + GAP, sy, half, row));
		m.put("reset", new Box(x + w - reset, sy, reset, row));
		sy += row + PAD;
		int slide = Math.clamp((y + h - sy) / 9 - GAP, 11, 22);
		for (GunNum k : group.nums()) {
			m.put("num." + k.key, new Box(x, sy, w, slide));
			sy += slide + GAP;
		}
	}

	private static void presets(Map<String, Box> m, int x, int y, int w, int h) {
		int save = Math.clamp(w * 28 / 100, 40, 80), row = 18, rows = rows(h), cross = 18;
		m.put("name", new Box(x, y, w - save - GAP, row));
		m.put("save", new Box(x + w - save, y, save, row));
		y += row + PAD;
		for (int i = 0; i < rows; i++) {
			m.put("load." + i, new Box(x, y, w - cross - GAP, row));
			m.put("delete." + i, new Box(x + w - cross, y, cross, row));
			y += row + GAP;
		}
	}

	private static int rows(int h) {
		return Math.clamp((h - 22) / 20, 1, 24);
	}
}
