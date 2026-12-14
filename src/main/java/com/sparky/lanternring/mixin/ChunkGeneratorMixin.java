package com.sparky.lanternring.mixin;

import com.sparky.lanternring.arena.ArenaSites;
import com.sparky.lanternring.cities.CitySites;
import com.sparky.lanternring.cities.CityStamp;
import com.sparky.lanternring.arena.FossilCanyonCarve;
import com.sparky.lanternring.warren.WarrenLair;
import com.sparky.lanternring.warren.WarrenSites;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * After a chunk's features, a Dread Warren lair (warren/WarrenLair) and a T-rex arena (arena/FossilCanyon) carve their
 * part of the chunk if one is near.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
	@Inject(method = "applyBiomeDecoration", at = @At("TAIL"))
	private void lanternring$warrenLair(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
		ServerLevel server = level.getLevel();
		if (server.dimension() != Level.OVERWORLD) return;
		ChunkPos pos = chunk.getPos();
		int x = pos.getMiddleBlockX(), z = pos.getMiddleBlockZ();
		ChunkGenerator gen = (ChunkGenerator) (Object) this;
		RandomState random = server.getChunkSource().randomState();
		int[] site = WarrenSites.siteAt(level.getSeed(), x, z, gen, random, level);
		if (site != null) WarrenLair.get(level.getSeed(), site).carve(level, pos);
		int[] arena = ArenaSites.siteAt(level.getSeed(), x, z, gen, random, level);
		if (arena != null) FossilCanyonCarve.carve(FossilCanyonCarve.get(level.getSeed(), arena), level, pos);
		// Cities and the roads between them (cities/CitySites), last, so nothing grows through a roof.
		CitySites.City city = CitySites.at(level.getSeed(), x, z, gen, random, level);
		CityStamp.road(CitySites.roads(level.getSeed(), pos.getMinBlockX() >> 4, pos.getMinBlockZ() >> 4, gen, random, level), city, level, pos);
		if (city != null) CityStamp.city(city, level, pos);
	}
}
