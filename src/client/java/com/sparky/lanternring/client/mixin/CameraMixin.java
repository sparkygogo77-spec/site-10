package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.client.RingShake;
import com.sparky.lanternring.client.SuperJumpInput;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The ring's shot kick (RingShake), the super jump's arc tilt and the charge takes' kneel: move the camera after it lines up with the player. */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow private float xRot;
	@Shadow private float yRot;
	@Shadow @Final private Quaternionf rotation;
	@Shadow @Final private Vector3f forwards;
	@Shadow @Final private Vector3f up;
	@Shadow @Final private Vector3f left;

	@Shadow private boolean detached;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(net.minecraft.world.phys.Vec3 position);

	@Shadow
	public abstract net.minecraft.world.phys.Vec3 position();

	@Shadow
	public abstract net.minecraft.world.entity.Entity entity();

	/**
	 * 🔍 VIEWMODEL: the gun in hand is drawn with its own field of view (gun lab, View), apart from the world's: the game draws
	 * hands at 70 degrees whatever the world's is, and this swaps the 70 for the one set for that gun, keeping the game's own
	 * squeeze under water or when dying.
	 */
	@org.spongepowered.asm.mixin.injection.Inject(method = "calculateHudFov", at = @At("RETURN"), cancellable = true)
	private void lanternring$gunFov(float partial, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
		Float own = com.sparky.lanternring.client.gunbench.ViewModel.heldFov();
		if (own != null) cir.setReturnValue(cir.getReturnValueF() * own / net.minecraft.client.Camera.BASE_HUD_FOV);
		com.sparky.lanternring.client.gunbench.ViewModel.drawnFov = cir.getReturnValueF();
	}

	/** 🌙 MOONFLIGHT: the view drifts toward the moon before the camera reads it. */
	@Inject(method = "alignWithEntity", at = @At("HEAD"))
	private void lanternring$moonGuide(float partialTicks, CallbackInfo ci) {
		if (entity() instanceof net.minecraft.client.player.LocalPlayer me) com.sparky.lanternring.client.moon.MoonClient.guide(me);
	}

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void lanternring$shotKick(float partialTicks, CallbackInfo ci) {
		// Freeze markup's free camera (FreezeCam): fly from the eye while the body stays put, drawn from outside.
		if (com.sparky.lanternring.client.FreezeCam.active) {
			setPosition(com.sparky.lanternring.client.FreezeCam.pos);
			setRotation(com.sparky.lanternring.client.FreezeCam.yaw, com.sparky.lanternring.client.FreezeCam.pitch);
			detached = true;
			return;
		}
		// J's charge takes: in first person the view kneels and leans with the body (LanternShrine.eye).
		if (!detached && entity() instanceof net.minecraft.client.player.LocalPlayer player && com.sparky.lanternring.client.LanternShrine.active()) {
			setPosition(com.sparky.lanternring.client.LanternShrine.eye(position(), player.getPosition(partialTicks),
					player.getEyeHeight(net.minecraft.world.entity.Pose.STANDING), partialTicks));
		}
		RingShake.update();
		float tilt = SuperJumpInput.tilt(partialTicks);
		// Pass 444: the slide drops the view low, eases out each step down, and rolls (half as much in third person).
		float slideRoll = 0f;
		if (entity() instanceof net.minecraft.client.player.LocalPlayer) {
			double drop = com.sparky.lanternring.client.SlideSlamClient.cameraDrop(partialTicks);
			if (drop != 0) setPosition(position().add(0, drop, 0));
			slideRoll = com.sparky.lanternring.client.SlideSlamClient.cameraRoll(partialTicks) * (detached ? 0.5f : 1f);
			// ⚡ SUPERSPEED: a lean into turns at speed, and the skid's tilt.
			slideRoll += com.sparky.lanternring.client.SuperSpeedClient.roll(partialTicks) * (detached ? 0.5f : 1f) * com.sparky.lanternring.client.feel.Feel.tiltScale();
		}
		// 🌬 FEEL: every event's nod, roll and shake (half in third person), and the third-person camera trailing the speed.
		float feelPitch = 0f, feelYaw = 0f, feelRoll = 0f;
		if (entity() instanceof net.minecraft.client.player.LocalPlayer) {
			float k = detached ? 0.5f : 1f;
			feelPitch = com.sparky.lanternring.client.feel.Feel.pitch(partialTicks) * k;
			feelYaw = com.sparky.lanternring.client.feel.Feel.yaw(partialTicks) * k;
			feelRoll = com.sparky.lanternring.client.feel.Feel.roll(partialTicks) * k;
			// 🌙 MOONFLIGHT: the air shaking him, and a lean as the moon comes round.
			feelPitch += com.sparky.lanternring.client.moon.MoonClient.shake(0, partialTicks) * k;
			feelYaw += com.sparky.lanternring.client.moon.MoonClient.shake(1, partialTicks) * k;
			feelRoll += (com.sparky.lanternring.client.moon.MoonClient.shake(2, partialTicks) + com.sparky.lanternring.client.moon.MoonClient.roll(partialTicks)) * k;
			if (detached) {
				net.minecraft.world.phys.Vec3 trail = com.sparky.lanternring.client.feel.Feel.followOffset(partialTicks);
				if (trail.lengthSqr() > 1e-6) setPosition(position().add(trail));
			}
		}
		// 🩸 Your gun's kick: the view goes up a little, comes past level and settles (GunKick).
		com.sparky.lanternring.client.wound.GunKick.frame();
		// 🩹 Your own wounds: the jolt of a round, the dip on a hurt leg, the hand that wanders (OwnWounds).
		com.sparky.lanternring.client.wound.OwnWounds.frame();
		if (entity() instanceof net.minecraft.client.player.LocalPlayer) {
			float k = detached ? 0.5f : 1f;
			feelPitch += com.sparky.lanternring.client.wound.GunKick.viewPitch() * k;
			feelYaw += com.sparky.lanternring.client.wound.GunKick.viewYaw() * k;
			feelRoll += com.sparky.lanternring.client.wound.GunKick.viewRoll() * k;
			float[] own = com.sparky.lanternring.client.wound.OwnWounds.view((net.minecraft.client.player.LocalPlayer) entity(), 1);
			feelPitch += own[0] * k;
			feelYaw += own[1] * k;
			feelRoll += own[2] * k;
			// 🎭 DOOMGAME: hurled by Doom's beam, the view goes head over heels (full turns, in both views).
			feelPitch += com.sparky.lanternring.client.doom.DoomTumble.pitch(partialTicks);
		}
		slideRoll += feelRoll;
		if (RingShake.pitch == 0f && RingShake.yaw == 0f && RingShake.roll == 0f && tilt == 0f && slideRoll == 0f && feelPitch == 0f && feelYaw == 0f) return;
		setRotation(yRot + RingShake.yaw + feelYaw, xRot + RingShake.pitch + tilt + feelPitch);
		rotation.rotateZ((RingShake.roll + slideRoll) * ((float) Math.PI / 180f));
		rotation.transform(0f, 0f, -1f, forwards);
		rotation.transform(0f, 1f, 0f, up);
		rotation.transform(-1f, 0f, 0f, left);
	}
}
