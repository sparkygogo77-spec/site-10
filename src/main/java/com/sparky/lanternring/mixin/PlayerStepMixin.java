package com.sparky.lanternring.mixin;

import com.sparky.lanternring.zombies.Noise;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🎯 GUNFEEL (J, 15 Dec): steps are louder (the step is played again on top) and the monsters near enough hear them. */
@Mixin(Player.class)
public abstract class PlayerStepMixin {
	@Inject(method = "playStepSound", at = @At("TAIL"))
	private void lanternring$louderSteps(BlockPos pos, BlockState state, CallbackInfo ci) {
		Player self = (Player) (Object) this;
		if (self.isShiftKeyDown() || self.isSilent()) return;
		SoundType t = state.getSoundType();
		self.playSound(t.getStepSound(), t.getVolume() * (self.isSprinting() ? 0.3f : 0.2f), t.getPitch() * 0.95f);
		if (self.level() instanceof ServerLevel level && self.tickCount % 2 == 0) Noise.step(level, self);
	}
}
