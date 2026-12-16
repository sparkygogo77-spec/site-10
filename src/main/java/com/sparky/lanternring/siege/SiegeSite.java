package com.sparky.lanternring.siege;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * 🏰 SIEGENIGHT: the place a siege is at, as the horde needs it: its middle, the wall's half width and its height, its
 * gates and its heart (the market well). A city of the world gives one through cities/SiegeHook; a test builds a small fort.
 *
 * @param key    the city's key (the same as CitySites.City.key), or any number for a test fort
 * @param center the market's paving at the middle
 * @param half   blocks from the middle to the wall line
 * @param wallTop blocks from the paving to the wall's top
 * @param round  true when the wall's corners are cut (a city's), false for a square fort
 * @param gates  where the gates are
 * @param heart  where the horde makes for once it is in
 * @param folk   who lives there (townsfolk, or villagers in a test)
 * @param town   the city itself, when it is one (cities.CityLife.Town)
 */
public record SiegeSite(long key, String name, BlockPos center, int half, int wallTop, boolean round, List<Gate> gates, BlockPos heart,
		Supplier<List<? extends LivingEntity>> folk, @Nullable Object town) {

	/**
	 * One gate: the middle of its opening at ground level ({@code ground} is the first air block over the road), the way out
	 * of the city, and how wide and high its opening is.
	 */
	public record Gate(BlockPos ground, Direction out, int width, int height) {
		/** Where the horde stands to batter it: a little outside. */
		public BlockPos front() {
			return ground.relative(out, 3);
		}

		/** The blocks of its opening, bottom row first. */
		public java.util.List<BlockPos> opening() {
			java.util.List<BlockPos> l = new java.util.ArrayList<>();
			Direction side = out.getClockWise();
			for (int y = 0; y < height; y++) for (int a = -width / 2; a <= width / 2; a++) l.add(ground.relative(side, a).above(y));
			return l;
		}
	}

	/** Inside the wall (the city's cut corners too). Relative to the middle. */
	public boolean inside(int dx, int dz) {
		if (Math.abs(dx) >= half || Math.abs(dz) >= half) return false;
		return !round || Math.abs(dx) + Math.abs(dz) < half + 40;
	}

	public boolean inside(BlockPos p) {
		return inside(p.getX() - center.getX(), p.getZ() - center.getZ());
	}

	/** How far outside the wall line, in blocks (0 or less inside). */
	public double outside(double x, double z) {
		double dx = Math.abs(x - center.getX() - 0.5), dz = Math.abs(z - center.getZ() - 0.5);
		double box = Math.max(dx, dz) - half;
		return round ? Math.max(box, dx + dz - half - 40) : box;
	}

	/**
	 * The wall's own block on the straight side nearest a place outside (at that place's height), kept clear of the corners
	 * and of the gates' towers.
	 */
	public BlockPos wallCell(BlockPos from) {
		int dx = from.getX() - center.getX(), dz = from.getZ() - center.getZ();
		int along = round ? Math.min(half - 4, 36) : half - 2;
		int wx, wz;
		if (Math.abs(dx) > Math.abs(dz)) {
			wx = dx > 0 ? half : -half;
			wz = Math.max(-along, Math.min(along, dz));
		} else {
			wz = dz > 0 ? half : -half;
			wx = Math.max(-along, Math.min(along, dx));
		}
		BlockPos cell = new BlockPos(center.getX() + wx, from.getY(), center.getZ() + wz);
		// Not in a gate's towers: slide along the wall past them.
		for (Gate g : gates) {
			Direction side = sideOf(cell.getX(), cell.getZ());
			if (side != g.out()) continue;
			int off = side.getAxis() == Direction.Axis.X ? cell.getZ() - g.ground().getZ() : cell.getX() - g.ground().getX();
			if (Math.abs(off) <= 9) {
				int push = (off >= 0 ? 10 : -10) - off;
				cell = side.getAxis() == Direction.Axis.X ? cell.offset(0, 0, push) : cell.offset(push, 0, 0);
			}
		}
		return cell;
	}

	/** The way out of the city at a point of its wall: which side it is on. */
	public Direction sideOf(double x, double z) {
		double dx = x - center.getX(), dz = z - center.getZ();
		return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
	}
}
