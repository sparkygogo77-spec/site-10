package com.sparky.lanternring.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * How J's panel behaves (J, 2026-12-06): one toggle key, three ways to show it. Saved in
 * {@code config/lanternring-panel.json}; the Ring Lab's own file ({@code lanternring-lab.json}) is untouched.
 * Pure Java apart from the Gson it saves with, so a test can read and write it.
 */
public final class PanelSettings {
	/** OVER: a book over the screen. DOCK: beside the E inventory screen. SIDE: a panel you watch while playing. */
	public enum Mode {
		OVER("Over the screen", "The toggle key opens the book over the game, like a menu."),
		DOCK("Beside the inventory", "The panel shows only next to the E inventory screen, and you can click it there."),
		SIDE("Side panel while you play", "The toggle key pins a panel to the screen edge; click it while the inventory is open.");

		public final String label, help;

		Mode(String label, String help) {
			this.label = label;
			this.help = help;
		}

		public Mode next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	/** Until J answers question mcpanel2-panel-mode, the side panel is the default. */
	public Mode mode = Mode.SIDE;
	/** Whether the panel is switched on (SIDE shows it always, DOCK beside the inventory only). */
	public boolean shown;
	/** After the screenshot key, open the markup on the picture. */
	public boolean markupAfterShot = true;
	public String sideTab = "CHATS";
	/** Lab sections folded away, by group name. */
	public List<String> folded = new ArrayList<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** Where the file lives; a test points this at a temp file. */
	public static volatile Path file = Path.of("config", "lanternring-panel.json");
	private static PanelSettings instance;

	public static PanelSettings get() {
		if (instance == null) instance = load();
		return instance;
	}

	public static PanelSettings reload() {
		instance = load();
		return instance;
	}

	private static PanelSettings load() {
		try {
			if (Files.exists(file)) {
				PanelSettings s = GSON.fromJson(Files.readString(file), PanelSettings.class);
				if (s != null) {
					if (s.mode == null) s.mode = Mode.SIDE;
					if (s.folded == null) s.folded = new ArrayList<>();
					if (s.sideTab == null) s.sideTab = "CHATS";
					return s;
				}
			}
		} catch (IOException | RuntimeException ignored) {
			// a broken file means the defaults
		}
		return new PanelSettings();
	}

	public boolean isFolded(String group) {
		return folded.contains(group);
	}

	public void toggleFold(String group) {
		if (!folded.remove(group)) folded.add(group);
		save();
	}

	public void save() {
		try {
			if (file.getParent() != null) Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(this));
		} catch (IOException ignored) {
			// not being able to save a preference is not worth a crash
		}
	}
}
