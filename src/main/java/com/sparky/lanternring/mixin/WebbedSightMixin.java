package com.sparky.lanternring.mixin;

import com.sparky.lanternring.web.WebGlob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A web glob over an eye: the mob can't see what is on that side (WebGlob, Pass 443). */
@Mixin(LivingEntity.class)
public abstract class WebbedSightMixin {
	@Inject(method = "hasLineOfSight(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
	private void lanternring$webbedEye(Entity target, CallbackInfoReturnable<Boolean> cir) {
		if (WebGlob.blindTo((LivingEntity) (Object) this, target)) cir.setReturnValue(false);
	}
}
