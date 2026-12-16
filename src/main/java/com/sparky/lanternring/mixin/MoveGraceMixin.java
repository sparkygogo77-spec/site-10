package com.sparky.lanternring.mixin;

import com.sparky.lanternring.MoveGrace;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 🌐 MPSYNC: no "moved too quickly" snap-back and no "Flying is not enabled" kick while a ring move carries the player (see {@link MoveGrace}). */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MoveGraceMixin {
	@Shadow
	public ServerPlayer player;
	@Shadow
	private int aboveGroundTickCount;

	@Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
	private void lanternring$moveGrace(boolean fallFlying, CallbackInfoReturnable<Boolean> cir) {
		if (MoveGrace.active(player)) cir.setReturnValue(false);
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void lanternring$floatGrace(CallbackInfo ci) {
		if (MoveGrace.active(player)) aboveGroundTickCount = 0;
	}
}
