package com.sparky.lanternring.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.wound.WoundedModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🩸 BULLETWOUND: a body's wounds go with it to where it is drawn (client wound/WoundedModel), and one that drags itself lies down. */
@Mixin(LivingEntityRenderer.class)
public abstract class WoundedRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
	private void lanternring$wounds(LivingEntity e, LivingEntityRenderState state, float partial, CallbackInfo ci) {
		// 🩸 BODIES: a body that stays has no red flash and no tip-over of the game's; it falls its own way.
		com.sparky.lanternring.client.wound.CorpseClient.extract(e, state, partial);
		com.sparky.lanternring.client.wound.SwayClient.extract(e, state, partial);
		WoundedModel.extract(e, state, partial);
		com.sparky.lanternring.client.wound.GunPoses.extract(e, state);
		com.sparky.lanternring.client.toolkit.ToolPoses.extract(e, state);
		com.sparky.lanternring.flight.slam.client.SlamPoses.extract(e, state, partial);
		com.sparky.lanternring.client.trees.rip.RipPoses.extract(e, state);
		com.sparky.lanternring.powers.wild.client.WildMotion.extract(e, state);
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
	private void lanternring$feet(LivingEntityRenderState state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		WoundedModel.feet(state, stack);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void lanternring$lieDown(LivingEntityRenderState state, PoseStack stack, float bodyRot, float scale, CallbackInfo ci) {
		com.sparky.lanternring.flight.slam.client.SlamPoses.lie(state, stack);
		WoundedModel.lieDown(state, stack);
		com.sparky.lanternring.client.wound.CorpseClient.lie(state, stack);
		com.sparky.lanternring.client.wound.SwayClient.lean(state, stack);
		com.sparky.lanternring.powers.wild.client.WildMotion.rotate(state, stack);
	}

	/** What it holds and wears is hung on its arms as they are bent. */
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
	private void lanternring$heldByWounded(LivingEntityRenderState state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		WoundedModel.poseForLayers(state, ((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel());
	}
}
