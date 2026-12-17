package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.BuildInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	/** 🔧 GUNBENCH: zoomed in, the mouse turns you as much less as the view is nearer. */
	@org.spongepowered.asm.mixin.injection.ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 0)
	private double lanternring$aimTurn(double x) {
		return x * com.sparky.lanternring.client.zombies.GunInput.fov() * com.sparky.lanternring.client.doom.DoomTumble.control();
	}

	@org.spongepowered.asm.mixin.injection.ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 1)
	private double lanternring$aimTilt(double y) {
		return y * com.sparky.lanternring.client.zombies.GunInput.fov() * com.sparky.lanternring.client.doom.DoomTumble.control();
	}

	/**
	 * While a build is being chosen the wheel scrolls designs, and while a Lasso catch is held it moves
	 * the bubble out or in, not the hotbar (see BuildInput, LassoFx).
	 */
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void lanternring$scrollBuilds(long window, double x, double y, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (window == mc.getWindow().handle() && (BuildInput.scroll(mc, y) || com.sparky.lanternring.client.LassoFx.scroll(mc, y))) ci.cancel();
	}
}
