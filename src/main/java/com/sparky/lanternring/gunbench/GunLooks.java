package com.sparky.lanternring.gunbench;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 🧪 GUNLAB: what the B lab changes on a gun's look besides its parts (gun_looks.json): its camo and which model version it is
 * drawn as. Both ride in the gun's own build ({@link GunBuild#parts()} under {@link #CAMO} and {@link #MODEL}), so everyone sees
 * them, a gun on a bench or in an item frame too. Barrels are parts (slot {@code barrel}).
 */
public final class GunLooks {
	public static final String CAMO = "camo", MODEL = "model";

	public static final class Camo {
		public String id = "", name = "", kind = "none";
		public List<String> colors = List.of();
		public int cell = 8;

		public int rgb(int i) {
			return colors.isEmpty() ? 0x808080 : Integer.parseInt(colors.get(Math.floorMod(i, colors.size())).substring(1), 16);
		}
	}

	public static final class Version {
		public String model = "", name = "", when = "", from = "";
	}

	public static final class Versions {
		public int earliest;
		public List<Version> list = List.of();
	}

	private static final class File {
		List<Camo> camos;
		Map<String, Versions> versions;
	}

	private static final File FILE;
	private static final Map<String, Camo> CAMOS = new LinkedHashMap<>();

	static {
		try (InputStream in = GunLooks.class.getResourceAsStream("/assets/lanternring/gun_looks.json")) {
			if (in == null) throw new IOException("missing gun_looks.json");
			FILE = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), File.class);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		for (Camo c : FILE.camos) CAMOS.put(c.id, c);
	}

	private GunLooks() {
	}

	public static Iterable<Camo> camos() {
		return CAMOS.values();
	}

	public static Camo camo(String id) {
		return id == null ? null : CAMOS.get(id);
	}

	/** Every version a gun may be drawn as, from the earliest allowed one on; the first is what it shipped as. */
	public static List<Version> versions(String gun) {
		Versions v = FILE.versions.get(gun);
		if (v == null) return List.of();
		List<Version> out = new ArrayList<>();
		for (int i = 0; i < v.list.size(); i++) if (i == 0 || i >= v.earliest) out.add(v.list.get(i));
		return out;
	}

	public static Version version(String gun, String model) {
		for (Version v : versions(gun)) if (v.model.equals(model)) return v;
		return null;
	}

	/** Whether {@code value} may go in look {@code key} of this gun ("" puts it back as it came). */
	public static boolean allowed(String gun, String key, String value) {
		if (value.isEmpty()) return key.equals(CAMO) || key.equals(MODEL);
		return switch (key) {
			case CAMO -> CAMOS.containsKey(value);
			case MODEL -> version(gun, value) != null;
			default -> false;
		};
	}

	/** The model this build draws the gun as: its chosen version, else {@code base}. */
	public static String model(String gun, GunBuild b, String base) {
		String v = b.parts().get(MODEL);
		return v != null && version(gun, v) != null ? v : base;
	}
}
