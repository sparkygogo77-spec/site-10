package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 🌙 The moon flight's haze, and the grey edge of the moon's own land. */
@Mixin(FogRenderer.class)
public abstract class MoonFogMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void lanternring$moonFog(Camera camera, int chunks, DeltaTracker delta, float darken, ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		MoonClient.fog(cir.getReturnValue(), camera, chunks * 16f);
	}
}
