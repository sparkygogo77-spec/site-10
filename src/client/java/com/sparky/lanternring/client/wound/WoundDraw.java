package com.sparky.lanternring.client.wound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HeadGrid;
import com.sparky.lanternring.wound.Wounds;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: one limb as its wounds leave it, whichever model it is of: the head without the blocks that are gone, the
 * trunk caved in, an arm or leg that ends early, the raw places and the holes. Each limb is cut up once and kept.
 */
final class WoundDraw {
	/** A limb's skin and everything cut from it so far. */
	static final class Shape {
		final Cut.Skin skin;
		private Cut.Head head;
		private final Map<Float, Cut.Limb> limbs = new HashMap<>();
		private final Cut.Dent[] dents = new Cut.Dent[9];

		Shape(Cut.Skin skin) {
			this.skin = skin;
		}

		Cut.Head head() {
			return head == null ? head = new Cut.Head(skin) : head;
		}

		Cut.Limb limb(float keep) {
			return limbs.computeIfAbsent(keep, k -> Cut.limb(skin, k));
		}

		Cut.Dent dent(int l, int r) {
			int i = l * 3 + r;
			return dents[i] == null ? dents[i] = Cut.dented(skin, l, r) : dents[i];
		}
	}

	private static final Map<Object, Shape> SHAPES = new HashMap<>();
	private static final Map<Long, Cut.Spot> SPOTS = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Cut.Spot> e) {
			return size() > 1500;
		}
	};

	private WoundDraw() {
	}

	static void clear() {
		SPOTS.clear();
	}

	/** The limb kept under {@code key}, cut from {@code skin} the first time; null when there is nothing to cut. */
	static Shape shape(Object key, Supplier<Cut.Skin> skin) {
		Shape s = SHAPES.get(key);
		if (s != null) return s;
		Cut.Skin k = skin.get();
		if (k == null) return null;
		if (SHAPES.size() > 500) SHAPES.clear();
		s = new Shape(k);
		SHAPES.put(key, s);
		return s;
	}

	/** The limb is not as its model has it, so it is drawn here instead. */
	static boolean changed(int limb, Wounds w) {
		return switch (limb) {
			case BodyMap.HEAD -> w.head != 0;
			case BodyMap.JAW -> w.off(BodyPart.JAW);
			// 🎭 DOOMGAME: a body cut in two by Doom's beam: the half with the legs has no chest.
			case BodyMap.BODY -> w.dentL + w.dentR > 0 || w.off(BodyPart.CHEST);
			default -> BodyMap.left(w, limb) < 1;
		};
	}

	/** Its skin, with the body's own picture bound. */
	static void skin(Shape s, int limb, Wounds w, Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int tint) {
		switch (limb) {
			case BodyMap.HEAD -> s.head().skin(~w.head, at, pose, vc, light, overlay, tint);
			case BodyMap.JAW -> {
			}
			case BodyMap.BODY -> {
				if (!w.off(BodyPart.CHEST)) s.dent(w.dentL, w.dentR).quads().draw(at, pose, vc, light, overlay, tint);
			}
			default -> s.limb(BodyMap.left(w, limb)).left().draw(at, pose, vc, light, overlay, tint);
		}
	}

	/** Its raw places, with the wounds' picture bound. */
	static void raw(Shape s, int limb, Wounds w, Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light, int tint) {
		if (limb == BodyMap.HEAD && w.head != 0) s.head().raw(~w.head, at, pose, vc, light, OverlayTexture.NO_OVERLAY, tint);
		else if (limb > BodyMap.JAW && BodyMap.left(w, limb) < 1) s.limb(BodyMap.left(w, limb)).stump().draw(at, pose, vc, light, OverlayTexture.NO_OVERLAY, tint);
	}

	/** Whose wounds are being drawn (set and cleared by the one drawing): its blood and what it is made of. */
	static com.sparky.lanternring.wound.Creatures.Creature made;
	/** How long a block is in the space it is drawn in (a giant's model is drawn six times its size). */
	static float unit = 1;

	/** One hole, on the skin where the round's line ({@code o}, {@code d} in the limb's space) met it. */
	static void hole(Shape s, int limb, Wounds w, Wounds.Hole h, Vector3f o, Vector3f d, float lift, Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light) {
		boolean bent = limb == BodyMap.BODY && w.dentL + w.dentR > 0;
		long key = ((long) h.id() << 4 | (bent ? w.dentL * 3L + w.dentR : 0)) ^ (long) Float.floatToIntBits(h.x()) << 32;
		Cut.Spot spot = SPOTS.get(key);
		if (spot == null) {
			spot = Cut.meet(bent ? s.dent(w.dentL, w.dentR).skin() : s.skin, o, d);
			if (spot == null) spot = new Cut.Spot(new Vector3f(Float.NaN), new Vector3f(0, 0, -1), 0);
			SPOTS.put(key, spot);
		}
		at(s, limb, w, h, spot, lift, at, pose, vc, light);
	}

	static void at(Shape s, int limb, Wounds w, Wounds.Hole h, Cut.Spot spot, float lift, Matrix4f at, PoseStack.Pose pose, VertexConsumer vc, int light) {
		if (Float.isNaN(spot.at().x)) return;
		float[] b = s.skin.box();
		boolean flip = s.skin.flip();
		if (limb == BodyMap.HEAD && w.head != 0) {
			// On a block that is gone by now there is nothing to draw it on.
			// Its edges too: half over nothing it would hang in the air.
			Vector3f n = spot.normal(), u = Math.abs(n.x) > 0.5f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0), v = new Vector3f(n).cross(u);
			float e = h.size() * unit * 0.55f;
			for (int k = 0; k < 5; k++) {
				Vector3f in = new Vector3f(n).mul(-0.04f).add(spot.at());
				if (k > 0) in.add(new Vector3f(k < 3 ? u : v).mul(k % 2 == 0 ? e : -e));
				if (HeadGrid.gone(w.head, cell(in.x, b[0], b[3], flip), cell(in.y, b[1], b[4], flip), cell(in.z, b[2], b[5], false))) return;
			}
		}
		if (limb > BodyMap.JAW) {
			float down = (spot.at().y - b[1]) / (b[4] - b[1]);
			if ((flip ? down : 1 - down) > BodyMap.left(w, limb) - 0.02f) return;
		}
		Cut.decal(spot, h.size() * unit, WoundTex.hole(h.look(), made), h.id() & 3, lift).draw(at, pose, vc, light, OverlayTexture.NO_OVERLAY, WoundTex.ink(h.look(), made));
		if (h.look() >= Wounds.EXIT) {
			// What is inside shows in the torn hole.
			boolean wet = (h.look() & Wounds.WET) != 0;
			int in = WoundTex.matter(com.sparky.lanternring.wound.Matter.ALL[h.look() & 7], wet);
			Cut.decal(spot, h.size() * unit * 0.42f, in, h.id() & 3, lift + 0.004f).draw(at, pose, vc, light, OverlayTexture.NO_OVERLAY, wet ? 0xFFFFFFFF : 0xFFC8C0AC);
		}
	}

	private static int cell(float v, float lo, float hi, boolean flip) {
		int i = Math.max(0, Math.min(3, (int) Math.floor((v - lo) / (hi - lo) * 4)));
		return flip ? 3 - i : i;
	}
}
