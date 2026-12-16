package com.sparky.lanternring.worldgen;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;

/**
 * Deep seas and new biomes. New worlds use them by default (data/minecraft/worldgen/world_preset/normal.json points at
 * our generator settings and biome source); worlds made before keep vanilla's, since a world saves its own generator.
 * The json is written by tools/deepseas_worldgen.py from vanilla's files.
 */
public final class ModWorldgen {
	private ModWorldgen() {
	}

	public static void init() {
		WorldBlocks.init();
		Registry.register(BuiltInRegistries.BIOME_SOURCE, LanternRing.id("deep_seas"), DeepSeasBiomeSource.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, LanternRing.id("landmark"), LandmarkFeature.CODEC);
		com.sparky.lanternring.boneyard.GiantSkeletons.init();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(out -> WorldBlocks.ITEMS.forEach(out::accept));
	}
}
