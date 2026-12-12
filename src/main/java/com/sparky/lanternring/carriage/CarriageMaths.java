package com.sparky.lanternring.carriage;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The carriage's running gear, in blocks, and how it trails its horse. Pure maths (tests run it on its own). */
public final class CarriageMaths {
	/** From tools/bluevillage/carriage.py: the axles from the carriage's middle, the horse's middle from the front axle, the wheels. */
	public static final double FRONT = 20 / 16.0, REAR = 22 / 16.0, HITCH = 38 / 16.0, BASE = FRONT + REAR;
	public static final float WHEEL_FRONT = 9.5f / 16, WHEEL_REAR = 13f / 16;
	/** How far the horse may turn out of line before the shafts stop it, in degrees. */
	public static final float LOCK = 62f;
	/** Blocks a tick. */
	public static final float WALK = 0.115f, TROT = 0.21f, CANTER = 0.34f, BACK = 0.05f;

	private CarriageMaths() {
	}

	public static Vec3 forward(float yaw) {
		float r = yaw * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
	}

	public static float yawOf(Vec3 d) {
		return (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
	}

	/** Where the front axle is: the shafts hold it a fixed way behind the horse. */
	public static Vec3 frontAxle(Vec3 horse, float horseYaw) {
		return horse.subtract(forward(horseYaw).scale(HITCH));
	}

	/** The rear axle rolls after the front one: it keeps its distance and never slides sideways. */
	public static Vec3 rearAxle(Vec3 front, Vec3 oldRear) {
		Vec3 d = new Vec3(oldRear.x - front.x, 0, oldRear.z - front.z);
		return d.lengthSqr() < 1e-6 ? front.add(0, 0, -BASE) : front.add(d.normalize().scale(BASE));
	}

	/** Eases the speed: slow to get going, quicker to brake, about a ton on wheels. */
	public static float ease(float speed, float want) {
		return want > speed ? Math.min(want, speed + 0.006f) : Math.max(want, speed - 0.013f);
	}

	/** The most a horse in shafts turns in a tick: it has to be walking to turn at all. */
	public static float turnRate(float speed) {
		return Mth.clamp(Math.abs(speed) * 24f, 0f, 3.6f);
	}
}
