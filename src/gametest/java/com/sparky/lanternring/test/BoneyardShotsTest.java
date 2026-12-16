package com.sparky.lanternring.test;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.boneyard.GiantSkeletons;
import com.sparky.lanternring.boneyard.SkeletonPiece;
import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * BONEYARD (16 Dec): in a new world (seed 20261216) finds each of the six new places and both kinds of giant skeleton the way
 * /locate does, writes where (boneyard_locate.tsv beside the pictures), then photographs each place at eye height and from
 * above at noon, and the nearest boneyard skeleton: from outside, under the ribs, at the mouth, inside the skull, up the spine,
 * in the belly pit and in the hoard vault where its keeper sleeps. BONEYARD_ONLY=skeleton or a place name pictures just that.
 */
public class BoneyardShotsTest implements FabricClientGameTest {
	public static final String SEED = "20261216";
	private static final List<ResourceKey<Biome>> PLACES = List.of(DeepSeasBiomeSource.BONEYARD, DeepSeasBiomeSource.SALT, DeepSeasBiomeSource.SULFUR,
			DeepSeasBiomeSource.ASHEN, DeepSeasBiomeSource.PETRIFIED, DeepSeasBiomeSource.CENOTE);

	private record Spot(String name, double x, double y, double z, float yaw, float pitch, boolean dark) {
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed(SEED);
			s.setAllowCommands(true);
		}).create()) {
			List<Spot> spots = world.getServer().computeOnServer(BoneyardShotsTest::survey);
			String only = System.getenv("BONEYARD_ONLY");
			if (only != null && !only.isBlank()) spots.removeIf(s -> !s.name.startsWith(only));
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("gamerule advance_time false");
			world.getServer().runCommand("gamerule advance_weather false");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("time set 6000");
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(12);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
			});
			for (Spot s : spots) {
				world.getServer().runCommand(s.dark ? "effect give @a night_vision 60 0 true" : "effect clear @a night_vision");
				world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @p %.2f %.2f %.2f %.1f %.1f", s.x, s.y, s.z, s.yaw, s.pitch));
				ctx.waitTicks(30);
				world.getConnection().waitForChunksRender(false, 2400);
				ctx.waitTicks(80);
				ctx.takeScreenshot("boneyard_" + s.name);
			}
		}
	}

	private static List<Spot> survey(MinecraftServer server) {
		ServerLevel level = server.overworld();
		var gen = level.getChunkSource().getGenerator();
		if (!(gen.getBiomeSource() instanceof DeepSeasBiomeSource)) throw new AssertionError("a new world does not use the mod's places");
		BiomeResolver at = gen.getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
		StringBuilder tsv = new StringBuilder("what\tx\ty\tz\tblocks from spawn\n");
		List<Spot> spots = new ArrayList<>();
		List<String> missing = new ArrayList<>();
		BlockPos origin = new BlockPos(0, 80, 0);
		for (ResourceKey<Biome> key : PLACES) {
			String name = key.identifier().getPath();
			var found = level.findClosestBiome3d(b -> b.is(key), origin, 9000, 32, 64);
			if (found == null) {
				missing.add(name);
				continue;
			}
			BlockPos p = middle(at, found.getFirst(), key);
			level.getChunk(p.getX() >> 4, p.getZ() >> 4, ChunkStatus.FULL, true);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
			tsv.append(name).append('\t').append(p.getX()).append('\t').append(y).append('\t').append(p.getZ()).append('\t').append((int) Math.hypot(p.getX(), p.getZ())).append('\n');
			spots.add(new Spot(name + "_eye", p.getX() + 0.5, y, p.getZ() + 0.5, 0, 2, false));
			spots.add(new Spot(name + "_wide", p.getX() + 0.5, y + 40, p.getZ() - 60.5, 0, 30, false));
		}
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		SkeletonPiece shown = null;
		for (ResourceKey<Structure> key : List.of(GiantSkeletons.BONEYARD, GiantSkeletons.GIANT)) {
			var holder = structures.getOrThrow(key);
			var found = gen.findNearestMapStructure(level, HolderSet.direct(holder), BlockPos.ZERO, 120, false);
			if (found == null) {
				missing.add(key.identifier().getPath());
				continue;
			}
			BlockPos p = found.getFirst();
			tsv.append(key.identifier().getPath()).append('\t').append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ()).append('\t')
					.append((int) Math.hypot(p.getX(), p.getZ())).append('\n');
			if (shown == null) {
				var chunk = level.getChunk(p.getX() >> 4, p.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS, true);
				StructureStart start = chunk.getStartForStructure(holder.value());
				if (start != null && start.isValid() && start.getPieces().get(0) instanceof SkeletonPiece piece) shown = piece;
			}
		}
		Path out = FabricLoader.getInstance().getGameDir().resolve("screenshots/boneyard_locate.tsv");
		try {
			Files.createDirectories(out.getParent());
			Files.writeString(out, tsv);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		LanternRing.LOGGER.info("BONEYARD locate (seed {}):\n{}", SEED, tsv);
		if (!missing.isEmpty()) throw new AssertionError("not found from spawn: " + missing);
		if (shown == null) throw new AssertionError("found a skeleton but could not read it");
		for (String v : List.of("outside", "hall", "mouth", "skull", "canal", "pit", "vault")) {
			SkeletonPiece.View w = shown.view(v);
			BlockPos c = BlockPos.containing(w.x(), w.y(), w.z());
			for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((c.getX() >> 4) + dx, (c.getZ() >> 4) + dz, ChunkStatus.FULL, true);
			boolean dark = !v.equals("outside") && !v.equals("hall") && !v.equals("mouth");
			spots.add(new Spot("skeleton_" + v, w.x(), w.y(), w.z(), w.yaw(), w.pitch(), dark));
		}
		return spots;
	}

	/** Near a found spot, the point with the most of that place around it (so the picture is of the place, not its edge). */
	private static BlockPos middle(BiomeResolver at, BlockPos near, ResourceKey<Biome> key) {
		BlockPos best = near;
		int most = -1;
		for (int dx = -160; dx <= 160; dx += 32) for (int dz = -160; dz <= 160; dz += 32) {
			int n = 0;
			for (int a = -48; a <= 48; a += 16) for (int b = -48; b <= 48; b += 16) {
				int x = near.getX() + dx + a, z = near.getZ() + dz + b;
				if (at.getNoiseBiome(x >> 2, near.getY() >> 2, z >> 2).is(key)) n++;
			}
			if (n > most) {
				most = n;
				best = near.offset(dx, 0, dz);
			}
		}
		return best;
	}
}
