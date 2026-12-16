package com.sparky.lanternring.client.toolkit;

import com.sparky.lanternring.toolkit.ChainsawItem;
import com.sparky.lanternring.toolkit.ToolFx;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 🪚 TOOLKIT, third person (how everyone else sees you): a chainsaw carried in both hands, the off hand on the front handle;
 * the cord yanked by the off hand; the saw bucking and both arms pushed forward while it cuts. An axe bitten into wood or a
 * body keeps the arm out at it, then jerks back on the wrench. All from synced state (the saw on the stack, {@link ToolFx}).
 */
public final class ToolPoses {
	private record Hold(int saw, float pull, float stuck, float wrench, boolean right, float t) {
	}

	private static final RenderStateDataKey<Hold> KEY = RenderStateDataKey.create(() -> "lanternring toolkit hold");

	private ToolPoses() {
	}

	public static void extract(LivingEntity e, LivingEntityRenderState state) {
		if (!(e instanceof Avatar p)) return;
		FabricRenderState s = (FabricRenderState) state;
		ItemStack stack = p.getMainHandItem();
		boolean saw = stack.getItem() instanceof ChainsawItem, axe = stack.is(ItemTags.AXES);
		if (!saw && !axe) {
			if (s.getData(KEY) != null) s.setData(KEY, null);
			return;
		}
		long now = e.level().getGameTime();
		float t = now + (state.ageInTicks - (float) Math.floor(state.ageInTicks));
		float pull = 0, stuck = 0, wrench = 0;
		ToolFx.Moment m = ToolFx.SEEN.get(e.getId());
		if (m != null) {
			float since = t - m.at();
			if (m.kind() == ToolFx.SAW_PULL && since < 10) pull = since < 3 ? since / 3 : 1 - (since - 3) / 7;
			if ((m.kind() == ToolFx.AXE_STICK || m.kind() == ToolFx.AXE_STICK_BODY) && since < m.ticks()) stuck = Math.min(1, since / 2);
			if (m.kind() == ToolFx.AXE_PULL && since < 5) wrench = 1 - since / 5;
		}
		s.setData(KEY, new Hold(saw ? ChainsawItem.state(stack) + 1 : 0, Mth.clamp(pull, 0, 1), stuck, wrench, p.getMainArm() == HumanoidArm.RIGHT, t));
	}

	public static void pose(PlayerModel m, AvatarRenderState state) {
		Hold h = ((FabricRenderState) state).getData(KEY);
		if (h == null || state.swimAmount > 0.1f) return;
		ModelPart arm = h.right ? m.rightArm : m.leftArm, other = h.right ? m.leftArm : m.rightArm;
		float side = h.right ? 1 : -1;
		if (h.saw > 0) {
			int st = h.saw - 1;
			boolean cutting = st >= ChainsawItem.REV;
			float buck = st == ChainsawItem.OFF ? 0 : (cutting ? 0.06f : 0.015f) * (float) Math.sin(h.t * (cutting ? 2.7f : 1.9f));
			float push = cutting ? 0.35f : 0;
			arm.xRot = -0.75f - push + buck + m.head.xRot * 0.4f;
			arm.yRot = side * 0.1f;
			arm.zRot = 0;
			// The off hand on the front handle, or yanking the cord up and out.
			other.xRot = -0.95f - push + buck + m.head.xRot * 0.4f - h.pull * 1.3f;
			other.yRot = side * (0.55f - h.pull * 0.4f);
			other.zRot = side * h.pull * 0.5f;
			return;
		}
		if (h.stuck > 0) {
			arm.xRot = Mth.lerp(h.stuck, arm.xRot, -1.25f + m.head.xRot * 0.6f);
			arm.yRot = Mth.lerp(h.stuck, arm.yRot, -side * 0.15f);
		}
		if (h.wrench > 0) arm.xRot = Mth.lerp(h.wrench, arm.xRot, -2.1f);
	}
}
