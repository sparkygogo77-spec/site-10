package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SpeedMath;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ⚡ SUPERSPEED time-slow on the client: what the client moves by itself (arrows, dropped things, falling blocks) ticks
 * as slowly as the server's world round the runner, so it does not run ahead and snap back. Mobs are moved by the
 * server's slowed ticks already. Drawn smooth by EntityRenderDispatcherSpeedMixin.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelSpeedMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void lanternring$timeSlow(Entity entity, CallbackInfo ci) {
		if (entity instanceof LivingEntity) return;
		int period = SpeedFields.period(entity, true);
		if (period > 1 && !SpeedMath.ticksNow(((ClientLevel) (Object) this).getGameTime(), entity.getId(), period)) ci.cancel();
	}
}
