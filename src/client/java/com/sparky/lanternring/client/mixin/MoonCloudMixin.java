package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🌙 No clouds in the void or on the moon. */
@Mixin(CloudRenderer.class)
public abstract class MoonCloudMixin {
	@Inject(method = {"render", "renderOit"}, at = @At("HEAD"), cancellable = true)
	private void lanternring$noClouds(CallbackInfo ci) {
		if (MoonClient.landHidden() || MoonClient.covers()) ci.cancel();
	}
}
