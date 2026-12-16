package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.LanternShift;
import com.sparky.lanternring.client.SlideSlamClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 🎯 GUNFEEL (J, 16 Dec): sneak is Ctrl (the vanilla key), and the game also crouches while the Shift crouch is toggled on
 * and through a slide (low enough for a 1.5-block gap); flying, Shift still takes you down.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void lanternring$shiftSplit(CallbackInfo ci) {
		ClientInput self = (ClientInput) (Object) this;
		Input k = self.keyPresses;
		Minecraft mc = Minecraft.getInstance();
		boolean flying = mc.player != null && mc.player.getAbilities().flying;
		boolean shift = k.shift() || LanternShift.crouched() || SlideSlamClient.sliding() || flying && LanternShift.slideKey();
		if (shift != k.shift()) self.keyPresses = new Input(k.forward(), k.backward(), k.left(), k.right(), k.jump(), shift, k.sprint());
	}
}
