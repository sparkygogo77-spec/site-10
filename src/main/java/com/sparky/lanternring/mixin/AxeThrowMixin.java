package com.sparky.lanternring.mixin;

import com.sparky.lanternring.toolkit.AxeThrow;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 🪚 TOOLKIT: every axe can be wound up (hold use) and thrown (let go). Axes are plain items in 26.3, so this sits on Item. */
@Mixin(Item.class)
public abstract class AxeThrowMixin {
	@Inject(method = "use", at = @At("HEAD"), cancellable = true)
	private void lanternring$axeWindUp(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (AxeThrow.canThrow(player, hand, player.getItemInHand(hand))) {
			player.startUsingItem(hand);
			cir.setReturnValue(InteractionResult.CONSUME);
		}
	}

	@Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
	private void lanternring$axeUseDuration(ItemStack stack, LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
		if (AxeThrow.isAxe(stack)) cir.setReturnValue(AxeThrow.HOLD);
	}

	@Inject(method = "getUseAnimation", at = @At("HEAD"), cancellable = true)
	private void lanternring$axeUseAnimation(ItemStack stack, CallbackInfoReturnable<ItemUseAnimation> cir) {
		if (AxeThrow.isAxe(stack)) cir.setReturnValue(ItemUseAnimation.TRIDENT);
	}

	@Inject(method = "releaseUsing", at = @At("HEAD"), cancellable = true)
	private void lanternring$axeThrow(ItemStack stack, Level level, LivingEntity entity, int timeLeft, CallbackInfoReturnable<Boolean> cir) {
		if (AxeThrow.isAxe(stack)) cir.setReturnValue(AxeThrow.release(stack, level, entity, timeLeft));
	}
}
