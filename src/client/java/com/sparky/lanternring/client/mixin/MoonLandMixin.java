package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🌙 In the void no land is drawn, near or far: the haze covers it going, and covers it coming back. */
@Mixin(LevelRenderer.class)
public abstract class MoonLandMixin {
	@Redirect(method = {"executeSolid", "executeClassicTransparency"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V"))
	private void lanternring$noLand(ChunkSectionsToRender land, ChunkSectionLayerGroup group, RenderPass pass, GpuSampler sampler, GpuTextureView view, boolean wireframe) {
		if (!MoonClient.landHidden()) land.renderGroup(group, pass, sampler, view, wireframe);
	}

	@Inject(method = "submitBlockEntities", at = @At("HEAD"), cancellable = true)
	private void lanternring$noBlockEntities(PoseStack pose, LevelRenderState state, SubmitNodeCollector out, CallbackInfo ci) {
		if (MoonClient.landHidden()) ci.cancel();
	}
}
