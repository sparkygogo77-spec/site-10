package com.sparky.lanternring.client.zombies;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.net.ZmHudPayload;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Perk;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 🧟 ZOMBIEFINISH: the zombies screen. Bottom left: the round, scratched up as strokes to five and as a number after, and the
 * perks beside it. Bottom right: the gun's rounds and what is left for it, over your points, with each gain and price flying
 * off. Over the hotbar: what F does here and what it costs, and the power-ups still running.
 */
public final class ZombieHud {
	private static final int BLOOD = 0xB01818, BONE = 0xF2E6C8, GOLD = 0xFFD35A, RED = 0xFF5548;

	private record Pop(int add, int born) {
	}

	private static ZmHudPayload now = ZmHudPayload.NONE;
	private static final List<Pop> POPS = new ArrayList<>();
	private static final int[] PERK_AT = new int[Perk.values().length];
	private static int clock, roundAt = -999, promptAt = -999, lastRounds = -1, shotAt = -999;

	private ZombieHud() {
	}

	public static void set(ZmHudPayload p) {
		if (p.round() != now.round()) roundAt = clock;
		if (now.round() > 0 && p.points() != now.points()) {
			POPS.add(new Pop(p.points() - now.points(), clock));
			if (POPS.size() > 7) POPS.remove(0);
		}
		for (int i = 0; i < PERK_AT.length; i++) if ((p.perks() >> i & 1) != 0 && (now.perks() >> i & 1) == 0) PERK_AT[i] = clock;
		if (!p.prompt().equals(now.prompt()) || !p.what().equals(now.what())) promptAt = clock;
		if (p.round() == 0) POPS.clear();
		now = p;
	}

	public static ZmHudPayload now() {
		return now;
	}

	static void tick() {
		clock++;
		POPS.removeIf(p -> clock - p.born > 26);
	}

	/** Is there something here that F does? */
	static boolean offers() {
		return now.round() > 0 && !now.prompt().isEmpty() && !passive();
	}

	private static boolean passive() {
		return now.prompt().equals("door_power") || now.prompt().equals("no_power") || now.prompt().equals("core_cool");
	}

	/** Does holding F go on doing it? */
	static boolean holds() {
		return now.prompt().equals("window");
	}

	private static int fade(int rgb, float a) {
		return (int) (Mth.clamp(a, 0.02f, 1) * 255) << 24 | rgb;
	}

