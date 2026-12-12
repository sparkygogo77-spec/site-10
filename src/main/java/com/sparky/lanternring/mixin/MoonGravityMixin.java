package com.sparky.lanternring.mixin;

import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonWorld;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Everything falls slower on the moon: people, mobs, arrows, dropped things and falling blocks. */
@Mixin(Entity.class)
public abstract class MoonGravityMixin {
	@Inject(method = "getGravity", at = @At("RETURN"), cancellable = true)
	private void lanternring$moonGravity(CallbackInfoReturnable<Double> cir) {
		if (MoonWorld.is(((Entity) (Object) this).level())) cir.setReturnValue(cir.getReturnValueD() * MoonSettings.GRAVITY.get());
	}
}
