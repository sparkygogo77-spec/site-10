package com.sparky.lanternring.client.mob;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * MODMOBS: a creature packed by tools/glb_to_lmob.py: rigid parts on a node tree with vertex colours and a few clips.
 * Poses a clip (or a fade between two) and writes every part's triangles through a vertex consumer.
 * JARLEAN: every part has a few levels of detail (tools/lmob_lighten.mjs); {@link #level} picks one by distance.
 * Model space is the Builder's glTF (Y up, forward -Z); {@link #draw} turns it to Minecraft's (forward +Z).
 */
public final class LmobModel {
	public static final class Clip {
		public final String name;
		public final float duration;
		final int[] chan; // node * 3 + path -> channel, or -1
		final float[][] times;
		final float[][] vals;
		public boolean loop;
		/** SEAPOLISH: the lowest the model reaches anywhere in this clip, in model blocks (NaN until asked). */
		float lowest = Float.NaN;

		Clip(String name, float duration, int nodes) {
			this.name = name;
			this.duration = duration;
			chan = new int[nodes * 3];
			java.util.Arrays.fill(chan, -1);
			times = new float[0][];
			vals = new float[0][];
		}

		Clip(String name, float duration, int[] chan, float[][] times, float[][] vals) {
			this.name = name;
			this.duration = duration;
			this.chan = chan;
			this.times = times;
			this.vals = vals;
		}
	}

	private final int n;
	private final int[] parent, order, meshOf;
	private final float[] rest; // per node: t3 q4 s3
	private final float[][] pos, nor;
	private final byte[][] col;
	/** Per part, per level (0 is the near one): corners of quads, four to a quad, and how many vertices the level uses. */
	private final int[][][] quads;
	private final int[][] used;
	/** Per part: how far its farthest vertex lies from its own origin, on one axis. */
	private final float[] reach;
	/** Per part: its box in its own space (SEAPOLISH: for {@link #lowest}). */
	private final float[][] lo, hi;
	public final Clip[] clips;

	// scratch (one model is drawn on the render thread only)
	private final float[] local;
	private final Matrix4f[] world;
	private final Matrix4f tmp = new Matrix4f();
	private final Quaternionf qa = new Quaternionf(), qb = new Quaternionf();
	private final Vector3f va = new Vector3f(), vb = new Vector3f(), sa = new Vector3f(), sb = new Vector3f(), ps = new Vector3f(), ns = new Vector3f();

	private LmobModel(int n, int[] parent, float[] rest, int[] meshOf, float[][] pos, float[][] nor, byte[][] col, int[][][] quads, int[][] used, Clip[] clips) {
		this.n = n;
		this.parent = parent;
		this.rest = rest;
		this.meshOf = meshOf;
		this.pos = pos;
		this.nor = nor;
		this.col = col;
		this.quads = quads;
		this.used = used;
		argb = new int[pos.length][];
		reach = new float[pos.length];
		for (int m = 0; m < pos.length; m++) for (float v : pos[m]) reach[m] = Math.max(reach[m], Math.abs(v));
		lo = new float[pos.length][3];
		hi = new float[pos.length][3];
		for (int m = 0; m < pos.length; m++) {
			java.util.Arrays.fill(lo[m], Float.MAX_VALUE);
			java.util.Arrays.fill(hi[m], -Float.MAX_VALUE);
			for (int v = 0; v < pos[m].length; v++) {
				lo[m][v % 3] = Math.min(lo[m][v % 3], pos[m][v]);
				hi[m][v % 3] = Math.max(hi[m][v % 3], pos[m][v]);
			}
		}
		int most = 0;
		for (float[] p : pos) most = Math.max(most, p.length / 3);
		drawn = new float[most * 6];
		this.clips = clips;
		order = new int[n];
		boolean[] done = new boolean[n];
		int k = 0;
		while (k < n) {
			for (int i = 0; i < n; i++) {
				if (!done[i] && (parent[i] < 0 || done[parent[i]])) {
					done[i] = true;
					order[k++] = i;
				}
			}
		}
		local = new float[n * 10];
		world = new Matrix4f[n];
		for (int i = 0; i < n; i++) world[i] = new Matrix4f();
	}

	public int clipIndex(String name) {
		for (int i = 0; i < clips.length; i++) if (clips[i].name.equals(name)) return i;
		return -1;
	}

	public static LmobModel load(String resource) {
		try (InputStream in = LmobModel.class.getResourceAsStream(resource)) {
			if (in == null) throw new IOException("missing " + resource);
			ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
			int magic = b.getInt();
			// SEAPOLISH: LMB3 is LMB2 with its clips packed in shorts (tools/lmob_keys.mjs): a quarter of the bytes.
			boolean packed = magic == 0x33424D4C;
			boolean levelled = packed || magic == 0x32424D4C;
			if (!levelled && magic != 0x31424D4C) throw new IOException("not an lmob");
			int n = b.getShort() & 0xFFFF;
			int[] parent = new int[n], meshOf = new int[n];
			float[] rest = new float[n * 10];
			for (int i = 0; i < n; i++) {
				parent[i] = b.getShort();
				for (int k = 0; k < 10; k++) rest[i * 10 + k] = b.getFloat();
				meshOf[i] = (b.getShort() & 0xFFFF) - 1;
			}
			int mc = b.getShort() & 0xFFFF;
			float[][] pos = new float[mc][], nor = new float[mc][];
			byte[][] col = new byte[mc][];
			int levels = levelled ? b.get() & 0xFF : 1;
			int[][][] quads = new int[mc][levels][];
			int[][] used = new int[mc][levels];
			for (int m = 0; m < mc; m++) {
				float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()};
				float[] sc = {b.getFloat(), b.getFloat(), b.getFloat()};
				int vc = b.getInt(), tc = b.getInt();
				float[] p = new float[vc * 3];
				for (int v = 0; v < vc * 3; v++) p[v] = (b.getShort() + 32768) * sc[v % 3] + lo[v % 3];
				byte[] c = new byte[vc * 3];
				b.get(c);
				pos[m] = p;
				col[m] = c;
				if (levelled) {
					nor[m] = new float[vc * 3];
					for (int i = 0; i < vc * 3; i++) nor[m][i] = b.get() / 127f;
				}
				for (int l = 0; l < levels; l++) {
					short[] ix = new short[(levelled ? b.getInt() : tc) * 3];
					for (int i = 0; i < ix.length; i++) {
						ix[i] = b.getShort();
						used[m][l] = Math.max(used[m][l], (ix[i] & 0xFFFF) + 1);
					}
					if (!levelled) nor[m] = normals(p, ix);
					quads[m][l] = pair(ix);
				}
			}
			int cc = b.getShort() & 0xFFFF;
			Clip[] clips = new Clip[cc];
			for (int ci = 0; ci < cc; ci++) {
				int nl = b.get() & 0xFF;
				byte[] nb = new byte[nl];
				b.get(nb);
				float dur = b.getFloat();
				int chs = b.getShort() & 0xFFFF;
				int[] chan = new int[n * 3];
				java.util.Arrays.fill(chan, -1);
				float[][] tm = new float[chs][], vl = new float[chs][];
				for (int c = 0; c < chs; c++) {
					int node = b.getShort() & 0xFFFF, path = b.get() & 0xFF, keys = b.getShort() & 0xFFFF;
					float[] t = new float[keys];
					int w = path == 1 ? 4 : 3;
					float[] v = new float[keys * w];
					if (packed) {
						// times: the channel's last time, then each as a share of it; turns: unit quaternions times 32767;
						// places and sizes: low corner and span, then each as a share of the span.
						float last = b.getFloat();
						for (int k = 0; k < keys; k++) t[k] = (b.getShort() & 0xFFFF) / 65535f * last;
						if (path == 1) {
							for (int k = 0; k < v.length; k++) v[k] = b.getShort() / 32767f;
						} else {
							float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()}, span = {b.getFloat(), b.getFloat(), b.getFloat()};
							for (int k = 0; k < v.length; k++) v[k] = lo[k % 3] + (b.getShort() & 0xFFFF) / 65535f * span[k % 3];
						}
					} else {
						for (int k = 0; k < keys; k++) t[k] = b.getFloat();
						for (int k = 0; k < v.length; k++) v[k] = b.getFloat();
					}
					tm[c] = t;
					vl[c] = v;
					chan[node * 3 + path] = c;
				}
				clips[ci] = new Clip(new String(nb), dur, chan, tm, vl);
			}
			return new LmobModel(n, parent, rest, meshOf, pos, nor, col, quads, used, clips);
		} catch (IOException e) {
			throw new IllegalStateException("could not load " + resource, e);
		}
	}

	/**
	 * Two triangles that share an edge become one quad, which the game splits back into the same two: the same
	 * picture from nearly half the corners. A triangle with no partner repeats its last corner.
	 */
	private static int[] pair(short[] ix) {
		java.util.HashMap<Long, Integer> edges = new java.util.HashMap<>();
		int tris = ix.length / 3;
		for (int t = 0; t < tris; t++) {
			for (int k = 0; k < 3; k++) edges.put((long) (ix[t * 3 + k] & 0xFFFF) << 16 | ix[t * 3 + (k + 1) % 3] & 0xFFFF, t * 3 + k);
		}
		boolean[] done = new boolean[tris];
		int[] out = new int[tris * 4];
		int n = 0;
		for (int t = 0; t < tris; t++) {
			if (done[t]) continue;
			done[t] = true;
			int first = 0, fourth = -1;
			for (int k = 0; k < 3 && fourth < 0; k++) {
				// The edge from corner k + 2 back to corner k, walked the other way by a neighbour.
				Integer other = edges.get((long) (ix[t * 3 + k] & 0xFFFF) << 16 | ix[t * 3 + (k + 2) % 3] & 0xFFFF);
				if (other == null || done[other / 3]) continue;
				done[other / 3] = true;
				first = k;
				fourth = ix[other / 3 * 3 + (other % 3 + 2) % 3] & 0xFFFF;
			}
			for (int k = 0; k < 3; k++) out[n++] = ix[t * 3 + (first + k) % 3] & 0xFFFF;
			out[n] = fourth < 0 ? out[n - 1] : fourth;
			n++;
		}
		return java.util.Arrays.copyOf(out, n);
	}

	private static float[] normals(float[] p, short[] ix) {
		float[] nm = new float[p.length];
		for (int t = 0; t < ix.length; t += 3) {
			int a = (ix[t] & 0xFFFF) * 3, b = (ix[t + 1] & 0xFFFF) * 3, c = (ix[t + 2] & 0xFFFF) * 3;
			float ux = p[b] - p[a], uy = p[b + 1] - p[a + 1], uz = p[b + 2] - p[a + 2];
			float vx = p[c] - p[a], vy = p[c + 1] - p[a + 1], vz = p[c + 2] - p[a + 2];
			float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
			for (int k : new int[] {a, b, c}) {
				nm[k] += nx;
				nm[k + 1] += ny;
				nm[k + 2] += nz;
			}
		}
		for (int v = 0; v < nm.length; v += 3) {
			float l = (float) Math.sqrt(nm[v] * nm[v] + nm[v + 1] * nm[v + 1] + nm[v + 2] * nm[v + 2]);
			if (l > 1e-12f) {
				nm[v] /= l;
				nm[v + 1] /= l;
				nm[v + 2] /= l;
			} else {
				nm[v + 1] = 1;
			}
		}
		return nm;
	}

	/** Fills {@link #local} for one clip at a time (translation 0-2, rotation 3-6, scale 7-9) and blends into out. */
	private void sample(Clip c, float t, int node, float[] out) {
		for (int k = 0; k < 10; k++) out[k] = rest[node * 10 + k];
		if (c == null || parent[node] < 0) return; // the root's channels are root motion: the mob moves itself
		if (c.duration > 0) {
			t = c.loop ? t % c.duration : Math.min(t, c.duration);
		}
		for (int path = 0; path < 3; path++) {
			int ch = c.chan[node * 3 + path];
			if (ch < 0) continue;
			float[] ts = c.times[ch], vs = c.vals[ch];
			int w = path == 1 ? 4 : 3, off = path == 0 ? 0 : path == 1 ? 3 : 7;
			int hi = 0;
			while (hi < ts.length && ts[hi] < t) hi++;
			if (hi == 0) {
				for (int k = 0; k < w; k++) out[off + k] = vs[k];
			} else if (hi >= ts.length) {
				for (int k = 0; k < w; k++) out[off + k] = vs[(ts.length - 1) * w + k];
			} else {
				float f = (t - ts[hi - 1]) / Math.max(ts[hi] - ts[hi - 1], 1e-6f);
				int a = (hi - 1) * w, b = hi * w;
				if (path == 1) {
					qa.set(vs[a], vs[a + 1], vs[a + 2], vs[a + 3]);
					qb.set(vs[b], vs[b + 1], vs[b + 2], vs[b + 3]);
					qa.slerp(qb, f);
					out[3] = qa.x;
					out[4] = qa.y;
					out[5] = qa.z;
					out[6] = qa.w;
				} else {
					for (int k = 0; k < 3; k++) out[off + k] = vs[a + k] + (vs[b + k] - vs[a + k]) * f;
				}
			}
		}
	}

	private final float[] s1 = new float[10], s2 = new float[10];

	private com.sparky.lanternring.client.wound.Cut.Skin[] skins;

	/** 🩹 WOUNDSALL: every part as {@link #pose} left it, for bullets and their holes (a part's name is its node's number). */
	public java.util.List<com.sparky.lanternring.client.wound.Carved.Placed> placed() {
		if (skins == null) {
			skins = new com.sparky.lanternring.client.wound.Cut.Skin[quads.length];
			for (int m = 0; m < quads.length; m++) {
				java.util.List<float[]> polys = new java.util.ArrayList<>();
				int[] q = quads[m][0];
				for (int i = 0; i + 4 <= q.length; i += 4) {
					float[] f = new float[32];
					for (int c = 0; c < 4; c++) {
						System.arraycopy(pos[m], q[i + c] * 3, f, c * 8, 3);
						System.arraycopy(nor[m], q[i + c] * 3, f, c * 8 + 5, 3);
					}
					polys.add(f);
				}
				skins[m] = com.sparky.lanternring.client.wound.Cut.skin(polys);
			}
		}
		java.util.List<com.sparky.lanternring.client.wound.Carved.Placed> out = new java.util.ArrayList<>();
		for (int node = 0; node < n; node++) if (meshOf[node] >= 0 && !skins[meshOf[node]].polys().isEmpty())
			out.add(new com.sparky.lanternring.client.wound.Carved.Placed(skins[meshOf[node]], (parent[node] < 0 ? "" : parent[node]) + "/" + node, skins[meshOf[node]], new Matrix4f(world[node])));
		return out;
	}

	/** 🩹 WOUNDSALL: changes a node's own place (3), turn (4) and size (3) after its clips. */
	public interface Mod {
		void apply(int node, float[] trs);
	}

	private Mod mod;

	/** The next {@link #pose} bends with this (null: not at all). */
	public void bend(Mod m) {
		mod = m;
	}

	/** Poses every node: clip a at time ta, and when blend is above 0 mixed toward it from clip b at tb. */
	public void pose(Clip a, float ta, Clip b, float tb, float blend) {
		for (int node : order) {
			sample(a, ta, node, s1);
			float[] r = s1;
			if (b != null && blend > 0) {
				sample(b, tb, node, s2);
				for (int k = 0; k < 3; k++) {
					s1[k] = s2[k] + (s1[k] - s2[k]) * (1 - blend);
					s1[7 + k] = s2[7 + k] + (s1[7 + k] - s2[7 + k]) * (1 - blend);
				}
				qa.set(s2[3], s2[4], s2[5], s2[6]);
				qb.set(s1[3], s1[4], s1[5], s1[6]);
				qa.slerp(qb, 1 - blend);
				s1[3] = qa.x;
				s1[4] = qa.y;
				s1[5] = qa.z;
				s1[6] = qa.w;
			}
			if (mod != null) mod.apply(node, r);
			Matrix4f w = world[node];
			if (parent[node] >= 0) w.set(world[parent[node]]);
			else w.identity();
			w.translate(r[0], r[1], r[2]).rotate(qa.set(r[3], r[4], r[5], r[6]).normalize()).scale(r[7], r[8], r[9]);
		}
	}

	/**
	 * SEAPOLISH (J: "no clipping through the seabed"): the lowest point any part reaches through the clip, from its parts' boxes
	 * at sixteen moments, in model blocks from its feet. The renderer lifts the model by it, so arms that dip under the
	 * feet in a clip lie on the seabed instead of through it. Poses the model: pose again before drawing.
	 */
	public float lowest(Clip c) {
		if (c == null) c = empty == null ? (empty = new Clip("rest", 0, n)) : empty;
		if (!Float.isNaN(c.lowest)) return c.lowest;
		float low = Float.MAX_VALUE;
		for (int i = 0; i < 16; i++) {
			pose(c, c.duration * i / 16f, null, 0, 0);
			for (int node = 0; node < n; node++) {
				int m = meshOf[node];
				if (m < 0 || world[node].getScale(ps).x * reach[m] < 0.004f) continue;
				for (int k = 0; k < 8; k++) {
					world[node].transformPosition(ps.set((k & 1) == 0 ? lo[m][0] : hi[m][0], (k & 2) == 0 ? lo[m][1] : hi[m][1], (k & 4) == 0 ? lo[m][2] : hi[m][2]));
					low = Math.min(low, ps.y);
				}
			}
		}
		c.lowest = low == Float.MAX_VALUE ? 0 : low;
		return c.lowest;
	}

	private Clip empty;

	/** SEAPOLISH: the model's mean colour as the game draws it (the kraken's arm round its catch takes it). */
	public int meanColour() {
		if (Float.isNaN(argbTint)) colour(1f);
		long r = 0, g = 0, b = 0, k = 0;
		for (int[] c : argb) for (int x : c) {
			r += x >> 16 & 255;
			g += x >> 8 & 255;
			b += x & 255;
			k++;
		}
		return k == 0 ? 0xFF804040 : 0xFF000000 | (int) (r / k) << 16 | (int) (g / k) << 8 | (int) (b / k);
	}

	/** From how many blocks away each level is used, at a normal field of view. */
	private static final float[] LOD_FROM = {0, 14, 28, 56};

	/** The level for something {@code distance} blocks away, seen {@code zoom} times bigger than normal (a spyglass). */
	public static int level(double distance, float zoom) {
		int l = 0;
		while (l + 1 < LOD_FROM.length && distance / zoom >= LOD_FROM[l + 1]) l++;
		return l;
	}

	private final int[][] argb;
	private float argbTint = Float.NaN;
	private final float[] drawn; // per vertex of the part being drawn: position 3, normal 3
	private final org.joml.Matrix3f turn = new org.joml.Matrix3f();

	/** Writes every part through vc, each vertex worked out once however many faces share it; call after {@link #pose}. */
	public void draw(PoseStack.Pose pose, VertexConsumer vc, int light, float tint, int level) {
		if (tint != argbTint) colour(tint);
		for (int node = 0; node < n; node++) {
			int m = meshOf[node];
			if (m < 0) continue;
			// A part shrunk to nothing until a clip grows it is not worth drawing.
			if (world[node].getScale(ps).x * reach[m] < 0.004f) continue;
			int l = Math.min(level, quads[m].length - 1);
			// glTF (x, y up, -z forward) to Minecraft (x, y up, +z forward): turn half a circle about Y.
			tmp.set(pose.pose()).rotateY((float) Math.PI).mul(world[node]);
			turn.set(pose.normal()).rotateY((float) Math.PI).mul(world[node].get3x3(part));
			float[] p = pos[m], nm = nor[m], d = drawn;
			for (int v = used[m][l] * 3 - 3; v >= 0; v -= 3) {
				tmp.transformPosition(ps.set(p[v], p[v + 1], p[v + 2]));
				turn.transform(ns.set(nm[v], nm[v + 1], nm[v + 2])).normalize();
				int o = v * 2;
				d[o] = ps.x;
				d[o + 1] = ps.y;
				d[o + 2] = ps.z;
				d[o + 3] = ns.x;
				d[o + 4] = ns.y;
				d[o + 5] = ns.z;
			}
			int[] c = argb[m];
			for (int i : quads[m][l]) {
				int o = i * 6;
				vc.addVertex(d[o], d[o + 1], d[o + 2], c[i], 0.5f, 0.5f, OverlayTexture.NO_OVERLAY, light, d[o + 3], d[o + 4], d[o + 5]);
			}
		}
	}

	private final org.joml.Matrix3f part = new org.joml.Matrix3f();

	private void colour(float tint) {
		for (int m = 0; m < col.length; m++) {
			byte[] c = col[m];
			argb[m] = new int[c.length / 3];
			for (int i = 0; i < argb[m].length; i++) {
				int rgb = 0xFF;
				for (int k = 0; k < 3; k++) rgb = rgb << 8 | Math.min(255, Math.round(lut[k][c[i * 3 + k] & 0xFF] * tint));
				argb[m][i] = rgb;
			}
		}
		argbTint = tint;
	}

	/** Per channel: stored (linear) byte to the byte the game draws. Default is the plain sRGB-ish encode. */
	private final int[][] lut = {encode(1 / 2.2f, 1f), encode(1 / 2.2f, 1f), encode(1 / 2.2f, 1f)};

	private static int[] encode(float exponent, float mul) {
		// The Builder's colours are linear; Minecraft draws vertex colour as it is, so encode once.
		int[] t = new int[256];
		for (int i = 0; i < 256; i++) t[i] = Math.min(255, Math.round((float) Math.pow(i / 255.0, exponent) * 255 * mul));
		return t;
	}

	/** MODMOBS2: the colour treatment of this model: encode exponent (1/2.2 is the sRGB-like default; lower is brighter) and a multiplier per channel. */
	public void style(float exponent, float mulR, float mulG, float mulB) {
		lut[0] = encode(exponent, mulR);
		lut[1] = encode(exponent, mulG);
		lut[2] = encode(exponent, mulB);
		argbTint = Float.NaN;
	}
}
