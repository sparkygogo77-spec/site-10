package com.sparky.lanternring.worldgen;

import com.sparky.lanternring.worldgen.SeaStructure.Kind;
import com.sparky.lanternring.worldgen.SeaStructure.Plan;
import com.sparky.lanternring.worldgen.SeaStructure.Plan.How;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Draws the four big finds. Nothing is a template: hulls, caves, ruins and the gate are worked out from curves and random
 * numbers, turned to any angle, so no two are alike.
 */
final class SeaFinds {
	private SeaFinds() {
	}

	static void draw(Kind kind, Plan p, BlockPos at, RandomSource r) {
		switch (kind) {
			case SUNKEN_SHIP -> ship(p, at, r);
			case DROWNED_RUINS -> ruins(p, at, r);
			case SEA_GROTTO -> grotto(p, at, r);
			case DROWNED_GATE -> gate(p, at, r);
		}
	}

	private static BlockState st(Block b) {
		return b.defaultBlockState();
	}

	private static BlockState mix(RandomSource r, Block... blocks) {
		return blocks[r.nextInt(blocks.length)].defaultBlockState();
	}

	/** A frame that stands where it likes: turned by yaw, heeled over, nose up or down. */
	private record Frame(double x, double y, double z, double yaw, double heel, double trim) {
		/** along: to the bow; side: to starboard; up: to the masthead. */
		BlockPos at(double along, double side, double up) {
			double s = side * Math.cos(heel) - up * Math.sin(heel), u = side * Math.sin(heel) + up * Math.cos(heel);
			double a = along * Math.cos(trim) - u * Math.sin(trim), h = along * Math.sin(trim) + u * Math.cos(trim);
			return BlockPos.containing(x + a * Math.cos(yaw) - s * Math.sin(yaw), y + h, z + a * Math.sin(yaw) + s * Math.cos(yaw));
		}
	}

	// ---- The ship -----------------------------------------------------------------------------------------------------

	/** A three-decker that broke her back on the way down: two halves at different angles, a trail of cargo between, one lantern still lit. */
	private static void ship(Plan p, BlockPos at, RandomSource r) {
		double yaw = r.nextDouble() * Math.PI * 2, lean = (r.nextBoolean() ? 1 : -1) * (0.18 + r.nextDouble() * 0.25);
		double gap = 4 + r.nextDouble() * 4, twist = (r.nextDouble() - 0.5) * 0.9;
		double cx = at.getX() + 0.5, cz = at.getZ() + 0.5, y = at.getY();
		Frame bow = new Frame(cx + Math.cos(yaw) * gap, y + 0.5, cz + Math.sin(yaw) * gap, yaw + twist, lean, -0.07);
		Frame stern = new Frame(cx - Math.cos(yaw) * gap, y + 0.5, cz - Math.sin(yaw) * gap, yaw, -lean * 0.6, 0.09);
		half(p, r, bow, 0, 19, true);
		half(p, r, stern, -17, 0, false);
		for (int i = 0; i < 34; i++) {   // what fell out between them
			double a = r.nextDouble() * Math.PI * 2, d = 2 + r.nextDouble() * 12;
			BlockPos q = BlockPos.containing(cx + Math.cos(a) * d, y - 1 + r.nextInt(2), cz + Math.sin(a) * d);
			p.put(q, switch (r.nextInt(7)) {
				case 0 -> st(Blocks.BARREL).setValue(BlockStateProperties.FACING, Direction.getRandom(r));
				case 1 -> st(Blocks.RAW_GOLD_BLOCK);
				case 2 -> st(Blocks.DARK_OAK_LOG).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
				case 3 -> st(Blocks.RAW_COPPER_BLOCK);
				default -> mix(r, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.MOSSY_COBBLESTONE);
			}, How.FILL);
		}
	}

	private static double beam(double s) {   // half the ship's width, s from -17 (stern) to 19 (stem)
		if (s > 6) return 5.2 * Math.sqrt(Math.max(0, 1 - Math.pow((s - 6) / 13.2, 2.2)));
		return 5.2 - Math.max(0, -s - 8) * 0.14;
	}

