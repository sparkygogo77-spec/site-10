package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🌙 The same as MoonLandMixin for water and glass when "improved transparency" is on. */
@Mixin(ChunkSectionsToRender.class)
public abstract class MoonOitMixin {
	@Inject(method = "renderOit", at = @At("HEAD"), cancellable = true)
	private void lanternring$noGlass(CallbackInfo ci) {
		if (MoonClient.landHidden()) ci.cancel();
	}
}
