package com.sparky.lanternring.mixin;

import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SpeedMath;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ⚡ SUPERSPEED time-slow: round a runner at the top of a run, mobs, arrows and dropped things tick once in a few ticks. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelSpeedMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void lanternring$timeSlow(Entity entity, CallbackInfo ci) {
		int period = SpeedFields.period(entity, false);
		if (period > 1 && !SpeedMath.ticksNow(((ServerLevel) (Object) this).getGameTime(), entity.getId(), period)) ci.cancel();
	}
}
