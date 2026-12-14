package com.sparky.lanternring.mixin;

import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonWorld;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A fall on the moon hurts as much as it is slow: a third of the pull, a third of the height. */
@Mixin(LivingEntity.class)
public abstract class MoonFallMixin {
	@ModifyVariable(method = "calculateFallDamage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double lanternring$moonFall(double distance) {
		return MoonWorld.is(((LivingEntity) (Object) this).level()) ? distance * MoonSettings.GRAVITY.get() : distance;
	}
}
