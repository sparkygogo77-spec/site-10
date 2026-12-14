package com.sparky.lanternring.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.sparky.lanternring.client.moon.MoonClient;
import com.sparky.lanternring.client.moon.SpaceSky;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🌙 Space is drawn where the sky is: over it as he climbs out, instead of it once it covers everything. */
@Mixin(SkyRenderer.class)
public abstract class MoonSkyMixin {
	@Shadow @Final private RenderTarget renderTarget;

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void lanternring$space(ClientLevel level, float partialTick, Camera camera, SkyRenderState state, CallbackInfo ci) {
		MoonClient.frame(camera, partialTick, state.sunAngle);
	}

	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void lanternring$onlySpace(GpuBufferSlice fog, SkyRenderState state, CallbackInfo ci) {
		if (!MoonClient.covers()) return;
		RenderSystem.setShaderFog(fog);
		SpaceSky.render(renderTarget);
		ci.cancel();
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void lanternring$spaceOver(GpuBufferSlice fog, SkyRenderState state, CallbackInfo ci) {
		SpaceSky.render(renderTarget);
	}
}
