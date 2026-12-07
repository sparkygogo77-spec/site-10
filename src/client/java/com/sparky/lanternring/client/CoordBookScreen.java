package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The coordinator book (J, 2026-12-06): Polio's coordinator panel inside the game. One key opens it over the
 * world (the world keeps running); the same key closes it. Three pages: Chats (each working chat with its
 * red/blue/green state and last lines), Notes (type a note, or snap the game and send both) and Questions (pick
 * the options and answer). It talks to the Polio Helper on this PC through {@link CoordHelper}; when the Helper
 * is missing it says so on the page instead of breaking.
 */
public class CoordBookScreen extends Screen {
	public enum Tab {
		CHATS("Chats"), NOTES("Notes"), QUESTIONS("Questions"), TRY("Try"), LAB("Lab");

		final String label;

		Tab(String label) {
			this.label = label;
		}
	}

	/** What survives closing the book (a snap closes it for a moment), so a half-written note is never lost. */
	public static final class Draft {
		public Tab tab = Tab.CHATS;
		public String note = "";
		public String target = "";
		public String selectedChat = "";
		public String selectedQuestion = "";
		public final Set<String> picked = new LinkedHashSet<>();
		public String freeAnswer = "";
		public String picture;
		public String pictureInfo = "";
		public int pictureW, pictureH;
		public String where = "";
		public String status = "";
		public int statusColour = 0xFF555555;
		public CoordHelper.Feed feed = CoordHelper.Feed.failed("reading the Helper...");
		public long fedAt;
		public String selectedTry = "";
		public String activeOpt = "";
		public String confirmEnd = "";
		public String tweak = "";
		public java.util.List<CoordDisk.Try> tries = java.util.List.of();
		public java.util.List<CoordDisk.Running> running = java.util.List.of();
		public final java.util.Map<String, String> verdicts = new java.util.HashMap<>();
	}

	public static final Draft DRAFT = new Draft();
	private static final int PAPER = 0xFFEFE2C0, PAPER_DARK = 0xFFD9C79A, INK = 0xFF2B2113, COVER = 0xFF5A3A1E, GOLD = 0xFFB88A2E, MUTED = 0xFF7A6A4A;
	private static final int POLL_TICKS = 100;

	private final KeyMapping key;
	private final Draft d = DRAFT;
	private int bx, by, bw, bh, pageW;
	private int ticks;
	private int scroll;
	private MultiLineEditBox noteBox;
	private MultiLineEditBox answerBox;
	private boolean sending;
	private List<LabPage.Row> labRows = List.of();
	private static final int LAB_ROW = 22;

	public CoordBookScreen(KeyMapping key) {
		super(Component.literal("Coordinator book"));
		this.key = key;
	}

