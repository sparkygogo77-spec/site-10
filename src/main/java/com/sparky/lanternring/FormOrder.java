package com.sparky.lanternring;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.ToLongFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

/**
 * 💚 GREENPOWER: the order a construct's blocks form in. J, 9 Nov: "it should start from random points and circles all
 * over and connect that way", never bottom up. Light starts at a few random blocks of the shape and runs out from each
 * to its neighbours at uneven speeds until the patches meet; parts that touch nothing get a point of their own.
 */
public final class FormOrder {
	private record Step(long pos, double cost) {
	}

	private FormOrder() {
	}

	/** How many points a shape of this many blocks starts from. */
	public static int points(int blocks) {
		return Math.max(2, Math.min(14, 2 + (int) (Math.sqrt(blocks) / 5)));
	}

	/** {@code cells} in the order they form; pos gives each one's {@link BlockPos#asLong}. */
	public static <T> List<T> fromPoints(List<T> cells, ToLongFunction<T> pos, RandomSource random) {
		if (cells.size() < 3) return new ArrayList<>(cells);
		Long2ObjectOpenHashMap<T> at = new Long2ObjectOpenHashMap<>(cells.size());
		for (T cell : cells) at.put(pos.applyAsLong(cell), cell);
		Long2DoubleOpenHashMap done = new Long2DoubleOpenHashMap(cells.size());
		PriorityQueue<Step> open = new PriorityQueue<>(Comparator.comparingDouble(Step::cost));
		int points = points(cells.size());
		for (int i = 0; i < points; i++) {
			// Points don't all light at once.
			open.add(new Step(pos.applyAsLong(cells.get(random.nextInt(cells.size()))), i == 0 ? 0 : random.nextDouble() * 2.5));
		}
		double furthest = 0;
		int next = 0;
		while (true) {
			while (!open.isEmpty()) {
				Step s = open.poll();
				if (done.containsKey(s.pos)) continue;
				done.put(s.pos, s.cost);
				furthest = Math.max(furthest, s.cost);
				int x = BlockPos.getX(s.pos), y = BlockPos.getY(s.pos), z = BlockPos.getZ(s.pos);
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						for (int dz = -1; dz <= 1; dz++) {
							if (dx == 0 && dy == 0 && dz == 0) continue;
							long n = BlockPos.asLong(x + dx, y + dy, z + dz);
							if (!at.containsKey(n) || done.containsKey(n)) continue;
							open.add(new Step(n, s.cost + Math.sqrt(dx * dx + dy * dy + dz * dz) * (0.5 + random.nextDouble())));
						}
					}
				}
			}
			// A part on its own (a chimney's smoke, a lamp): it lights somewhere in the middle of the rest.
			while (next < cells.size() && done.containsKey(pos.applyAsLong(cells.get(next)))) next++;
			if (next >= cells.size()) break;
			open.add(new Step(pos.applyAsLong(cells.get(next)), random.nextDouble() * furthest));
		}
		List<T> order = new ArrayList<>(at.values());
		order.sort(Comparator.comparingDouble(c -> done.get(pos.applyAsLong(c))));
		return order;
	}
}