	private static void half(Plan p, RandomSource r, Frame f, int from, int to, boolean front) {
		double sheerEnd = front ? 19 : -17;
		for (double s = from; s <= to; s += 0.5) {
			double fromBreak = Math.abs(s), rough = fromBreak < 4 ? r.nextDouble() * 3.4 : 99;   // the torn edge
			if (fromBreak < rough && fromBreak < 3.2) continue;
			double w = beam(s), sheer = 7 + Math.pow(Math.abs(s) / 18, 2) * 2.6 + (!front && s < -9 ? 3 : 0);
			boolean rib = Math.floorMod((int) Math.floor(s), 4) == 0;
			for (double h = 0; h <= sheer; h += 0.5) {
				double side = w * Math.pow(Math.min(1, (h + 0.6) / 4.2), 0.42);
				double hole = Math.sin(s * 0.7 + f.yaw) * Math.cos(h * 1.1 + f.heel * 9);
				for (int k = -1; k <= 1; k += 2) {
					if (hole > 0.72 || r.nextInt(26) == 0) continue;   // planks have gone
					boolean rail = h > sheer - 0.6, wale = Math.abs(h - 5) < 0.4;
					p.put(f.at(s, k * side, h), rib ? st(Blocks.DARK_OAK_LOG) : rail ? st(Blocks.DARK_OAK_PLANKS) : wale ? st(Blocks.STRIPPED_DARK_OAK_WOOD)
							: h < 3 ? mix(r, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.MOSSY_COBBLESTONE, Blocks.DARK_OAK_PLANKS) : mix(r, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS), How.FORCE);
				}
			}
			for (double d = -w * 0.55; d <= w * 0.55; d += 0.5) p.put(f.at(s, d, 0), Math.abs(d) < 0.6 ? st(Blocks.DARK_OAK_LOG) : st(Blocks.SPRUCE_PLANKS), How.FORCE);
			for (int deck = 0; deck < 2; deck++) {
				double h = deck == 0 ? 3.4 : 6.4, side = w * Math.pow(Math.min(1, (h + 0.6) / 4.2), 0.42) - 0.4;
				for (double d = -side; d <= side; d += 0.5) {
					boolean hatch = Math.abs(d) < 1.6 && (Math.abs(s - 8) < 1.8 || Math.abs(s + 7) < 1.8);
					double rot = Math.sin(s * 1.3 + d * 0.9 + deck * 4) + Math.sin(d * 1.7 - s * 0.6);
					if (hatch || rot > 1.15) continue;
					p.put(f.at(s, d, h), mix(r, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS), How.FORCE);
				}
			}
		}
		if (front) {
			for (double t = 0; t < 8; t += 0.5) p.put(f.at(19 + t, 0, 9 + t * 0.35), st(Blocks.DARK_OAK_LOG), How.FILL);   // bowsprit
			mast(p, r, f, 8, 15 + r.nextInt(6));
			lantern(p, f, 13, 0, 5.4);
			treasure(p, f, 11, 1.4, 1.2);
		} else {
			for (double d = -4.4; d <= 4.4; d += 0.5) {   // the stern gallery and its windows
				for (double h = 1; h <= 12; h += 0.5) {
					boolean glass = h > 7 && h < 9.4 && Math.floorMod((int) Math.floor(d), 3) != 0;
					if (r.nextInt(14) != 0) p.put(f.at(-17, d, h), glass ? st(Blocks.TINTED_GLASS) : mix(r, Blocks.DARK_OAK_PLANKS, Blocks.STRIPPED_DARK_OAK_WOOD), How.FORCE);
				}
			}
			mast(p, r, f, -4.5, 5 + r.nextInt(4));
			lantern(p, f, -12, 0, 8.8);
			lantern(p, f, -18.2, 0, 12);
			treasure(p, f, -13, -1.2, 4.2);
			treasure(p, f, -10, 1.8, 1.0);
		}
	}

	private static void mast(Plan p, RandomSource r, Frame f, double s, int tall) {
		for (double h = 0; h < tall; h += 0.5) p.put(f.at(s, 0, h), st(Blocks.STRIPPED_SPRUCE_WOOD), How.FORCE);
		for (int yard = 1; yard <= 2; yard++) {
			double h = tall - 1 - (yard - 1) * 6;
			if (h < 9) break;
			double half = 5 + yard;
			for (double d = -half; d <= half; d += 0.5) {
				p.put(f.at(s, d, h), st(Blocks.SPRUCE_FENCE), How.FILL);
				if (r.nextInt(5) < 3) for (double drop = 0.5; drop < 1.5 + r.nextDouble() * 3.5; drop += 0.5) p.put(f.at(s, d, h - drop), mix(r, Blocks.WOOL.lightGray(), Blocks.WOOL.gray(), Blocks.MOSS_BLOCK), How.FILL);   // sailcloth in rags
			}
		}
		p.put(f.at(s, 0, tall), st(Blocks.SPRUCE_FENCE), How.FILL);
	}

