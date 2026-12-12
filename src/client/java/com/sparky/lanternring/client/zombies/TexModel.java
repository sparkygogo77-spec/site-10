package com.sparky.lanternring.client.zombies;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.LanternRing;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🧟 KINO: one of J's textured Builder models (a gun, a zombie), packed by {@code tools/glb_to_ktm.py}: the same boxes, the
 * same pixels and the same clips as in the Builder, on their node tree. Drawn in the model's own space (glTF, Y up); the
 * caller turns it. Posing happens while it is drawn, so one model can be on screen many times at different moments.
 */
public final class TexModel {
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

	private static final Map<String, TexModel> CACHE = new HashMap<>();

	public final String id;
	public final Identifier texture, glow;
	private final int n;
	private final int[] parent, order, meshOf;
	private final String[] names;
	private final float[] rest;
	private final float[][] pos, uv, nor;
	private final short[][] idx;
	private final Map<String, Clip> clips = new HashMap<>();

	private final Matrix4f[] world;
	private final Matrix4f tmp = new Matrix4f();
	private final Quaternionf qa = new Quaternionf(), qb = new Quaternionf();
	private final Vector3f ps = new Vector3f(), ns = new Vector3f();
	private final float[] s1 = new float[10], s2 = new float[10];

	public static TexModel get(String id) {
		return CACHE.computeIfAbsent(id, TexModel::new);
	}

