package com.sparky.lanternring.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.item.WebShooterItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * First person with web-shooters (Pass 440): each bare arm reaches to its own line's anchor (J, 6 Dec:
 * "arm animations that move according to where your tether is anchored to and I need it for both
 * hands"), the hand turning as it fires (28 Nov), and both hands haul hand over hand in the
 * self-slingshot. With no line out the arm is held low and forward, and still punches.
 */
public final class WebShooterFirstPerson {
	/** Where the arm comes from, in first-person hand space (x right, y up, -z ahead) for a right arm. */
	private static final Vector3f SHOULDER = new Vector3f(0.36f, -0.3f, -0.4f);
	/** How far the fist reaches from there toward its anchor. */
	private static final float REACH = 0.7f;

	private WebShooterFirstPerson() {
	}

	/** Returns true when it drew the arm, so the normal item rendering is skipped. */
	public static boolean render(PlayerRenderState playerState, InteractionHand hand, float swing, float equip,
			ItemStack stack, PoseStack poseStack, SubmitNodeCollector collector, int light, float partialTick) {
		if (!WebShooterItem.is(stack)) return false;
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		AvatarRenderState avatar = playerState.avatarRenderState;
		if (player == null || avatar == null || avatar.skin == null) return false;
		AvatarRenderer<?> renderer = mc.getEntityRenderDispatcher().getRenderer(avatar);
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? avatar.mainArm : avatar.mainArm.getOpposite();
		boolean right = arm == HumanoidArm.RIGHT;
		boolean slim = avatar.skin.model() == PlayerModelType.SLIM;
		int line = hand == InteractionHand.MAIN_HAND ? 0 : 1;
		float f = right ? 1f : -1f;
		ModelPart armPart = right ? renderer.getModel().rightArm : renderer.getModel().leftArm;
		armPart.resetPose();
		poseStack.pushPose();
		Vec3 target = WebShooterClient.target(player, line);
		Vector3f fist;
		if (target != null) {
			// The anchor as seen on screen, brought into the hand's own (70 degree) view.
			Camera camera = mc.gameRenderer.mainCamera();
			Vec3 rel = target.subtract(camera.position());
			Vector3f view = camera.rotation().conjugate(new Quaternionf()).transform(new Vector3f((float) rel.x, (float) rel.y, (float) rel.z));
			double k = Math.tan(Math.toRadians(camera.getFov()) / 2) / Math.tan(Math.toRadians(RingFirstPerson.HAND_FOV) / 2);
			view.x /= (float) k;
			view.y /= (float) k;
			Vector3f shoulder = new Vector3f(SHOULDER.x * f, SHOULDER.y, SHOULDER.z);
			Vector3f along = new Vector3f(view).sub(shoulder);
			if (along.lengthSquared() < 1e-6f) along.set(0f, 0f, -1f);
			along.normalize();
			float reach = REACH;
			if (WebShooterClient.hauling()) {
				// Hand over hand: each fist pulls back in turn.
				float t = (WebShooterClient.haulTicks() + partialTick) * 0.7f + (line == 0 ? 0f : Mth.PI);
				reach -= 0.32f * Math.max(0f, Mth.sin(t));
			}
			// WEB3: the state's own reach (kick on the shot, recoil as it bites, drawn back with the slingshot's pull,
			// thrown out on the launch), eased between states by WebFeel, and its shake with the strain.
			reach += WebFeel.reach(line, partialTick);
			fist = new Vector3f(along).mul(reach).add(shoulder);
			float shake = WebFeel.tremble(line);
			if (shake > 0f) {
				float t = (player.tickCount + partialTick) * 2.9f + line * 1.7f;
				fist.add(shake * Mth.sin(t), shake * Mth.cos(t * 1.3f), 0f);
			}
			fist.y -= equip * 0.6f;
			// The wrist's turn about the forearm (WebState.roll: 0 palm up as the line leaves the wrist, rolling in to
			// nearly palm down with the pull): the back of the hand starts down and turns with it, inward for each hand.
			float roll = WebFeel.roll(line, partialTick) * Mth.DEG_TO_RAD;
			Vector3f back = new Vector3f(0f, -1f, 0f).rotateAxis(-f * roll, along.x, along.y, along.z);
			// Aimed straight up or down the back would lie along the arm: turn from the front instead.
			if (new Vector3f(back).cross(along).lengthSquared() < 0.01f) back = new Vector3f(0f, 0f, 1f).rotateAxis(-f * roll, along.x, along.y, along.z);
			RingFirstPerson.placeFist(poseStack, armPart, right, slim, fist, along, back);
		} else {
			fist = new Vector3f(RingFirstPerson.FORWARD_FIST.x * f, RingFirstPerson.FORWARD_FIST.y - equip * 0.6f, RingFirstPerson.FORWARD_FIST.z);
			RingFirstPerson.aimArm(poseStack, armPart, right, slim, swing, equip, RingFirstPerson.FORWARD_FIST, RingFirstPerson.FORWARD_ELBOW,
					RingFirstPerson.FORWARD_BACK);
		}
		Identifier skin = avatar.skin.body().texturePath();
		if (right) renderer.renderRightHand(poseStack, collector, light, skin, avatar.showRightSleeve);
		else renderer.renderLeftHand(poseStack, collector, light, skin, avatar.showLeftSleeve);
		// WEB3: the shooter on the wrist, in the arm's own space (ArmMap), so it turns with the wrist.
		poseStack.pushPose();
		armPart.translateAndRotate(poseStack);
		WebShooterModel.render(poseStack, collector, light, slim, !right);
		poseStack.popPose();
		poseStack.popPose();
		// The line leaves from the fist as drawn.
		Vector3f drawn = poseStack.last().pose().transformPosition(new Vector3f(fist));
		RenderSystem.getModelViewStack().transformPosition(drawn);
		WebShooterClient.fistDrawn(line, drawn);
		WebShooterClient.drawnArms++;
		return true;
	}
}
