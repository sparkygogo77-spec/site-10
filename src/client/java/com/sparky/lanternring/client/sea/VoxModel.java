package com.sparky.lanternring.client.sea;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A blocky creature: cubes on joints, coloured face by face, some of them lit from inside (tools/vox_mob.py writes the
 * file). Faces are kept as a corner, two sizes and a colour, so a whole megalodon is worked out with a few sums per face.
 */
public final class VoxModel {
	record Clip(String name, float seconds, boolean loop, float fps, int keys, int[] node, int[] path, float[][] data) {
	}

	private final int n, levels;
	private final int[] parent, meshOf;
	private final float[] rest, now;
	private final int[] argb;
	private final boolean[] lit;
	/** Per level and mesh: side of a cube, then eight numbers a face: dir, colour, x, y, z, w, h. */
	private final float[][] cell;
	private final short[][][] faces;
	private final Map<String, Clip> clips = new HashMap<>();
	private final Matrix4f[] world;
	private final Matrix4f m = new Matrix4f();
	private final Quaternionf qa = new Quaternionf(), qb = new Quaternionf();
	private final Vector3f[] axis = {new Vector3f(), new Vector3f(), new Vector3f()}, normal = {new Vector3f(), new Vector3f(), new Vector3f()};

	public VoxModel(String name) {
		try (InputStream in = VoxModel.class.getResourceAsStream("/assets/lanternring/vox/" + name + ".vox")) {
			if (in == null) throw new IOException("missing model " + name);
			ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
			if (b.getInt() != 0x314D5856) throw new IOException("not a vox model: " + name);
			n = b.getShort() & 0xFFFF;
			parent = new int[n];
			meshOf = new int[n];
			rest = new float[n * 10];
			now = new float[n * 10];
			world = new Matrix4f[n];
			for (int i = 0; i < n; i++) {
				parent[i] = b.getShort();
				for (int k = 0; k < 10; k++) rest[i * 10 + k] = b.getFloat();
				meshOf[i] = (b.getShort() & 0xFFFF) - 1;
				world[i] = new Matrix4f();
			}
			argb = new int[b.getShort() & 0xFFFF];
			lit = new boolean[argb.length];
			for (int i = 0; i < argb.length; i++) {
				argb[i] = 0xFF000000 | (b.get() & 0xFF) << 16 | (b.get() & 0xFF) << 8 | b.get() & 0xFF;
				lit[i] = b.get() > 0;
			}
			levels = b.get();
			int meshes = b.getShort() & 0xFFFF;
			cell = new float[levels][meshes];
			faces = new short[levels][meshes][];
			for (int l = 0; l < levels; l++) {
				for (int k = 0; k < meshes; k++) {
					cell[l][k] = b.getFloat();
					b.position(b.position() + 12);
					short[] f = new short[b.getInt() * 7];
					for (int i = 0; i < f.length; i += 7) {
						f[i] = b.get();
						f[i + 1] = (short) (b.get() & 0xFF);
						for (int j = 2; j < 5; j++) f[i + j] = b.getShort();
						f[i + 5] = (short) (b.get() & 0xFF);
						f[i + 6] = (short) (b.get() & 0xFF);
					}
					faces[l][k] = f;
				}
			}
			int count = b.getShort() & 0xFFFF;
			for (int c = 0; c < count; c++) {
				byte[] nm = new byte[b.get() & 0xFF];
				b.get(nm);
				float seconds = b.getFloat();
				boolean loop = b.get() != 0;
				float fps = b.getFloat();
				int keys = b.getShort() & 0xFFFF, chans = b.getShort() & 0xFFFF;
				Clip clip = new Clip(new String(nm), seconds, loop, fps, keys, new int[chans], new int[chans], new float[chans][]);
				for (int h = 0; h < chans; h++) {
					clip.node[h] = b.getShort() & 0xFFFF;
					int path = clip.path[h] = b.get();
					float[] v = new float[keys * (path == 1 ? 4 : 3)];
					if (path == 1) for (int i = 0; i < v.length; i++) v[i] = b.getShort() / 32767f;
					else {
						float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()}, sc = {b.getFloat(), b.getFloat(), b.getFloat()};
						for (int i = 0; i < v.length; i++) v[i] = lo[i % 3] + (b.getShort() & 0xFFFF) * sc[i % 3];
					}
					clip.data[h] = v;
				}
				clips.put(clip.name, clip);
			}
		} catch (IOException e) {
			throw new IllegalStateException("could not load " + name, e);
		}
	}

	public boolean has(String clip) {
		return clips.containsKey(clip);
	}

	public int faceCount(int level) {
		int sum = 0;
		for (short[] f : faces[Math.min(level, levels - 1)]) sum += f.length / 7;
		return sum;
	}

	private @Nullable Clip find(String name) {
		Clip c = clips.get(name);
		if (c != null || name.equals("death")) return c;
		c = clips.get(name.equals("fast") || name.equals("glide") ? "swim" : name.equals("walk") ? "crawl" : "idle");
		return c != null ? c : clips.get(clips.containsKey("swim") ? "swim" : "walk");
	}

	/** Poses the animal: clip {@code a} at {@code ta} seconds, faded by {@code keep} toward where clip {@code from} had it. */
	public void pose(String a, float ta, String from, float tf, float keep) {
		System.arraycopy(rest, 0, now, 0, now.length);
		Clip c = find(a), f = keep > 0 && !from.isEmpty() ? find(from) : null;
		if (f != null) apply(f, tf, 1);
		if (f != null && c != null && c != f) {   // joints only the old clip moved go home as it fades
			for (int h = 0; h < f.node.length; h++) blendRest(f.node[h], f.path[h], 1 - keep);
		}
		if (c != null) apply(c, ta, f == null ? 1 : 1 - keep);
		for (int i = 0; i < n; i++) {
			int o = i * 10;
			if (parent[i] >= 0) world[i].set(world[parent[i]]);
			else world[i].identity();
			world[i].translate(now[o], now[o + 1], now[o + 2]).rotate(qa.set(now[o + 3], now[o + 4], now[o + 5], now[o + 6]).normalize()).scale(now[o + 7], now[o + 8], now[o + 9]);
		}
	}

	private void blendRest(int node, int path, float w) {
		int o = node * 10 + (path == 0 ? 0 : path == 1 ? 3 : 7);
		if (path == 1) {
			qa.set(now[o], now[o + 1], now[o + 2], now[o + 3]).slerp(qb.set(rest[o], rest[o + 1], rest[o + 2], rest[o + 3]), w);
			put(o);
		} else for (int k = 0; k < 3; k++) now[o + k] += (rest[o + k] - now[o + k]) * w;
	}

	private void put(int o) {
		now[o] = qa.x;
		now[o + 1] = qa.y;
		now[o + 2] = qa.z;
		now[o + 3] = qa.w;
	}

	private void apply(Clip c, float t, float w) {
		t = c.loop ? t % c.seconds : Math.min(t, c.seconds);
		float at = Math.max(0, t) * c.fps;
		int k0 = Math.min(c.keys - 1, (int) at), k1 = Math.min(c.keys - 1, k0 + 1);
		float f = at - k0;
		for (int h = 0; h < c.node.length; h++) {
			float[] v = c.data[h];
			int path = c.path[h], o = c.node[h] * 10 + (path == 0 ? 0 : path == 1 ? 3 : 7);
			if (path == 1) {
				// Keys are close together, so a straight blend then a normalise is as good as a slerp and far cheaper.
				float x = v[k0 * 4] + (v[k1 * 4] - v[k0 * 4]) * f, y = v[k0 * 4 + 1] + (v[k1 * 4 + 1] - v[k0 * 4 + 1]) * f;
				float z = v[k0 * 4 + 2] + (v[k1 * 4 + 2] - v[k0 * 4 + 2]) * f, q = v[k0 * 4 + 3] + (v[k1 * 4 + 3] - v[k0 * 4 + 3]) * f;
				if (w >= 1) qa.set(x, y, z, q);
				else qa.set(now[o], now[o + 1], now[o + 2], now[o + 3]).slerp(qb.set(x, y, z, q).normalize(), w);
				put(o);
			} else {
				for (int k = 0; k < 3; k++) {
					float s = v[k0 * 3 + k] + (v[k1 * 3 + k] - v[k0 * 3 + k]) * f;
					now[o + k] += (s - now[o + k]) * w;
				}
			}
		}
	}

	/** Which size of cube to draw: {@code pixels} is how tall one big cube of the model is on a 1080p screen. */
	public int level(double distance, float zoom, float size) {
		double d = distance / zoom / Math.max(0.35, size);
		return Math.min(levels - 1, d < 17 ? 0 : d < 42 ? 1 : 2);
	}

	/** Writes every face; {@code tint} is 0xRRGGBB. Lit faces ignore the dark. */
	public void draw(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint, int level) {
		int tr = tint >> 16 & 255, tg = tint >> 8 & 255, tb = tint & 255;
		int[] col = argb;
		if (tint != 0xFFFFFF) {
			col = new int[argb.length];
			for (int i = 0; i < col.length; i++) col[i] = 0xFF000000 | Math.min(255, (argb[i] >> 16 & 255) * tr / 128) << 16 | Math.min(255, (argb[i] >> 8 & 255) * tg / 128) << 8 | Math.min(255, (argb[i] & 255) * tb / 128);
		}
		for (int i = 0; i < n; i++) {
			if (meshOf[i] < 0) continue;
			short[] f = faces[level][meshOf[i]];
			if (f.length == 0) continue;
			float s = cell[level][meshOf[i]];
			m.set(pose.pose()).rotateY((float) Math.PI).mul(world[i]);   // the models look to -z, the game's animals to +z
			for (int k = 0; k < 3; k++) {
				axis[k].set(k == 0 ? s : 0, k == 1 ? s : 0, k == 2 ? s : 0);
				m.transformDirection(axis[k]);
			}
			if (axis[0].lengthSquared() < 1e-8f) continue;
			for (int k = 0; k < 3; k++) {
				Vector3f a = axis[(k + 1) % 3], b = axis[(k + 2) % 3];
				a.cross(b, normal[k]).normalize();
			}
			float ox = m.m30(), oy = m.m31(), oz = m.m32();
			for (int q = 0; q < f.length; q += 7) {
				int dir = f[q], ax = dir >> 1, u = (ax + 1) % 3, v = (ax + 2) % 3;
				boolean up = (dir & 1) == 0;
				float cx = f[q + 2], cy = f[q + 3], cz = f[q + 4];
				if (up) {
					if (ax == 0) cx++;
					else if (ax == 1) cy++;
					else cz++;
				}
				float x = ox + axis[0].x * cx + axis[1].x * cy + axis[2].x * cz, y = oy + axis[0].y * cx + axis[1].y * cy + axis[2].y * cz, z = oz + axis[0].z * cx + axis[1].z * cy + axis[2].z * cz;
				int w = f[q + 5], h = f[q + 6], c = f[q + 1];
				float ux = axis[u].x * w, uy = axis[u].y * w, uz = axis[u].z * w, vx = axis[v].x * h, vy = axis[v].y * h, vz = axis[v].z * h;
				float sign = up ? 1 : -1, nx = normal[ax].x * sign, ny = normal[ax].y * sign, nz = normal[ax].z * sign;
				int l = lit[c] ? LightCoordsUtil.FULL_BRIGHT : light, rgb = lit[c] ? argb[c] : col[c];
				corner(vc, x, y, z, rgb, l, overlay, nx, ny, nz);
				if (up) corner(vc, x + ux, y + uy, z + uz, rgb, l, overlay, nx, ny, nz);
				else corner(vc, x + vx, y + vy, z + vz, rgb, l, overlay, nx, ny, nz);
				corner(vc, x + ux + vx, y + uy + vy, z + uz + vz, rgb, l, overlay, nx, ny, nz);
				if (up) corner(vc, x + vx, y + vy, z + vz, rgb, l, overlay, nx, ny, nz);
				else corner(vc, x + ux, y + uy, z + uz, rgb, l, overlay, nx, ny, nz);
			}
		}
	}

	private static void corner(VertexConsumer vc, float x, float y, float z, int rgb, int light, int overlay, float nx, float ny, float nz) {
		vc.addVertex(x, y, z, rgb, 0.5f, 0.5f, overlay, light, nx, ny, nz);
	}

	static int overlay(boolean hurt) {
		return hurt ? OverlayTexture.pack(0, 3) : OverlayTexture.NO_OVERLAY;
	}
}
