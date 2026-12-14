package com.sparky.lanternring.cities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Blocks as plain words ("minecraft:oak_stairs[facing=north]"), with no Minecraft code, so tools/cities can draw a design
 * in a second and the game places exactly the same one. A building is drawn through a {@link Pen}: x across its front
 * from 0, z into it from 0 (the front faces north, -z), y 0 the street's surface.
 */
public final class Plot {
	/** What a townsman can use: kind ("bed", "work", "counter", "lamp", ...), where he stands, the way he faces (0 south, 90 west). */
	public record Spot(String kind, int x, int y, int z, float yaw, int house) {
	}

	public final Map<Long, String> blocks = new HashMap<>();
	public final List<Spot> spots = new ArrayList<>();
	public int houses;

	public static long key(int x, int y, int z) {
		return ((long) (x + 512) << 40) | ((long) (z + 512) << 20) | (y + 512);
	}

	public static int kx(long k) {
		return (int) (k >> 40) - 512;
	}

	public static int kz(long k) {
		return (int) (k >> 20 & 0xfffff) - 512;
	}

	public static int ky(long k) {
		return (int) (k & 0xfffff) - 512;
	}

	public String at(int x, int y, int z) {
		return blocks.get(key(x, y, z));
	}

	public void set(int x, int y, int z, String id) {
		blocks.put(key(x, y, z), id.indexOf(':') < 0 ? "minecraft:" + id : id);
	}

	/** Draws in a building's own directions and turns everything, block facings included. */
	public static final class Pen {
		public final Plot p;
		public final Random rng;
		public final int house;
		private final int ox, oy, oz, turn;

		/** (ox, oz) is where local (0, 0) lands; turn is quarter turns clockwise seen from above. */
		public Pen(Plot p, Random rng, int ox, int oy, int oz, int turn) {
			this.p = p;
			this.rng = rng;
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.turn = turn & 3;
			this.house = p.houses++;
		}

		private int wx(int x, int z) {
			return ox + (turn == 0 ? x : turn == 1 ? -z : turn == 2 ? -x : z);
		}

		private int wz(int x, int z) {
			return oz + (turn == 0 ? z : turn == 1 ? x : turn == 2 ? -z : -x);
		}

		public void s(int x, int y, int z, String id) {
			p.set(wx(x, z), oy + y, wz(x, z), turned(id, turn));
		}

		public String g(int x, int y, int z) {
			return p.at(wx(x, z), oy + y, wz(x, z));
		}

		/** Only where nothing is yet. */
		public void soft(int x, int y, int z, String id) {
			String h = g(x, y, z);
			if (h == null || h.equals("minecraft:air")) s(x, y, z, id);
		}

		public void box(int x0, int y0, int z0, int x1, int y1, int z1, String... ids) {
			for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
				for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
					for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) s(x, y, z, any(ids));
		}

		/** The four walls of a box. */
		public void walls(int x0, int y0, int z0, int x1, int y1, int z1, String... ids) {
			box(x0, y0, z0, x1, y1, z0, ids);
			box(x0, y0, z1, x1, y1, z1, ids);
			box(x0, y0, z0, x0, y1, z1, ids);
			box(x1, y0, z0, x1, y1, z1, ids);
		}

		public void air(int x0, int y0, int z0, int x1, int y1, int z1) {
			box(x0, y0, z0, x1, y1, z1, "air");
		}

		/** The first id is the common one, the rest are wear. */
		public String any(String... ids) {
			return ids.length == 1 || rng.nextInt(100) < 64 ? ids[0] : ids[1 + rng.nextInt(ids.length - 1)];
		}

		public void stair(int x, int y, int z, String id, String facing, boolean upside) {
			s(x, y, z, id + "_stairs[facing=" + facing + ",half=" + (upside ? "top" : "bottom") + "]");
		}

		public void door(int x, int y, int z, String wood, String facing) {
			s(x, y, z, wood + "_door[facing=" + facing + ",half=lower,hinge=left]");
			s(x, y + 1, z, wood + "_door[facing=" + facing + ",half=upper,hinge=left]");
		}

		/** A bed with its foot at (x, z) and its head one further into the building. */
		public void bed(int x, int y, int z, String colour) {
			s(x, y, z, colour + "_bed[facing=south,part=foot]");
			s(x, y, z + 1, colour + "_bed[facing=south,part=head]");
			spot("bed", x, y, z, 0);
		}

		/** yaw in the building's own directions: 0 looks into it (south), 180 out of its front. */
		public void spot(String kind, int x, int y, int z, float yaw) {
			p.spots.add(new Spot(kind, wx(x, z), oy + y, wz(x, z), (yaw + turn * 90) % 360, house));
		}

