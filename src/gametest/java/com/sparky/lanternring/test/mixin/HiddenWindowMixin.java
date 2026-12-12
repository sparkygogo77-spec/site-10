package com.sparky.lanternring.test.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Lets the screenshot tests run on a PC without a window showing: with -Dlanternring.hiddenWindow=true
 * (what agents/testview/clientshot.mjs passes) the game's SDL window is made hidden. The game still draws
 * every frame into its own framebuffer, which is what takeScreenshot reads, so the pictures are the same.
 */
@Mixin(Window.class)
public class HiddenWindowMixin {
	private static final long SDL_WINDOW_HIDDEN = 0x8L;

	@ModifyArg(method = "createWindow", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/device/GpuBackend;createWindow(Ljava/lang/String;IIJ)J"), index = 3)
	private long lanternring$hideWindow(long flags) {
		return Boolean.getBoolean("lanternring.hiddenWindow") ? flags | SDL_WINDOW_HIDDEN : flags;
	}
}
