package com.sparky.lanternring.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Third person with web-shooters (Pass 440): each arm points at its own line's anchor, over every
 * other pose; in the self-slingshot the arms haul in turn. A pose made in code for now: WEBPOSES'
 * Blender takes replace it later.
 */
public final class WebShooterPoses {
	private WebShooterPoses() {
	}

	public static void pose(PlayerModel model, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Entity e = mc.level.getEntity(state.id);
		if (!(e instanceof Player player)) return;
		for (int line = 0; line < 2; line++) {
			Vec3 target = WebShooterClient.target(player, line);
			if (target == null) continue;
			HumanoidArm side = line == 0 ? player.getMainArm() : player.getMainArm().getOpposite();
			ModelPart arm = side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
			double rad = Math.toRadians(state.bodyRot);
			int s = side == HumanoidArm.RIGHT ? 1 : -1;
			Vec3 shoulder = new Vec3(state.x, state.y, state.z).add(-Math.cos(rad) * 0.37 * s, 1.375, -Math.sin(rad) * 0.37 * s);
			Vec3 d = target.subtract(shoulder);
			double flat = Math.sqrt(d.x * d.x + d.z * d.z);
			float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
			float pitch = (float) -(Mth.atan2(d.y, flat) * Mth.RAD_TO_DEG);
			arm.xRot = pitch * Mth.DEG_TO_RAD - Mth.HALF_PI;
			arm.yRot = Mth.wrapDegrees(yaw - state.bodyRot) * Mth.DEG_TO_RAD;
			arm.zRot = 0f;
			if (player == mc.player && WebShooterClient.hauling()) {
				float t = state.ageInTicks * 0.7f + (line == 0 ? 0f : Mth.PI);
				arm.xRot += 0.45f * Math.max(0f, Mth.sin(t));
			}
		}
	}
}
