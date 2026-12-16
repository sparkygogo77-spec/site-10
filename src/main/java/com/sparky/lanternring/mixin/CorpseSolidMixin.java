package com.sparky.lanternring.mixin;

import com.sparky.lanternring.body.Corpses;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 🩸 BODIES: a body on the ground is in the way: what walks into it bumps it or steps up onto it (J: "create obstacles for other mobs"). */
@Mixin(Entity.class)
public abstract class CorpseSolidMixin {
	@Inject(method = "canBeCollidedWith", at = @At("HEAD"), cancellable = true)
	private void lanternring$inTheWay(Entity other, CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (other != self && Corpses.is(self) && !Corpses.is(other)) cir.setReturnValue(true);
	}
}
