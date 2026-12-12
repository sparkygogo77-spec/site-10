package com.sparky.lanternring.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.storage.LevelResource;

/**
 * JARSWAP: reload without losing the world.
 * <ul>
 * <li>{@code /lanternring rejoin}: leave the world to the title screen and open the same world again (the game process stays).</li>
 * <li>On start, if {@code config/lanternring-rejoin.json} ({@code {"world":"<save folder>","at":<ms>}}, written by
 * agents/jar/swap.mjs --relaunch before it restarts Lunar) is under 10 minutes old, open that world once the title screen shows.
 * The file is deleted first, so a world that fails to load can never loop.</li>
 * </ul>
 * No login or account is touched: it only opens a local save, as the Singleplayer list would.
 */
public final class LiveReload {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("lanternring-rejoin.json");
	private static final long MAX_AGE_MS = 10 * 60 * 1000L;
	private static String pending;
	private static boolean bootChecked;

	private LiveReload() {}

	/** Start leaving the current singleplayer world; the tick below reopens it. */
	public static boolean rejoin(Minecraft mc) {
		if (!mc.hasSingleplayerServer() || mc.getSingleplayerServer() == null) return false;
		Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
		pending = root.getFileName().toString();
		mc.disconnectWithSavingScreen();
		return true;
	}

	public static void tick(Minecraft mc) {
		if (pending == null && !bootChecked && mc.gui.screen() instanceof TitleScreen) {
			bootChecked = true;
			pending = readBootRequest();
		}
		if (pending != null && mc.level == null && !mc.hasSingleplayerServer() && mc.gui.screen() instanceof TitleScreen) {
			String id = pending;
			pending = null;
			LanternRing.LOGGER.info("LiveReload: opening world {}", id);
			mc.createWorldOpenFlows().openWorld(id, () -> LanternRing.LOGGER.warn("LiveReload: could not open world {}", id));
		}
	}

	private static String readBootRequest() {
		try {
			if (!Files.exists(FILE)) return null;
			JsonObject o;
			try (Reader r = Files.newBufferedReader(FILE)) { o = JsonParser.parseReader(r).getAsJsonObject(); }
			Files.deleteIfExists(FILE);
			if (System.currentTimeMillis() - o.get("at").getAsLong() > MAX_AGE_MS) return null;
			String w = o.get("world").getAsString();
			return w.matches("[A-Za-z0-9 .()+_-]+") ? w : null;
		} catch (Exception e) {
			try { Files.deleteIfExists(FILE); } catch (Exception ignored) {}
			return null;
		}
	}
}
