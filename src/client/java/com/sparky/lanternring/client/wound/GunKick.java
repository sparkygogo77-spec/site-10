package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.zombies.GunSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * 🩸 BULLETWOUND: the kick of your own gun as damped springs, not a snap: it jumps back and up with a little roll, comes down
 * past level and settles within about a third of a second. The view goes along a little ({@link Feel#shakeScale} sets how much).
 * Firing fast climbs: each shot lifts your aim a hair and the next comes before it is back; waiting lets it down again.
 */
public final class GunKick {
	/** How quick (radians a second) and how soft the springs are: the top of the kick after 0.055 s, level after 0.165, a sixth past it, still after 0.35. */
	private static final float FAST = 22, SOFT = 0.5f;
	/** A push of 1 that a spring of this kind turns into a top of 1. */
	private static final float PUSH = FAST / 0.546f;
	/** Degrees the view rises for each {@code kick_deg}: 0.9 for a 1911. */
	private static final float VIEW = 0.18f, CLIMB = 0.06f, CLIMB_MOST = 3.2f;

	/** One spring: where it is and how fast it goes. */
	private static final class Spring {
		float x, v;

		void step(float dt) {
			v += (-FAST * FAST * x - 2 * SOFT * FAST * v) * dt;
			x += v * dt;
		}

		void push(float top) {
			v += top * PUSH;
		}
	}

	private static final Spring BACK = new Spring(), UP = new Spring(), ROLL = new Spring(), SIDE = new Spring(), VIEW_UP = new Spring(), VIEW_SIDE = new Spring();
	private static final Spring[] ALL = {BACK, UP, ROLL, SIDE, VIEW_UP, VIEW_SIDE};
	private static final RandomSource R = RandomSource.create();
	private static double last = Double.NaN, shotAt = -99;
	/** How far the climb still has to lift the aim, and how much of it is there to be let down again. */
	private static float toClimb, climbed;

	private GunKick() {
	}

	/** Your gun went off. */
	static void shot(GunSpec s) {
		LocalPlayer p = Minecraft.getInstance().player;
		float k = (float) s.kick_deg, steady = p != null && p.isUsingItem() ? 0.72f : p != null && p.isCrouching() ? 0.85f : 1;
		float side = (R.nextFloat() - 0.4f) * 0.5f;
		BACK.push((float) s.push * 1.3f * steady);
		UP.push(k * 1.9f * steady);
		ROLL.push(k * (R.nextBoolean() ? 0.5f : -0.4f) * steady);
		SIDE.push(k * side * steady);
		float view = VIEW * k * steady * Feel.shakeScale();
		VIEW_UP.push(view);
		VIEW_SIDE.push(view * side * 0.6f);
		toClimb = Math.min(toClimb + CLIMB * k * steady * Feel.shakeScale(), Math.max(0, CLIMB_MOST - climbed));
		shotAt = now();
	}

	private static double now() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? 0 : (mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 20.0;
	}

	/** Each frame, as the camera lines up: the springs move on, and the climb goes into your aim and out again. */
	public static void frame() {
		double t = now();
		float dt = (float) (t - last);
		last = t;
		if (Float.isNaN(dt) || dt <= 0) return;
		if (dt > 1) {
			for (Spring s : ALL) s.x = s.v = 0;
			toClimb = climbed = 0;
			return;
		}
		int n = Math.max(1, Mth.ceil(dt / 0.004f));
		for (int i = 0; i < n; i++) for (Spring s : ALL) s.step(dt / n);
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || toClimb <= 0 && climbed <= 0) return;
		float up = toClimb * (1 - (float) Math.exp(-dt * 30)), down = t - shotAt > 0.16 ? climbed * (1 - (float) Math.exp(-dt * 7)) : 0;
		if (toClimb < 0.002f) {
			up = toClimb;
			toClimb = 0;
		} else toClimb -= up;
		if (climbed < 0.004f && toClimb == 0 && down > 0) down = climbed;
		climbed += up - down;
		float turn = down - up;
		p.setXRot(Mth.clamp(p.getXRot() + turn, -90, 90));
		p.xRotO += turn;
	}

	/* ---------------- where things are now ---------------- */

	/** The gun itself: blocks back, degrees up, degrees of roll and to the side. */
	static float back() {
		return BACK.x;
	}

	static float up() {
		return UP.x;
	}

	static float roll() {
		return ROLL.x;
	}

	static float side() {
		return SIDE.x;
	}

	/** Degrees to add to the view: up is negative. */
	public static float viewPitch() {
		return -VIEW_UP.x;
	}

	public static float viewYaw() {
		return VIEW_SIDE.x;
	}

	public static float viewRoll() {
		return -VIEW_SIDE.x * 0.8f;
	}

	static void clear() {
		for (Spring s : ALL) s.x = s.v = 0;
		toClimb = climbed = 0;
		last = Double.NaN;
	}
}
