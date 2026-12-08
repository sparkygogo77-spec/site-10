package com.sparky.lanternring.client;

import com.sparky.lanternring.client.PanelCore.Rect;
import com.sparky.lanternring.client.PanelDraft.Tab;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The floating panel (J, 2026-12-06, "like the C-Panel"): one chat pane at a time (the chat whose status changed
 * last), a head with the chat's colour, code word and state, and five tabs: Chats, Ask, Notes, Try, Lab. Everything
 * is drawn fresh each frame and records its click zones as it goes, so the same code serves the HUD (no clicks), the
 * inventory and chest screens drawn over, and the free-cursor {@link PanelFocusScreen}. Replaces the coordinator book.
 */
public final class PanelView {
	private static final int BG = 0xE40E1124, BG2 = 0xFF171B33, LINE = 0xFF2C3358, INK = 0xFFE8ECF8, MUTED = 0xFF8E97B5, GOLD = 0xFFF2C14E,
			HOT = 0x55FFFFFF, OKC = 0xFF6AE29A, BADC = 0xFFFF6A6A;
	private static final int LH = 10;

	private record Zone(Rect r, Runnable left, Runnable right) {
	}

	private static final List<Zone> zones = new ArrayList<>();
	private static final PanelCore.Drag DRAG = new PanelCore.Drag();
	private static int scroll;
	private static Rect noteBox;
	private static int mx, my;
	private static boolean live;

	private PanelView() {
	}

