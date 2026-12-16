package com.sparky.lanternring.client.gunlab;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * 🧪 GUNLAB: J's word on each lab setting (J, 16 Dec: "decide which ones i do or dont need as a dev and do or dont want to
 * provide to the player"): {@code player} (players get it), {@code dev} (only for him), or nothing yet. Kept in
 * {@code config/lanternring-labmarks.json}, one line per setting, so a lane can read his choices.
 */
public final class LabMarks {
	public static final String PLAYER = "player", DEV = "dev";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static volatile Path file = Path.of("config", "lanternring-labmarks.json");
	private static Map<String, String> marks;

	private LabMarks() {
	}

	private static Map<String, String> all() {
		if (marks == null) {
			marks = new TreeMap<>();
			if (Files.exists(file)) {
				try (Reader r = Files.newBufferedReader(file)) {
					Map<String, String> m = GSON.fromJson(r, new TypeToken<Map<String, String>>() {}.getType());
					if (m != null) marks.putAll(m);
				} catch (Exception ignored) {
					/* start empty */
				}
			}
		}
		return marks;
	}

	public static String of(String setting) {
		return all().getOrDefault(setting, "");
	}

	/** Nothing, then player, then dev, then nothing again. */
	public static String cycle(String setting) {
		String now = of(setting), next = now.isEmpty() ? PLAYER : now.equals(PLAYER) ? DEV : "";
		if (next.isEmpty()) all().remove(setting);
		else all().put(setting, next);
		save();
		return next;
	}

	public static Map<String, String> copy() {
		return new TreeMap<>(all());
	}

	private static void save() {
		try {
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file)) {
				GSON.toJson(all(), w);
			}
		} catch (Exception ignored) {
			/* it lasts the game */
		}
	}

	public static String asText() {
		return GSON.toJson(all());
	}
}
