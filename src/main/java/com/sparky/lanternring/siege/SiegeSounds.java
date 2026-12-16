package com.sparky.lanternring.siege;

import com.sparky.lanternring.LanternRing;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * 🏰 SIEGENIGHT's own sounds (files in assets/lanternring/sounds/siege, made by tools/siege_sounds.py from noise and sums):
 * the horde's horn at dusk, its war drums while a wave comes, a ram's blow on the gate, the brute's roar before it moves and
 * its slam, the walkers' ladder going up, and the two ends: the city's horn when it holds, the low horn when it falls.
 */
public final class SiegeSounds {
	public static final SoundEvent HORN = make("siege.horn");
	public static final SoundEvent DRUMS = make("siege.drums");
	public static final SoundEvent RAM = make("siege.ram");
	public static final SoundEvent ROAR = make("siege.roar");
	public static final SoundEvent SLAM = make("siege.slam");
	public static final SoundEvent SNARL = make("siege.snarl");
	public static final SoundEvent WON = make("siege.won");
	public static final SoundEvent LOST = make("siege.lost");

	private SiegeSounds() {
	}

	private static SoundEvent make(String id) {
		Identifier key = LanternRing.id(id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key));
	}

	static void register() {
	}
}
