package com.sparky.lanternring.wound;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * 🩸 BULLETWOUND: one of J's packed models (.ktm: node tree, boxes, clips), read and posed on either side. The server poses
 * the same skeleton the client draws, so a bullet meets the body where it is seen. The client's TexModel adds the pictures.
 */
public final class Rig {
	/** A clip: channels per node (0 move, 1 turn, 2 size). */
	public static final class Clip {
		public final String name;
		public final float seconds;
		final int[] chan;
		final float[][] times, vals;

		Clip(String name, float seconds, int[] chan, float[][] times, float[][] vals) {
			this.name = name;
			this.seconds = seconds;
			this.chan = chan;
			this.times = times;
			this.vals = vals;
		}
	}

	/** What to play: clip {@code name} at {@code t} seconds, mixed toward from {@code from} at {@code fromT} while {@code mix} is under 1. */
	public record Play(String name, float t, boolean loop, String from, float fromT, boolean fromLoop, float mix) {
		public static Play of(String name, float t, boolean loop) {
			return new Play(name, t, loop, null, 0, false, 1);
		}
	}

	/** Changes a node's pose after its clip: {@code trs} is its move (0-2), turn (3-6) and size (7-9) under its parent. */
	public interface Mod {
		void apply(int node, String name, float[] trs);
	}

	/** One mesh in its node's own space. */
	public record Mesh(float[] pos, float[] uv, float[] nor, short[] idx, float[] box) {
	}

	private static final Map<String, Rig> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

	public final String id;
	public final int n;
	public final int[] parent, order, meshOf;
	public final String[] names;
	public final float[] rest;
	public final Mesh[] mesh;
	private final Map<String, Clip> clips = new HashMap<>();

	public static Rig get(String id) {
		return CACHE.computeIfAbsent(id, Rig::new);
	}

