package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.FastFlight;
import com.sparky.lanternring.client.FlightMoves;
import com.sparky.lanternring.client.PowerSlide;
import net.minecraft.world.phys.Vec2;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the ring glide going when it touches something, where vanilla would end it like an elytra. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	/** Hitting a wall stops vanilla sprinting, which would drop the glide back to slow flight. */
	@Inject(method = "shouldStopRunSprinting", at = @At("HEAD"), cancellable = true)
	private void lanternring$keepSprintOnWalls(CallbackInfoReturnable<Boolean> cir) {
		if (FastFlight.isGliding((LocalPlayer) (Object) this) || FlightMoves.grounded()) cir.setReturnValue(false);
		// ⚡ SUPERSPEED: a run up a wall, or across one you glance off, is still a sprint.
		if (com.sparky.lanternring.client.SuperSpeedClient.owns()) cir.setReturnValue(false);
	}

	/** The power landing's slide and stop dead (PowerSlide) take the movement keys. */
	@Inject(method = "modifyInput", at = @At("RETURN"), cancellable = true)
	private void lanternring$powerSlide(CallbackInfoReturnable<Vec2> cir) {
		if (PowerSlide.locked() || com.sparky.lanternring.client.CombatInput.locked()
				|| com.sparky.lanternring.client.SlideSlamClient.locked()) cir.setReturnValue(Vec2.ZERO);
		// ⚡ SUPERSPEED: the run sets the move itself; the keys' push on top would make it faster than its top.
		if (com.sparky.lanternring.client.SuperSpeedClient.steers()) cir.setReturnValue(Vec2.ZERO);
	}

	/** Web-shooters: the clicks and the lines' flight, before the move (WebShooterClient). */
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void lanternring$webBefore(CallbackInfo ci) {
		com.sparky.lanternring.client.WebShooterClient.beforeMove((LocalPlayer) (Object) this);
		com.sparky.lanternring.client.SlideSlamClient.beforeMove((LocalPlayer) (Object) this);
		// ⚡ SUPERSPEED: the run's speed along its heading, before the game moves you.
		com.sparky.lanternring.client.SuperSpeedClient.beforeMove((LocalPlayer) (Object) this);
	}

	/** Vanilla lands a flying player as soon as they touch the ground; the glide skims over it instead. */
	@Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;aiStep()V", shift = At.Shift.AFTER))
	private void lanternring$skimGround(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (self.onGround() && (FastFlight.isGliding(self) || FlightMoves.grounded())) self.setOnGround(false);
		// Web-shooters: the line's air, the slingshot, the corner wraps and the rope's pull, after the game's move.
		com.sparky.lanternring.client.WebShooterClient.afterMove(self);
		// Pass 442: the slide, the speed slam and the feet-first landings (SlideSlamClient).
		com.sparky.lanternring.client.SlideSlamClient.afterMove(self);
		// ⚡ SUPERSPEED: what the run hit (a wall to run up, one that stops you, water underfoot).
		com.sparky.lanternring.client.SuperSpeedClient.afterMove(self);
	}
}
