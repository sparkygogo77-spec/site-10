package com.sparky.lanternring.client.trees.rip;

import com.sparky.lanternring.trees.rip.RipNet;
import com.sparky.lanternring.trees.rip.RipTuning;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * 🌳 TREERIP, third person (how everyone else sees him): on the rip both arms drive up and heave; holding trees, both arms
 * stay raised toward them, swaying with their weight; a throw whips the right arm over and down; dragging a redwood, both
 * hands low on it; a swing carries both arms across. From synced state (the trees he holds, {@link TreeRipClient#SEEN}).
 */
public final class RipPoses {
	private record Hold(int held, boolean drag, int moment, float since, boolean right, float t) {
	}

	private static final RenderStateDataKey<Hold> KEY = RenderStateDataKey.create(() -> "lanternring tree rip hold");

	private RipPoses() {
	}

	public static void extract(LivingEntity e, LivingEntityRenderState state) {
		if (!(e instanceof Avatar p)) return;
		FabricRenderState s = (FabricRenderState) state;
		int[] h = TreeRipClient.HOLDERS.get(e.getId());
		TreeRipClient.Moment m = TreeRipClient.SEEN.get(e.getId());
		long now = e.level().getGameTime();
		float t = now + (state.ageInTicks - (float) Math.floor(state.ageInTicks));
		float since = m == null ? 999 : t - m.at();
		boolean recent = m != null && since < 24;
		if (h == null && !recent) {
			if (s.getData(KEY) != null) s.setData(KEY, null);
			return;
		}
		s.setData(KEY, new Hold(h == null ? 0 : h[0], h != null && h[1] > 0, recent ? m.kind() : 0, since, p.getMainArm() == HumanoidArm.RIGHT, t));
	}

	public static void pose(PlayerModel m, AvatarRenderState state) {
		Hold h = ((FabricRenderState) state).getData(KEY);
		if (h == null || state.swimAmount > 0.1f) return;
		ModelPart arm = h.right ? m.rightArm : m.leftArm, other = h.right ? m.leftArm : m.rightArm;
		float side = h.right ? 1 : -1;
		float look = m.head.xRot * 0.5f;
		if (h.drag) {
			// Both hands low on the trunk in front; a swing carries both arms across.
			float swing = 0;
			if (h.moment == RipNet.Fx.SWING) {
				float u = Mth.clamp(h.since / RipTuning.SWING_TIME.ticks(), 0, 1);
				swing = (1 - 2 * (u * u * (3 - 2 * u))) * 0.9f;
			}
			arm.xRot = -0.95f + look;
			other.xRot = -0.95f + look;
			arm.yRot = side * (-0.3f) + swing;
			other.yRot = side * 0.3f + swing;
			arm.zRot = other.zRot = 0;
			return;
		}
		float x = h.held > 0 ? -2.05f + (float) Math.sin(h.t * 0.11) * 0.05f + look : arm.xRot;
		float spread = h.held > 0 ? 0.22f + h.held * 0.04f : 0;
		if (h.moment == RipNet.Fx.RIP && h.since < 14) {
			// Drive up, then heave.
			float u = h.since / 14f;
			x = u < 0.35f ? Mth.lerp(u / 0.35f, -1.1f, -2.7f) : Mth.lerp((u - 0.35f) / 0.65f, -2.7f, -2.05f);
			spread = 0.35f;
		}
		if (h.held > 0 || h.moment == RipNet.Fx.RIP) {
			arm.xRot = x;
			other.xRot = x + 0.08f;
			arm.yRot = -side * spread;
			other.yRot = side * spread;
			arm.zRot = side * 0.12f;
			other.zRot = -side * 0.12f;
		}
		if (h.moment == RipNet.Fx.THROW && h.since < 10) {
			// The throw: the arm whips over and down at the aim.
			float u = h.since / 10f;
			arm.xRot = u < 0.25f ? Mth.lerp(u / 0.25f, -2.6f, -3.0f) : Mth.lerp((u - 0.25f) / 0.75f, -3.0f, -0.7f + look);
			arm.yRot = -side * 0.1f;
		}
	}
}
