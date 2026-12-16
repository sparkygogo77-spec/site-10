package com.sparky.lanternring;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 🌐 MPSYNC: the dedicated server boot test ({@code gradlew runServerBoot}, a CI step). With
 * {@code -Dlanternring.bootTest=true} a dedicated server that got all the way to "Done" with the mod loaded, and with no
 * client class anywhere on its path, writes {@code boot-ok.txt} in its run folder and stops; build.gradle fails the run
 * without that file. A mod class that reaches for the client on the server crashes the boot instead.
 */
public final class MpBoot {
	private MpBoot() {
	}

	public static void register() {
		if (!Boolean.getBoolean("lanternring.bootTest")) return;
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			String problem = null;
			if (FabricLoader.getInstance().getEnvironmentType() != EnvType.SERVER) problem = "not a dedicated server";
			else if (onPath("net.minecraft.client.Minecraft")) problem = "the client's classes are on the server's path, so this proves nothing";
			Path out = FabricLoader.getInstance().getGameDir().resolve("boot-ok.txt");
			try {
				if (problem == null) Files.writeString(out, "Lantern Ring " + LanternRing.version() + " booted on a dedicated server\n");
			} catch (Exception e) {
				problem = "could not write " + out + ": " + e;
			}
			LanternRing.LOGGER.info(problem == null ? "LANTERNRING BOOT OK" : "LANTERNRING BOOT FAILED: " + problem);
			server.halt(false);
		});
	}

	private static boolean onPath(String name) {
		// Looks the class file up without loading the class.
		return MpBoot.class.getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
	}
}
