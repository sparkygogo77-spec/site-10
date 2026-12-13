package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.client.mixin.ModelPartAccessor;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HeadGrid;
import com.sparky.lanternring.wound.Rig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: a drawn part of a body cut up: the head into its 64 blocks (each with its own skin outside and raw inside
 * where its neighbour is gone), a trunk with a side caved in, a limb that ends early. Works on J's packed models and on the
 * game's own ones alike: both become flat pieces with the skin's picture on them, cut along planes, so every pixel stays
 * where it was.
 */
public final class Cut {
	/** Floats a corner has: place 3, picture 2, normal 3. */
	private static final int W = 8;

	/** Corners four by four, ready to draw. */
	public static record Quads(float[] v) {
		public void draw(Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint) {
			Vector3f p = new Vector3f(), n = new Vector3f();
			for (int i = 0; i < v.length; i += W) {
				p.set(v[i], v[i + 1], v[i + 2]);
				n.set(v[i + 5], v[i + 6], v[i + 7]);
				if (at != null) {
					at.transformPosition(p);
					at.transformDirection(n).normalize();
				}
				vc.addVertex(pose, p.x, p.y, p.z).setColor(tint).setUv(v[i + 3], v[i + 4]).setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
			}
		}

		boolean empty() {
			return v.length == 0;
		}
	}

	private Cut() {
	}

	/* ---------------- the pieces ---------------- */

	/** A part's skin as flat pieces, each its corners' floats one after the other. {@code flip}: the game's own models hang upside down (y down, left on +x). */
	public record Skin(List<float[]> polys, float[] box, boolean flip) {
	}

	/** A skin from pieces of any model: corners of place 3, picture 2, normal 3 each; its box goes round them all. */
	public static Skin skin(List<float[]> polys) {
		float[] b = {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f};
		for (float[] p : polys) for (int i = 0; i < p.length; i += W) for (int k = 0; k < 3; k++) {
			b[k] = Math.min(b[k], p[i + k]);
			b[3 + k] = Math.max(b[3 + k], p[i + k]);
		}
		return new Skin(polys, b, false);
	}

	static Skin of(Rig rig, int node, boolean mainBox) {
		Rig.Mesh m = rig.mesh[rig.meshOf[node]];
		List<float[]> out = new ArrayList<>();
		short[] ix = m.idx();
		for (int t = 0; t < ix.length; t += 3) {
			float[] p = new float[3 * W];
			for (int k = 0; k < 3; k++) {
				int i = ix[t + k] & 0xFFFF;
				System.arraycopy(m.pos(), i * 3, p, k * W, 3);
				System.arraycopy(m.uv(), i * 2, p, k * W + 3, 2);
				System.arraycopy(m.nor(), i * 3, p, k * W + 5, 3);
			}
			out.add(p);
		}
		return new Skin(out, mainBox ? BodyMap.skull(rig, node) : m.box(), false);
	}

	/**
	 * A game model's part in blocks, with what hangs on it and shows (a hat, a sleeve, a nose); its box is its own biggest one.
	 * {@code brim}: its hat too (a hole goes on the head under it: most hats are clear pixels). Null when it has no boxes.
	 */
	public static Skin of(ModelPart part, boolean brim) {
		List<float[]> out = new ArrayList<>();
		float[] box = boxes(part, null, out);
		if (box == null) return null;
		hanging(part, new Matrix4f(), brim, out);
		return new Skin(out, box, true);
	}

	private static void hanging(ModelPart part, Matrix4f at, boolean brim, List<float[]> out) {
		((ModelPartAccessor) (Object) part).lanternring$children().forEach((name, c) -> {
			if (!c.visible || !WoundedModel.hangs(name) || !brim && name.startsWith("hat")) return;
			PartPose p = c.getInitialPose();
			Matrix4f m = new Matrix4f(at).translate(p.x() / 16, p.y() / 16, p.z() / 16).rotateZYX(p.zRot(), p.yRot(), p.xRot()).scale(p.xScale(), p.yScale(), p.zScale());
			boxes(c, m, out);
			hanging(c, m, brim, out);
		});
	}

