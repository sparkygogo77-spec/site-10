package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.moon.MoonClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 🌙 No loading screen between the earth and the moon: the change of world happens in the black, with the sky going on. */
@Mixin(ClientPacketListener.class)
public abstract class MoonSwapMixin {
	@Redirect(method = "startWaitingForNewLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private void lanternring$noScreen(Minecraft mc, Screen screen) {
		if (!MoonClient.hidesLoading()) mc.setScreenAndShow(screen);
	}
}
