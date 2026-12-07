package com.sparky.lanternring.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * What the coordinator book reads straight from Polio's folder on this PC (the game runs on the same machine as the
 * Helper): each lane's try list (`handovers/open/<lane>-try.json`, a list of `{"try", "expect"}`) and what each chat
 * leaves running (`agents/running/*.json`, with a purpose and a port). Read-only; a missing folder just shows nothing.
 */
public final class CoordDisk {
	/** Polio's working folder; tests point it at a temporary one. */
	public static volatile Path root = Path.of(System.getProperty("lanternring.pleo", "C:/Users/Josh/Downloads/New folder"));

	private CoordDisk() {
	}

	/** One thing a lane asks J to try in the game, and what should happen. */
	public record Try(String lane, int n, String text, String expect, String test) {
		public String key() {
			return lane + "#" + n;
		}
	}

	/** One thing a chat left running. */
	public record Running(String session, String purpose, int port) {
	}

	private static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && e.isJsonPrimitive() ? CoordHelper.plain(e.getAsString()) : "";
	}

	public static List<Try> tries() {
		List<Try> out = new ArrayList<>();
		Path dir = root.resolve("handovers").resolve("open");
		try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*-try.json")) {
			for (Path f : files) {
				String name = f.getFileName().toString();
				String lane = name.substring(0, name.length() - "-try.json".length());
				try {
					int n = 0;
					for (JsonElement e : JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonArray()) {
						JsonObject o = e.getAsJsonObject();
						out.add(new Try(lane, ++n, str(o, "try"), str(o, "expect"), str(o, "test")));
					}
				} catch (RuntimeException | IOException ignored) {
					// a file caught mid-write: the next read has it
				}
			}
		} catch (IOException ignored) {
			// no folder: no tries
		}
		out.sort((a, b) -> a.lane().equals(b.lane()) ? Integer.compare(a.n(), b.n()) : a.lane().compareTo(b.lane()));
		return out;
	}

	public static List<Running> running() {
		List<Running> out = new ArrayList<>();
		try (DirectoryStream<Path> files = Files.newDirectoryStream(root.resolve("agents").resolve("running"), "*.json")) {
			for (Path f : files) {
				try {
					JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
					String purpose = str(o, "purpose");
					if (purpose.isEmpty()) continue;
					out.add(new Running(str(o, "session"), purpose, o.has("port") && o.get("port").isJsonPrimitive() ? o.get("port").getAsInt() : 0));
				} catch (RuntimeException | IOException ignored) {
					// not a label
				}
			}
		} catch (IOException ignored) {
			// nothing running
		}
		return out;
	}
}
