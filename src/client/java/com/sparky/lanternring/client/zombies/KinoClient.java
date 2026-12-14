package com.sparky.lanternring.client.zombies;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.feel.Feel;
import com.sparky.lanternring.net.ZmFeelPayload;
import com.sparky.lanternring.net.ZmHudPayload;
import com.sparky.lanternring.net.ZmUsePayload;
import com.sparky.lanternring.zombies.Zombies;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;

/** 🧟 ZOMBIEFINISH: the theatre on the player's side: its things drawn, its screen, what the view feels, and the use key. */
public final class KinoClient {
	private static int held;

	private KinoClient() {
	}

	public static void register() {
		EntityRendererRegistry.register(Zombies.KINO_PROP, KinoPropRenderer::new);
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LanternRing.id("zombies"), ZombieHud::extract);
		ClientPlayNetworking.registerGlobalReceiver(ZmHudPayload.TYPE, (p, context) -> ZombieHud.set(p));
		ClientPlayNetworking.registerGlobalReceiver(ZmFeelPayload.TYPE, (p, context) -> Feel.post(p.kind(), p.strength()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> ZombieHud.set(ZmHudPayload.NONE)));
		// F does what the screen says (the same as a right click on the thing), so buying never gets in the way of aiming.
		// Held at a window it puts board after board back. With nothing to use, F is the swap key as ever.
		ClientTickEvents.START_CLIENT_TICK.register(KinoClient::tick);
	}

	private static void tick(Minecraft mc) {
		ZombieHud.tick();
		if (mc.player == null || !ZombieHud.offers()) {
			held = 0;
			return;
		}
		boolean pressed = false;
		while (mc.options.keySwapOffhand.consumeClick()) pressed = true;
		boolean down = mc.options.keySwapOffhand.isDown() && mc.gui.screen() == null;
		held = down ? held + 1 : 0;
		if ((pressed || down && ZombieHud.holds() && held % 5 == 0) && ClientPlayNetworking.canSend(ZmUsePayload.TYPE)) ClientPlayNetworking.send(ZmUsePayload.USE);
	}
}
