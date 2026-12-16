package com.sparky.lanternring.mob;

import com.sparky.lanternring.LanternRing;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Creature sounds made for the mod (🔊 SOUNDEAR's, files in assets/lanternring/sounds/mob). Only the ones J scored are
 * here: "The crawling things' sounds" B, the spider's hurt, 8/10 (16 Dec: "put B in"); its A, the strike, scored 4 and
 * stays out.
 */
public final class MobSounds {
	public static final SoundEvent SPIDER_HURT = make("mob.spider_hurt");

	private MobSounds() {
	}

	private static SoundEvent make(String id) {
		Identifier key = LanternRing.id(id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key));
	}

	/** Loads the class, so every id is in the registry on both sides. */
	static void register() {
	}
}
