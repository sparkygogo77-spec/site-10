package com.sparky.lanternring.client.moon;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.moon.MoonSettings;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * 🌙 MOONFLIGHT2: J plays with a shader pack (Iris, Complementary Unbound + Lantern Ring). The pack draws its own sky
 * and clouds over the mod's space: on 15 Dec the moon had grey clouds and a blue sky, and the trip a patch that "looked
 * unrendered". So, while {@link MoonSettings#SHADERS} is on, shaders are switched off for the trip, and on the moon
 * unless the pack names the moon in its dimension.properties; they come back on as soon as he is back on earth (or
 * leaves the world). Through Iris's own public switch, found by name, so the mod runs the same without Iris.
 */
public final class IrisSwitch {
	private static Object config;
	private static Method enabled, apply;
	private static boolean tried;
	/** True while shaders are off because of this, and so must be put back. */
	private static boolean ours;
	private static Boolean packKnowsMoon;
	private static int wait;

	private IrisSwitch() {
	}

	private static boolean ready() {
		if (tried) return config != null;
		tried = true;
		if (!FabricLoader.getInstance().isModLoaded("iris")) return false;
		try {
			Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			config = api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
			enabled = config.getClass().getMethod("areShadersEnabled");
			apply = config.getClass().getMethod("setShadersEnabledAndApply", boolean.class);
			enabled.setAccessible(true);
			apply.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LanternRing.LOGGER.warn("Iris is here but its switch was not found; shaders stay as they are: {}", e.toString());
			config = null;
		}
		return config != null;
	}

	/** Each tick: should shaders be off right now? */
	static void tick(boolean flying, boolean onMoon) {
		boolean want = MoonSettings.SHADERS.on() && (flying || onMoon && !packKnowsMoon());
		if (want == ours) {
			wait = 0;
			return;
		}
		// Off at once; back on only after a second of standing, so a quick hop up and down does not reload twice.
		if (!want && ++wait < 20) return;
		wait = 0;
		if (!ready()) return;
		try {
			if (want) {
				if (!(boolean) enabled.invoke(config)) return;
				apply.invoke(config, false);
				ours = true;
			} else {
				apply.invoke(config, true);
				ours = false;
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			LanternRing.LOGGER.warn("Shaders could not be switched: {}", e.toString());
			config = null;
			ours = false;
		}
	}

	/** Leaving the world or the game: never leave his shaders off. */
	static void restore() {
		if (!ours || !ready()) return;
		try {
			apply.invoke(config, true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LanternRing.LOGGER.warn("Shaders could not be switched back on: {}", e.toString());
		}
		ours = false;
	}

	/** Whether the pack in use draws the moon itself (it maps lanternring:moon in shaders/dimension.properties). */
	private static boolean packKnowsMoon() {
		if (packKnowsMoon != null) return packKnowsMoon;
		packKnowsMoon = false;
		try {
			Path dir = Minecraft.getInstance().gameDirectory.toPath();
			Properties iris = new Properties();
			try (Reader r = Files.newBufferedReader(dir.resolve("config").resolve("iris.properties"))) {
				iris.load(r);
			}
			String name = iris.getProperty("shaderPack", "");
			Path pack = dir.resolve("shaderpacks").resolve(name);
			String dims = "";
			if (Files.isDirectory(pack)) {
				Path f = pack.resolve("shaders").resolve("dimension.properties");
				if (Files.exists(f)) dims = Files.readString(f);
			} else if (Files.isRegularFile(pack)) {
				try (ZipFile z = new ZipFile(pack.toFile())) {
					var e = z.getEntry("shaders/dimension.properties");
					if (e != null) dims = new String(z.getInputStream(e).readAllBytes());
				}
			}
			packKnowsMoon = dims.contains("lanternring:moon");
		} catch (Exception e) {
			// No Iris settings or no pack: nothing to know.
		}
		return packKnowsMoon;
	}

	/** The pack may have changed: look again next time. */
	public static void forgetPack() {
		packKnowsMoon = null;
	}
}
