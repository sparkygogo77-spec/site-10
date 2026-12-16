package com.sparky.lanternring.moon;

import com.sparky.lanternring.LanternRing;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The middle of the landing ground, so friends find each other: a beacon with a green beam, four flags round it and
 * tracks leading out to where people land. Built once for each place the ground is put; what players change there stays.
 */
final class MoonMarker {
	private MoonMarker() {
	}

	static void raise(ServerLevel moon, MoonSave save, BlockPos mid) {
		beacon(moon, save, mid);
		save.beacon.ifPresent(at -> com.sparky.lanternring.moon.life.MoonBase.raise(moon, at));
	}

	private static void beacon(ServerLevel moon, MoonSave save, BlockPos mid) {
		if (save.beacon.isPresent() && Math.hypot(save.beacon.get().getX() - mid.getX(), save.beacon.get().getZ() - mid.getZ()) < 8) return;
		BlockPos at = MoonTrips.ground(moon, mid.getX(), mid.getZ());
		// The iron is sunk into the ground; only the lamp stands out of it.
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				moon.setBlock(at.offset(x, -1, z), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				for (int y = 0; y <= 3; y++) moon.setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		moon.setBlock(at, Blocks.BEACON.defaultBlockState(), Block.UPDATE_ALL);
		moon.setBlock(at.above(), BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("lime_stained_glass")).defaultBlockState(), Block.UPDATE_ALL);
		for (int i = 0; i < 4; i++) put(moon, at.getX() + ((i & 1) * 2 - 1) * 4, at.getZ() + ((i & 2) - 1) * 4, MoonBlocks.FLAG);
		int out = (int) MoonSettings.GROUND.get() * 8 - 4;
		for (int i = 0; i < 5; i++) {
			double a = i * Math.PI * 2 / 5 + 0.5;
			for (int r = 4; r < out; r++) {
				double bend = a + 0.25 * Math.sin(r / 13.0 + i);
				if (MoonTerrain.rnd(r, i, 777) < 0.8) put(moon, at.getX() + (int) Math.round(Math.cos(bend) * r), at.getZ() + (int) Math.round(Math.sin(bend) * r), MoonBlocks.TRACK);
			}
		}
		save.beacon = Optional.of(at);
		save.setDirty();
		LanternRing.LOGGER.info("Moon beacon raised at {}", at);
	}

	/** A footprint where someone came down. */
	static void track(ServerLevel moon, BlockPos feet) {
		put(moon, feet.getX(), feet.getZ(), MoonBlocks.TRACK);
	}

	/** On top of the ground there, if it is loaded, clear and (for tracks) dust. */
	private static void put(ServerLevel moon, int x, int z, Block block) {
		if (moon.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return;
		BlockPos at = MoonTrips.ground(moon, x, z);
		if (!moon.getBlockState(at).isAir() || block == MoonBlocks.TRACK && !moon.getBlockState(at.below()).is(MoonBlocks.DUST)) return;
		if (block.defaultBlockState().canSurvive(moon, at)) moon.setBlock(at, block.defaultBlockState(), Block.UPDATE_ALL);
	}
}
