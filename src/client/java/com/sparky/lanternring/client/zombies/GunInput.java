package com.sparky.lanternring.client.zombies;

import com.sparky.lanternring.net.GunInputPayload;
import com.sparky.lanternring.zombies.GunSpec;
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
		return mc.player == null || mc.player.isSpectator() ? null : com.sparky.lanternring.client.gunbench.GunClient.spec(mc.player.getMainHandItem());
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
		boolean aims = gun && mc.player.isUsingItem() && mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND && canAim(mc);
		// 🔧 As quick as this gun comes up with what is on it.
		GunSpec s = held(mc);
		float step = s == null ? 0.25f : (float) (1 / Math.max(1, s.aim_s * 20));
		aim = Mth.clamp(aim + (aims ? step : -Math.max(step, 0.2f)), 0, 1);
	}

	/** 🎯 GUNFEEL (J, 16 Dec): no sights while sprinting; in a slide from the point set in the Ring Lab (default 40%). */
	public static boolean canAim(Minecraft mc) {
		if (mc.player == null) return false;
		if (com.sparky.lanternring.client.SlideSlamClient.sliding())
			return com.sparky.lanternring.client.SlideSlamClient.slideThrough() >= com.sparky.lanternring.client.LabSettings.get().gunSlideAds.from();
		return !mc.player.isSprinting();
	}

	/** 🎯 GUNFEEL: the shot's push on the view: out at once, then back as the gun resettles (0 to 1). */
	private static float push;
	private static long pushAt = Long.MIN_VALUE;

	/** Your gun went off: the view pushes out a little and comes back (Ring Lab "Shot push"). */
	public static void pushed(float amount) {
		push = Math.min(1.5f, amount * com.sparky.lanternring.client.LabSettings.get().gunPush.amount());
		pushAt = System.nanoTime();
	}

	private static float pushNow() {
		if (push <= 0) return 0;
		float t = (System.nanoTime() - pushAt) / 1e9f;
		if (t > 0.5f) return push = 0;
		// Out in 40 ms, back over the rest.
		return push * (t < 0.04f ? t / 0.04f : (float) Math.exp(-(t - 0.04f) * 9));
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
		float out = 1 + 0.035f * pushNow();
		return out * aimFov();
	}

	private static float aimFov() {
		if (aim <= 0) return 1;
		GunSpec s = held(Minecraft.getInstance());
		// From outside a scope does not bring things nearer.
		double zoom = s == null ? 1 : Minecraft.getInstance().options.getCameraType().isFirstPerson() ? s.zoom : Math.min(1.25, s.zoom);
		return 1 / Mth.lerp(aim(1), 1, (float) Math.max(1, zoom));
	}
}
