package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import java.util.Comparator;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

/**
 * A world saved with vanilla's generator (what every world made before the deep seas has) still has it after being
 * closed and opened again; and a new world has volcano islands, photographed if one is found within 12,000 blocks.
 */
public class DeepSeasWorldsTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		TestWorldSave save;
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setWorldType(s.getNormalPresetList().stream()
					.filter(t -> t.preset() != null && t.preset().is(ResourceKey.create(Registries.WORLD_PRESET, LanternRing.id("vanilla_seas"))))
					.findFirst().orElseThrow(() -> new AssertionError("Vanilla seas is not a world type")));
		}).create()) {
			world.getServer().runOnServer(DeepSeasWorldsTest::assertVanilla);
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			world.getServer().runOnServer(DeepSeasWorldsTest::assertVanilla);
		}
		if (Boolean.getBoolean("lanternring.volcanoIslands")) try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("20261212");
			s.setAllowCommands(true);
		}).create()) {   // BONEYARD: basalt coasts and the twilight sea went (J's ratings), so there are no volcano islands to find
			int[] isle = world.getServer().computeOnServer(DeepSeasWorldsTest::island);
			if (isle == null) throw new AssertionError("no volcano island within 12,000 blocks");
			LanternRing.LOGGER.info("Volcano island at {} {}", isle[0], isle[1]);
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("time set 5000");
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(12);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			world.getServer().runCommand("tp @p " + isle[0] + " 108 " + (isle[1] - 95) + " 0 24");
			ctx.waitFor(mc -> mc.level != null && mc.level.getChunkSource().hasChunk(isle[0] >> 4, (isle[1] >> 4) + 3), 2400);
			ctx.waitTicks(200);
			int top = world.getServer().computeOnServer(server -> server.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, isle[0], isle[1]));
			if (top < 64) throw new AssertionError("the island is under water, its top is y " + top);
			world.getConnection().waitForChunksRender(false, 2400);
			ctx.takeScreenshot("deepseas_volcano_island");
		}
	}

	private static void assertVanilla(MinecraftServer server) {
		NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) server.overworld().getChunkSource().getGenerator();
		if (!gen.stable(NoiseGeneratorSettings.OVERWORLD) || !(gen.getBiomeSource() instanceof MultiNoiseBiomeSource)) {
			throw new AssertionError("a vanilla world lost its generator: " + gen.getBiomeSource());
		}
	}

	/** The nearest basalt land with deep water on all four sides. */
	private static int[] island(MinecraftServer server) {
		var chunks = server.overworld().getChunkSource();
		BiomeResolver at = chunks.getGenerator().getBiomeSource().createUncachedResolver(chunks.randomState());
		int n = 376;
		return IntStream.range(0, n * n).parallel().mapToObj(i -> new int[] {(i % n - n / 2) * 64, (i / n - n / 2) * 64})
				.filter(p -> is(at, p[0], 66, p[1], DeepSeasBiomeSource.BASALT) && deep(at, p[0] - 150, p[1]) && deep(at, p[0] + 150, p[1])
						&& deep(at, p[0], p[1] - 150) && deep(at, p[0], p[1] + 150))
				.min(Comparator.comparingDouble(p -> Math.hypot(p[0], p[1]))).orElse(null);
	}

	private static boolean deep(BiomeResolver at, int x, int z) {
		return is(at, x, 10, z, DeepSeasBiomeSource.TWILIGHT);   // water at y 10, so the floor is lower still
	}

	private static boolean is(BiomeResolver at, int x, int y, int z, ResourceKey<Biome> biome) {
		return at.getNoiseBiome(x >> 2, y >> 2, z >> 2).is(biome);
	}
}
