package com.sparky.lanternring.moon.life;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Jumps that land where they are meant to, whatever the gravity: the long slow arcs of the moon and short ones on earth. */
public final class Hop {
	private Hop() {
	}

	/** The push that carries {@code mob} to {@code to}, rising {@code height} blocks on the way; never faster than {@code most}. */
	public static Vec3 launch(Mob mob, Vec3 to, double height, double most) {
		double g = Math.max(0.005, mob.getGravity()), dy = to.y - mob.getY();
		height = Math.max(height, dy + 0.35);
		double vy = Math.sqrt(2 * g * height) * (1 + g);
		// Count the ticks until it is down at that height again.
		double y = 0, v = vy;
		int t = 0;
		while (t < 200) {
			y += v;
			v = (v - g) * 0.98;
			t++;
			if (v < 0 && y <= dy) break;
		}
		double dx = to.x - mob.getX(), dz = to.z - mob.getZ(), d = Math.hypot(dx, dz);
		if (d < 0.01) return new Vec3(0, vy, 0);
		double push = Math.min(most, d * 0.09 / (1 - Math.pow(0.91, t)));
		return new Vec3(dx / d * push, vy, dz / d * push);
	}

	/** Off the ground this tick, so the ground does not brake the first step. */
	public static void leap(Mob mob, Vec3 push) {
		mob.setDeltaMovement(push);
		mob.setOnGround(false);
		mob.needsSync = true;
	}

	/** Goes along its path in hops, resting a moment between them; the faster it is asked to go, the longer and flatter. */
	public static final class Control extends MoveControl<Mob> {
		private int rest;

		public Control(Mob mob) {
			super(mob);
		}

		@Override
		public void tick() {
			mob.setZza(0);
			if (!mob.onGround() && !mob.isInWater()) return;
			if (rest > 0) rest--;
			if (operation != Operation.MOVE_TO) return;
			operation = Operation.WAIT;
			Vec3 to = new Vec3(wantedX, wantedY, wantedZ);
			double reach = speedModifier > 1.3 ? 5.5 : 2.6;
			Path path = mob.getNavigation().getPath();
			int far = -1;
			if (path != null && !path.isDone()) {
				// The furthest step ahead on level ground that one hop can reach.
				int first = path.getNextNodeIndex();
				for (int i = first; i < path.getNodeCount() && i < first + 7; i++) {
					Vec3 at = path.getEntityPosAtNode(mob, i);
					if (Math.abs(at.y - mob.getY()) > 1.2 || at.distanceTo(mob.position()) > reach) break;
					to = at;
					far = i;
				}
			}
			double dx = to.x - mob.getX(), dz = to.z - mob.getZ(), d = Math.hypot(dx, dz);
			if (d < 0.15) return;
			mob.setYRot(rotlerp(mob.getYRot(), (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, 45));
			mob.yBodyRot = mob.getYRot();
			if (rest > 0) return;
			leap(mob, launch(mob, to, 0.3 + 0.2 * d, 1.1));
			if (far >= 0) path.setNextNodeIndex(far);
			rest = speedModifier > 1.3 ? 1 : 3 + mob.getRandom().nextInt(5);
			mob.playAmbientSound();
		}
	}
}
