package com.sparky.lanternring.client.feel;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.feel.FeelMath;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * 🌬 FEEL: wind streaks at speed. Thin white streaks fade in above {@code streaks.start} blocks a second and rush out
 * from the point you are moving toward (velocity in view space: straight ahead = from the middle, sideways = across).
 * Drawn on the HUD layer, so Iris shader packs (J plays Complementary Unbound) leave them alone.
 */
public final class WindStreaks {
	private static float speedBps, prevSpeedBps;
	private static Vec3 last;

	private WindStreaks() {
	}

	static void register() {
		HudElementRegistry.addFirst(LanternRing.id("wind_streaks"), WindStreaks::extract);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			prevSpeedBps = speedBps;
			LocalPlayer p = mc.player;
			if (p == null) {
				last = null;
				speedBps = 0;
				return;
			}
			Vec3 now = p.position();
			// Measured from the real move (the server can push the player faster than getDeltaMovement says).
			double moved = last == null ? 0 : now.distanceTo(last);
			last = now;
			if (moved > 8) moved = 0; // a teleport is not speed
			speedBps = Mth.lerp(0.35f, speedBps, (float) moved * 20f);
		});
	}

	/** How strong the streaks are now, 0-1 (speed plus event bursts, times the Lab). */
	public static float strength(float partial) {
		float bps = Mth.lerp(partial, prevSpeedBps, speedBps);
		float s = FeelMath.streaks(bps, Feel.num("streaks.start", 7f), Feel.num("streaks.full", 26f));
		return FeelMath.clamp01(s + Feel.streakBurst(partial)) * Feel.streakScale();
	}

	private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float s = strength(partial);
		if (s <= 0.01f) return;
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float cx = w / 2f, cy = h / 2f, half = Math.max(w, h) / 2f;

		// The direction of travel in view space: where on screen the streaks come from.
		Camera cam = mc.gameRenderer.mainCamera();
		Vector3fc fwd = cam.forwardVector(), up = cam.upVector(), left = cam.leftVector();
		Vec3 v = p.getDeltaMovement();
		double len = v.length();
		float fx = cx, fy = cy;
		if (len > 1e-4) {
			double vf = (v.x * fwd.x() + v.y * fwd.y() + v.z * fwd.z()) / len;
			double vr = -(v.x * left.x() + v.y * left.y() + v.z * left.z()) / len;
			double vu = (v.x * up.x() + v.y * up.y() + v.z * up.z()) / len;
			double far = 3.0 * half;
			double sx, sy;
			if (vf > 0.05) {
				sx = vr / vf * half;
				sy = -vu / vf * half;
			} else {
				double lat = Math.max(1e-4, Math.hypot(vr, vu));
				sx = vr / lat * far;
				sy = -vu / lat * far;
			}
			double off = Math.hypot(sx, sy);
			if (off > far) {
				sx *= far / off;
				sy *= far / off;
			}
			fx = (float) (cx + sx);
			fy = (float) (cy + sy);
		}

		int count = Math.round(Feel.num("streaks.count", 28f) * (0.4f + 0.6f * s));
		float alphaMax = Feel.num("streaks.alpha", 0.32f) * s;
		float length = Feel.num("streaks.length", 0.22f) * half * (0.5f + s);
		float inner = Feel.num("streaks.inner", 0.22f) * half;
		float rate = Feel.num("streaks.speed", 0.07f) * (0.6f + s);
		float time = (p.tickCount + partial) * rate;
		float reach = (float) Math.hypot(Math.max(fx, w - fx), Math.max(fy, h - fy));
		for (int i = 0; i < count; i++) {
			// Each streak: its own angle and its own place in a 0-1 life that loops outward from the focus.
			float seed = i * 12.9898f;
			float angle = frac(Mth.sin(seed) * 43758.545f) * Mth.TWO_PI;
			float life = frac(time + frac(Mth.sin(seed + 1.7f) * 24634.63f));
			float r = Mth.lerp(life, inner, reach);
			float sx = fx + Mth.cos(angle) * r, sy = fy + Mth.sin(angle) * r;
			// Only streaks on screen; they fade in near the focus and out at the edge.
			if (sx < -length || sy < -length || sx > w + length || sy > h + length) continue;
			float fade = Mth.sin(life * Mth.PI);
			int a = Math.round(255 * alphaMax * fade);
			if (a < 3) continue;
			float l = length * (0.5f + 0.5f * frac(Mth.sin(seed + 3.1f) * 9631.7f));
			graphics.pose().pushMatrix();
			graphics.pose().translate(sx, sy);
			graphics.pose().rotate(angle - Mth.HALF_PI);
			// Thin: one GUI pixel wide, bright at the outer end, gone at the inner.
			graphics.fillGradient(0, 0, 1, Math.max(2, Math.round(l)), 0x00FFFFFF, (a << 24) | 0xF4F8FF);
			graphics.pose().popMatrix();
		}
	}

	private static float frac(float v) {
		return v - (float) Math.floor(v);
	}
}
