package com.sparky.lanternring.moon;

import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.biome.BiomeResolver;

/**
 * The earth he sees shrink is his own world: rings of biome maps round the place he left, each 2.2 times wider than
 * the last, from 400 blocks out to the far side of the globe. Sampled in the background from the world's own biomes
 * (nothing is generated), about 590,000 places.
 */
public final class EarthMap {
	public static final int RINGS = 9, SIZE = 256;
	public static final double FIRST = 400, STEP = 2.2;

	private static CompletableFuture<List<MoonNet.MapPayload>> last;
	private static ServerLevel lastLevel;
	private static int lastX, lastZ;

	private EarthMap() {
	}

	/** Half the width of a ring in blocks. */
	public static double reach(int ring) {
		return FIRST * Math.pow(STEP, ring);
	}

	/** The map round a place; the same one again if it was asked for within 120 blocks. Server thread. */
	static CompletableFuture<List<MoonNet.MapPayload>> round(ServerLevel level, int x, int z) {
		if (last != null && lastLevel == level && Math.hypot(x - lastX, z - lastZ) < 120) return last;
		lastLevel = level;
		lastX = x;
		lastZ = z;
		var random = level.getChunkSource().randomState();
		var source = level.getChunkSource().getGenerator().getBiomeSource();
		long t0 = System.nanoTime();
		List<CompletableFuture<MoonNet.MapPayload>> parts = new ArrayList<>();
		for (int r = 0; r < RINGS; r++) {
			int ring = r;
			parts.add(CompletableFuture.supplyAsync(() -> sample(source.createUncachedResolver(random), ring, x, z), Util.backgroundExecutor()));
		}
		last = CompletableFuture.allOf(parts.toArray(CompletableFuture[]::new)).thenApply(v -> {
			LanternRing.LOGGER.info("Earth map round {} {} in {} ms", x, z, (System.nanoTime() - t0) / 1000000);
			return parts.stream().map(CompletableFuture::join).toList();
		});
		return last;
	}

	static void clear() {
		last = null;
		lastLevel = null;
	}

	private static MoonNet.MapPayload sample(BiomeResolver at, int ring, int x, int z) {
		double reach = reach(ring), cell = 2 * reach / SIZE;
		Map<String, Integer> names = new LinkedHashMap<>();
		byte[] cells = new byte[SIZE * SIZE];
		for (int i = 0; i < cells.length; i++) {
			int bx = (int) Math.round(x - reach + (i % SIZE + 0.5) * cell), bz = (int) Math.round(z - reach + (i / SIZE + 0.5) * cell);
			String name = at.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(66), QuartPos.fromBlock(bz)).unwrapKey()
					.map(k -> k.identifier().toString()).orElse("minecraft:plains");
			Integer id = names.get(name);
			if (id == null) {
				id = names.size();
				names.put(name, id);
			}
			cells[i] = (byte) (int) id;
		}
		return new MoonNet.MapPayload(ring, x, z, List.copyOf(names.keySet()), squeeze(cells));
	}

	static byte[] squeeze(byte[] in) {
		Deflater d = new Deflater(Deflater.BEST_SPEED);
		d.setInput(in);
		d.finish();
		byte[] buf = new byte[in.length + 1024];
		int n = d.deflate(buf);
		d.end();
		return java.util.Arrays.copyOf(buf, n);
	}

	public static byte[] open(byte[] in) {
		byte[] out = new byte[SIZE * SIZE];
		Inflater f = new Inflater();
		try {
			f.setInput(in);
			f.inflate(out);
		} catch (java.util.zip.DataFormatException e) {
			LanternRing.LOGGER.warn("Earth map ring not readable: {}", e.toString());
		} finally {
			f.end();
		}
		return out;
	}
}
