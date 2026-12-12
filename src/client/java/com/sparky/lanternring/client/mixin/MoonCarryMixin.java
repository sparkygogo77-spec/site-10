package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 🌙 On the way to the moon the trip carries the body, not the game's own flying. */
@Mixin(Player.class)
public abstract class MoonCarryMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void lanternring$carry(Vec3 input, CallbackInfo ci) {
		if ((Object) this instanceof LocalPlayer me && MoonClient.carry(me)) ci.cancel();
	}
}
