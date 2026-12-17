package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.client.CorpsTint;
import com.sparky.lanternring.item.PowerBatteryItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.LanternFirstPerson;
import com.sparky.lanternring.client.RingFirstPerson;
import com.sparky.lanternring.client.RiotShields;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void lanternring$ringAndLantern(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState,
			float partialTick, float xRot, InteractionHand hand, float swing, ItemStack stack, float equip,
			PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		// 🗡 Sword patterns, guard, kneeling and the quick knife (popped again at the end of the draw).
		com.sparky.lanternring.client.melee.MeleeFirstPerson.begin(playerState, hand, stack, poseStack, collector, light, partialTick);
		// 🪚 The weight of an axe or a chainsaw in your hands (popped again at the end of the draw).
		com.sparky.lanternring.client.toolkit.ToolFirstPerson.begin(hand, stack, poseStack, partialTick);
		com.sparky.lanternring.powers.wild.client.WildMotion.begin(hand, stack, poseStack, partialTick);
		// 🩸 A gun in the main hand, drawn before anything else.
		if (com.sparky.lanternring.client.wound.GunFirstPerson.render(playerState, hand, equip, stack, poseStack, collector, light, partialTick)) {
			com.sparky.lanternring.powers.wild.client.WildMotion.end(poseStack);
			com.sparky.lanternring.client.toolkit.ToolFirstPerson.end(poseStack);
			com.sparky.lanternring.client.melee.MeleeFirstPerson.end(poseStack);
			ci.cancel();
			return;
		}
		// The raised ring Shield, in front of the hand holding the ring.
		RiotShields.submitFirstPerson(poseStack, collector, hand, partialTick);
		// The Hammer mode's construct hammer, swung down in front of you.
		com.sparky.lanternring.client.HammerHold.submitFirstPerson(poseStack, collector, hand, partialTick);
		// The lantern summoned from its own slot floats on the off-hand side, whatever that hand holds.
		if (hand == InteractionHand.OFF_HAND) LanternFirstPerson.renderSlot(playerState, poseStack, collector, light, partialTick);
		// The ring and lantern are drawn in their corps' colour (see CorpsTint).
		Corps before = CorpsTint.enter(stack.getItem() instanceof PowerBatteryItem ? Corps.ofLantern(stack) : Corps.of(stack));
		boolean drawn;
		try {
			// Pass 844 S3b: the construct sword in the ring hand, formed and swung as in Blender.
			drawn = com.sparky.lanternring.client.WebShooterFirstPerson.render(playerState, hand, swing, equip, stack, poseStack, collector, light, partialTick)
					|| com.sparky.lanternring.client.SwordSwing.render(playerState, hand, stack, poseStack, collector, light, partialTick)
					|| RingFirstPerson.render(playerState, hand, swing, equip, stack, poseStack, collector, light, partialTick)
					|| LanternFirstPerson.render(playerState, hand, swing, equip, stack, poseStack, collector, light, partialTick);
		} finally {
			CorpsTint.restore(before);
		}
		if (drawn) {
			com.sparky.lanternring.powers.wild.client.WildMotion.end(poseStack);
			com.sparky.lanternring.client.toolkit.ToolFirstPerson.end(poseStack);
			com.sparky.lanternring.client.melee.MeleeFirstPerson.end(poseStack);
			ci.cancel();
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("RETURN"))
	private void lanternring$toolPoseEnd(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState,
			float partialTick, float xRot, InteractionHand hand, float swing, ItemStack stack, float equip,
			PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		com.sparky.lanternring.powers.wild.client.WildMotion.end(poseStack);
		com.sparky.lanternring.client.toolkit.ToolFirstPerson.end(poseStack);
		com.sparky.lanternring.client.melee.MeleeFirstPerson.end(poseStack);
	}

	/** 🗡 A sword's swing is drawn by MeleeFirstPerson (its pattern's move), so the game's own jab is left out. */
	@ModifyVariable(method = "submitArmWithItem", at = @At("HEAD"), argsOnly = true, ordinal = 2)
	private float lanternring$swordSwing(float swing, PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState,
			float partialTick, float xRot, InteractionHand hand, float swingArg, ItemStack stack, float equip,
			PoseStack poseStack, SubmitNodeCollector collector, int light) {
		return com.sparky.lanternring.client.melee.MeleeFirstPerson.swing(hand, stack, swing);
	}
}
