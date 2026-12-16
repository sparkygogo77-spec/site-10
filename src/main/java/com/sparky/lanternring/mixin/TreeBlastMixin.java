package com.sparky.lanternring.mixin;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🌳 TREERIP: a blast that cut a trunk knocks the rest of the tree over (TreeBlast). */
@Mixin(ServerExplosion.class)
public abstract class TreeBlastMixin {
	@Inject(method = "interactWithBlocks", at = @At("TAIL"))
	private void lanternring$blastFells(List<BlockPos> blocks, CallbackInfo ci) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		com.sparky.lanternring.trees.rip.TreeBlast.blasted(self.level(), self.center(), blocks);
	}
}