	@Override
	protected void init() {
		bw = Math.min(width - 12, 440);
		bh = Math.min(height - 12, 270);
		bx = (width - bw) / 2;
		by = (height - bh) / 2;
		pageW = (bw - 28) / 2;
		int tabW = Math.min(84, (bw - 24) / Tab.values().length);
		for (Tab t : Tab.values()) {
			int x = bx + 12 + t.ordinal() * (tabW + 3);
			addRenderableWidget(Button.builder(Component.literal(t == d.tab ? "> " + t.label + (t == Tab.QUESTIONS ? " " + d.feed.questions().size() : "") : t.label + (t == Tab.QUESTIONS ? " " + d.feed.questions().size() : "")), b -> {
				d.tab = t;
				scroll = 0;
				rebuildWidgets();
			}).bounds(x, by + 6, tabW, 16).build());
		}
		int rx = bx + 14 + pageW + 6, ry = by + 30, rw = pageW - 4;
		switch (d.tab) {
			case CHATS -> {
				if (selected() != null) {
					addRenderableWidget(Button.builder(Component.literal("Write a note to " + selected().code()), b -> {
						d.target = selected().id();
						d.tab = Tab.NOTES;
						rebuildWidgets();
					}).bounds(rx, by + bh - 28, rw, 16).build());
				}
			}
			case NOTES -> {
				int half = pageW - 4;
				noteBox = MultiLineEditBox.builder().setX(bx + 14).setY(by + 52).setPlaceholder(Component.literal("Type your note for the coordinator..."))
						.setTextColor(0xFFFFFFFF).build(font, half, bh - 100, Component.literal("Note"));
				noteBox.setCharacterLimit(4000);
				noteBox.setValue(d.note);
				noteBox.setValueListener(v -> d.note = v);
				addRenderableWidget(noteBox);
				setFocused(noteBox);
				addRenderableWidget(Button.builder(Component.literal("To: " + targetName() + "  (change)"), b -> {
					cycleTarget();
					rebuildWidgets();
				}).bounds(bx + 14, by + 30, half, 16).build());
				addRenderableWidget(Button.builder(Component.literal(d.picture == null ? "Snap the game" : "Snap again"), b -> snap())
						.bounds(rx, by + 52, rw, 16).build());
				if (d.picture != null) {
					addRenderableWidget(Button.builder(Component.literal("Drop the picture"), b -> {
						d.picture = null;
						d.pictureInfo = "";
						rebuildWidgets();
					}).bounds(rx, by + 72, rw, 16).build());
				}
				addRenderableWidget(Button.builder(Component.literal("Freeze the game and draw"), b -> freezeAndDraw())
							.bounds(rx, by + bh - 48, rw, 16).build());
					addRenderableWidget(Button.builder(Component.literal(d.picture == null ? "Send note" : "Send note + picture"), b -> sendNote())
						.bounds(rx, by + bh - 28, rw, 16).build());
			}
			case TRY -> {
				noteBox = MultiLineEditBox.builder().setX(bx + 14).setY(by + bh - 62).setPlaceholder(Component.literal("Note (optional)..."))
						.setTextColor(0xFFFFFFFF).build(font, pageW - 4, 36, Component.literal("Note"));
				noteBox.setCharacterLimit(2000);
				noteBox.setValue(d.note);
				noteBox.setValueListener(v -> d.note = v);
				addRenderableWidget(noteBox);
				if (tryItem() != null) {
					int half = (rw - 4) / 2;
					addRenderableWidget(Button.builder(Component.literal("Pass"), b -> sendTry("pass")).bounds(rx, by + bh - 46, half, 16).build());
					addRenderableWidget(Button.builder(Component.literal("Fail"), b -> sendTry("fail")).bounds(rx + half + 4, by + bh - 46, half, 16).build());
					int half2 = half;
					addRenderableWidget(Button.builder(Component.literal(d.picture == null ? "Snap the game" : "Snap again"), b -> snap()).bounds(rx, by + bh - 28, half2, 16).build());
					addRenderableWidget(Button.builder(Component.literal("Send note"), b -> sendTry("note")).bounds(rx + half + 4, by + bh - 28, half, 16).build());
				}
			}
			case LAB -> initLab();
			case QUESTIONS -> {
				CoordHelper.Question q = question();
				noteBox = MultiLineEditBox.builder().setX(bx + 14).setY(by + bh - 62).setPlaceholder(Component.literal("Tweak: your own words..."))
						.setTextColor(0xFFFFFFFF).build(font, pageW - 4, 36, Component.literal("Tweak"));
				noteBox.setCharacterLimit(1500);
				noteBox.setValue(d.tweak);
				noteBox.setValueListener(v -> d.tweak = v);
				addRenderableWidget(noteBox);
				if (q != null) {
					String active = activeKey(q);
					int cx = rx, cy = by + 30 + Math.min(3, wrapped(q.question(), rw).size()) * 10 + 4;
					for (CoordHelper.Option o : q.options()) {
						if (cx + 20 > rx + rw) break;
						boolean on = o.key().equals(active), picked = d.picked.contains(o.key());
						addRenderableWidget(Button.builder(Component.literal((picked ? "+" : "") + (on ? "[" + o.key() + "]" : o.key())), b -> {
							d.activeOpt = o.key();
							rebuildWidgets();
						}).bounds(cx, cy, 20, 16).build());
						cx += 21;
					}
					int third = (rw - 8) / 3;
					String pk = q.multi() ? (d.picked.contains(active) ? "- Unpick " : "+ Pick ") + active : "Pick " + active;
					addRenderableWidget(Button.builder(Component.literal(pk), b -> pick()).bounds(rx, by + bh - 46, third, 16).build());
					addRenderableWidget(Button.builder(Component.literal("Tweak"), b -> tweak()).bounds(rx + third + 4, by + bh - 46, third, 16).build());
					addRenderableWidget(Button.builder(Component.literal("Skip"), b -> skip()).bounds(rx + 2 * (third + 4), by + bh - 46, third, 16).build());
					if (!d.picked.isEmpty()) {
						addRenderableWidget(Button.builder(Component.literal("Send answer: " + String.join(", ", d.picked)), b -> sendAnswer()).bounds(rx, by + bh - 28, rw, 16).build());
					}
				}
			}
		}
	}

	/** Closes the book and opens the markup over the frozen world (single player), pen only. */
	public void freezeAndDraw() {
		Minecraft mc = minecraft;
		onClose();
		MarkupScreen.open(mc, false);
	}

	private static String groupName(LabSettings.Group g) {
		return Component.translatable("lab.lanternring.tab." + g.name().toLowerCase(java.util.Locale.ROOT)).getString();
	}

	private int labVisible() {
		return Math.max(1, (bh - 66) / LAB_ROW);
	}