	private Rig(String id) {
		this.id = id;
		String path = "/assets/lanternring/ktm/" + id + ".ktm";
		try (InputStream in = Rig.class.getResourceAsStream(path)) {
			if (in == null) throw new IOException("missing " + path);
			ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
			if (b.getInt() != 0x314D544B) throw new IOException("not a ktm");
			n = b.getShort() & 0xFFFF;
			parent = new int[n];
			meshOf = new int[n];
			names = new String[n];
			rest = new float[n * 10];
			for (int i = 0; i < n; i++) {
				parent[i] = b.getShort();
				for (int k = 0; k < 10; k++) rest[i * 10 + k] = b.getFloat();
				meshOf[i] = (b.getShort() & 0xFFFF) - 1;
				names[i] = name(b);
			}
			mesh = new Mesh[b.getShort() & 0xFFFF];
			for (int m = 0; m < mesh.length; m++) {
				float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()}, st = {b.getFloat(), b.getFloat(), b.getFloat()};
				int vc = b.getInt(), tc = b.getInt();
				float[] p = new float[vc * 3], u = new float[vc * 2], nm = new float[vc * 3];
				float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
				for (int v = 0; v < p.length; v++) {
					p[v] = (b.getShort() & 0xFFFF) * st[v % 3] + lo[v % 3];
					box[v % 3] = Math.min(box[v % 3], p[v]);
					box[3 + v % 3] = Math.max(box[3 + v % 3], p[v]);
				}
				for (int v = 0; v < u.length; v++) u[v] = b.getFloat();
				for (int v = 0; v < nm.length; v++) nm[v] = b.get() / 127f;
				short[] ix = new short[tc * 3];
				for (int i = 0; i < ix.length; i++) ix[i] = b.getShort();
				mesh[m] = new Mesh(p, u, nm, ix, box);
			}
			int cc = b.getShort() & 0xFFFF;
			for (int c = 0; c < cc; c++) {
				String cn = name(b);
				float dur = b.getFloat();
				int chs = b.getShort() & 0xFFFF;
				int[] chan = new int[n * 3];
				java.util.Arrays.fill(chan, -1);
				float[][] tm = new float[chs][], vl = new float[chs][];
				for (int k = 0; k < chs; k++) {
					int node = b.getShort() & 0xFFFF, pth = b.get(), keys = b.getShort() & 0xFFFF;
					float[] t = new float[keys], v = new float[keys * (pth == 1 ? 4 : 3)];
					for (int i = 0; i < keys; i++) t[i] = b.getFloat();
					for (int i = 0; i < v.length; i++) v[i] = b.getFloat();
					tm[k] = t;
					vl[k] = v;
					chan[node * 3 + pth] = k;
				}
				clips.put(cn, new Clip(cn, dur, chan, tm, vl));
			}
		} catch (IOException e) {
			throw new IllegalStateException("could not load " + path, e);
		}
		order = new int[n];
		boolean[] done = new boolean[n];
		for (int k = 0; k < n; ) for (int i = 0; i < n; i++) if (!done[i] && (parent[i] < 0 || done[parent[i]])) {
			done[i] = true;
			order[k++] = i;
		}
	}

	private static String name(ByteBuffer b) {
		byte[] nb = new byte[b.get() & 0xFF];
		b.get(nb);
		return new String(nb, StandardCharsets.UTF_8);
	}

	public Clip clip(String name) {
		return name == null ? null : clips.get(name);
	}

	/** The clip's length in seconds (0 when the model has none by that name). */
	public float seconds(String name) {
		Clip c = clip(name);
		return c == null ? 0 : c.seconds;
	}

	public int node(String name) {
		for (int i = 0; i < n; i++) if (names[i].equals(name)) return i;
		return -1;
	}

	/** A node's mesh box in its own space {x0 y0 z0 x1 y1 z1}, or null. */
	public float[] box(int node) {
		return node < 0 || meshOf[node] < 0 ? null : mesh[meshOf[node]].box;
	}

	private void sample(Clip c, float t, boolean loop, int node, float[] out, Quaternionf qa, Quaternionf qb) {
		System.arraycopy(rest, node * 10, out, 0, 10);
		if (c == null) return;
		if (c.seconds > 0) t = loop ? ((t % c.seconds) + c.seconds) % c.seconds : Math.max(0, Math.min(t, c.seconds));
		for (int path = 0; path < 3; path++) {
			int ch = c.chan[node * 3 + path];
			if (ch < 0) continue;
			float[] ts = c.times[ch], vs = c.vals[ch];
			int w = path == 1 ? 4 : 3, off = path == 0 ? 0 : path == 1 ? 3 : 7, lo = 0, hi = ts.length;
			while (lo < hi) { // the first key at or after t
				int mid = (lo + hi) >>> 1;
				if (ts[mid] < t) lo = mid + 1;
				else hi = mid;
			}
			if (hi == 0) System.arraycopy(vs, 0, out, off, w);
			else if (hi >= ts.length) System.arraycopy(vs, (ts.length - 1) * w, out, off, w);
			else {
				float f = (t - ts[hi - 1]) / Math.max(ts[hi] - ts[hi - 1], 1e-6f);
				int a = (hi - 1) * w, b = hi * w;
				if (path == 1) {
					put(qa.set(vs[a], vs[a + 1], vs[a + 2], vs[a + 3]).slerp(qb.set(vs[b], vs[b + 1], vs[b + 2], vs[b + 3]), f), out);
				} else for (int k = 0; k < 3; k++) out[off + k] = vs[a + k] + (vs[b + k] - vs[a + k]) * f;
			}
		}
	}

	private static void put(Quaternionf q, float[] trs) {
		trs[3] = q.x;
		trs[4] = q.y;
		trs[5] = q.z;
		trs[6] = q.w;
	}

	/** Every node's place in model space for this moment, written into {@code world} (made once with {@link #frames}). */
	public void pose(Play play, Mod mod, Matrix4f[] world) {
		Quaternionf qa = new Quaternionf(), qb = new Quaternionf();
		float[] s1 = new float[10], s2 = new float[10];
		Clip a = play == null ? null : clip(play.name), b = play == null || play.mix >= 1 ? null : clip(play.from);
		for (int node : order) {
			sample(a, play == null ? 0 : play.t, play != null && play.loop, node, s1, qa, qb);
			if (b != null) {
				sample(b, play.fromT, play.fromLoop, node, s2, qa, qb);
				for (int k = 0; k < 3; k++) {
					s1[k] = s2[k] + (s1[k] - s2[k]) * play.mix;
					s1[7 + k] = s2[7 + k] + (s1[7 + k] - s2[7 + k]) * play.mix;
				}
				put(qa.set(s2[3], s2[4], s2[5], s2[6]).slerp(qb.set(s1[3], s1[4], s1[5], s1[6]), play.mix), s1);
			}
			if (mod != null) mod.apply(node, names[node], s1);
			Matrix4f w = world[node];
			if (parent[node] >= 0) w.set(world[parent[node]]);
			else w.identity();
			w.translate(s1[0], s1[1], s1[2]).rotate(qa.set(s1[3], s1[4], s1[5], s1[6]).normalize()).scale(s1[7], s1[8], s1[9]);
		}
	}

	public Matrix4f[] frames() {
		Matrix4f[] w = new Matrix4f[n];
		for (int i = 0; i < n; i++) w[i] = new Matrix4f();
		return w;
	}
}
