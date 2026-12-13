package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.RingFirstPerson;
import com.sparky.lanternring.client.gunbench.GunClient;
import com.sparky.lanternring.client.gunbench.GunDraw;
import com.sparky.lanternring.client.gunbench.SightView;
import com.sparky.lanternring.client.zombies.GunInput;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: your own gun in your own blocky hand. It plays its clip, jumps with {@link GunKick}, and aiming brings its
 * sights to the middle of the view. A rifle has the other hand under the barrel; the other hand also brings the magazine.
 */
public final class GunFirstPerson {
	/** Where the grip sits at rest, in first-person hand space (x right, y up, -z ahead) for a right hand. */
	private static final Vector3f REST = new Vector3f(0.25f, -0.25f, -0.62f), REST_RIFLE = new Vector3f(0.22f, -0.22f, -0.52f);
	private static final Cut.Quads DOT = Cut.box(1, 1, 1, WoundTex.WHITE, 5);
	private static final float SIZE = 2f, SIZE_RIFLE = 1.15f;

	private GunFirstPerson() {
	}

	/** Returns true when it drew the hand, so nothing else does. */
	public static boolean render(PlayerRenderState playerState, InteractionHand hand, float equip, ItemStack stack, PoseStack poseStack,
			SubmitNodeCollector collector, int light, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return false;
		GunSpec spec = GunClient.spec(hand == InteractionHand.MAIN_HAND ? stack : mc.player.getMainHandItem());
		if (spec == null) return false;
		GunModels.Places g = GunModels.of(spec);
		// Both hands are on a rifle: what the other one holds stays away.
		if (hand == InteractionHand.OFF_HAND) return g.rifle();
		AvatarRenderState avatar = playerState.avatarRenderState;
		if (avatar == null || avatar.skin == null) return false;
		ItemStack now = Guns.of(mc.player.getMainHandItem()) == Guns.byId(spec.id) ? mc.player.getMainHandItem() : stack;
		GunBuild build = GunBuild.of(now);
		// Through a scope there is only its glass (SightView).
		if (SightView.scoped(mc, partialTick)) return true;
		GunDraw.Sight sight = GunDraw.sight(spec, build);
		GunAnim anim = GunModels.anim(now);
		Rig.Play play = GunModels.play(g.model(), anim, GunModels.rounds(now));
		boolean right = avatar.mainArm == HumanoidArm.RIGHT;
		float f = right ? 1 : -1, aim = GunInput.aim(partialTick), size = g.rifle() ? SIZE_RIFLE : SIZE;

		// At rest the gun points a touch in, so its line crosses the middle far off; aiming, its sights are on the line of sight.
		Vector3f at = new Vector3f(g.rifle() ? REST_RIFLE : REST).lerp(eye(g, sight, size), aim);
		at.y += Mth.sin((mc.player.tickCount + partialTick) * 0.07f) * 0.0022f * (1 - 0.6f * aim) - equip * 0.6f + GunKick.up() * 0.0012f;
		at.y -= OwnWounds.sink(right) * (1 - 0.8f * aim);
		at.z += GunKick.back();
		// Reloading, it comes up and in, so the magazine and the hand that brings it are seen.
		float through = GunModels.through(g.model(), anim);
		boolean reloads = through >= 0 && (anim.clip() == GunAnim.RELOAD || anim.clip() == GunAnim.RELOAD_EMPTY);
		float on = reloads ? smooth(through / 0.12f) * smooth((0.92f - through) / 0.12f) : 0;
		at.add((g.rifle() ? -0.06f : -0.1f) * on, (g.rifle() ? 0.07f : 0.15f) * on, (g.rifle() ? -0.06f : -0.1f) * on);
		float pitch = (GunKick.up() - equip * 25) * Mth.DEG_TO_RAD, yaw = f * ((1 - aim) * 3 + GunKick.side()) * Mth.DEG_TO_RAD, roll = f * ((1 - aim) * 2 - GunKick.roll()) * Mth.DEG_TO_RAD;
		// For a left hand only where it is and how it leans are mirrored; the gun itself stays as it was made.
		Matrix4f m = new Matrix4f().translation(at.x * f, at.y, at.z).rotateY(yaw).rotateX(pitch).rotateZ(roll).rotateY(Mth.HALF_PI).scale(size).translate(-g.grip().x, -g.grip().y, -g.grip().z);
		poseStack.pushPose();
		poseStack.mulPose(m);
		GunDraw.submit(poseStack, collector, spec, build, play, aim > 0.5f && !sight.scope(), null, light, OverlayTexture.NO_OVERLAY);
		if (aim > 0.5f && sight.kind().equals("dot") && sight.part().isEmpty()) dot(poseStack, collector, sight);
		poseStack.popPose();

		// The hand round the grip: under the slide, the forearm coming up from the corner.
		Vector3f fist = m.transformPosition(new Vector3f(g.grip().x + 0.02f, g.grip().y - (g.rifle() ? 0.06f : 0.035f), 0));
		fist.x *= f;
		arm(avatar, right, fist, new Vector3f(fist).add(Mth.lerp(aim, 0.2f, 0.42f), Mth.lerp(aim, -0.42f, -0.5f), 0.6f), new Vector3f(0.75f, 0.65f, 0), poseStack, collector, light);

		// The other one: under a rifle's barrel, and on the magazine while it reloads.
		if (!g.rifle() && on <= 0.01f) return true;
		Vector3f other = g.rifle() ? m.transformPosition(new Vector3f(g.fore()).add(0.02f, -0.085f, 0)) : new Vector3f(-0.3f * f, -0.95f, -0.5f);
		if (on > 0) other.lerp(m.transformPosition(g.model().nodeAt("g_mag", play).add(0, g.rifle() ? -0.12f : -0.08f, 0)), on);
		other.x *= -f;
		arm(avatar, !right, other, new Vector3f(other).add(0.42f, -0.4f, 0.4f), new Vector3f(0.5f, -0.8f, 0.2f), poseStack, collector, light);
		return true;
	}

