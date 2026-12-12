package com.sparky.lanternring.mixin;

import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our overworld counts as a normal one, so making or opening a world shows no "experimental settings" warning. */
@Mixin(WorldDimensions.class)
public abstract class WorldDimensionsMixin {
	@Inject(method = "isStableOverworld", at = @At("HEAD"), cancellable = true)
	private static void lanternring$deepSeas(LevelStem stem, CallbackInfoReturnable<Boolean> cir) {
		if (stem.generator().getBiomeSource() instanceof DeepSeasBiomeSource) cir.setReturnValue(true);
	}
}
