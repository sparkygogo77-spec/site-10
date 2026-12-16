package com.sparky.lanternring.mixin;

import com.sparky.lanternring.speed.SpeedFields;
import com.sparky.lanternring.speed.SuperSpeed;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ⚡ SUPERSPEED: a second of super speed costs the food a second of sprinting does (not one sprint's worth per block), and
 * the feet patter instead of playing a step for every block run (60 a second at the top).
 */
@Mixin(Player.class)
public abstract class PlayerSpeedMixin {
	@ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
	private float lanternring$runHunger(float amount) {
		return SuperSpeed.hunger((Player) (Object) this, amount);
	}

	@Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
	private void lanternring$patter(BlockPos pos, BlockState state, CallbackInfo ci) {
		Player self = (Player) (Object) this;
		boolean fast = SpeedFields.isFastRunner(self) || SuperSpeed.speed(self) > 12;
		if (fast && self.tickCount % 3 != 0) ci.cancel();
	}
}
