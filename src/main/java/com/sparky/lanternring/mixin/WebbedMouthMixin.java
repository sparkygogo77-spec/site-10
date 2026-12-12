package com.sparky.lanternring.mixin;

import com.sparky.lanternring.web.WebGlob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A mob whose mouth is webbed shut can't bite (WebGlob, Pass 443); a zombie's own doHurtTarget calls this first. */
@Mixin(Mob.class)
public abstract class WebbedMouthMixin {
	@Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
	private void lanternring$webbedMouth(ServerLevel level, Entity target, CallbackInfoReturnable<Boolean> cir) {
		if (WebGlob.mouth((Mob) (Object) this)) {
			WebGlob.bitesStopped++;
			cir.setReturnValue(false);
		}
	}
}
