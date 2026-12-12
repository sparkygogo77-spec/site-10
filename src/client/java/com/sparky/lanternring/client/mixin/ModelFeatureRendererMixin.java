package com.sparky.lanternring.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.client.wound.WoundedModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 🩸 BULLETWOUND: models are posed only now, as they are drawn: a hurt body's parts bend and come apart here, its clothes' and armour's with them (client wound/WoundedModel). */
@Mixin(ModelFeatureRenderer.class)
public abstract class ModelFeatureRendererMixin {
	@WrapOperation(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
	private void lanternring$wounds(Model<?> model, PoseStack stack, VertexConsumer vc, int light, int overlay, int tint, Operation<Void> draw,
			@Local(argsOnly = true) ModelFeatureRenderer.Submit<?> submit) {
		if (!WoundedModel.begin(model, submit.state())) {
			draw.call(model, stack, vc, light, overlay, tint);
			return;
		}
		try {
			draw.call(model, stack, vc, light, overlay, tint);
			WoundedModel.skin(stack, vc, light, overlay, tint);
		} finally {
			WoundedModel.end();
		}
	}
}
