package com.sparky.lanternring.client.zombies;

import com.sparky.lanternring.net.GunInputPayload;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGun;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;

/**
 * 🧟 KINO: your hands on a gun, as in the Builder: left click pulls the trigger (and lets go of it), never swings or mines;
 * right click held aims down the sights and narrows the view by the gun's own zoom. R reloads (LanternKeyInput).
 */
public final class GunInput {
	private static boolean down;
	private static float aim, aimO;

	private GunInput() {
	}

	private static GunSpec held(Minecraft mc) {
		return mc.player == null || mc.player.isSpectator() ? null : Guns.of(mc.player.getMainHandItem());
	}

	/** A gun is in hand: left click is its trigger. */
	public static boolean ownsLeftClick(Minecraft mc) {
		return held(mc) != null;
	}

	/** Before the game reads its keys: the clicks go to the gun, aiming or not. */
	public static void startTick(Minecraft mc) {
		boolean gun = held(mc) != null && mc.gui.screen() == null && mc.player.isAlive(), clicked = false;
		if (gun) while (mc.options.keyAttack.consumeClick()) clicked = true;
		boolean want = gun && mc.options.keyAttack.isDown();
		if (clicked || want && !down) {
			// A second quick click inside one tick is a pull of its own.
			if (down) send(ZombieGun.UP);
			send(ZombieGun.DOWN);
			down = true;
		}
		if (down && !want) {
			send(ZombieGun.UP);
			down = false;
		}
		aimO = aim;
		boolean aims = gun && mc.player.isUsingItem() && mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND;
		aim = Mth.clamp(aim + (aims ? 0.25f : -0.25f), 0, 1);
	}

	private static void send(int what) {
		if (ClientPlayNetworking.canSend(GunInputPayload.TYPE)) ClientPlayNetworking.send(new GunInputPayload(what));
	}

	/** How far the sights are up: 0 at rest, 1 in the middle of the view. */
	public static float aim(float partial) {
		float a = Mth.lerp(partial, aimO, aim);
		return a * a * (3 - 2 * a);
	}

	/** What the view's width is multiplied by. */
	public static float fov() {
		if (aim <= 0) return 1;
		GunSpec s = held(Minecraft.getInstance());
		return s == null ? 1 : 1 / Mth.lerp(aim(1), 1, (float) Math.max(1, s.zoom));
	}
}