	/** The Ring Lab page: sections that fold, one plain line per row, a chip to step each take. */
	private void initLab() {
		labRows = LabPage.rows(PanelSettings.get(), LabSettings.get(), CoordBookScreen::groupName);
		int vis = labVisible();
		scroll = Math.max(0, Math.min(scroll, Math.max(0, labRows.size() - vis)));
		int right = bx + bw - 12, chipW = 96;
		for (int i = 0; i < vis && i + scroll < labRows.size(); i++) {
			LabPage.Row r = labRows.get(i + scroll);
			if (r.header()) continue;
			int y = by + 30 + i * LAB_ROW;
			addRenderableWidget(Button.builder(Component.literal("<"), b -> {
				r.step().accept(-1);
				rebuildWidgets();
			}).bounds(right - chipW - 32, y + 2, 14, 16).build());
			addRenderableWidget(Button.builder(Component.literal(clip(r.value().get() + (r.pick() ? " *" : ""), chipW - 8)), b -> {
				r.step().accept(1);
				rebuildWidgets();
			}).bounds(right - chipW - 16, y + 2, chipW, 16).build());
			addRenderableWidget(Button.builder(Component.literal(">"), b -> {
				r.step().accept(1);
				rebuildWidgets();
			}).bounds(right - 14, y + 2, 14, 16).build());
		}
		int w3 = (bw - 24 - 8) / 3, y = by + bh - 28;
		addRenderableWidget(Button.builder(Component.literal("Reset all to my picks"), b -> {
			LabSettings.get().resetToPicks(LabSettings.OPTIONS);
			LabSettings.get().save();
			note("Every row is back to your pick.", 0xFF1F7A3A);
			rebuildWidgets();
		}).bounds(bx + 12, y, w3, 16).build());
		addRenderableWidget(Button.builder(Component.literal("Copy my report"), b -> {
			minecraft.keyboardHandler.setClipboard(LabSettings.get().report());
			note("The report is on your clipboard.", 0xFF1F7A3A);
		}).bounds(bx + 12 + w3 + 4, y, w3, 16).build());
		addRenderableWidget(Button.builder(Component.literal("Full Lab (ratings, notes)"), b -> minecraft.setScreenAndShow(new RingLabScreen(new CoordBookScreen(key))))
				.bounds(bx + 12 + (w3 + 4) * 2, y, w3, 16).build());
	}

	private CoordHelper.Chat selected() {
		for (CoordHelper.Chat c : d.feed.chats()) if (c.id().equals(d.selectedChat)) return c;
		return d.feed.chats().isEmpty() ? null : d.feed.chats().get(0);
	}

	private void endChat(CoordHelper.Chat c) {
		note("Ending " + c.code() + "...", MUTED);
		CoordHelper.end(c.id()).thenAccept(r -> minecraft.execute(() -> {
			note(r.ok() ? "Ended " + c.code() + ": off the ring now." : "Not sent: " + r.error(), r.ok() ? 0xFF1F7A3A : 0xFFAA2222);
			if (r.ok()) refresh();
		}));
	}

	private CoordDisk.Try tryItem() {
		for (CoordDisk.Try t : d.tries) if (t.key().equals(d.selectedTry)) return t;
		return d.tries.isEmpty() ? null : d.tries.get(0);
	}

	/** A verdict (or a plain note) on one thing a lane asked J to try, with the snap if one is attached. */
	public void sendTry(String verdict) {
		CoordDisk.Try t = tryItem();
		if (t == null || sending) return;
		String words = d.note.trim();
		if (verdict.equals("note") && words.isEmpty() && d.picture == null) {
			note("Write something first.", 0xFFAA2222);
			return;
		}
		sending = true;
		String where = d.picture != null && !d.where.isEmpty() ? d.where : where(minecraft);
		String head = verdict.equals("note") ? "TRY NOTE" : "TRY " + verdict.toUpperCase(java.util.Locale.ROOT);
		String full = head + " - " + t.text() + (words.isEmpty() ? "" : "\n" + words) + "\n\n[from Minecraft: " + where + "]";
		String target = t.lane() + "-try";
		note("Sending...", MUTED);
		var future = d.picture == null ? CoordHelper.note(target, full)
				: CoordHelper.snapshot(target, full, "image/jpeg", d.picture, d.pictureW, d.pictureH, "Minecraft: " + where);
		future.thenAccept(r -> minecraft.execute(() -> {
			sending = false;
			if (r.ok()) {
				if (!verdict.equals("note")) d.verdicts.put(t.key(), verdict);
				d.note = "";
				d.picture = null;
				d.pictureInfo = "";
				note("Sent " + verdict + " for " + t.lane() + ".", 0xFF1F7A3A);
			} else {
				note("Not sent: " + r.error(), 0xFFAA2222);
			}
			if (minecraft.gui.screen() == this) rebuildWidgets();
		}));
	}

	private CoordHelper.Question question() {
		for (CoordHelper.Question q : d.feed.questions()) if (q.id().equals(d.selectedQuestion)) return q;
		return d.feed.questions().isEmpty() ? null : d.feed.questions().get(0);
	}

	/** Who a note goes to: the chosen chat, else the first coordinator, else the first chat. */
	private CoordHelper.Chat target() {
		for (CoordHelper.Chat c : d.feed.chats()) if (c.id().equals(d.target)) return c;
		for (CoordHelper.Chat c : d.feed.chats()) if (c.kind().equals("coordinator")) return c;
		return d.feed.chats().isEmpty() ? null : d.feed.chats().get(0);
	}

	private String targetName() {
		CoordHelper.Chat t = target();
		return t == null ? "(no chat)" : t.code();
	}

	private void cycleTarget() {
		List<CoordHelper.Chat> all = d.feed.chats();
		if (all.isEmpty()) return;
		int i = all.indexOf(target());
		d.target = all.get((i + 1) % all.size()).id();
	}

	private List<FormattedCharSequence> wrapped(String s, int w) {
		return font.split(Component.literal(s), Math.max(20, w));
	}

	private String clip(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")) + "...";
	}

	/** Where the player is and what is held: sent with every note so the coordinator can find the spot. */
	public static String where(Minecraft mc) {
		if (mc.player == null) return "in the menus";
		var p = mc.player.blockPosition();
		String held = mc.player.getMainHandItem().isEmpty() ? "empty hand" : mc.player.getMainHandItem().getHoverName().getString();
		return "x " + p.getX() + " y " + p.getY() + " z " + p.getZ() + " - holding " + held;
	}

