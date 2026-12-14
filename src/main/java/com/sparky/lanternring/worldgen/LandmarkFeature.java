package com.sparky.lanternring.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.Fluids;

/**
 * The set pieces of the new biomes, one per {@link Kind}. Every one is grown from random numbers (no two alike), stands
 * on whatever ground is under each of its blocks, and stays within 16 blocks of its spot (the generator's limit).
 */
public record LandmarkFeature(Kind kind) implements Feature {
	public static final MapCodec<LandmarkFeature> CODEC = StringRepresentable.fromEnum(Kind::values).fieldOf("kind")
			.xmap(LandmarkFeature::new, LandmarkFeature::kind);

	public enum Kind implements StringRepresentable {
		GIANT_KELP, SEA_SPIRE, SEA_ARCH, LANTERN_STALK, WHALE_FALL, BLACK_SMOKER,
		REDWOOD, YOUNG_REDWOOD, FALLEN_REDWOOD, BASALT_STACK, GLOW_CAP, CRYSTAL_CLUSTER, BOULDER, MAMMOTH_BONES,
		GLOW_CORAL, CORAL_HEAD, HULK, EMBER_SPIRE, RISER_VENT, SEA_BONES;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private static final int SEA = 63;

	/** Picks a block for a spot; {@code up} is how far up the piece it is, 0 to 1. */
	private interface Skin {
		BlockState at(RandomSource r, double up);
	}

	private static Skin mix(Block... blocks) {
		return (r, up) -> blocks[r.nextInt(blocks.length)].defaultBlockState();
	}

	private static final Skin SEA_ROCK = mix(Blocks.TUFF, Blocks.TUFF, Blocks.STONE, Blocks.ANDESITE, Blocks.DEEPSLATE);
	private static final Skin BONE = (r, up) -> Blocks.BONE_BLOCK.defaultBlockState();

	@Override
	public MapCodec<LandmarkFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator gen, RandomSource r, BlockPos pos) {
		switch (kind) {
			case GIANT_KELP -> giantKelp(level, r, pos);
			case SEA_SPIRE -> seaSpire(level, r, pos);
			case SEA_ARCH -> seaArch(level, r, pos);
			case LANTERN_STALK -> lanternStalk(level, r, pos);
			case WHALE_FALL -> skeleton(level, r, pos, 15 + r.nextInt(5), 3.6, true);
			case MAMMOTH_BONES -> skeleton(level, r, pos, 7 + r.nextInt(2), 2.4, false);
			case BLACK_SMOKER -> blackSmoker(level, r, pos);
			case REDWOOD -> redwood(level, r, pos, 36 + r.nextInt(24), 1.7 + r.nextDouble() * 1.1);
			case YOUNG_REDWOOD -> redwood(level, r, pos, 13 + r.nextInt(11), 0.5);
			case FALLEN_REDWOOD -> fallenRedwood(level, r, pos);
			case BASALT_STACK -> basaltStack(level, r, pos);
			case GLOW_CAP -> glowCap(level, r, pos);
			case CRYSTAL_CLUSTER -> crystalCluster(level, r, pos);
			case BOULDER -> boulder(level, r, pos);
			case GLOW_CORAL -> glowCoral(level, r, pos);
			case CORAL_HEAD -> coralHead(level, r, pos);
			case HULK -> hulk(level, r, pos);
			case EMBER_SPIRE -> emberSpire(level, r, pos);
			case RISER_VENT -> riserVent(level, r, pos);
			case SEA_BONES -> seaBones(level, r, pos);
		}
		return true;
	}

	// ---- The sea

	/** A clump of kelp that climbs from the floor almost to the light. */
	private static void giantKelp(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int stalks = 5 + r.nextInt(8);
		for (int i = 0; i < stalks; i++) {
			int x = pos.getX() + (int) Math.round(r.nextGaussian() * 2), z = pos.getZ() + (int) Math.round(r.nextGaussian() * 2);
			int floor = floor(level, x, z), water = SEA - 1 - floor;
			if (water < 9 || !level.getBlockState(new BlockPos(x, floor - 1, z)).isFaceSturdy(level, new BlockPos(x, floor - 1, z), Direction.UP)) continue;
			int tall = Math.min(water - 1 - r.nextInt(3), (int) (water * (0.65 + r.nextDouble() * 0.4)));
			for (int h = 0; h <= tall; h++) {
				BlockPos p = new BlockPos(x, floor + h, z);
				if (!level.getBlockState(p).is(Blocks.WATER)) break;
				boolean tip = h == tall || !level.getBlockState(p.above()).is(Blocks.WATER);
				set(level, p, tip ? Blocks.KELP.defaultBlockState().setValue(KelpBlock.AGE, 25) : Blocks.KELP_PLANT.defaultBlockState());
				if (tip) break;
			}
		}
	}

