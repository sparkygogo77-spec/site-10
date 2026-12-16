package com.sparky.lanternring.mixin;

import com.sparky.lanternring.body.Corpses;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 🩸 BODIES: a body that stays never runs the game's death (tipped over, then gone in a puff), and lies in a lying-down box. */
@Mixin(LivingEntity.class)
public abstract class CorpseKeepMixin {
	@Inject(method = "tickDeath", at = @At("HEAD"), cancellable = true)
	private void lanternring$stays(CallbackInfo ci) {
		if (Corpses.hold((LivingEntity) (Object) this)) ci.cancel();
	}

	@Inject(method = "getDimensions", at = @At("RETURN"), cancellable = true)
	private void lanternring$lying(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
		if (com.sparky.lanternring.body.CorpseState.of((LivingEntity) (Object) this) != null) cir.setReturnValue(Corpses.lying(cir.getReturnValue()));
	}
}