	private static void lantern(Plan p, Frame f, double s, double d, double h) {
		p.put(f.at(s, d, h + 1), st(Blocks.DARK_OAK_PLANKS), How.FORCE);
		p.put(f.at(s, d, h + 1).below(), st(Blocks.SOUL_LANTERN).setValue(LanternBlock.HANGING, true), How.FORCE);
	}

	private static void treasure(Plan p, Frame f, double s, double d, double h) {
		BlockPos c = f.at(s, d, h);
		p.put(c.below(), st(Blocks.DARK_OAK_PLANKS), How.FORCE);
		p.put(c.above(), st(Blocks.WATER), How.FORCE);
		p.put(c, SeaStructure.chest(Direction.NORTH), How.CHEST);
	}

	// ---- The ruins ----------------------------------------------------------------------------------------------------

	private static BlockState temple(RandomSource r) {
		return mix(r, Blocks.PRISMARINE_BRICKS, Blocks.PRISMARINE, Blocks.PRISMARINE, Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
	}

	/** A round plaza with a ring of columns, half of them down, a processional way and a domed shrine that still has its light. */
	private static void ruins(Plan p, BlockPos at, RandomSource r) {
		double cx = at.getX() + 0.5, cz = at.getZ() + 0.5, yaw = r.nextDouble() * Math.PI * 2;
		int y = at.getY();
		double wide = 13 + r.nextDouble() * 4;
		for (int x = -18; x <= 18; x++) {
			for (int z = -18; z <= 18; z++) {
				double d = Math.hypot(x, z), worn = Math.sin(x * 0.55 + yaw) + Math.sin(z * 0.5 - yaw * 2);
				if (d > wide || worn > 1.25) continue;
				boolean ring = Math.abs(d - wide * 0.5) < 0.6 || d > wide - 1.2;
				p.put(BlockPos.containing(cx + x, y - 1, cz + z), ring ? st(Blocks.DARK_PRISMARINE) : temple(r), How.FOOT);
				for (int h = 0; h < 2; h++) p.put(BlockPos.containing(cx + x, y + h, cz + z), st(Blocks.WATER), How.FORCE);
			}
		}
		int columns = 12;
		for (int i = 0; i < columns; i++) {
			double a = yaw + i * Math.PI * 2 / columns, x = cx + Math.cos(a) * (wide - 2.5), z = cz + Math.sin(a) * (wide - 2.5);
			int tall = 6 + r.nextInt(5), state = r.nextInt(5);
			if (state == 0) {   // this one fell inward
				double to = a + Math.PI + (r.nextDouble() - 0.5) * 1.4;
				for (int h = 0; h < tall; h++) if (r.nextInt(6) != 0) p.put(BlockPos.containing(x + Math.cos(to) * h, y, z + Math.sin(to) * h), st(Blocks.QUARTZ_PILLAR).setValue(RotatedPillarBlock.AXIS, Math.abs(Math.cos(to)) > 0.7 ? Direction.Axis.X : Direction.Axis.Z), How.FILL);
				tall = 1;
			} else if (state == 1) tall = 2 + r.nextInt(3);
			for (int h = 0; h < tall; h++) p.put(BlockPos.containing(x, y + h, z), h == 0 ? st(Blocks.DARK_PRISMARINE) : st(Blocks.QUARTZ_PILLAR), h == 0 ? How.FOOT : How.FORCE);
			if (tall > 5) {
				for (Direction d : Direction.Plane.HORIZONTAL) p.put(BlockPos.containing(x, y + tall, z).relative(d), st(Blocks.PRISMARINE_BRICK_SLAB), How.FILL);
				p.put(BlockPos.containing(x, y + tall, z), r.nextInt(3) == 0 ? st(Blocks.SEA_LANTERN) : st(Blocks.PRISMARINE_BRICKS), How.FORCE);
			}
		}
		// The shrine, off the middle, its door to the plaza.
		double sx = cx + Math.cos(yaw) * 3, sz = cz + Math.sin(yaw) * 3;
		for (int x = -5; x <= 5; x++) {
			for (int z = -5; z <= 5; z++) {
				for (int h = -1; h <= 7; h++) {
					double d = Math.sqrt(x * x + z * z + Math.pow(Math.max(0, h - 2) * 1.05, 2));
					BlockPos q = BlockPos.containing(sx + x, y + h, sz + z);
					if (d > 4.9) continue;
					boolean door = h < 4 && h >= 0 && (x * Math.cos(yaw + Math.PI) + z * Math.sin(yaw + Math.PI)) > 2.4 && Math.abs(-x * Math.sin(yaw) + z * Math.cos(yaw)) < 1.6;
					boolean broken = h > 2 && Math.sin(x * 1.1 + yaw * 3) + Math.cos(z * 1.2 - yaw) > 1.0;
					if (h == -1) p.put(q, st(Blocks.DARK_PRISMARINE), How.FOOT);
					else if (d > 3.9 && !door && !broken) p.put(q, h == 2 && r.nextInt(3) == 0 ? st(Blocks.CHISELED_STONE_BRICKS) : temple(r), How.FORCE);
					else p.put(q, st(Blocks.WATER), How.FORCE);
				}
			}
		}
		p.put(BlockPos.containing(sx, y, sz), st(Blocks.CHISELED_QUARTZ_BLOCK), How.FORCE);
		p.put(BlockPos.containing(sx, y + 1, sz), SeaStructure.chest(Direction.SOUTH), How.CHEST);
		for (int i = 0; i < 4; i++) p.put(BlockPos.containing(sx + (i % 2 == 0 ? 3 : -2.6), y, sz + (i < 2 ? 2 : -2)), st(Blocks.SEA_LANTERN), How.FILL);
		// The way in: worn steps and broken walls running out into the silt.
		for (double t = wide; t < 25; t += 0.5) {
			for (double s = -2.5; s <= 2.5; s += 0.5) {
				if (Math.abs(s) < 2 ? r.nextInt(4) == 0 : r.nextInt(3) != 0) continue;
				double a = yaw + Math.PI;
				BlockPos q = BlockPos.containing(cx + Math.cos(a) * t - Math.sin(a) * s, y - 1, cz + Math.sin(a) * t + Math.cos(a) * s);
				p.put(Math.abs(s) < 2 ? q : q.above(), temple(r), Math.abs(s) < 2 ? How.FOOT : How.FILL);
			}
		}
	}

	// ---- The cave under the sea floor ------------------------------------------------------------------------------------

	/** A crack in the sea floor, a drowned passage winding down, then a great chamber with air under its roof and a lake of light. */
	private static void grotto(Plan p, BlockPos at, RandomSource r) {
		double yaw = r.nextDouble() * Math.PI * 2, rx = 11 + r.nextDouble() * 5, rz = 9 + r.nextDouble() * 4, ry = 7 + r.nextDouble() * 2;
		double mx = at.getX() + 0.5, my = at.getY() - ry - 11, mz = at.getZ() + 0.5;
		int lake = (int) Math.floor(my - ry * 0.28);   // the water line: below it wet, above it a room to breathe in
		double a0 = r.nextDouble() * 6, a1 = r.nextDouble() * 6;
		int span = 20;
		for (int x = -span; x <= span; x++) {
			for (int z = -span; z <= span; z++) {
				double u = (x * Math.cos(yaw) + z * Math.sin(yaw)) / rx, v = (-x * Math.sin(yaw) + z * Math.cos(yaw)) / rz;
				double wob = 1 + 0.13 * Math.sin(Math.atan2(v, u) * 3 + a0) + 0.08 * Math.sin(Math.atan2(v, u) * 5 + a1);
				for (int h = (int) -ry - 3; h <= ry + 3; h++) {
					double lump = 0.06 * Math.sin(x * 0.9 + a0) + 0.06 * Math.cos(z * 0.8 + h * 0.6 + a1);
					double d = Math.sqrt(u * u + v * v + Math.pow(h / ry, 2)) / wob + lump;
					BlockPos q = BlockPos.containing(mx + x, my + h, mz + z);
					if (d < 1) p.put(q, q.getY() <= lake ? st(Blocks.WATER) : st(Blocks.CAVE_AIR), How.FORCE);
					else if (d < 1.28) p.put(q, skin(r, q, lake), How.SEAL);
				}
			}
		}
		// Shelves to stand on round the lake, and stone icicles.
		for (int i = 0; i < 26; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = 0.72 + r.nextDouble() * 0.2;
			double x = Math.cos(a) * rx * d, z = Math.sin(a) * rz * d, gx = x * Math.cos(yaw) - z * Math.sin(yaw), gz = x * Math.sin(yaw) + z * Math.cos(yaw);
			double wide = 1.4 + r.nextDouble() * 1.6;
			for (double sx = -wide; sx <= wide; sx++) {
				for (double sz = -wide; sz <= wide; sz++) {
					if (Math.hypot(sx, sz) > wide) continue;
					BlockPos q = BlockPos.containing(mx + gx + sx, lake, mz + gz + sz);
					for (int k = 0; k < 4; k++) p.put(q.below(k), k == 0 ? mix(r, Blocks.MOSS_BLOCK, Blocks.TUFF, Blocks.CALCITE) : st(Blocks.TUFF), How.FORCE);
					if (r.nextInt(5) == 0) p.put(q.above(), r.nextInt(3) == 0 ? st(WorldBlocks.CRYSTAL_BUD) : st(WorldBlocks.GLOW_POLYP), How.FORCE);
				}
			}
		}
		for (int i = 0; i < 30; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 0.8;
			double x = Math.cos(a) * rx * d, z = Math.sin(a) * rz * d, gx = x * Math.cos(yaw) - z * Math.sin(yaw), gz = x * Math.sin(yaw) + z * Math.cos(yaw);
			int roof = (int) (my + ry * Math.sqrt(Math.max(0, 1 - d * d)) + 1), drop = 1 + r.nextInt(5);
			boolean lit = r.nextInt(4) == 0;
			for (int k = -1; k < drop; k++) {
				BlockPos q = BlockPos.containing(mx + gx, roof - k, mz + gz);
				if (q.getY() > lake + 1) p.put(q, lit ? st(WorldBlocks.LANTERN_CRYSTAL) : mix(r, Blocks.DRIPSTONE_BLOCK, Blocks.CALCITE), How.FORCE);
			}
		}
		for (int i = 0; i < 40; i++) {   // light in the lake
			double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 0.7;
			double x = Math.cos(a) * rx * d, z = Math.sin(a) * rz * d;
			int bed = (int) Math.floor(my - ry * Math.sqrt(Math.max(0, 1 - d * d)) * 0.92);
			BlockPos q = BlockPos.containing(mx + x * Math.cos(yaw) - z * Math.sin(yaw), bed, mz + x * Math.sin(yaw) + z * Math.cos(yaw));
			p.put(q, r.nextInt(3) == 0 ? st(Blocks.SEA_LANTERN) : st(Blocks.CLAY), How.FORCE);
			if (bed + 1 < lake) p.put(q.above(), st(r.nextBoolean() ? WorldBlocks.SEA_PEN : WorldBlocks.GLOW_POLYP).setValue(BlockStateProperties.WATERLOGGED, true), How.FORCE);
		}
		// The passage: from a mouth in the floor above, round and down, into the lake's side under water.
		double ex = mx + Math.cos(yaw) * (rx + 5), ez = mz + Math.sin(yaw) * (rx + 5), top = at.getY() + 2;
		for (double t = 0; t <= 1; t += 0.012) {
			double turn = yaw + t * 2.1, out = (rx + 5) * (1 - t * t * 0.55);
			double x = mx + Math.cos(turn) * out, z = mz + Math.sin(turn) * out, y = top + (lake - 3 - top) * Math.pow(t, 0.85);
			double rad = 2.3 + 0.6 * Math.sin(t * 17 + a0) + (t < 0.12 ? (0.12 - t) * 22 : 0);
			tube(p, r, x, y, z, rad, lake);
			if (r.nextInt(5) == 0) p.put(BlockPos.containing(x, y - rad, z), st(Blocks.SEA_LANTERN), How.FORCE);
		}
		// The prize on an island of crystal.
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = lake - 9; y <= lake; y++)
			if (Math.hypot(x, z) < 2.4 && (y > my - ry - 1)) p.put(BlockPos.containing(mx + x, y, mz + z), y == lake ? st(Blocks.CALCITE) : st(Blocks.TUFF), How.FORCE);
		p.put(BlockPos.containing(mx, lake + 1, mz), SeaStructure.chest(Direction.EAST), How.CHEST);
		p.put(BlockPos.containing(mx + 1, lake + 1, mz + 1), st(WorldBlocks.LANTERN_CRYSTAL), How.FORCE);
		p.put(BlockPos.containing(mx + 1, lake + 2, mz + 1), st(WorldBlocks.LANTERN_CRYSTAL), How.FORCE);
		p.put(BlockPos.containing(mx - 1, lake + 1, mz - 1), st(WorldBlocks.CRYSTAL_BUD), How.FORCE);
	}

