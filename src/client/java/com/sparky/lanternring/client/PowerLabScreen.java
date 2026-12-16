package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 💚 RINGLAB: the Ring Powers lab (key H, or Powers in the panel's Lab tab and the Ring Lab). J, 16 Dec 2026: "redo the whole
 * ring lab ... the settings also could be more intuitive in the game than what we have now in the lab".
 *
 * <p>Every power is a big tile with its own icon; picking one shows its three feels as cards (click one and it plays at
 * once, in the world beside the panel, which stays open), Size / Speed / Glow sliders, J's score out of ten (nothing counts
 * as good until a 10), a note, and Play / Play all three side by side / Loop. The world is not dimmed, so what plays is
 * seen as it will be in the game. Keys: arrows pick a power, Z X C pick feel 1 2 3, Space plays, Tab plays all three,
 * 1 to 9 and 0 (=10) score, N notes, Esc closes.
 */
public class PowerLabScreen extends Screen {
	/** The tiles: the ten powers, then the ring charge and the villagers' ring. */
	private enum Tile {
		SHIELD, DRILL, BLAST, BEAM, WALL, SAW, HAMMER, DOME, BLACK_HOLE, PORTAL, CHARGE, VILLAGER;

		PowerFeels.Power power() {
			return ordinal() < 10 ? PowerFeels.Power.values()[ordinal()] : null;
		}

		String optionKey() {
			return switch (this) {
				case CHARGE -> "charge_rings";
				case VILLAGER -> "villager_ring";
				default -> power().optionKey();
			};
		}

		String previewKey() {
			return switch (this) {
				case CHARGE -> "power:charge";
				case VILLAGER -> null;
				default -> "power:" + power().key;
			};
		}
	}

	private static final int BG = 0xE0101418;
	private static final int BG2 = 0xFF1A2128;
	private static final int LINE = 0xFF2E7D46;
	private static final int GREEN = 0xFF55FF77;
	private static final int DIM = 0xFF8FA597;
	private static final int INK = 0xFFE8FFEE;
	private static final int GOLD = 0xFFFFC94A;

