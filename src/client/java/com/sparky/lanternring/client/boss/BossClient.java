package com.sparky.lanternring.client.boss;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.boss.BossNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ⚔ BOSSCOOP: what each client draws of a boss fight the server runs. Lines under the boss bar (the tell coming, who
 * holds its eye, its open back, the ward and how far the seals or rings have got, who it holds, its stagger), a flash at
 * the screen's edge in the tell's colour as the blow lands, a gold marker on its weak point while it is open, and the
 * downed player's bleed and lift above the hotbar. The local player crawls while down (the server's pose, kept here too,
 * since a client sets its own pose every tick).
 */
public final class BossClient {
	/** The last state each boss sent (by its entity id) and when it came, in client ticks. */
	public static final Map<Integer, BossNet.State> FIGHTS = new ConcurrentHashMap<>();
	private static final Map<Integer, Integer> SEEN = new ConcurrentHashMap<>();
	/** The tell's ticks left, counted down here between the server's updates. */
	private static final Map<Integer, Integer> TELL_LEFT = new ConcurrentHashMap<>();
	/** Downed players by entity id. */
	public static final Map<Integer, BossNet.DownedState> DOWNED = new ConcurrentHashMap<>();
	/** When each player last broke free (client tick), for the break-free pose. */
	public static final Map<Integer, Integer> FREED = new ConcurrentHashMap<>();
	/** The tell that just landed: its colour and how many ticks its flash has left. */
	private static int flashRgb, flashLeft;
	private static int ticks;