	/** A weathered rock needle with ledges that glowing polyps live on. */
	private static void seaSpire(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int tall = 7 + r.nextInt(15);
		double wide = 2 + r.nextDouble() * 2.2, leanX = (r.nextDouble() - 0.5) * 0.35, leanZ = (r.nextDouble() - 0.5) * 0.35, turn = r.nextDouble() * 6;
		for (int h = -4; h <= tall; h++) {
			double up = Math.max(0, h / (double) tall);
			double ledge = 1 + 0.28 * Math.sin(h * 0.9 + turn);
			disc(level, r, pos.getX() + leanX * h, pos.getY() + h, pos.getZ() + leanZ * h, (wide * Math.pow(1 - up, 0.7) + 0.5) * ledge, turn + h * 0.12, SEA_ROCK, up);
		}
		polyps(level, r, pos, 7, 10);
	}

	private static void seaArch(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double half = 5 + r.nextDouble() * 3.5, tall = 7 + r.nextDouble() * 7, yaw = r.nextDouble() * Math.PI;
		for (double a = 0; a <= Math.PI; a += 0.07) {
			double out = Math.cos(a) * half, thick = 1.5 + 1.1 * Math.abs(Math.cos(a)) + 0.4 * Math.sin(a * 5 + yaw);
			ball(level, r, pos.getX() + out * Math.cos(yaw), pos.getY() - 2 + Math.sin(a) * tall, pos.getZ() + out * Math.sin(yaw), thick, SEA_ROCK, 0.5);
		}
		polyps(level, r, pos, 9, 14);
	}

	/** A tall soft stem with a lit head: the abyss's own lantern. */
	private static void lanternStalk(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int stems = 1 + r.nextInt(4);
		for (int i = 0; i < stems; i++) {
			int x = pos.getX() + r.nextInt(9) - 4, z = pos.getZ() + r.nextInt(9) - 4, y = floor(level, x, z);
			if (y > 20) continue;
			int tall = 4 + r.nextInt(8);
			double bendX = (r.nextDouble() - 0.5) * 0.06, bendZ = (r.nextDouble() - 0.5) * 0.06;
			Block glow = r.nextInt(3) == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.VERDANT_FROGLIGHT;
			BlockPos p = new BlockPos(x, y, z);
			for (int h = 0; h < tall; h++) {
				BlockPos want = BlockPos.containing(x + 0.5 + bendX * h * h, y + h, z + 0.5 + bendZ * h * h);
				p = p.atY(y + h);
				Direction from = null;
				while (p.getX() != want.getX() || p.getZ() != want.getZ()) {   // a bend: step sideways through joined pieces
					Direction to = p.getX() != want.getX() ? p.getX() < want.getX() ? Direction.EAST : Direction.WEST
							: p.getZ() < want.getZ() ? Direction.SOUTH : Direction.NORTH;
					put(level, p, stem(from, to));
					p = p.relative(to);
					from = to.getOpposite();
				}
				put(level, p, stem(from, null));
			}
			put(level, p.above(), glow.defaultBlockState());
			if (tall > 7) {
				put(level, p.above(2), glow.defaultBlockState());
				for (Direction d : Direction.Plane.HORIZONTAL) put(level, p.above().relative(d), stem(d.getOpposite(), null));
			}
		}
	}

	private static BlockState stem(Direction a, Direction b) {
		BlockState s = Blocks.WARPED_FENCE.defaultBlockState();
		if (a != null) s = s.setValue(CrossCollisionBlock.PROPERTY_BY_DIRECTION.get(a), true);
		return b == null ? s : s.setValue(CrossCollisionBlock.PROPERTY_BY_DIRECTION.get(b), true);
	}

	/** Ribs, spine and skull, half sunk in the ground: a whale on the sea floor, or a mammoth (with tusks) on the steppe. */
	private static void skeleton(WorldGenLevel level, RandomSource r, BlockPos pos, int length, double rib, boolean whale) {
		double yaw = r.nextDouble() * Math.PI * 2, dx = Math.cos(yaw), dz = Math.sin(yaw), px = -dz, pz = dx;
		double cx = pos.getX() + 0.5, cz = pos.getZ() + 0.5;
		double base = floor(level, pos.getX(), pos.getZ()) - 1;
		for (int i = 0; i <= length; i++) {
			double s = i - length / 2.0, u = i / (double) length;
			double body = Math.sin(Math.PI * Math.min(1, u * 1.1 + 0.12));   // fat behind the skull, thin at the tail
			double x = cx + dx * s, z = cz + dz * s, spine = base + Math.max(0.6, rib * 1.5 * body);
			if (r.nextInt(9) != 0) put(level, BlockPos.containing(x, spine, z), bone(Math.abs(dx) > Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z));
			if (i % 2 == 0 || i < 2 || u > 0.72) continue;
			for (int side = -1; side <= 1; side += 2) {
				double broken = r.nextInt(4) == 0 ? 0.5 + r.nextDouble() * 0.3 : 1;   // some ribs are snapped short
				for (double a = 0.15; a < Math.PI * 0.95 * broken; a += 0.16) {
					double out = Math.sin(a) * rib * body * side, y = spine - (1 - Math.cos(a)) * rib * 0.8 * body;
					put(level, BlockPos.containing(x + px * out, y, z + pz * out), bone(Direction.Axis.Y));
				}
			}
		}
		double headX = cx - dx * (length / 2.0 + 1.6), headZ = cz - dz * (length / 2.0 + 1.6);
		double headY = base + (whale ? 1.6 : 1.8);
		ball(level, r, headX, headY, headZ, whale ? 2.2 : 1.6, BONE, 0);
		for (int i = 1; i < (whale ? 6 : 5); i++) {
			for (int side = -1; side <= 1; side += 2) {
				double x = headX - dx * (1.2 + i), z = headZ - dz * (1.2 + i);
				double out = whale ? Math.max(0.2, 1.9 - i * 0.33) : 1.1 + Math.sin(i * 0.8) * 0.8;   // a long jaw; a mammoth's tusks curve out and up
				put(level, BlockPos.containing(x + px * out * side, headY - 0.8 + (whale ? 0 : i * i * 0.13), z + pz * out * side), bone(Direction.Axis.Y));
			}
		}
		if (whale) {
			polyps(level, r, pos, 9, 12);
			scatter(level, r, pos, 8, 16, WorldBlocks.TUBE_WORMS);
		}
	}

