package com.sparky.lanternring.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 🩹 WOUNDSALL: a creature's own cry, to play it as a yelp or a roar (wound/Reactions). */
@Mixin(LivingEntity.class)
public interface LivingVoiceInvoker {
	@Invoker("getHurtSound")
	SoundEvent lanternring$cry(DamageSource source);
}