		/**
		 * A steep roof over x0..x1, z0..z1 from height y. along z: the ridge runs into the building and the gable faces the
		 * street; else the eaves do. Two up for each step in when steep. It hangs one block over the walls all round.
		 */
		public int roof(int x0, int z0, int x1, int z1, int y, boolean alongZ, boolean steep, String stone, String full, String gable, String beam) {
			int a0 = alongZ ? x0 : z0, a1 = alongZ ? x1 : z1, b0 = alongZ ? z0 : x0, b1 = alongZ ? z1 : x1;
			int top = y;
			for (int i = 0; ; i++) {
				int l = a0 - 1 + i, r = a1 + 1 - i;
				if (l > r) break;
				int h = y + (steep ? i * 2 - (i > 0 ? 1 : 0) : i);
				for (int b = b0 - 1; b <= b1 + 1; b++) {
					if (l == r) {
						put(alongZ, l, h, b, full);
						put(alongZ, l, h + 1, b, stone + "_slab[type=bottom]");
					} else {
						if (steep && i > 0) {
							put(alongZ, l, h, b, full);
							put(alongZ, r, h, b, full);
							put(alongZ, l, h + 1, b, edge(stone, beam, b == b0 - 1 || b == b1 + 1) + "_stairs[facing=" + (alongZ ? "east" : "south") + ",half=bottom]");
							put(alongZ, r, h + 1, b, edge(stone, beam, b == b0 - 1 || b == b1 + 1) + "_stairs[facing=" + (alongZ ? "west" : "north") + ",half=bottom]");
						} else {
							put(alongZ, l, h, b, edge(stone, beam, b == b0 - 1 || b == b1 + 1) + "_stairs[facing=" + (alongZ ? "east" : "south") + ",half=bottom]");
							put(alongZ, r, h, b, edge(stone, beam, b == b0 - 1 || b == b1 + 1) + "_stairs[facing=" + (alongZ ? "west" : "north") + ",half=bottom]");
						}
					}
				}
				int t = h + (steep && i > 0 ? 1 : 0);
				top = t;
				for (int c = l + 1; c <= r - 1; c++) {
					for (int k = h; k <= t; k++) {
						boolean edge = c == l + 1 || c == r - 1;
						put(alongZ, c, k, b0, edge ? beam : gable);
						put(alongZ, c, k, b1, edge ? beam : gable);
						for (int b = b0 + 1; b < b1; b++) put(alongZ, c, k, b, "air");
					}
				}
			}
			return top;
		}

		/** A roof's edge is timber (or pale stone), its field has a patched course here and there. */
		private String edge(String stone, String beam, boolean rim) {
			if (rim) return beam.contains("_log") ? beam.substring(beam.indexOf(':') + 1, beam.indexOf("_log")) : "polished_tuff";
			return stone.startsWith("deepslate") && rng.nextInt(9) == 0 ? "cobbled_deepslate" : stone;
		}

