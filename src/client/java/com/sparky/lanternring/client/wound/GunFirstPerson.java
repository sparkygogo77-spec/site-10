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
	/** Where the grip sits at rest is {@link com.sparky.lanternring.client.gunbench.ViewModel#rest} now (🔍 VIEWMODEL: centre, right corner, low). */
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
		// 🔍 VIEWMODEL: a bigger gun by default, times this player's size for it (gun lab, View).
		float f = right ? 1 : -1, aim = GunInput.aim(partialTick), size = (g.rifle() ? SIZE_RIFLE : SIZE) * com.sparky.lanternring.client.gunbench.ViewModel.size(spec);

		// At rest the gun points a touch in, so its line crosses the middle far off; aiming, its sights are on the line of sight.
		Vector3f at = com.sparky.lanternring.client.gunbench.ViewModel.rest(spec, g.rifle()).lerp(eye(g, sight, size), aim);
		// 🎯 GUNFEEL (J, 16 Dec): breath, steps and the mouse move the gun, never the aim; down the sights almost nothing.
		Sway sw = Sway.step(mc, aim);
		at.add(sw.x * f, sw.y, 0);
		at.y += -equip * 0.6f + GunKick.up() * 0.0012f;
		at.y -= OwnWounds.sink(right) * (1 - 0.8f * aim);
		at.z += GunKick.back();
		// Reloading, it comes up and in, so the magazine and the hand that brings it are seen.
		float through = GunModels.through(g.model(), anim);
		boolean reloads = through >= 0 && (anim.clip() == GunAnim.RELOAD || anim.clip() == GunAnim.RELOAD_EMPTY);
		float on = reloads ? smooth(through / 0.12f) * smooth((0.92f - through) / 0.12f) : 0;
		// 🎯 GUNFEEL (J, 15 Dec: "reloading while aiming ... shouldnt disrupt the ads"): aiming, the gun stays on the eye.
		float lift = on * (1 - aim);
		at.add((g.rifle() ? -0.06f : -0.1f) * lift, (g.rifle() ? 0.07f : 0.15f) * lift, (g.rifle() ? -0.06f : -0.1f) * lift);
		// From the hip the barrel points at what the crosshair is on, so its line always comes back to dead centre.
		float far = Sway.far(mc), inward = (float) Math.toDegrees(Math.atan2(Math.abs(at.x), far)), upward = (float) Math.toDegrees(Math.atan2(-at.y, far));
		// 🔍 VIEWMODEL: the look-over (the inspect key): brought in and turned to show one side, rolled over to show the other, put back.
		Inspect look = Inspect.of(mc, anim, partialTick, aim);
		at.add(look.x * f, look.y, look.z);
		float pitch = (GunKick.up() - equip * 25 + (1 - aim) * upward + sw.pitch + look.pitch) * Mth.DEG_TO_RAD, yaw = f * ((1 - aim) * inward + GunKick.side() + look.yaw) * Mth.DEG_TO_RAD + sw.yaw * Mth.DEG_TO_RAD,
				roll = f * ((1 - aim) * 2 - GunKick.roll() + look.roll) * Mth.DEG_TO_RAD + sw.roll * Mth.DEG_TO_RAD;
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
		// 🔍 VIEWMODEL: a smaller hand by default (gun lab, View: Hand size), drawn smaller about the fist so it stays on the grip.
		float handSize = com.sparky.lanternring.client.gunbench.ViewModel.hand(spec);
		arm(avatar, right, fist, new Vector3f(fist).add(Mth.lerp(aim, 0.2f, 0.42f), Mth.lerp(aim, -0.42f, -0.5f), 0.6f), new Vector3f(0.75f, 0.65f, 0), handSize, poseStack, collector, light);

		// The other one: under a rifle's barrel, and on the magazine while it reloads.
		if (!g.rifle() && on <= 0.01f) return true;
		Vector3f other = g.rifle() ? m.transformPosition(new Vector3f(g.fore()).add(0.02f, -0.085f, 0)) : new Vector3f(-0.3f * f, -0.95f, -0.5f);
		if (on > 0) other.lerp(m.transformPosition(g.model().nodeAt("g_mag", play).add(0, g.rifle() ? -0.12f : -0.08f, 0)), on);
		other.x *= -f;
		arm(avatar, !right, other, new Vector3f(other).add(0.42f, -0.4f, 0.4f), new Vector3f(0.5f, -0.8f, 0.2f), handSize, poseStack, collector, light);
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

	/**
	 * 🎯 GUNFEEL: the gun's own movement in the hand: breathing, the step's bob and the muzzle leading the way the mouse
	 * goes. It only moves the model: the crosshair, the laser dot and the rounds stay on the middle of the view. Down the
	 * sights it is cut to a sliver and settles in {@link LabSettings#gunSettle} (2 ms by default) scaled by the swing.
	 */
	static final class Sway {
		private static final Sway NOW = new Sway();
		private static long last;
		private static float lastYaw = Float.NaN, lastPitch, phase, speed, leadYaw, leadPitch, distance = 12;
		float x, y, yaw, pitch, roll;

		static Sway step(Minecraft mc, float aim) {
			Sway o = NOW;
			long t = System.nanoTime();
			float dt = last == 0 ? 0 : Math.min(0.1f, (t - last) / 1e9f);
			last = t;
			float k = com.sparky.lanternring.client.LabSettings.get().gunSway.amount(), hip = 1 - aim;
			float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			float yRot = mc.player.getViewYRot(partial), xRot = mc.player.getViewXRot(partial);
			if (Float.isNaN(lastYaw) || dt <= 0) {
				lastYaw = yRot;
				lastPitch = xRot;
				return o;
			}
			float dYaw = Mth.wrapDegrees(yRot - lastYaw), dPitch = xRot - lastPitch;
			lastYaw = yRot;
			lastPitch = xRot;
			// The muzzle leads where the mouse goes: right turns lead right, up leads up.
			float wantYaw = Mth.clamp(-dYaw / dt * 0.012f, -7, 7) * k, wantPitch = Mth.clamp(-dPitch / dt * 0.010f, -5, 5) * k;
			float swing = Math.abs(dYaw) + Math.abs(dPitch);
			float tau = aim > 0.5f ? com.sparky.lanternring.client.LabSettings.get().gunSettle.seconds() * (1 + swing) : 0.09f;
			float ease = 1 - (float) Math.exp(-dt / Math.max(0.0005f, tau));
			leadYaw += (wantYaw * Mth.lerp(aim, 1, 0.03f) - leadYaw) * ease;
			leadPitch += (wantPitch * Mth.lerp(aim, 1, 0.03f) - leadPitch) * ease;
			// The step's bob, by how fast you go on the ground.
			net.minecraft.world.phys.Vec3 v = mc.player.getDeltaMovement();
			float go = mc.player.onGround() && !com.sparky.lanternring.client.SlideSlamClient.sliding() ? (float) Math.min(0.35, v.horizontalDistance()) : 0;
			speed += (go - speed) * (1 - (float) Math.exp(-dt * 8));
			phase += dt * (6 + speed * 30);
			float bob = speed / 0.22f * k * Mth.lerp(aim, 1, 0.08f);
			float breath = (float) ((Math.sin(t / 1e9 * 1.3) + 0.5 * Math.sin(t / 1e9 * 2.9 + 1)) * 0.0035) * k * Mth.lerp(aim, 1, 0.1f);
			o.x = Mth.sin(phase) * 0.012f * bob;
			o.y = -Math.abs(Mth.cos(phase)) * 0.014f * bob + breath;
			o.yaw = leadYaw * hip + leadYaw * aim;
			o.pitch = leadPitch;
			o.roll = Mth.sin(phase) * 1.2f * bob - leadYaw * 0.4f * hip;
			return o;
		}

		/** How far off what the crosshair is on sits (blocks, eased), so the barrel from the hip points right at it. */
		static float far(Minecraft mc) {
			net.minecraft.world.phys.HitResult h = mc.player.pick(64, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), false);
			float want = h == null || h.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? 64 : (float) Mth.clamp(h.getLocation().distanceTo(mc.player.getEyePosition()), 2.5, 64);
			distance += (want - distance) * 0.25f;
			return distance;
		}
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/**
	 * 🔍 VIEWMODEL: the look-over, played on every gun whether its model has a {@code g_inspect} clip or not (one that has plays
	 * it on top). The gun comes in toward the middle and turns to show its left side, rolls over to show its top and right side,
	 * then goes back. Aiming cuts it off at once, so the sights are never late.
	 */
	public record Inspect(float x, float y, float z, float yaw, float pitch, float roll) {
		static final Inspect NONE = new Inspect(0, 0, 0, 0, 0, 0);

		/** How far through the look-over the gun in hand is: 0 to 1, or -1 when it is not being looked over. */
		public static float through(Minecraft mc, GunAnim a, float partial) {
			if (a.clip() != GunAnim.INSPECT || mc.level == null || a.ticks() <= 0) return -1;
			float t = mc.level.getGameTime() % 1_000_000 + partial - a.start() % 1_000_000;
			float f = t / a.ticks();
			return f < 0 || f >= 1 ? -1 : f;
		}

		static Inspect of(Minecraft mc, GunAnim a, float partial, float aim) {
			float p = through(mc, a, partial);
			if (p < 0 || aim >= 0.99f) return NONE;
			float k = (1 - aim) * smooth(p / 0.16f) * smooth((1 - p) / 0.16f);
			// Left side first, then over onto its back to show the top and the right.
			float over = smooth((p - 0.42f) / 0.2f) * smooth((0.86f - p) / 0.12f);
			float side = 1 - over;
			float sway = Mth.sin(p * Mth.PI * 3) * 1.5f;
			return new Inspect(-0.13f * k, 0.05f * k, 0.1f * k, k * (side * 48 - over * 18 + sway), k * (side * -6 + over * 14), k * (side * 22 - over * 62));
		}
	}

	/** One arm from its elbow to its fist, both as for a right hand. */
	private static void arm(AvatarRenderState avatar, boolean right, Vector3f fist, Vector3f elbow, Vector3f back, float scale, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		AvatarRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(avatar);
		ModelPart part = right ? renderer.getModel().rightArm : renderer.getModel().leftArm;
		part.resetPose();
		poseStack.pushPose();
		RingFirstPerson.aimArm(poseStack, part, right, avatar.skin.model() == PlayerModelType.SLIM, 0, 0, fist, elbow, back, scale);
		Identifier skin = avatar.skin.body().texturePath();
		if (right) renderer.renderRightHand(poseStack, collector, light, skin, avatar.showRightSleeve);
		else renderer.renderLeftHand(poseStack, collector, light, skin, avatar.showLeftSleeve);
		poseStack.popPose();
	}
}
