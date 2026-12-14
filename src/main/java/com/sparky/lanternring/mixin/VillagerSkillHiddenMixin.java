package com.sparky.lanternring.mixin;

import net.minecraft.world.entity.npc.villager.AbstractVillager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Nobody's skill is ever stated: the trade screen shows no level name and no bar, for any villager. The badge on the belt is
 * gone too (blank textures in assets/minecraft/textures/entity/villager/profession_level). How good he is shows in what he sells.
 */
@Mixin(AbstractVillager.class)
public abstract class VillagerSkillHiddenMixin {
	@Inject(method = "showProgressBar", at = @At("HEAD"), cancellable = true)
	private void lanternring$neverSay(CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(false);
	}
}
