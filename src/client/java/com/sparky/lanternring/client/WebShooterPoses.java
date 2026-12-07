package com.sparky.lanternring.client;

import com.sparky.lanternring.body.ArmMap;
import com.sparky.lanternring.web.WebState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Third person with web-shooters (Pass 440): each arm points at its own line's anchor, over every other pose; in the
 * self-slingshot the arms haul in turn. WEB3: the wrist turns about the forearm with the web state (WebFeel: palm up
 * as the line leaves the wrist, rolling in to nearly palm down as the slingshot is pulled), so the shooter on it
 * (WebShooterModel) is seen turning. WEB5: other players' wrists turn too, from the state and turn their clients send.
 */
public final class WebShooterPoses {
	private WebShooterPoses() {
	}

	public static void pose(PlayerModel model, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Entity e = mc.level.getEntity(state.id);
		if (!(e instanceof Player player)) return;
		boolean self = player == mc.player;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		for (int line = 0; line < 2; line++) {
			Vec3 target = WebShooterClient.target(player, line);
			if (target == null) continue;
			HumanoidArm side = line == 0 ? player.getMainArm() : player.getMainArm().getOpposite();
			ModelPart arm = side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
			double rad = Math.toRadians(state.bodyRot);
			int s = side == HumanoidArm.RIGHT ? 1 : -1;
			Vec3 shoulder = new Vec3(state.x, state.y, state.z).add(-Math.cos(rad) * ArmMap.SHOULDER_SIDE * s, ArmMap.SHOULDER_UP,
					-Math.sin(rad) * ArmMap.SHOULDER_SIDE * s);
			Vec3 d = target.subtract(shoulder);
			double flat = Math.sqrt(d.x * d.x + d.z * d.z);
			float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
			float pitch = (float) -(Mth.atan2(d.y, flat) * Mth.RAD_TO_DEG);
			float xRot = pitch * Mth.DEG_TO_RAD - Mth.HALF_PI;
			if (self && WebShooterClient.hauling()) {
				float t = state.ageInTicks * 0.7f + (line == 0 ? 0f : Mth.PI);
				xRot += 0.45f * Math.max(0f, Mth.sin(t));
			}
			float yRot = Mth.wrapDegrees(yaw - state.bodyRot) * Mth.DEG_TO_RAD;
			// WEB5: other players' wrists turn as theirs do (their state and turn come in the line messages).
			float roll = self ? WebFeel.roll(line, partial) : WebFeel.remoteRoll(player.getId(), line, partial);
			setWithRoll(arm, xRot, yRot, roll, s);
		}
	}

	/**
	 * Sets {@code arm} aimed by {@code xRot}/{@code yRot} and turned about its own length by the wrist's {@code rollDeg}
	 * (0 palm up, 90 palm in, 180 palm down; {@code side} +1 right arm, -1 left). An arm raised forward with no turn
	 * has its palm in, so the turn about its length is side × (90 - roll); the whole turn goes back into the part's
	 * Z-Y-X angles.
	 */
	static void setWithRoll(ModelPart arm, float xRot, float yRot, float rollDeg, int side) {
		float twist = side * (90f - rollDeg) * Mth.DEG_TO_RAD;
		Quaternionf q = new Quaternionf().rotationZYX(0f, yRot, xRot).rotateY(twist);
		Vector3f angles = q.getEulerAnglesZYX(new Vector3f());
		arm.xRot = angles.x;
		arm.yRot = angles.y;
		arm.zRot = angles.z;
	}
}
