package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.SlideSlamClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pass 444: crouch holds you back from ledges (vanilla sneak), which stopped a slide dead at the top of every step down.
 * While you slide it does not, so the slide carries over the edge and hugs the steps (SlideGround.snapDown).
 */
@Mixin(Player.class)
public abstract class SlideEdgeMixin {
	@Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
	private void lanternring$slideOverEdges(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof LocalPlayer && SlideSlamClient.sliding()) cir.setReturnValue(false);
	}
}