	private void note(String text, int colour) {
		d.status = text;
		d.statusColour = colour;
	}

	public void sendNote() {
		CoordHelper.Chat t = target();
		String text = d.note.trim();
		if (t == null) {
			note("Needs a chat to send to: the Helper shows none yet.", 0xFFAA2222);
			return;
		}
		if (text.isEmpty() && d.picture == null) {
			note("Write something first.", 0xFFAA2222);
			return;
		}
		if (sending) return;
		sending = true;
		String where = d.picture != null && !d.where.isEmpty() ? d.where : where(minecraft);
		String full = (text.isEmpty() ? "(a picture from Minecraft)" : text) + "\n\n[from Minecraft: " + where + "]";
		note("Sending...", MUTED);
		var future = d.picture == null ? CoordHelper.say(t.id(), full)
				: CoordHelper.snapshot(t.id(), full, "image/jpeg", d.picture, d.pictureW, d.pictureH, "Minecraft: " + where);
		boolean withPicture = d.picture != null;
		future.thenAccept(r -> minecraft.execute(() -> {
			sending = false;
			String at = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
			if (r.ok()) {
				d.note = "";
				d.picture = null;
				d.pictureInfo = "";
				note("Sent to " + t.code() + " at " + at + (withPicture ? " with the picture" : "") + ".", 0xFF1F7A3A);
			} else {
				note("Not sent: " + r.error(), 0xFFAA2222);
			}
			if (minecraft.gui.screen() == this) rebuildWidgets();
		}));
	}

	private void refresh() {
		CoordHelper.fetch().thenAccept(f -> minecraft.execute(() -> {
			boolean changed = !f.equals(d.feed) || !CoordDisk.tries().equals(d.tries) || !CoordDisk.running().equals(d.running);
			d.feed = f;
			d.tries = CoordDisk.tries();
			d.running = CoordDisk.running();
			d.fedAt = System.currentTimeMillis();
			if (changed && minecraft.gui.screen() == this && !(getFocused() instanceof MultiLineEditBox)) rebuildWidgets();
		}));
	}

	// ---- the snap: the book steps aside, the game is captured, the book comes back with the picture attached

	public void snap() {
		d.where = where(minecraft);
		Snap.start(key);
		onClose();
	}

	/** Takes the picture a few ticks after the book has gone, then reopens it. */
	public static final class Snap {
		private static int wait = -1;
		private static KeyMapping key;

		private Snap() {
		}

		static void start(KeyMapping k) {
			key = k;
			wait = 4;
		}

