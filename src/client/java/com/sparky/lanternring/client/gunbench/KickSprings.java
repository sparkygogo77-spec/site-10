package com.sparky.lanternring.client.gunbench;

import com.sparky.lanternring.zombies.GunSpec;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * 🔧 GUNBENCH: a kick as damped springs, tuned by a gun's own numbers: how far it jumps back and up, how long until it is still
 * ({@code settle}) and how far it swings past level on the way ({@code bounce}). Your own hands use one, the bench's picture another.
 */
public final class KickSprings {
	/** One spring: where it is and how fast it goes. */
	private static final class Spring {
		float x, v;
	}

	private final Spring back = new Spring(), up = new Spring(), roll = new Spring(), side = new Spring(), viewUp = new Spring(), viewSide = new Spring();
	private final Spring[] all = {back, up, roll, side, viewUp, viewSide};
	private final RandomSource r = RandomSource.create();
	/** How quick (radians a second) and how damped, from the last shot's gun. */
	private float fast = 22, soft = 0.5f;

	/** The damping that swings past level by this share of the kick. */
	public static float soft(double bounce) {
		if (bounce < 0.004) return 1;
		double l = Math.log(Math.min(0.9, bounce));
		return (float) (-l / Math.sqrt(Math.PI * Math.PI + l * l));
	}

	/** The speed that has it within a fiftieth of still after {@code settle} seconds. */
	public static float fast(double settle, float soft) {
		return (float) Mth.clamp(4 / (Math.max(0.05, settle) * soft), 2, 160);
	}

	/** A shot. {@code steady} under 1 holds it better, {@code view} scales what the camera does. */
	public void shot(GunSpec s, float steady, float view) {
		soft = soft(s.bounce);
		fast = fast(s.settle, soft);
		// A push whose top is exactly 1: what a spring of this kind makes of a speed.
		float q = (float) Math.sqrt(Math.max(1e-6, 1 - soft * soft)), push = fast * (float) Math.exp(soft / q * Math.acos(Math.min(1, soft)));
		float k = (float) s.kick_deg, aside = (r.nextFloat() - 0.4f) * 0.5f * (float) s.side;
		back.v += (float) s.push * 1.3f * steady * push;
		up.v += k * 1.9f * steady * push;
		roll.v += k * (r.nextBoolean() ? 0.5f : -0.4f) * (float) s.side * steady * push;
		side.v += k * aside * steady * push;
		viewUp.v += (float) s.view * steady * view * push;
		viewSide.v += (float) s.view * aside * 0.6f * steady * view * push;
	}

	public void step(float dt) {
		if (dt <= 0) return;
		if (dt > 1) {
			clear();
			return;
		}
		int n = Math.max(1, Mth.ceil(dt * Math.max(250, fast * 12)));
		float h = dt / n;
		for (int i = 0; i < n; i++) for (Spring s : all) {
			s.v += (-fast * fast * s.x - 2 * soft * fast * s.v) * h;
			s.x += s.v * h;
		}
	}

	public void clear() {
		for (Spring s : all) s.x = s.v = 0;
	}

	/** Blocks back. */
	public float back() {
		return back.x;
	}

	/** Degrees up. */
	public float up() {
		return up.x;
	}

	public float roll() {
		return roll.x;
	}

	public float side() {
		return side.x;
	}

	public float viewUp() {
		return viewUp.x;
	}

	public float viewSide() {
		return viewSide.x;
	}

	/** How far up the kick is {@code t} seconds after a shot, as a share of its top: the bench draws this line. */
	public static float curve(GunSpec s, float t) {
		float soft = soft(s.bounce), fast = fast(s.settle, soft), q = (float) Math.sqrt(Math.max(1e-6, 1 - soft * soft));
		float push = (float) Math.exp(soft / q * Math.acos(Math.min(1, soft)));
		return push * (float) (Math.exp(-soft * fast * t) * Math.sin(q * fast * t) / q);
	}
}
