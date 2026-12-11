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
	private final short[][] idx;
	public final Clip[] clips;

	// scratch (one model is drawn on the render thread only)
	private final float[] local;
	private final Matrix4f[] world;
	private final Matrix4f tmp = new Matrix4f();
	private final Quaternionf qa = new Quaternionf(), qb = new Quaternionf();
	private final Vector3f va = new Vector3f(), vb = new Vector3f(), sa = new Vector3f(), sb = new Vector3f(), ps = new Vector3f(), ns = new Vector3f();

	private LmobModel(int n, int[] parent, float[] rest, int[] meshOf, float[][] pos, float[][] nor, byte[][] col, short[][] idx, Clip[] clips) {
		this.n = n;
		this.parent = parent;
		this.rest = rest;
		this.meshOf = meshOf;
		this.pos = pos;
		this.nor = nor;
		this.col = col;
		this.idx = idx;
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
			if (b.getInt() != 0x31424D4C) throw new IOException("not an lmob");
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
			short[][] idx = new short[mc][];
			for (int m = 0; m < mc; m++) {
				float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()};
				float[] sc = {b.getFloat(), b.getFloat(), b.getFloat()};
				int vc = b.getInt(), tc = b.getInt();
				float[] p = new float[vc * 3];
				for (int v = 0; v < vc * 3; v++) p[v] = (b.getShort() + 32768) * sc[v % 3] + lo[v % 3];
				byte[] c = new byte[vc * 3];
				b.get(c);
				short[] ix = new short[tc * 3];
				for (int i = 0; i < ix.length; i++) ix[i] = b.getShort();
				pos[m] = p;
				col[m] = c;
				idx[m] = ix;
				nor[m] = normals(p, ix);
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
					for (int k = 0; k < keys; k++) t[k] = b.getFloat();
					int w = path == 1 ? 4 : 3;
					float[] v = new float[keys * w];
					for (int k = 0; k < v.length; k++) v[k] = b.getFloat();
					tm[c] = t;
					vl[c] = v;
					chan[node * 3 + path] = c;
				}
				clips[ci] = new Clip(new String(nb), dur, chan, tm, vl);
			}
			return new LmobModel(n, parent, rest, meshOf, pos, nor, col, idx, clips);
		} catch (IOException e) {
			throw new IllegalStateException("could not load " + resource, e);
		}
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
			Matrix4f w = world[node];
			if (parent[node] >= 0) w.set(world[parent[node]]);
			else w.identity();
			w.translate(r[0], r[1], r[2]).rotate(qa.set(r[3], r[4], r[5], r[6]).normalize()).scale(r[7], r[8], r[9]);
		}
	}

	/** Writes every part's triangles (as degenerate quads) through vc; call after {@link #pose}. */
	public void draw(PoseStack.Pose pose, VertexConsumer vc, int light, float tint) {
		for (int node = 0; node < n; node++) {
			int m = meshOf[node];
			if (m < 0) continue;
			// glTF (x, y up, -z forward) to Minecraft (x, y up, +z forward): turn half a circle about Y.
			tmp.rotationY((float) Math.PI).mul(world[node]);
			float[] p = pos[m], nm = nor[m];
			byte[] c = col[m];
			short[] ix = idx[m];
			for (int t = 0; t < ix.length; t += 3) {
				int i0 = ix[t] & 0xFFFF, i1 = ix[t + 1] & 0xFFFF, i2 = ix[t + 2] & 0xFFFF;
				vertex(pose, vc, p, nm, c, i0, light, tint);
				vertex(pose, vc, p, nm, c, i1, light, tint);
				vertex(pose, vc, p, nm, c, i2, light, tint);
				vertex(pose, vc, p, nm, c, i2, light, tint);
			}
		}
	}

	private void vertex(PoseStack.Pose pose, VertexConsumer vc, float[] p, float[] nm, byte[] c, int i, int light, float tint) {
		ps.set(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]);
		tmp.transformPosition(ps);
		ns.set(nm[i * 3], nm[i * 3 + 1], nm[i * 3 + 2]);
		tmp.transformDirection(ns).normalize();
		int r = Math.min(255, Math.round(lut[0][c[i * 3] & 0xFF] * tint)), g = Math.min(255, Math.round(lut[1][c[i * 3 + 1] & 0xFF] * tint)), b = Math.min(255, Math.round(lut[2][c[i * 3 + 2] & 0xFF] * tint));
		vc.addVertex(pose, ps.x, ps.y, ps.z).setColor(r, g, b, 255).setUv(0.5f, 0.5f)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, ns.x, ns.y, ns.z);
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
	}
}
