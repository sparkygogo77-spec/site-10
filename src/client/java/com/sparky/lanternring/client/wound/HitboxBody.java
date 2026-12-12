package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyPart;
import com.sparky.lanternring.wound.HitProfile;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: the creature on the hitbox screen. It is drawn as the game draws it, turned and zoomed by hand, and every
 * small square over it is one bullet: {@link BodyMap#trace} with that square's line of sight. What is coloured, outlined and
 * clicked is therefore the very part a shot from there would hit.
 */
final class HitboxBody {
	private static final int FULL_LIGHT = 15728880;
	/** Squares worked out at once: fewer while it turns. */
	private static final int STILL = 22000, MOVING = 7000;

	final LivingEntity creature;
	private final List<BodyMap.Vol> boxes;
	/** The middle of the body and of its head (from its feet), how far it reaches from its middle, and the head's size. */
	private final Vector3f middle = new Vector3f(), head = new Vector3f();
	private final float tall, wide, reach, headSize;

	float yaw = 24, pitch = -8;
	/** 0 the whole body, 1 only the head; {@code toward} is where it glides to. */
	float zoom, toward;
	private long lastFrame;

	private HitboxLayout.Box room = new HitboxLayout.Box(0, 0, 1, 1);
	private float scale = 1;
	private final Quaternionf turn = new Quaternionf();
	private final Vector3f shift = new Vector3f();

	/** The squares: which part each one hits (-1 none), and what they were worked out for. */
	private int cell = 2, cols, rows, gx, gy;
	private byte[] hits = new byte[0];
	private float[] doneFor = new float[0];

	HitboxBody(LivingEntity creature) {
		this.creature = creature;
		creature.yBodyRot = creature.yBodyRotO = creature.yHeadRot = creature.yHeadRotO = 180;
		creature.setYRot(180);
		creature.yRotO = 180;
		creature.setXRot(0);
		creature.xRotO = 0;
		// Long past the fade into its standing clip.
		creature.tickCount = 200;
		boxes = BodyMap.volumes(creature);
		float[] all = {9e9f, 9e9f, 9e9f, -9e9f, -9e9f, -9e9f}, hb = all.clone();
		for (BodyMap.Vol v : boxes) for (int i = 0; i < 8; i++) {
			Vector3f p = corner(v, i);
			grow(all, p);
			if (v.limb() == BodyMap.HEAD || v.limb() == BodyMap.JAW) grow(hb, p);
		}
		middle.set((all[0] + all[3]) / 2, (all[1] + all[4]) / 2, (all[2] + all[5]) / 2);
		head.set((hb[0] + hb[3]) / 2, (hb[1] + hb[4]) / 2, (hb[2] + hb[5]) / 2);
		tall = Math.max(0.2f, all[4] - all[1]);
		// Corner to corner, so it stays in the picture whichever way it is turned.
		wide = (float) Math.hypot(all[3] - all[0], all[5] - all[2]);
		headSize = Math.max(0.1f, Math.max(hb[4] - hb[1], Math.max(hb[3] - hb[0], hb[5] - hb[2])));
		reach = 2 * (tall + wide) + 1;
	}

	private static Vector3f corner(BodyMap.Vol v, int i) {
		float[] b = v.box();
		return v.to().transformPosition(new Vector3f(b[(i & 1) * 3], b[1 + (i >> 1 & 1) * 3], b[2 + (i >> 2 & 1) * 3]));
	}

	private static void grow(float[] b, Vector3f p) {
		for (int k = 0; k < 3; k++) {
			b[k] = Math.min(b[k], p.get(k));
			b[3 + k] = Math.max(b[3 + k], p.get(k));
		}
	}

	/** Puts the camera where yaw, pitch and zoom say, for a drawing in this room. */
	void place(HitboxLayout.Box room) {
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 1 : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		zoom += (toward - zoom) * (1 - (float) Math.exp(-dt * 12));
		if (Math.abs(toward - zoom) < 0.002f) zoom = toward;
		this.room = room;
		float whole = Math.min(room.h() * 0.9f / (tall + wide * 0.12f), room.w() * 0.96f / wide), close = Math.min(room.h(), room.w()) * 0.62f / headSize;
		scale = whole * (float) Math.pow(Math.max(1, close / whole), zoom);
		float k = Math.min(1, zoom * 1.6f);
		k = k * k * (3 - 2 * k);
		turn.identity().rotateZ(Mth.PI).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(yaw * Mth.DEG_TO_RAD);
		turn.transform(new Vector3f(middle).lerp(head, k), shift).negate();
	}

	/** Where a point of the body (from its feet) is on the screen. */
	private Vector3f onScreen(Vector3f p) {
		turn.transform(p).add(shift).mul(scale);
		return p.add(room.x() + room.w() / 2f, room.y() + room.h() / 2f, 0);
	}

	/** The part a bullet flying along the line of sight through this spot hits first, or null. */
	BodyPart at(double x, double y) {
		if (!room.has(x, y)) return null;
		float sx = (float) (x - room.x() - room.w() / 2.0) / scale, sy = (float) (y - room.y() - room.h() / 2.0) / scale;
		Quaternionf back = new Quaternionf(turn).conjugate();
		// The face is toward -z when it looks at you, so you look along +z.
		Vector3f a = back.transform(new Vector3f(sx, sy, -reach).sub(shift)), b = back.transform(new Vector3f(sx, sy, reach).sub(shift));
		Vec3 feet = creature.position();
		List<BodyMap.Hit> h = BodyMap.trace(creature, boxes, feet.add(a.x, a.y, a.z), feet.add(b.x, b.y, b.z));
		return h.isEmpty() ? null : h.get(0).part();
	}

	private void workOut(boolean moving) {
		float[] want = {yaw, pitch, scale, shift.x, shift.y, shift.z, room.x(), room.y(), room.w(), room.h(), moving ? 1 : 0};
		if (Arrays.equals(want, doneFor)) return;
		doneFor = want;
		float x0 = 9e9f, y0 = 9e9f, x1 = -9e9f, y1 = -9e9f;
		for (BodyMap.Vol v : boxes) for (int i = 0; i < 8; i++) {
			Vector3f p = onScreen(corner(v, i));
			x0 = Math.min(x0, p.x);
			y0 = Math.min(y0, p.y);
			x1 = Math.max(x1, p.x);
			y1 = Math.max(y1, p.y);
		}
		gx = Math.max(room.x(), Mth.floor(x0) - 1);
		gy = Math.max(room.y(), Mth.floor(y0) - 1);
		int w = Math.max(0, Math.min(room.right(), Mth.ceil(x1) + 1) - gx), h = Math.max(0, Math.min(room.bottom(), Mth.ceil(y1) + 1) - gy);
		cell = 1;
		while ((long) (w / cell) * (h / cell) > (moving ? MOVING : STILL)) cell++;
		cols = w / cell;
		rows = h / cell;
		hits = new byte[cols * rows];
		for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
			BodyPart p = at(gx + (c + 0.5) * cell, gy + (r + 0.5) * cell);
			hits[r * cols + c] = (byte) (p == null ? -1 : p.ordinal());
		}
	}

	private int hit(int c, int r) {
		return c < 0 || r < 0 || c >= cols || r >= rows ? -1 : hits[r * cols + c];
	}

	/** A spot of the drawing where this part can be clicked, well inside it; null when it is turned away. */
	double[] spot(BodyPart part) {
		double sx = 0, sy = 0;
		int n = 0;
		for (int i = 0; i < hits.length; i++) if (hits[i] == part.ordinal()) {
			sx += i % cols;
			sy += i / cols;
			n++;
		}
		if (n == 0) return null;
		double best = 1e9;
		int at = 0;
		for (int i = 0; i < hits.length; i++) if (hits[i] == part.ordinal()) {
			double d = Math.hypot(i % cols - sx / n, i / cols - sy / n);
			if (d < best) {
				best = d;
				at = i;
			}
		}
		return new double[] {gx + (at % cols + 0.5) * cell, gy + (at / cols + 0.5) * cell};
	}

	void draw(GuiGraphicsExtractor g, HitProfile p, BodyPart picked, BodyPart under, boolean moving) {
		workOut(moving || zoom != toward);
		EntityRenderState s = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(creature, 1);
		s.lightCoords = FULL_LIGHT;
		s.shadowPieces.clear();
		s.outlineColor = EntityRenderState.NO_OUTLINE;
		s.nameTag = null;
		g.entity(s, scale, new Vector3f(shift), new Quaternionf(turn), null, room.x(), room.y(), room.right(), room.bottom());
		g.nextStratum();
		for (int r = 0; r < rows; r++) {
			int y = gy + r * cell;
			for (int c = 0; c < cols; ) {
				int k = hit(c, r), from = c;
				while (c < cols && hit(c, r) == k) c++;
				if (k < 0) continue;
				BodyPart b = BodyPart.ALL[k];
				g.fill(gx + from * cell, y, gx + c * cell, y + cell, (b == picked ? 0xB0000000 : b == under ? 0xA0000000 : 0x78000000) | HitboxScreen.colour(p, b));
			}
		}
		// Thin lines between the parts, then the picked one's outline over them.
		int me = picked == null ? -2 : picked.ordinal();
		for (int pass = 0; pass < 2; pass++) for (int r = 0; r <= rows; r++) for (int c = 0; c <= cols; c++) {
			int k = hit(c, r), l = hit(c - 1, r), u = hit(c, r - 1), x = gx + c * cell, y = gy + r * cell;
			if (pass == 0) {
				if (k != l && k != me && l != me) g.fill(x, y, x + 1, y + cell, 0x90000000);
				if (k != u && k != me && u != me) g.fill(x, y, x + cell, y + 1, 0x90000000);
			} else {
				if (k != l && (k == me || l == me)) g.fill(x, y, x + 1, y + cell + (r < rows ? 1 : 0), 0xFFFFFFFF);
				if (k != u && (k == me || u == me)) g.fill(x, y, x + cell + 1, y + 1, 0xFFFFFFFF);
			}
		}
	}
}
