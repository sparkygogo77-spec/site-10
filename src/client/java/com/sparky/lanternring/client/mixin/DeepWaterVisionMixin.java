package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eyes get used to water in half a minute, and the game then brightens any water colour to full: the deep would glow.
 * In our deep zones that sight fades with depth instead, so it gets darker and closer all the way down.
 */
@Mixin(LocalPlayer.class)
public abstract class DeepWaterVisionMixin {
	@Inject(method = "getWaterVision", at = @At("RETURN"), cancellable = true)
	private void lanternring$dimWithDepth(CallbackInfoReturnable<Float> cir) {
		LocalPlayer me = (LocalPlayer) (Object) this;
		double y = me.getEyeY();
		if (y >= DeepSeasBiomeSource.TWILIGHT_TOP || cir.getReturnValueF() <= 0) return;
		if (!com.sparky.lanternring.sea.DeepWater.deepZone(me.level().getBiome(me.blockPosition()))) return;
		// 1 at the top of the twilight, under a third at y 0, almost none at the trench floor.
		float down = Mth.clamp((DeepSeasBiomeSource.TWILIGHT_TOP - (float) y) / 85f, 0f, 1f);
		cir.setReturnValue(cir.getReturnValueF() * Mth.lerp((float) Math.pow(down, 0.35), 1f, 0.06f + 0.16f * com.sparky.lanternring.sea.DiveLight.level(me) / 15f));   // your own light matters: it lifts the murk a little too
	}
}
