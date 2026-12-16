package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import com.sparky.lanternring.worldgen.WorldBlocks;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * BIOMETEN: the nine places are loaded (Baobab Savanna in, Shard Fields out), every new set piece grows on land or under
 * the sea where it belongs, and the edges between places are smooth waves, not speckle.
 */
public class BiometenServerTest {
	private static final List<String> PLACES = List.of("kelp_cathedral", "twilight_sea", "abyssal_plain", "vent_trench", "mammoth_steppe",
			"redwood_giants", "basalt_coast", "glow_marsh", "baobab_savanna");

	@GameTest
	public void ninePlacesLoad(GameTestHelper h) {
		var biomes = h.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
		List<String> missing = new ArrayList<>();
		for (String p : PLACES) {
			var b = biomes.get(ResourceKey.create(Registries.BIOME, LanternRing.id(p)));
			if (b.isEmpty()) missing.add(p);
			else if (b.get().value().getGenerationSettings().features().stream().mapToLong(s -> s.stream().count()).sum() < 4) missing.add(p + " (bare)");
		}
		if (biomes.get(ResourceKey.create(Registries.BIOME, LanternRing.id("shard_fields"))).isPresent()) missing.add("shard_fields still there");
		h.assertTrue(missing.isEmpty(), "Places: " + missing);
		h.succeed();
	}

	/** Each new piece, grown on a fresh patch of grass (land) or on the floor of 63 blocks of water (sea), lays blocks. */
	@GameTest
	public void everyNewPieceGrows(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		List<String> bad = new ArrayList<>();
		int x0 = 40_000;
		for (String name : List.of("erratic", "redwood_stump", "baobab", "termite_mound", "kopje", "driftwood")) {
			int n = grow(level, name, new BlockPos(x0, 150, 0), false);
			if (n < (name.equals("driftwood") ? 3 : 25)) bad.add(name + " laid " + n);
			x0 += 48;
		}
		for (String name : List.of("sponge_reef", "glass_sponge", "brine_pool", "causeway")) {
			int n = grow(level, name, new BlockPos(x0, 0, 0), true);
			if (n < 6) bad.add(name + " laid " + n);
			x0 += 48;
		}
		h.assertTrue(bad.isEmpty(), "Pieces that did not grow: " + bad);
		h.succeed();
	}

	/**
	 * BIOMETEN2 (J's note 45): a giant redwood stands over 70 blocks, is made of the redwood's own wood (no mangrove), carries
	 * real limbs well out from the trunk under its needles, and a second giant will not grow 7 blocks from the first.
	 */
	@GameTest
	public void redwoodGiantsAreTallBranchedAndSpaced(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos at = new BlockPos(42_000, 80, 0);
		int r = 17;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				for (int y = at.getY() - 3; y <= at.getY() + 130; y++) {
					BlockState s = y < at.getY() - 1 ? Blocks.DIRT.defaultBlockState() : y == at.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
					level.setBlock(at.offset(x, 0, z).atY(y), s, 2);
				}
			}
		}
		Feature f = level.registryAccess().lookupOrThrow(Registries.FEATURE).getValue(LanternRing.id("redwood"));
		h.assertTrue(f != null, "no redwood feature");
		f.place(level, level.getChunkSource().getGenerator(), RandomSource.create(45), at);
		int top = 0, wood = 0, limbs = 0, leaves = 0, mangrove = 0;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				for (int y = at.getY(); y <= at.getY() + 130; y++) {
					BlockState s = level.getBlockState(at.offset(x, 0, z).atY(y));
					if (s.is(Blocks.MANGROVE_LOG) || s.is(Blocks.MANGROVE_WOOD)) mangrove++;
					if (s.is(Blocks.SPRUCE_LEAVES)) leaves++;
					if (!s.is(WorldBlocks.REDWOOD_WOOD) && !s.is(WorldBlocks.REDWOOD_LOG)) continue;
					wood++;
					top = Math.max(top, y - at.getY());
					if (y - at.getY() > 30 && x * x + z * z >= 36) limbs++;
				}
			}
		}
		h.assertTrue(top >= 70, "the giant is only " + top + " tall");
		h.assertTrue(mangrove == 0, "still mangrove wood: " + mangrove);
		h.assertTrue(limbs >= 25, "limb blocks 6+ out from the trunk: " + limbs);
		h.assertTrue(leaves >= 200, "needles: " + leaves);
		f.place(level, level.getChunkSource().getGenerator(), RandomSource.create(46), at.offset(7, 0, 0));
		int after = 0;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = at.getY(); y <= at.getY() + 130; y++) {
			BlockState s = level.getBlockState(at.offset(x, 0, z).atY(y));
			if (s.is(WorldBlocks.REDWOOD_WOOD) || s.is(WorldBlocks.REDWOOD_LOG)) after++;
		}
		h.assertTrue(after == wood, "a second giant grew 7 blocks away (" + (after - wood) + " more wood)");
		h.succeed();
	}

	/** Neighbouring columns (4 blocks apart) differ by under a third of the whole swing: an edge bends, it does not speckle. */
	@GameTest
	public void edgesAreSmooth(GameTestHelper h) {
		RandomSource r = RandomSource.create(15);
		float worst = 0, most = 0;
		for (int i = 0; i < 20_000; i++) {
			int x = r.nextInt(200_000) - 100_000, z = r.nextInt(200_000) - 100_000;
			float j = DeepSeasBiomeSource.jitter(x, z);
			worst = Math.max(worst, Math.max(Math.abs(j - DeepSeasBiomeSource.jitter(x + 1, z)), Math.abs(j - DeepSeasBiomeSource.jitter(x, z + 1))));
			most = Math.max(most, Math.abs(j));
		}
		h.assertTrue(worst < 0.02f, "neighbours jump by " + worst);
		h.assertTrue(most > 0.025f && most < 0.05f, "swing " + most);
		h.succeed();
	}

	private static int grow(ServerLevel level, String name, BlockPos at, boolean sea) {
		int r = 15, top = sea ? 62 : at.getY() + 40;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				for (int y = at.getY() - 3; y <= top; y++) {
					BlockState s = y < at.getY() ? Blocks.DIRT.defaultBlockState() : sea ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
					if (!sea && y == at.getY() - 1) s = Blocks.GRASS_BLOCK.defaultBlockState();
					if (sea && y == at.getY() - 1) s = Blocks.GRAVEL.defaultBlockState();
					level.setBlock(at.offset(x, 0, z).atY(y), s, 2);
				}
			}
		}
		Feature f = level.registryAccess().lookupOrThrow(Registries.FEATURE).getValue(LanternRing.id(name));
		if (f == null) return -1;
		f.place(level, level.getChunkSource().getGenerator(), RandomSource.create(name.hashCode()), at);
		int laid = 0;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				for (int y = at.getY() - 2; y <= top; y++) {
					BlockState s = level.getBlockState(at.offset(x, 0, z).atY(y));
					if (!s.isAir() && !s.is(Blocks.WATER) && !s.is(Blocks.DIRT) && !s.is(Blocks.GRASS_BLOCK) && !s.is(Blocks.GRAVEL)) laid++;
				}
			}
		}
		return laid;
	}
}
