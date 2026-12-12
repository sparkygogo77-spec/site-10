package com.sparky.lanternring.slide;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pass 444 (J, 6 Dec): "you cant slide up blocks but going down them shouldnt look too harsh of a drop each block
 * instead it should feel like your sliding like in bo3 zombies or csgo surfing make it smooth".
 * <ul>
 * <li>{@link #blockedAhead}: something solid in the way of this tick's slide at your feet (a step up or a wall), so the
 * slide ends there instead of climbing it.</li>
 * <li>{@link #snapDown}: you just slid off an edge (not jumped): pull you straight down onto the ground below, up to
 * {@link SlidePhysics#STEP_DOWN}, so you never leave the ground going down stairs; the camera eases the drop out
 * (SlideSlamClient).</li>
 * </ul>
 * Shared code with no client parts so the server gametests run it on a mock player.
 */
public final class SlideGround {
	private SlideGround() {
	}

	/** Whether sliding {@code move} sideways this tick would run into something at foot height or above. */
	public static boolean blockedAhead(Entity e, Vec3 move) {
		Vec3 flat = new Vec3(move.x, 0, move.z);
		if (flat.lengthSqr() < 1e-8) return false;
		// Lifted over the floor you stand on and any lip under SlidePhysics.LIP (a path block's edge, carpet, a snow layer).
		AABB next = e.getBoundingBox().move(flat).move(0, SlidePhysics.LIP, 0);
		return !e.level().noCollision(e, next);
	}

	/**
	 * Off an edge mid-slide: moves {@code e} down onto ground within {@code most} blocks and returns how far it went,
	 * or 0 when there is no ground that close (a real drop: the slide carries into the air) or you are going up.
	 */
	public static double snapDown(Entity e, double most) {
		if (e.onGround() || e.getDeltaMovement().y > 0.2) return 0;
		AABB box = e.getBoundingBox();
		if (e.level().noCollision(e, box.move(0, -most, 0).expandTowards(0, most, 0))) return 0;
		double y = e.getY();
		e.move(MoverType.SELF, new Vec3(0, -most, 0));
		if (!e.onGround()) {
			// Nothing to stand on after all: put it back.
			e.setPos(e.getX(), y, e.getZ());
			return 0;
		}
		Vec3 v = e.getDeltaMovement();
		e.setDeltaMovement(v.x, 0, v.z);
		e.resetFallDistance();
		return y - e.getY();
	}
}
