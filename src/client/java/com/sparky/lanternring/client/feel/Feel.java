package com.sparky.lanternring.client.feel;

import com.google.gson.JsonParser;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.LabSettings;
import com.sparky.lanternring.feel.FeelMath;
import com.sparky.lanternring.feel.FeelTable;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 🌬 FEEL: one system for how the view answers the game (J, 6 Dec: "if there is a change the player needs to feel it
 * ... fov changes or screen changes like wind streaks or tilting while sliding or when you swim and fly and ofcourse
 * the camera follows, screen shaking to feel weight of tall creatures"). Anything in the mod posts an event with
 * {@link #post}; {@code feel.json} says what it does (FOV, nod, roll, shake, streaks) and the Ring Lab's Feel tab
 * scales each kind. CameraMixin and AbstractClientPlayerMixin read the sums; {@link WindStreaks} and
 * {@link WaterRings} draw the rest; {@link FeelWatch} posts the player's own changes.
 */
public final class Feel {
	private static final Identifier FILE = LanternRing.id("feel.json");
	private static FeelTable table = FeelTable.builtIn();
	private static final Set<String> MISSING = new HashSet<>();

	private record Live(String kind, FeelTable.Response r, float strength, float side, int start, int seed) {
	}

	private static final List<Live> LIVE = new ArrayList<>();
	private static int clock, seeds;
	/** This tick's and the last tick's sums, lerped by the partial tick. */
	private static float fov, prevFov, pitch, prevPitch, roll, prevRoll, shake, prevShake, streak, prevStreak;
	/** Third-person follow: the camera's eased velocity (it trails when you speed up and catches up when you slow). */
	private static Vec3 follow = Vec3.ZERO, prevFollow = Vec3.ZERO;

	private Feel() {
	}

	public static void register() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(LanternRing.id("feel"),
				(ResourceManagerReloadListener) Feel::reload);
		ClientTickEvents.END_CLIENT_TICK.register(Feel::tick);
		FeelWatch.register();
		PowerFeel.register();
		WindStreaks.register();
		WaterRings.register();
	}

	private static void reload(ResourceManager manager) {
		Resource res = manager.getResource(FILE).orElse(null);
		if (res == null) return;
		try (Reader r = res.openAsReader()) {
			table = new FeelTable(JsonParser.parseReader(r).getAsJsonObject());
			MISSING.clear();
			LanternRing.LOGGER.info("Feel: {} events read from feel.json", table.size());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("feel.json not read, keeping the last numbers: {}", e.toString());
		}
	}

	public static FeelTable table() {
		return table;
	}

	/** A steady-state number from feel.json (e.g. "slide.roll"). */
	public static float num(String path, float fallback) {
		return table.num(path, fallback);
	}

	// The Ring Lab's Feel tab: all on / calm / off, then each kind.
	private static float all() {
		return LabSettings.get().feelAll.amount();
	}

	public static float fovScale() {
		return all() * LabSettings.get().feelFov.amount();
	}

	public static float tiltScale() {
		return all() * LabSettings.get().feelTilt.amount();
	}

	public static float shakeScale() {
		return all() * LabSettings.get().feelShake.amount();
	}

	public static float streakScale() {
		return all() * LabSettings.get().feelStreaks.amount();
	}

	public static float waterScale() {
		return all() * LabSettings.get().feelWater.amount();
	}

	public static float followScale() {
		return all() * LabSettings.get().feelFollow.amount();
	}

	/** Posts an event with no place (it rolls the way its line says). */
	public static void post(String kind, float strength) {
		post(kind, strength, null);
	}

	/**
	 * Posts {@code kind} at {@code strength} (0-1). With a {@code source} the roll leans away from where it came
	 * from (a hit on the left tilts right). Unknown kinds are logged once and ignored: add a line to feel.json.
	 */
	public static void post(String kind, float strength, Vec3 source) {
		if (strength <= 0.001f || all() <= 0f) return;
		FeelTable.Response r = table.event(kind);
		if (r == null) {
			if (MISSING.add(kind)) LanternRing.LOGGER.warn("Feel: no line for '{}' in feel.json", kind);
			return;
		}
		float side = 1f;
		LocalPlayer p = Minecraft.getInstance().player;
		if (source != null && p != null) {
			Vec3 to = source.subtract(p.position());
			float yaw = p.getYRot() * Mth.DEG_TO_RAD;
			// The player's right is (-cos, 0, -sin) in Minecraft's axes; source on the right rolls the view left.
			double right = -to.x * Math.cos(yaw) - to.z * Math.sin(yaw);
			side = right > 0 ? -1f : 1f;
		}
		LIVE.add(new Live(kind, r, Math.min(1.5f, strength), side, clock, ++seeds));
		if (LIVE.size() > 48) LIVE.remove(0);
	}

	/** Every live event's kind (tests and the Lab). */
	public static List<String> live() {
		List<String> out = new ArrayList<>();
		for (Live l : LIVE) out.add(l.kind);
		return out;
	}

	private static void tick(Minecraft mc) {
		clock++;
		prevFov = fov;
		prevPitch = pitch;
		prevRoll = roll;
		prevShake = shake;
		prevStreak = streak;
		prevFollow = follow;
		fov = pitch = roll = shake = streak = 0f;
		if (mc.player == null || mc.isPaused()) {
			if (mc.player == null) LIVE.clear();
			return;
		}
		LIVE.removeIf(l -> clock - l.start > l.r.life() + 1);
		for (Live l : LIVE) {
			float w = l.r.at(clock - l.start) * l.strength;
			fov += l.r.fov() * w;
			pitch += l.r.pitch() * w;
			roll += l.r.roll() * w * l.side;
			shake += l.r.shake() * w;
			streak += l.r.streak() * w;
		}
		float tiltMax = num("limits.tilt_max", 12f);
		fov = Mth.clamp(fov * fovScale(), num("limits.fov_min", 0.8f) - 1f, num("limits.fov_max", 1.25f) - 1f);
		pitch = Mth.clamp(pitch * tiltScale(), -tiltMax, tiltMax);
		roll = Mth.clamp(roll * tiltScale(), -tiltMax, tiltMax);
		shake = Math.min(shake * shakeScale(), num("limits.shake_max", 4f));
		streak = FeelMath.clamp01(streak);
		// Third-person follow: ease toward the player's velocity, so a burst of speed leaves the camera behind.
		Vec3 v = mc.player.getDeltaMovement();
		follow = follow.add(v.subtract(follow).scale(FeelMath.clamp01(num("follow.ease", 0.2f))));
	}

	/** The view's width multiplier from events (1 = none). */
	public static float fov(float partial) {
		return 1f + Mth.lerp(partial, prevFov, fov);
	}

	private static float time(float partial) {
		return (clock + partial) * 0.5f;
	}

	private static float shakeAt(float partial) {
		return Mth.lerp(partial, prevShake, shake);
	}

	/** The nod in degrees (events plus shake). */
	public static float pitch(float partial) {
		float s = shakeAt(partial);
		return Mth.lerp(partial, prevPitch, pitch) + (s > 0 ? s * FeelMath.shake(time(partial) * shakeFreq(), 2) : 0f);
	}

	/** The turn in degrees (shake only). */
	public static float yaw(float partial) {
		float s = shakeAt(partial);
		return s > 0 ? s * 0.8f * FeelMath.shake(time(partial) * shakeFreq(), 1) : 0f;
	}

	/** The roll in degrees (events plus a little shake). */
	public static float roll(float partial) {
		float s = shakeAt(partial);
		return Mth.lerp(partial, prevRoll, roll) + (s > 0 ? s * 0.4f * FeelMath.shake(time(partial) * shakeFreq(), 3) : 0f);
	}

	/** The strongest live shake's frequency (a mammoth's thud is slower than a hit). */
	private static float shakeFreq() {
		float best = 0, freq = 1.2f;
		for (Live l : LIVE) {
			float w = l.r.shake() * l.strength * l.r.at(clock - l.start);
			if (w > best) {
				best = w;
				freq = l.r.freq();
			}
		}
		return freq;
	}

	/** Wind streak burst from events (0-1). */
	public static float streakBurst(float partial) {
		return Mth.lerp(partial, prevStreak, streak);
	}

	/** Third person: how far the camera trails (blocks), opposite the eased velocity. */
	public static Vec3 followOffset(float partial) {
		float scale = followScale();
		if (scale <= 0f) return Vec3.ZERO;
		Vec3 v = new Vec3(Mth.lerp(partial, prevFollow.x, follow.x), Mth.lerp(partial, prevFollow.y, follow.y), Mth.lerp(partial, prevFollow.z, follow.z));
		Vec3 back = v.scale(-num("follow.lag", 0.35f) * scale);
		double max = num("follow.max", 0.9f);
		return back.length() > max ? back.normalize().scale(max) : back;
	}
}
