package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SpeedMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * ⚡ SUPERSPEED time-slow: something that ticks once in N ticks (ClientLevelSpeedMixin) is drawn moving smoothly across
 * those N ticks, not jumping once and standing still.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherSpeedMixin {
	@ModifyVariable(method = "extractEntity", at = @At("HEAD"), argsOnly = true)
	private float lanternring$slowPartial(float partial, Entity entity, float original) {
		if (entity instanceof LivingEntity || entity.level() == null) return partial;
		int period = SpeedFields.period(entity, true);
		if (period <= 1) return partial;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return partial;
		return SpeedMath.stretchedPartial(partial, period, SpeedMath.phase(mc.level.getGameTime(), entity.getId(), period));
	}
}
