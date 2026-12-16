package com.sparky.lanternring.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.wound.OwnWounds;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🩹 WOUNDSALL: your own hurt arm shows its holes to you (client wound/OwnWounds). */
@Mixin(AvatarRenderer.class)
public abstract class AvatarHandMixin {
	@Inject(method = "renderHand", at = @At("TAIL"))
	private void lanternring$holes(PoseStack stack, SubmitNodeCollector collector, int light, Identifier skin, ModelPart arm, boolean sleeve, CallbackInfo ci) {
		OwnWounds.arm(stack, collector, light, arm, arm == ((AvatarRenderer<?>) (Object) this).getModel().rightArm);
		// 🎭 DOOMGAME: the suit's sleeve and gauntlet on your own arm.
		com.sparky.lanternring.client.doom.DoomFirstPerson.arm(stack, collector, light, arm, arm == ((AvatarRenderer<?>) (Object) this).getModel().rightArm);
	}
}
