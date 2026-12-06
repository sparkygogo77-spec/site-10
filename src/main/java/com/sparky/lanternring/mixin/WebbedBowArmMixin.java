package com.sparky.lanternring.mixin;

import com.sparky.lanternring.web.WebGlob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A skeleton whose bow arm is webbed to its bow can't loose an arrow (WebGlob, Pass 443). */
@Mixin(AbstractSkeleton.class)
public abstract class WebbedBowArmMixin {
	@Inject(method = "performRangedAttack", at = @At("HEAD"), cancellable = true)
	private void lanternring$webbedBowArm(LivingEntity target, float power, CallbackInfo ci) {
		if (WebGlob.bowArm((AbstractSkeleton) (Object) this)) {
			WebGlob.shotsStopped++;
			ci.cancel();
		}
	}
}
