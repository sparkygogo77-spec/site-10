package com.sparky.lanternring.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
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
		// BIOMETEN (15 Dec): what each place was missing at the feet, at eye height and on the horizon.
		ERRATIC, REDWOOD_STUMP, SPONGE_REEF, GLASS_SPONGE, CAUSEWAY, DRIFTWOOD, BAOBAB, TERMITE_MOUND, KOPJE, BRINE_POOL,
		// BONEYARD (16 Dec): the six new places.
		BONE_ARCH, BONE_LITTER, SALT_PILLAR, SALT_POOL, SULFUR_SPRING, CHARRED_TREE, EMBER_VENT, PETRIFIED_TRUNK, PETRIFIED_LOG, CENOTE, KARST_TOWER;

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
			case REDWOOD -> redwood(level, r, pos, 74 + r.nextInt(38), 2.3 + r.nextDouble() * 1.2);
			case YOUNG_REDWOOD -> redwood(level, r, pos, 18 + r.nextInt(15), 0.55 + r.nextDouble() * 0.3);
			case FALLEN_REDWOOD -> fallenRedwood(level, r, pos);
			case BASALT_STACK -> basaltStack(level, r, pos);
			case GLOW_CAP -> glowCap(level, r, pos);
			case CRYSTAL_CLUSTER -> crystalCluster(level, r, pos);
			case BOULDER -> boulder(level, r, pos);
			case ERRATIC -> erratic(level, r, pos);
			case REDWOOD_STUMP -> redwoodStump(level, r, pos);
			case SPONGE_REEF -> spongeReef(level, r, pos);
			case GLASS_SPONGE -> glassSponge(level, r, pos);
			case CAUSEWAY -> causeway(level, r, pos);
			case DRIFTWOOD -> driftwood(level, r, pos);
			case BAOBAB -> baobab(level, r, pos);
			case TERMITE_MOUND -> termiteMound(level, r, pos);
			case KOPJE -> kopje(level, r, pos);
			case BRINE_POOL -> brinePool(level, r, pos);
			case BONE_ARCH -> boneArch(level, r, pos);
			case BONE_LITTER -> boneLitter(level, r, pos);
			case SALT_PILLAR -> saltPillar(level, r, pos);
			case SALT_POOL -> saltPool(level, r, pos);
			case SULFUR_SPRING -> sulfurSpring(level, r, pos);
			case CHARRED_TREE -> charredTree(level, r, pos);
			case EMBER_VENT -> emberVent(level, r, pos);
			case PETRIFIED_TRUNK -> petrifiedTrunk(level, r, pos);
			case PETRIFIED_LOG -> petrifiedLog(level, r, pos);
			case CENOTE -> cenote(level, r, pos);
			case KARST_TOWER -> karstTower(level, r, pos);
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

	// ---- The land

	/**
	 * BIOMETEN2 (16 Dec, J's note 45): a coast redwood as it really grows. A fluted, buttressed foot that can hold a fire
	 * hollow and carry vines; a trunk that runs straight and bare for half its height with only dead stubs on it; then real
	 * limbs, thick where they leave the trunk, that rise, fork and droop, carrying flat sprays of needles; an old giant often
	 * splits near the top into two or three leaders. Giants keep 12 blocks between trunks and young ones 6, so the floor stays
	 * open under a closed roof.
	 */
	private static void redwood(WorldGenLevel level, RandomSource r, BlockPos pos, int tall, double wide) {
		BlockState below = level.getBlockState(pos.below());
		if (!below.is(BlockTags.DIRT) && !below.is(Blocks.GRASS_BLOCK) && !below.is(Blocks.PODZOL) && !below.is(Blocks.COARSE_DIRT)
				&& !below.is(Blocks.MOSS_BLOCK)) return;
		boolean giant = wide > 1.5;
		tall = Math.min(tall, 300 - pos.getY());
		if (tall < (giant ? 50 : 12)) return;
		if (crowded(level, pos, giant ? 12 : 6, giant ? 14 : 4)) return;
		BlockState bark = WorldBlocks.REDWOOD_WOOD.defaultBlockState(), heart = WorldBlocks.REDWOOD_LOG.defaultBlockState();
		double turn = r.nextDouble() * 6, swayA = r.nextDouble() * 6, swayX = (r.nextDouble() - 0.5) * 1.6, swayZ = (r.nextDouble() - 0.5) * 1.6;
		double[] tx = new double[tall + 1], tz = new double[tall + 1], tr = new double[tall + 1];
		for (int h = 0; h <= tall; h++) {
			double up = h / (double) tall;
			tx[h] = pos.getX() + 0.5 + swayX * Math.sin(up * 2.4 + swayA) * up;   // a slow bend, never a zigzag
			tz[h] = pos.getZ() + 0.5 + swayZ * Math.sin(up * 2.1 + swayA) * up;
			tr[h] = 0.45 + (wide - 0.45) * Math.pow(1 - up, 1.15);
		}
		boolean hollow = giant && r.nextInt(3) == 0;
		double hollowYaw = r.nextDouble() * Math.PI * 2;
		int hollowTall = 5 + r.nextInt(6), reach = (int) Math.ceil(wide + 3);
		for (int h = -5; h <= tall; h++) {
			int k = Math.max(0, h);
			for (int ox = -reach; ox <= reach; ox++) {
				for (int oz = -reach; oz <= reach; oz++) {
					int bx = (int) Math.floor(tx[k]) + ox, bz = (int) Math.floor(tz[k]) + oz;
					double dx = bx + 0.5 - tx[k], dz = bz + 0.5 - tz[k], d = Math.hypot(dx, dz), ang = Math.atan2(dz, dx);
					double ridge = Math.cos(ang * 5 + turn + k * 0.02);
					double flare = giant ? Math.exp(-k / 3.6) * (1.3 + 1.1 * ridge) : 0;
					double flute = giant && k < tall * 0.45 ? 0.28 * ridge : 0;   // the deep vertical grooves of an old trunk
					double rad = tr[k] + flare + flute;
					if (d > rad) continue;
					BlockPos p = new BlockPos(bx, pos.getY() + h, bz);
					if (h < 0 && level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)) continue;
					if (hollow && h >= 0 && h < hollowTall && d > rad * 0.12 && Math.abs(Mth.wrapDegrees(Math.toDegrees(ang - hollowYaw))) < 28 * (1.15 - h / (double) hollowTall)) {
						if (d > rad * 0.4) continue;   // the fire hollow: a dark cave into the foot of the tree, lined with bark
						force(level, p, bark);
						continue;
					}
					put(level, p, h < 7 || h >= tall - 1 || d > rad - 1.0 ? bark : heart);
				}
			}
		}
		Skin leaf = (rr, up) -> Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 2);
		double crown = tall * (giant ? 0.47 + r.nextDouble() * 0.1 : 0.16);
		// Dead stubs below the crown: the limbs it shed as it grew out of the shade.
		for (double h = tall * 0.18; giant && h < crown - 3; h += 3 + r.nextDouble() * 4) {
			if (r.nextBoolean()) continue;
			int k = (int) h;
			limb(level, r, tx[k], pos.getY() + h, tz[k], tr[k], r.nextDouble() * Math.PI * 2, 1.2 + r.nextDouble() * 2.2, -0.15, 0, bark, null, 1, false);
		}
		double yaw = r.nextDouble() * Math.PI * 2;
		for (double h = crown; h < tall - 2; h += giant ? 1.7 + r.nextDouble() * 1.8 : 0.9 + r.nextDouble()) {
			int k = (int) h;
			double up = (h - crown) / (tall - crown);
			int limbs = giant ? (r.nextInt(3) == 0 ? 2 : 1) : 2;
			for (int i = 0; i < limbs; i++) {
				yaw += 2.4 + (r.nextDouble() - 0.5) * 0.7;   // the golden turn: limbs spiral round the trunk, never in a stack
				double len = giant ? (3.5 + 7 * Math.pow(1 - up, 0.8)) * (0.8 + r.nextDouble() * 0.3) : (1.4 + 3.2 * (1 - up)) * (0.8 + r.nextDouble() * 0.4);
				double rise = giant ? 0.22 + r.nextDouble() * 0.25 : 0.12, droop = giant ? 0.035 + r.nextDouble() * 0.03 : 0.09;
				limb(level, r, tx[k], pos.getY() + h, tz[k], tr[k], yaw, len, rise, droop, bark, leaf, giant ? 0 : 1, giant && len > 6.5);
			}
		}
		crownTop(level, r, tx[tall], pos.getY() + tall, tz[tall], giant, leaf, bark);
		if (giant && r.nextInt(3) == 0) {   // an old giant whose top broke long ago: two or three new leaders from below the break
			int split = (int) (tall * (0.8 + r.nextDouble() * 0.06)), leaders = 2 + r.nextInt(2);
			double ly = r.nextDouble() * Math.PI * 2;
			for (int i = 0; i < leaders; i++, ly += Math.PI * 2 / leaders + r.nextDouble() * 0.5) {
				double lean = 0.12 + r.nextDouble() * 0.1, x = tx[split], z = tz[split];
				int len = 9 + r.nextInt(9);
				for (int s = 0; s <= len; s++) {
					x += Math.cos(ly) * lean * (s < 4 ? 2 : 1);
					z += Math.sin(ly) * lean * (s < 4 ? 2 : 1);
					double y = pos.getY() + split + s;
					put(level, BlockPos.containing(x, y, z), bark);
					if (s < len * 0.5) for (Direction d : Direction.Plane.HORIZONTAL) if (r.nextInt(3) == 0) put(level, BlockPos.containing(x, y, z).relative(d), bark);
					if (s > 3 && s % 2 == 0) limb(level, r, x, y, z, 0.5, r.nextDouble() * Math.PI * 2, 2 + r.nextDouble() * 2.5, 0.1, 0.08, bark, leaf, 1, false);
				}
				crownTop(level, r, x, pos.getY() + split + len + 1, z, false, leaf, bark);
			}
		}
		if (giant) trunkVines(level, r, pos, tx, tz, tr, wide);
	}

	/**
	 * One limb from the trunk's skin outwards: up a little, then over and down under its own weight. A thick one is two blocks
	 * deep where it leaves the trunk and forks twice; needles grow on its outer part as flat sprays.
	 */
	private static void limb(WorldGenLevel level, RandomSource r, double cx, double y0, double cz, double from, double yaw, double len,
			double rise, double droop, BlockState bark, Skin leaf, int depth, boolean thick) {
		double cos = Math.cos(yaw), sin = Math.sin(yaw);
		double fork1 = len * (0.45 + r.nextDouble() * 0.1), fork2 = len * (0.72 + r.nextDouble() * 0.1);
		boolean f1 = false, f2 = false;
		int step = 0;
		for (double t = 0; t <= len; t += 0.5, step++) {
			double x = cx + cos * (from + t), z = cz + sin * (from + t), y = y0 + rise * t - droop * t * t;
			BlockPos p = BlockPos.containing(x, y, z);
			if (t < len - 0.7) put(level, p, bark);
			if (thick && t < len * 0.4) put(level, p.below(), bark);
			if (leaf != null && t > len * 0.35 && step % 2 == 0) {
				double size = depth == 0 ? 1.6 + r.nextDouble() * 1.1 : 1.1 + r.nextDouble() * 0.6;
				flatBall(level, r, x, y + 0.6, z, size, leaf);
			}
			if (depth == 0 && !f1 && t >= fork1) {
				f1 = true;
				limb(level, r, x, y, z, 0, yaw + 0.6 + r.nextDouble() * 0.4, len * 0.38, rise * 0.6, droop * 1.5, bark, leaf, 1, false);
			}
			if (depth == 0 && !f2 && t >= fork2) {
				f2 = true;
				limb(level, r, x, y, z, 0, yaw - 0.6 - r.nextDouble() * 0.4, len * 0.3, rise * 0.6, droop * 1.5, bark, leaf, 1, false);
			}
		}
		if (leaf != null) flatBall(level, r, cx + cos * (from + len), y0 + rise * len - droop * len * len + 0.5, cz + sin * (from + len), depth == 0 ? 2.2 : 1.4, leaf);
	}

	/** The narrow spire at the very top. */
	private static void crownTop(WorldGenLevel level, RandomSource r, double x, double y, double z, boolean giant, Skin leaf, BlockState bark) {
		for (int h = -3; h < 4; h++) flatBall(level, r, x, y + h, z, (giant ? 2.6 : 1.9) - (h + 3) * 0.33, leaf);
		put(level, BlockPos.containing(x, y, z), bark);
		put(level, BlockPos.containing(x, y + 4, z), Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 4));
	}

	/** True when another redwood's trunk already stands within {@code room} blocks, looked for {@code above} blocks up (over the buttresses). */
	private static boolean crowded(WorldGenLevel level, BlockPos pos, int room, int above) {
		for (int lift : new int[] {above, above + 8}) {
			for (int x = -room; x <= room; x++) {
				for (int z = -room; z <= room; z++) {
					if (x * x + z * z > room * room) continue;
					BlockState s = level.getBlockState(pos.offset(x, lift, z));
					if (s.is(WorldBlocks.REDWOOD_WOOD) || s.is(WorldBlocks.REDWOOD_LOG)) return true;
				}
			}
		}
		return false;
	}

	/** A few strands of vine climbing the foot of a giant, jungle fashion, on the shady sides of the flutes. */
	private static void trunkVines(WorldGenLevel level, RandomSource r, BlockPos pos, double[] tx, double[] tz, double[] tr, double wide) {
		int strands = 2 + r.nextInt(4);
		for (int i = 0; i < strands; i++) {
			double yaw = r.nextDouble() * Math.PI * 2;
			Direction in = Math.abs(Math.cos(yaw)) > Math.abs(Math.sin(yaw)) ? (Math.cos(yaw) > 0 ? Direction.WEST : Direction.EAST)
					: (Math.sin(yaw) > 0 ? Direction.NORTH : Direction.SOUTH);
			int top = 8 + r.nextInt(22);
			for (int h = 1; h < top && h < tr.length; h++) {
				for (double out = tr[h] + 4; out > 0; out -= 1) {
					BlockPos p = BlockPos.containing(tx[h] + Math.cos(yaw) * out, pos.getY() + h, tz[h] + Math.sin(yaw) * out);
					BlockState wall = level.getBlockState(p.relative(in));
					if (!wall.is(WorldBlocks.REDWOOD_WOOD)) continue;
					if (level.getBlockState(p).isAir()) set(level, p, Blocks.VINE.defaultBlockState().setValue(side(in), true));
					break;
				}
			}
		}
	}

	private static net.minecraft.world.level.block.state.properties.BooleanProperty side(Direction d) {
		return switch (d) {
			case NORTH -> BlockStateProperties.NORTH;
			case SOUTH -> BlockStateProperties.SOUTH;
			case EAST -> BlockStateProperties.EAST;
			default -> BlockStateProperties.WEST;
		};
	}

	/** An old giant on its side, hollow enough to walk through, mossed on top. */
	private static void fallenRedwood(WorldGenLevel level, RandomSource r, BlockPos pos) {
		boolean alongX = r.nextBoolean();
		int half = 7 + r.nextInt(6);
		double rad = 2.3 + r.nextDouble() * 0.6;
		BlockState log = WorldBlocks.REDWOOD_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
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

	// ---- BIOMETEN: the new set pieces

	/** A house-sized rock the ice left behind: lichen, snow on its back, smaller stones calved off around it. */
	private static void erratic(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin rock = mix(Blocks.GRANITE, Blocks.ANDESITE, Blocks.ANDESITE, Blocks.STONE, Blocks.TUFF, Blocks.MOSSY_COBBLESTONE);
		double size = 3 + r.nextDouble() * 2.6;
		int lumps = 3 + r.nextInt(3);
		for (int i = 0; i < lumps; i++) {
			double s = size * (i == 0 ? 1 : 0.55 + r.nextDouble() * 0.35);
			ball(level, r, pos.getX() + r.nextGaussian() * size * 0.4, pos.getY() - size * 0.3 + r.nextDouble() * size * 0.5, pos.getZ() + r.nextGaussian() * size * 0.4, s, rock, 0);
		}
		int reach = (int) Math.ceil(size * 1.6);
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				BlockPos top = new BlockPos(pos.getX() + x, floor(level, pos.getX() + x, pos.getZ() + z), pos.getZ() + z);
				if (top.getY() < pos.getY() + 2 || !level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP)) continue;
				double roll = r.nextDouble();
				if (roll < 0.55) put(level, top, Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 1 + r.nextInt(3)));
				else if (roll < 0.75) put(level, top, Blocks.MOSS_CARPET.defaultBlockState());
			}
		}
		for (int i = 0; i < 3 + r.nextInt(4); i++) {
			double a = r.nextDouble() * Math.PI * 2, d = size + 1.5 + r.nextDouble() * 3;
			int x = (int) Math.round(pos.getX() + Math.cos(a) * d), z = (int) Math.round(pos.getZ() + Math.sin(a) * d);
			ball(level, r, x, floor(level, x, z) - 0.3, z, 0.7 + r.nextDouble() * 0.7, rock, 0);
		}
	}

	/** What is left of a giant: a hollow ring of bark, ferns growing inside, roots running off over the ground. */
	private static void redwoodStump(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double rad = 2 + r.nextDouble() * 1.4;
		int tall = 2 + r.nextInt(4);
		BlockState bark = WorldBlocks.REDWOOD_WOOD.defaultBlockState();
		int reach = (int) Math.ceil(rad) + 1;
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double d = Math.hypot(x, z);
				if (d > rad) continue;
				BlockPos foot = new BlockPos(pos.getX() + x, pos.getY(), pos.getZ() + z);
				if (d < rad - 1.1) {
					if (r.nextInt(3) == 0) put(level, foot, (r.nextInt(4) == 0 ? Blocks.BROWN_MUSHROOM : Blocks.FERN).defaultBlockState());
					continue;
				}
				int h = tall + (int) Math.round(Math.sin(Math.atan2(z, x) * 3 + rad) * 1.5);   // a torn, jagged rim
				for (int y = -2; y < Math.max(1, h); y++) put(level, foot.above(y), bark);
				if (r.nextInt(3) == 0) put(level, foot.above(Math.max(1, h)), Blocks.MOSS_CARPET.defaultBlockState());
			}
		}
		for (int i = 0; i < 4 + r.nextInt(3); i++) {
			double a = r.nextDouble() * Math.PI * 2, len = 3 + r.nextDouble() * 3;
			for (double t = rad - 0.5; t < rad + len; t += 0.7) {
				int x = (int) Math.round(pos.getX() + Math.cos(a) * t), z = (int) Math.round(pos.getZ() + Math.sin(a) * t);
				put(level, new BlockPos(x, floor(level, x, z), z), bark);
			}
		}
	}

	/** A low reef of sponge and coral rubble, lit by sea pickles: the twilight sea's own lamps. */
	private static void spongeReef(WorldGenLevel level, RandomSource r, BlockPos pos) {
		if (pos.getY() > SEA - 8) return;
		// Mostly grey dead coral and tuff, a touch of live blue and sponge yellow: loud colours read as a toy reef at this depth.
		Skin reef = mix(Blocks.DEAD_BRAIN_CORAL_BLOCK, Blocks.DEAD_TUBE_CORAL_BLOCK, Blocks.DEAD_BUBBLE_CORAL_BLOCK, Blocks.TUFF, Blocks.DEAD_HORN_CORAL_BLOCK,
				Blocks.DEAD_BRAIN_CORAL_BLOCK, Blocks.TUBE_CORAL_BLOCK, Blocks.WET_SPONGE, Blocks.TUFF, Blocks.DEAD_TUBE_CORAL_BLOCK);
		int lumps = 3 + r.nextInt(4);
		for (int i = 0; i < lumps; i++) {
			int x = pos.getX() + (int) Math.round(r.nextGaussian() * 3), z = pos.getZ() + (int) Math.round(r.nextGaussian() * 3);
			double s = 1.4 + r.nextDouble() * 1.8;
			ball(level, r, x, floor(level, x, z) - 0.5 + r.nextDouble() * s * 0.6, z, s, reef, 0);
		}
		lights(level, r, pos, 7, 22, true);
	}

	/** Pale glass sponges on the abyss floor: stalks that glow white in the dark. */
	private static void glassSponge(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int stalks = 3 + r.nextInt(5);
		for (int i = 0; i < stalks; i++) {
			int x = pos.getX() + r.nextInt(9) - 4, z = pos.getZ() + r.nextInt(9) - 4, y = floor(level, x, z);
			if (y > 20 || !level.getBlockState(new BlockPos(x, y, z)).is(Blocks.WATER)) continue;
			put(level, new BlockPos(x, y, z), Blocks.CALCITE.defaultBlockState());
			int tall = 2 + r.nextInt(5);
			for (int h = 1; h <= tall; h++) put(level, new BlockPos(x, y + h, z), Blocks.END_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		}
	}

	/** A brine lake on the sea floor: a mirror sunk in a rim of white crust, mussels (glowing pickles) all round it. */
	private static void brinePool(WorldGenLevel level, RandomSource r, BlockPos pos) {
		if (pos.getY() > 10) return;
		double rad = 3.5 + r.nextDouble() * 3.5;
		int reach = (int) Math.ceil(rad) + 2, y = pos.getY();
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double d = Math.hypot(x, z) / (rad * (1 + 0.18 * Math.sin(Math.atan2(z, x) * 3 + rad)));
				BlockPos p = new BlockPos(pos.getX() + x, y - 1, pos.getZ() + z);
				if (d < 1) {
					force(level, p, Blocks.STAINED_GLASS.blue().defaultBlockState());
					force(level, p.below(), Blocks.MUD.defaultBlockState());
					for (int up = 0; up < 3; up++) if (!level.getBlockState(p.above(up + 1)).is(Blocks.WATER)) force(level, p.above(up + 1), Blocks.WATER.defaultBlockState());
				} else if (d < 1.35) {
					force(level, p, Blocks.CALCITE.defaultBlockState());
					put(level, p.above(), r.nextInt(3) == 0 ? pickles(r) : Blocks.WATER.defaultBlockState());
				}
			}
		}
		scatter(level, r, pos, 12, 16, WorldBlocks.TUBE_WORMS);
	}

	/** Six-sided columns stepping down from the land into the sea, mossed where the spray does not reach. */
	private static void causeway(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double rad = 6 + r.nextDouble() * 6;
		double seaX = 0, seaZ = 0;
		int lowest = Integer.MAX_VALUE;
		for (int i = 0; i < 8; i++) {   // which way the sea is
			double a = i * Math.PI / 4;
			int f = floor(level, pos.getX() + (int) (Math.cos(a) * 12), pos.getZ() + (int) (Math.sin(a) * 12));
			if (f < lowest) {
				lowest = f;
				seaX = Math.cos(a);
				seaZ = Math.sin(a);
			}
		}
		if (lowest > SEA + 6) return;   // only near the water
		int reach = (int) Math.ceil(rad);
		long salt = r.nextLong();
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double edge = rad * (1 + 0.2 * Math.sin(Math.atan2(z, x) * 4 + rad));
				if (Math.hypot(x, z) > edge) continue;
				int bx = pos.getX() + x, bz = pos.getZ() + z, f = floor(level, bx, bz);
				int cell = Math.floorDiv(bx + Math.floorMod(Math.floorDiv(bz, 2), 2), 2) * 31 + Math.floorDiv(bz, 2);
				double own = new java.util.Random(salt ^ cell * 0x9E3779B9L).nextDouble();
				double t = (x * seaX + z * seaZ) / rad;   // -1 inland, 1 out at sea
				int top = (int) Math.round(SEA + 3 - t * 5 + own * 2.4);
				if (top < f - 1) continue;
				BlockState col = (own > 0.82 ? Blocks.SMOOTH_BASALT : own < 0.12 ? Blocks.POLISHED_BASALT : Blocks.BASALT).defaultBlockState();
				for (int y = f - 2; y <= top; y++) put(level, new BlockPos(bx, y, bz), col);
				BlockPos cap = new BlockPos(bx, top + 1, bz);
				if (top >= SEA && t < 0.2 && own > 0.55) put(level, cap, Blocks.MOSS_CARPET.defaultBlockState());
				else if (top < SEA - 1 && own > 0.7) put(level, cap, pickles(r));
			}
		}
	}

	/** Sea-bleached logs thrown up on the black sand. */
	private static void driftwood(WorldGenLevel level, RandomSource r, BlockPos pos) {
		boolean alongX = r.nextBoolean();
		Block wood = r.nextBoolean() ? Blocks.STRIPPED_BIRCH_LOG : Blocks.STRIPPED_OAK_LOG;
		BlockState log = wood.defaultBlockState().setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
		int len = 3 + r.nextInt(5);
		for (int s = 0; s < len; s++) {
			int x = pos.getX() + (alongX ? s : 0), z = pos.getZ() + (alongX ? 0 : s);
			put(level, new BlockPos(x, floor(level, x, z), z), log);
		}
		if (r.nextBoolean()) put(level, pos.offset(alongX ? 1 : -1, 1, alongX ? -1 : 1), Blocks.DEAD_BUSH.defaultBlockState());
	}

	/** A baobab: a bottle of a trunk, then a crown of short thick limbs with flat tufts of leaves on their ends. */
	private static void baobab(WorldGenLevel level, RandomSource r, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		if (!below.is(BlockTags.DIRT) && !below.is(Blocks.GRASS_BLOCK) && !below.is(Blocks.COARSE_DIRT) && !below.is(Blocks.RED_SAND)) return;
		int tall = 10 + r.nextInt(8);
		double base = 2.1 + r.nextDouble() * 1.3, cx = pos.getX() + 0.5, cz = pos.getZ() + 0.5, turn = r.nextDouble() * 6;
		BlockState bark = Blocks.PACKED_MUD.defaultBlockState(), ridge = Blocks.STRIPPED_JUNGLE_WOOD.defaultBlockState();
		int reach = (int) Math.ceil(base * 1.35) + 1;
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double d = Math.hypot(x, z), rib = Math.cos(Math.atan2(z, x) * 7 + turn);
				for (int h = tall; h >= -4; h--) {
					double up = Math.max(0, h) / (double) tall;
					double rad = base * (1 + 0.3 * Math.sin(Math.PI * Math.min(1, up * 1.15))) * (up > 0.85 ? 1 - (up - 0.85) * 3 : 1) + 0.15 * rib;
					if (d > rad) continue;
					BlockPos p = BlockPos.containing(cx + x, pos.getY() + h, cz + z);
					if (h < 0 && level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)) break;
					put(level, p, rib > 0.75 && d > rad - 1 ? ridge : bark);
				}
			}
		}
		BlockState limb = Blocks.JUNGLE_WOOD.defaultBlockState();
		Skin leaf = (rr, up) -> Blocks.ACACIA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		int limbs = 5 + r.nextInt(4);
		for (int i = 0; i < limbs; i++) {
			double yaw = turn + i * Math.PI * 2 / limbs + r.nextDouble() * 0.4, rise = 0.6 + r.nextDouble() * 0.6, len = 4 + r.nextDouble() * 3;
			double x = cx, y = pos.getY() + tall - 1, z = cz;
			for (double t = 0; t <= len; t += 0.6) {
				x = cx + Math.cos(yaw) * t;
				z = cz + Math.sin(yaw) * t;
				y = pos.getY() + tall - 1 + t * rise;
				put(level, BlockPos.containing(x, y, z), limb);
			}
			flatBall(level, r, x, y + 0.6, z, 1.5 + r.nextDouble() * 0.9, leaf);
		}
	}

	/** A termite tower: a lumpy red spire with smaller ones leaning on it. */
	private static void termiteMound(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin clay = mix(Blocks.DYED_TERRACOTTA.red(), Blocks.DYED_TERRACOTTA.red(), Blocks.TERRACOTTA, Blocks.COARSE_DIRT, Blocks.DYED_TERRACOTTA.brown());
		int spires = 1 + r.nextInt(3);
		for (int i = 0; i < spires; i++) {
			double x = pos.getX() + (i == 0 ? 0 : r.nextGaussian() * 1.4), z = pos.getZ() + (i == 0 ? 0 : r.nextGaussian() * 1.4);
			int tall = (i == 0 ? 5 : 2) + r.nextInt(i == 0 ? 5 : 3);
			for (int h = -1; h <= tall; h++) {
				double up = Math.max(0, h) / (double) tall;
				disc(level, r, x + Math.sin(h * 0.7) * 0.3, pos.getY() + h, z, 1.7 * (1 - up) + 0.45, h, clay, up);
			}
		}
	}

	/** A heap of round granite boulders, the kind lions sleep on. */
	private static void kopje(WorldGenLevel level, RandomSource r, BlockPos pos) {
		Skin rock = mix(Blocks.GRANITE, Blocks.GRANITE, Blocks.GRANITE, Blocks.POLISHED_GRANITE, Blocks.STONE);
		int stones = 3 + r.nextInt(4);
		for (int i = 0; i < stones; i++) {
			double s = 1.6 + r.nextDouble() * 1.6, a = r.nextDouble() * Math.PI * 2, out = i < 3 ? 2.5 : 0.8;
			double x = pos.getX() + Math.cos(a) * out, z = pos.getZ() + Math.sin(a) * out;
			ball(level, r, x, pos.getY() - 0.5 + (i < 3 ? 0 : s + 1), z, s, rock, 0);
		}
		scatter(level, r, pos, 9, 12, Blocks.SHORT_DRY_GRASS);
	}

	// ---- BONEYARD (16 Dec): the six new places' set pieces

	/** Boneyard plains: one huge rib or tusk standing out of the grass in an arch, the rest of its beast long gone under. */
	private static void boneArch(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double yaw = r.nextDouble() * Math.PI, half = 4 + r.nextDouble() * 4.5, tall = 6 + r.nextDouble() * 8, lean = (r.nextDouble() - 0.5) * 0.6;
		boolean tusk = r.nextInt(3) == 0;   // a tusk rises from one end only and curls
		double end = tusk ? Math.PI * (0.55 + r.nextDouble() * 0.2) : Math.PI;
		int base = floor(level, pos.getX(), pos.getZ());
		for (double a = 0; a <= end; a += 0.045) {
			double out = Math.cos(a) * half, up = Math.sin(a) * tall, side = Math.sin(a) * lean * tall;
			double thick = (tusk ? 1.7 - 1.3 * a / end : 1.15 + 0.35 * Math.abs(Math.cos(a)));
			double x = pos.getX() + 0.5 + out * Math.cos(yaw) - side * Math.sin(yaw), z = pos.getZ() + 0.5 + out * Math.sin(yaw) + side * Math.cos(yaw);
			Direction.Axis axis = Math.abs(Math.sin(a)) > 0.7 ? (Math.abs(Math.cos(yaw)) > 0.5 ? Direction.Axis.X : Direction.Axis.Z) : Direction.Axis.Y;
			ball(level, r, x, base - 2 + up, z, Math.max(0.6, thick), (rr, u) -> rr.nextInt(9) == 0 ? Blocks.CALCITE.defaultBlockState() : bone(axis), 0);
		}
		scatter(level, r, pos, 9, 6, Blocks.SKELETON_SKULL);
	}

	/** Boneyard plains: the pale grass is full of the small dead, half under the turf. */
	private static void boneLitter(WorldGenLevel level, RandomSource r, BlockPos pos) {
		for (int i = 0, n = 4 + r.nextInt(6); i < n; i++) {
			int x = pos.getX() + (int) Math.round(r.nextGaussian() * 4), z = pos.getZ() + (int) Math.round(r.nextGaussian() * 4);
			BlockPos p = new BlockPos(x, floor(level, x, z), z);
			if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
			int k = r.nextInt(10);
			if (k < 5) force(level, p.below(), bone(r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z));
			else if (k < 8) put(level, p, bone(r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z));
			else if (k < 9) put(level, p, Blocks.SKELETON_SKULL.defaultBlockState().setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, r.nextInt(16)));
			else put(level, p, Blocks.DEAD_BUSH.defaultBlockState());
		}
	}

	private static final Skin SALT = (r, up) -> switch (r.nextInt(7)) {
		case 0 -> Blocks.DIORITE.defaultBlockState();
		case 1, 2 -> Blocks.SMOOTH_QUARTZ.defaultBlockState();
		default -> Blocks.CALCITE.defaultBlockState();
	};

	/** Salt flats: a white pillar the wind cut, layered with ledges, standing out of the crust. */
	private static void saltPillar(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int tall = 5 + r.nextInt(12);
		double wide = 1.4 + r.nextDouble() * 2.2, turn = r.nextDouble() * 6, leanX = (r.nextDouble() - 0.5) * 0.25, leanZ = (r.nextDouble() - 0.5) * 0.25;
		for (int h = -3; h <= tall; h++) {
			double up = Math.max(0, h / (double) tall);
			double ledge = h % 4 == 0 ? 1.35 : 1 + 0.12 * Math.sin(h * 1.3 + turn);
			double rad = (wide * (1 - 0.45 * up) + (h == tall ? 0.6 : 0)) * ledge;   // a cap a little wider than the neck under it
			Skin band = h % 5 == 2 ? mix(Blocks.DIORITE, Blocks.SMOOTH_SANDSTONE) : SALT;
			disc(level, r, pos.getX() + leanX * h, pos.getY() + h, pos.getZ() + leanZ * h, rad, turn + h * 0.2, band, up);
		}
	}

	/** Salt flats: a still brine pan with a raised white rim. */
	private static void saltPool(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double rad = 3 + r.nextDouble() * 5, turn = r.nextDouble() * 6;
		int y = floor(level, pos.getX(), pos.getZ()) - 1;
		int reach = (int) Math.ceil(rad * 1.3) + 1;
		for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
			double edge = rad * (1 + 0.25 * Math.sin(Math.atan2(z, x) * 3 + turn)), d = Math.hypot(x, z);
			BlockPos top = new BlockPos(pos.getX() + x, y, pos.getZ() + z);
			if (d <= edge - 1) {
				force(level, top, Blocks.WATER.defaultBlockState());
				if (d < edge - 2.5) force(level, top.below(), Blocks.WATER.defaultBlockState());
				force(level, top.below(d < edge - 2.5 ? 2 : 1), r.nextInt(3) == 0 ? Blocks.CLAY.defaultBlockState() : Blocks.CALCITE.defaultBlockState());
			} else if (d <= edge + 0.4) {
				put(level, top.above(), r.nextInt(3) == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());
			}
		}
	}

	/**
	 * Sulfur springs: a terrace pool rimmed in yellow crust with spikes round it. At its heart potent sulfur sits under the
	 * water on magma (a geyser that goes up every so often) or, one time in four, on lava (one that never stops).
	 */
	private static void sulfurSpring(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double rad = 2.5 + r.nextDouble() * 3.5, turn = r.nextDouble() * 6;
		int y = floor(level, pos.getX(), pos.getZ());
		int reach = (int) Math.ceil(rad * 1.3) + 3;
		for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
			double edge = rad * (1 + 0.22 * Math.sin(Math.atan2(z, x) * 4 + turn)), d = Math.hypot(x, z);
			BlockPos top = new BlockPos(pos.getX() + x, y, pos.getZ() + z);
			if (d <= edge - 1) {
				force(level, top.below(), Blocks.WATER.defaultBlockState());
				force(level, top.below(2), Blocks.WATER.defaultBlockState());
				force(level, top.below(3), r.nextInt(3) == 0 ? Blocks.TUFF.defaultBlockState() : Blocks.SULFUR.defaultBlockState());
				force(level, top, Blocks.AIR.defaultBlockState());
			} else if (d <= edge + 0.6) {
				force(level, top.below(), Blocks.SULFUR.defaultBlockState());
				put(level, top, r.nextInt(3) == 0 ? Blocks.SULFUR_SLAB.defaultBlockState() : Blocks.SULFUR.defaultBlockState());
			} else if (d <= edge + 3 && r.nextInt(3) != 0) {
				force(level, top.below(), r.nextInt(4) == 0 ? Blocks.DYED_TERRACOTTA.yellow().defaultBlockState() : Blocks.SULFUR.defaultBlockState());
				if (r.nextInt(7) == 0) spike(level, top, 1 + r.nextInt(3));
			}
		}
		BlockPos heart = new BlockPos(pos.getX(), y - 3, pos.getZ());
		force(level, heart, Blocks.POTENT_SULFUR.defaultBlockState());
		force(level, heart.below(), r.nextInt(4) == 0 ? Blocks.LAVA.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState());
		force(level, heart.below(2), Blocks.TUFF.defaultBlockState());
		// The block only reads the water over it when something next to it changes: tell it now, so it is wet from the start.
		BlockState sulfur = level.getBlockState(heart);
		set(level, heart, sulfur.updateShape(level, level, heart, Direction.UP, heart.above(), level.getBlockState(heart.above()), r));
	}

	/** A sulfur spike pointing up, {@code tall} blocks: base, middle, frustum, tip. */
	private static void spike(WorldGenLevel level, BlockPos at, int tall) {
		for (int i = 0; i < tall; i++) {
			var thick = i == tall - 1 ? net.minecraft.world.level.block.state.properties.SpeleothemThickness.TIP
					: i == tall - 2 ? net.minecraft.world.level.block.state.properties.SpeleothemThickness.FRUSTUM
					: i == 0 ? net.minecraft.world.level.block.state.properties.SpeleothemThickness.BASE : net.minecraft.world.level.block.state.properties.SpeleothemThickness.MIDDLE;
			put(level, at.above(i), Blocks.SULFUR_SPIKE.defaultBlockState().setValue(BlockStateProperties.SPELEOTHEM_THICKNESS, thick)
					.setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.UP));
		}
	}

	/** Ashen barrens: a tree that burned standing. Black, split, bare, its last limbs clawing up. */
	private static void charredTree(WorldGenLevel level, RandomSource r, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		if (below.isAir() || !below.getFluidState().isEmpty()) return;
		int tall = 6 + r.nextInt(9);
		double lean = r.nextDouble() * 6, tilt = r.nextDouble() * 0.18;
		Skin coal = (rr, up) -> switch (rr.nextInt(6)) {
			case 0 -> Blocks.COAL_BLOCK.defaultBlockState();
			case 1 -> Blocks.BASALT.defaultBlockState();
			default -> Blocks.BLACKSTONE.defaultBlockState();
		};
		double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
		for (int h = -1; h <= tall; h++) {
			double up = Math.max(0, h) / (double) tall;
			double rad = h < 1 ? 1.4 : 0.9 - 0.5 * up;
			x += Math.cos(lean) * tilt;
			z += Math.sin(lean) * tilt;
			if (rad >= 0.8) disc(level, r, x, pos.getY() + h, z, rad, h, coal, up);
			else put(level, BlockPos.containing(x, pos.getY() + h, z), coal.at(r, up));
		}
		int limbs = 2 + r.nextInt(4);
		for (int i = 0; i < limbs; i++) {
			double yaw = r.nextDouble() * Math.PI * 2, len = 2 + r.nextDouble() * 4, rise = 0.5 + r.nextDouble() * 0.9;
			double y0 = pos.getY() + tall * (0.45 + r.nextDouble() * 0.5);
			for (double t = 0; t <= len; t += 0.5)
				put(level, BlockPos.containing(x + Math.cos(yaw) * t, y0 + t * rise, z + Math.sin(yaw) * t), coal.at(r, 1));
		}
		if (r.nextInt(3) == 0) force(level, pos.below(), Blocks.MAGMA_BLOCK.defaultBlockState());   // the roots still smoulder
	}

	/** Ashen barrens: a split in the ground with embers at the bottom and smoke climbing out of it. */
	private static void emberVent(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double yaw = r.nextDouble() * Math.PI;
		int len = 5 + r.nextInt(8);
		for (int i = -len / 2; i <= len / 2; i++) {
			double wob = Math.sin(i * 0.7 + yaw * 3) * 1.2;
			int x = (int) Math.round(pos.getX() + Math.cos(yaw) * i - Math.sin(yaw) * wob), z = (int) Math.round(pos.getZ() + Math.sin(yaw) * i + Math.cos(yaw) * wob);
			int y = floor(level, x, z), deep = 2 + (int) (2 * (1 - Math.abs(i) / (len / 2.0 + 1)));
			BlockPos top = new BlockPos(x, y, z);
			for (int d = 1; d < deep; d++) force(level, top.below(d), Blocks.AIR.defaultBlockState());
			force(level, top.below(deep), Blocks.MAGMA_BLOCK.defaultBlockState());
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos edge = top.below().relative(side);
				if (!level.getBlockState(edge).isAir() && r.nextBoolean()) force(level, edge, r.nextBoolean() ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.BASALT.defaultBlockState());
			}
			if (i == 0) {   // the vent proper: hay keeps the smoke going high
				force(level, top.below(deep), Blocks.HAY_BLOCK.defaultBlockState());
				force(level, top.below(deep - 1), Blocks.CAMPFIRE.defaultBlockState());
			}
		}
	}

	private static final Skin STONE_WOOD = (r, up) -> switch (r.nextInt(9)) {
		case 0, 1 -> Blocks.TUFF.defaultBlockState();
		case 2 -> Blocks.DRIPSTONE_BLOCK.defaultBlockState();
		case 3 -> Blocks.ANDESITE.defaultBlockState();
		default -> Blocks.GRANITE.defaultBlockState();
	};

	/** Petrified forest: a trunk that turned to stone where it stood, rings of colour up it, broken off at the top. */
	private static void petrifiedTrunk(WorldGenLevel level, RandomSource r, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		if (below.isAir() || !below.getFluidState().isEmpty()) return;
		int tall = 6 + r.nextInt(14);
		double wide = 1.3 + r.nextDouble() * 1.6, turn = r.nextDouble() * 6;
		for (int h = -3; h <= tall; h++) {
			double up = Math.max(0, h) / (double) tall;
			double flare = h < 2 ? 1.6 - 0.3 * Math.max(0, h) : 1;   // roots spread at the foot
			double jag = h > tall - 3 ? Math.max(0.2, 1 - (h - tall + 3) * 0.3 + 0.2 * Math.sin(turn + h)) : 1;   // snapped top
			Skin band = h % 3 == 0 ? mix(Blocks.CALCITE, Blocks.DIORITE) : h % 5 == 1 ? mix(Blocks.MUD_BRICKS, Blocks.PACKED_MUD) : STONE_WOOD;
			disc(level, r, pos.getX(), pos.getY() + h, pos.getZ(), wide * flare * jag * (1 - 0.15 * up), turn, band, up);
		}
		for (int i = 0, n = r.nextInt(3); i < n; i++) {   // stubs of limbs
			double yaw = r.nextDouble() * Math.PI * 2, y0 = pos.getY() + tall * (0.4 + r.nextDouble() * 0.4);
			for (double t = wide; t <= wide + 2 + r.nextDouble() * 2; t += 0.5)
				put(level, BlockPos.containing(pos.getX() + 0.5 + Math.cos(yaw) * t, y0 + t * 0.5, pos.getZ() + 0.5 + Math.sin(yaw) * t), STONE_WOOD.at(r, 1));
		}
	}

	/** Petrified forest: a fallen stone trunk broken into lengths, its ringed ends showing. */
	private static void petrifiedLog(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double yaw = r.nextDouble() * Math.PI * 2, rad = 1 + r.nextDouble() * 0.9;
		int len = 9 + r.nextInt(13);
		for (int i = -len / 2; i <= len / 2; i++) {
			if ((i + len) % 6 == 0) continue;   // breaks between the lengths
			double x = pos.getX() + 0.5 + Math.cos(yaw) * i, z = pos.getZ() + 0.5 + Math.sin(yaw) * i;
			int y = floor(level, (int) Math.floor(x), (int) Math.floor(z));
			boolean end = (i + len + 1) % 6 == 0 || (i + len - 1) % 6 == 0;
			ball(level, r, x, y - 0.4 + rad * 0.6, z, rad, end ? (rr, u) -> rr.nextInt(3) == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.GRANITE.defaultBlockState() : STONE_WOOD, 0);
		}
	}

	private static final Skin LIMESTONE = (r, up) -> switch (r.nextInt(8)) {
		case 0 -> Blocks.DIORITE.defaultBlockState();
		case 1 -> Blocks.MOSSY_COBBLESTONE.defaultBlockState();
		case 2 -> Blocks.TUFF.defaultBlockState();
		default -> Blocks.CALCITE.defaultBlockState();
	};

	/**
	 * Cenote karst: the ground opens into a round shaft of pale stone, vines and roots hanging down it, clear water at the
	 * bottom. You can swim it or climb down the vines.
	 */
	private static void cenote(WorldGenLevel level, RandomSource r, BlockPos pos) {
		double rad = 3.5 + r.nextDouble() * 3.5, turn = r.nextDouble() * 6;
		int top = floor(level, pos.getX(), pos.getZ()), deep = 10 + r.nextInt(6), water = 4 + r.nextInt(3);
		int reach = (int) Math.ceil(rad * 1.25) + 2;
		for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
			double d = Math.hypot(x, z);
			for (int h = 2; h >= -deep - 2; h--) {
				double bell = rad * (h > -2 ? 0.85 : 1 + 0.15 * Math.sin(h * 0.4)) * (1 + 0.16 * Math.sin(Math.atan2(z, x) * 3 + turn));   // the shaft opens out below its lip
				BlockPos p = new BlockPos(pos.getX() + x, top + h, pos.getZ() + z);
				if (d <= bell && h >= -deep) {
					force(level, p, h < -deep + water ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
				} else if (d <= bell + 1.5 && h < 0 && h >= -deep - 2) {
					if (!level.getBlockState(p).isAir()) force(level, p, LIMESTONE.at(r, 0));
				}
			}
		}
		// Vines and roots down the inside, from the lip.
		for (int i = 0; i < 26; i++) {
			double a = r.nextDouble() * Math.PI * 2;
			for (int h = -1; h > -deep + water; h--) {
				double bell = rad * (h > -2 ? 0.85 : 1 + 0.15 * Math.sin(h * 0.4)) * (1 + 0.16 * Math.sin(a * 3 + turn));
				BlockPos p = BlockPos.containing(pos.getX() + 0.5 + Math.cos(a) * (bell - 0.6), top + h, pos.getZ() + 0.5 + Math.sin(a) * (bell - 0.6));
				if (!level.getBlockState(p).isAir()) break;
				Direction wall = Direction.getApproximateNearest(Math.cos(a), 0, Math.sin(a));
				if (!level.getBlockState(p.relative(wall)).isFaceSturdy(level, p.relative(wall), wall.getOpposite())) break;
				force(level, p, Blocks.VINE.defaultBlockState().setValue(side(wall), true));
				if (r.nextInt(deep) == 0) break;
			}
		}
	}

	/** Cenote karst: a pale stone tower the rain left behind, green on its shoulders. */
	private static void karstTower(WorldGenLevel level, RandomSource r, BlockPos pos) {
		int tall = 8 + r.nextInt(15);
		double wide = 2 + r.nextDouble() * 2.2, turn = r.nextDouble() * 6, ox = 0, oz = 0;
		for (int h = -3; h <= tall; h++) {
			double up = Math.max(0, h) / (double) tall;
			ox += (r.nextDouble() - 0.5) * 0.4;
			oz += (r.nextDouble() - 0.5) * 0.4;
			disc(level, r, pos.getX() + ox, pos.getY() + h, pos.getZ() + oz, wide * (1.15 - 0.5 * up) * (1 + 0.15 * Math.sin(h * 0.8 + turn)), turn + h * 0.3, LIMESTONE, up);
		}
		flatBall(level, r, pos.getX() + ox, pos.getY() + tall + 1, pos.getZ() + oz, wide * 0.9, (rr, u) -> rr.nextInt(4) == 0 ? Blocks.MOSS_BLOCK.defaultBlockState()
				: Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
	}

	private static BlockState pickles(RandomSource r) {
		return Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 1 + r.nextInt(4));
	}

	/** Sea pickles and coral fans on any top they can hold to. */
	private static void lights(WorldGenLevel level, RandomSource r, BlockPos pos, int reach, int count, boolean fans) {
		for (int i = 0; i < count; i++) {
			int x = pos.getX() + (int) Math.round(r.nextGaussian() * reach / 2.5), z = pos.getZ() + (int) Math.round(r.nextGaussian() * reach / 2.5);
			if (Math.abs(x - pos.getX()) > 15 || Math.abs(z - pos.getZ()) > 15) continue;
			BlockPos p = new BlockPos(x, floor(level, x, z), z);
			if (!level.getBlockState(p).is(Blocks.WATER) || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
			int pick = r.nextInt(fans ? 4 : 1);
			force(level, p, pick == 0 ? pickles(r) : (pick == 1 ? Blocks.TUBE_CORAL_FAN : pick == 2 ? Blocks.DEAD_BRAIN_CORAL_FAN : Blocks.DEAD_HORN_CORAL_FAN).defaultBlockState());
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