	private static int mix(int a, int b, float k) {
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255), bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (now.round() == 0 || mc.player == null) return;
		float t = clock + delta.getGameTimeDeltaPartialTick(false);
		int w = g.guiWidth(), h = g.guiHeight();
		round(g, mc.font, h, t);
		perks(g, w, h, t);
		right(g, mc, w, h, t);
		middle(g, mc, w, h, t);
	}

	/* ---------------- bottom left ---------------- */

	private static void round(GuiGraphicsExtractor g, Font font, int h, float t) {
		// A new round: it burns white, sinks to red, and beats three times.
		float age = t - roundAt, hot = Mth.clamp(1 - age / 30, 0, 1), beat = age < 60 ? 0.5f + 0.5f * Mth.sin(age * 0.45f) : 0;
		int c = 0xFF000000 | mix(BLOOD, 0xFFF4E0, Math.max(hot, beat * 0.35f));
		float grow = 1 + 0.35f * hot * hot;
		g.pose().pushMatrix();
		g.pose().translate(12, h - 12);
		g.pose().scale(grow, grow);
		int n = now.round();
		if (n <= 5) {
			for (int i = 0; i < Math.min(n, 4); i++) stroke(g, i * 8, i, c);
			if (n == 5) {
				g.pose().pushMatrix();
				g.pose().translate(-3, -6);
				g.pose().rotate(-0.55f);
				g.fill(1, 1, 39, 5, 0xA0000000);
				g.fill(0, 0, 38, 4, c);
				g.fill(0, 3, 38, 4, 0xFF000000 | mix(c & 0xFFFFFF, 0, 0.35f));
				g.pose().popMatrix();
			}
		} else {
			g.pose().scale(4, 4);
			g.text(font, Integer.toString(n), 0, -7, c, true);
		}
		g.pose().popMatrix();
	}

	/** One scratch of the tally: a little crooked, darker at its foot. */
	private static void stroke(GuiGraphicsExtractor g, int x, int i, int c) {
		int lean = i % 2;
		g.fill(x + 1, -27, x + 6, 1, 0x80000000);
		for (int k = 0; k < 4; k++) {
			int y0 = -28 + k * 7, dx = lean == 0 ? k / 2 : 1 - k / 2;
			g.fill(x + dx, y0, x + dx + 4, y0 + 7, 0xFF000000 | mix(c & 0xFFFFFF, 0, k * 0.1f));
		}
	}

	private static void perks(GuiGraphicsExtractor g, int w, int h, float t) {
		int x = now.round() <= 5 ? 14 + 8 * Math.min(4, now.round()) + 6 : 14 + 24 * Integer.toString(now.round()).length() + 4;
		// As many in a row as fit before the hotbar, the rest over them.
		int x0 = x, row = Math.max(2, (w / 2 - 94 - x) / 19), i = 0;
		for (Perk p : Perk.values()) if ((now.perks() >> p.ordinal() & 1) != 0) {
			float age = t - PERK_AT[p.ordinal()], pop = age < 10 ? 1 + 0.9f * (1 - age / 10) * (1 - age / 10) : 1;
			g.pose().pushMatrix();
			x = x0 + i % row * 19;
			g.pose().translate(x + 8, h - 18 - i / row * 19);
			i++;
			g.pose().scale(pop, pop);
			g.blit(RenderPipelines.GUI_TEXTURED, LanternRing.id("textures/gui/kino/" + p.id + ".png"), -8, -8, 0f, 0f, 16, 16, 16, 16);
			g.pose().popMatrix();
		}
	}

	/* ---------------- bottom right ---------------- */

	private static void right(GuiGraphicsExtractor g, Minecraft mc, int w, int h, float t) {
		Font font = mc.font;
		int right = w - 10;
		// Points, and every gain and price flying off them.
		String pts = Integer.toString(now.points());
		big(g, font, pts, right, h - 14, 1.5f, 0xFF000000 | BONE);
		for (int i = 0; i < POPS.size(); i++) {
			Pop p = POPS.get(i);
			float age = t - p.born, k = Mth.clamp(age / 26, 0, 1), out = 1 - (1 - k) * (1 - k);
			int y = h - 12 - (int) (out * 12);
			g.text(font, (p.add > 0 ? "+" : "") + p.add, right - Math.max(62, Math.round(font.width(pts) * 1.5f) + 24) - (int) (out * 30), y, fade(p.add > 0 ? GOLD : RED, 1 - k * k), true);
		}
		ItemStack held = mc.player.getMainHandItem();
		GunSpec s = Guns.of(held);
		if (s == null) return;
		int mag = held.getOrDefault(ModComponents.ROUNDS, 0), left = held.getOrDefault(ModComponents.RESERVE, 0);
		boolean up = held.getOrDefault(ModComponents.UPGRADED, false);
		if (mag < lastRounds) shotAt = clock;
		lastRounds = mag;
		boolean low = mag <= Math.max(1, s.magazine(up) / 4);
		int c = low ? mix(RED, 0xFFFFFF, 0.5f + 0.5f * Mth.sin(t * 0.5f)) : BONE;
		float kick = Math.max(0, 1 - (t - shotAt) / 4);
		String rest = "/ " + left;
		g.text(font, rest, right - font.width(rest), h - 25, left == 0 ? 0xFF000000 | RED : 0xFFB8AC90, true);
		big(g, font, Integer.toString(mag), right - font.width(rest) - 5, h - 32 - Math.round(kick * 2), 2, 0xFF000000 | c);
		// The bottom band only, so nothing lies under the C-Panel: an upgraded gun's line is violet.
		if (up) g.fill(right - font.width(rest) - 5 - font.width(Integer.toString(mag)) * 2, h - 16, right, h - 15, 0xFFD58CFF);
	}

	/** Text at {@code k} times its size, its right end at {@code right}. */
	private static void big(GuiGraphicsExtractor g, Font font, String s, int right, int y, float k, int c) {
		g.pose().pushMatrix();
		g.pose().translate(right - font.width(s) * k, y);
		g.pose().scale(k, k);
		g.text(font, s, 0, 0, c, true);
		g.pose().popMatrix();
	}

	/* ---------------- the middle ---------------- */

	private static void middle(GuiGraphicsExtractor g, Minecraft mc, int w, int h, float t) {
		Font font = mc.font;
		int y = h - 92;
		if (!now.prompt().isEmpty()) {
			float in = Mth.clamp((t - promptAt) / 4, 0.1f, 1);
			Component key = mc.options.keySwapOffhand.getTranslatedKeyMessage();
			Component what = thing();
			Component line = Component.translatable("hud.lanternring.kino." + now.prompt(), what);
			String cost = now.cost() > 0 ? Integer.toString(now.cost()) : "";
			boolean poor = now.cost() > now.points();
			int kw = passive() ? 0 : font.width(key) + 8, cw = cost.isEmpty() ? 0 : font.width(cost) + 8, all = kw + font.width(line) + cw;
			int x = (w - all) / 2, dy = Math.round((1 - in) * 5);
			g.fill(x - 5, y - 4 + dy, x + all + 5, y + 12 + dy, (int) (0x80 * in) << 24);
			if (kw > 0) {
				g.fill(x, y - 2 + dy, x + kw - 3, y + 10 + dy, fade(BONE, in));
				g.text(font, key, x + 3, y + dy, fade(0x1A120C, in), false);
			}
			g.text(font, line, x + kw, y + dy, fade(passive() ? 0xC0B8A8 : 0xFFFFFF, in), true);
			if (cw > 0) g.text(font, cost, x + kw + font.width(line) + 8, y + dy, fade(poor ? RED : GOLD, in), true);
			y -= 18;
			// What a machine does, under its name's line.
			if (now.prompt().equals("perk")) {
				Component does = Component.translatable("perk.lanternring." + now.what() + ".does");
				g.text(font, does, (w - font.width(does)) / 2, y + 2 + dy, fade(0xC0B8A8, in), true);
				y -= 14;
			}
		}
		if (now.doubles() > 0) y = timer(g, font, w, y, "message.lanternring.zm_drop_double_points", now.doubles(), GOLD, t);
		if (now.oneShot() > 0) timer(g, font, w, y, "message.lanternring.zm_drop_one_shot", now.oneShot(), RED, t);
	}

	private static Component thing() {
		return switch (now.prompt()) {
			case "take", "gun", "ammo", "upgrade" -> Guns.byId(now.what()) == null ? Component.empty() : new ItemStack(Guns.item(now.what())).getHoverName();
			case "perk" -> Component.translatable("perk.lanternring." + now.what());
			case "part" -> Component.translatable("message.lanternring.zm_part_" + now.what());
			default -> Component.empty();
		};
	}

	/** A running power-up: its name, its seconds, blinking for the last five. */
	private static int timer(GuiGraphicsExtractor g, Font font, int w, int y, String key, int left, int c, float t) {
		Component s = Component.translatable("hud.lanternring.kino.timer", Component.translatable(key), left);
		if (left > 5 || (int) (t / 4) % 2 == 0) g.text(font, s, (w - font.width(s)) / 2, y, 0xFF000000 | c, true);
		return y - 12;
	}
}