	private record Zone(int x, int y, int w, int h, Runnable click) {
		boolean over(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final Screen parent;
	private final List<Zone> zones = new ArrayList<>();
	private static Tile selected = Tile.SHIELD;
	private String status = "";
	private int statusTicks;
	private int mouseX;
	private int mouseY;

	public PowerLabScreen(Screen parent) {
		super(Component.translatable("screen.lanternring.power_lab"));
		this.parent = parent;
		WhatsNewClient.tell("lab.powers");
	}

	public static void open(Minecraft mc) {
		// 🔬 LABFIX (J, 16 Dec: "why do i only have settings for the beam instead of the power im on?"): open on the power the
		// ring is set to now, every time.
		Tile now = tileFor(mc.player == null ? net.minecraft.world.item.ItemStack.EMPTY : com.sparky.lanternring.RingSlot.ring(mc.player));
		if (now != null) selected = now;
		mc.setScreenAndShow(new PowerLabScreen(mc.gui.screen() instanceof PowerLabScreen ? null : mc.gui.screen()));
	}

	/** The tile of the power a ring is set to, or null (no ring, or a mode without a tile). Blast mode is the Blast tile, not Drill. */
	static Tile tileFor(net.minecraft.world.item.ItemStack ring) {
		if (ring.isEmpty() || !(ring.getItem() instanceof com.sparky.lanternring.item.PowerRingItem)) return null;
		com.sparky.lanternring.RingMode m = com.sparky.lanternring.item.PowerRingItem.getMode(ring);
		Tile loose = null;
		for (Tile t : Tile.values()) {
			PowerFeels.Power p = t.power();
			if (p == null || p.mode != m) continue;
			if (p.key.equals(m.name().toLowerCase(java.util.Locale.ROOT))) return t;
			if (loose == null) loose = t;
		}
		return loose;
	}

	/** For tests: the power tile picked now, by its name. */
	public static String selectedName() {
		return selected.name();
	}

	private static LabSettings s() {
		return LabSettings.get();
	}

	private static LabSettings.Option<?> option(String key) {
		for (LabSettings.Option<?> o : LabSettings.OPTIONS) if (o.key().equals(key)) return o;
		return null;
	}

	private int panelW() {
		return Math.min(340, Math.max(250, width * 46 / 100));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		// The world stays bright: what plays beside the panel is seen as it will be in the game.
	}

	@Override
	public void tick() {
		if (statusTicks > 0 && --statusTicks == 0) status = "";
	}

	private void say(String text) {
		status = text;
		statusTicks = 80;
	}

	// ---- actions ------------------------------------------------------------------------------

	private void play(boolean all) {
		String what = selected.previewKey();
		if (what == null) {
			say("Look at a Blue villager with a ring: it is on the finger now.");
			return;
		}
		PowerFeels.preview(what, all && selected.power() != null);
		if (PowerFeels.looping() != null) PowerFeels.loop(what + (all && selected.power() != null ? "#all" : ""));
	}

	private void pickFeel(int index) {
		LabSettings.Option<?> o = option(selected.optionKey());
		if (o == null) return;
		Enum<?>[] values = o.type().getEnumConstants();
		if (index < 0 || index >= values.length) return;
		choose(o, values[index]);
		say(o.label() + ": " + o.valueLabel(values[index]));
		play(false);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void choose(LabSettings.Option o, Enum<?> value) {
		o.choose(s(), value);
		s().save();
	}

	private void score(int score) {
		LabSettings.Option<?> o = option(selected.optionKey());
		if (o == null) return;
		String key = o.ratingKey(s());
		s().setScore(key, s().score(key) == score ? 0 : score);
		// A 10 is a keep; anything under it is still to improve (the old ratings follow the score).
		int now = s().score(key);
		s().rate(key, now == 0 ? LabSettings.Rating.NONE : now >= 10 ? LabSettings.Rating.KEEP : now <= 3 ? LabSettings.Rating.DROP : LabSettings.Rating.IMPROVE);
		s().save();
		say(now == 0 ? "Score cleared." : now >= 10 ? "10: kept. This one is done." : "Scored " + now + "/10.");
	}

	private void tune(String what, int delta) {
		PowerFeels.Power p = selected.power();
		if (p == null) return;
		s().setTune(p.key, what, s().tune(p.key, what) + delta);
		s().save();
		play(false);
	}

	private void move(int dx, int dy) {
		int cols = 3;
		int i = selected.ordinal();
		int n = Tile.values().length;
		if (dx != 0) i = Math.floorMod(i + dx, n);
		if (dy != 0) i = Math.floorMod(i + dy * cols, n);
		selected = Tile.values()[i];
	}

	// ---- input ------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (int i = zones.size() - 1; i >= 0; i--) {
			Zone z = zones.get(i);
			if (z.over(event.x(), event.y())) {
				z.click().run();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		switch (key) {
			case InputConstants.KEY_LEFT -> move(-1, 0);
			case InputConstants.KEY_RIGHT -> move(1, 0);
			case InputConstants.KEY_UP -> move(0, -1);
			case InputConstants.KEY_DOWN -> move(0, 1);
			case InputConstants.KEY_Z -> pickFeel(0);
			case InputConstants.KEY_X -> pickFeel(1);
			case InputConstants.KEY_C -> pickFeel(2);
			case InputConstants.KEY_V -> pickFeel(3);
			case InputConstants.KEY_SPACE, InputConstants.KEY_RETURN -> play(false);
			case InputConstants.KEY_TAB -> play(true);
			case InputConstants.KEY_N -> openNote();
			case InputConstants.KEY_0 -> score(10);
			case InputConstants.KEY_ESCAPE -> onClose();
			default -> {
				if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) score(key - InputConstants.KEY_1 + 1);
				else return super.keyPressed(event);
			}
		}
		return true;
	}

	private void openNote() {
		LabSettings.Option<?> o = option(selected.optionKey());
		if (o != null) minecraft.setScreenAndShow(new RowNoteScreen(this, o));
	}

	@Override
	public void onClose() {
		PowerFeels.loop(null);
		s().save();
		minecraft.setScreenAndShow(parent);
	}

	// ---- drawing ----------------------------------------------------------------------------

	private void zone(int x, int y, int w, int h, Runnable click) {
		zones.add(new Zone(x, y, w, h, click));
	}

	private boolean hover(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean on, Runnable click) {
		boolean over = hover(x, y, w, h);
		g.fill(x, y, x + w, y + h, on ? 0xFF2A6B3C : over ? 0xFF26323A : BG2);
		g.outline(x, y, w, h, on ? GREEN : over ? 0xFF4C8F63 : 0xFF2A3640);
		String t = font.plainSubstrByWidth(label, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, on ? INK : over ? INK : DIM, false);
		zone(x, y, w, h, click);
	}

	private void big(GuiGraphicsExtractor g, String text, int x, int y, float scale, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.text(font, text, 0, 0, color, true);
		g.pose().popMatrix();
	}

	/** Wraps text to lines no wider than w. */
	private List<String> wrap(String text, int w, int max) {
		List<String> out = new ArrayList<>();
		String line = "";
		for (String word : text.split(" ")) {
			String next = line.isEmpty() ? word : line + " " + word;
			if (font.width(next) > w && !line.isEmpty()) {
				out.add(line);
				line = word;
				if (out.size() == max) return out;
			} else {
				line = next;
			}
		}
		if (!line.isEmpty() && out.size() < max) out.add(line);
		return out;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		zones.clear();
		LabSettings s = s();
		int pw = panelW();
		int x0 = 6;
		g.fill(0, 0, pw + 12, height, BG);
		g.fill(pw + 12, 0, pw + 13, height, LINE);

		// Head
		big(g, "Ring Powers", x0 + 2, 6, 1.6f, GREEN);
		String v = "v" + LanternRing.version();
		g.text(font, v, pw + 6 - font.width(v), 10, DIM, false);
		boolean tall = height >= 370;
		boolean tiny = height < 300;
		if (!tiny) g.text(font, font.plainSubstrByWidth("Pick a power, click a feel: it plays beside this panel. 10 = keep.", pw), x0 + 2, 24, DIM, false);

		// Tiles: three across, four on short screens
		int cols = tiny ? 4 : 3;
		int gap = tiny ? 3 : 4;
		int tw = (pw - gap * (cols - 1)) / cols;
		int th = tall ? 30 : tiny ? 18 : 22;
		int ty = tiny ? 24 : 36;
		for (Tile t : Tile.values()) {
			int c = t.ordinal() % cols;
			int r = t.ordinal() / cols;
			int x = x0 + c * (tw + gap);
			int y = ty + r * (th + gap);
			boolean on = t == selected;
			boolean over = hover(x, y, tw, th);
			g.fill(x, y, x + tw, y + th, on ? 0xFF173D24 : over ? 0xFF1E2A31 : BG2);
			g.outline(x, y, tw, th, on ? GREEN : over ? 0xFF4C8F63 : 0xFF2A3640);
			int px = tall ? 3 : 2;
			PowerIcons.draw(g, t.name(), x + 3, y + (th - 8 * px) / 2, px, on);
			int tx = x + 8 * px + 7;
			String name = Component.translatable("lab.lanternring.power." + t.name().toLowerCase()).getString();
			g.text(font, font.plainSubstrByWidth(name, x + tw - tx - 2), tx, th < 20 ? y + (th - 8) / 2 : y + th / 2 - 9, on ? INK : 0xFFC8D6CC, false);
			LabSettings.Option<?> o = option(t.optionKey());
			if (o != null) {
				Enum<?> cur = o.current(s);
				int sc = s.score(o.ratingKey(s));
				String sub = cur.name().replace('_', ' ') + (sc > 0 ? "  " + sc + "/10" : "");
				if (th < 20) sub = "";
				g.text(font, font.plainSubstrByWidth(sub, x + tw - tx - 2), tx, y + th / 2 + 1, sc >= 10 ? GOLD : DIM, false);
			}
			zone(x, y, tw, th, () -> {
				selected = t;
				play(false);
			});
		}

		// Detail
		int dy = ty + (Tile.values().length + cols - 1) / cols * (th + gap) + 2;
		// From the bottom up: the hint, two rows of buttons, the score, the sliders; the feel cards take what is left.
		int bottom = height - 10 - 44 - 22 - (selected.power() != null || selected == Tile.CHARGE ? 22 : 0);
		g.fill(x0, dy, x0 + pw, dy + 1, LINE);
		dy += 5;
		LabSettings.Option<?> o = option(selected.optionKey());
		String title = Component.translatable("lab.lanternring.power." + selected.name().toLowerCase()).getString();
		big(g, title, x0 + 2, dy, tiny ? 1f : 1.4f, INK);
		dy += tiny ? 11 : 16;
		if (o != null) {
			Enum<?>[] values = o.type().getEnumConstants();
			Enum<?> cur = o.current(s);
			int cards = values.length;
			int cw = (pw - gap * (cards - 1)) / cards;
			int ch = Math.clamp(bottom - dy - 4, 22, 58);
			for (int i = 0; i < cards; i++) {
				Enum<?> value = values[i];
				int x = x0 + i * (cw + gap);
				boolean on = value == cur;
				boolean over = hover(x, dy, cw, ch);
				g.fill(x, dy, x + cw, dy + ch, on ? 0xFF173D24 : over ? 0xFF1E2A31 : BG2);
				g.outline(x, dy, cw, ch, on ? GREEN : over ? 0xFF4C8F63 : 0xFF2A3640);
				String key = "zxcv".substring(i, i + 1).toUpperCase();
				String label = o.valueLabel(value);
				int dot = label.indexOf(" \u00B7 RINGLAB");
				if (dot > 0) label = label.substring(0, dot);
				g.text(font, key, x + cw - font.width(key) - 3, dy + 3, 0xFF5E7A66, false);
				int ly = dy + 3;
				for (String line : wrap(label, cw - 12, ch < 34 ? 1 : 2)) {
					g.text(font, line, x + 4, ly, on ? GREEN : INK, false);
					ly += 9;
				}
				String desc = Component.translatable("lab.lanternring." + o.key() + "." + value.name().toLowerCase() + ".desc").getString();
				if (desc.startsWith("lab.lanternring.")) desc = "";
				for (String line : wrap(desc, cw - 8, Math.max(0, (dy + ch - 12 - ly) / 9))) {
					g.text(font, line, x + 4, ly + 2, DIM, false);
					ly += 9;
				}
				int sc = s.score(o.key() + "." + value.name());
				if (sc > 0) g.text(font, sc + "/10", x + cw - 26, dy + ch - 10, sc >= 10 ? GOLD : 0xFFB8C8BD, false);
				if (o.isPick(value)) g.text(font, "★", x + cw - 10, dy + ch - 10, GOLD, false);
				int index = i;
				zone(x, dy, cw, ch, () -> pickFeel(index));
			}
			dy += ch + 4;

			// Sliders (powers only)
			PowerFeels.Power p = selected.power();
			if (p != null) {
				String[] what = {"size", "speed", "glow"};
				int sw = (pw - gap * 2) / 3;
				for (int i = 0; i < 3; i++) {
					int x = x0 + i * (sw + gap);
					String w = what[i];
					int val = s.tune(p.key, w);
					g.fill(x, dy, x + sw, dy + 18, BG2);
					String label = font.plainSubstrByWidth(Character.toUpperCase(w.charAt(0)) + w.substring(1) + " " + val + "%", sw - 26);
					g.text(font, label, x + (sw - font.width(label)) / 2, dy + 5, val == 100 ? DIM : GREEN, false);
					button(g, x, dy, 12, 18, "-", false, () -> tune(w, -10));
					button(g, x + sw - 12, dy, 12, 18, "+", false, () -> tune(w, 10));
				}
				dy += 22;
			} else if (selected == Tile.CHARGE) {
				LabSettings.Option<?> fog = option("charge_fog");
				if (fog != null) {
					Enum<?>[] fv = fog.type().getEnumConstants();
					g.text(font, "Fog:", x0 + 2, dy + 5, DIM, false);
					int fw = (pw - 30 - gap * (fv.length - 1)) / fv.length;
					for (int i = 0; i < fv.length; i++) {
						Enum<?> val = fv[i];
						button(g, x0 + 30 + i * (fw + gap), dy, fw, 18, fog.valueLabel(val), fog.current(s) == val, () -> {
							choose(fog, val);
							play(false);
						});
					}
				}
				dy += 22;
			}

			// Score out of ten
			String rk = o.ratingKey(s);
			int sc = s.score(rk);
			g.text(font, "Score", x0 + 2, dy + 5, DIM, false);
			int bw = (pw - 36 - gap * 9) / 10;
			for (int n = 1; n <= 10; n++) {
				int x = x0 + 36 + (n - 1) * (bw + gap);
				int score = n;
				boolean on = sc == n;
				boolean over = hover(x, dy, bw, 18);
				int fill = on ? (n == 10 ? 0xFF8A6A12 : 0xFF2A6B3C) : n <= sc ? 0xFF1F4A2C : over ? 0xFF26323A : BG2;
				g.fill(x, dy, x + bw, dy + 18, fill);
				g.outline(x, dy, bw, 18, on ? (n == 10 ? GOLD : GREEN) : 0xFF2A3640);
				String t = String.valueOf(n);
				g.text(font, t, x + (bw - font.width(t)) / 2, dy + 5, on ? INK : n == 10 ? GOLD : DIM, false);
				zone(x, dy, bw, 18, () -> score(score));
			}
			dy += 22;
			String note = s.note(rk);
			if (!note.isEmpty() && dy + 9 < height - 54) {
				for (String line : wrap("✎ " + note, pw - 4, 2)) {
					g.text(font, line, x0 + 2, dy, 0xFFFFE08A, false);
					dy += 9;
				}
				dy += 2;
			}
		}

		// Actions
		int ay = height - 54;
		int aw = (pw - gap * 3) / 4;
		button(g, x0, ay, aw, 20, "▶ Play", false, () -> play(false));
		button(g, x0 + (aw + gap), ay, aw, 20, "All three", false, () -> play(true));
		boolean looping = PowerFeels.looping() != null;
		button(g, x0 + 2 * (aw + gap), ay, aw, 20, looping ? "Loop: on" : "Loop: off", looping, () -> {
			if (PowerFeels.looping() != null) PowerFeels.loop(null);
			else if (selected.previewKey() != null) PowerFeels.loop(selected.previewKey());
		});
		button(g, x0 + 3 * (aw + gap), ay, aw, 20, "✎ Note", false, this::openNote);
		ay += 24;
		button(g, x0, ay, aw, 18, "Copy report", false, () -> {
			minecraft.keyboardHandler.setClipboard(s.report());
			WhatsNewClient.tell("lab.report");
			say("Report copied: every feel, score, note and slider.");
		});
		button(g, x0 + (aw + gap), ay, aw, 18, "Reset sliders", false, () -> {
			PowerFeels.Power p = selected.power();
			if (p == null) return;
			for (String w : new String[] {"size", "speed", "glow"}) s.setTune(p.key, w, 100);
			s.save();
			say("Size, speed and glow back to 100%.");
		});
		button(g, x0 + 2 * (aw + gap), ay, aw, 18, "Full Lab", false, () -> minecraft.setScreenAndShow(new RingLabScreen(this)));
		button(g, x0 + 3 * (aw + gap), ay, aw, 18, "Done", false, this::onClose);
		String hint = status.isEmpty() ? "Arrows pick · Z X C feel · Space play · Tab all three · 1-0 score" : status;
		g.text(font, font.plainSubstrByWidth(hint, pw), x0 + 2, height - 9, status.isEmpty() ? 0xFF6E8577 : GREEN, false);
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}
}
