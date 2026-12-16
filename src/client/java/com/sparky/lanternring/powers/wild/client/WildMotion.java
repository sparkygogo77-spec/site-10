package com.sparky.lanternring.powers.wild.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.guns.wild.ChainHarpoonItem;
import com.sparky.lanternring.guns.wild.RailRifleItem;
import com.sparky.lanternring.powers.wild.MeteorCoreItem;
import com.sparky.lanternring.powers.wild.WildFx;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * ⚡ WILDPOWERS, how the four move on screen.
 * <ul>
 * <li>First person (your own hands): the rifle trembling harder as it charges and kicking up and back on the shot; the harpoon's
 * kick, the crank strain of the reel and the sideways heave of a flail; the meteor core bobbing hot in your hand, punched forward and
 * shaking in the dive, slammed down on landing. (The grenade wind-up is the game's own trident pose.)</li>
 * <li>Third person (how a friend sees you): the rifle shouldered in both hands and aimed where you look, shaking as it charges,
 * thrown up by the shot; the harpoon aimed, then hauled hand over hand; a flail swung out to the side; the meteor dive head first,
 * body tipped along the dive, both fists ahead.</li>
 * <li>Any body thrown by these (meteor shockwave, flail, rail shot, the well) turns over end on end about the way it was thrown,
 * slowing, from the synced tumble.</li>
 * </ul>
 */
public final class WildMotion {
	private static boolean pushed;

	private WildMotion() {
	}

	// ---------------------------------------------------------------- first person

	public static boolean begin(InteractionHand hand, ItemStack stack, PoseStack pose, float partial) {
		pushed = false;
		if (hand != InteractionHand.MAIN_HAND) return false;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return false;
		boolean rifle = stack.getItem() instanceof RailRifleItem, harpoon = stack.getItem() instanceof ChainHarpoonItem, core = stack.getItem() instanceof MeteorCoreItem;
		if (!rifle && !harpoon && !core) return false;
		long now = mc.level.getGameTime();
		float t = now + partial;
		WildFx.Moment m = WildFx.HANDS.get(p.getId());
		float since = m == null ? 999 : m.since(now, partial);
		pose.pushPose();
		pushed = true;
		if (rifle) rifle(pose, p, m, since, t, partial);
		else if (harpoon) harpoon(pose, p, m, since, t);
		else core(pose, m, since, t);
		return true;
	}

	private static void rifle(PoseStack pose, LocalPlayer p, WildFx.Moment m, float since, float t, float partial) {
		if (p.isUsingItem() && p.getUseItem().getItem() instanceof RailRifleItem) {
			float c = RailRifleItem.charge(p.getTicksUsingItem());
			float amp = 0.002f + 0.007f * c * c;
			float full = c >= 1 ? 0.5f : 1f;
			pose.translate(amp * full * Mth.sin(t * 3.7f) + amp * 0.5f * Mth.sin(t * 11.3f), amp * full * Mth.cos(t * 4.9f), 0.05f * c);
			pose.translate(-0.04f * c, 0.02f * c, 0);
		}
		if (m != null && m.kind() == WildFx.RAIL_FIRE && since < 9) {
			float k = since < 1 ? since : 1 - (since - 1) / 8;
			k = k * k * (3 - 2 * k) * Math.max(0.2f, m.k());
			pose.translate(0, 0.06f * k, 0.24f * k);
			pose.rotateDegrees(Axis.XP, 16f * k);
			pose.rotateDegrees(Axis.ZP, -4f * k);
		}
		if (m != null && m.kind() == WildFx.RAIL_FIZZLE && since < 8) {
			float k = 1 - since / 8;
			pose.translate(0, -0.03f * k, 0);
			pose.rotateDegrees(Axis.XP, -5f * k);
		}
	}

	private static void harpoon(PoseStack pose, LocalPlayer p, WildFx.Moment m, float since, float t) {
		if (m != null && m.kind() == WildFx.HARPOON_FIRE && since < 7) {
			float k = 1 - since / 7;
			pose.translate(0, 0.04f * k, 0.14f * k);
			pose.rotateDegrees(Axis.XP, 10f * k);
		}
		boolean reel = p.isUsingItem() && p.getUseItem().getItem() instanceof ChainHarpoonItem && m != null && m.kind() != WildFx.HARPOON_FIRE;
		if (reel) {
			// Hauling: the crank goes round, the whole thing strains toward the line.
			pose.translate(0.015f * Mth.sin(t * 1.3f), -0.03f + 0.02f * Mth.cos(t * 1.3f), -0.05f);
			pose.rotateDegrees(Axis.ZP, 7f * Mth.sin(t * 1.3f));
			pose.rotateDegrees(Axis.XP, -6f + 2f * Mth.sin(t * 9f));
		}
		if (m != null && m.kind() == WildFx.HARPOON_FLAIL && since < 6) {
			float k = (1 - since / 6) * Math.max(0.3f, m.k());
			pose.translate(-0.12f * k, 0.03f * k, -0.04f * k);
			pose.rotateDegrees(Axis.YP, -22f * k);
			pose.rotateDegrees(Axis.ZP, 10f * k);
		}
		if (m != null && m.kind() == WildFx.HARPOON_HOOK && since < 6) {
			float k = 1 - since / 6;
			pose.translate(0, 0, -0.08f * k);
			pose.rotateDegrees(Axis.XP, -7f * k);
		}
	}

	private static void core(PoseStack pose, WildFx.Moment m, float since, float t) {
		// A hot lump that will not keep still in the hand.
		pose.translate(0, 0.012f * Mth.sin(t * 0.17f), 0);
		pose.rotateDegrees(Axis.YP, 6f * Mth.sin(t * 0.09f));
		if (m != null && m.kind() == WildFx.METEOR_DIVE && since < m.ticks() + 4) {
			float k = Math.min(1, (m.ticks() + 4 - since) / 4f);
			float sh = 0.012f * Math.max(0.3f, m.k());
			pose.translate(-0.12f * k + sh * Mth.sin(t * 7.1f), 0.1f * k + sh * Mth.cos(t * 8.3f), -0.28f * k);
			pose.rotateDegrees(Axis.XP, -28f * k);
		}
		if (m != null && m.kind() == WildFx.METEOR_LAND && since < 12) {
			float k = since < 2 ? since / 2 : 1 - (since - 2) / 10;
			pose.translate(0, -0.26f * k, -0.12f * k);
			pose.rotateDegrees(Axis.XP, 34f * k);
		}
	}

	public static void end(PoseStack pose) {
		if (!pushed) return;
		pushed = false;
		pose.popPose();
	}

	// ---------------------------------------------------------------- third person and tumbles

	private record Look(int hold, boolean using, float charge, int kind, float since, float k, boolean right, float t, float tumble, Vector3f axis,
			float dive, float height) {
	}

	private static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "lanternring wild powers");
	private static final int NONE = 0, RIFLE = 1, HARPOON = 2, CORE = 3;

	public static void extract(LivingEntity e, LivingEntityRenderState state) {
		FabricRenderState s = (FabricRenderState) state;
		long now = e.level().getGameTime();
		float partial = state.ageInTicks - (float) Math.floor(state.ageInTicks);
		float t = now + partial;
		// A thrown body turning over: the angle so far, slowing to a stop over its ticks.
		float tumble = 0;
		Vector3f axis = null;
		WildFx.Moment tm = WildFx.TUMBLES.get(e.getId());
		if (tm != null) {
			float since = tm.since(now, partial);
			if (since >= 0 && since < tm.ticks()) {
				float T = tm.ticks();
				tumble = tm.k() * since * (1 - since / (2 * T));
				axis = new Vector3f((float) tm.where().x, (float) tm.where().y, (float) tm.where().z);
			}
		}
		int hold = NONE;
		boolean using = false, right = true;
		float charge = 0, dive = 0;
		WildFx.Moment m = WildFx.HANDS.get(e.getId());
		float since = m == null ? 999 : m.since(now, partial);
		if (m != null && m.kind() == WildFx.METEOR_DIVE && since < m.ticks() + 4) dive = Math.min(1, (m.ticks() + 4 - since) / 4f) * Math.min(1, since / 4f + 0.5f);
		if (e instanceof Avatar a) {
			ItemStack st = a.getMainHandItem();
			hold = st.getItem() instanceof RailRifleItem ? RIFLE : st.getItem() instanceof ChainHarpoonItem ? HARPOON : st.getItem() instanceof MeteorCoreItem || a.getOffhandItem().getItem() instanceof MeteorCoreItem ? CORE : NONE;
			using = a.isUsingItem() && a.getUsedItemHand() == InteractionHand.MAIN_HAND;
			if (using && hold == RIFLE) charge = RailRifleItem.charge(a.getTicksUsingItem());
			right = a.getMainArm() == HumanoidArm.RIGHT;
		}
		if (hold == NONE && axis == null && dive == 0) {
			if (s.getData(KEY) != null) s.setData(KEY, null);
			return;
		}
		s.setData(KEY, new Look(hold, using, charge, m == null ? 0 : m.kind(), since, m == null ? 0 : m.k(), right, t, tumble, axis, dive, e.getBbHeight()));
	}

	/** At the end of the game's own body turn: the tumble of a thrown body, and the meteor dive's head-first tip. */
	public static void rotate(LivingEntityRenderState state, PoseStack pose) {
		Look l = ((FabricRenderState) state).getData(KEY);
		if (l == null) return;
		float h = l.height * 0.5f;
		if (l.axis != null && l.tumble != 0) {
			// The axis is in the world; here the pose is already turned by the body's yaw (180 - bodyRot).
			Vector3f local = new Quaternionf().rotateY(-(180 - state.bodyRot) * Mth.DEG_TO_RAD).transform(new Vector3f(l.axis));
			if (local.lengthSquared() > 1e-6f) pose.rotateAround(new Quaternionf().rotateAxis(l.tumble * Mth.DEG_TO_RAD, local.normalize()), 0, h, 0);
		}
		if (l.dive > 0) {
			// Head first along the dive, as the game lays a swimmer down.
			float tip = -(90 + Math.max(10, state.xRot)) * l.dive;
			pose.rotateAround(Axis.XP.rotationDegrees(tip), 0, h, 0);
		}
	}

	public static void pose(PlayerModel model, AvatarRenderState state) {
		Look l = ((FabricRenderState) state).getData(KEY);
		if (l == null || state.swimAmount > 0.1f) return;
		ModelPart arm = l.right ? model.rightArm : model.leftArm, other = l.right ? model.leftArm : model.rightArm;
		float side = l.right ? 1 : -1;
		float hx = model.head.xRot, hy = model.head.yRot;
		if (l.dive > 0) {
			// Both fists ahead of the dive (overhead, since the body is tipped), the core hand leading.
			arm.xRot = Mth.lerp(l.dive, arm.xRot, -3.05f + 0.06f * Mth.sin(l.t * 2.1f));
			arm.yRot = Mth.lerp(l.dive, arm.yRot, 0);
			arm.zRot = Mth.lerp(l.dive, arm.zRot, side * 0.08f);
			other.xRot = Mth.lerp(l.dive, other.xRot, -2.9f + 0.06f * Mth.cos(l.t * 2.3f));
			other.zRot = Mth.lerp(l.dive, other.zRot, -side * 0.18f);
			model.rightLeg.xRot = Mth.lerp(l.dive, model.rightLeg.xRot, 0.1f);
			model.leftLeg.xRot = Mth.lerp(l.dive, model.leftLeg.xRot, -0.05f);
			return;
		}
		boolean fire = l.kind == WildFx.RAIL_FIRE && l.since < 9, land = l.kind == WildFx.METEOR_LAND && l.since < 12;
		if (l.hold == RIFLE) {
			// Shouldered in both hands, aimed where he looks; the off hand under the barrel.
			float shake = l.using ? (0.01f + 0.04f * l.charge * l.charge) * Mth.sin(l.t * 4.3f) : 0;
			float kick = fire ? (1 - l.since / 9) * 0.5f : 0;
			arm.xRot = -Mth.HALF_PI + hx - kick + shake;
			arm.yRot = -side * 0.08f + hy;
			arm.zRot = 0;
			other.xRot = -Mth.HALF_PI + hx + 0.1f - kick + shake;
			other.yRot = side * 0.55f + hy;
			other.zRot = 0;
		} else if (l.hold == HARPOON) {
			boolean flail = l.kind == WildFx.HARPOON_FLAIL && l.since < 6;
			if (flail) {
				// Swung out wide, the chain hand round to the side.
				arm.xRot = -1.35f;
				arm.yRot = -side * 0.4f;
				arm.zRot = side * 1.15f;
				other.xRot = -0.6f;
				other.zRot = -side * 0.4f;
			} else if (l.using && l.kind != WildFx.HARPOON_FIRE) {
				// Hand over hand on the reel.
				float a = Mth.sin(l.t * 1.3f) * 0.35f;
				arm.xRot = -1.25f + hx * 0.6f + a;
				arm.yRot = -side * 0.1f + hy;
				other.xRot = -1.25f + hx * 0.6f - a;
				other.yRot = side * 0.45f + hy;
			} else {
				float kick = l.kind == WildFx.HARPOON_FIRE && l.since < 7 ? (1 - l.since / 7) * 0.4f : 0;
				arm.xRot = -Mth.HALF_PI + hx - kick;
				arm.yRot = -side * 0.08f + hy;
				other.xRot = -1.2f + hx * 0.5f - kick;
				other.yRot = side * 0.5f + hy;
			}
		} else if (l.hold == CORE) {
			if (land) {
				// The landing: both fists down into the ground, shoulders up.
				float k = l.since < 2 ? l.since / 2 : 1 - (l.since - 2) / 10;
				arm.xRot = Mth.lerp(k, arm.xRot, -0.35f);
				arm.zRot = Mth.lerp(k, arm.zRot, side * 0.35f);
				other.xRot = Mth.lerp(k, other.xRot, -0.35f);
				other.zRot = Mth.lerp(k, other.zRot, -side * 0.35f);
			} else {
				// The core held up a little, never still.
				arm.xRot = arm.xRot * 0.5f - 0.45f + 0.05f * Mth.sin(l.t * 0.17f);
			}
		}
	}
}