	private TexModel(String id) {
		this.id = id;
		texture = LanternRing.id("textures/ktm/" + id + ".png");
		Identifier g = null;
		try (InputStream e = TexModel.class.getResourceAsStream("/assets/lanternring/textures/ktm/" + id + "_e.png")) {
			if (e != null) g = LanternRing.id("textures/ktm/" + id + "_e.png");
		} catch (IOException ignored) {
			/* no glow picture */
		}
		glow = g;
		String path = "/assets/lanternring/ktm/" + id + ".ktm";
		try (InputStream in = TexModel.class.getResourceAsStream(path)) {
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
			int mc = b.getShort() & 0xFFFF;
			pos = new float[mc][];
			uv = new float[mc][];
			nor = new float[mc][];
			idx = new short[mc][];
			for (int m = 0; m < mc; m++) {
				float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()}, st = {b.getFloat(), b.getFloat(), b.getFloat()};
				int vc = b.getInt(), tc = b.getInt();
				float[] p = new float[vc * 3], u = new float[vc * 2], nm = new float[vc * 3];
				for (int v = 0; v < p.length; v++) p[v] = (b.getShort() & 0xFFFF) * st[v % 3] + lo[v % 3];
				for (int v = 0; v < u.length; v++) u[v] = b.getFloat();
				for (int v = 0; v < nm.length; v++) nm[v] = b.get() / 127f;
				short[] ix = new short[tc * 3];
				for (int i = 0; i < ix.length; i++) ix[i] = b.getShort();
				pos[m] = p;
				uv[m] = u;
				nor[m] = nm;
				idx[m] = ix;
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
		world = new Matrix4f[n];
		for (int i = 0; i < n; i++) world[i] = new Matrix4f();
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

	private void sample(Clip c, float t, boolean loop, int node, float[] out) {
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
					qa.set(vs[a], vs[a + 1], vs[a + 2], vs[a + 3]).slerp(qb.set(vs[b], vs[b + 1], vs[b + 2], vs[b + 3]), f);
					out[3] = qa.x;
					out[4] = qa.y;
					out[5] = qa.z;
					out[6] = qa.w;
				} else for (int k = 0; k < 3; k++) out[off + k] = vs[a + k] + (vs[b + k] - vs[a + k]) * f;
			}
		}
	}

	private void pose(Play play) {
		Clip a = play == null ? null : clip(play.name), b = play == null || play.mix >= 1 ? null : clip(play.from);
		for (int node : order) {
			sample(a, play == null ? 0 : play.t, play != null && play.loop, node, s1);
			if (b != null) {
				sample(b, play.fromT, play.fromLoop, node, s2);
				for (int k = 0; k < 3; k++) {
					s1[k] = s2[k] + (s1[k] - s2[k]) * play.mix;
					s1[7 + k] = s2[7 + k] + (s1[7 + k] - s2[7 + k]) * play.mix;
				}
				qa.set(s2[3], s2[4], s2[5], s2[6]).slerp(qb.set(s1[3], s1[4], s1[5], s1[6]), play.mix);
				s1[3] = qa.x;
				s1[4] = qa.y;
				s1[5] = qa.z;
				s1[6] = qa.w;
			}
			Matrix4f w = world[node];
			if (parent[node] >= 0) w.set(world[parent[node]]);
			else w.identity();
			w.translate(s1[0], s1[1], s1[2]).rotate(qa.set(s1[3], s1[4], s1[5], s1[6]).normalize()).scale(s1[7], s1[8], s1[9]);
		}
	}

	/** Where a node (a muzzle, a hand) sits for this moment, in model space. */
	public Vector3f nodeAt(String name, Play play) {
		pose(play);
		for (int i = 0; i < n; i++) if (names[i].equals(name)) return world[i].getTranslation(new Vector3f());
		return new Vector3f();
	}

	/** Draws the model posed for {@code play} in the space {@code stack} is in; its glow picture is drawn over it, full bright. */
	public void submit(PoseStack stack, SubmitNodeCollector collector, Play play, int light, int overlay, int tint) {
		submit(stack, collector, play, light, overlay, tint, true);
	}

	/** The same, its lamps out when {@code lit} is false (a machine without power). */
	public void submit(PoseStack stack, SubmitNodeCollector collector, Play play, int light, int overlay, int tint, boolean lit) {
		collector.submitCustomGeometry(stack, RenderTypes.entityCutout(texture), (p, vc) -> draw(p, vc, play, light, overlay, tint));
		if (glow != null && lit) collector.submitCustomGeometry(stack, RenderTypes.eyes(glow), (p, vc) -> draw(p, vc, play, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF));
	}

	private float[] bounds;

	/** The model's box at rest: least x, y, z, most x, y, z, its flash and flying case left out. */
	public float[] bounds() {
		if (bounds != null) return bounds;
		pose(null);
		float[] b = {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f};
		Vector3f v = new Vector3f();
		for (int node = 0; node < n; node++) {
			int m = meshOf[node];
			if (m < 0 || names[node].contains("flash") || names[node].contains("casing") || Math.abs(world[node].determinant3x3()) < 1e-30f) continue;
			for (int i = 0; i < pos[m].length; i += 3) {
				world[node].transformPosition(v.set(pos[m][i], pos[m][i + 1], pos[m][i + 2]));
				for (int k = 0; k < 3; k++) {
					b[k] = Math.min(b[k], v.get(k));
					b[k + 3] = Math.max(b[k + 3], v.get(k));
				}
			}
		}
		return bounds = b;
	}

	private void draw(PoseStack.Pose pose, VertexConsumer vc, Play play, int light, int overlay, int tint) {
		pose(play);
		for (int node = 0; node < n; node++) {
			int m = meshOf[node];
			if (m < 0) continue;
			tmp.set(world[node]);
			// A part sized to nothing (the muzzle flash between shots) is not drawn.
			if (Math.abs(tmp.determinant3x3()) < 1e-30f) continue;
			short[] ix = idx[m];
			for (int t = 0; t < ix.length; t += 3) {
				vertex(pose, vc, m, ix[t] & 0xFFFF, light, overlay, tint);
				vertex(pose, vc, m, ix[t + 1] & 0xFFFF, light, overlay, tint);
				vertex(pose, vc, m, ix[t + 2] & 0xFFFF, light, overlay, tint);
				vertex(pose, vc, m, ix[t + 2] & 0xFFFF, light, overlay, tint);
			}
		}
	}

	private void vertex(PoseStack.Pose pose, VertexConsumer vc, int m, int i, int light, int overlay, int tint) {
		float[] p = pos[m], nm = nor[m], u = uv[m];
		tmp.transformPosition(ps.set(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]));
		tmp.transformDirection(ns.set(nm[i * 3], nm[i * 3 + 1], nm[i * 3 + 2])).normalize();
		vc.addVertex(pose, ps.x, ps.y, ps.z).setColor(tint).setUv(u[i * 2], u[i * 2 + 1]).setOverlay(overlay).setLight(light).setNormal(pose, ns.x, ns.y, ns.z);
	}
}
