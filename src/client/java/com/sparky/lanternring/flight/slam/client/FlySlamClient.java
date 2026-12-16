package com.sparky.lanternring.flight.slam.client;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.RingShake;
import com.sparky.lanternring.flight.slam.SlamNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 🛬 FLYSLAM, each player's side: the shake and the field-of-view kick of every grab, block, slam and dive (yours hard,
 * someone else's by how close you are), the wind roaring past by your speed while you carry something, and when you are the
 * one left in the ground, the shaking view and a bar for how long until you can move. What happens is all the server's
 * ({@link SlamNet}); this only feels it.
 */
public final class FlySlamClient {
	private static WindRush wind;
	/** Your own speed, blocks a tick, as your game moves you. */
	static float speed;
	private static Vec3 last;

	private FlySlamClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SlamNet.Fx.TYPE, (fx, ctx) -> moment(ctx.client(), fx));
		ClientTickEvents.END_CLIENT_TICK.register(FlySlamClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LanternRing.id("flyslam_stun"), FlySlamClient::stunBar);
	}

	/** How much of a moment reaches you: all of it when it is yours or you are the body, less with distance. */
	static float share(Minecraft mc, SlamNet.Fx fx) {
		if (mc.player == null) return 0;
		if (fx.flyer() == mc.player.getId() || fx.body() == mc.player.getId()) return 1;
		double d = mc.player.position().distanceTo(fx.at());
		return (float) Math.max(0, 1 - d / 28) * 0.55f;
	}

	private static void moment(Minecraft mc, SlamNet.Fx fx) {
		float k = share(mc, fx);
		if (k <= 0) return;
		float p = fx.power();
		switch (fx.kind()) {
			case SlamNet.GRAB -> {
				RingShake.kick(k * (0.8f + p), false);
				if (k >= 1) RingShake.fovKick(5 + 4 * Math.min(2, p));
			}
			case SlamNet.Fx.BLOCK -> RingShake.kick(k * Math.min(2.2f, 0.25f + p * 0.35f), false);
			case SlamNet.SLAM -> {
				RingShake.kick(k * Math.min(6, 1.6f + p * 1.2f), false);
				if (k >= 1) RingShake.fovKick(-6 - 3 * Math.min(3, p));
			}
			case SlamNet.BURROW -> {
				RingShake.kick(k * Math.min(6, 1.8f + p), true);
				RingShake.quake(k * Math.min(3, 0.6f + p * 0.4f), 0.05f);
			}
			case SlamNet.DROP -> RingShake.kick(k * 0.5f, true);
			default -> {
			}
		}
	}

	private static void tick(Minecraft mc) {
		Player me = mc.player;
		if (me == null || mc.level == null) {
			last = null;
			speed = 0;
			return;
		}
		Vec3 pos = me.position();
		speed = last == null ? 0 : (float) Math.min(4, pos.distanceTo(last));
		last = pos;
		SlamNet.Holder h = SlamNet.holder(me);
		boolean carrying = h != null && h.body() >= 0;
		if (carrying && (wind == null || wind.isStopped())) {
			wind = new WindRush();
			mc.getSoundManager().play(wind);
		}
		// Left in the ground: the view will not keep still.
		SlamNet.Held held = SlamNet.held(me);
		if (held != null && held.by() < 0 && held.until() > mc.level.getGameTime() && me.tickCount % 9 == 0) RingShake.kick(0.35f, me.tickCount % 18 == 0);
	}

	/** The bar under your crosshair while you are pinned: how long until you can move. */
	private static void stunBar(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		SlamNet.Held held = SlamNet.held(mc.player);
		long now = mc.level.getGameTime();
		if (held == null || held.by() >= 0 || held.until() <= now) return;
		float left = Mth.clamp((held.until() - now - delta.getGameTimeDeltaPartialTick(false)) / Math.max(1f, held.until() - held.since()), 0, 1);
		int w = 120, h = 5, x = (g.guiWidth() - w) / 2, y = g.guiHeight() / 2 + 18;
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xC0101010);
		int fill = Math.round(w * left);
		// Red while you are held fast, going to amber as it lets go.
		int col = left > 0.4f ? 0xFFC8281E : 0xFFE0A020;
		g.fill(x, y, x + fill, y + h, col);
		// A pulse at the end of the bar.
		float pulse = 0.5f + 0.5f * Mth.sin((mc.player.tickCount + delta.getGameTimeDeltaPartialTick(false)) * 0.5f);
		g.fill(x + fill - 2, y - 1, x + fill, y + h + 1, (Math.round(160 + 95 * pulse) << 24) | 0xFFFFFF);
	}

	/** The wind past you while you carry something, louder and higher the faster you go. */
	private static final class WindRush extends AbstractTickableSoundInstance {
		WindRush() {
			super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.looping = true;
			this.delay = 0;
			this.volume = 0.01f;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			Minecraft mc = Minecraft.getInstance();
			SlamNet.Holder h = mc.player == null ? null : SlamNet.holder(mc.player);
			if (h == null || h.body() < 0) {
				stop();
				return;
			}
			float s = Mth.clamp(speed / 1.6f, 0, 1);
			volume = 0.08f + 0.9f * s;
			pitch = 0.6f + 0.7f * s;
		}
	}
}
