package com.sparky.lanternring.client.melee;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.client.RingFirstPerson;
import com.sparky.lanternring.melee.Melee;
import com.sparky.lanternring.melee.MeleeState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/**
 * 🗡 SWORDARMS, first person: your own arms.
 * <ul>
 * <li>A sword swing makes its pattern's move (right to left, left to right, overhead) in place of the game's one jab, timed
 * by the game's own swing so it answers the click at once ({@link SwingArcs}).</li>
 * <li>Guard: the blade comes up across you; a parry snaps it out and back; a blocked blow shudders it.</li>
 * <li>Kneeling to skin: the arm down at the body, working in strokes.</li>
 * <li>The quick knife with a gun: the gun dips out of the way, the other hand stabs the knife forward and back, and the gun
 * comes back up exactly where it was, so the aim is where you left it.</li>
 * </ul>
 * {@link #begin} pushes one pose before the hand is drawn and {@link #end} pops it.
 */
public final class MeleeFirstPerson {
	private static boolean pushed;
	private static float guardEase;
	private static final ItemStackRenderState KNIFE = new ItemStackRenderState();
	/** This client's own quick knife, the moment it was pressed (game time), so it moves at once. */
	static long localKnife = -1000;

	private MeleeFirstPerson() {
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** The game's swing for the main hand is ours while a sword is in it: it is drawn as 0 and {@link #begin} moves it. */
	public static float swing(InteractionHand hand, ItemStack stack, float swing) {
		return hand == InteractionHand.MAIN_HAND && stack.is(ItemTags.SWORDS) ? 0 : swing;
	}

	/** How far through the quick knife this client is (0-1), or -1. */
	static float knife(LocalPlayer p, float t) {
		MeleeState s = MeleeState.of(p);
		float k = -1;
		if (s.move() == MeleeState.KNIFE || s.move() == MeleeState.KNIFE_BACK) k = SwingArcs.pinKnife >= 0 ? SwingArcs.pinKnife : s.through(t);
		float own = (t - localKnife) / Melee.KNIFE_TICKS;
		if (own >= 0 && own <= 1) k = Math.max(k, own);
		return k;
	}

	public static void begin(PlayerRenderState playerState, InteractionHand hand, ItemStack stack, PoseStack pose, SubmitNodeCollector collector, int light, float partial) {
		pushed = false;
		if (hand != InteractionHand.MAIN_HAND) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return;
		boolean sword = stack.is(ItemTags.SWORDS), gun = com.sparky.lanternring.zombies.Guns.of(stack) != null;
		MeleeState s = MeleeState.of(p);
		float t = mc.level.getGameTime() + partial;
		boolean kneel = s.hold() == MeleeState.KNEEL;
		if (!sword && !gun && !kneel) return;
		boolean right = p.getMainArm() == HumanoidArm.RIGHT;
		float f = right ? 1 : -1;
		pose.pushPose();
		pushed = true;
		if (gun) {
			float k = knife(p, t);
			if (k >= 0) {
				knife(playerState, p, k, right, pose, collector, light);
				// Down and out of the way, back up on the same line by the end (its pose is put back whole: the aim does not move).
				float dip = smooth(k / 0.2f) * smooth((1 - k) / 0.3f);
				pose.translate(0.06f * f * dip, -0.42f * dip, 0.12f * dip);
				pose.rotateDegrees(Axis.XP, -28f * dip);
				pose.rotateDegrees(Axis.ZP, 12f * f * dip);
			}
			return;
		}
		if (kneel) {
			// The arm down at the body beside you, drawing the blade along it in strokes.
			float since = t - s.holdAt(), in = smooth(since / 8), stroke = (float) Math.sin(since / Melee.STROKE * Mth.TWO_PI);
			pose.translate(-0.12f * f * in, (-0.32f + 0.04f * stroke) * in, (-0.1f - 0.1f * stroke) * in);
			pose.rotateDegrees(Axis.XP, (-48f + 10f * stroke) * in);
			pose.rotateDegrees(Axis.ZP, 20f * f * in);
			return;
		}
		// Every sword move turns about the hand that holds it (where the game draws the item), not the eye: turned about the
		// eye, the blade swung clean out of view.
		pose.translate(HAND_X * f, HAND_Y, HAND_Z);
		swordMoves(p, s, t, f, partial, pose);
		pose.translate(-HAND_X * f, -HAND_Y, -HAND_Z);
	}

	/** Where the game draws a held item in first person (its arm's own offset), the pivot for the sword moves. */
	private static final float HAND_X = 0.56f, HAND_Y = -0.52f, HAND_Z = -0.72f;

	private static void swordMoves(LocalPlayer p, MeleeState s, float t, float f, float partial, PoseStack pose) {
		// The swing: its pattern's move, by the game's own swing timing.
		float sw = SwingArcs.swing(p, partial);
		if (sw > 0) {
			float[] m = SwingArcs.first(s.pattern(t), sw);
			pose.translate(m[0] * f, m[1], m[2]);
			pose.rotateDegrees(Axis.YP, m[4] * f);
			pose.rotateDegrees(Axis.XP, m[3]);
			pose.rotateDegrees(Axis.ZP, m[5] * f);
		}
		// Guard: across the body, edge out; eased so it rises and falls.
		guardEase = Mth.approach(guardEase, s.hold() == MeleeState.GUARD ? 1 : 0, 0.25f);
		if (guardEase > 0.001f) {
			float g = smooth(guardEase);
			pose.translate(-0.28f * f * g, 0.14f * g, -0.04f * g);
			pose.rotateDegrees(Axis.YP, -18f * f * g);
			pose.rotateDegrees(Axis.ZP, 68f * f * g);
		}
		float through = s.through(t);
		if (through >= 0) {
			switch (s.move()) {
				case MeleeState.PARRY -> {
					// Snapped out at the blow and back.
					float k = (float) Math.sin(through * Math.PI);
					pose.translate(0.12f * f * k, 0.05f * k, -0.14f * k);
					pose.rotateDegrees(Axis.ZP, -22f * f * k);
				}
				case MeleeState.BLOCKED -> {
					float k = (1 - through) * (float) Math.sin(through * 30);
					pose.translate(0, -0.03f * k, 0.03f * k);
					pose.rotateDegrees(Axis.ZP, 4f * k);
				}
				case MeleeState.STAGGER -> {
					// Reeling: the blade thrown wide and low, coming back slowly.
					float k = smooth(through / 0.15f) * (1 - smooth((through - 0.4f) / 0.6f));
					pose.translate(0.16f * f * k, -0.12f * k, 0.08f * k);
					pose.rotateDegrees(Axis.XP, -20f * k);
					pose.rotateDegrees(Axis.ZP, -25f * f * k);
				}
				default -> {
				}
			}
		}
	}

	/** The knife in the other hand: out from low at the side, a straight stab forward, and back. */
	private static void knife(PlayerRenderState playerState, LocalPlayer p, float k, boolean right, PoseStack pose, SubmitNodeCollector collector, int light) {
		AvatarRenderState avatar = playerState.avatarRenderState;
		if (avatar == null || avatar.skin == null) return;
		// Out (0-0.3), the stab (0.3-0.5), back (0.5-1); as for a right hand, then put on the other side.
		float out = smooth(k / 0.3f) * smooth((1 - k) / 0.35f), stab = k < 0.3f ? 0 : k < 0.5f ? smooth((k - 0.3f) / 0.2f) : 1 - smooth((k - 0.5f) / 0.3f);
		Vector3f fist = new Vector3f(Mth.lerp(out, 0.55f, 0.22f) - 0.08f * stab, Mth.lerp(out, -0.9f, -0.3f) + 0.05f * stab, Mth.lerp(out, -0.35f, -0.55f) - 0.45f * stab);
		float f = right ? -1 : 1;
		// The blade along the forearm's line, pointing ahead.
		pose.pushPose();
		pose.translate(fist.x * f, fist.y, fist.z);
		pose.rotateDegrees(Axis.YP, 8f * f);
		pose.rotateDegrees(Axis.XP, -80f + 10f * stab);
		pose.translate(0, 0.12f, 0);
		pose.scale(0.55f, 0.55f, 0.55f);
		Minecraft.getInstance().getItemModelResolver().updateForLiving(KNIFE, Melee.knifeStack(), ItemDisplayContext.NONE, p);
		KNIFE.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
		pose.popPose();
		// The arm that holds it.
		AvatarRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(avatar);
		ModelPart part = right ? renderer.getModel().leftArm : renderer.getModel().rightArm;
		part.resetPose();
		pose.pushPose();
		RingFirstPerson.aimArm(pose, part, !right, avatar.skin.model() == PlayerModelType.SLIM, 0, 0, fist, new Vector3f(fist).add(0.4f, -0.42f, 0.42f), new Vector3f(0.5f, -0.8f, 0.2f));
		var skin = avatar.skin.body().texturePath();
		if (right) renderer.renderLeftHand(pose, collector, light, skin, avatar.showLeftSleeve);
		else renderer.renderRightHand(pose, collector, light, skin, avatar.showRightSleeve);
		pose.popPose();
	}

	public static void end(PoseStack pose) {
		if (!pushed) return;
		pushed = false;
		pose.popPose();
	}
}