	/** A crooked chimney with a glowing throat, in a garden of tube worms. */
	private static void blackSmoker(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin rock = (rr, up) -> (rr.nextInt(5) == 0 ? Blocks.TUFF : rr.nextBoolean() ? Blocks.BLACKSTONE : up > 0.5 ? Blocks.SMOOTH_BASALT : Blocks.BASALT).defaultBlockState();
		int chimneys = 1 + r.nextInt(3);
		for (int i = 0; i < chimneys; i++) {
			int x = pos.getX() + (i == 0 ? 0 : r.nextInt(11) - 5), z = pos.getZ() + (i == 0 ? 0 : r.nextInt(11) - 5), y = floor(level, x, z);
			if (y > 10) continue;
			int tall = (i == 0 ? 6 : 3) + r.nextInt(8);
			double wobX = r.nextDouble() * 6, wobZ = r.nextDouble() * 6, wide = 1.5 + tall * 0.12;
			int tx = x, tz = z;
			for (int h = -3; h <= tall; h++) {
				double up = Math.max(0, h / (double) tall);
				double ox = Math.sin(wobX + h * 0.35) * up * 1.3, oz = Math.sin(wobZ + h * 0.3) * up * 1.3;
				disc(level, r, x + ox, y + h, z + oz, wide * (1 - up) + 0.75, h, rock, up);
				tx = (int) Math.round(x + ox);
				tz = (int) Math.round(z + oz);
			}
			force(level, new BlockPos(tx, y + tall, tz), WorldBlocks.VENT_ROCK.defaultBlockState());
			for (int k = 0; k < 5; k++) {
				int mx = x + r.nextInt(7) - 3, mz = z + r.nextInt(7) - 3;
				BlockPos m = new BlockPos(mx, floor(level, mx, mz) - 1, mz);
				if (Math.abs(m.getY() - y) < 3) force(level, m, Blocks.MAGMA_BLOCK.defaultBlockState());
			}
		}
		scatter(level, r, pos, 8, 34, WorldBlocks.TUBE_WORMS);
	}

	/** A tree of light: a branching prismarine trunk whose every tip is a lamp, for the glowing garden. */
	private static void glowCoral(WorldGenLevel level, RandomSource r, BlockPos pos) {
		boolean great = r.nextInt(5) == 0;
		Block glow = switch (r.nextInt(5)) {
			case 0 -> Blocks.PEARLESCENT_FROGLIGHT;
			case 1 -> Blocks.SEA_LANTERN;
			case 2 -> Blocks.OCHRE_FROGLIGHT;
			default -> Blocks.VERDANT_FROGLIGHT;
		};
		Skin trunk = mix(Blocks.PRISMARINE, Blocks.PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.WARPED_WART_BLOCK);
		branch(level, r, pos.getX() + 0.5, pos.getY() - 1, pos.getZ() + 0.5, r.nextDouble() * 6.28, 1.45, great ? 13 + r.nextInt(6) : 5 + r.nextInt(6), great ? 1.5 : 0.8, trunk, glow.defaultBlockState(), great ? 4 : 3);
		scatter(level, r, pos, 6, 10, WorldBlocks.SEA_PEN);
		polyps(level, r, pos, 7, 7);
	}

