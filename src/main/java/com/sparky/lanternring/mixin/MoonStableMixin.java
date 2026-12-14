package com.sparky.lanternring.mixin;

import com.mojang.serialization.Lifecycle;
import com.sparky.lanternring.LanternRing;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The moon is an ordinary part of every world, so opening an old one shows no "experimental settings" warning. */
@Mixin(WorldDimensions.class)
public abstract class MoonStableMixin {
	@Inject(method = "checkStability", at = @At("HEAD"), cancellable = true)
	private static void lanternring$moon(ResourceKey<LevelStem> key, LevelStem stem, CallbackInfoReturnable<Lifecycle> cir) {
		if (key.identifier().getNamespace().equals(LanternRing.MOD_ID)) cir.setReturnValue(Lifecycle.stable());
	}
}
