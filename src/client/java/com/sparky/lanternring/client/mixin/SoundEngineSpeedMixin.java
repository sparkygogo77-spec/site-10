package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.SpeedSounds;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ⚡ SUPERSPEED time-slow: the slowed world sounds lower (the runner's own wind does not). */
@Mixin(SoundEngine.class)
public abstract class SoundEngineSpeedMixin {
	@Inject(method = "calculatePitch", at = @At("RETURN"), cancellable = true)
	private void lanternring$slowPitch(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
		float k = SpeedSounds.worldPitch(sound);
		if (k < 0.999f) cir.setReturnValue(cir.getReturnValueF() * k);
	}
}
