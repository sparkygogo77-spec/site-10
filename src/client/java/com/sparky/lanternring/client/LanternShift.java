package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.ShiftKey;
import com.sparky.lanternring.net.GunInputPayload;
import com.sparky.lanternring.zombies.ZombieGun;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * 🎯 GUNFEEL (J, 16 Dec): the controls split. Shift is "Slide / ring Shift": a slide when you are fast enough, the ring's
 * abilities as before, and tapped while standing still it toggles a crouch (sneak's rules: you fit under a gap of one
 * and a half blocks and do not walk off edges). Sneak itself moves to Ctrl. On the first start with this jar, a sneak
 * still on Left Shift moves to Left Ctrl, and a sprint on Left Ctrl moves to Left Alt (both can be changed in Controls).
 */
public final class LanternShift {
	/** A tap: down and up within this many ticks, without a click between. */
	private static final int TAP = 6;
	private static final String MOVED = "lanternring-keys-gunfeel.done";
	private static KeyMapping key;
	private static boolean down, crouch, clicked;
	private static int held;
	private static boolean stillAtPress;

	private LanternShift() {
	}

	public static void register(KeyMapping.Category category) {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.slide", InputConstants.Type.KEYBOARD, InputConstants.KEY_LSHIFT, category));
		ShiftKey.local = LanternShift::down;
		ClientLifecycleEvents.CLIENT_STARTED.register(LanternShift::moveKeys);
		ClientTickEvents.START_CLIENT_TICK.register(LanternShift::tick);
	}

	/** The ring's Shift is held (or Ctrl, sneaking). */
	public static boolean down() {
		Minecraft mc = Minecraft.getInstance();
		return key != null && key.isDown() || mc.options != null && mc.options.keyShift.isDown();
	}

	/** The Slide / ring Shift key (tests hold it). */
	public static KeyMapping key() {
		return key;
	}

	/** Only the Slide / ring Shift key itself. */
	public static boolean slideKey() {
		return key != null && key.isDown();
	}

	/** The crouch Shift toggled on standing still. */
	public static boolean crouched() {
		return crouch;
	}

	/** Shift was used with another key this press (Shift + C picks the super speed feel): its release is no crouch tap. */
	public static void used() {
		clicked = true;
	}

	private static void moveKeys(Minecraft mc) {
		Path done = mc.gameDirectory.toPath().resolve("config").resolve(MOVED);
		if (Files.exists(done)) return;
		try {
			moveKeysNow(mc);
			Files.createDirectories(done.getParent());
			Files.writeString(done, "GUNFEEL moved sneak to Left Ctrl (sprint to Left Alt if it was there) once; change them in Controls.\n");
		} catch (Exception e) {
			com.sparky.lanternring.LanternRing.LOGGER.warn("GUNFEEL could not move the sneak key", e);
		}
	}

	/** Sneak off Left Shift onto Left Ctrl (and sprint off Left Ctrl onto Left Alt), saved. */
	public static void moveKeysNow(Minecraft mc) {
		{
			boolean changed = false;
			if (mc.options.keyShift.saveString().equals("key.keyboard.left.shift")) {
				if (mc.options.keySprint.saveString().equals("key.keyboard.left.control")) mc.options.keySprint.setKey(InputConstants.getKey("key.keyboard.left.alt"));
				mc.options.keyShift.setKey(InputConstants.getKey("key.keyboard.left.control"));
				changed = true;
			}
			if (changed) {
				KeyMapping.resetMapping();
				mc.options.save();
			}
		}
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		boolean now = slideKey() && mc.gui.screen() == null;
		if (p == null) {
			down = crouch = false;
			return;
		}
		if (now != down && ClientPlayNetworking.canSend(GunInputPayload.TYPE))
			ClientPlayNetworking.send(new GunInputPayload(now ? ZombieGun.SHIFT_DOWN : ZombieGun.SHIFT_UP));
		int clicks = 0;
		while (key.consumeClick()) clicks++;
		// Down and up again inside one tick: a tap all the same.
		boolean quick = !now && !down && clicks > 0;
		if (now && !down || quick) {
			held = 0;
			clicked = false;
			stillAtPress = p.onGround() && p.getDeltaMovement().horizontalDistance() < 0.06 && !p.getAbilities().flying && !p.isPassenger() && !p.isInWater();
		}
		if (now) {
			held++;
			clicked |= mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
		}
		// A tap standing still toggles the crouch; a slide, a hold or a click with it is the ring's.
		if ((!now && down || quick) && held <= TAP && stillAtPress && !clicked && !SlideSlamClient.sliding()) crouch = !crouch;
		// Running, jumping, flying or swimming stand you up.
		if (crouch && (p.isSprinting() || mc.options.keyJump.isDown() || p.getAbilities().flying || p.isInWater() || p.isPassenger() || !p.isAlive())) crouch = false;
		down = now;
	}
}
