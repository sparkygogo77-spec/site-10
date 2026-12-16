package com.sparky.lanternring.client;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;

/**
 * 🌐 MPSYNC: one of the two clients in the two-player run (agents/testview/mp2.mjs). With
 * {@code -Dlanternring.mpShots=<folder>} it saves a picture each time the server's scene says "[mpshot] name"
 * (as {@code <player>-<name>.png}) and closes the game when the server says "[mpdone]" or the connection ends.
 */
public final class MpShots {
	private MpShots() {
	}

	public static void register() {
		String dir = System.getProperty("lanternring.mpShots", "");
		if (dir.isEmpty()) return;
		Path out = Path.of(dir);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			String text = message.getString();
			Minecraft mc = Minecraft.getInstance();
			if (text.startsWith("[mpshot] ")) {
				String name = text.substring(9).replaceAll("[^a-z0-9_]", "");
				String who = mc.getUser().getName();
				// A tick later, so the world has drawn what the scene just did.
				mc.execute(() -> ShotCapture.grab(mc, img -> {
					try {
						Files.createDirectories(out);
						ImageIO.write(img, "png", out.resolve(who + "-" + name + ".png").toFile());
					} catch (Exception e) {
						com.sparky.lanternring.LanternRing.LOGGER.warn("[mp2] picture not saved: {}", e.toString());
					}
				}));
			} else if (text.startsWith("[mplab] ")) {
				// 🔬 LABFIX: the server's lab scene: open B or H the way the keys do, or shut it.
				String which = text.substring(8);
				mc.execute(() -> {
					if (which.equals("b")) com.sparky.lanternring.client.gunlab.LabScreen.open(mc);
					else if (which.equals("h")) PowerLabScreen.open(mc);
					else mc.setScreenAndShow(null);
				});
			} else if (text.equals("[mpdone]")) {
				mc.execute(mc::stop);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(client::stop));
	}
}