		public static void tick(Minecraft mc) {
			if (wait < 0) return;
			if (mc.gui.screen() != null) return;
			if (--wait > 0) return;
			wait = -1;
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
				try (img) {
					encode(img);
				} catch (RuntimeException e) {
					DRAFT.status = "The picture failed: " + e.getMessage();
					DRAFT.statusColour = 0xFFAA2222;
				}
				mc.execute(() -> mc.setScreenAndShow(new CoordBookScreen(key)));
			});
		}

		/** Scales to at most 1280 wide and saves as JPEG under the Helper's 2 MB limit. */
		static void encode(NativeImage img) {
			encodeBuffered(ShotCapture.toBuffered(img));
		}

		/** The same, for a picture already in Java form (the markup's burned-in strokes). */
		public static void encodeBuffered(BufferedImage full) {
			int w = full.getWidth(), h = full.getHeight();
			int tw = Math.min(w, 1280), th = Math.max(1, h * tw / w);
			BufferedImage out = full;
			if (tw != w) {
				out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
				var g = out.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				g.drawImage(full, 0, 0, tw, th, null);
				g.dispose();
			}
			for (float q = 0.82f; q > 0.2f; q -= 0.15f) {
				byte[] bytes = jpeg(out, q);
				if (bytes.length * 4 / 3 + 8 < 1_900_000) {
					DRAFT.picture = Base64.getEncoder().encodeToString(bytes);
					DRAFT.pictureW = tw;
					DRAFT.pictureH = th;
					DRAFT.pictureInfo = tw + "x" + th + ", " + (bytes.length / 1024) + " KB";
					DRAFT.status = "Picture taken.";
					DRAFT.statusColour = 0xFF1F7A3A;
					return;
				}
			}
			DRAFT.status = "The picture is too big to send.";
			DRAFT.statusColour = 0xFFAA2222;
		}

		private static byte[] jpeg(BufferedImage image, float quality) {
			try {
				ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
				ImageWriteParam param = writer.getDefaultWriteParam();
				param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
				param.setCompressionQuality(quality);
				ByteArrayOutputStream bytes = new ByteArrayOutputStream();
				try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
					writer.setOutput(out);
					writer.write(null, new IIOImage(image, null, null), param);
				}
				writer.dispose();
				return bytes.toByteArray();
			} catch (java.io.IOException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	// ---- reading and drawing

	@Override
	public void tick() {
		super.tick();
		if (ticks++ % POLL_TICKS == 0) refresh();
	}

	@Override
	public void onClose() {
		d.selectedChat = selected() == null ? "" : selected().id();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		// The world stays visible: only a faint shade behind the book.
		g.fill(0, 0, width, height, 0x33000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(bx - 3, by - 3, bx + bw + 3, by + bh + 3, COVER);
		g.outline(bx - 3, by - 3, bw + 6, bh + 6, GOLD);
		g.fill(bx, by, bx + bw, by + bh, PAPER);
		int mid = bx + bw / 2;
		g.fill(mid - 1, by + 2, mid + 1, by + bh - 2, PAPER_DARK);
		g.fill(bx, by, bx + bw, by + 26, PAPER_DARK);
		int lx = bx + 14, ly = by + 30;
		switch (d.tab) {
			case CHATS -> drawChats(g, lx, ly, mouseX, mouseY);
			case NOTES -> drawNotes(g, lx, ly);
			case QUESTIONS -> drawQuestions(g, lx, ly, mouseX, mouseY);
				case TRY -> drawTry(g, lx, ly);
				case LAB -> drawLab(g);
			}
			// The line at the foot: what happened last.
		String foot = !d.status.isEmpty() ? d.status : d.feed.error().isEmpty() ? "" : d.feed.error();
		int footColour = !d.status.isEmpty() ? d.statusColour : 0xFFAA2222;
		if (!foot.isEmpty()) g.text(font, clip(foot, bw - 20), bx + 10, by + bh - 10, footColour, false);
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	private static final int CARD_H = 52;

	/** The coordinator first, then chats that wait on J, then working ones, then idle. */
	private List<CoordHelper.Chat> ordered() {
		List<CoordHelper.Chat> all = new ArrayList<>(d.feed.chats());
		all.sort((a, b) -> Integer.compare(rank(a), rank(b)));
		return all;
	}

	private static int rank(CoordHelper.Chat c) {
		return c.kind().equals("coordinator") ? 0 : c.asking() ? 1 : c.beating() ? 2 : 3;
	}

	/** x, y, w, h of the pane for chat i of {@link #ordered()}, or null when it is scrolled out of the page. */
	private int[] card(List<CoordHelper.Chat> chats, int i) {
		int top = by + 28, bottom = by + bh - 26, full = bw - 20, col = (bw - 20 - 4) / 2;
		boolean coord = !chats.isEmpty() && chats.get(0).kind().equals("coordinator");
		if (coord && i == 0) return new int[] {bx + 10, top, full, CARD_H};
		int j = coord ? i - 1 : i;
		int laneTop = top + (coord ? CARD_H + 4 : 0);
		int row = j / 2 - scroll;
		int y = laneTop + row * (CARD_H + 3);
		if (row < 0 || y + CARD_H > bottom) return null;
		return new int[] {bx + 10 + (j % 2) * (col + 4), y, col, CARD_H};
	}

	private static String kilo(int tokens) {
		return tokens >= 1000 ? (tokens / 1000) + "k" : String.valueOf(tokens);
	}

	private static int parseTint(String hex, int fallback) {
		if (hex != null && hex.matches("#[0-9a-fA-F]{6}")) return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
		return fallback;
	}

	private void drawChats(GuiGraphicsExtractor g, int lx, int ly, int mouseX, int mouseY) {
		List<CoordHelper.Chat> chats = ordered();
		if (chats.isEmpty()) {
			String why = d.feed.error().isEmpty() ? "No working chats right now." : d.feed.error();
			int y = ly;
			for (FormattedCharSequence line : wrapped(why, bw - 28)) {
				g.text(font, line, lx, y, INK, false);
				y += 10;
			}
			return;
		}
		CoordHelper.Chat sel = selected();
		boolean hasCoord = chats.get(0).kind().equals("coordinator");
		scroll = Math.max(0, Math.min(scroll, Math.max(0, (chats.size() - (hasCoord ? 1 : 0) + 1) / 2 - 1)));
		for (int i = 0; i < chats.size(); i++) {
			int[] r = card(chats, i);
			if (r != null) drawCard(g, chats.get(i), r[0], r[1], r[2], r[3], chats.get(i) == sel, mouseX, mouseY);
		}
		int lanes = chats.size() - (chats.get(0).kind().equals("coordinator") ? 1 : 0);
		if (lanes > 2) g.text(font, chats.size() + " chats (scroll)", bx + bw - 14 - font.width(chats.size() + " chats (scroll)"), by + bh - 22, MUTED, false);
	}

	/** One pane, as the Builder's C-Panel draws it: icon, code, rim in its state colour, context bar, tokens, status lines with their kinds. */
	private void drawCard(GuiGraphicsExtractor g, CoordHelper.Chat c, int x, int y, int w, int h, boolean sel, int mouseX, int mouseY) {
		boolean coord = c.kind().equals("coordinator");
		int rim = c.colour();
		g.fill(x, y, x + w, y + h, sel ? 0xFFFBF3DC : 0xFFF5EBD0);
		if (coord) g.fill(x, y, x + 3, y + h, parseTint(c.tint(), rim));
		g.outline(x, y, w, h, rim);
		if (c.asking()) g.outline(x + 1, y + 1, w - 2, h - 2, rim);
		// The icon: a disc in the chat's own colour with its first letter (the font has no emoji).
		int icon = parseTint(c.tint(), rim);
		g.fill(x + 5, y + 4, x + 14, y + 13, icon);
		g.text(font, c.code().isEmpty() ? "?" : c.code().substring(0, 1), x + 8, y + 5, 0xFFFFFFFF, true);
		String run = "";
		for (CoordDisk.Running r : d.running) {
			if (r.session().equalsIgnoreCase(c.code())) {
				run = "run" + (r.port() > 0 ? " :" + r.port() : "") + "  ";
				break;
			}
		}
		String right = run + (c.steps() >= 0 && c.budget() > 0 ? c.steps() + "/" + c.budget() + "  " : "") + (c.pct() >= 0 ? Math.round(c.pct()) + "% " + kilo(Math.max(0, c.tokens())) : "");
		boolean confirm = c.id().equals(d.confirmEnd);
		String end = confirm ? "Sure?" : "End";
		int endW = font.width(end) + 6, endX = x + w - endW - 3;
		g.fill(endX, y + 3, endX + endW, y + 13, confirm ? 0xFFE5484D : 0x33000000);
		g.text(font, end, endX + 3, y + 4, confirm ? 0xFFFFFFFF : 0xFFAA2222, false);
		g.text(font, clip(c.code(), Math.max(20, w - 22 - endW - font.width(right) - 8)), x + 18, y + 4, INK, false);
		g.text(font, right, endX - 4 - font.width(right), y + 4, MUTED, false);
		// Context bar.
		int bar = x + 5, barW = w - 10;
		g.fill(bar, y + 15, bar + barW, y + 18, 0x33000000);
		if (c.pct() >= 0) g.fill(bar, y + 15, bar + (int) (barW * Math.min(100, c.pct()) / 100), y + 18, c.pct() < 60 ? 0xFF46C37B : c.pct() < 85 ? 0xFFE0A030 : 0xFFE5484D);
		// Status lines: the last three, each with its kind.
		List<CoordHelper.Line> st = c.status();
		int shown = Math.min(3, st.size());
		if (shown == 0 && !c.note().isEmpty()) {
			g.text(font, clip(c.note(), w - 10), x + 5, y + 21, MUTED, false);
		}
		for (int i = 0; i < shown; i++) {
			CoordHelper.Line l = st.get(st.size() - shown + i);
			int ty = y + 21 + i * 10;
			String glyph = l.kind().equals("edit") ? "~" : l.kind().equals("said") ? "\"" : ">";
			int gc = l.kind().equals("edit") ? 0xFFB07A10 : l.kind().equals("said") ? INK : 0xFF1F5FA8;
			g.text(font, glyph, x + 5, ty, gc, false);
			g.text(font, clip((l.at().isEmpty() ? "" : l.at() + " ") + l.text(), w - 20), x + 13, ty, l.kind().equals("said") ? INK : MUTED, false);
		}
	}

	private static List<String> textsOf(CoordHelper.Chat c) {
		List<String> out = new ArrayList<>();
		if (!c.note().isEmpty()) out.add(c.note());
		for (String l : c.lines()) if (!l.isEmpty() && !l.equals(c.note())) out.add("- " + l);
		if (!c.last().isEmpty() && !out.contains("- " + c.last())) out.add(c.last());
		return out;
	}

	private void drawLab(GuiGraphicsExtractor g) {
		int vis = labVisible(), x = bx + 12, w = bw - 24;
		String intro = "Click a value (or < >) to try the next take. * marks your pick. Changes save at once and the old Lab file keeps working.";
		g.text(font, clip(intro, w), x, by + 27 - 1, MUTED, false);
		for (int i = 0; i < vis && i + scroll < labRows.size(); i++) {
			LabPage.Row r = labRows.get(i + scroll);
			int y = by + 30 + i * LAB_ROW;
			if (r.header()) {
				g.fill(x - 2, y + 2, x + w, y + LAB_ROW - 2, PAPER_DARK);
				g.outline(x - 2, y + 2, w + 2, LAB_ROW - 4, GOLD);
				String arrow = PanelSettings.get().isFolded(r.group()) ? "+ " : "- ";
				g.text(font, arrow + r.title(), x + 2, y + 7, INK, false);
			} else {
				g.text(font, clip(r.title(), w - 150), x + 4, y + 2, INK, false);
				g.text(font, clip(r.help(), w - 150), x + 4, y + 12, MUTED, false);
			}
		}
		if (labRows.size() > vis) g.text(font, (scroll + 1) + "-" + Math.min(labRows.size(), scroll + vis) + " of " + labRows.size() + " (scroll)", x, by + bh - 40, MUTED, false);
	}

	private void drawTry(GuiGraphicsExtractor g, int lx, int ly) {
		if (d.tries.isEmpty()) {
			for (FormattedCharSequence line : wrapped("Nothing to try yet. A lane writes handovers/open/<lane>-try.json and its tries show here.", pageW - 8)) {
				g.text(font, line, lx, ly, INK, false);
				ly += 10;
			}
			return;
		}
		CoordDisk.Try sel = tryItem();
		int rows = (bh - 100) / 12;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, d.tries.size() - rows)));
		for (int i = 0; i < rows && i + scroll < d.tries.size(); i++) {
			CoordDisk.Try t = d.tries.get(i + scroll);
			int y = ly + i * 12;
			if (t == sel) g.fill(lx - 3, y - 1, lx + pageW - 6, y + 11, 0x66B88A2E);
			String v = d.verdicts.get(t.key());
			int c = v == null ? 0xFFB0A080 : v.equals("pass") ? 0xFF46C37B : 0xFFE5484D;
			g.fill(lx, y + 1, lx + 7, y + 8, c);
			g.outline(lx, y + 1, 7, 7, INK);
			g.text(font, clip(t.lane() + ": " + t.text(), pageW - 24), lx + 12, y + 1, INK, false);
		}
		if (sel == null) return;
		int rx = bx + 14 + pageW + 6, rw = pageW - 4, y = ly;
		g.text(font, sel.lane() + " - try " + sel.n(), rx, y, MUTED, false);
		y += 12;
		for (FormattedCharSequence line : wrapped(sel.text(), rw)) {
			if (y > by + bh - 90) break;
			g.text(font, line, rx, y, INK, false);
			y += 10;
		}
		y += 4;
		g.text(font, "Should happen:", rx, y, MUTED, false);
		y += 10;
		for (FormattedCharSequence line : wrapped(sel.expect(), rw)) {
			if (y > by + bh - 62) break;
			g.text(font, line, rx, y, INK, false);
			y += 10;
		}
		if (d.picture != null) g.text(font, "Picture ready: " + d.pictureInfo, rx, by + bh - 58, 0xFF1F7A3A, false);
	}

	private void drawNotes(GuiGraphicsExtractor g, int lx, int ly) {
		int rx = bx + 14 + pageW + 6, rw = pageW - 4, y = by + 94;
		if (d.picture != null) {
			g.text(font, "Picture ready: " + d.pictureInfo, rx, by + 36, 0xFF1F7A3A, false);
		} else {
			g.text(font, "No picture yet.", rx, by + 36, MUTED, false);
		}
		for (FormattedCharSequence line : wrapped("Snap closes the book for a moment, takes the game as you see it without the book, and comes back with the picture attached.", rw)) {
			if (y > by + bh - 56) break;
			g.text(font, line, rx, y, MUTED, false);
			y += 10;
		}
		String tag = "Tagged: " + where(minecraft);
		for (FormattedCharSequence line : wrapped(tag, rw)) {
			if (y > by + bh - 44) break;
			g.text(font, line, rx, y + 4, INK, false);
			y += 10;
		}
	}

	private String activeKey(CoordHelper.Question q) {
		for (CoordHelper.Option o : q.options()) if (o.key().equals(d.activeOpt)) return o.key();
		return q.options().isEmpty() ? "" : q.options().get(0).key();
	}

	private CoordHelper.Option activeOption(CoordHelper.Question q) {
		String k = activeKey(q);
		for (CoordHelper.Option o : q.options()) if (o.key().equals(k)) return o;
		return null;
	}

	/** Pick: one option answers at once; on a multi question it adds the option to the picks. */
	public void pick() {
		CoordHelper.Question q = question();
		if (q == null || sending) return;
		String k = activeKey(q);
		if (k.isEmpty()) return;
		if (q.multi()) {
			if (!d.picked.remove(k)) d.picked.add(k);
			rebuildWidgets();
		} else {
			submit(q, k);
		}
	}

	/** Tweak: your own words about the option in view, sent as the answer ("Tweak C (label): words"). */
	public void tweak() {
		CoordHelper.Question q = question();
		String words = d.tweak.trim();
		if (q == null || sending) return;
		if (words.isEmpty()) {
			note("Type your tweak in the box first.", 0xFFAA2222);
			return;
		}
		CoordHelper.Option o = activeOption(q);
		submit(q, "Tweak " + (o == null ? "" : o.key() + " (" + o.label() + ")") + ": " + words);
	}

	public void skip() {
		CoordHelper.Question q = question();
		if (q == null || sending) return;
		sending = true;
		note("Sending...", MUTED);
		CoordHelper.skip(q.id(), q.question(), q.kind().equals("round")).thenAccept(r -> minecraft.execute(() -> {
			sending = false;
			note(r.ok() ? "Skipped." : "Not sent: " + r.error(), r.ok() ? 0xFF1F7A3A : 0xFFAA2222);
			if (r.ok()) refresh();
			if (minecraft.gui.screen() == this) rebuildWidgets();
		}));
	}

	private void submit(CoordHelper.Question q, String answer) {
		sending = true;
		note("Sending...", MUTED);
		var f = q.kind().equals("round") && !answer.startsWith("Tweak") ? CoordHelper.choose(q.id(), answer)
				: q.kind().equals("round") ? CoordHelper.note(q.id(), "J's answer to \"" + q.question() + "\": " + answer) : CoordHelper.answer(q.id(), answer);
		f.thenAccept(r -> minecraft.execute(() -> {
			sending = false;
			if (r.ok()) {
				d.picked.clear();
				d.tweak = "";
				note("Answered " + (answer.length() > 40 ? answer.substring(0, 40) + "..." : answer) + ".", 0xFF1F7A3A);
				refresh();
			} else {
				note("Not sent: " + r.error(), 0xFFAA2222);
			}
			if (minecraft.gui.screen() == this) rebuildWidgets();
		}));
	}

	public void sendAnswer() {
		CoordHelper.Question q = question();
		if (q == null || d.picked.isEmpty() || sending) return;
		submit(q, String.join(", ", d.picked));
	}

	private void drawQuestions(GuiGraphicsExtractor g, int lx, int ly, int mouseX, int mouseY) {
		List<CoordHelper.Question> qs = d.feed.questions();
		if (qs.isEmpty()) {
			g.text(font, "No open questions or rounds.", lx, ly, INK, false);
			return;
		}
		CoordHelper.Question sel = question();
		int rows = (bh - 100) / 12;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, qs.size() - rows)));
		for (int i = 0; i < rows && i + scroll < qs.size(); i++) {
			CoordHelper.Question q = qs.get(i + scroll);
			int y = ly + i * 12;
			if (q == sel) g.fill(lx - 3, y - 1, lx + pageW - 6, y + 11, 0x66B88A2E);
			boolean round = q.kind().equals("round");
			g.text(font, round ? "R" : "Q", lx, y + 1, round ? 0xFF1F5FA8 : 0xFFAA2222, false);
			g.text(font, clip((q.about().isEmpty() ? "" : q.about() + ": ") + q.question(), pageW - 22), lx + 10, y + 1, INK, false);
		}
		if (sel == null) return;
		int rx = bx + 14 + pageW + 6, rw = pageW - 4, y = ly;
		int lines = 0;
		for (FormattedCharSequence line : wrapped(sel.question(), rw)) {
			if (lines++ >= 3) break;
			g.text(font, line, rx, y, INK, false);
			y += 10;
		}
		y += 22;
		CoordHelper.Option o = activeOption(sel);
		String pic = o != null && !o.picture().isEmpty() ? o.picture() : sel.picture();
		int picH = by + bh - 54 - y - 24;
		if (!pic.isEmpty() && picH > 24) {
			g.fill(rx, y, rx + rw, y + picH, 0x22000000);
			CoordPics.draw(g, pic, rx, y, rw, picH);
			y += picH + 2;
		}
		if (o != null) {
			g.text(font, clip(o.label(), rw), rx, y, d.picked.contains(o.key()) ? 0xFF1F7A3A : INK, false);
			y += 10;
			for (FormattedCharSequence line : wrapped(o.desc(), rw)) {
				if (y > by + bh - 52) break;
				g.text(font, line, rx, y, MUTED, false);
				y += 10;
			}
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mx = event.x(), my = event.y();
		int lx = bx + 14, ly = by + 30;
		if (d.tab == Tab.LAB) {
			int row = (int) ((my - ly) / LAB_ROW) + scroll;
			if (my >= ly && (my - ly) / LAB_ROW < labVisible() && row >= 0 && row < labRows.size() && labRows.get(row).header()) {
				PanelSettings.get().toggleFold(labRows.get(row).group());
				rebuildWidgets();
				return true;
			}
			return false;
		}
		if (d.tab == Tab.CHATS) {
			List<CoordHelper.Chat> chats = ordered();
			for (int i = 0; i < chats.size(); i++) {
				int[] r = card(chats, i);
				if (r == null || mx < r[0] || mx > r[0] + r[2] || my < r[1] || my > r[1] + r[3]) continue;
				CoordHelper.Chat c = chats.get(i);
				int endW = font.width(c.id().equals(d.confirmEnd) ? "Sure?" : "End") + 6;
				if (mx >= r[0] + r[2] - endW - 3 && my <= r[1] + 14) {
					if (c.id().equals(d.confirmEnd)) {
						d.confirmEnd = "";
						endChat(c);
					} else {
						d.confirmEnd = c.id();
					}
					return true;
				}
				d.confirmEnd = "";
				d.selectedChat = c.id();
				d.target = c.id();
				rebuildWidgets();
				return true;
			}
			return false;
		}
		if (mx < lx - 3 || mx > lx + pageW - 6 || my < ly - 1) return false;
		int row = (int) ((my - ly) / 12) + scroll;
		if (d.tab == Tab.CHATS && row >= 0 && row < d.feed.chats().size() && (my - ly) / 12 < (bh - 70) / 12) {
			d.selectedChat = d.feed.chats().get(row).id();
			rebuildWidgets();
			return true;
		}
		if (d.tab == Tab.TRY && row >= 0 && row < d.tries.size() && (my - ly) / 12 < (bh - 100) / 12) {
			d.selectedTry = d.tries.get(row).key();
			rebuildWidgets();
			return true;
		}
		if (d.tab == Tab.QUESTIONS && row >= 0 && row < d.feed.questions().size() && (my - ly) / 12 < (bh - 100) / 12) {
			d.selectedQuestion = d.feed.questions().get(row).id();
			d.activeOpt = "";
			d.picked.clear();
			rebuildWidgets();
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
		if (d.tab != Tab.NOTES) {
			scroll = Math.max(0, scroll - (int) Math.signum(scrollY));
			if (d.tab == Tab.LAB) rebuildWidgets();
			return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// The book's own key closes it, except when it is a letter the note box wants to type.
		boolean typing = getFocused() instanceof MultiLineEditBox;
		int k = event.key();
		boolean letter = (k >= 48 && k <= 90) || k == 32;
		if (key.matches(event) && !(typing && letter)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	/** The number of chats and questions the book currently lists. */
	public int[] counts() {
		return new int[] {d.feed.chats().size(), d.feed.questions().size()};
	}
}