	private static BlockState skin(RandomSource r, BlockPos q, int lake) {
		int band = Math.floorMod(q.getY() * 3 + (int) (Math.sin(q.getX() * 0.2) * 3 + Math.cos(q.getZ() * 0.17) * 3), 14);
		if (q.getY() > lake && r.nextInt(70) == 0) return st(WorldBlocks.LANTERN_CRYSTAL);
		return band < 3 ? st(Blocks.CALCITE) : band < 5 ? st(Blocks.SMOOTH_BASALT) : st(Blocks.TUFF);
	}

	/** One bead of a flooded tunnel; its walls are only made where there was a hole. */
	private static void tube(Plan p, RandomSource r, double x, double y, double z, double rad, int lake) {
		int n = (int) Math.ceil(rad + 1.2);
		for (int a = -n; a <= n; a++) {
			for (int b = -n; b <= n; b++) {
				for (int c = -n; c <= n; c++) {
					double d = Math.sqrt(a * a + b * b + c * c);
					BlockPos q = BlockPos.containing(x + a, y + b, z + c);
					if (d <= rad) p.put(q, st(Blocks.WATER), How.FORCE);
					else if (d <= rad + 1.1 && !p.has(q)) p.put(q, skin(r, q, lake), How.SEAL);
				}
			}
		}
	}

