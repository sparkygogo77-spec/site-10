package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.moon.MoonBlocks;
import com.sparky.lanternring.moon.MoonTerrain;
import com.sparky.lanternring.moon.MoonWorld;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The places of the moon. Like its ground they follow from the moon alone, so they stand in the same spots in every world:
 * fallen stars in the craters with bright rays, moonstone gardens and frozen lakes in the great old ones, the old lander
 * near the landing ground, lost probes, borer nests in the lava tubes, and ruins on the far side, where the earth is under
 * the horizon (south of z = {@link #FAR_SIDE}).
 */
public final class MoonPlaces {
	/** The earth has set by here. */
	public static final int FAR_SIDE = 2400;
	private static final int CELL = 512;

	public enum Kind {
		LANDER("the old lander", "Old lander", 26, 200), PROBE("a lost probe", "Lost probes", 10, 14), STAR("a fallen star", "Fallen stars", 12, 20),
		GARDEN("a moonstone garden", "Moonstone gardens", 110, 60), HOLLOW("an ice hollow", "Ice hollows", 110, 60), NEST("a borer's nest", "Borer nests", 16, 14),
		RUIN("ruins of the far side", "Ruins", 18, 20), TEMPLE("the temple of the seven lights", "Temple of the seven lights", 34, 34);

		/** In a sentence, and as a heading. */
		public final String name, title;
		/** How far its blocks reach, and how near one must come to have found it. */
		final int reach, near;

		Kind(String name, String title, int reach, int near) {
			this.name = name;
			this.title = title;
			this.reach = reach;
			this.near = near;
		}

		/** There is only one of these. */
		public boolean single() {
			return this == LANDER || this == TEMPLE;
		}
	}

	/** One place. y is the first free block over its middle. */
	public record Place(Kind kind, int x, int y, int z, int r, int seed) {
		public String id() {
			return kind.name().toLowerCase(java.util.Locale.ROOT) + " " + x + " " + z;
		}

		public BlockPos pos() {
			return new BlockPos(x, y, z);
		}

		public double far(double px, double pz) {
			return Math.hypot(px - x, pz - z);
		}

		boolean found(double px, double py, double pz) {
			double near = kind == Kind.GARDEN || kind == Kind.HOLLOW ? r * 0.75 : kind == Kind.STAR ? Math.max(18, r * 0.8) : kind == Kind.LANDER ? 22 : kind.near;
			return far(px, pz) < near && (kind != Kind.NEST || Math.abs(py - y) < 12);
		}
	}

	private static final Map<Long, List<Place>> CELLS = new ConcurrentHashMap<>();
	private static volatile Place lander, temple;

	private MoonPlaces() {
	}

	// ---- where they are ----

	private static double rnd(int x, int z, int salt) {
		return MoonTerrain.rnd(x, z, 7000 + salt);
	}

	private static int top(double x, double z) {
		return (int) Math.round(MoonTerrain.at(x, z).height) + 1;
	}

	/** Of {@code n} places picked in a square, the one with the flattest ground. */
	private static int[] flat(int x0, int z0, int wide, int deep, int n, int salt, double r) {
		int[] best = null;
		double least = 1e9;
		for (int i = 0; i < n; i++) {
			int x = x0 + (int) (rnd(x0 + i, z0, salt) * wide), z = z0 + (int) (rnd(x0, z0 + i, salt + 1) * deep);
			double low = 1e9, high = -1e9;
			for (int a = 0; a < 9; a++) {
				double d = a == 8 ? 0 : r, h = MoonTerrain.at(x + Math.cos(a * Math.PI / 4) * d, z + Math.sin(a * Math.PI / 4) * d).height;
				low = Math.min(low, h);
				high = Math.max(high, h);
			}
			if (high - low < least) {
				least = high - low;
				best = new int[] {x, z, (int) (least * 10)};
			}
		}
		return best;
	}

	/** The old lander: a short walk from the landing ground, on the side the earth hangs. */
	public static Place lander() {
		if (lander == null) {
			int[] at = flat(-110, -300, 220, 90, 70, 1, 13);
			lander = new Place(Kind.LANDER, at[0], top(at[0], at[1]), at[1], 13, 1);
		}
		return lander;
	}

	public static Place temple() {
		if (temple == null) {
			int[] at = flat(-350, FAR_SIDE + 150, 700, 420, 90, 3, 22);
			temple = new Place(Kind.TEMPLE, at[0], top(at[0], at[1]), at[1], 24, 3);
		}
		return temple;
	}

	private static List<Place> cell(int cx, int cz) {
		return CELLS.computeIfAbsent((long) cx << 32 | cz & 0xffffffffL, k -> make(cx, cz));
	}

	private static List<Place> make(int cx, int cz) {
		List<Place> out = new ArrayList<>();
		int x0 = cx * CELL, z0 = cz * CELL;
		for (Place p : List.of(lander(), temple())) if (Math.floorDiv(p.x, CELL) == cx && Math.floorDiv(p.z, CELL) == cz) out.add(p);
		for (int s = 2; s <= 4; s++) {
			for (double[] c : MoonTerrain.cratersIn(s, x0, z0, CELL)) {
				int x = (int) Math.round(c[0]), z = (int) Math.round(c[1]), seed = MoonTerrain.hash(x, z, 7100);
				double r = c[2], age = c[3], luck = rnd(x, z, 10 + s);
				if (Math.hypot(x, z) < 130 + r) continue;
				if (s == 2) {
					if (age > 0.55 && luck < 0.6) add(out, new Place(Kind.GARDEN, x, top(x, z), z, (int) r, seed));
					else if (age > 0.15 && age <= 0.55 && luck < 0.9) add(out, new Place(Kind.HOLLOW, x, top(x, z), z, (int) r, seed));
				} else if (s == 3 && r > 40 && age > 0.35 && luck < 0.5) {
					add(out, new Place(Kind.HOLLOW, x, top(x, z), z, (int) r, seed));
				} else if (age < (s == 3 ? 0.28 : 0.2)) {
					add(out, new Place(Kind.STAR, x, top(x, z), z, (int) r, seed));
				}
			}
		}
		if (rnd(cx, cz, 20) < 0.32) {
			int[] at = flat(x0 + 20, z0 + 20, CELL - 40, CELL - 40, 10, 21, 6);
			if (Math.hypot(at[0], at[1]) > 260) add(out, new Place(Kind.PROBE, at[0], top(at[0], at[1]), at[1], 6, MoonTerrain.hash(at[0], at[1], 7200)));
		}
		if (z0 >= FAR_SIDE - 100 && rnd(cx, cz, 30) < 0.55) {
			int[] at = flat(x0 + 30, z0 + 30, CELL - 60, CELL - 60, 16, 31, 12);
			Place p = new Place(Kind.RUIN, at[0], top(at[0], at[1]), at[1], 12, MoonTerrain.hash(at[0], at[1], 7300));
			if (at[2] < 60 && p.far(temple().x, temple().z) > 120) add(out, p);
		}
		// A nest: the widest stretch of lava tube in the cell.
		double widest = 7.4;
		double[] tube = null;
		int nx = 0, nz = 0;
		for (int i = 0; i < 260; i++) {
			int x = x0 + (int) (rnd(cx * 300 + i, cz, 40) * CELL), z = z0 + (int) (rnd(cx, cz * 300 + i, 41) * CELL);
			double[] t = MoonTerrain.tubeNear(x, z);
			if (t == null || t[4] < widest || t[0] > 30 || Math.hypot(x, z) < 190) continue;
			int mx = (int) Math.round(x + t[1] * t[0]), mz = (int) Math.round(z + t[2] * t[0]);
			double[] m = MoonTerrain.tubeNear(mx, mz);
			if (m == null || m[0] > 1.6 || m[4] < widest || MoonTerrain.at(mx, mz).skylight) continue;
			widest = m[4];
			tube = m;
			nx = mx;
			nz = mz;
		}
		if (tube != null && rnd(cx, cz, 42) < 0.75) {
			out.add(new Place(Kind.NEST, nx, (int) Math.floor(tube[3] - 5.5) + 1, nz, (int) tube[4], MoonTerrain.hash(nx, nz, 7400)));
		}
		return List.copyOf(out);
	}

	private static void add(List<Place> out, Place p) {
		for (Place o : out) {
			if (o.kind != Kind.NEST && o.far(p.x, p.z) < o.kind.near + p.kind.near && !(big(o) || big(p))) return;
		}
		for (Place o : List.of(lander(), temple())) if (o != p && o.far(p.x, p.z) < o.r + p.r + 12) return;
		out.add(p);
	}

	private static boolean big(Place p) {
		return p.kind == Kind.GARDEN || p.kind == Kind.HOLLOW;
	}

	/** Every place whose middle is within {@code range}, nearest first. */
	public static List<Place> near(double x, double z, double range) {
		List<Place> out = new ArrayList<>();
		for (int cx = Math.floorDiv((int) (x - range), CELL); cx <= Math.floorDiv((int) (x + range), CELL); cx++) {
			for (int cz = Math.floorDiv((int) (z - range), CELL); cz <= Math.floorDiv((int) (z + range), CELL); cz++) {
				for (Place p : cell(cx, cz)) if (p.far(x, z) <= range) out.add(p);
			}
		}
		out.sort(Comparator.comparingDouble(p -> p.far(x, z)));
		return out;
	}

	/** The nearest of one kind, looking further and further out. */
	public static Place nearest(Kind kind, double x, double z) {
		if (kind == Kind.LANDER) return lander();
		if (kind == Kind.TEMPLE) return temple();
		for (double range = 600; range <= 5000; range += 900) {
			for (Place p : near(x, z, range)) if (p.kind == kind) return p;
		}
		return null;
	}

	// ---- building them, chunk by chunk, as the ground is made ----

	private static BlockState v(String name) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState();
	}

	/** The blocks of one place that fall into one chunk. Every chunk runs the whole plan and keeps its own part. */
	private static final class Site {
		final ChunkAccess chunk;
		final int x0, z0;
		final Place p;
		final RandomSource random;
		private final Heightmap floor, surface;
		private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		private final Map<Long, Integer> tops = new HashMap<>();

		Site(ChunkAccess chunk, int x0, int z0, Place p) {
			this.chunk = chunk;
			this.x0 = x0;
			this.z0 = z0;
			this.p = p;
			random = RandomSource.createThreadLocalInstance(p.seed);
			floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
			surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		}

		boolean mine(int dx, int dz) {
			int x = p.x + dx - x0, z = p.z + dz - z0;
			return x >= 0 && x < 16 && z >= 0 && z < 16;
		}

		/** Places a block, from the middle of the place: dy 0 is the first free block there. */
		void put(int dx, int dy, int dz, BlockState s) {
			if (!mine(dx, dz)) return;
			at.set(p.x + dx, p.y + dy, p.z + dz);
			if (at.getY() <= MoonWorld.MIN_Y + 1 || at.getY() >= MoonWorld.MIN_Y + MoonWorld.HEIGHT) return;
			chunk.setBlockState(at, s);
			floor.update(at.getX() & 15, at.getY(), at.getZ() & 15, s);
			surface.update(at.getX() & 15, at.getY(), at.getZ() & 15, s);
		}

		void air(int dx, int dy, int dz) {
			put(dx, dy, dz, Blocks.AIR.defaultBlockState());
		}

		BlockState get(int dx, int dy, int dz) {
			return mine(dx, dz) ? chunk.getBlockState(at.set(p.x + dx, p.y + dy, p.z + dz)) : Blocks.AIR.defaultBlockState();
		}

		/** The first free height over the ground there, counted from the middle's. */
		int up(int dx, int dz) {
			return tops.computeIfAbsent((long) dx << 32 | dz & 0xffffffffL, k -> top(p.x + dx, p.z + dz)) - p.y;
		}

		/** On the ground there. */
		void set(int dx, int dz, BlockState s) {
			if (mine(dx, dz)) put(dx, up(dx, dz), dz, s);
		}

		/** In place of the ground there. */
		void pave(int dx, int dz, BlockState s) {
			if (mine(dx, dz)) put(dx, up(dx, dz) - 1, dz, s);
		}

		/** Clears what is over a level and fills what is under it. */
		void level(int dx, int dz, int dy, int high, BlockState fill) {
			if (!mine(dx, dz)) return;
			int up = up(dx, dz);
			for (int y = dy; y < Math.max(up, dy + high); y++) air(dx, y, dz);
			for (int y = Math.min(up, dy) - 1; y < dy; y++) put(dx, y, dz, fill);
		}

		void chest(int dx, int dy, int dz, Direction facing, String loot) {
			if (!mine(dx, dz)) return;
			BlockState s = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing);
			put(dx, dy, dz, s);
			BlockPos pos = new BlockPos(p.x + dx, p.y + dy, p.z + dz);
			if (((EntityBlock) Blocks.CHEST).newBlockEntity(pos, s) instanceof RandomizableContainerBlockEntity box) {
				box.setLootTable(loot(loot));
				box.setLootTableSeed(MoonTerrain.hash(pos.getX(), pos.getZ(), pos.getY()));
				chunk.setBlockEntity(box);
			}
		}

		double chance() {
			return random.nextDouble();
		}
	}

	static ResourceKey<net.minecraft.world.level.storage.loot.LootTable> loot(String name) {
		return ResourceKey.create(Registries.LOOT_TABLE, LanternRing.id("chests/" + name));
	}

	/** Called for every new chunk of the moon once its ground is there. */
	public static void build(ChunkAccess chunk, int x0, int z0) {
		for (Place p : near(x0 + 8, z0 + 8, 240)) {
			int reach = big(p) ? p.r : p.kind.reach;
			if (Math.abs(p.x - x0 - 8) > reach + 8 || Math.abs(p.z - z0 - 8) > reach + 8) continue;
			Site s = new Site(chunk, x0, z0, p);
			switch (p.kind) {
				case STAR -> star(s);
				case GARDEN -> garden(s);
				case HOLLOW -> hollow(s);
				case PROBE -> probe(s);
				case LANDER -> oldLander(s);
				case NEST -> nest(s);
				case RUIN -> ruin(s);
				case TEMPLE -> seven(s);
			}
		}
	}

	/** A lump of star metal, half sunk in ground it has melted to glass. */
	private static void star(Site s) {
		double b = Math.max(2.3, Math.min(4, s.p.r * 0.09));
		int wide = (int) Math.ceil(b * 3);
		BlockState dark = Blocks.BLACKSTONE.defaultBlockState(), glass = MoonGear.GLASS.defaultBlockState(), rock = MoonBlocks.SEA_ROCK.defaultBlockState();
		for (int x = -wide; x <= wide; x++) {
			for (int z = -wide; z <= wide; z++) {
				double d = Math.hypot(x, z) / b, c = s.chance();
				if (d < 3 && c < 1.25 - d * 0.4) s.pave(x, z, c < 0.16 ? glass : rock);
			}
		}
		for (int x = -4; x <= 4; x++) {
			for (int y = -4; y <= 4; y++) {
				for (int z = -4; z <= 4; z++) {
					double c = s.chance(), d = Math.sqrt(x * x + y * y * 1.2 + z * z) + c * 0.45;
					if (d < b + 0.2) s.put(x, y + (int) (b * 0.35), z, s.chance() < 0.5 ? MoonGear.STAR_ORE.defaultBlockState() : dark);
				}
			}
		}
		// Splinters thrown round it.
		for (int i = 0; i < 7; i++) {
			double a = s.chance() * Math.PI * 2, d = b * 1.6 + s.chance() * b * 2;
			s.set((int) (Math.cos(a) * d), (int) (Math.sin(a) * d), s.chance() < 0.4 ? MoonGear.STAR_ORE.defaultBlockState() : dark);
		}
	}

	/** Spires of moonstone round the peak of a great old crater. */
	private static void garden(Site s) {
		int n = 16 + s.p.r / 6;
		for (int i = 0; i < n; i++) {
			double a = s.chance() * Math.PI * 2, d = s.p.r * (0.1 + 0.42 * Math.sqrt(s.chance()));
			int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d), tall = 2 + (int) (s.chance() * s.chance() * 9);
			double lx = s.chance() * 0.7 - 0.35, lz = s.chance() * 0.7 - 0.35, thick = 0.6 + tall * 0.17;
			if (Math.abs(s.p.x + x - s.x0 - 8) > 18 || Math.abs(s.p.z + z - s.z0 - 8) > 18) continue;
			int foot = s.up(x, z);
			for (int y = -2; y <= tall; y++) {
				double r = thick * (1 - Math.max(0, y) / (tall + 1.0));
				for (int ox = -3; ox <= 3; ox++) {
					for (int oz = -3; oz <= 3; oz++) {
						if (Math.hypot(ox, oz) <= r) s.put((int) Math.round(x + lx * y) + ox, foot + y, (int) Math.round(z + lz * y) + oz,
								y < 0 ? MoonGear.MOONSTONE_ORE.defaultBlockState() : MoonGear.MOONSTONE_BLOCK.defaultBlockState());
					}
				}
			}
			for (int j = 0; j < 5; j++) {
				int ox = x + (int) Math.round(MoonTerrain.rnd(i, j, 7501) * 6 - 3), oz = z + (int) Math.round(MoonTerrain.rnd(i, j, 7502) * 6 - 3);
				s.pave(ox, oz, MoonGear.MOONSTONE_ORE.defaultBlockState());
			}
		}
	}

	/** Ice that has lain in a great crater's shadow since it was made, level as a lake. */
	private static void hollow(Site s) {
		int r = s.p.r, level = -999;
		for (int a = 0; a < 12; a++) level = Math.max(level, s.up((int) (Math.cos(a * 0.5236) * r * 0.36), (int) (Math.sin(a * 0.5236) * r * 0.36)));
		for (int x = s.x0 - s.p.x; x < s.x0 - s.p.x + 16; x++) {
			for (int z = s.z0 - s.p.z; z < s.z0 - s.p.z + 16; z++) {
				if (Math.hypot(x, z) > r * 0.62) continue;
				int up = s.up(x, z);
				if (up > level) continue;
				for (int y = up - 1; y < level; y++) s.put(x, y, z, MoonTerrain.noise((s.p.x + x) / 7.0, (s.p.z + z) / 7.0, 7600) > 0.45 ? v("packed_ice") : MoonBlocks.ICE.defaultBlockState());
			}
		}
	}

	private static void leg(Site s, int x, int z, int y, BlockState with) {
		for (int h = s.up(x, z); h < y; h++) s.put(x, h, z, with);
	}

	/** A probe that came down too fast: a furrow, a bent body, one panel still up. */
	private static void probe(Site s) {
		int dx = s.chance() < 0.5 ? 1 : -1;
		for (int i = 2; i < 10; i++) {
			for (int z = -1; z <= 1; z++) {
				if (!s.mine(-dx * i, z)) continue;
				int up = s.up(-dx * i, z);
				if (z == 0 || i < 7) s.put(-dx * i, up - 1, z, i < 8 && z == 0 ? Blocks.AIR.defaultBlockState() : MoonBlocks.SEA_ROCK.defaultBlockState());
			}
		}
		BlockState shell = v("light_gray_concrete"), foil = v("honeycomb_block"), panel = v("blue_stained_glass"), bar = MoonGear.GIRDER.defaultBlockState();
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					if (Math.abs(x) + Math.abs(y) + Math.abs(z) < 3) s.put(x, y, z, y == 0 ? foil : shell);
				}
			}
		}
		s.put(0, 2, 0, bar);
		s.put(0, 3, 0, MoonGear.PAD_LIGHT.defaultBlockState());
		s.put(0, 0, 2, bar);
		for (int z = 3; z <= 6; z++) for (int y = 0; y <= 1; y++) if (s.chance() < 0.85) s.put(0, y + (z - 3) / 2, z, panel);
		s.set(1, -3, bar);
		for (int i = 0; i < 6; i++) s.set((int) (s.chance() * 14 - 7), (int) (s.chance() * 14 - 7), s.chance() < 0.5 ? panel : shell);
		s.chest(dx, s.up(dx, 2), 2, Direction.SOUTH, "moon_probe");
	}

	/** The old lander: its legs, its gold foil, the cabin you can climb into, a flag, a cart and where the cart went. */
	private static void oldLander(Site s) {
		BlockState foil = v("honeycomb_block"), grey = v("light_gray_concrete"), white = v("white_concrete"), dark = v("gray_concrete"), bar = MoonGear.GIRDER.defaultBlockState();
		BlockState pad = v("smooth_stone_slab");
		// Scoured ground under the engine.
		for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) if (Math.hypot(x, z) < 3.5 + s.chance() * 2.5) s.pave(x, z, MoonBlocks.SEA_ROCK.defaultBlockState());
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				s.put(sx * 3, 3, sz * 3, bar);
				s.put(sx * 4, 2, sz * 4, bar);
				leg(s, sx * 5, sz * 5, 2, bar);
				for (int ox = 0; ox <= 1; ox++) for (int oz = 0; oz <= 1; oz++) if (ox + oz > 0) s.set(sx * (5 + ox), sz * (5 + oz), pad);
			}
		}
		s.put(0, 1, 0, dark);   // the engine bell
		for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) s.put(o[0], 1, o[1], v("gray_stained_glass"));
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				boolean corner = Math.abs(x) == 3 && Math.abs(z) == 3;
				if (corner) continue;
				s.put(x, 2, z, dark);
				s.put(x, 3, z, foil);
				s.put(x, 4, z, Math.abs(x) == 3 || Math.abs(z) == 3 ? foil : grey);
			}
		}
		// The cabin: five by five, a window on the earth's side, a hatch toward the ladder.
		for (int y = 5; y <= 8; y++) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2, corner = Math.abs(x) == 2 && Math.abs(z) == 2;
					BlockState wall = y == 8 ? grey : corner ? dark : white;
					if (y == 8 && corner) continue;
					s.put(x, y, z, edge || y == 8 ? wall : Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int x = -1; x <= 1; x++) s.put(x, 6, -2, Blocks.TINTED_GLASS.defaultBlockState());
		for (int y = 5; y <= 6; y++) s.air(0, y, 2);
		s.put(0, 5, 3, v("smooth_stone_slab"));
		for (int y = s.up(0, 4); y <= 4; y++) s.put(0, y, 4, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
		for (int y = s.up(0, 4); y <= 4; y++) s.put(0, y, 3, y >= 2 ? foil : bar);
		s.chest(-1, 5, -1, Direction.SOUTH, "moon_lander");
		s.put(1, 5, -1, v("lectern"));
		s.put(1, 5, 1, v("barrel"));
		s.put(0, 7, 0, v("iron_chain"));
		// Roof: thrusters, a dish, a lamp that still blinks for somebody.
		for (int sx = -1; sx <= 1; sx += 2) for (int z = -1; z <= 1; z += 2) s.put(sx * 3, 6, z, v("iron_bars"));
		s.put(0, 9, 0, bar);
		s.put(0, 10, 0, MoonGear.LAMP.defaultBlockState());
		s.put(1, 9, 1, v("iron_bars"));
		s.put(1, 10, 1, v("quartz_slab"));
		s.put(-1, 9, 1, v("daylight_detector"));
		// What they left outside.
		s.set(7, 5, MoonGear.CREW_FLAG.defaultBlockState().setValue(MoonFixtures.CrewFlag.COLOR, DyeColor.WHITE));
		s.set(-8, 3, v("daylight_detector"));
		s.set(-9, 4, v("lightning_rod"));
		s.set(-8, 5, v("daylight_detector"));
		s.set(6, -6, v("barrel"));
		for (int i = 0; i < 46; i++) {
			double a = s.chance() * Math.PI * 2, d = 4 + s.chance() * 8;
			step(s, (int) (Math.cos(a) * d), (int) (Math.sin(a) * d) + 3);
		}
		// The cart, and the two lines it drew over the dust on its last drive.
		int cx = 13, cz = 9;
		for (int i = 0; i < 12; i++) {
			int z = cz - 4 - i, bend = (int) Math.round(Math.sin(i / 5.0) * 2);
			step(s, cx - 1 + bend, z);
			step(s, cx + 1 + bend, z);
		}
		int cy = Math.max(Math.max(s.up(cx - 1, cz - 2), s.up(cx + 1, cz - 2)), Math.max(s.up(cx - 1, cz + 2), s.up(cx + 1, cz + 2)));
		for (int sx = -1; sx <= 1; sx += 2) for (int z = -2; z <= 2; z += 4) s.put(cx + sx * 2, cy, cz + z / 2 * 2, v("black_concrete"));
		for (int x = -1; x <= 1; x++) for (int z = -2; z <= 2; z++) s.put(cx + x, cy, cz + z, z == 0 || x != 0 ? bar : grey);
		for (int sx = -1; sx <= 1; sx += 2) s.put(cx + sx, cy + 1, cz, v("quartz_stairs").setValue(StairBlock.FACING, Direction.SOUTH));
		s.put(cx, cy + 1, cz - 2, v("lever"));
		s.put(cx - 1, cy + 1, cz + 2, bar);
		s.put(cx - 1, cy + 2, cz + 2, v("quartz_slab"));
		s.chest(cx + 1, cy + 1, cz + 2, Direction.SOUTH, "moon_probe");
	}

	private static void step(Site s, int x, int z) {
		if (s.mine(x, z) && s.get(x, s.up(x, z), z).isAir() && s.get(x, s.up(x, z) - 1, z).is(MoonBlocks.DUST)) s.set(x, z, MoonBlocks.TRACK.defaultBlockState());
	}

	/** Where the borer sleeps: ribs of something larger, crystals it has scraped bare, a pack nobody came back for. */
	private static void nest(Site s) {
		double[] t = MoonTerrain.tubeNear(s.p.x, s.p.z);
		if (t == null) return;
		double ax = -t[2], az = t[1];
		BlockState bone = Blocks.BONE_BLOCK.defaultBlockState();
		for (int i = -2; i <= 2; i++) {
			double cx = ax * i * 5, cz = az * i * 5, wide = s.p.r - 1.5;
			for (int side = -1; side <= 1; side += 2) {
				for (int h = 0; h < 7; h++) {
					double w = wide * Math.cos(h / 8.5) + 0.2;
					if (h > 4 && s.chance() < 0.35) continue;
					s.put((int) Math.round(cx + t[1] * w * side + az * 0), h, (int) Math.round(cz + t[2] * w * side), bone);
				}
			}
		}
		for (int i = 0; i < 70; i++) {
			double a = s.chance() * Math.PI * 2, d = s.p.r * (0.8 + s.chance() * 0.9), which = s.chance();
			int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d), y = (int) (s.chance() * 8) - 1;
			if (!s.mine(x, z)) continue;
			BlockState was = s.get(x, y, z);
			if (was.is(MoonBlocks.SEA_ROCK) || was.is(MoonBlocks.ROCK)) s.put(x, y, z, which < 0.7 ? MoonBlocks.HELIUM_ORE.defaultBlockState() : MoonGear.MOONSTONE_ORE.defaultBlockState());
		}
		double w = s.p.r - 3;
		s.chest((int) Math.round(ax * 7 + t[1] * w), 0, (int) Math.round(az * 7 + t[2] * w), Direction.SOUTH, "moon_nest");
	}

	private static BlockState worn(Site s, double share) {
		return s.chance() < share ? MoonGear.TILES.defaultBlockState() : MoonBlocks.BRICKS.defaultBlockState();
	}

	private static void pillar(Site s, int x, int z, int foot, int tall, BlockState light) {
		for (int y = Math.min(foot, s.up(x, z)) - 1; y < foot + tall; y++) {
			boolean broken = y == foot + tall - 1 && s.chance() < 0.4;
			s.put(x, y, z, broken ? MoonGear.BRICK_SLAB.defaultBlockState() : y == foot + 3 && light != null ? light : worn(s, 0.25));
		}
	}

	/** A ring of broken pillars round something somebody wanted kept. */
	private static void ruin(Site s) {
		int r = 8;
		for (int x = -r - 1; x <= r + 1; x++) {
			for (int z = -r - 1; z <= r + 1; z++) {
				double d = Math.hypot(x, z);
				if (d < r + 0.5 && s.chance() < 1.15 - d / r * 0.5) s.pave(x, z, (int) d % 3 == 0 ? MoonGear.TILES.defaultBlockState() : MoonBlocks.BRICKS.defaultBlockState());
			}
		}
		for (int i = 0; i < 10; i++) {
			double a = i * Math.PI / 5;
			int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r), tall = 2 + (int) (s.chance() * 5);
			pillar(s, x, z, s.up(x, z), tall, tall > 4 ? MoonGear.MOONSTONE_BLOCK.defaultBlockState() : null);
			if (s.chance() < 0.4) s.set(x + (int) (s.chance() * 5) - 2, z + (int) (s.chance() * 5) - 2, MoonGear.BRICK_WALL.defaultBlockState());
		}
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) s.put(x, 0, z, x == 0 && z == 0 ? MoonGear.TILES.defaultBlockState() : MoonGear.BRICK_SLAB.defaultBlockState());
		s.chest(0, 1, 0, Direction.NORTH, "moon_ruin");
		s.put(2, 0, 2, MoonGear.MOONSTONE_BLOCK.defaultBlockState());
		s.put(-2, 0, -2, MoonGear.MOONSTONE_BLOCK.defaultBlockState());
	}

	/** The seven lights, in the order of the rainbow: each has a pillar in the temple's court. */
	private static final String[] LIGHTS = {"red", "orange", "yellow", "lime", "blue", "purple", "magenta"};
	static final int COURT = 17, SUNK = 3;

	/** The temple: a ring of standing stones, a sunk court with seven coloured pillars, a hall with the vault, a stair down behind it. */
	private static void seven(Site s) {
		BlockState brick = MoonBlocks.BRICKS.defaultBlockState(), tile = MoonGear.TILES.defaultBlockState(), glow = MoonGear.MOONSTONE_BLOCK.defaultBlockState();
		int f = -SUNK;   // the court's floor
		for (int x = -30; x <= 30; x++) {
			for (int z = -30; z <= 30; z++) {
				double d = Math.hypot(x, z), worn = s.chance();
				if (d > 29.5 || !s.mine(x, z)) continue;
				if (d < COURT + SUNK + 0.5) {
					// Steps all the way round, then the floor: rings of tile, a wheel of seven colours.
					int step = d < COURT ? 0 : (int) Math.min(SUNK, d - COURT + 1);
					s.level(x, z, f + step, 18, brick);
					s.put(x, f + step - 1, z, step > 0 ? tile : floorOf(x, z, d));
				} else if (d < 26 && worn < 1.5 - d / 24) {
					s.level(x, z, 0, 14, brick);
					s.put(x, -1, z, (int) d % 4 == 0 ? tile : brick);
				} else if (s.up(x, z) > 3) {
					s.level(x, z, 3, 12, MoonBlocks.ROCK.defaultBlockState());
				}
			}
		}
		// Standing stones.
		for (int i = 0; i < 14; i++) {
			double a = (i + 0.5) * Math.PI / 7;
			int x = (int) Math.round(Math.cos(a) * 23), z = (int) Math.round(Math.sin(a) * 23), tall = 5 + (int) (s.chance() * 6);
			boolean along = Math.abs(Math.cos(a)) > 0.7;
			for (int o = 0; o <= 1; o++) pillar(s, x + (along ? 0 : o), z + (along ? o : 0), 0, tall - (int) (s.chance() * 2), glow);
			if (i % 2 == 0 && tall > 7) for (int o = -1; o <= 2; o++) s.put(x + (along ? 0 : o), tall, z + (along ? o : 0), tile);
		}
		// Seven pillars, seven lights.
		for (int i = 0; i < 7; i++) {
			double a = i * Math.PI * 2 / 7 - Math.PI / 2;
			int x = (int) Math.round(Math.cos(a) * 13), z = (int) Math.round(Math.sin(a) * 13);
			for (int y = f; y < f + 6; y++) s.put(x, y, z, y == f || y == f + 5 ? tile : MoonGear.BRICK_WALL.defaultBlockState());
			s.put(x, f + 6, z, MoonGear.LAMP.defaultBlockState());
			s.put(x, f + 7, z, v(LIGHTS[i] + "_stained_glass"));
			for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) s.put(x + o[0], f + 6, z + o[1], v(LIGHTS[i] + "_stained_glass"));
		}
		hall(s, f, brick, tile, glow);
		crypt(s, f, brick, tile, glow);
	}

	private static BlockState floorOf(int x, int z, double d) {
		if (d > 8.5 && d < 10.5) {
			int i = (int) Math.floorMod(Math.round((Math.atan2(z, x) + Math.PI / 2) / (Math.PI * 2 / 7)), 7);
			return v(LIGHTS[i] + "_concrete");
		}
		return (int) d % 3 == 0 ? MoonGear.TILES.defaultBlockState() : MoonBlocks.BRICKS.defaultBlockState();
	}

	/** Thirteen by thirteen, four tall doors, a dome with a hole for the sky, the vault in the middle. */
	private static void hall(Site s, int f, BlockState brick, BlockState tile, BlockState glow) {
		int w = 6, tall = 6;
		for (int y = f; y < f + tall; y++) {
			for (int x = -w; x <= w; x++) {
				for (int z = -w; z <= w; z++) {
					boolean edge = Math.abs(x) == w || Math.abs(z) == w;
					if (!edge) continue;
					int along = Math.abs(x) == w ? Math.abs(z) : Math.abs(x);
					if (along <= 1 && y < f + 4) continue;   // doors three wide, four tall
					BlockState b = along == w ? tile : along == 2 || y == f + 4 ? tile : along == 4 && y == f + 2 ? glow : brick;
					s.put(x, y, z, b);
				}
			}
		}
		for (int y = 0; y <= 4; y++) {
			double r = Math.sqrt(Math.max(0, 1 - y * y / 23.0)) * 8.2;
			for (int x = -w - 1; x <= w + 1; x++) {
				for (int z = -w - 1; z <= w + 1; z++) {
					double d = Math.hypot(x, z), c = s.chance();
					if (y == 0 ? Math.max(Math.abs(x), Math.abs(z)) == w + 1 || d > 7 && Math.max(Math.abs(x), Math.abs(z)) <= w : d <= r && d > r - 1.7 && d > 2.2 && Math.max(Math.abs(x), Math.abs(z)) <= w) {
						if (c > 0.05 || y == 0) s.put(x, f + tall + y, z, y == 0 ? tile : brick);
					}
				}
			}
		}
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) s.put(x, f, z, Math.max(Math.abs(x), Math.abs(z)) == 2 ? MoonGear.BRICK_SLAB.defaultBlockState() : tile);
		s.put(0, f + 1, 1, tile);
		s.chest(0, f + 2, 1, Direction.NORTH, "moon_vault");
		for (int[] o : new int[][] {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) s.put(o[0], f + 1, o[1], MoonGear.LAMP.defaultBlockState());
	}

	/** Behind the vault a stair goes down to a room under the court, where the makers kept the heart. */
	private static void crypt(Site s, int f, BlockState brick, BlockState tile, BlockState glow) {
		int b = f - 9;
		for (int x = -5; x <= 5; x++) {
			for (int z = -5; z <= 5; z++) {
				for (int y = b - 1; y <= b + 5; y++) {
					boolean wall = Math.abs(x) == 5 || Math.abs(z) == 5 || y == b - 1 || y == b + 5;
					s.put(x, y, z, wall ? (x + z + y) % 5 == 0 ? tile : brick : Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			int x = (i & 1) * 6 - 3, z = (i & 2) * 3 - 3;
			for (int y = b; y < b + 5; y++) s.put(x, y, z, y == b + 2 ? glow : MoonGear.BRICK_WALL.defaultBlockState());
		}
		// The stair: from the hall's south side down along the wall.
		int x = -3;
		for (int i = 0; i <= 9; i++) {
			int z = 4 - i, y = f - 1 - i;
			if (y < b - 1) break;
			for (int o = 0; o <= 1; o++) {
				for (int h = 1; h <= 4; h++) if (y + h > b - 1 && y + h < f + 2) s.air(x + o - 1, y + h, z);
				if (y >= b) s.put(x + o - 1, y, z, MoonGear.BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH).setValue(StairBlock.HALF, Half.BOTTOM));
			}
		}
		s.put(2, b, -1, MoonGear.STAR_BLOCK.defaultBlockState());
		s.put(2, b + 1, -1, tile);
		s.chest(2, b + 2, -1, Direction.SOUTH, "moon_heart");
		for (int o = -1; o <= 1; o += 2) s.put(2 + o, b, -1, MoonGear.TILE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
		s.put(2, b, 2, MoonGear.LAMP.defaultBlockState());
	}

	/** Where the temple's sentinels kneel, and which way they face: either side of the vault. */
	static int[][] guards() {
		return new int[][] {{-4, -SUNK, -3, 180}, {4, -SUNK, -3, 180}};
	}
}
