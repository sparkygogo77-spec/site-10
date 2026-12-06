package com.sparky.lanternring.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The compact panel (J, 2026-12-06): the book's pages as a narrow column at the right edge. In SIDE mode it is drawn
 * while you play and you can only click it while the inventory is open; in DOCK mode it shows beside the E screen
 * only. Chats, questions, tries and the Ring Lab rows are listed; a click on a chat, question or try opens the full
 * book on it, and a click on a Lab row steps its take (right click goes back).
 */
public final class SidePanel {
	public static final int W = 158, TOP = 6, ROW = 11, TABS_H = 14, MAX_ROWS = 11;
	private static final String[] TABS = {"CHATS", "QUESTIONS", "TRY", "LAB"};
	private static final String[] NAMES = {"Chats", "Ask", "Try", "Lab"};
	private static int scroll;

	private SidePanel() {
	}

	private record Item(String text, int colour, Runnable run, Runnable back) {
	}

	/** Where the panel is for a screen of this width. */
	public static int left(int screenW) {
		return screenW - W - 4;
	}

	private static List<Item> items(Minecraft mc, Font font) {
		List<Item> out = new ArrayList<>();
		CoordBookScreen.Draft d = CoordBookScreen.DRAFT;
		switch (PanelSettings.get().sideTab) {
			case "QUESTIONS" -> {
				for (CoordHelper.Question q : d.feed.questions()) {
					out.add(new Item(q.question(), 0xFFEFE2C0, () -> {
						d.selectedQuestion = q.id();
						open(mc, CoordBookScreen.Tab.QUESTIONS);
					}, null));
				}
				if (out.isEmpty()) out.add(new Item("No open questions.", 0xFF9A8A6A, null, null));
			}
			case "TRY" -> {
				for (CoordDisk.Try t : d.tries) {
					out.add(new Item(t.lane() + ": " + t.text(), 0xFFEFE2C0, () -> {
						d.selectedTry = t.key();
						open(mc, CoordBookScreen.Tab.TRY);
					}, null));
				}
				if (out.isEmpty()) out.add(new Item("Nothing to try yet.", 0xFF9A8A6A, null, null));
			}
			case "LAB" -> {
				for (LabPage.Row r : LabPage.rows(PanelSettings.get(), LabSettings.get(), g -> Component.translatable("lab.lanternring.tab." + g.name().toLowerCase(java.util.Locale.ROOT)).getString())) {
					if (r.header()) continue;
					out.add(new Item(r.title() + ": " + r.value().get() + (r.pick() ? " *" : ""), 0xFFB5E8A0, () -> r.step().accept(1), () -> r.step().accept(-1)));
				}
			}
			default -> {
				for (CoordHelper.Chat c : d.feed.chats()) {
					out.add(new Item(c.code() + "  " + c.stateWord(), c.colour(), () -> {
						d.selectedChat = c.id();
						open(mc, CoordBookScreen.Tab.CHATS);
					}, null));
				}
				if (out.isEmpty()) out.add(new Item(d.feed.error().isEmpty() ? "No working chats." : d.feed.error(), 0xFF9A8A6A, null, null));
			}
		}
		return out;
	}

	private static void open(Minecraft mc, CoordBookScreen.Tab tab) {
		CoordBookScreen.DRAFT.tab = tab;
		PanelHost.openBook(mc);
	}

	public static void draw(GuiGraphicsExtractor g, Minecraft mc, int screenW, int mouseX, int mouseY, boolean clickable) {
		Font font = mc.font;
		List<Item> items = items(mc, font);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, items.size() - MAX_ROWS)));
		int x = left(screenW), shown = Math.min(MAX_ROWS, items.size() - scroll);
		int h = TABS_H + 4 + shown * ROW + 14;
		g.fill(x - 3, TOP - 3, x + W + 3, TOP + h + 3, 0xFF5A3A1E);
		g.fill(x, TOP, x + W, TOP + h, 0xEEEFE2C0);
		int tw = W / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			boolean on = TABS[i].equals(PanelSettings.get().sideTab);
			g.fill(x + i * tw, TOP, x + (i + 1) * tw, TOP + TABS_H, on ? 0xFFB88A2E : 0xFFD9C79A);
			g.text(font, NAMES[i], x + i * tw + (tw - font.width(NAMES[i])) / 2, TOP + 3, 0xFF2B2113, false);
		}
		for (int i = 0; i < shown; i++) {
			Item it = items.get(i + scroll);
			int y = TOP + TABS_H + 3 + i * ROW;
			boolean hot = clickable && it.run != null && mouseX >= x && mouseX < x + W && mouseY >= y && mouseY < y + ROW;
			if (hot) g.fill(x + 1, y - 1, x + W - 1, y + ROW - 1, 0x66B88A2E);
			g.text(font, font.plainSubstrByWidth(it.text, W - 8), x + 4, y, it.colour == 0xFFEFE2C0 || it.colour == 0xFFB5E8A0 ? 0xFF2B2113 : it.colour, false);
		}
		String foot = clickable ? "Click a row. Wheel scrolls." : "Open inventory (E) to click";
		g.text(font, font.plainSubstrByWidth(foot, W - 8), x + 4, TOP + h - 10, 0xFF7A6A4A, false);
	}

	/** Returns true when the click landed on the panel (so the inventory should not also take it). */
	public static boolean click(Minecraft mc, int screenW, double mx, double my, int button) {
		int x = left(screenW);
		List<Item> items = items(mc, mc.font);
		int shown = Math.min(MAX_ROWS, items.size() - scroll);
		int h = TABS_H + 4 + shown * ROW + 14;
		if (mx < x || mx >= x + W || my < TOP || my >= TOP + h) return false;
		if (my < TOP + TABS_H) {
			int i = Math.min(TABS.length - 1, (int) ((mx - x) / (W / TABS.length)));
			PanelSettings.get().sideTab = TABS[i];
			PanelSettings.get().save();
			scroll = 0;
			return true;
		}
		int row = (int) ((my - TOP - TABS_H - 3) / ROW) + scroll;
		if (row >= 0 && row < items.size()) {
			Item it = items.get(row);
			Runnable r = button == 1 && it.back != null ? it.back : it.run;
			if (r != null) r.run();
		}
		return true;
	}

	public static boolean scroll(Minecraft mc, int screenW, double mx, double my, double dy) {
		int x = left(screenW);
		if (mx < x || mx >= x + W || my < TOP) return false;
		scroll = Math.max(0, scroll - (int) Math.signum(dy));
		return true;
	}
}