	private static String clip(Font font, String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - font.width("..."))) + "...";
	}

	private static List<FormattedCharSequence> wrap(Font font, String s, int w) {
		return font.split(Component.literal(s), Math.max(20, w));
	}

	private static boolean over(Rect r) {
		return live && r.contains(mx, my);
	}

	private static void button(GuiGraphicsExtractor g, Font font, Rect r, String label, boolean on, Runnable left, Runnable right) {
		g.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), on ? BG2 : 0xFF11142A);
		g.outline(r.x(), r.y(), r.w(), r.h(), on && over(r) ? GOLD : LINE);
		String t = clip(font, label, r.w() - 4);
		g.text(font, t, r.x() + (r.w() - font.width(t)) / 2, r.y() + (r.h() - 8) / 2, on ? INK : MUTED, false);
		if (on) zones.add(new Zone(r, left, right));
	}

	/**
	 * Draws the panel. {@code interactive} is true when a cursor is free (inventory, container or focus screen):
	 * zones are recorded and hovers show. In the HUD it is a plain picture.
	 */
	public static void draw(GuiGraphicsExtractor g, Minecraft mc, int sw, int sh, int mouseX, int mouseY, boolean interactive) {
		PanelSettings s = PanelSettings.get();
		if (!s.shown) return;
		Font font = mc.font;
		PanelDraft d = PanelDraft.DRAFT;
		zones.clear();
		noteBox = null;
		hoverHelp = null;
		if (!d.status.isEmpty() && System.currentTimeMillis() - d.statusAt > 9000 && !d.sending) d.status = "";
		live = interactive;
		mx = mouseX;
		my = mouseY;
		Rect r = PanelCore.rect(s, sw, sh);
		List<CoordHelper.Chat> chats = d.feed.chats();
		CoordHelper.Chat shown = d.pane.current(chats);
		int rim = shown == null ? LINE : shown.colour();
		g.fill(r.x() - 1, r.y() - 1, r.x() + r.w() + 1, r.y() + r.h() + 1, rim);
		g.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), BG);

		// Head: the chat's colour disc, its code word, its state; steps to the other chats; hide.
		g.fill(r.x(), r.y(), r.x() + r.w(), r.y() + PanelCore.HEAD, BG2);
		int disc = shown == null ? MUTED : shown.colour();
		g.fill(r.x() + 4, r.y() + 3, r.x() + 12, r.y() + 11, disc);
		g.outline(r.x() + 4, r.y() + 3, 8, 8, 0xFF000000);
		String title = shown == null ? "No chats" : shown.code();
		String word = shown == null ? "" : shown.stateWord();
		int room = r.w() - 62;
		String head = clip(font, title, room - font.width(word) - 6);
		g.text(font, head, r.x() + 16, r.y() + 4, INK, false);
		if (shown != null) g.text(font, word, r.x() + 16 + font.width(head) + 5, r.y() + 4, disc, false);
		if (chats.size() > 1) {
			int bx = r.x() + r.w() - 54;
			button(g, font, new Rect(bx, r.y() + 2, 10, 11), "<", true, () -> d.pane.step(chats, -1), () -> d.pane.step(chats, 1));
			String of = (d.pane.index(chats) + 1) + "/" + chats.size();
			g.text(font, of, bx + 12, r.y() + 4, MUTED, false);
			button(g, font, new Rect(bx + 14 + font.width(of), r.y() + 2, 10, 11), ">", true, () -> d.pane.step(chats, 1), () -> d.pane.step(chats, -1));
		}
		button(g, font, new Rect(r.x() + r.w() - 12, r.y() + 2, 10, 11), "x", true, () -> {
			s.shown = false;
			s.save();
			d.typing = false;
		}, null);

		// Tabs.
		int ty = r.y() + PanelCore.HEAD, tw = r.w() / Tab.values().length;
		Tab tab = d.tab();
		for (Tab t : Tab.values()) {
			int tx = r.x() + t.ordinal() * tw;
			Rect tr = new Rect(tx, ty, tw, PanelCore.TABS);
			boolean on = t == tab;
			g.fill(tx, ty, tx + tw, ty + PanelCore.TABS, on ? BG : 0xFF10132A);
			if (on) g.fill(tx + 2, ty + PanelCore.TABS - 2, tx + tw - 2, ty + PanelCore.TABS, rim);
			String label = t.label + (t == Tab.ASK && !d.feed.questions().isEmpty() ? " " + d.feed.questions().size() : "");
			int col = on ? INK : over(tr) ? GOLD : t == Tab.ASK && !d.feed.questions().isEmpty() ? BADC : MUTED;
			g.text(font, label, tx + (tw - font.width(label)) / 2, ty + 3, col, false);
			zones.add(new Zone(tr, () -> {
				d.setTab(t);
				scroll = 0;
				d.typing = false;
			}, null));
		}

		Rect body = new Rect(r.x() + 5, ty + PanelCore.TABS + 3, r.w() - 10, PanelCore.BODY - 4);
		switch (tab) {
			case CHATS -> drawChats(g, mc, font, body, shown);
			case ASK -> drawAsk(g, mc, font, body);
			case NOTES -> drawNotes(g, mc, font, body);
			case TRY -> drawTry(g, mc, font, body);
			case LAB -> drawLab(g, mc, font, body);
		}

		// Foot: what just happened, else the feed's trouble, else how to click.
		int fy = r.y() + r.h() - PanelCore.FOOT + 2;
		g.fill(r.x(), r.y() + r.h() - PanelCore.FOOT, r.x() + r.w(), r.y() + r.h(), BG2);
		String foot;
		int fc;
		if (hoverHelp != null) {
			foot = hoverHelp;
			fc = MUTED;
		} else if (!d.status.isEmpty()) {
			foot = d.status;
			fc = d.statusColour;
		} else if (!d.feed.error().isEmpty()) {
			foot = d.feed.error();
			fc = BADC;
		} else {
			foot = interactive ? "Wheel steps chats. Drag the top to move." : "` frees the cursor to click";
			fc = MUTED;
		}
		g.text(font, clip(font, foot, r.w() - 8), r.x() + 4, fy, fc, false);
	}

	// ---- the pages

	private static void drawChats(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b, CoordHelper.Chat c) {
		PanelDraft d = PanelDraft.DRAFT;
		int x = b.x(), y = b.y();
		if (c == null) {
			String why = d.feed.error().isEmpty() ? "No working chats right now." : d.feed.error();
			for (FormattedCharSequence line : wrap(font, why, b.w())) {
				g.text(font, line, x, y, MUTED, false);
				y += LH;
			}
			return;
		}
		String model = c.model().isEmpty() ? "" : "  " + c.model();
		String steps = c.budget() > 0 ? c.steps() + "/" + c.budget() + " steps" : c.steps() > 0 ? c.steps() + " steps" : "";
		g.text(font, clip(font, steps + model, b.w() - 40), x, y, MUTED, false);
		if (c.questions() > 0) {
			String q = c.questions() + (c.questions() == 1 ? " question" : " questions");
			int qw = font.width(q) + 6;
			button(g, font, new Rect(x + b.w() - qw, y - 2, qw, 11), q, true, () -> PanelDraft.DRAFT.setTab(Tab.ASK), null);
		}
		y += LH + 1;
		// The context ring of the C-Panel, as a bar: how full this chat's memory is.
		int barW = b.w() - 30;
		g.fill(x, y + 1, x + barW, y + 6, 0xFF1B1F3D);
		int fill = Math.max(0, Math.min(barW, barW * c.contextPct() / 100));
		g.fill(x, y + 1, x + fill, y + 6, c.contextPct() >= 80 ? BADC : c.colour());
		g.text(font, c.contextPct() + "%", x + barW + 4, y, MUTED, false);
		y += LH;
		for (CoordDisk.Running run : d.running) {
			if (!run.session().equalsIgnoreCase(c.code())) continue;
			g.text(font, clip(font, "Running: " + run.purpose() + (run.port() > 0 ? " (:" + run.port() + ")" : ""), b.w()), x, y, 0xFF7FB6FF, false);
			y += LH;
			break;
		}
		List<String> logs = c.logs();
		for (String l : logs.subList(Math.max(0, logs.size() - 3), logs.size())) {
			g.text(font, clip(font, l, b.w()), x, y, MUTED, false);
			y += LH;
		}
		y += 2;
		int bottom = b.y() + b.h() - 14;
		List<String> words = new ArrayList<>();
		if (!c.note().isEmpty()) words.add(c.note());
		if (!c.last().isEmpty()) words.add(c.last());
		if (words.isEmpty()) for (String l : c.lines()) if (!l.isEmpty()) words.add(l);
		for (String text : words.size() > 2 ? words.subList(words.size() - 2, words.size()) : words) {
			for (FormattedCharSequence line : wrap(font, text, b.w())) {
				if (y + LH > bottom) break;
				g.text(font, line, x, y, INK, false);
				y += LH;
			}
		}
		button(g, font, new Rect(x, b.y() + b.h() - 12, b.w(), 12), "Say something to " + c.code(), true, () -> {
			d.target = c.id();
			d.setTab(Tab.NOTES);
		}, null);
	}

	private static void drawAsk(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		PanelDraft d = PanelDraft.DRAFT;
		List<CoordHelper.Question> qs = d.feed.questions();
		int x = b.x(), y = b.y();
		if (qs.isEmpty()) {
			g.text(font, "No open questions.", x, y, MUTED, false);
			return;
		}
		CoordHelper.Question q = PanelSend.question();
		int qi = qs.indexOf(q);
		if (qs.size() > 1) {
			button(g, font, new Rect(x, y - 1, 10, 11), "<", true, () -> stepQuestion(qs, qi, -1), () -> stepQuestion(qs, qi, 1));
			button(g, font, new Rect(x + 12, y - 1, 10, 11), ">", true, () -> stepQuestion(qs, qi, 1), () -> stepQuestion(qs, qi, -1));
			g.text(font, (qi + 1) + "/" + qs.size() + "  " + clip(font, q.about(), b.w() - 70), x + 26, y, MUTED, false);
		} else {
			g.text(font, clip(font, q.about(), b.w()), x, y, MUTED, false);
		}
		y += LH + 1;
		int n = 0;
		for (FormattedCharSequence line : wrap(font, q.question(), b.w())) {
			if (n++ >= 3) break;
			g.text(font, line, x, y, INK, false);
			y += LH;
		}
		y += 2;
		int rows = Math.max(1, (b.y() + b.h() - 14 - y) / 11);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, q.options().size() - rows)));
		for (int i = 0; i < rows && i + scroll < q.options().size(); i++) {
			CoordHelper.Option o = q.options().get(i + scroll);
			boolean on = d.picked.contains(o.key());
			button(g, font, new Rect(x, y, b.w(), 10), (on ? "[x] " : "[ ] ") + o.label(), true, () -> {
				if (!q.multi()) d.picked.clear();
				if (!d.picked.remove(o.key())) d.picked.add(o.key());
			}, null);
			y += 11;
		}
		button(g, font, new Rect(x, b.y() + b.h() - 12, b.w(), 12), d.picked.isEmpty() ? "Pick an option, then send" : "Send answer: " + String.join(", ", d.picked),
				!d.picked.isEmpty(), () -> PanelSend.sendAnswer(mc), null);
	}

	private static void stepQuestion(List<CoordHelper.Question> qs, int from, int dir) {
		PanelDraft d = PanelDraft.DRAFT;
		d.selectedQuestion = qs.get(Math.floorMod(from + dir, qs.size())).id();
		d.picked.clear();
		scroll = 0;
	}

	private static void drawBox(GuiGraphicsExtractor g, Font font, Rect box, String placeholder) {
		PanelDraft d = PanelDraft.DRAFT;
		g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), 0xFF0A0C1C);
		g.outline(box.x(), box.y(), box.w(), box.h(), d.typing ? GOLD : LINE);
		noteBox = box;
		String shown = d.note + (d.typing && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (d.note.isEmpty() && !d.typing) {
			g.text(font, clip(font, placeholder, box.w() - 6), box.x() + 3, box.y() + 3, MUTED, false);
			return;
		}
		List<FormattedCharSequence> lines = wrap(font, shown, box.w() - 6);
		int fit = Math.max(1, (box.h() - 4) / LH);
		for (int i = Math.max(0, lines.size() - fit), row = 0; i < lines.size(); i++, row++) {
			g.text(font, lines.get(i), box.x() + 3, box.y() + 3 + row * LH, INK, false);
		}
	}

	private static void drawNotes(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		PanelDraft d = PanelDraft.DRAFT;
		int x = b.x(), y = b.y();
		CoordHelper.Chat t = PanelSend.target();
		button(g, font, new Rect(x, y - 1, b.w(), 11), "To: " + (t == null ? "(no chat)" : t.code()) + "  (click to change)", true, PanelSend::cycleTarget, null);
		y += 13;
		drawBox(g, font, new Rect(x, y, b.w(), 44), "Click here, then type your note");
		y += 46;
		g.text(font, d.picture == null ? "No picture yet." : "Picture ready: " + d.pictureInfo, x, y, d.picture == null ? MUTED : OKC, false);
		y += LH + 1;
		int w3 = (b.w() - 6) / 3;
		button(g, font, new Rect(x, y, w3, 12), d.picture == null ? "Snap" : "Snap again", true, () -> snap(mc), null);
		button(g, font, new Rect(x + w3 + 3, y, w3, 12), "Draw", true, () -> draw(mc), null);
		button(g, font, new Rect(x + (w3 + 3) * 2, y, w3, 12), "Send", !d.sending, () -> PanelSend.sendNote(mc), null);
	}

	private static void drawTry(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		PanelDraft d = PanelDraft.DRAFT;
		int x = b.x(), y = b.y();
		if (d.tries.isEmpty()) {
			for (FormattedCharSequence line : wrap(font, "Nothing to try yet. A lane writes handovers/open/<lane>-try.json and its tries show here.", b.w())) {
				g.text(font, line, x, y, MUTED, false);
				y += LH;
			}
			return;
		}
		CoordDisk.Try t = PanelSend.tryItem();
		int ti = d.tries.indexOf(t);
		if (d.tries.size() > 1) {
			button(g, font, new Rect(x, y - 1, 10, 11), "<", true, () -> stepTry(ti, -1), () -> stepTry(ti, 1));
			button(g, font, new Rect(x + 12, y - 1, 10, 11), ">", true, () -> stepTry(ti, 1), () -> stepTry(ti, -1));
		}
		String v = d.verdicts.get(t.key());
		// TESTVIEW: a try that names a live test gets Watch: the test plays beside you (/lrtest <name>), F7 freezes it.
		boolean watch = !t.test().isEmpty() && mc.player != null;
		if (watch) button(g, font, new Rect(x + b.w() - 36, y - 1, 36, 11), "Watch", true, () -> mc.player.connection.sendCommand("lrtest " + t.test()), null);
		g.text(font, clip(font, (ti + 1) + "/" + d.tries.size() + "  " + t.lane() + " - try " + t.n() + (v == null ? "" : "  [" + v + "]"), b.w() - 26 - (watch ? 40 : 0)), x + 26, y, v == null ? MUTED : v.equals("pass") ? OKC : BADC, false);
		y += LH + 2;
		int n = 0;
		for (FormattedCharSequence line : wrap(font, t.text(), b.w())) {
			if (n++ >= 3) break;
			g.text(font, line, x, y, INK, false);
			y += LH;
		}
		n = 0;
		for (FormattedCharSequence line : wrap(font, "Should: " + t.expect(), b.w())) {
			if (n++ >= 2) break;
			g.text(font, line, x, y, MUTED, false);
			y += LH;
		}
		int by = b.y() + b.h() - 12;
		drawBox(g, font, new Rect(x, by - 17, b.w(), 15), d.picture == null ? "Note (optional)" : "Picture ready: " + d.pictureInfo);
		int w4 = (b.w() - 9) / 4;
		button(g, font, new Rect(x, by, w4, 12), "Pass", !d.sending, () -> PanelSend.sendTry(mc, "pass"), null);
		button(g, font, new Rect(x + (w4 + 3), by, w4, 12), "Fail", !d.sending, () -> PanelSend.sendTry(mc, "fail"), null);
		button(g, font, new Rect(x + (w4 + 3) * 2, by, w4, 12), "Snap", true, () -> snap(mc), null);
		button(g, font, new Rect(x + (w4 + 3) * 3, by, w4, 12), "Note", !d.sending, () -> PanelSend.sendTry(mc, "note"), null);
	}

	private static void stepTry(int from, int dir) {
		PanelDraft d = PanelDraft.DRAFT;
		d.selectedTry = d.tries.get(Math.floorMod(from + dir, d.tries.size())).key();
	}

	private static String hoverHelp;

	private static void drawLab(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		PanelSettings ps = PanelSettings.get();
		List<LabPage.Row> rows = LabPage.rows(ps, LabSettings.get(),
				gr -> Component.translatable("lab.lanternring.tab." + gr.name().toLowerCase(java.util.Locale.ROOT)).getString());
		int vis = Math.max(1, (b.h() - 16) / 11);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - vis)));
		int x = b.x(), chip = 62;
		for (int i = 0; i < vis && i + scroll < rows.size(); i++) {
			LabPage.Row r = rows.get(i + scroll);
			int y = b.y() + i * 11;
			if (r.header()) {
				Rect hr = new Rect(x, y, b.w(), 10);
				g.fill(hr.x(), hr.y(), hr.x() + hr.w(), hr.y() + hr.h(), over(hr) ? 0xFF262C55 : BG2);
				g.text(font, clip(font, (ps.isFolded(r.group()) ? "+ " : "- ") + r.title(), b.w() - 4), x + 3, y + 1, GOLD, false);
				zones.add(new Zone(hr, () -> ps.toggleFold(r.group()), null));
			} else {
				Rect row = new Rect(x, y, b.w(), 10);
				g.text(font, clip(font, r.title(), b.w() - chip - 8), x + 3, y + 1, over(row) ? INK : 0xFFC8CEE6, false);
				Rect cr = new Rect(x + b.w() - chip, y, chip, 10);
				button(g, font, cr, r.value().get() + (r.pick() ? " *" : ""), true, () -> r.step().accept(1), () -> r.step().accept(-1));
				if (over(row)) hoverHelp = r.help();
			}
		}
		int by = b.y() + b.h() - 12, w3 = (b.w() - 6) / 3;
		button(g, font, new Rect(x, by, w3, 12), "Reset", true, () -> {
			LabSettings.get().resetToPicks(LabSettings.OPTIONS);
			LabSettings.get().save();
			PanelDraft.DRAFT.say("Every row is back to your pick.", OKC);
		}, null);
		button(g, font, new Rect(x + w3 + 3, by, w3, 12), "Copy report", true, () -> {
			mc.keyboardHandler.setClipboard(LabSettings.get().report());
			PanelDraft.DRAFT.say("The report is on your clipboard.", OKC);
		}, null);
		button(g, font, new Rect(x + (w3 + 3) * 2, by, w3, 12), "Full Lab", true, () -> mc.setScreenAndShow(new RingLabScreen(new PanelFocusScreen())), null);
	}

	// ---- what the buttons do that need the game

	/** Steps the panel aside, takes the picture of the game, and comes back with it attached (Notes page). */
	public static void snap(Minecraft mc) {
		PanelDraft d = PanelDraft.DRAFT;
		d.where = PanelDraft.where(mc);
		d.typing = false;
		d.setTab(d.tab() == Tab.TRY ? Tab.TRY : Tab.NOTES);
		PanelDraft.Snap.start();
		mc.setScreenAndShow(null);
	}

	/** Freezes the game and opens the pen over it (single player). */
	public static void draw(Minecraft mc) {
		PanelDraft.DRAFT.typing = false;
		mc.setScreenAndShow(null);
		MarkupScreen.open(mc, false);
	}

	// ---- input

	/** True when a click at this point is the panel's: it handles it and the screen under must not. */
	public static boolean click(Minecraft mc, int sw, int sh, double x, double y, int button) {
		PanelSettings s = PanelSettings.get();
		if (!PanelCore.takesClick(s, sw, sh, x, y)) {
			PanelDraft.DRAFT.typing = false;
			return false;
		}
		PanelDraft d = PanelDraft.DRAFT;
		for (int i = zones.size() - 1; i >= 0; i--) {
			Zone z = zones.get(i);
			if (z.r.contains(x, y)) {
				Runnable run = button == 1 && z.right != null ? z.right : z.left;
				if (run != null) run.run();
				d.typing = false;
				return true;
			}
		}
		if (noteBox != null && noteBox.contains(x, y)) {
			d.typing = true;
			return true;
		}
		d.typing = false;
		if (PanelCore.onHandle(s, sw, sh, x, y)) DRAG.begin(s, sw, sh, x, y);
		return true;
	}

	public static boolean drag(int sw, int sh, double x, double y) {
		if (!DRAG.active) return false;
		DRAG.move(PanelSettings.get(), sw, sh, x, y);
		return true;
	}

	public static boolean release() {
		if (!DRAG.active) return false;
		DRAG.end(PanelSettings.get());
		return true;
	}

	/** The wheel over the panel: steps the chats on the Chats page, scrolls the lists elsewhere. */
	public static boolean scroll(int sw, int sh, double x, double y, double dy) {
		PanelSettings s = PanelSettings.get();
		if (!PanelCore.takesClick(s, sw, sh, x, y)) return false;
		PanelDraft d = PanelDraft.DRAFT;
		int dir = (int) -Math.signum(dy);
		if (d.tab() == Tab.CHATS) d.pane.step(d.feed.chats(), dir);
		else scroll = Math.max(0, scroll + dir);
		return true;
	}

	/** Keys while the note box has the keyboard. Returns true when consumed (so E does not close the inventory). */
	public static boolean key(Minecraft mc, KeyEvent e) {
		PanelDraft d = PanelDraft.DRAFT;
		if (!d.typing) return false;
		int k = e.key();
		boolean ctrl = (e.modifiers() & 2) != 0;
		if (k == 256) {
			d.typing = false;
		} else if (k == 259) {
			if (!d.note.isEmpty()) d.note = d.note.substring(0, d.note.length() - 1);
		} else if (k == 257 || k == 335) {
			if (d.tab() == Tab.TRY) PanelSend.sendTry(mc, "note");
			else PanelSend.sendNote(mc);
			d.typing = false;
		} else if (ctrl && k == 86) {
			String clip = mc.keyboardHandler.getClipboard();
			if (clip != null) d.note = (d.note + CoordHelper.plain(clip)).substring(0, Math.min(2000, (d.note + CoordHelper.plain(clip)).length()));
		}
		return true;
	}

	public static boolean typed(CharacterEvent e) {
		PanelDraft d = PanelDraft.DRAFT;
		if (!d.typing) return false;
		int c = e.codepoint();
		if (c >= 32 && c != 127 && d.note.length() < 2000) d.note += new String(Character.toChars(c));
		return true;
	}
}
