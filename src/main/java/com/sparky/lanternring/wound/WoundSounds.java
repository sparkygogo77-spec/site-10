package com.sparky.lanternring.wound;

import com.sparky.lanternring.LanternRing;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** 🩸 BULLETWOUND: the gun sounds made by {@code tools/gun_sounds.py}: a crack per kind of gun, the tails a place answers with, a case on the floor. */
public final class WoundSounds {
	/** By {@code GunSpec.sound}. */
	private static final Map<String, SoundEvent> CRACKS = new LinkedHashMap<>();

	static {
		for (String kind : new String[] {"pistol", "boom", "rifle", "sniper", "silenced", "silenced_heavy", "magnum"}) CRACKS.put(kind, make("gun_crack_" + kind));
	}

	public static final SoundEvent OUTDOORS = make("gun_tail_outdoors"), ROOM = make("gun_tail_room"), HALL = make("gun_tail_hall"),
			CASE = make("gun_case"), WATER = make("gun_water");

	private WoundSounds() {
	}

	private static SoundEvent make(String id) {
		Identifier key = LanternRing.id(id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key));
	}

	/** Loads the class, so every id is in the registry on both sides. */
	static void register() {
	}

	public static SoundEvent crack(String kind) {
		return CRACKS.getOrDefault(kind, CRACKS.get("pistol"));
	}

	public static Iterable<SoundEvent> cracks() {
		return CRACKS.values();
	}
}