	// ---- The gate at the bottom --------------------------------------------------------------------------------------------

	private static BlockState cyclopean(RandomSource r) {
		return mix(r, WorldBlocks.DROWNED_STONE, WorldBlocks.DROWNED_STONE, WorldBlocks.DROWNED_STONE, WorldBlocks.DROWNED_STONE, Blocks.BLACKSTONE, Blocks.DARK_PRISMARINE);
	}

	/**
	 * A city nobody built for people, in the deepest crack of the world: a hollow with leaning stones twice too big, a stair
	 * whose steps do not agree with each other, and a door the size of a house with one eye over it. The star on the altar
	 * is what the trip is for, and what calls the sleeper.
	 */
	private static void gate(Plan p, BlockPos at, RandomSource r) {
		double cx = at.getX() + 0.5, cz = at.getZ() + 0.5, yaw = r.nextInt(8) * Math.PI / 4 + (r.nextDouble() - 0.5) * 0.3;
		int y = at.getY();
		double fx = Math.cos(yaw), fz = Math.sin(yaw), sx = -fz, sz = fx;
		double w0 = r.nextDouble() * 6;
		// The hollow: the trench opens here as if something had lain in it.
		for (int x = -31; x <= 31; x++) {
			for (int z = -31; z <= 31; z++) {
				double a = Math.atan2(z, x), d = Math.hypot(x, z), edge = 24 + 2.4 * Math.sin(a * 3 + w0) + 1.4 * Math.sin(a * 7 - w0);
				for (int h = 0; h <= 30; h++) {
					double here = edge * Math.sqrt(Math.max(0, 1 - Math.pow(h / 31.0, 2.4)));
					if (d < here) p.put(BlockPos.containing(cx + x, y + h, cz + z), st(Blocks.WATER), How.FORCE);
				}
				if (d < edge + 1) {   // a floor of slabs that do not quite line up
					int gx = Math.floorDiv((int) Math.floor(x + z * 0.35 + 64), 5), gz = Math.floorDiv((int) Math.floor(z - x * 0.3 + 64), 4);
					long cell = gx * 341873128712L ^ gz * 132897987541L ^ (long) (w0 * 1e6);
					int lift = (int) ((cell ^ cell >>> 17) & 7);
					boolean seam = Math.floorMod((int) Math.floor(x + z * 0.35 + 64), 5) == 0 || Math.floorMod((int) Math.floor(z - x * 0.3 + 64), 4) == 0;
					p.put(BlockPos.containing(cx + x, y - 1, cz + z), seam ? st(Blocks.BLACKSTONE) : cyclopean(r), How.FOOT);
					if (lift == 0 && d > 9 && !seam) p.put(BlockPos.containing(cx + x, y, cz + z), st(WorldBlocks.DROWNED_STONE), How.FORCE);
				}
			}
		}
		// Leaning stones in a broken ring, runes burning low on their inner faces.
		int stones = 9;
		for (int i = 0; i < stones; i++) {
			double a = yaw + Math.PI / 5 + i * (Math.PI * 2 - Math.PI * 0.4) / (stones - 1);
			double d = 17 + r.nextDouble() * 3, bx = cx + Math.cos(a) * d, bz = cz + Math.sin(a) * d;
			monolith(p, r, bx, y, bz, a + Math.PI, 10 + r.nextInt(9), 1.6 + r.nextDouble() * 0.9, (r.nextDouble() - 0.35) * 0.32, (r.nextDouble() - 0.5) * 0.3);
		}
		// The door: at the front of the hollow, taller than any ship that ever sank here.
		double gx = cx + fx * 18, gz = cz + fz * 18;
		for (double s = -11; s <= 11; s += 0.5) {
			for (int h = -2; h <= 27; h++) {
				double taper = 10.5 - h * 0.17;
				if (Math.abs(s) > taper) continue;
				for (double t = 0; t <= 5; t += 0.5) {
					BlockPos q = BlockPos.containing(gx + sx * s + fx * (t + h * 0.07), y + h, gz + sz * s + fz * (t + h * 0.07));
					double door = 6.2 - h * 0.13;
					boolean leaf = Math.abs(s) < door && h >= 0 && h < 20;
					if (leaf && t < 1.5) {
						p.put(q, st(Blocks.WATER), How.FORCE);   // set back in its frame
						continue;
					}
					boolean split = leaf && Math.abs(s) < 0.3, band = leaf && (h % 6 == 2);
					boolean rune = !leaf && t < 0.5 && Math.abs(Math.abs(s) - (door + 1.6)) < 0.5 && h > 1 && h < 22 && h % 3 != 0;
					p.put(q, split ? st(Blocks.CRYING_OBSIDIAN) : rune ? st(WorldBlocks.DROWNED_RUNE) : band ? st(Blocks.DARK_PRISMARINE) : cyclopean(r), h <= 0 ? How.FOOT : How.FORCE);
				}
			}
		}
		for (double s = -4; s <= 4; s += 0.5) {   // the eye over it
			for (double h = -2; h <= 2; h += 0.5) {
				double lid = 2 * Math.sqrt(Math.max(0, 1 - s * s / 16));
				if (Math.abs(h) > lid) continue;
				BlockPos q = BlockPos.containing(gx + sx * s + fx * 1.2, y + 23.5 + h, gz + sz * s + fz * 1.2);
				p.put(q, Math.abs(s) < 0.9 ? st(Blocks.BLACKSTONE) : st(WorldBlocks.DROWNED_RUNE), How.FORCE);
			}
		}
		// Its two keepers, squatting either side: heads all arms, wings folded.
		for (int side = -1; side <= 1; side += 2) idol(p, r, cx + fx * 11 + sx * side * 11, y, cz + fz * 11 + sz * side * 11, yaw + Math.PI);
		// The stair and the altar. No two steps are the same height or the same angle.
		for (int step = 0; step < 4; step++) {
			double turn = yaw + (step % 2 == 0 ? 0.35 : -0.22) + step * 0.08, half = 6.6 - step * 1.35;
			for (double u = -half; u <= half; u += 0.5) for (double v = -half; v <= half; v += 0.5) {
				if (Math.abs(u) + Math.abs(v) > half * 1.6) continue;
				BlockPos q = BlockPos.containing(cx + Math.cos(turn) * u - Math.sin(turn) * v, y + step, cz + Math.sin(turn) * u + Math.cos(turn) * v);
				p.put(q, Math.max(Math.abs(u), Math.abs(v)) > half - 0.6 ? st(Blocks.DARK_PRISMARINE) : cyclopean(r), How.FORCE);
			}
		}
		for (int i = 0; i < 4; i++) {
			double a = yaw + Math.PI / 4 + i * Math.PI / 2;
			BlockPos q = BlockPos.containing(cx + Math.cos(a) * 3.2, y + 3, cz + Math.sin(a) * 3.2);
			for (int h = 0; h < 4; h++) p.put(q.above(h), h == 3 ? st(WorldBlocks.DROWNED_RUNE) : st(WorldBlocks.DROWNED_STONE), How.FORCE);
		}
		BlockPos altar = BlockPos.containing(cx, y + 4, cz);
		p.put(altar, WorldBlocks.SLEEPER_ALTAR.defaultBlockState().setValue(com.sparky.lanternring.sea.SleeperAltar.STAR, true), How.FORCE);
		for (int i = 0; i < 2; i++) {
			BlockPos c = BlockPos.containing(cx + fx * 14.5 + sx * (i == 0 ? 5 : -5), y, cz + fz * 14.5 + sz * (i == 0 ? 5 : -5));
			p.put(c, SeaStructure.chest(Direction.NORTH), How.CHEST);
			p.put(c.above(), st(Blocks.WATER), How.FORCE);
		}
	}

