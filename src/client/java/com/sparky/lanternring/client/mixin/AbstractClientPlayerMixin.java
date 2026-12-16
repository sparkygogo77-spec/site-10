package com.sparky.lanternring.client.mixin;

import com.sparky.lanternring.OmegaBeams;
import com.sparky.lanternring.SuperJumps;
import com.sparky.lanternring.client.RingShake;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla widens the view with movement speed, so super sprint's speed boost would push the FOV
 * to its 150% limit. Here super sprint only adds a touch over the normal sprint widening, at full
 * speed, and less in third person where the camera is already pulled back.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	/** Vanilla's own sprint widening (sprint speed 0.13 over walk 0.1: (1.3 + 1) / 2). */
	private static final float SPRINT_FOV = 0.15f;
	/** What super sprint adds on top at full speed, first and third person. */
	private static final float EXTRA_FIRST = 0.05f, EXTRA_THIRD = 0.02f;
	/** The blur pick's full boost: the extra reaches its cap here. */
	private static final float FULL_BOOST = 1.2f;

	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$capSuperSprint(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
		AttributeInstance speed = self.getAttribute(Attributes.MOVEMENT_SPEED);
		// Locked in place by the omega beams: the speed lock mustn't zoom the view in like slowness.
		if (speed != null && speed.getModifier(OmegaBeams.LOCK) != null) {
			cir.setReturnValue(1f);
			return;
		}
		AttributeModifier sprint = speed == null ? null : speed.getModifier(SuperJumps.SPRINT_ID);
		if (sprint == null) return;
		boolean third = !firstPerson || !Minecraft.getInstance().options.getCameraType().isFirstPerson();
		float extra = (third ? EXTRA_THIRD : EXTRA_FIRST) * Math.min(1f, (float) sprint.amount() / FULL_BOOST);
		float cap = 1f + effectScale * (SPRINT_FOV + extra);
		if (cir.getReturnValueF() > cap) cir.setReturnValue(cap);
	}

	/** Pass 444: sliding widens the view a little (and keeps the sprint widening the crouch would drop), eased in and out. */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$slideFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player) return;
		float w = com.sparky.lanternring.client.SlideSlamClient.fovWeight();
		if (w <= 0f) return;
		// 🌬 FEEL: the slide's widening now comes from feel.json ("slide.fov") and the Lab's Feel tab.
		float slideFov = com.sparky.lanternring.client.feel.Feel.num("slide.fov", com.sparky.lanternring.client.SlideSlamClient.FOV)
				* com.sparky.lanternring.client.feel.Feel.fovScale();
		float slide = 1f + effectScale * (SPRINT_FOV + slideFov);
		cir.setReturnValue(net.minecraft.util.Mth.lerp(w, cir.getReturnValueF(), Math.max(cir.getReturnValueF(), slide)));
	}

	/** 🌬 FEEL: every event's view widening or narrowing (feel.json), eased by the event's envelope. */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$feelFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player) return;
		float k = com.sparky.lanternring.client.feel.Feel.fov(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (Math.abs(k - 1f) > 1e-4f) cir.setReturnValue(cir.getReturnValueF() * (1f + (k - 1f) * effectScale));
	}

	/**
	 * Pass 445: the web states' own view (WebFeel): it narrows as the slingshot is pulled back, snaps wide on the
	 * launch and widens with the fling's speed (Pass 441's rush; J: "subtly affect FOV").
	 */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$webFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player) return;
		float k = com.sparky.lanternring.client.WebFeel.fov(effectScale);
		if (Math.abs(k - 1f) > 1e-4f) cir.setReturnValue(cir.getReturnValueF() * k);
	}

	/** ⚡ SUPERSPEED: the view stretches wider with the run (the feel's "fov" slider), times the game's FOV effects and the Lab's Feel tab. */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$superSpeedFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player) return;
		float k = com.sparky.lanternring.client.SuperSpeedClient.fov(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)) - 1f;
		if (k > 1e-4f) cir.setReturnValue(cir.getReturnValueF() * (1f + k * effectScale * com.sparky.lanternring.client.feel.Feel.fovScale()));
	}

	/** 🩸 Aiming down a gun's sights narrows the view by its own zoom (GunInput). */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$gunAim(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player) return;
		float k = com.sparky.lanternring.client.zombies.GunInput.fov();
		if (k < 0.9999f) cir.setReturnValue(cir.getReturnValueF() * k);
	}

	/** 🌙 MOONFLIGHT: space slowly opens round him in the void, then closes on the moon (MoonClient's dolly zoom). */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$moonFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if ((Object) this != Minecraft.getInstance().player) return;
		float k = com.sparky.lanternring.client.moon.MoonClient.fov();
		if (Math.abs(k - 1f) > 1e-4f) cir.setReturnValue(cir.getReturnValueF() * k);
	}

	/** Your own sonic boom kicks the field of view out a few degrees and lets it spring back (RingShake.fovKick). */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
	private void lanternring$sonicBoomKick(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		float kick = RingShake.fovKick();
		if (kick <= 0f || (Object) this != Minecraft.getInstance().player) return;
		int fov = Minecraft.getInstance().options.fov().get();
		cir.setReturnValue(cir.getReturnValueF() * (1f + kick / Math.max(30, fov)));
	}
}