	/** Every box of a part and of all below it, as the part stands at rest, moved by {@code at}. */
	public static void all(ModelPart part, Matrix4f at, List<float[]> out) {
		PartPose p = part.getInitialPose();
		Matrix4f m = new Matrix4f(at).translate(part.x / 16, part.y / 16, part.z / 16).rotateZYX(p.zRot(), p.yRot(), p.xRot());
		boxes(part, m, out);
		for (ModelPart c : ((ModelPartAccessor) (Object) part).lanternring$children().values()) all(c, m, out);
	}

	/** Adds a part's own boxes, moved by {@code at}; gives the biggest one. */
	private static float[] boxes(ModelPart part, Matrix4f at, List<float[]> out) {
		float[] box = null;
		float best = 0;
		Vector3f v = new Vector3f();
		for (ModelPart.Cube c : ((ModelPartAccessor) (Object) part).lanternring$cubes()) {
			for (ModelPart.Polygon g : c.polygons) {
				ModelPart.Vertex[] vs = g.vertices();
				float[] p = new float[vs.length * W];
				for (int k = 0; k < vs.length; k++) {
					p[k * W] = vs[k].worldX();
					p[k * W + 1] = vs[k].worldY();
					p[k * W + 2] = vs[k].worldZ();
					p[k * W + 3] = vs[k].u();
					p[k * W + 4] = vs[k].v();
					p[k * W + 5] = g.normal().x();
					p[k * W + 6] = g.normal().y();
					p[k * W + 7] = g.normal().z();
				}
				if (at != null) for (int i = 0; i < p.length; i += W) {
					at.transformPosition(v.set(p[i], p[i + 1], p[i + 2]));
					p[i] = v.x;
					p[i + 1] = v.y;
					p[i + 2] = v.z;
					at.transformDirection(v.set(p[i + 5], p[i + 6], p[i + 7])).normalize();
					p[i + 5] = v.x;
					p[i + 6] = v.y;
					p[i + 7] = v.z;
				}
				out.add(p);
			}
			float size = (c.maxX - c.minX) * (c.maxY - c.minY) * (c.maxZ - c.minZ);
			if (size > best) {
				best = size;
				box = new float[] {c.minX / 16, c.minY / 16, c.minZ / 16, c.maxX / 16, c.maxY / 16, c.maxZ / 16};
			}
		}
		return box;
	}