	private static void monolith(Plan p, RandomSource r, double x, int y, double z, double face, int tall, double half, double leanOut, double leanSide) {
		double fx = Math.cos(face), fz = Math.sin(face);
		for (int h = -2; h <= tall; h++) {
			double w = half * (1 - 0.35 * Math.max(0, h) / tall);
			for (double u = -w; u <= w; u += 0.5) {
				for (double v = -w * 1.4; v <= w * 1.4; v += 0.5) {
					double ox = fx * (u - h * leanOut) - fz * (v + h * leanSide), oz = fz * (u - h * leanOut) + fx * (v + h * leanSide);
					boolean rune = u > w - 0.5 && Math.abs(v) < 0.6 && h > 2 && h < tall - 2 && h % 4 != 0;
					if (h == tall && r.nextInt(3) == 0) continue;
					p.put(BlockPos.containing(x + ox, y + h, z + oz), rune ? st(WorldBlocks.DROWNED_RUNE) : cyclopean(r), h <= 0 ? How.FOOT : How.FORCE);
				}
			}
		}
	}

	/** A squat stone thing with a head of arms, knees up, two folded wings. Eyes are the only light it has. */
	private static void idol(Plan p, RandomSource r, double x, int y, double z, double face) {
		double fx = Math.cos(face), fz = Math.sin(face);
		for (double a = -5; a <= 4; a += 0.5) {         // a: forward, b: sideways, h: up
			for (double b = -5; b <= 5; b += 0.5) {
				for (int h = -1; h <= 15; h++) {
					double bb = Math.abs(b);
					boolean plinth = h < 2 && Math.abs(a) < 4 && bb < 4.2;
					boolean body = h >= 2 && h < 9 && Math.hypot(a + 1, b) < 2.9 - Math.max(0, h - 6) * 0.35;
					boolean knee = h >= 2 && h < 6 && Math.hypot(a - 1.6, bb - 2.3) < 1.25;
					boolean head = h >= 8 && h < 13 && Math.pow((a + 0.2) / 2.1, 2) + Math.pow(b / 2.0, 2) + Math.pow((h - 10.5) / 2.6, 2) < 1;
					boolean beard = h >= 4 && h < 10 && a > 1.0 && a < 2.4 && bb < 1.9 && (int) Math.floor(b + h * 0.35 + 20) % 2 == 0;
					boolean wing = a < -1.8 && a > -3.2 - (h - 4) * 0.08 && h >= 4 && bb > 0.8 && bb < 4.8 - Math.abs(h - 10) * 0.35 && h < 15;
					if (!(plinth || body || knee || head || beard || wing)) continue;
					boolean eye = head && h == 11 && a > 0.9 && bb > 0.7 && bb < 1.7;
					BlockPos q = BlockPos.containing(x + fx * a - fz * b, y + h, z + fz * a + fx * b);
					p.put(q, eye ? st(WorldBlocks.DROWNED_RUNE) : plinth ? st(Blocks.BLACKSTONE) : r.nextInt(9) == 0 ? st(Blocks.PRISMARINE) : st(WorldBlocks.DROWNED_STONE), h <= 0 ? How.FOOT : How.FORCE);
				}
			}
		}
	}
}
