package com.sparky.lanternring.powers.wild;

import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;

/** ⚡ WILDPOWERS: every sound of the four (made by tools/wild/wild_sounds.py from sums and noise, no recordings). */
public final class WildSounds {
	public static final List<String> NAMES = new ArrayList<>();
	public static final SoundEvent RAIL_CHARGE = of("rail_charge");
	public static final SoundEvent RAIL_READY = of("rail_ready");
	public static final SoundEvent RAIL_FIRE = of("rail_fire");
	public static final SoundEvent RAIL_FIZZLE = of("rail_fizzle");
	public static final SoundEvent RAIL_HIT_FLESH = of("rail_hit_flesh");
	public static final SoundEvent RAIL_HIT_BLOCK = of("rail_hit_block");
	public static final SoundEvent RAIL_SIZZLE = of("rail_sizzle");
	public static final SoundEvent HARPOON_FIRE = of("harpoon_fire");
	public static final SoundEvent HARPOON_HOOK = of("harpoon_hook");
	public static final SoundEvent HARPOON_CLANG = of("harpoon_clang");
	public static final SoundEvent CHAIN_REEL = of("chain_reel");
	public static final SoundEvent CHAIN_SNAP = of("chain_snap");
	public static final SoundEvent CHAIN_WHOOSH = of("chain_whoosh");
	public static final SoundEvent FLAIL_HIT = of("flail_hit");
	public static final SoundEvent METEOR_DIVE = of("meteor_dive");
	public static final SoundEvent METEOR_IMPACT = of("meteor_impact");
	public static final SoundEvent METEOR_RUMBLE = of("meteor_rumble");
	public static final SoundEvent WELL_ARM = of("well_arm");
	public static final SoundEvent WELL_HUM = of("well_hum");
	public static final SoundEvent WELL_BURST = of("well_burst");

	private WildSounds() {
	}

	private static SoundEvent of(String name) {
		NAMES.add(name);
		Identifier id = LanternRing.id("wild." + name);
		ResourceKey<SoundEvent> key = ResourceKey.create(Registries.SOUND_EVENT, id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(id));
	}

	/** Loads the fields (registers them). */
	public static void register() {
	}
}
