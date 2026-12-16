package com.sparky.lanternring.client.moon;

import com.mojang.blaze3d.platform.NativeImage;
import com.sparky.lanternring.moon.EarthMap;
import com.sparky.lanternring.moon.MoonNet;
import com.sparky.lanternring.moon.MoonTerrain;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Util;
import net.minecraft.world.level.biome.Biome;

/**
 * The face of a globe: nine square maps in one picture, each 2.2 times wider than the last, round a place. The earth's
 * come from the server (his own world's biomes), the moon's are worked out here from the ground's own maths.
 */
final class PlanetMap {
	private static final int SIZE = EarthMap.SIZE, ACROSS = 3;

	final DynamicTexture texture;
	/** The middle of the map in blocks, and whether there is anything on it yet. */
	double x, z;
	boolean ready;

	private final int[] earth = new int[SIZE * ACROSS * SIZE * ACROSS];
	private int earthX, earthZ, earthRings;
	private CompletableFuture<int[]> drawing;
	private double nextX, nextZ;

	PlanetMap(String name) {
		texture = new DynamicTexture(() -> "Lantern Ring " + name, SIZE * ACROSS, SIZE * ACROSS, false);
	}

	private void show(int[] px) {
		NativeImage im = texture.getPixels();
		int w = SIZE * ACROSS;
		for (int i = 0; i < px.length; i++) im.setPixel(i % w, i / w, px[i]);
		texture.upload();
	}

	private static int index(int ring, int i) {
		return (ring / ACROSS * SIZE + i / SIZE) * SIZE * ACROSS + ring % ACROSS * SIZE + i % SIZE;
	}

	private static int grey(int rgb, double light) {
		int r = (int) Math.min(255, (rgb >> 16 & 255) * light), g = (int) Math.min(255, (rgb >> 8 & 255) * light), b = (int) Math.min(255, (rgb & 255) * light);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	// ---- earth ----

	void ring(MoonNet.MapPayload m, ClientLevel level) {
		if (m.x() != earthX || m.z() != earthZ || earthRings == EarthMap.RINGS) {
			earthX = m.x();
			earthZ = m.z();
			earthRings = 0;
		}
		int[] colors = new int[m.biomes().size()];
		boolean[] water = new boolean[colors.length];
		for (int i = 0; i < colors.length; i++) {
			var biome = level.registryAccess().lookupOrThrow(Registries.BIOME).get(ResourceKey.create(Registries.BIOME, Identifier.parse(m.biomes().get(i))));
			String name = m.biomes().get(i);
			water[i] = name.contains("ocean") || name.contains("river") || name.contains("sea") || name.contains("trench") || name.contains("abyss") || name.contains("kelp");
			colors[i] = biome.isEmpty() ? 0x6F9A45 : color(biome.get(), name, water[i]);
		}
		byte[] cells = EarthMap.open(m.cells());
		double reach = EarthMap.reach(m.ring()), cell = 2 * reach / SIZE;
		for (int i = 0; i < cells.length; i++) {
			int id = Math.min(cells[i] & 255, colors.length - 1);
			double wx = m.x() - reach + (i % SIZE + 0.5) * cell, wz = m.z() - reach + (i / SIZE + 0.5) * cell;
			// Patches of every size, so no biome is one flat colour from any height.
			double v = water[id] ? 0.05 : 0.15;
			double light = 1 + v * MoonTerrain.noise(wx / (cell * 9), wz / (cell * 9), 5) + v * MoonTerrain.noise(wx / (cell * 31), wz / (cell * 31), 6)
					+ (water[id] ? 0.02 : 0.07) * (MoonTerrain.rnd(i % SIZE, i / SIZE, m.ring()) - 0.5) * 2;
			earth[index(m.ring(), i)] = grey(colors[id], light);
		}
		if (++earthRings == EarthMap.RINGS) {
			x = earthX;
			z = earthZ;
			show(earth);
			ready = true;
		}
	}

	private static int color(Holder<Biome> holder, String name, boolean water) {
		Biome b = holder.value();
		if (water) return name.contains("frozen") ? 0xB9D2E6 : name.contains("deep") || name.contains("abyss") || name.contains("trench") ? 0x1B3A78 : name.contains("warm") ? 0x2C7FA8 : 0x2A5596;
		if (holder.is(BiomeTags.IS_BADLANDS)) return 0xB5622E;
		if (b.getBaseTemperature() < 0.16f || name.contains("snow") || name.contains("frozen") || name.contains("ice")) return 0xE6EDF2;
		if (name.contains("desert") || name.contains("beach")) return 0xD9CB95;
		if (name.contains("stony") || name.contains("windswept") || name.contains("basalt")) return 0x86887F;
		if (name.contains("mushroom")) return 0x8A7585;
		if (holder.is(BiomeTags.IS_FOREST) || holder.is(BiomeTags.IS_JUNGLE) || holder.is(BiomeTags.IS_TAIGA) || name.contains("swamp") || name.contains("forest")) {
			return grey(b.getFoliageColor(), 0.62) & 0xFFFFFF;
		}
		return grey(b.getGrassColor(0, 0), 0.74) & 0xFFFFFF;
	}

	// ---- moon ----

	/** Draws the moon round a place in the background, if it is not there already; the old one stays up until then. */
	void moon(double wantX, double wantZ, double sunX) {
		if (drawing != null) {
			if (!drawing.isDone()) return;
			x = nextX;
			z = nextZ;
			show(drawing.join());
			ready = true;
			drawing = null;
		}
		if (ready && Math.hypot(wantX - x, wantZ - z) < 160) return;
		nextX = Math.round(wantX);
		nextZ = Math.round(wantZ);
		double mx = nextX, mz = nextZ, lx = sunX < 0 ? -0.85 : 0.85;
		drawing = CompletableFuture.supplyAsync(() -> {
			int[] px = new int[SIZE * ACROSS * SIZE * ACROSS];
			IntStream.range(0, EarthMap.RINGS * SIZE).forEach(row -> {
				int ring = row / SIZE;
				double reach = EarthMap.reach(ring), cell = 2 * reach / SIZE;
				for (int i = 0; i < SIZE; i++) {
					double wx = mx - reach + (i + 0.5) * cell, wz = mz - reach + (row % SIZE + 0.5) * cell;
					double g = MoonTerrain.shade(wx, wz, cell, lx, 0.5) * (1 + 0.05 * (MoonTerrain.rnd(i, row, 9) - 0.5));
					int v = (int) Math.min(255, g * 255);
					px[index(ring, row % SIZE * SIZE + i)] = 0xFF000000 | v << 16 | (int) (v * 0.995) << 8 | (int) (v * 0.98);
				}
			});
			return px;
		}, Util.backgroundExecutor());
	}

	/** Nothing known any more (he left the world). */
	void forget() {
		ready = false;
		earthRings = 0;
		if (drawing != null) drawing = null;
		Minecraft.getInstance();
	}
}