	/** Where the grip must be for the eye to look through the sight: the line of sight is the middle of the view, the glass as near as a head would be. */
	private static Vector3f eye(GunModels.Places g, GunDraw.Sight s, float size) {
		float near = switch (s.kind()) {
			case "dot" -> g.rifle() ? 0.3f : 0.42f;
			case "scope" -> 0.16f;
			default -> g.rifle() ? 0.3f : 0.52f;
		};
		// The rear of the sight stands that far from the eye, the grip where the gun then has it.
		return new Vector3f(0, (s.at().y - g.grip().y) * -size - (s.kind().equals("irons") ? 0.002f : 0), -near + (s.at().x - g.grip().x) * size);
	}

	/** The glass of the gun's own sight is taken out while you look through it: its dot hangs there instead. */
	private static void dot(PoseStack stack, SubmitNodeCollector out, GunDraw.Sight s) {
		out.submitCustomGeometry(stack, net.minecraft.client.renderer.rendertype.RenderTypes.eyes(WoundTex.ID), (pose, vc) -> {
			DOT.draw(new Matrix4f().translation(s.at()).scale(0.0004f, 0.0011f, 0.0011f), pose, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFF000000 | s.rgb());
			DOT.draw(new Matrix4f().translation(s.at()).scale(0.0003f, 0.0024f, 0.0005f), pose, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, 0x90000000 | s.rgb());
			DOT.draw(new Matrix4f().translation(s.at()).scale(0.0003f, 0.0005f, 0.0024f), pose, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, 0x90000000 | s.rgb());
		});
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** One arm from its elbow to its fist, both as for a right hand. */
	private static void arm(AvatarRenderState avatar, boolean right, Vector3f fist, Vector3f elbow, Vector3f back, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		AvatarRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(avatar);
		ModelPart part = right ? renderer.getModel().rightArm : renderer.getModel().leftArm;
		part.resetPose();
		poseStack.pushPose();
		RingFirstPerson.aimArm(poseStack, part, right, avatar.skin.model() == PlayerModelType.SLIM, 0, 0, fist, elbow, back);
		Identifier skin = avatar.skin.body().texturePath();
		if (right) renderer.renderRightHand(poseStack, collector, light, skin, avatar.showRightSleeve);
		else renderer.renderLeftHand(poseStack, collector, light, skin, avatar.showLeftSleeve);
		poseStack.popPose();
	}
}