	/** What is on the {@code keepAbove} side of the plane where axis {@code k} is {@code at}. */
	private static List<float[]> half(List<float[]> in, int k, float at, boolean keepAbove) {
		List<float[]> out = new ArrayList<>();
		for (float[] p : in) {
			int n = p.length / W, keep = 0;
			for (int i = 0; i < n; i++) if (keepAbove ? p[i * W + k] >= at - 1e-6f : p[i * W + k] <= at + 1e-6f) keep++;
			if (keep == n) {
				// Lying in the cut itself it belongs to one side only: the one it faces away from.
				boolean flat = true;
				for (int i = 0; i < n; i++) flat &= Math.abs(p[i * W + k] - at) < 1e-6f;
				if (!flat || p[5 + k] < 0 == keepAbove) out.add(p);
				continue;
			}
			if (keep == 0) continue;
			List<float[]> c = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				int j = (i + 1) % n;
				float a = p[i * W + k] - at, b = p[j * W + k] - at;
				boolean ia = keepAbove ? a >= 0 : a <= 0, ib = keepAbove ? b >= 0 : b <= 0;
				if (ia) c.add(java.util.Arrays.copyOfRange(p, i * W, i * W + W));
				if (ia != ib) {
					float f = a / (a - b);
					float[] v = new float[W];
					for (int q = 0; q < W; q++) v[q] = p[i * W + q] + (p[j * W + q] - p[i * W + q]) * f;
					c.add(v);
				}
			}
			if (c.size() < 3) continue;
			float[] r = new float[c.size() * W];
			for (int i = 0; i < c.size(); i++) System.arraycopy(c.get(i), 0, r, i * W, W);
			out.add(r);
		}
		return out;
	}

	private static List<float[]> between(List<float[]> in, int k, float lo, float hi) {
		List<float[]> a = Float.isInfinite(lo) ? in : half(in, k, lo, true);
		return Float.isInfinite(hi) ? a : half(a, k, hi, false);
	}

	private static Quads quads(List<float[]> in) {
		int q = 0;
		for (float[] p : in) q += (p.length / W - 1) / 2;
		float[] out = new float[q * 4 * W];
		int o = 0;
		for (float[] p : in) {
			int n = p.length / W;
			for (int i = 1; i + 1 < n; i += 2) {
				for (int v : new int[] {0, i, i + 1, Math.min(i + 2, n - 1)}) {
					System.arraycopy(p, v * W, out, o, W);
					o += W;
				}
			}
		}
		return new Quads(out);
	}

	/* ---------------- the head ---------------- */

	/** A head in its 64 blocks: each one's skin, and for each of its six sides what is seen when the block beside it is gone. */
	static final class Head {
		final Quads[] skin = new Quads[64];
		final Quads[][] inside = new Quads[64][6];
		final Vector3f[] middle = new Vector3f[64];
		final float[] box;
		final boolean flip;

		Head(Skin s) {
			box = s.box;
			flip = s.flip;
			float inf = Float.POSITIVE_INFINITY;
			for (int x = 0; x < 4; x++) {
				float[] rx = range(0, x);
				List<float[]> a = between(s.polys, 0, rx[0] <= box[0] + 1e-5f ? -inf : rx[0], rx[1] >= box[3] - 1e-5f ? inf : rx[1]);
				for (int y = 0; y < 4; y++) {
					float[] ry = range(1, y);
					List<float[]> b = between(a, 1, ry[0] <= box[1] + 1e-5f ? -inf : ry[0], ry[1] >= box[4] - 1e-5f ? inf : ry[1]);
					for (int z = 0; z < 4; z++) {
						float[] rz = range(2, z);
						int i = HeadGrid.index(x, y, z);
						skin[i] = quads(between(b, 2, rz[0] <= box[2] + 1e-5f ? -inf : rz[0], rz[1] >= box[5] - 1e-5f ? inf : rz[1]));
						middle[i] = new Vector3f((rx[0] + rx[1]) / 2, (ry[0] + ry[1]) / 2, (rz[0] + rz[1]) / 2);
						for (int f = 0; f < 6; f++) inside[i][f] = raw(x, y, z, f, rx, ry, rz);
					}
				}
			}
		}

		/** Where block {@code i} along an axis lies in the part's own space: the grid's x and y run the other way in the game's models. */
		private float[] range(int k, int i) {
			int j = flip && k < 2 ? 3 - i : i;
			float a = box[k], d = (box[3 + k] - a) / 4;
			return new float[] {a + d * j, a + d * (j + 1)};
		}

		/** The raw side of a block: four pixels, bone at the skull's edge, brain in the upper middle, rot elsewhere. Sides: -x +x -y +y -z +z of the grid. */
		private Quads raw(int x, int y, int z, int f, float[] rx, float[] ry, float[] rz) {
			int k = f / 2, dir = f % 2 == 0 ? -1 : 1, real = flip && k < 2 ? -dir : dir;
			float[][] r = {rx, ry, rz};
			float at = real < 0 ? r[k][0] : r[k][1];
			int u = (k + 1) % 3, w = (k + 2) % 3;
			List<float[]> out = new ArrayList<>();
			int[] cell = {x, y, z};
			for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) {
				// The pixel's place in the 8 x 8 x 8 head, in the grid's own direction.
				int[] px = {cell[0] * 2, cell[1] * 2, cell[2] * 2};
				px[k] += dir > 0 ? 1 : 0;
				px[u] += flip && u < 2 ? 1 - a : a;
				px[w] += flip && w < 2 ? 1 - b : b;
				int edge = Math.min(Math.min(Math.min(px[0], 7 - px[0]), Math.min(px[2], 7 - px[2])), 7 - px[1]);
				int tile = edge == 0 ? WoundTex.BONE : px[1] >= 3 && edge >= 1 ? WoundTex.BRAIN : WoundTex.FLESH;
				float[] uv = WoundTex.pixel(tile, px[0] + px[1] * 3 + k * 5, px[2] + px[1] + k * 3);
				float du = (r[u][1] - r[u][0]) / 2, dw = (r[w][1] - r[w][0]) / 2;
				float[][] c = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
				float[] p = new float[4 * W];
				for (int q = 0; q < 4; q++) {
					int s = real > 0 ? q : 3 - q;
					p[q * W + k] = at;
					p[q * W + u] = r[u][0] + du * (a + c[s][0]);
					p[q * W + w] = r[w][0] + dw * (b + c[s][1]);
					p[q * W + 3] = uv[0];
					p[q * W + 4] = uv[1];
					p[q * W + 5 + k] = real;
				}
				out.add(p);
			}
			return quads(out);
		}

		/** The skin of every block in {@code show}. */
		void skin(long show, Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint) {
			for (int i = 0; i < 64; i++) if ((show >>> i & 1) != 0) skin[i].draw(at, pose, vc, light, overlay, tint);
		}

		/** The raw sides of every block in {@code show} where its neighbour is not in it. */
		void raw(long show, Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint) {
			for (int z = 0; z < 4; z++) for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) {
				int i = HeadGrid.index(x, y, z);
				if ((show >>> i & 1) == 0) continue;
				if (x > 0 && (show >>> i - 1 & 1) == 0) inside[i][0].draw(at, pose, vc, light, overlay, tint);
				if (x < 3 && (show >>> i + 1 & 1) == 0) inside[i][1].draw(at, pose, vc, light, overlay, tint);
				if (y > 0 && (show >>> i - 4 & 1) == 0) inside[i][2].draw(at, pose, vc, light, overlay, tint);
				if (y < 3 && (show >>> i + 4 & 1) == 0) inside[i][3].draw(at, pose, vc, light, overlay, tint);
				if (z > 0 && (show >>> i - 16 & 1) == 0) inside[i][4].draw(at, pose, vc, light, overlay, tint);
				if (z < 3 && (show >>> i + 16 & 1) == 0) inside[i][5].draw(at, pose, vc, light, overlay, tint);
			}
		}
	}

	/* ---------------- a limb that ends early ---------------- */

	/** A limb cut across: what is left above the cut, what came off below, and the raw end both show. */
	record Limb(Quads left, Quads off, Quads stump, Vector3f cut) {
	}

	/** {@code keep} is how much stays, from the top ({@link BodyMap#ELBOW}, {@link BodyMap#WRIST}). */
	static Limb limb(Skin s, float keep) {
		float top = s.flip ? s.box[1] : s.box[4], end = s.flip ? s.box[4] : s.box[1], at = top + (end - top) * keep;
		boolean upIsMore = !s.flip;
		Quads left = quads(half(s.polys, 1, at, upIsMore)), off = quads(half(s.polys, 1, at, !upIsMore));
		// The end: rot with a bone in the middle, seen from both sides, a little ragged.
		List<float[]> raw = new ArrayList<>();
		float x0 = s.box[0], z0 = s.box[2], dx = (s.box[3] - x0) / 4, dz = (s.box[5] - z0) / 4;
		for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) {
			boolean bone = (a == 1 || a == 2) && (b == 1 || b == 2);
			float out = (bone ? 0.05f : ((a * 7 + b * 5) % 3 - 1) * 0.012f) * (end > top ? 1 : -1);
			float[] uv = WoundTex.pixel(bone ? WoundTex.BONE : WoundTex.FLESH, a * 3 + 1, b * 3 + 2);
			for (int side = -1; side <= 1; side += 2) {
				float y = at + (side > 0 == end > top ? out : -out * 0.2f);
				float[][] c = side > 0 ? new float[][] {{0, 0}, {0, 1}, {1, 1}, {1, 0}} : new float[][] {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
				float[] p = new float[4 * W];
				for (int q = 0; q < 4; q++) {
					p[q * W] = x0 + dx * (a + c[q][0]);
					p[q * W + 1] = y;
					p[q * W + 2] = z0 + dz * (b + c[q][1]);
					p[q * W + 3] = uv[0];
					p[q * W + 4] = uv[1];
					p[q * W + 6] = side;
				}
				raw.add(p);
			}
		}
		return new Limb(left, off, quads(raw), new Vector3f((s.box[0] + s.box[3]) / 2, at, (s.box[2] + s.box[5]) / 2));
	}

	/** What came off a limb between two cuts ({@code from} the top on, {@code to} 1 is its end), with its raw top. */
	static Quads piece(Skin s, float from, float to) {
		if (to >= 1) return limb(s, from).off;
		float top = s.flip ? s.box[1] : s.box[4], end = s.flip ? s.box[4] : s.box[1];
		return quads(half(half(s.polys, 1, top + (end - top) * from, s.flip), 1, top + (end - top) * to, !s.flip));
	}

	static Quads whole(Skin s) {
		return quads(s.polys);
	}

	/* ---------------- a trunk with a side caved in ---------------- */

	record Dent(Quads quads, Skin skin) {
	}

	/**
	 * The trunk with its left and right flank pushed in ({@code 0..2} each): under the ribs the side steps inward, pixel by
	 * pixel, deepest in the middle, and the ribs above hang over it.
	 */
	static Dent dented(Skin s, int dentL, int dentR) {
		List<float[]> in = s.polys;
		float[] b = s.box;
		float wide = b[3] - b[0], high = b[4] - b[1], px = 1 / 16f;
		for (float x = b[0] + px; x < b[3] - 1e-4f; x += px) in = split(in, 0, x);
		for (int i = 1; i < 12; i++) in = split(in, 1, b[1] + high * i / 12);
		for (int i = 1; i < 3; i++) in = split(in, 2, b[2] + (b[5] - b[2]) * i / 3);
		List<float[]> out = new ArrayList<>();
		for (float[] p0 : in) {
			float[] p = p0.clone();
			int n = p.length / W;
			float y = 0, mid = 0, u = 0, v = 0, z0 = 9, z1 = -9, y1 = -9;
			for (int i = 0; i < p.length; i += W) {
				y += p[i + 1] / n;
				mid += p[i] / n;
				u += p[i + 3] / n;
				v += p[i + 4] / n;
				y1 = Math.max(y1, p[i + 1]);
				z0 = Math.min(z0, p[i + 2]);
				z1 = Math.max(z1, p[i + 2]);
			}
			// A whole row of pixels steps in together, so the side is stairs, never a slope.
			int row = (int) Math.floor((y - b[1]) / high * 12);
			boolean left = mid < (b[0] + b[3]) / 2, own = left != s.flip;
			float in0 = step(row, own ? dentL : dentR, wide, s.flip), sign = left ? -1 : 1;
			for (int i = 0; i < p.length; i += W) {
				float x = (p[i] - b[0]) / wide * 2 - 1;
				p[i] -= sign * in0 * Math.max(0, (Math.abs(x) - 0.12f) / 0.88f);
			}
			out.add(p);
			// The tread between this row and the one over it.
			float in1 = step(row + 1, own ? dentL : dentR, wide, s.flip);
			if (Math.abs(p0[5]) < 0.5f || Math.abs(in0 - in1) < 1e-4f || Math.abs(mid - (left ? b[0] : b[3])) > px) continue;
			for (int face = -1; face <= 1; face += 2) {
				float a = mid - sign * in0, c = mid - sign * in1;
				float[][] at = face > 0 == a < c ? new float[][] {{a, z0}, {a, z1}, {c, z1}, {c, z0}} : new float[][] {{a, z0}, {c, z0}, {c, z1}, {a, z1}};
				float[] t = new float[4 * W];
				for (int i = 0; i < 4; i++) {
					t[i * W] = at[i][0];
					t[i * W + 1] = y1;
					t[i * W + 2] = at[i][1];
					t[i * W + 3] = u;
					t[i * W + 4] = v;
					t[i * W + 6] = face;
				}
				out.add(t);
			}
		}
		return new Dent(quads(out), new Skin(out, b, s.flip));
	}

	/** How far a row of the side (0 to 11 in the part's own y) is pushed in, in whole pixels: under the ribs, deepest in the middle. */
	private static float step(int row, int dent, float wide, boolean flip) {
		float up = (row + 0.5f) / 12;
		if (flip) up = 1 - up;
		if (dent == 0 || up > 0.56f || up < 0.02f) return 0;
		return Math.round(wide * (dent == 1 ? 0.25f : 0.38f) * (float) Math.sqrt(Math.max(0, Math.sin(Math.PI * Math.min(1, (up - 0.02f) / 0.5f)))) * 16) / 16f;
	}

	private static List<float[]> split(List<float[]> in, int k, float at) {
		List<float[]> out = new ArrayList<>(half(in, k, at, true));
		out.addAll(half(in, k, at, false));
		return out;
	}

	/* ---------------- where a line meets the skin ---------------- */

	/** A spot on a drawn part: its place, the way out of the skin, and how far along the line. */
	record Spot(Vector3f at, Vector3f normal, float t) {
	}

	/** The first skin a line meets, at {@code o} going {@code d} (from a little before {@code o}), or null. */
	static Spot meet(Skin s, Vector3f o, Vector3f d) {
		return meet(s, o, d, false);
	}

	/** {@code any}: also a side that faces away (loose fur has no inside); the spot then looks back along the line. */
	static Spot meet(Skin s, Vector3f o, Vector3f d, boolean any) {
		Spot best = null;
		Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), e1 = new Vector3f(), e2 = new Vector3f(), h = new Vector3f(), q = new Vector3f(), r = new Vector3f();
		for (float[] p : s.polys) {
			int n = p.length / W;
			a.set(p[0], p[1], p[2]);
			for (int i = 1; i + 1 < n; i++) {
				b.set(p[i * W], p[i * W + 1], p[i * W + 2]);
				c.set(p[(i + 1) * W], p[(i + 1) * W + 1], p[(i + 1) * W + 2]);
				b.sub(a, e1);
				c.sub(a, e2);
				d.cross(e2, h);
				float det = e1.dot(h);
				if (Math.abs(det) < 1e-9f) continue;
				o.sub(a, r);
				float u = r.dot(h) / det;
				if (u < -1e-4f || u > 1.0001f) continue;
				r.cross(e1, q);
				float v = d.dot(q) / det;
				if (v < -1e-4f || u + v > 1.0001f) continue;
				float t = e2.dot(q) / det;
				if (t < -0.35f || best != null && t >= best.t) continue;
				Vector3f nr = new Vector3f(p[5], p[6], p[7]);
				// Only a side that faces the gun.
				if (any) nr = new Vector3f(d).negate().normalize();
				else if (nr.dot(d) > 0.02f) continue;
				best = new Spot(new Vector3f(d).mul(t).add(o), nr, t);
			}
		}
		return best;
	}

	/** A flat square on the skin at a spot, its picture a whole tile turned a quarter {@code turn} times, {@code lift} blocks off it. */
	static Quads decal(Spot s, float size, int tile, int turn, float lift) {
		Vector3f n = s.normal, u = Math.abs(n.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0).cross(n).normalize(), w = new Vector3f(n).cross(u).normalize();
		float[] t = WoundTex.tile(tile), p = new float[4 * W];
		float[][] c = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		lift += 0.006f;
		for (int i = 0; i < 4; i++) {
			float a = c[i][0] * size, b = c[i][1] * size;
			p[i * W] = s.at.x + n.x * lift + u.x * a + w.x * b;
			p[i * W + 1] = s.at.y + n.y * lift + u.y * a + w.y * b;
			p[i * W + 2] = s.at.z + n.z * lift + u.z * a + w.z * b;
			float[] k = c[(i + turn) % 4];
			p[i * W + 3] = k[0] < 0 ? t[0] : t[2];
			p[i * W + 4] = k[1] < 0 ? t[1] : t[3];
			p[i * W + 5] = n.x;
			p[i * W + 6] = n.y;
			p[i * W + 7] = n.z;
		}
		return new Quads(p);
	}

	/** A little box with one pixel of a tile all over it (a splinter, a chip, a drop, a case). */
	public static Quads box(float x, float y, float z, int tile, int seed) {
		float[][] n = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
		List<float[]> out = new ArrayList<>();
		float[] h = {x / 2, y / 2, z / 2};
		for (int f = 0; f < 6; f++) {
			int k = f / 2, u = (k + 1) % 3, w = (k + 2) % 3, s = f % 2 == 0 ? -1 : 1;
			float[] uv = WoundTex.pixel(tile, seed + f, seed * 3 + f);
			float[][] c = s > 0 ? new float[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}} : new float[][] {{-1, 1}, {1, 1}, {1, -1}, {-1, -1}};
			float[] p = new float[4 * W];
			for (int i = 0; i < 4; i++) {
				p[i * W + k] = s * h[k];
				p[i * W + u] = c[i][0] * h[u];
				p[i * W + w] = c[i][1] * h[w];
				p[i * W + 3] = uv[0];
				p[i * W + 4] = uv[1];
				System.arraycopy(n[f], 0, p, i * W + 5, 3);
			}
			out.add(p);
		}
		return quads(out);
	}

	/** How much of its limb stayed when this part came off. */
	static float keepAfter(BodyPart p) {
		return p == BodyPart.HAND_LEFT || p == BodyPart.HAND_RIGHT || p == BodyPart.FOOT_LEFT || p == BodyPart.FOOT_RIGHT ? BodyMap.WRIST : BodyMap.ELBOW;
	}
}