	private static void branch(WorldGenLevel level, RandomSource r, double x, double y, double z, double yaw, double pitch, double length, double thick, Skin skin, BlockState lamp, int left) {
		double bend = (r.nextDouble() - 0.5) * 0.08;
		for (double t = 0; t < length; t += 0.6) {
			x += Math.cos(yaw) * Math.cos(pitch) * 0.6;
			z += Math.sin(yaw) * Math.cos(pitch) * 0.6;
			y += Math.sin(pitch) * 0.6;
			yaw += bend;
			if (y > SEA - 6) return;
			if (thick > 0.9) ball(level, r, x - 0.5, y - 0.5, z - 0.5, thick, skin, 0);
			else put(level, BlockPos.containing(x, y, z), skin.at(r, 0));
		}
		if (left == 0 || length < 2.2) {
			ball(level, r, x - 0.5, y, z - 0.5, 1.1, (rr, up) -> lamp, 1);
			return;
		}
		int forks = 2 + r.nextInt(2);
		double turn = r.nextDouble() * 6.28;
		for (int i = 0; i < forks; i++) branch(level, r, x, y, z, turn + i * 6.28 / forks + r.nextDouble() * 0.7, 0.35 + r.nextDouble() * 0.75, length * (0.45 + r.nextDouble() * 0.25), thick * 0.62, skin, lamp, left - 1);
	}

	/** A coral head of the lit shallows: a lumpy boulder of living colours with fans and anemones on it, sometimes a shelf. */
	private static void coralHead(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Block[] corals = {Blocks.TUBE_CORAL_BLOCK, Blocks.BRAIN_CORAL_BLOCK, Blocks.BUBBLE_CORAL_BLOCK, Blocks.FIRE_CORAL_BLOCK, Blocks.HORN_CORAL_BLOCK};
		int lumps = 2 + r.nextInt(5);
		double size = 1.2 + r.nextDouble() * 1.8;
		Block main = corals[r.nextInt(5)];
		for (int i = 0; i < lumps; i++) {
			Block here = r.nextInt(3) == 0 ? corals[r.nextInt(5)] : main;
			double x = pos.getX() + r.nextGaussian() * size * 1.1, z = pos.getZ() + r.nextGaussian() * size * 1.1, rad = size * (0.6 + r.nextDouble() * 0.6);
			double y = floor(level, (int) x, (int) z) - 0.5 + (r.nextInt(3) == 0 ? rad : 0);
			if (y > SEA - 5) continue;
			if (r.nextInt(3) == 0) flatBall(level, r, x, y + rad, z, rad * 1.5, (rr, up) -> here.defaultBlockState());   // a table coral
			ball(level, r, x, y, z, rad, (rr, up) -> (rr.nextInt(6) == 0 ? Blocks.CALCITE : here).defaultBlockState(), 0);
		}
		scatter(level, r, pos, 8, 12, WorldBlocks.SEA_FAN);
		scatter(level, r, pos, 7, 8, WorldBlocks.ANEMONE);
	}

