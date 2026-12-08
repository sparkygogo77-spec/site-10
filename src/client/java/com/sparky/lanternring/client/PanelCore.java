package com.sparky.lanternring.client;

import java.util.List;

/**
 * The panel's rules with no drawing in them, so a test can run them without a window: which chat's pane shows (the
 * one whose status changed last, or the one J stepped to), where the panel sits (a corner Lunar's own HUD leaves
 * alone, until J drags it), and whether a click lands on it (also while an inventory or chest screen is open).
 */
public final class PanelCore {
	public static final int W = 176, HEAD = 15, TABS = 13, BODY = 104, FOOT = 12;
	public static final int H = HEAD + TABS + BODY + FOOT;

	private PanelCore() {
	}

	/** A rectangle in GUI pixels. */
	public record Rect(int x, int y, int w, int h) {
		public boolean contains(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	/** Lunar's own HUD sits top-left and top-right; this is the bottom-right, above the hotbar's row, 6 px in. */
	public static Rect defaultRect(int screenW, int screenH) {
		return clamp(new Rect(screenW - W - 6, screenH - H - 30, W, H), screenW, screenH);
	}

	public static Rect clamp(Rect r, int screenW, int screenH) {
		int x = Math.max(0, Math.min(r.x(), Math.max(0, screenW - W)));
		int y = Math.max(0, Math.min(r.y(), Math.max(0, screenH - H)));
		return new Rect(x, y, W, H);
	}

	/** Where the panel is for this screen: J's dragged place (kept inside the screen), else the default corner. */
	public static Rect rect(PanelSettings s, int screenW, int screenH) {
		if (s.x < 0 || s.y < 0) return defaultRect(screenW, screenH);
		return clamp(new Rect(s.x, s.y, W, H), screenW, screenH);
	}

	/** True when a click at this point belongs to the panel (and so must not reach the screen under it). */
	public static boolean takesClick(PanelSettings s, int screenW, int screenH, double mx, double my) {
		return s.shown && rect(s, screenW, screenH).contains(mx, my);
	}

	/** The screens the panel is drawn over and takes clicks on: the inventory, chests, the creative screen (all container screens). */
	public static boolean overlays(Class<?> screen) {
		return net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.isAssignableFrom(screen) || PanelFocusScreen.class.isAssignableFrom(screen);
	}

	/** {@link #takesClick} for a screen of this class: false on screens the panel does not draw on. */
	public static boolean takesClick(PanelSettings s, int screenW, int screenH, double mx, double my, Class<?> screen) {
		return overlays(screen) && takesClick(s, screenW, screenH, mx, my);
	}

	/** Only the title bar drags. */
	public static boolean onHandle(PanelSettings s, int screenW, int screenH, double mx, double my) {
		Rect r = rect(s, screenW, screenH);
		return mx >= r.x() && mx < r.x() + r.w() - 44 && my >= r.y() && my < r.y() + HEAD;
	}

	/** A drag in progress: where inside the panel J took hold. */
	public static final class Drag {
		private double offX, offY;
		public boolean active;

		public void begin(PanelSettings s, int sw, int sh, double mx, double my) {
			Rect r = rect(s, sw, sh);
			offX = mx - r.x();
			offY = my - r.y();
			active = true;
		}

		public void move(PanelSettings s, int sw, int sh, double mx, double my) {
			if (!active) return;
			Rect r = clamp(new Rect((int) Math.round(mx - offX), (int) Math.round(my - offY), W, H), sw, sh);
			s.x = r.x();
			s.y = r.y();
		}

		public void end(PanelSettings s) {
			if (active) s.save();
			active = false;
		}
	}

	/** Which chat the one visible pane shows. */
	public static final class Pane {
		/** The chat J stepped to by hand; empty follows the newest status. */
		public String viewId = "";
		private String lastNewest = "";

		/** The chats must be newest-status first (the Helper parse sorts them). */
		public CoordHelper.Chat current(List<CoordHelper.Chat> chats) {
			if (chats.isEmpty()) return null;
			CoordHelper.Chat newest = chats.get(0);
			if (!newest.id().equals(lastNewest)) {
				lastNewest = newest.id();
				viewId = "";
			}
			if (!viewId.isEmpty()) {
				for (CoordHelper.Chat c : chats) if (c.id().equals(viewId)) return c;
				viewId = "";
			}
			return newest;
		}

		/** Steps to the next (+1) or previous (-1) chat in newest-first order. */
		public void step(List<CoordHelper.Chat> chats, int dir) {
			CoordHelper.Chat cur = current(chats);
			if (cur == null) return;
			int i = chats.indexOf(cur);
			viewId = chats.get(Math.floorMod(i + dir, chats.size())).id();
		}

		public int index(List<CoordHelper.Chat> chats) {
			CoordHelper.Chat cur = current(chats);
			return cur == null ? 0 : chats.indexOf(cur);
		}
	}
}
