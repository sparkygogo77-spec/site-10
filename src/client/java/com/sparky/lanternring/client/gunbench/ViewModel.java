package com.sparky.lanternring.client.gunbench;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sparky.lanternring.zombies.GunSpec;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 🔍 VIEWMODEL (J, note 62 and 16 Dec): how your own gun sits in first person, per gun and per player: its size, the hand's
 * size, where it is held (the middle, the right corner or low) and the gun's own field of view, apart from the world's, so a
 * Quake Pro view does not stretch it. Set in the gun lab (B, View) and with the corner key; saved on this PC under the
 * player's id, so two people on one PC keep their own. Only you see your own first-person gun, so nothing goes to the server.
 */
public final class ViewModel {
	/** Where the gun is held at the hip. Aiming always brings the sights to the middle, level. */
	public enum Place {
		RIGHT("right", new Vector3f(0.25f, -0.25f, -0.62f), new Vector3f(0.22f, -0.22f, -0.52f)),
		CENTRE("centre", new Vector3f(0.075f, -0.24f, -0.6f), new Vector3f(0.06f, -0.215f, -0.5f)),
		LOW("low", new Vector3f(0.2f, -0.34f, -0.56f), new Vector3f(0.18f, -0.3f, -0.48f));

		public final String id;
		final Vector3f pistol, rifle;

		Place(String id, Vector3f pistol, Vector3f rifle) {
			this.id = id;
			this.pistol = pistol;
			this.rifle = rifle;
		}

		public static Place of(String id) {
			for (Place p : values()) if (p.id.equals(id)) return p;
			return RIGHT;
		}

		public Place next(int by) {
			Place[] all = values();
			return all[Math.floorMod(ordinal() + by, all.length)];
		}
	}

	/** One gun's settings. */
	public static final class Settings {
		/** The gun's size against its default (already bigger than before VIEWMODEL). */
		public float size = 1;
		/** The hand's and arm's size (smaller by default, J: "bigger gun, smaller hand"). */
		public float hand = DEFAULT_HAND;
		/** The gun's own field of view, degrees (the game draws hands at 70). */
		public float fov = DEFAULT_FOV;
		public String place = Place.RIGHT.id;

		Settings copy() {
			Settings s = new Settings();
			s.size = size;
			s.hand = hand;
			s.fov = fov;
			s.place = place;
			return s;
		}

		public boolean same(Settings o) {
			return o != null && size == o.size && hand == o.hand && fov == o.fov && place.equals(o.place);
		}
	}

	/** Sizes and limits: the sliders' ends. */
	public static final float SIZE_MIN = 0.5f, SIZE_MAX = 1.8f, HAND_MIN = 0.4f, HAND_MAX = 1.3f, FOV_MIN = 40, FOV_MAX = 100, DEFAULT_HAND = 0.8f, DEFAULT_FOV = 70;
	/** How much bigger every gun is drawn than before VIEWMODEL (J: "bigger gun"); the size slider multiplies this. */
	public static final float BIGGER = 1.2f;

	private static final class File {
		Map<String, Map<String, Settings>> players = new LinkedHashMap<>();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static volatile Path file = Path.of("config", "lanternring-viewmodel.json");
	private static File data;
	/** The place the gun is drawn at now, eased toward the one set, so a switch slides there. */
	private static final Vector3f NOW = new Vector3f(Float.NaN, 0, 0);
	private static long last;
	private static String lastGun = "";

	private ViewModel() {
	}

	private static String me() {
		Minecraft mc = Minecraft.getInstance();
		return mc == null || mc.getUser() == null ? "local" : String.valueOf(mc.getUser().getProfileId());
	}

	private static File data() {
		if (data == null) {
			data = new File();
			if (Files.exists(file)) {
				try (Reader r = Files.newBufferedReader(file)) {
					File f = GSON.fromJson(r, File.class);
					if (f != null && f.players != null) data = f;
				} catch (Exception ignored) {
					/* a broken file: start fresh */
				}
			}
		}
		return data;
	}

	/** This player's settings for a gun (its defaults when never set). Changing the result needs {@link #save()}. */
	public static Settings get(String gun) {
		Map<String, Settings> mine = data().players.computeIfAbsent(me(), k -> new LinkedHashMap<>());
		Settings s = mine.get(gun);
		if (s == null) {
			s = new Settings();
			mine.put(gun, s);
		}
		clamp(s);
		return s;
	}

	public static Settings get(GunSpec s) {
		return get(s == null ? "" : s.id);
	}

	private static void clamp(Settings s) {
		s.size = Mth.clamp(s.size, SIZE_MIN, SIZE_MAX);
		s.hand = Mth.clamp(s.hand, HAND_MIN, HAND_MAX);
		s.fov = Mth.clamp(s.fov, FOV_MIN, FOV_MAX);
		if (s.place == null) s.place = Place.RIGHT.id;
	}

	/** Back to the defaults for one gun. */
	public static void reset(String gun) {
		data().players.computeIfAbsent(me(), k -> new LinkedHashMap<>()).put(gun, new Settings());
		save();
	}

	public static void save() {
		try {
			if (file.getParent() != null) Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file)) {
				GSON.toJson(data(), w);
			}
		} catch (Exception ignored) {
			/* nowhere to write: it lasts the game */
		}
	}

	/** Forgets what is in memory, so the next {@link #get} reads the file again (the test proves the round trip with it). */
	public static void forget() {
		data = null;
	}

	/** A copy, for tests and the lab's note. */
	public static Settings copy(String gun) {
		return get(gun).copy();
	}

	/** The corner key: the held gun's place, round and round. Returns the new one. */
	public static Place cycle(String gun, int by) {
		Settings s = get(gun);
		Place p = Place.of(s.place).next(by);
		s.place = p.id;
		save();
		return p;
	}

	/**
	 * Where the grip sits at the hip now, for a right hand: the set place, eased (about a fifth of a second) when it changes, so a
	 * switch slides across rather than jumping. A new gun in hand starts at its own place.
	 */
	public static Vector3f rest(GunSpec gun, boolean rifle) {
		Settings s = get(gun);
		Place p = Place.of(s.place);
		Vector3f want = rifle ? p.rifle : p.pistol;
		long t = System.nanoTime();
		float dt = last == 0 ? 1 : Math.min(0.2f, (t - last) / 1e9f);
		last = t;
		if (Float.isNaN(NOW.x) || !gun.id.equals(lastGun)) NOW.set(want);
		else NOW.lerp(want, 1 - (float) Math.exp(-dt / 0.07f));
		lastGun = gun.id;
		return new Vector3f(NOW);
	}

	/** The gun's size multiplier now (the default is already {@link #BIGGER}). */
	public static float size(GunSpec gun) {
		return BIGGER * get(gun).size;
	}

	public static float hand(GunSpec gun) {
		return get(gun).hand;
	}

	public static float fov(GunSpec gun) {
		return get(gun).fov;
	}

	/** The hand's field of view the camera last worked out (for tests: the world's own does not change it). */
	public static volatile float drawnFov = Float.NaN;

	/** The field of view the hand is drawn with now: the held gun's own (first person only), or null for the game's 70. */
	public static Float heldFov() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.player == null || !mc.options.getCameraType().isFirstPerson()) return null;
		GunSpec s = GunClient.spec(mc.player.getMainHandItem());
		return s == null ? null : fov(s);
	}

	/** Every place's id, in the order the lab and the key go round. */
	public static List<String> places() {
		return java.util.Arrays.stream(Place.values()).map(p -> p.id).toList();
	}
}
