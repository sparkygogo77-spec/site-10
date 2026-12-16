package com.sparky.lanternring.client.toolkit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.toolkit.ChainsawItem;
import com.sparky.lanternring.toolkit.ToolFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * 🪚 TOOLKIT, first person: the weight in your own hands, laid over the game's own hand and swing.
 * <ul>
 * <li>Axe: it comes up and back over the shoulder as its swing comes round (the wind-up; the game's swing brings it down);
 * after a chop it stays down in the wood with a shudder, then wrenches up and out; held to throw, the game's spear pose.</li>
 * <li>Chainsaw: the cord yank (the saw jerks up and back), a lumpy shiver at idle, and revving: pushed forward into the cut,
 * buzzing, bucking hard in a body or on stone.</li>
 * </ul>
 * {@link #begin} pushes one pose before the hand is drawn and {@link #end} pops it, whichever way the draw goes.
 */
public final class ToolFirstPerson {
	private static boolean pushed;
	private static float revEase, holdEase;

	private ToolFirstPerson() {
	}

	public static boolean begin(InteractionHand hand, ItemStack stack, PoseStack pose, float partial) {
		pushed = false;
		if (hand != InteractionHand.MAIN_HAND) return false;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return false;
		boolean saw = stack.getItem() instanceof ChainsawItem, axe = stack.is(ItemTags.AXES);
		if (!saw && !axe) return false;
		float t = mc.level.getGameTime() + partial;
		ToolFx.Moment m = ToolFx.SEEN.get(p.getId());
		float since = m == null ? 999 : t - m.at();
		pose.pushPose();
		pushed = true;
		if (saw) saw(pose, stack, m, since, t);
		else if (!p.isUsingItem()) axe(pose, p, m, since, t, partial);
		return true;
	}

	private static void saw(PoseStack pose, ItemStack stack, ToolFx.Moment m, float since, float t) {
		int st = ChainsawItem.state(stack);
		boolean cutting = st >= ChainsawItem.REV;
		revEase = Mth.approach(revEase, cutting ? 1 : 0, 0.05f);
		float amp = switch (st) {
			case ChainsawItem.OFF -> 0;
			case ChainsawItem.IDLE -> 0.0035f;
			case ChainsawItem.REV -> 0.006f;
			case ChainsawItem.CUT_WOOD -> 0.011f;
			default -> 0.02f;
		};
		// A shiver made of two beats (the engine's firing and its lump), never the same twice.
		float jx = amp * (float) (Math.sin(t * 5.3) + 0.5 * Math.sin(t * 13.1)), jy = amp * (float) (Math.cos(t * 6.7) + 0.5 * Math.sin(t * 11.3));
		pose.translate(jx, jy - 0.02f * revEase, -0.07f * revEase);
		pose.rotateDegrees(Axis.XP, -4f * revEase + (st >= ChainsawItem.CUT_FLESH ? 2.5f * (float) Math.sin(t * 2.9) : 0));
		if (m != null && m.kind() == ToolFx.SAW_PULL && since < 10) {
			float k = since < 3 ? since / 3 : 1 - (since - 3) / 7;
			pose.translate(0, 0.07f * k, 0.1f * k);
			pose.rotateDegrees(Axis.XP, 14f * k);
			pose.rotateDegrees(Axis.ZP, -6f * k);
		}
		if (m != null && m.kind() == ToolFx.SAW_KICK && since < m.ticks() + 2) {
			float k = 1 - since / (m.ticks() + 2);
			pose.translate(0, 0.03f * k, 0.06f * k);
			pose.rotateDegrees(Axis.XP, 6f * k);
		}
	}

	private static void axe(PoseStack pose, LocalPlayer p, ToolFx.Moment m, float since, float t, float partial) {
		boolean stuck = m != null && (m.kind() == ToolFx.AXE_STICK || m.kind() == ToolFx.AXE_STICK_BODY) && since < m.ticks();
		boolean wrench = m != null && m.kind() == ToolFx.AXE_PULL && since < 5;
		if (stuck) {
			// Down in the wood, arm out: it does not come back with the swing. A small shudder as it settles.
			float k = Math.min(1, since / 2), sh = since < 3 ? 1.2f * (float) Math.sin(since * 6) * (1 - since / 3) : 0;
			pose.translate(0, -0.08f * k, -0.12f * k);
			pose.rotateDegrees(Axis.XP, -35f * k + sh);
			return;
		}
		if (wrench) {
			// Wrenched out: up and back, fast, then settling.
			float k = 1 - since / 5;
			pose.translate(0, 0.06f * k, 0.08f * k);
			pose.rotateDegrees(Axis.XP, 28f * k);
			pose.rotateDegrees(Axis.ZP, -8f * k);
			return;
		}
		// The wind-up: back over the shoulder as the swing comes round, highest just before it is ready.
		float charge = p.getAttackStrengthScale(partial);
		float up = Mth.clamp((charge - 0.15f) / 0.85f, 0, 1);
		up = up * up * (3 - 2 * up);
		// Only while you keep swinging (holding attack): at rest the axe hangs as the game holds it.
		holdEase = Mth.approach(holdEase, Minecraft.getInstance().options.keyAttack.isDown() ? 1 : 0, 0.08f);
		up *= holdEase;
		pose.translate(0.02f * up, 0.09f * up, 0.07f * up);
		pose.rotateDegrees(Axis.XP, 30f * up);
		pose.rotateDegrees(Axis.ZP, -9f * up);
	}

	public static void end(PoseStack pose) {
		if (!pushed) return;
		pushed = false;
		pose.popPose();
	}
}
