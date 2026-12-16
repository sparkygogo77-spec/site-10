package com.sparky.lanternring.client;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Freeze and markup (J, 2026-12-06). The world is frozen (single player) and this screen sits over it, see-through:
 * draw on it with the left mouse button. "Fly" turns on the free camera (your body stays put): W A S D move, Space and
 * Shift go up and down, Ctrl is fast, the wheel changes the speed, drag with the right button to look. Each angle
 * is its own picture: Copy puts it on the clipboard, Note sends it to the Notes page. Strokes are kept as fractions
 * of the screen and burned into the picture after the screen steps aside (the same way the book's Snap works).
 */
public class MarkupScreen extends Screen {
	/** What outlives the screen hiding itself for a picture. */
	public static final Markup MARKUP = new Markup();
	private static int penColour = 0, penWidth = 1;

	private enum Action { COPY, NOTE }

	private record Chip(String label, int x, int y, int w, Runnable run, int fill) {
		boolean hit(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + 14;
		}
	}

	private final List<Chip> chips = new ArrayList<>();
	private boolean drawing, looking;
	private long lastFrame = System.nanoTime();
	private String status = "";

	public MarkupScreen() {
		super(Component.literal("Markup"));
	}

	/** Opens the markup over the world, freezing it first. */
	public static void open(Minecraft mc, boolean fly) {
		if (mc.player == null) return;
		boolean stopped = FreezeCam.freeze(mc);
		if (fly && stopped) FreezeCam.enter(mc);
		MarkupScreen s = new MarkupScreen();
		s.status = stopped ? "World frozen." : "Cannot freeze the world here (only single player): this is a still of the moment.";
		mc.setScreenAndShow(s);
	}

	@Override
	protected void init() {
		chips.clear();
		int x = 4, y = 4;
		for (int i = 0; i < Markup.COLOURS.length; i++) {
			int c = i;
			chips.add(new Chip("", x, y, 14, () -> penColour = c, Markup.COLOURS[i]));
			x += 16;
		}
		x += 4;
		x = chip("Pen " + (penWidth + 1), x, y, 40, () -> {
			penWidth = (penWidth + 1) % Markup.WIDTHS.length;
			rebuildWidgets();
		});
		x = chip("Undo", x, y, 36, MARKUP::undo);
		x = chip("Clear", x, y, 40, MARKUP::clear);
		x = chip(FreezeCam.active ? "Fly: on" : "Fly", x, y, 52, () -> {
			if (FreezeCam.active) FreezeCam.leave();
			else if (FreezeCam.frozen) FreezeCam.enter(minecraft);
			else status = "Flying needs a frozen world (single player).";
			rebuildWidgets();
		});
		x = chip("Copy", x, y, 36, () -> capture(Action.COPY));
		x = chip("Note", x, y, 36, () -> capture(Action.NOTE));
		chip("Done", x, y, 36, this::onClose);
	}

	private int chip(String label, int x, int y, int w, Runnable run) {
		chips.add(new Chip(label, x, y, w, run, 0xFF2B2113));
		return x + w + 3;
	}

	private void capture(Action action) {
		FreezeCam.capturing = true;
		Pending.start(action);
		minecraft.setScreenAndShow(null);
	}

	/** Takes the picture a few ticks after the screen has gone, burns the strokes in, then does what was asked. */
	public static final class Pending {
		private static int wait = -1;
		private static Action action;

		private Pending() {
		}

		private static void start(Action a) {
			action = a;
			wait = 3;
		}

		public static void tick(Minecraft mc) {
			if (wait < 0 || mc.gui.screen() != null) return;
			if (--wait > 0) return;
			wait = -1;
			Action what = action;
			ShotCapture.grab(mc, base -> finish(mc, what, MARKUP.compose(base)));
		}

		/**
		 * TESTVIEW: while a live test plays in this singleplayer world (same JVM as its server), the note names it and
		 * its tick, so the mark reaches the lane as "test slide_stairs, tick 23".
		 */
		public static String testLabel(Minecraft mc) {
			String t = com.sparky.lanternring.testview.LiveTests.showing;
			if (t == null || t.isEmpty() || mc == null || !mc.hasSingleplayerServer()) return "";
			return " · test " + t + ", tick " + com.sparky.lanternring.testview.LiveTests.showingTick;
		}

		/** Public so a test can run the same ending on a made-up picture. */
		public static String finish(Minecraft mc, Object what, BufferedImage picture) {
			String msg;
			if (what == Action.NOTE) {
				PanelDraft.Snap.encodeBuffered(picture);
				PanelDraft.DRAFT.where = PanelDraft.where(mc) + testLabel(mc) + com.sparky.lanternring.client.gunlab.LabScreen.takeNoteLabel();
				PanelDraft.DRAFT.setTab(PanelDraft.Tab.NOTES);
				msg = PanelDraft.DRAFT.status;
			} else {
				String err = ShotClipboard.copy(picture);
				msg = err.isEmpty() ? "Copied to the clipboard." : err;
			}
			FreezeCam.capturing = false;
			MarkupScreen s = new MarkupScreen();
			s.status = msg;
			if (mc.player != null) mc.setScreenAndShow(s);
			return msg;
		}
	}

	@Override
	public void removed() {
		if (!FreezeCam.capturing) {
			FreezeCam.thaw(minecraft);
			MARKUP.clear();
		}
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		// See-through: the frozen world is the picture.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		double dt = Math.min(0.1, (now - lastFrame) / 1e9);
		lastFrame = now;
		if (FreezeCam.active) {
			double f = (InputConstants.isKeyDown(87) ? 1 : 0) - (InputConstants.isKeyDown(83) ? 1 : 0);
			double s = (InputConstants.isKeyDown(68) ? 1 : 0) - (InputConstants.isKeyDown(65) ? 1 : 0);
			double u = (InputConstants.isKeyDown(32) ? 1 : 0) - (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) ? 1 : 0);
			FreezeCam.fly(f, s, u, dt, InputConstants.isKeyDown(InputConstants.KEY_LCONTROL));
		}
		int w = Math.max(1, width()), h = Math.max(1, height());
		for (Markup.Stroke st : MARKUP.strokes()) {
			int pw = Math.max(2, Math.round(st.width * h * (h / (float) minecraft.getWindow().getHeight())));
			for (int i = 0; i < st.points.size(); i++) {
				float[] b = st.points.get(i);
				float[] a = i == 0 ? b : st.points.get(i - 1);
				int steps = Math.max(1, (int) (Math.max(Math.abs(b[0] - a[0]) * w, Math.abs(b[1] - a[1]) * h) / Math.max(1, pw / 2)));
				for (int k = 1; k <= steps; k++) {
					int px = Math.round((a[0] + (b[0] - a[0]) * k / steps) * w), py = Math.round((a[1] + (b[1] - a[1]) * k / steps) * h);
					g.fill(px - pw / 2, py - pw / 2, px - pw / 2 + pw, py - pw / 2 + pw, st.colour);
				}
			}
		}
		g.fill(0, 0, width, 22, 0x99000000);
		for (Chip c : chips) {
			g.fill(c.x, c.y, c.x + c.w, c.y + 14, c.fill);
			if (c.label.isEmpty()) {
				if (c.fill == Markup.COLOURS[penColour]) g.outline(c.x - 1, c.y - 1, c.w + 2, 16, 0xFFFFFFFF);
			} else {
				g.outline(c.x, c.y, c.w, 14, 0xFFB88A2E);
				g.text(font, c.label, c.x + (c.w - font.width(c.label)) / 2, c.y + 3, 0xFFEFE2C0, false);
			}
		}
		String help = FreezeCam.active ? "Draw: left drag. Look: right drag. Move: W A S D, Space/Shift, Ctrl fast, wheel speed (" + (int) FreezeCam.speed + ")."
				: "Draw: left drag. Fly turns on the free camera. Esc unfreezes.";
		g.text(font, help, 6, 26, 0xFFFFFFFF, true);
		if (!status.isEmpty()) g.text(font, status, 6, 38, 0xFFB5E8A0, true);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (my < 22) {
			for (Chip c : chips) {
				if (c.hit(mx, my)) {
					c.run.run();
					return true;
				}
			}
			return true;
		}
		if (event.button() == 0) {
			drawing = true;
			MARKUP.begin(Markup.COLOURS[penColour], Markup.WIDTHS[penWidth], (float) (mx / width()), (float) (my / height()));
			return true;
		}
		if (event.button() == 1) {
			looking = FreezeCam.active;
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (drawing && event.button() == 0) {
			MARKUP.extend((float) (event.x() / width()), (float) (event.y() / height()));
			return true;
		}
		if (looking && event.button() == 1) {
			FreezeCam.look(dx, dy);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (drawing) MARKUP.end();
		drawing = false;
		looking = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (FreezeCam.active) FreezeCam.speed = Math.max(1, Math.min(60, FreezeCam.speed * (scrollY > 0 ? 1.25 : 0.8)));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_Z && event.hasControlDown()) {
			MARKUP.undo();
			return true;
		}
		return super.keyPressed(event);
	}

	private int width() {
		return width;
	}

	private int height() {
		return height;
	}
}