	/** A small boat that did not come home: ribs, a few strakes, now and then a light nobody put out. */
	private static void hulk(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double yaw = r.nextDouble() * 6.28, heel = (r.nextDouble() - 0.5) * 1.5, half = 4 + r.nextDouble() * 6.5, wide = 1.4 + half * 0.2, deep = 1.6 + half * 0.22;
		double cx = pos.getX() + 0.5, cy = pos.getY() - 0.4, cz = pos.getZ() + 0.5;
		Skin plank = mix(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.MOSSY_COBBLESTONE);
		for (double s = -half; s <= half; s += 0.5) {
			double w = wide * Math.sqrt(Math.max(0, 1 - Math.pow(Math.abs(s) / half, 2.4)));
			boolean rib = Math.floorMod((int) Math.floor(s), 3) == 0;
			for (double h = 0; h <= deep; h += 0.5) {
				double side = w * Math.pow(Math.min(1, (h + 0.4) / deep), 0.5);
				for (int k = -1; k <= 1; k += 2) {
					if (!rib && (r.nextInt(5) < 2 || Math.sin(s * 1.1 + yaw * 5) > 0.55)) continue;
					double a = k * side, u = h, sd = a * Math.cos(heel) - u * Math.sin(heel), up = a * Math.sin(heel) + u * Math.cos(heel);
					put(level, BlockPos.containing(cx + Math.cos(yaw) * s - Math.sin(yaw) * sd, cy + up, cz + Math.sin(yaw) * s + Math.cos(yaw) * sd), rib ? Blocks.DARK_OAK_LOG.defaultBlockState() : plank.at(r, 0));
				}
			}
			put(level, BlockPos.containing(cx + Math.cos(yaw) * s, cy, cz + Math.sin(yaw) * s), Blocks.DARK_OAK_LOG.defaultBlockState());
		}
		if (half > 7) {   // a mast, snapped
			int tall = 4 + r.nextInt(8);
			for (int h = 0; h < tall; h++) put(level, BlockPos.containing(cx - Math.cos(yaw + 1.57) * Math.sin(heel) * h, cy + h * Math.cos(heel), cz - Math.sin(yaw + 1.57) * Math.sin(heel) * h), Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
		}
		if (r.nextInt(3) == 0) {
			BlockPos l = BlockPos.containing(cx + Math.cos(yaw) * half * 0.4, cy + 1.2, cz + Math.sin(yaw) * half * 0.4);
			put(level, l, Blocks.SOUL_LANTERN.defaultBlockState());
		}
		if (r.nextInt(4) == 0) put(level, BlockPos.containing(cx - Math.cos(yaw) * 2, cy + 1, cz - Math.sin(yaw) * 2), Blocks.BARREL.defaultBlockState());
		scatter(level, r, pos, 9, 5, WorldBlocks.GLASS_SPONGE);
	}

	/** Where the fire nearly got out: a horned basalt crag with ember seams running up it. */
	private static void emberSpire(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int tall = 5 + r.nextInt(13);
		double wide = 1.8 + tall * 0.13, curl = 0.05 + r.nextDouble() * 0.09, yaw = r.nextDouble() * 6.28, turn = r.nextDouble() * 6;
		for (int h = -3; h <= tall; h++) {
			double up = Math.max(0, h / (double) tall), lean = curl * h * h * 0.5;
			double rad = wide * Math.pow(1 - up, 0.8) + 0.45, cx = pos.getX() + Math.cos(yaw) * lean, cz = pos.getZ() + Math.sin(yaw) * lean;
			int reach = (int) Math.ceil(rad * 1.3);
			for (int x = -reach; x <= reach; x++) {
				for (int z = -reach; z <= reach; z++) {
					double a = Math.atan2(z, x), d = Math.hypot(x, z);
					if (d > rad * (1 + 0.2 * Math.sin(a * 3 + turn))) continue;
					boolean seam = d > rad - 1.1 && Math.abs(Math.sin(a * 1.5 + h * 0.22 + turn)) < 0.16 + (1 - up) * 0.06;
					put(level, new BlockPos((int) Math.round(cx) + x, pos.getY() + h, (int) Math.round(cz) + z), (seam ? WorldBlocks.EMBER_ROCK : r.nextInt(5) == 0 ? Blocks.BLACKSTONE : r.nextInt(3) == 0 ? Blocks.SMOOTH_BASALT : Blocks.BASALT).defaultBlockState());
				}
			}
		}
	}

	/** A warm vent that lifts: a ring of pale rock round a column of bubbles that carries a diver, breathing, to the top. */
	private static void riserVent(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin rock = mix(Blocks.CALCITE, Blocks.CALCITE, Blocks.DIORITE, Blocks.SMOOTH_BASALT);
		for (int i = 0; i < 9; i++) {
			double a = i * 0.698 + r.nextDouble() * 0.3, d = 2.1 + r.nextDouble() * 0.7;
			int x = pos.getX() + (int) Math.round(Math.cos(a) * d), z = pos.getZ() + (int) Math.round(Math.sin(a) * d), up = r.nextInt(4);
			for (int y = floor(level, x, z) - 1; y <= pos.getY() + up; y++) put(level, new BlockPos(x, y, z), rock.at(r, 0));
		}
		for (int x = 0; x <= 1; x++) {
			for (int z = 0; z <= 1; z++) {
				BlockPos b = new BlockPos(pos.getX() + x, pos.getY() - 1, pos.getZ() + z);
				force(level, b, Blocks.SOUL_SAND.defaultBlockState());
				force(level, b.below(), Blocks.BASALT.defaultBlockState());
				for (BlockPos p = b.above(); p.getY() < SEA && level.getBlockState(p).canBeReplaced(); p = p.above()) set(level, p, Blocks.BUBBLE_COLUMN.defaultBlockState().setValue(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN, false));
			}
		}
		scatter(level, r, pos, 7, 18, WorldBlocks.TUBE_WORMS);
		scatter(level, r, pos, 8, 8, WorldBlocks.GLASS_SPONGE);
	}

	/** A leviathan's ribs: the great hoops of something far bigger than a whale, standing out of the silt in a row. */
	private static void seaBones(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double yaw = r.nextDouble() * 3.14, dx = Math.cos(yaw), dz = Math.sin(yaw);
		for (int i = -3; i <= 3; i++) {
			double big = 7.5 - Math.abs(i) * 0.9 + r.nextDouble(), lean = (r.nextDouble() - 0.5) * 0.5, snap = r.nextInt(3) == 0 ? 1.1 + r.nextDouble() : 3.14;
			double cx = pos.getX() + dx * i * 3.6, cz = pos.getZ() + dz * i * 3.6;
			for (double a = 0; a < snap; a += 0.05) {
				double out = Math.cos(a) * big * 0.85, up = Math.sin(a) * big * 1.25 - 1.5;
				BlockPos p = BlockPos.containing(cx - dz * out + dx * up * lean, pos.getY() + up, cz + dx * out + dz * up * lean);
				put(level, p, bone(Math.abs(Math.cos(a)) > 0.75 ? Direction.Axis.Y : Math.abs(dx) > 0.7 ? Direction.Axis.Z : Direction.Axis.X));
				if (up < 4 && big > 5) put(level, p.above(), bone(Direction.Axis.Y));
			}
		}
		scatter(level, r, pos, 11, 14, WorldBlocks.TUBE_WORMS);
		polyps(level, r, pos, 11, 10);
	}

	// ---- The land

	/** A redwood: buttressed foot, a long bare trunk, then short drooping limbs to a narrow crown. */
	private static void redwood(WorldGenLevel level, RandomSource r, BlockPos pos, int tall, double wide) {
		BlockState below = level.getBlockState(pos.below());
		if (!below.is(BlockTags.DIRT) && !below.is(Blocks.GRASS_BLOCK) && !below.is(Blocks.PODZOL) && !below.is(Blocks.COARSE_DIRT)
				&& !below.is(Blocks.MOSS_BLOCK)) return;
		if (pos.getY() + tall > 300) return;
		double cx = pos.getX() + 0.5, cz = pos.getZ() + 0.5, turn = r.nextDouble() * 6;
		boolean giant = wide > 1;
		BlockState bark = Blocks.MANGROVE_WOOD.defaultBlockState(), log = Blocks.MANGROVE_LOG.defaultBlockState();
		int reach = (int) Math.ceil(wide * 2.1) + 1;
		for (int ox = -reach; ox <= reach; ox++) {
			for (int oz = -reach; oz <= reach; oz++) {
				double d = Math.hypot(ox, oz), ridge = Math.cos(Math.atan2(oz, ox) * 5 + turn);
				for (int h = tall; h >= -5; h--) {
					double up = Math.max(0, h) / (double) tall;
					double flare = giant ? Math.exp(-Math.max(0, h) / 3.2) * (1.1 + 0.9 * ridge) : 0;
					double rad = wide * (1 - up * 0.75) + flare + (giant ? 0.16 * ridge : 0);
					if (d > rad) continue;
					BlockPos p = BlockPos.containing(cx + ox, pos.getY() + h, cz + oz);
					if (h < 0 && level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)) break;
					put(level, p, h < 7 || h > tall - 2 || d > rad - 0.6 ? bark : log);   // no red log ends where the trunk steps in
				}
			}
		}
		Skin leaf = (rr, up) -> Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 2);
		double start = tall * (giant ? 0.42 + r.nextDouble() * 0.12 : 0.22);
		for (double h = start; h < tall; h += giant ? 1.5 + r.nextDouble() * 1.3 : 1 + r.nextDouble()) {
			double up = (h - start) / (tall - start);
			double len = (giant ? 5.6 : 2.6) * Math.pow(1 - up, 0.65) * (0.7 + r.nextDouble() * 0.5) + 0.8;
			int limbs = giant ? 2 + r.nextInt(2) : 2;
			for (int i = 0; i < limbs; i++) {
				double yaw = r.nextDouble() * Math.PI * 2, droop = 0.06 + r.nextDouble() * 0.05;
				for (double t = 0; t <= len; t += 0.7) {
					double x = cx + Math.cos(yaw) * (wide * 0.5 + t), y = pos.getY() + h - t * t * droop, z = cz + Math.sin(yaw) * (wide * 0.5 + t);
					BlockPos p = BlockPos.containing(x, y, z);
					if (t < len - 1.2) put(level, p, bark);
					if (t > len * 0.3) flatBall(level, r, x, y + 0.4, z, 1.1 + r.nextDouble() * 0.9, leaf);
				}
			}
		}
		for (int h = 0; h < 4; h++) flatBall(level, r, cx, pos.getY() + tall - 1 + h, cz, 1.9 - h * 0.45, leaf);
		if (giant) put(level, BlockPos.containing(cx, pos.getY() + tall + 1, cz), bark);
	}

	/** An old giant on its side, hollow enough to walk through, mossed on top. */
	private static void fallenRedwood(WorldGenLevel level, RandomSource r, BlockPos pos) {
		boolean alongX = r.nextBoolean();
		int half = 7 + r.nextInt(6);
		double rad = 2.3 + r.nextDouble() * 0.6;
		BlockState log = Blocks.MANGROVE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
		int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int s = -half; s <= half; s += half) {
			int f = floor(level, pos.getX() + (alongX ? s : 0), pos.getZ() + (alongX ? 0 : s));
			lo = Math.min(lo, f);
			hi = Math.max(hi, f);
		}
		if (hi - lo > 4) return;   // only where the ground is flat enough to lie on
		double y0 = (lo + hi) / 2.0 + rad - 1;
		for (int s = -half; s <= half; s++) {
			int rot = half - Math.abs(s) < 3 ? 3 : 14;   // the ends have rotted more
			for (int a = -3; a <= 3; a++) {
				for (int h = -3; h <= 3; h++) {
					double d = Math.hypot(a, h);
					BlockPos p = BlockPos.containing(pos.getX() + (alongX ? s : a), y0 + h, pos.getZ() + (alongX ? a : s));
					if (d > rad) continue;
					if (d < rad - 1.1) {
						if (!level.getBlockState(p).isAir() && h > -rad + 1) force(level, p, Blocks.AIR.defaultBlockState());
					} else if (r.nextInt(rot) != 0) {
						put(level, p, log);
						if (h > 1 && r.nextInt(3) != 0) put(level, p.above(), (r.nextInt(6) == 0 ? Blocks.FERN : Blocks.MOSS_CARPET).defaultBlockState());
					}
				}
			}
		}
	}

	/** Six-sided basalt columns of different heights pressed together, on land or standing out of the surf. */
	private static void basaltStack(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double wide = 2.5 + r.nextDouble() * 4, peak = 4 + r.nextDouble() * 11;
		int reach = (int) Math.ceil(wide);
		long salt = r.nextLong();
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double d = Math.hypot(x, z);
				if (d > wide) continue;
				int bx = pos.getX() + x, bz = pos.getZ() + z, f = floor(level, bx, bz);
				int cell = Math.floorDiv(bx + Math.floorMod(Math.floorDiv(bz, 2), 2), 2) * 31 + Math.floorDiv(bz, 2);   // 2x2 columns, every other row shifted
				double own = new java.util.Random(salt ^ cell * 0x9E3779B9L).nextDouble();
				int top = (int) (pos.getY() + peak * (1 - Math.pow(d / wide, 1.6)) * (0.55 + own * 0.6));
				BlockState col = (own > 0.8 ? Blocks.SMOOTH_BASALT : own < 0.12 ? Blocks.POLISHED_BASALT : Blocks.BASALT).defaultBlockState();
				for (int y = f - 2; y <= top; y++) put(level, new BlockPos(bx, y, bz), col);
			}
		}
	}

	/** A bending stalk under a wide glowing cap with lit vines hanging from its rim. */
	private static void glowCap(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int tall = 5 + r.nextInt(9);
		double bend = r.nextDouble() * 0.05, yaw = r.nextDouble() * Math.PI * 2, wide = 2 + tall * 0.16 + r.nextDouble();
		for (int h = -2; h < tall; h++) {
			double up = Math.max(0, h);
			BlockPos p = BlockPos.containing(pos.getX() + 0.5 + Math.cos(yaw) * bend * up * up, pos.getY() + h, pos.getZ() + 0.5 + Math.sin(yaw) * bend * up * up);
			put(level, p, Blocks.MUSHROOM_STEM.defaultBlockState());
			if (h <= 0 && tall > 8) for (Direction d : Direction.Plane.HORIZONTAL) put(level, p.relative(d), Blocks.MUSHROOM_STEM.defaultBlockState());
		}
		double cx = pos.getX() + 0.5 + Math.cos(yaw) * bend * tall * tall, cz = pos.getZ() + 0.5 + Math.sin(yaw) * bend * tall * tall;
		int cy = pos.getY() + tall, reach = (int) Math.ceil(wide), high = 2 + (int) (wide * 0.3);
		Block glow = r.nextInt(4) == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.VERDANT_FROGLIGHT;
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double d = Math.hypot(x, z) / wide;
				if (d > 1) continue;
				int top = (int) Math.round(high * Math.sqrt(1 - d * d)) - 1;
				for (int h = -1; h <= top; h++) {
					if (h < top - 1 && d < 0.75) continue;   // hollow: the gills show from below
					if (h == -1 && d < 0.72) continue;
					put(level, BlockPos.containing(cx + x, cy + h, cz + z), (h == top && r.nextInt(30) == 0 ? glow : Blocks.WARPED_WART_BLOCK).defaultBlockState());
				}
				if (d < 0.5 && r.nextInt(3) != 0) put(level, BlockPos.containing(cx + x, cy + Math.max(0, top - 2), cz + z), glow.defaultBlockState());
				if (d > 0.75 && r.nextInt(3) == 0) {
					int drop = 1 + r.nextInt(Math.max(1, tall / 2));
					for (int k = 0; k < drop; k++) {
						BlockPos p = BlockPos.containing(cx + x, cy - 2 - k, cz + z);
						if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isAir()) break;
						BlockState vine = (k == drop - 1 ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT).defaultBlockState().setValue(BlockStateProperties.BERRIES, r.nextBoolean());
						set(level, p, k == drop - 1 ? vine.setValue(BlockStateProperties.AGE_25, 25) : vine);
					}
				}
			}
		}
	}

	/** Leaning six-sided shards of lantern light bursting out of broken calcite. */
	private static void crystalCluster(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin rubble = mix(Blocks.CALCITE, Blocks.CALCITE, Blocks.DIORITE, Blocks.TUFF);
		Skin crystal = (rr, up) -> WorldBlocks.LANTERN_CRYSTAL.defaultBlockState();
		boolean great = r.nextInt(6) == 0;
		flatBall(level, r, pos.getX(), pos.getY() - 0.6, pos.getZ(), great ? 5 : 3, rubble);
		int shards = 2 + r.nextInt(great ? 4 : 3);
		double turn = r.nextDouble() * 6;
		for (int i = 0; i < shards; i++) {
			double yaw = turn + i * Math.PI * 2 / shards + r.nextDouble() * 0.5, lean = i == 0 ? r.nextDouble() * 0.2 : 0.35 + r.nextDouble() * 0.5;
			double len = (i == 0 ? 9 : 5) + r.nextDouble() * (great ? 9 : 4), rad = (i == 0 ? 2.0 : 1.35) + (great ? 0.8 : 0);
			double ux = Math.cos(yaw) * Math.sin(lean), uy = Math.cos(lean), uz = Math.sin(yaw) * Math.sin(lean);
			for (double t = -2; t <= len; t += 0.45) {
				double point = Math.min(1, (len - t) / (rad * 2.2));   // straight sides, then a sharp tip
				ball(level, r, pos.getX() + ux * t, pos.getY() + uy * t, pos.getZ() + uz * t, Math.max(0.6, rad * point), crystal, 0);
			}
		}
		scatter(level, r, pos, 6, 10, WorldBlocks.CRYSTAL_BUD);
	}

	/** A glacier-dropped rock, lichened and half buried. */
	private static void boulder(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin rock = r.nextInt(3) == 0 ? mix(Blocks.GRANITE, Blocks.GRANITE, Blocks.STONE)
				: mix(Blocks.ANDESITE, Blocks.STONE, Blocks.ANDESITE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLESTONE);
		int lumps = 2 + r.nextInt(3);
		double size = 1.1 + r.nextDouble() * 1.5;
		for (int i = 0; i < lumps; i++) {
			ball(level, r, pos.getX() + r.nextGaussian() * size * 0.6, pos.getY() - 0.4 + r.nextDouble() * size * 0.6, pos.getZ() + r.nextGaussian() * size * 0.6, size * (0.7 + r.nextDouble() * 0.5), rock, 0);
		}
	}

	// ---- Shapes and placing

	private static void disc(WorldGenLevel level, RandomSource r, double cx, double y, double cz, double rad, double turn, Skin skin, double up) {
		int reach = (int) Math.ceil(rad * 1.3);
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double edge = rad * (1 + 0.22 * Math.sin(Math.atan2(z, x) * 3 + turn));   // never a clean circle
				if (Math.hypot(x, z) <= edge) put(level, new BlockPos((int) Math.round(cx) + x, (int) Math.floor(y), (int) Math.round(cz) + z), skin.at(r, up));
			}
		}
	}

	private static void ball(WorldGenLevel level, RandomSource r, double cx, double cy, double cz, double rad, Skin skin, double up) {
		int reach = (int) Math.ceil(rad);
		BlockPos c = BlockPos.containing(cx + 0.5, cy + 0.5, cz + 0.5);
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-reach, -reach, -reach), c.offset(reach, reach, reach))) {
			double x = p.getX() - cx, y = p.getY() - cy, z = p.getZ() - cz;
			if (x * x + y * y + z * z <= rad * rad) put(level, p.immutable(), skin.at(r, up));
		}
	}

	private static void flatBall(WorldGenLevel level, RandomSource r, double cx, double cy, double cz, double rad, Skin skin) {
		int reach = (int) Math.ceil(rad);
		BlockPos c = BlockPos.containing(cx, cy, cz);
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-reach, -1, -reach), c.offset(reach, 1, reach))) {
			double x = p.getX() + 0.5 - cx, y = (p.getY() + 0.5 - cy) * 1.9, z = p.getZ() + 0.5 - cz, d = x * x + y * y + z * z;
			if (d <= rad * rad && (d < rad * rad * 0.6 || r.nextInt(4) != 0)) put(level, p.immutable(), skin.at(r, 0));
		}
	}

	private static void polyps(WorldGenLevel level, RandomSource r, BlockPos pos, int reach, int count) {
		scatter(level, r, pos, reach, count, WorldBlocks.GLOW_POLYP);
	}

	/** Small growths on whatever solid top is there, near {@code pos} in height too. */
	private static void scatter(WorldGenLevel level, RandomSource r, BlockPos pos, int reach, int count, Block block) {
		for (int i = 0; i < count; i++) {
			int x = pos.getX() + (int) Math.round(r.nextGaussian() * reach / 2.5), z = pos.getZ() + (int) Math.round(r.nextGaussian() * reach / 2.5);
			if (Math.abs(x - pos.getX()) > 15 || Math.abs(z - pos.getZ()) > 15) continue;
			BlockPos p = new BlockPos(x, floor(level, x, z), z);
			if (block.defaultBlockState().canSurvive(level, p)) put(level, p, block.defaultBlockState());
		}
	}

	private static BlockState bone(Direction.Axis axis) {
		return Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
	}

	/** The first free height over the ground (the sea floor under water). */
	private static int floor(WorldGenLevel level, int x, int z) {
		return level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
	}

	/** Fills air, water, plants and leaves; leaves the ground and anything built alone. */
	private static void put(WorldGenLevel level, BlockPos p, BlockState s) {
		if (level.isOutsideBuildHeight(p)) return;
		BlockState old = level.getBlockState(p);
		if (!old.isAir() && !old.canBeReplaced() && !(old.is(BlockTags.LEAVES) && !s.is(BlockTags.LEAVES))) return;
		force(level, p, s);
	}

	private static void force(WorldGenLevel level, BlockPos p, BlockState s) {
		if (s.hasProperty(BlockStateProperties.WATERLOGGED) && level.getFluidState(p).is(Fluids.WATER)) s = s.setValue(BlockStateProperties.WATERLOGGED, true);
		set(level, p, s);
	}

	private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
		level.setBlock(p, s, Block.UPDATE_CLIENTS);
	}
}
