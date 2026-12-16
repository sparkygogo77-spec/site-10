package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.client.gunbench.GunClient;
import com.sparky.lanternring.client.gunbench.KickSprings;
import com.sparky.lanternring.client.zombies.GunInput;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.zombies.GunSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * 🩸 BULLETWOUND: the kick of your own gun as damped springs, not a snap: it jumps back and up with a little roll, comes down
 * past level and settles within about a third of a second. The view goes along a little ({@link Feel#shakeScale} sets how much).
 * Firing fast climbs: each shot lifts your aim a hair and the next comes before it is back; waiting lets it down again.
 */
public final class GunKick {
	/** The most degrees fast fire lifts the aim by. */
	private static final float CLIMB_MOST = 6;
	/** 🔧 GUNBENCH: the springs go by the gun's own numbers. */
	private static final KickSprings SPRINGS = new KickSprings();
	private static double last = Double.NaN, shotAt = -99;
	/** How far the climb still has to lift the aim, and how much of it is there to be let down again. */
	private static float toClimb, climbed, settle = 0.36f;
	/** Shots still felt, as the server counts them: they open the crosshair. */
	private static double heat;

	private GunKick() {
	}

	/** Your gun went off. */
	public static void shot(GunSpec s) {
		LocalPlayer p = Minecraft.getInstance().player;
		float steady = p != null && p.isUsingItem() ? 0.72f : p != null && p.isCrouching() ? 0.85f : 1;
		SPRINGS.shot(s, steady, Feel.shakeScale());
		toClimb = Math.min(toClimb + (float) s.climb * steady * Feel.shakeScale(), Math.max(0, CLIMB_MOST - climbed));
		settle = (float) s.settle;
		heat = Math.min(GunTuner.HOT, heat + 1);
		shotAt = now();
		// 🎯 GUNFEEL (J, 16 Dec): the shot pushes back: walking forward slows a little and the view goes out and back.
		float push = com.sparky.lanternring.client.LabSettings.get().gunPush.amount();
		if (p != null && push > 0) {
			net.minecraft.world.phys.Vec3 v = p.getDeltaMovement(), ahead = p.getLookAngle().multiply(1, 0, 1);
			if (ahead.lengthSqr() > 1e-4) {
				ahead = ahead.normalize();
				double fwd = v.x * ahead.x + v.z * ahead.z;
				// Only what goes forward is taken: a share by how hard this gun kicks.
				double cut = fwd > 0 ? fwd * Math.min(0.6, 0.12 * s.kick_deg / 4 * push) : 0;
				p.setDeltaMovement(v.x - ahead.x * cut, v.y, v.z - ahead.z * cut);
			}
		}
		GunInput.pushed((float) Math.min(1.5, s.kick_deg / 4));
	}

	/** Each tick the gun cools as on the server. */
	static void tick(GunSpec s) {
		heat = s == null ? 0 : GunTuner.cool(s, heat);
	}

	public static double heat() {
		return heat;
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
			SPRINGS.clear();
			toClimb = climbed = 0;
			return;
		}
		SPRINGS.step(dt);
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || toClimb <= 0 && climbed <= 0) return;
		float up = toClimb * (1 - (float) Math.exp(-dt * 30)), down = t - shotAt > 0.16 ? climbed * (1 - (float) Math.exp(-dt * 2.5 / Math.max(0.1, settle))) : 0;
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

	/* 🎯 GUNFEEL (J, 16 Dec): the sights used to swim by really turning you; now the aim never moves with any sway. The gun
	 * model breathes, bobs and leads the mouse instead (GunFirstPerson.sway), and the round goes to the crosshair. */

	/* ---------------- where things are now ---------------- */

	/** The gun itself: blocks back, degrees up, degrees of roll and to the side. */
	static float back() {
		return SPRINGS.back();
	}

	static float up() {
		return SPRINGS.up();
	}

	static float roll() {
		return SPRINGS.roll();
	}

	static float side() {
		return SPRINGS.side();
	}

	/** Degrees to add to the view: up is negative. */
	public static float viewPitch() {
		return -SPRINGS.viewUp();
	}

	public static float viewYaw() {
		return SPRINGS.viewSide();
	}

	public static float viewRoll() {
		return -SPRINGS.viewSide() * 0.8f;
	}

	/** How the kick throws a scope's picture off the eye. */
	public static float upward() {
		return SPRINGS.up();
	}

	public static float sideways() {
		return SPRINGS.side();
	}

	static void clear() {
		SPRINGS.clear();
		heat = 0;
		toClimb = climbed = 0;
		last = Double.NaN;
	}
}
