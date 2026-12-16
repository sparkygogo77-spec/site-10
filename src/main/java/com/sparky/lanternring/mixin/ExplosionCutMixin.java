package com.sparky.lanternring.mixin;

import com.sparky.lanternring.chips.Chips;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 🧱 CHIPFALL item 6: after an explosion breaks its blocks (TNT, creepers, a ring's beam blast), the blocks around the hole
 * are bitten into by the same cuts rounds make, and whatever hangs on nothing then falls.
 */
@Mixin(ServerExplosion.class)
public abstract class ExplosionCutMixin {
	@Shadow
	@Final
	private ServerLevel level;
	@Shadow
	@Final
	private Vec3 center;
	@Shadow
	@Final
	private float radius;

	@Inject(method = "interactWithBlocks", at = @At("TAIL"))
	private void lanternring$cutAround(List<BlockPos> broken, CallbackInfo ci) {
		Chips.blasted(level, center, radius, broken);
	}
}
