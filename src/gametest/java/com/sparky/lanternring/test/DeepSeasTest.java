package com.sparky.lanternring.test;

import com.sparky.lanternring.worldgen.DeepSeasBiomeSource;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * BIOMETEN (15 Dec): every place at eye height and from above, both at noon, its animals in view, frames a second beside
 * (biometen_fps.tsv). Makes a normal new world, maps its sea floor and biomes around the origin (deepseas_map.tsv beside the pictures),
 * checks that every new biome is there and the seas are deep, then photographs each place. tools/deepseas_map.py draws the map.
 */
public class DeepSeasTest implements FabricClientGameTest {
	private static final String SEED = "20261212";
	private static final int HALF = 3600, STEP = 24, N = 2 * HALF / STEP + 1;

	private record Spot(String name, int x, int y, int z, float yaw, float pitch) {
	}

	private final int[] floor = new int[N * N];
	private final String[] top = new String[N * N], deep = new String[N * N];

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed(SEED);
			s.setAllowCommands(true);
		}).create()) {
			List<Spot> spots = new ArrayList<>(world.getServer().computeOnServer(this::survey));
			String only = System.getenv("DEEPSEAS_ONLY");   // BIOMETEN2: e.g. redwood_giants, to picture one place only
			if (only != null && !only.isBlank()) spots.removeIf(s -> !s.name.startsWith(only));
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("gamerule advance_time false");
			world.getServer().runCommand("gamerule advance_weather false");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("time set 6000");   // BIOMETEN: every picture at noon
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(12);
				mc.options.broadcastOptions();
				mc.gui.hud.toggle();
				mc.options.enableVsync().set(false);   // real frame rates: no cap, no idle limiter
				mc.options.framerateLimit().set(260);
				mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
			});
			StringBuilder fps = new StringBuilder("picture\tfps\tworst\n");
			for (Spot spot : spots) {
				Spot s = spot;
				world.getServer().runCommand("tp @p " + s.x + " " + s.y + " " + s.z + " " + s.yaw + " " + s.pitch);
				ctx.waitTicks(30);
				if (s.name.endsWith("_wide") && s.y < 60) {   // under water: face the way with nothing close in front
					world.getConnection().waitForChunksRender(false, 2400);
					s = world.getServer().computeOnServer(server -> openHeading(server.overworld(), spot));
					world.getServer().runCommand("tp @p " + s.x + " " + s.y + " " + s.z + " " + s.yaw + " " + s.pitch);
				}
				if (s.name.endsWith("_eye")) {   // stand where the view is open
					world.getConnection().waitForChunksRender(false, 2400);
					s = world.getServer().computeOnServer(server -> clearView(server.overworld(), spot));
					world.getServer().runCommand("tp @p " + s.x + " " + s.y + " " + s.z + " " + s.yaw + " " + s.pitch);
					ctx.waitTicks(5);
					Spot at = s;
					world.getServer().runOnServer(server -> animals(server.overworld(), at));
				}
				world.getConnection().waitForChunksRender(false, 2400);
				ctx.waitTicks(s.y < 60 ? 160 : 120);   // eyes get used to the water; animals settle
				int[] f = new int[5];
				for (int k = 0; k < f.length; k++) {
					ctx.waitTicks(22);
					int kk = k;
					ctx.runOnClient(mc -> f[kk] = mc.getFps());
				}
				int[] sorted = f.clone();
				java.util.Arrays.sort(sorted);
				fps.append(s.name).append('\t').append(sorted[2]).append('\t').append(sorted[0]).append('\n');   // middle, worst
				ctx.takeScreenshot("deepseas_" + s.name);
				if (s.name.equals("redwood_giants_eye")) {   // BIOMETEN2: the same spot looking up the giants, to show their height and limbs
					world.getServer().runCommand("tp @p " + s.x + " " + s.y + " " + s.z + " " + s.yaw + " -38");
					ctx.waitTicks(40);
					ctx.takeScreenshot("deepseas_redwood_giants_up");
				}
			}
			try {
				Files.writeString(FabricLoader.getInstance().getGameDir().resolve("screenshots/biometen_fps.tsv"), fps);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		}
	}

	/** Keeps the place and height; turns to the heading whose middle view runs farthest before it hits anything. */
	private static Spot openHeading(ServerLevel level, Spot s) {
		Spot best = s;
		double most = -1;
		for (int yaw = 0; yaw < 360; yaw += 30) {
			double near = 99, sum = 0;
			for (int a = -20; a <= 20; a += 20) {
				for (int p = -10; p <= 10; p += 10) {
					net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(s.pitch + p, yaw + a);
					double far = 0;
					while (far < 32 && level.getBlockState(net.minecraft.core.BlockPos.containing(s.x + 0.5 + look.x * far, s.y + 1.6 + look.y * far, s.z + 0.5 + look.z * far)).getCollisionShape(level, net.minecraft.core.BlockPos.ZERO).isEmpty()) far++;
					near = Math.min(near, far);
					sum += far;
				}
			}
			double score = Math.min(near, 12) * 100 + sum;
			if (score > most) {
				most = score;
				best = new Spot(s.name, s.x, s.y, s.z, yaw, s.pitch);
			}
		}
		return best;
	}

	/** Tries places and headings around a spot and keeps the one that sees farthest with nothing in its face. */
	private static Spot clearView(ServerLevel level, Spot s) {
		Spot best = s;
		double most = -1;
		for (int i = 0; i < 49; i++) {
			int x = s.x + (i % 7 - 3) * 8, z = s.z + (i / 7 - 3) * 8;
			int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
			int y = Math.min(ground, 250);
			if (Math.abs(ground - s.y) > 22) continue;
			for (int yaw = 0; yaw < 360; yaw += 30) {
				double sum = 0, near = 99;
				for (int a = -30; a <= 30; a += 15) {
					for (int p = -14; p <= 14; p += 14) {
						net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(s.pitch + p, yaw + a);
						double far = 0;
						while (far < 40 && level.getBlockState(net.minecraft.core.BlockPos.containing(x + 0.5 + look.x * far, y + 1.6 + look.y * far, z + 0.5 + look.z * far)).getCollisionShape(level, net.minecraft.core.BlockPos.ZERO).isEmpty()) far++;
						near = Math.min(near, far);
						sum += far > 38 ? 16 : far;   // things to look at beat empty sky
					}
				}
				if (near > 5 && sum > most) {
					most = sum;
					best = new Spot(s.name, x, y, z, yaw, s.pitch);
				}
			}
		}
		return best;
	}

	/** The place's own animals, summoned 7 to 20 blocks in front of the camera (each also spawns there on its own). */
	private static void animals(ServerLevel level, Spot s) {
		String b = s.name.substring(0, s.name.length() - 4);
		String[] who = switch (b) {
			case "mammoth_steppe" -> new String[] {"lanternring:mammoth", "lanternring:mammoth", "horse", "horse", "wolf"};
			case "redwood_giants" -> new String[] {"fox", "fox", "wolf", "rabbit"};
			case "basalt_coast" -> new String[] {"goat", "goat", "frog", "rabbit"};
			case "glow_marsh" -> new String[] {"frog", "frog", "frog"};
			case "baobab_savanna" -> new String[] {"camel", "armadillo", "armadillo", "horse", "llama"};
			case "kelp_cathedral" -> new String[] {"dolphin", "dolphin", "cod", "cod", "cod", "cod"};
			case "twilight_sea" -> new String[] {"glow_squid", "glow_squid", "squid", "nautilus", "cod", "cod", "cod"};
			case "abyssal_plain" -> new String[] {"glow_squid", "glow_squid", "glow_squid", "nautilus"};
			default -> new String[] {"glow_squid", "glow_squid", "nautilus"};
		};
		net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(0, s.yaw);
		for (int i = 0; i < who.length; i++) {
			double d = 13 + i * 16.0 / who.length + (who[i].contains("mammoth") ? 10 : 0), side = (i % 2 == 0 ? 1 : -1) * (2 + i * 1.5);
			int x = (int) Math.round(s.x + look.x * d - look.z * side), z = (int) Math.round(s.z + look.z * d + look.x * side);
			int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + (s.y < 60 ? 3 : 0);
			level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(),
					"summon " + (who[i].contains(":") ? who[i] : "minecraft:" + who[i]) + " " + x + " " + y + " " + z + " {PersistenceRequired:1b}");
		}
	}

	private List<Spot> survey(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ChunkGenerator gen = level.getChunkSource().getGenerator();
		if (!(gen.getBiomeSource() instanceof DeepSeasBiomeSource)) throw new AssertionError("a new world does not use the deep seas");
		BiomeResolver at = gen.getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
		IntStream.range(0, N * N).parallel().forEach(i -> {
			int x = i % N * STEP - HALF, z = i / N * STEP - HALF;
			floor[i] = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
			top[i] = name(at, x, Math.max(63, floor[i]), z);
			deep[i] = name(at, x, floor[i] + 2, z);
		});
		Path out = FabricLoader.getInstance().getGameDir().resolve("screenshots/deepseas_map.tsv");
		try {
			Files.createDirectories(out.getParent());
			try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out))) {
				w.println(N + "\t" + STEP + "\t" + HALF);
				for (int i = 0; i < N * N; i++) w.println(floor[i] + "\t" + top[i] + "\t" + deep[i]);
			}
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		int lowest = IntStream.of(floor).min().orElse(99);
		if (lowest > -35) throw new AssertionError("the deepest sea floor is only at y " + lowest);

		List<Spot> spots = new ArrayList<>();
		List<String> missing = new ArrayList<>();
		for (ResourceKey<Biome> key : List.of(DeepSeasBiomeSource.KELP, DeepSeasBiomeSource.TWILIGHT, DeepSeasBiomeSource.ABYSS, DeepSeasBiomeSource.TRENCH,
				DeepSeasBiomeSource.STEPPE, DeepSeasBiomeSource.REDWOOD, DeepSeasBiomeSource.BASALT, DeepSeasBiomeSource.GLOW_MARSH, DeepSeasBiomeSource.BAOBAB)) {
			String b = key.identifier().getPath();
			int i = middleOf(b);
			if (i < 0) {
				missing.add(b);
				continue;
			}
			int x = i % N * STEP - HALF, z = i / N * STEP - HALF;
			// BIOMETEN: one picture at eye height (1.6 blocks over the ground or sea floor), one wide view from above, both at noon.
			spots.add(new Spot(b + "_eye", x, floor[i], z, 0, floor[i] < 55 ? 4 : 0));
			if (floor[i] < 55) spots.add(new Spot(b + "_wide", x, Math.min(floor[i] + 20, 58), z - 22, 0, 32));
			else spots.add(new Spot(b + "_wide", x, floor[i] + (b.equals("redwood_giants") ? 170 : 42), z - (b.equals("redwood_giants") ? 160 : 60), 0, b.equals("redwood_giants") ? 34 : 30));   // BIOMETEN2: over the taller giants
		}
		int edge = -1, isle = -1;
		for (int i = 0; i < N * N; i++) {
			int cx = i % N, cz = i / N, at0 = i;
			if (cx < 9 || cz < 9 || cx >= N - 9 || cz >= N - 9) continue;
			// Redwoods one way, another land biome the other, level ground between.
			if (edge < 0 && deep[i - 5].equals("redwood_giants") && deep[i - 3].equals("redwood_giants") && deep[i - 4 - 2 * N].equals("redwood_giants")
					&& floor[i + 3] > 63 && floor[i + 5] > 63 && floor[i + 4 + 2 * N] > 63 && !deep[i + 3].equals("redwood_giants") && !deep[i + 5].equals("redwood_giants")
					&& IntStream.rangeClosed(-5, 5).noneMatch(k -> deep[at0 + k].equals("river"))) edge = i;
			if (isle < 0 && deep[i].equals("basalt_coast") && floor[i] > 66 && floor[i - 7] < 30 && floor[i + 7] < 30 && floor[i - 7 * N] < 30 && floor[i + 7 * N] < 30) isle = i;
		}
		if (edge >= 0) spots.add(new Spot("wide_edge", edge % N * STEP - HALF, Math.max(floor[edge], 64) + 62, edge / N * STEP - HALF - 75, 0, 32));
		if (isle >= 0) spots.add(new Spot("wide_island", isle % N * STEP - HALF, 105, isle / N * STEP - HALF - 95, 0, 22));
		if (!missing.isEmpty()) throw new AssertionError("not within " + HALF + " blocks: " + missing);
		spots.sort((a, b) -> Boolean.compare(a.name.startsWith("night"), b.name.startsWith("night")));
		return spots;
	}

	/** The cell with the most of that biome around it (a little nearer the origin when equal). */
	private int middleOf(String biome) {
		int best = -1;
		double most = 0;
		for (int i = 0; i < N * N; i++) {
			int cx = i % N, cz = i / N;
			if (!deep[i].equals(biome) || cx < 4 || cz < 4 || cx >= N - 4 || cz >= N - 4) continue;
			double n = 0;
			for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) if (deep[i + a + b * N].equals(biome)) n++;
			n -= Math.hypot(cx - N / 2.0, cz - N / 2.0) * 0.05;
			if (n > most) {
				most = n;
				best = i;
			}
		}
		return best;
	}

	private static String name(BiomeResolver at, int x, int y, int z) {
		return at.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)).unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
	}
}
