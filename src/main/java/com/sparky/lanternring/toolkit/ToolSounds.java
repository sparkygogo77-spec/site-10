package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.LanternRing;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;

/** 🪚 TOOLKIT: every chainsaw, axe and tree sound (made by tools/toolkit_sounds.py, no recordings). */
public final class ToolSounds {
	public static final SoundEvent CHAINSAW_PULL = of("chainsaw_pull");
	public static final SoundEvent CHAINSAW_START = of("chainsaw_start");
	public static final SoundEvent CHAINSAW_IDLE = of("chainsaw_idle");
	public static final SoundEvent CHAINSAW_REV = of("chainsaw_rev");
	public static final SoundEvent CHAINSAW_CUT_WOOD = of("chainsaw_cut_wood");
	public static final SoundEvent CHAINSAW_CUT_FLESH = of("chainsaw_cut_flesh");
	public static final SoundEvent CHAINSAW_STOP = of("chainsaw_stop");
	public static final SoundEvent CHAINSAW_SPUTTER = of("chainsaw_sputter");
	public static final SoundEvent FUEL_POUR = of("fuel_pour");
	public static final SoundEvent AXE_WHOOSH = of("axe_whoosh");
	public static final SoundEvent AXE_CHOP = of("axe_chop");
	public static final SoundEvent AXE_BITE = of("axe_bite");
	public static final SoundEvent AXE_PULL = of("axe_pull");
	public static final SoundEvent AXE_SPIN = of("axe_spin");
	public static final SoundEvent AXE_STICK = of("axe_stick");
	public static final SoundEvent AXE_CLANK = of("axe_clank");
	public static final SoundEvent TREE_CREAK = of("tree_creak");
	public static final SoundEvent TREE_CRASH = of("tree_crash");
	public static final SoundEvent TREE_THUD = of("tree_thud");

	private ToolSounds() {
	}

	private static SoundEvent of(String name) {
		Identifier id = LanternRing.id("toolkit." + name);
		ResourceKey<SoundEvent> key = ResourceKey.create(Registries.SOUND_EVENT, id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(id));
	}

	/** Loads the fields (registers them). */
	public static void register() {
	}
}
