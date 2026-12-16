package com.sparky.lanternring.gunbench;

import com.google.gson.Gson;
import com.sparky.lanternring.zombies.GunSpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 🔧 GUNBENCH: the parts there are (gun_parts.json) and where they sit on each gun (gun_fit.json, made by tools/gun_fit.py). */
public final class GunParts {
	/** The eight places on a gun, in the order the bench lists them (🧪 GUNLAB: the barrel, which goes on before the muzzle's part). */
	public static final List<String> SLOTS = List.of("sight", "barrel", "muzzle", "grip", "mag", "stock", "light", "laser");

	public static final class Part {
		public String id, slot = "", kind = "", rail, hides, color = "#ffffff", dot;
		public List<String> on = List.of();
		public Map<String, String> change = new LinkedHashMap<>();
		/** Where the eye looks through it, and where its lamp or beam starts: x and height in the part's own model. */
		public float[] eye, end;

		public int rgb() {
			return Integer.parseInt((dot == null ? color : dot).substring(1), 16);
		}
	}

	/** A place on a gun: {@code at}, size, turned round the barrel ({@code roll}) and tipped ({@code pitch}) in degrees; null size: made in the gun's own space. */
	public record Mount(float[] at, float[] size, float roll, float pitch, float[] from) {
	}

	private static final class File {
		List<String> rifles;
		Map<String, Float> irons;
		Map<String, Map<String, Part>> own;
		List<Part> parts;
	}

	private static final class Fit {
		Map<String, float[]> pieces;
		Map<String, Map<String, Object>> guns;
	}

	private static final Map<String, Part> PARTS = new LinkedHashMap<>();
	private static final File FILE = read("gun_parts.json", File.class);
	private static final Fit FIT = read("gun_fit.json", Fit.class);

	static {
		for (Part p : FILE.parts) PARTS.put(p.id, p);
	}

	private GunParts() {
	}

	private static <T> T read(String name, Class<T> as) {
		try (InputStream in = GunParts.class.getResourceAsStream("/assets/lanternring/" + name)) {
			if (in == null) throw new IOException("missing " + name);
			return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), as);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	public static Part byId(String id) {
		return PARTS.get(id);
	}

	public static Iterable<Part> all() {
		return PARTS.values();
	}

	public static boolean rifle(String gun) {
		return FILE.rifles.contains(gun);
	}

	/** The part a gun came with in a slot, or null. */
	public static Part own(String gun, String slot) {
		return FILE.own.getOrDefault(gun, Map.of()).get(slot);
	}

	public static boolean fits(Part p, String gun) {
		// 🎯 GUNPLAY: the special guns (lift, pup ray, vacuum, rift) take no parts.
		var spec = com.sparky.lanternring.zombies.Guns.byId(gun);
		if (spec != null && spec.special != null) return false;
		return p != null && (p.on.contains(gun) || p.on.contains(rifle(gun) ? "rifle" : "pistol"));
	}

	/** What can go in a slot: "" is as it came; {@link GunBuild#OFF} where its own part comes off; then the parts. */
	public static List<String> options(String gun, String slot) {
		List<String> out = new ArrayList<>(List.of(""));
		if (own(gun, slot) != null) out.add(GunBuild.OFF);
		for (Part p : PARTS.values()) if (p.slot.equals(slot) && fits(p, gun)) out.add(p.id);
		return out;
	}

	public static boolean allowed(String gun, String slot, String part) {
		return SLOTS.contains(slot) && options(gun, slot).contains(part);
	}

	/** What sits in a slot now: a part, the gun's own, or null. */
	public static Part in(GunSpec s, GunBuild b, String slot) {
		String id = b.parts().get(slot);
		return id == null ? own(s.id, slot) : PARTS.get(id);
	}

	/** Whether a slot still has what the gun came with. */
	public static boolean asCame(GunBuild b, String slot) {
		return !b.parts().containsKey(slot);
	}

	/** How high the bare gun's own line of sight is. */
	public static float irons(String gun) {
		return FILE.irons.getOrDefault(gun, 0.13f);
	}

	/** Where a part goes on a gun. {@code beside}: another one already sits under the barrel. */
	public static Mount mount(String gun, Part p, boolean beside) {
		Map<String, Object> g = FIT.guns.get(gun);
		float[] from = FIT.pieces.getOrDefault(p.id, new float[3]);
		Object m = beside && !p.id.equals("laser3") && g.containsKey("laser_beside") ? g.get("laser_beside") : g.getOrDefault(p.id, g.get(p.slot));
		if (!(m instanceof Map<?, ?> f)) return new Mount(null, null, 0, 0, from);
		List<?> at = (List<?>) f.get("at");
		Object z = f.get("scale");
		float[] size = z instanceof List<?> l ? new float[] {num(l.get(0)), num(l.get(1)), num(l.get(2))} : new float[] {num(z), num(z), num(z)};
		return new Mount(new float[] {num(at.get(0)), num(at.get(1)), num(at.get(2))}, size, num(f.get("roll")), num(f.get("pitch")), from);
	}

	/** Where a gun's barrel ends with nothing on it (null: as the model has it). */
	public static float[] barrel(String gun) {
		return FIT.guns.get(gun).get("muzzle") instanceof Map<?, ?> f ? new float[] {num(((List<?>) f.get("at")).get(0)), num(((List<?>) f.get("at")).get(1))} : null;
	}

	private static float num(Object o) {
		return o instanceof Number n ? n.floatValue() : 0;
	}
}