	private BossClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(BossNet.State.TYPE, (s, context) -> accept(s));
		ClientPlayNetworking.registerGlobalReceiver(BossNet.DownedState.TYPE, (s, context) -> {
			if (s.down()) DOWNED.put(s.player(), s);
			else DOWNED.remove(s.player());
		});
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			FIGHTS.clear();
			SEEN.clear();
			TELL_LEFT.clear();
			DOWNED.clear();
			FREED.clear();
		});
		ClientTickEvents.END_CLIENT_TICK.register(BossClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, LanternRing.id("boss_lines"), BossClient::extract);
	}

	/** One state from the server (tests call it directly). */
	public static void accept(BossNet.State s) {
		BossNet.State before = FIGHTS.get(s.boss());
		if (s.over()) {
			FIGHTS.remove(s.boss());
			TELL_LEFT.remove(s.boss());
			return;
		}
		// the tell just ended: flash in its colour
		if (before != null && !before.tell().isEmpty() && s.tell().isEmpty()) {
			flashRgb = before.rgb();
			flashLeft = 8;
		}
		if (s.freed() >= 0 && (before == null || before.freed() != s.freed())) FREED.put(s.freed(), ticks);
		FIGHTS.put(s.boss(), s);
		SEEN.put(s.boss(), ticks);
		if (s.tell().isEmpty()) TELL_LEFT.remove(s.boss());
		else TELL_LEFT.put(s.boss(), s.tellLeft());
	}

	public static int ticks() {
		return ticks;
	}

	/** The fight a player is held in, if any. */
	public static boolean grabbed(int player) {
		for (BossNet.State s : FIGHTS.values()) if (s.grabbed() == player) return true;
		return false;
	}

	/** Ticks since the player broke free, or -1. */
	public static int sinceFreed(int player) {
		Integer at = FREED.get(player);
		return at == null ? -1 : ticks - at;
	}

	/** Whether this player is lifting someone downed. */
	public static boolean lifting(int player) {
		for (BossNet.DownedState d : DOWNED.values()) if (d.lifter() == player && d.lift() > 0) return true;
		return false;
	}

	public static boolean downed(int player) {
		return DOWNED.containsKey(player);
	}

	private static void tick(Minecraft mc) {
		ticks++;
		if (flashLeft > 0) flashLeft--;
		TELL_LEFT.replaceAll((k, v) -> Math.max(0, v - 1));
		// a fight that has gone quiet (out of reach) is dropped
		SEEN.entrySet().removeIf(e -> {
			if (ticks - e.getValue() < 60) return false;
			FIGHTS.remove(e.getKey());
			TELL_LEFT.remove(e.getKey());
			return true;
		});
		FREED.entrySet().removeIf(e -> ticks - e.getValue() > 40);
		Player me = mc.player;
		if (me == null || mc.level == null) return;
		// the local player crawls while down: the server's pose, held here (the client sets its own every tick)
		if (DOWNED.containsKey(me.getId())) {
			me.setPose(Pose.SWIMMING);
			me.setSprinting(false);
		}
		// the weak point: a gold marker on its back while it is open
		if (ticks % 3 == 0) for (BossNet.State s : FIGHTS.values()) {
			if (!s.weak()) continue;
			Entity boss = mc.level.getEntity(s.boss());
			if (boss == null) continue;
			Vec3 w = weakPoint(boss);
			double r = 0.4 + boss.getBbWidth() * 0.04;
			for (int i = 0; i < 8; i++) {
				double a = (ticks * 0.2) + i * Math.PI / 4;
				mc.level.addParticle(new DustParticleOptions(0xFFD23F, 1.4f), w.x + Math.cos(a) * r, w.y + Math.sin(a) * r, w.z, 0, 0, 0);
			}
			mc.level.addParticle(ParticleTypes.END_ROD, w.x, w.y, w.z, 0, 0.01, 0);
		}
	}

	/** The same place the server counts as its back. */
	public static Vec3 weakPoint(Entity boss) {
		Vec3 look = Vec3.directionFromRotation(0, boss.getYRot());
		return boss.position().subtract(look.scale(boss.getBbWidth() * 0.45)).add(0, boss.getBbHeight() * 0.6, 0);
	}

	/** The fight nearest the player, or null. */
	public static BossNet.@Nullable State nearest(Minecraft mc) {
		if (mc.level == null || mc.player == null) return null;
		BossNet.State best = null;
		double d = Double.MAX_VALUE;
		for (BossNet.State s : FIGHTS.values()) {
			Entity boss = mc.level.getEntity(s.boss());
			double dd = boss == null ? 1e12 : boss.distanceToSqr(mc.player);
			if (dd < d) {
				d = dd;
				best = s;
			}
		}
		return best;
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		Font font = mc.font;
		int w = g.guiWidth(), h = g.guiHeight();
		if (flashLeft > 0) {
			int a = (int) (0x60 * flashLeft / 8f);
			int c = (a << 24) | (flashRgb & 0xFFFFFF);
			g.fill(0, 0, w, 10, c);
			g.fill(0, h - 10, w, h, c);
			g.fill(0, 0, 10, h, c);
			g.fill(w - 10, 0, w, h, c);
		}
		BossNet.State s = nearest(mc);
		if (s != null) {
			// under the vanilla boss bar (the first is at 12, 19 px tall)
			int y = 33;
			for (Component line : lines(s, mc)) {
				int c = colour(s, line, mc);
				g.text(font, line, w / 2 - font.width(line) / 2, y, c, true);
				y += 11;
			}
			// the tell's wind-up: a bar filling toward the blow
			int left = TELL_LEFT.getOrDefault(s.boss(), 0);
			if (!s.tell().isEmpty() && s.tellTotal() > 0) {
				float f = 1 - Mth.clamp(left / (float) s.tellTotal(), 0, 1);
				int bw = 120, bx = w / 2 - bw / 2;
				g.fill(bx - 1, y - 1, bx + bw + 1, y + 3, 0xB0000000);
				g.fill(bx, y, bx + (int) (bw * f), y + 2, 0xFF000000 | s.rgb());
			}
		}
		// downed: bleed and lift above the hotbar
		BossNet.DownedState me = DOWNED.get(mc.player.getId());
		BossNet.DownedState near = me;
		if (near == null) for (BossNet.DownedState d : DOWNED.values()) if (d.lifter() == mc.player.getId()) near = d;
		if (near != null) {
			int y = h - 70;
			if (me != null) {
				Component t = Component.translatable("downed.lanternring.hud.bleed", (me.bleed() + 19) / 20);
				g.text(font, t, w / 2 - font.width(t) / 2, y, 0xFFFF5555, true);
				int bw = 100, bx = w / 2 - bw / 2;
				g.fill(bx - 1, y + 10, bx + bw + 1, y + 14, 0xB0000000);
				g.fill(bx, y + 11, bx + (int) (bw * me.bleed() / (float) Math.max(1, me.bleedTotal())), y + 13, 0xFFAA0000);
				y += 16;
			}
			if (near.lift() > 0) {
				int pct = (int) (100f * near.lift() / Math.max(1, near.liftTotal()));
				Component t = Component.translatable("downed.lanternring.hud.lift", pct);
				g.text(font, t, w / 2 - font.width(t) / 2, y, 0xFFFFE08A, true);
			}
		}
	}

	/** The lines under the bar, in order. */
	public static java.util.List<Component> lines(BossNet.State s, Minecraft mc) {
		java.util.List<Component> out = new java.util.ArrayList<>();
		if (!s.tell().isEmpty()) out.add(Component.translatable("boss.lanternring.hud.tell", Component.translatable("boss.lanternring.move." + s.tell())));
		if (s.stagger() > 0) out.add(Component.translatable("boss.lanternring.hud.stagger"));
		if (s.grabbed() >= 0) out.add(Component.translatable("boss.lanternring.hud.grabbed", name(mc, s.grabbed())));
		if (s.lock() == 1) out.add(Component.translatable("boss.lanternring.hud.seals", Integer.bitCount(s.seals() & 3), s.sealProgress()));
		if (s.lock() == 2) out.add(Component.translatable("boss.lanternring.hud.rings", s.ringHave(), s.ringNeed(), s.ringProgress()));
		if (s.holder() >= 0) out.add(mc.player != null && s.holder() == mc.player.getId() ? Component.translatable("boss.lanternring.hud.holder.you") : Component.translatable("boss.lanternring.hud.holder", name(mc, s.holder())));
		if (s.weak() && mc.player != null && s.holder() != mc.player.getId()) out.add(Component.translatable("boss.lanternring.hud.weak"));
		return out;
	}

	private static Component name(Minecraft mc, int id) {
		Entity e = mc.level == null ? null : mc.level.getEntity(id);
		if (mc.player != null && id == mc.player.getId()) return Component.literal("You");
		return e == null ? Component.literal("?") : e.getDisplayName();
	}

	private static int colour(BossNet.State s, Component line, Minecraft mc) {
		String key = line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : "";
		return switch (key) {
			case "boss.lanternring.hud.tell" -> (ticks / 3 % 2 == 0 ? 0xFF000000 : 0xC0000000) | s.rgb();
			case "boss.lanternring.hud.weak" -> 0xFFFFD23F;
			case "boss.lanternring.hud.grabbed" -> 0xFFFF7A2E;
			case "boss.lanternring.hud.stagger" -> 0xFFFFFFFF;
			case "boss.lanternring.hud.seals", "boss.lanternring.hud.rings" -> 0xFF66FF88;
			default -> 0xFFE0E0E0;
		};
	}
}