		private void put(boolean alongZ, int a, int y, int b, String id) {
			if (alongZ) s(a, y, b, id);
			else s(b, y, a, id);
		}
	}

	private static final String[] DIRS = {"north", "east", "south", "west"};

	static String turned(String id, int turn) {
		if (turn == 0 || id.indexOf('[') < 0) return id;
		int f = id.indexOf("facing=");
		if (f >= 0) {
			for (int i = 0; i < 4; i++) {
				if (id.startsWith(DIRS[i], f + 7)) return id.substring(0, f + 7) + DIRS[(i + turn) & 3] + id.substring(f + 7 + DIRS[i].length());
			}
		}
		if ((turn & 1) == 1) {
			if (id.contains("axis=x")) return id.replace("axis=x", "axis=z");
			if (id.contains("axis=z")) return id.replace("axis=z", "axis=x");
		}
		return id;
	}

	// ---- joining ------------------------------------------------------------------------------------------------------

	private static final int[][] STEP = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

	private static String name(String s) {
		int b = s.indexOf('[');
		return b < 0 ? s : s.substring(0, b);
	}

	private static String prop(String s, String k) {
		int i = s.indexOf(k + "=");
		if (i < 0) return "";
		int e = i + k.length() + 1, j = e;
		while (j < s.length() && s.charAt(j) != ',' && s.charAt(j) != ']') j++;
		return s.substring(e, j);
	}

	private static boolean solid(String n) {
		return !(n.endsWith("air") || n.contains("water") || n.contains("lava") || n.endsWith("_stairs") || n.endsWith("_slab") || n.endsWith("_fence") || n.endsWith("_wall")
				|| n.endsWith("_pane") || n.endsWith("_bars") || n.contains("chain") || n.contains("lantern") || n.endsWith("door") || n.endsWith("carpet") || n.endsWith("_bed")
				|| n.contains("candle") || n.contains("anvil") || n.endsWith("_gate") || n.contains("torch") || n.contains("campfire") || n.contains("wheat") || n.contains("carrots")
				|| n.contains("leaves") || n.contains("grindstone") || n.contains("stonecutter") || n.contains("rod") || n.contains("bell") || n.contains("cauldron") || n.contains("composter")
				|| n.contains("lectern") || n.contains("brewing") || n.contains("fern") || n.contains("_grass") || n.contains("potted") || n.contains("button") || n.contains("ladder")
				|| n.contains("enchanting") || n.contains("hopper") || n.contains("vine") || n.contains("shelf") && !n.endsWith("bookshelf") || n.contains("amethyst_cluster") || n.contains("_bud"));
	}

	/** Fences, walls, panes and bars hold on to their neighbours; stairs turn their corners. Run once, when all is drawn. */
	public void join() {
		Map<Long, String> out = new HashMap<>();
		for (Map.Entry<Long, String> e : blocks.entrySet()) {
			String s = e.getValue(), n = name(s);
			boolean fence = n.endsWith("_fence"), wall = n.endsWith("_wall"), pane = n.endsWith("_pane") || n.endsWith("_bars"), stairs = n.endsWith("_stairs");
			if (!fence && !wall && !pane && !stairs) continue;
			int x = kx(e.getKey()), y = ky(e.getKey()), z = kz(e.getKey());
			if (stairs) {
				int done = s.indexOf(",shape=");
				if (done > 0) s = s.substring(0, done) + "]";
				String shape = shape(x, y, z, s);
				if (!shape.equals("straight")) out.put(e.getKey(), s.substring(0, s.length() - 1) + ",shape=" + shape + "]");
				continue;
			}
			StringBuilder b = new StringBuilder(n).append('[');
			String over = at(x, y + 1, z);
			boolean overSolid = over != null && (solid(name(over)) || name(over).endsWith("_wall") || over.contains("type=bottom"));
			int joined = 0;
			boolean[] on = new boolean[4];
			for (int i = 0; i < 4; i++) {
				String o = at(x + STEP[i][0], y, z + STEP[i][1]);
				if (o == null) continue;
				String m = name(o);
				on[i] = solid(m) || fence && m.endsWith("_fence") || wall && (m.endsWith("_wall") || m.endsWith("_bars")) || pane && (m.endsWith("_pane") || m.endsWith("_bars") || m.endsWith("_wall"))
						|| m.endsWith("_fence_gate") && !pane || m.endsWith("_stairs") && prop(o, "facing").equals(DIRS[(i + 2) & 3]);
				if (on[i]) joined++;
			}
			for (int i = 0; i < 4; i++) b.append(i == 0 ? "" : ",").append(DIRS[i]).append('=').append(wall ? on[i] ? overSolid ? "tall" : "low" : "none" : String.valueOf(on[i]));
			if (wall) b.append(",up=").append(!(joined == 2 && (on[0] && on[2] || on[1] && on[3])) || over != null && !name(over).endsWith("air") && !name(over).endsWith("_wall"));
			out.put(e.getKey(), b.append(']').toString());
		}
		blocks.putAll(out);
	}

	private String shape(int x, int y, int z, String s) {
		int f = List.of(DIRS).indexOf(prop(s, "facing"));
		String half = prop(s, "half");
		int o = facing(x + STEP[f][0], y, z + STEP[f][1], half);
		if (o >= 0 && (o & 1) != (f & 1) && free(x - STEP[o][0], y, z - STEP[o][1], f, half)) return o == ((f + 3) & 3) ? "outer_left" : "outer_right";
		int b = facing(x - STEP[f][0], y, z - STEP[f][1], half);
		if (b >= 0 && (b & 1) != (f & 1) && free(x + STEP[b][0], y, z + STEP[b][1], f, half)) return b == ((f + 3) & 3) ? "inner_left" : "inner_right";
		return "straight";
	}

	private int facing(int x, int y, int z, String half) {
		String o = at(x, y, z);
		return o != null && name(o).endsWith("_stairs") && prop(o, "half").equals(half) ? List.of(DIRS).indexOf(prop(o, "facing")) : -1;
	}

	private boolean free(int x, int y, int z, int f, String half) {
		return facing(x, y, z, half) != f;
	}
}
