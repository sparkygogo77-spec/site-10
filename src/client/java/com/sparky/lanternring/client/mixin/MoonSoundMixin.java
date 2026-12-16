package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 🌙 The world goes quiet on the way up; only the flight's own sounds stay. */
@Mixin(SoundEngine.class)
public abstract class MoonSoundMixin {
	@Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true)
	private void lanternring$hush(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
		float left = MoonClient.worldSound();
		if (left < 0.999f && !sound.getIdentifier().getPath().startsWith("space_")) cir.setReturnValue(cir.getReturnValueF() * left);
	}
}
