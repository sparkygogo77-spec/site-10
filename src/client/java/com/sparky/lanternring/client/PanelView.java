package com.sparky.lanternring.client;

import com.sparky.lanternring.animmap.AnimMap;
import com.sparky.lanternring.animmap.AnimQueue;
import com.sparky.lanternring.client.PanelCore.Rect;
import com.sparky.lanternring.NewThings;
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
		// 🔬 LABFIX (J, note 316): the pages that live on this PC (New, Try, Lab, Anims) work with no Helper; with no chat to
		// show, the head names the page instead of "No chats".
		boolean local = !PanelDraft.DRAFT.tab().needsHelper();
		String title = shown == null ? local ? PanelDraft.DRAFT.tab().label + " · on this PC" : "No chats yet" : shown.code();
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
			case NEW -> drawNew(g, mc, font, body);
			case CHATS -> drawChats(g, mc, font, body, shown);
			case ASK -> drawAsk(g, mc, font, body);
			case NOTES -> drawNotes(g, mc, font, body);
			case TRY -> drawTry(g, mc, font, body);
			case LAB -> drawLab(g, mc, font, body);
			case ANIM -> drawAnims(g, mc, font, body);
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
		} else if (!d.feed.error().isEmpty() && tab.needsHelper()) {
			foot = d.feed.error();
			fc = BADC;
		} else if (!d.feed.error().isEmpty()) {
			// Plain words: this page works now; only the chat pages wait for the Helper.
			foot = "Saved on this PC. Chats need the Helper.";
			fc = MUTED;
		} else {
			foot = interactive ? "Wheel steps chats. Drag the top to move." : "` frees the cursor to click";
			fc = MUTED;
		}
		g.text(font, clip(font, foot, r.w() - 8), r.x() + 4, fy, fc, false);
	}

	// ---- the pages

	/** The new things still to try, one task each; a done one drops off by itself. The wheel scrolls. */
	private static void drawNew(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		List<NewThings.Thing> open = mc.player == null ? List.of() : NewThings.open(mc.player);
		if (open.isEmpty()) {
			g.text(font, mc.player == null ? "Join a world to see what is new." : "All new things tried.", b.x(), b.y(), MUTED, false);
			return;
		}
		scroll = Math.max(0, Math.min(scroll, open.size() - 1));
		g.text(font, open.size() + " to try" + (scroll > 0 ? "  (" + scroll + " above)" : ""), b.x(), b.y(), GOLD, false);
		int y = b.y() + LH;
		for (int i = scroll; i < open.size(); i++) {
			List<FormattedCharSequence> lines = wrap(font, open.get(i).task(), b.w() - 8);
			if (y + lines.size() * LH > b.y() + b.h()) break;
			g.text(font, "-", b.x(), y, MUTED, false);
			for (FormattedCharSequence line : lines) {
				g.text(font, line, b.x() + 8, y, INK, false);
				y += LH;
			}
		}
	}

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
		int by = b.y() + b.h() - 12, w3 = (b.w() - 9) / 4;
		// 💚 RINGLAB: the Ring Powers lab, every power big with three feels each.
		button(g, font, new Rect(x + (w3 + 3) * 3, by, w3, 12), "Powers", true, () -> PowerLabScreen.open(mc), null);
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

	/** A chain row: a step, or one of the picked step's variations above / below it (dimmed). */
	private record ChainRow(int step, int variant, boolean dim) {
	}

	/**
	 * GAMEANIMMAP: the animation map of what he holds or looks at (the Builder's map, J's drawing of 6 Dec). Top row:
	 * one glyph per animation, universal first, a divider, the model's own. Under it the picked one's chain (begins,
	 * loop, ends); a step with variations shows the others above and below, dimmed, and the wheel cycles them. Clicking a
	 * step plays it on him in the world; + queues it; the bottom row plays the queue (F7 freezes it on its tick).
	 */
	private static void drawAnims(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		int x = b.x(), y = b.y();
		AnimMapClient.Target t = AnimMapClient.target(mc);
		AnimMap m = t == null ? null : t.map();
		if (m == null) {
			String what = t == null || t.key().isEmpty() ? "nothing" : t.key().replace('_', ' ');
			String msg = AnimMapClient.maps().isEmpty()
					? "No animation maps loaded." + (AnimMapClient.loadError.isEmpty() ? "" : " " + AnimMapClient.loadError)
					: "No map for " + what + " yet. Hold the ring, its lantern or the webshooters, or look at a mob that has one ("
							+ String.join(", ", AnimMapClient.maps().keySet()) + ").";
			for (FormattedCharSequence line : wrap(font, msg, b.w())) {
				if (y + LH > b.y() + b.h() - 14) break;
				g.text(font, line, x, y, MUTED, false);
				y += LH;
			}
			drawQueue(g, mc, font, b);
			return;
		}
		// Title: the thing, how he has it; hover names its links.
		String how = "  " + t.how();
		Rect title = new Rect(x, y, b.w(), 9);
		g.text(font, clip(font, m.name, b.w() - font.width(how)), x, y, INK, false);
		g.text(font, how, x + Math.min(font.width(m.name), b.w() - font.width(how)), y, MUTED, false);
		AnimMap.Anim a = AnimMapClient.anim(m);
		if (over(title) && a != null) {
			List<String> ls = new ArrayList<>();
			for (AnimMap.Link l : m.linksOf(a)) ls.add(l.from() + " " + l.type() + " " + l.to() + (l.guessed() ? "?" : ""));
			hoverHelp = ls.isEmpty() ? a.label() + ": no links yet" : String.join(" · ", ls);
		}
		y += LH + 1;

		// Top row: universal first, a divider, the model's own.
		int cx = x, own = m.firstOwn();
		for (int i = 0; i < m.anims.size(); i++) {
			AnimMap.Anim an = m.anims.get(i);
			if (i == own && i > 0) {
				g.fill(cx + 1, y, cx + 2, y + 12, LINE);
				cx += 4;
			}
			if (cx + 13 > x + b.w() - 26) break;
			Rect cr = new Rect(cx, y, 13, 12);
			boolean picked = a != null && an.id().equals(a.id());
			g.fill(cr.x(), cr.y(), cr.x() + cr.w(), cr.y() + cr.h(), picked ? 0xFF262C55 : 0xFF11142A);
			g.outline(cr.x(), cr.y(), cr.w(), cr.h(), picked ? GOLD : over(cr) ? INK : LINE);
			String gl = AnimMap.glyph(an.icon());
			g.text(font, gl, cr.x() + (13 - font.width(gl)) / 2 + 1, cr.y() + 2, an.made() ? (picked ? GOLD : INK) : 0xFF4A516E, false);
			if (an.fp()) g.fill(cr.x() + 10, cr.y() + 1, cr.x() + 12, cr.y() + 3, 0xFF7FB6FF);
			zones.add(new Zone(cr, () -> AnimMapClient.pickAnim(m, an), null));
			if (over(cr)) hoverHelp = an.label() + (an.made() ? "" : " (not made yet)") + (an.fp() ? " · first person" : "")
					+ (an.explain().isEmpty() ? "" : ": " + an.explain());
			cx += 14;
		}
		if (a != null && a.made()) button(g, font, new Rect(x + b.w() - 24, y, 24, 12), "+All", true, () -> AnimMapClient.enqueueChain(m, a), null);
		y += 14;

		if (a == null || !a.made()) {
			g.text(font, clip(font, (a == null ? "This map" : a.label()) + ": not made yet.", b.w()), x, y, MUTED, false);
			drawQueue(g, mc, font, b);
			return;
		}
		// The chain, the picked step lit, the others dimmed.
		int pick = AnimMapClient.step(a);
		List<ChainRow> rows = new ArrayList<>();
		for (int i = 0; i < a.chain().size(); i++) {
			AnimMap.Step s = a.chain().get(i);
			int v = AnimMapClient.variant(s);
			boolean stack = i == pick && s.variants().size() > 1;
			if (stack) rows.add(new ChainRow(i, Math.floorMod(v - 1, s.variants().size()), true));
			rows.add(new ChainRow(i, v, false));
			if (stack && s.variants().size() > 2) rows.add(new ChainRow(i, Math.floorMod(v + 1, s.variants().size()), true));
		}
		int fit = Math.max(1, (b.y() + b.h() - 15 - y) / 11);
		int first = 0;
		for (int i = 0; i < rows.size(); i++) if (rows.get(i).step() == pick && !rows.get(i).dim()) first = Math.max(0, Math.min(i - fit / 2, rows.size() - fit));
		for (int r = first; r < rows.size() && r < first + fit; r++) {
			ChainRow row = rows.get(r);
			AnimMap.Step s = a.chain().get(row.step());
			boolean picked = row.step() == pick;
			Rect rr = new Rect(x, y, b.w() - 12, 10);
			int ink;
			String text;
			if (row.dim()) {
				ink = 0xFF4E5675;
				text = "      " + s.variants().get(row.variant()).label();
				int st = row.step(), dir = r < rows.size() - 1 && rows.get(r + 1).step() == st && !rows.get(r + 1).dim() ? -1 : 1;
				zones.add(new Zone(rr, () -> AnimMapClient.cycleVariant(s, dir), null));
			} else {
				if (picked) g.fill(rr.x(), rr.y(), rr.x() + rr.w(), rr.y() + rr.h(), 0xFF1E2448);
				ink = picked ? INK : 0xFF6C7494;
				AnimMap.Variant v = row.variant() < 0 ? null : s.variants().get(row.variant());
				text = s.roleWord() + "  " + (v == null ? s.label() : "< " + v.label() + " " + (row.variant() + 1) + "/" + s.variants().size() + " >")
						+ (s.guessed() ? " ?" : "");
				int st = row.step();
				zones.add(new Zone(rr, () -> {
					if (picked && v != null) AnimMapClient.cycleVariant(s, 1);
					AnimMapClient.pickStep(a, st);
					AnimMapClient.preview(mc, a, s);
				}, () -> {
					if (picked && v != null) AnimMapClient.cycleVariant(s, -1);
					AnimMapClient.pickStep(a, st);
					AnimMapClient.preview(mc, a, s);
				}));
				if (over(rr)) hoverHelp = s.label() + " · " + s.seconds() + " s" + (s.guessed() ? " · guessed" : "")
						+ (s.sounds().isEmpty() ? "" : " · " + s.sounds().get(0).name());
			}
			// A thin line joins the chain's steps.
			if (!row.dim()) g.fill(x + 1, y + 10, x + 2, y + 11, LINE);
			g.text(font, clip(font, text, rr.w() - 3), x + 3, y + 1, ink, false);
			if (!row.dim()) button(g, font, new Rect(x + b.w() - 10, y, 10, 10), "+", true, () -> AnimMapClient.enqueue(m, a, s), null);
			y += 11;
		}
		drawQueue(g, mc, font, b);
	}

	/** The queue row: Play / Stop, clear, one numbered chip per queued step (click takes it out). */
	private static void drawQueue(GuiGraphicsExtractor g, Minecraft mc, Font font, Rect b) {
		AnimQueue q = AnimMapClient.QUEUE;
		int x = b.x(), by = b.y() + b.h() - 12;
		g.fill(x, by - 2, x + b.w(), by - 1, LINE);
		boolean run = q.running();
		button(g, font, new Rect(x, by, 26, 12), run ? "Stop" : "Play", !q.items().isEmpty(), AnimMapClient::playOrStop, null);
		if (q.items().isEmpty()) {
			g.text(font, clip(font, "Queue: + on a step", b.w() - 30), x + 30, by + 2, MUTED, false);
			return;
		}
		button(g, font, new Rect(x + 28, by, 10, 12), "x", true, q::clear, null);
		int cx = x + 41;
		for (int i = 0; i < q.items().size(); i++) {
			if (cx + 11 > x + b.w()) {
				g.text(font, "+" + (q.items().size() - i), cx, by + 2, MUTED, false);
				break;
			}
			AnimQueue.Item it = q.items().get(i);
			Rect cr = new Rect(cx, by, 11, 12);
			boolean now = run && q.playing() == i;
			g.fill(cr.x(), cr.y(), cr.x() + cr.w(), cr.y() + cr.h(), now ? 0xFF5A4A16 : 0xFF11142A);
			g.outline(cr.x(), cr.y(), cr.w(), cr.h(), now ? GOLD : over(cr) ? BADC : LINE);
			String n = String.valueOf((i + 1) % 10);
			g.text(font, n, cr.x() + (11 - font.width(n)) / 2 + 1, cr.y() + 2, now ? GOLD : INK, false);
			int idx = i;
			zones.add(new Zone(cr, () -> q.remove(idx), () -> q.remove(idx)));
			if (over(cr)) hoverHelp = (i + 1) + ". " + it.label() + " (" + it.ticks() + " ticks) · click takes it out";
			cx += 12;
		}
		if (run && hoverHelp == null) hoverHelp = q.label();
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
		else if (d.tab() == Tab.ANIM) {
			AnimMapClient.Target t = AnimMapClient.target(Minecraft.getInstance());
			if (t != null && t.map() != null) AnimMapClient.wheel(t.map(), dir);
		} else scroll = Math.max(0, scroll + dir);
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
