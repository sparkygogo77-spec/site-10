package com.sparky.lanternring.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * How J's panel behaves (J, 2026-12-06): one floating panel you watch while playing (answer "C"), clickable over the
 * inventory and any container screen, with a key that frees the cursor on it. Saved in
 * {@code config/lanternring-panel.json}; the Ring Lab's own file ({@code lanternring-lab.json}) is untouched.
 * Pure Java apart from the Gson it saves with, so a test can read and write it.
 */
public final class PanelSettings {
	/** Bumped when a default changes: a saved file older than this gets the new defaults once (the old book modes are gone). */
	public static final int VERSION = 3;
	public int version = VERSION;
	/** Whether the panel is drawn while you play. */
	public boolean shown = true;
	/** After the screenshot key, open the markup on the picture. */
	public boolean markupAfterShot = true;
	/** Which tab: CHATS, ASK, NOTES, TRY or LAB. */
	public String tab = "CHATS";
	/** Where J dragged it, in GUI pixels; -1 means the default corner. */
	public int x = -1, y = -1;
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
					if (s.folded == null) s.folded = new ArrayList<>();
					if (s.tab == null) s.tab = "CHATS";
					if (s.version < VERSION) {
						// The old file was the book / side-panel era: show the panel again, in the new default corner, once.
						s.version = VERSION;
						s.shown = true;
						s.x = -1;
						s.y = -1;
						s.tab = "CHATS";
					}
					return s;
				}
			}
		} catch (IOException | RuntimeException ignored) {
			// a broken file means the defaults
		}
		return new PanelSettings();
	}

	/** The newest new-things block the panel has opened its New tab for. */
	public String newSeen = "";

	/** Joining with a newer list than last time: show the panel on its New tab, once. */
	public void showNew(String latest) {
		if (latest.equals(newSeen)) return;
		newSeen = latest;
		tab = "NEW";
		shown = true;
		save();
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
