package com.sparky.lanternring.client.boss;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * ⚔ BOSSCOOP: the co-op poses, drawn in the player model (the mod's own, not the Builder's glb clips).
 * <ul>
 * <li><b>Crawl</b> (downed): flat on the ground (the server's swimming pose), pulling himself along hand over hand.
 * <li><b>Struggle</b> (held by a boss): arms pushing at the grip, legs kicking.
 * <li><b>Break free</b> (the second after): arms flung wide, chest open.
 * <li><b>Lifting</b> (holding use on a downed teammate): bent over, both arms reaching down to haul him up.
 * </ul>
 */
public final class BossPoses {
	private BossPoses() {
	}

	public static void pose(PlayerModel model, AvatarRenderState state) {
		int id = state.id;
		float t = state.ageInTicks;
		if (BossClient.downed(id)) {
			crawl(model, t, state.walkAnimationSpeed);
		} else if (BossClient.grabbed(id)) {
			struggle(model, t);
		} else if (BossClient.sinceFreed(id) >= 0 && BossClient.sinceFreed(id) < 20) {
			breakFree(model, BossClient.sinceFreed(id) / 20f);
		} else if (BossClient.lifting(id)) {
			lifting(model, t);
		}
	}

	/** Hand over hand along the ground: the arms reach ahead in turn (the body is already flat). */
	static void crawl(PlayerModel m, float t, float moving) {
		float s = Mth.sin(t * 0.25f) * Math.min(1f, 0.25f + moving * 2f);
		set(m.rightArm, -2.6f + s * 0.6f, 0.1f, 0.3f);
		set(m.leftArm, -2.6f - s * 0.6f, -0.1f, -0.3f);
		set(m.rightLeg, s * 0.25f, 0, 0.12f);
		set(m.leftLeg, -s * 0.25f, 0, -0.12f);
		m.head.xRot = -0.9f;
	}

	/** Pushing at the grip, legs kicking. */
	static void struggle(PlayerModel m, float t) {
		float a = Mth.sin(t * 0.9f), b = Mth.sin(t * 0.9f + 1.7f);
		set(m.rightArm, -1.9f + a * 0.45f, 0.2f, 0.25f + b * 0.2f);
		set(m.leftArm, -1.9f - a * 0.45f, -0.2f, -0.25f - b * 0.2f);
		set(m.rightLeg, a * 0.7f, 0, 0.15f);
		set(m.leftLeg, -a * 0.7f, 0, -0.15f);
		m.head.zRot = b * 0.2f;
		m.body.zRot = a * 0.08f;
	}

	/** Thrown wide as the grip breaks, easing back. */
	static void breakFree(PlayerModel m, float f) {
		float k = 1 - f;
		set(m.rightArm, -0.4f * k, 0, 1.9f * k);
		set(m.leftArm, -0.4f * k, 0, -1.9f * k);
		m.head.xRot = -0.5f * k;
		m.body.xRot = -0.15f * k;
	}

	/** Bent over a downed teammate, both arms reaching down, hauling. */
	static void lifting(PlayerModel m, float t) {
		float haul = Mth.sin(t * 0.3f) * 0.15f;
		m.body.xRot = 0.55f;
		set(m.rightArm, -1.2f + haul, -0.1f, 0.1f);
		set(m.leftArm, -1.2f + haul, 0.1f, -0.1f);
		m.head.xRot = 0.6f;
		set(m.rightLeg, -0.35f, 0, 0.1f);
		set(m.leftLeg, 0.15f, 0, -0.1f);
	}

	private static void set(ModelPart p, float x, float y, float z) {
		p.xRot = x;
		p.yRot = y;
		p.zRot = z;
	}
}
