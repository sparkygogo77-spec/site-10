package com.sparky.lanternring.mixin;

import com.sparky.lanternring.speed.SpeedFields;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * ⚡ SUPERSPEED: fast enough, water's surface holds you (SpeedFields.walksOnWater: only the local runner, on the client,
 * whose move the server takes). The top of the water is solid at its own height, so you run on it, not in it.
 */
@Mixin(LiquidBlock.class)
public abstract class LiquidBlockSpeedMixin {
	@Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true)
	private void lanternring$runOnWater(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
		if (!(context instanceof EntityCollisionContext ec) || !SpeedFields.walksOnWater(ec.getEntity())) return;
		FluidState fluid = state.getFluidState();
		if (!fluid.is(FluidTags.WATER) || !level.getFluidState(pos.above()).isEmpty()) return;
		VoxelShape top = Shapes.box(0, 0, 0, 1, Math.max(0.1, fluid.getHeight(level, pos)), 1);
		if (ec.isAbove(top, pos, true)) cir.setReturnValue(top);
	}
}
