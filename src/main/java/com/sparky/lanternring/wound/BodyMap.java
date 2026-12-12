package com.sparky.lanternring.wound;

import com.sparky.lanternring.zombies.Rotwalker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: where a body's parts are right now, as boxes that turn with it, and what a line through the world meets
 * first. A Rotwalker's boxes are its own skeleton's, in the very pose it is drawn in; people are the game's two-block
 * figure with their head turned as they look; animals and the rest are boxes by their size. A box space is: right is +x,
 * up is +y, the face is toward -z.
 */
public final class BodyMap {
	public enum Shape {
		PERSON, FOUR_LEGS, OTHER
	}

	public static final int BODY = 0, HEAD = 1, JAW = 2, ARM_L = 3, ARM_R = 4, LEG_L = 5, LEG_R = 6, HIND_L = 7, HIND_R = 8;

	/** One box: its limb, its skeleton node (-1 none) and its place in the world (relative to the body's feet). */
	public record Vol(int limb, int node, float[] box, Matrix4f to, Matrix4f from) {
	}

	/**
	 * A line meeting a body: the part, the points in and out (in the world), the same in the box's own space, which face of the
	 * box it went in by (0 left 1 right 2 bottom 3 top 4 front 5 back) and how far along the line (0..1).
	 */
	public record Hit(Vol vol, BodyPart part, Vec3 in, Vec3 out, Vector3f localIn, Vector3f localOut, int face, double t) {
	}

	private BodyMap() {
	}

	public static Shape shape(LivingEntity e) {
		if (e instanceof Rotwalker || e instanceof Zombie || e instanceof Player || e instanceof AbstractVillager || e instanceof AbstractSkeleton
				|| e instanceof AbstractPiglin || e instanceof AbstractIllager || e instanceof Witch) return Shape.PERSON;
		if (e instanceof net.minecraft.world.entity.animal.Animal && !(e instanceof net.minecraft.world.entity.animal.chicken.Chicken)
				|| e instanceof Creeper || e instanceof net.minecraft.world.entity.monster.Ravager) return Shape.FOUR_LEGS;
		return Shape.OTHER;
	}

	/** From box space (feet at 0) to the world's directions: the body turned as it stands, and laid down when it drags itself. */
	public static Matrix4f stance(LivingEntity e, boolean ownCrawl) {
		Matrix4f m = new Matrix4f().rotateY((180 - e.yBodyRot) * Mth.DEG_TO_RAD);
		if (!ownCrawl && Wounds.of(e).drags()) lieDown(m);
		return m;
	}

	/** Face down on the ground, head first: how a person whose knee is gone is drawn and hit. */
	public static Matrix4f lieDown(Matrix4f m) {
		return m.translate(0, 0.14f, 0.75f).rotateX(-84 * Mth.DEG_TO_RAD);
	}

	private static void add(List<Vol> out, int limb, int node, float[] box, Matrix4f to) {
		out.add(new Vol(limb, node, box, to, new Matrix4f(to).invert()));
	}

	public static List<Vol> volumes(LivingEntity e) {
		List<Vol> out = new ArrayList<>();
		Wounds w = Wounds.of(e);
		if (e instanceof Rotwalker z) {
			Rig rig = z.rig();
			Matrix4f[] world = rig.frames();
			rig.pose(z.moves().play(z, 1), z.moves().mod(z, 1), world);
			Matrix4f turn = stance(e, true).scale(e.getScale());
			for (int i = 0; i < rig.n; i++) {
				float[] box = rig.box(i);
				if (box == null) continue;
				boolean left = rig.rest[i * 10] < 0;
				int limb = switch (rig.names[i]) {
					case "body" -> BODY;
					case "head" -> HEAD;
					case "jaw" -> JAW;
					case "arm_left", "arm_right" -> left ? ARM_L : ARM_R;
					case "leg_left", "leg_right" -> left ? LEG_L : LEG_R;
					default -> -1;
				};
				if (limb < 0 || limb == JAW && w.off(BodyPart.JAW)) continue;
				box = limb == HEAD || limb == BODY ? skull(rig, i) : cut(w, limb, box, false);
				add(out, limb, i, box, new Matrix4f(turn).mul(world[i]));
			}
			return out;
		}
		float s = e.getScale() * (e.isBaby() ? 0.5f : 1);
		if (shape(e) == Shape.PERSON && (e.getPose() == Pose.STANDING || e.getPose() == Pose.CROUCHING)) {
			Matrix4f base = stance(e, false).scale(s * (e instanceof Player ? 0.9375f : e.getBbHeight() / (1.95f * e.getScale() * (e.isBaby() ? 0.5f : 1))));
			float headTurn = -Mth.wrapDegrees(e.getYHeadRot() - e.yBodyRot) * Mth.DEG_TO_RAD, nod = -e.getXRot() * Mth.DEG_TO_RAD;
			float arm = e instanceof Zombie ? 1.4f : 0;
			float big = e.isBaby() ? 1.5f : 1;
			add(out, HEAD, -1, new float[] {-0.25f, 0, -0.25f, 0.25f, 0.5f, 0.25f}, new Matrix4f(base).translate(0, 1.5f, 0).rotateY(headTurn).rotateX(nod).scale(big));
			add(out, BODY, -1, new float[] {-0.25f, 0.75f, -0.125f, 0.25f, 1.5f, 0.125f}, new Matrix4f(base));
			boolean folded = e instanceof AbstractVillager;
			for (int k = 0; k < 2; k++) {
				int sign = k == 0 ? -1 : 1;
				if (folded) add(out, k == 0 ? ARM_L : ARM_R, -1, new float[] {-0.14f, -0.5f, -0.13f, 0.14f, 0.06f, 0.13f}, new Matrix4f(base).translate(sign * 0.36f, 1.33f, -0.05f).rotateX(0.75f));
				else {
					boolean hang = k == 0 ? w.armL > 0 || w.dentL > 0 : w.armR > 0 || w.dentR > 0;
					add(out, k == 0 ? ARM_L : ARM_R, -1, cut(w, k == 0 ? ARM_L : ARM_R, new float[] {-0.125f, -0.625f, -0.125f, 0.125f, 0.125f, 0.125f}, false),
							new Matrix4f(base).translate(sign * 0.375f, 1.375f, 0).rotateX(hang ? 0.05f : arm));
				}
				add(out, k == 0 ? LEG_L : LEG_R, -1, cut(w, k == 0 ? LEG_L : LEG_R, new float[] {-0.125f, -0.75f, -0.125f, 0.125f, 0, 0.125f}, false),
						new Matrix4f(base).translate(sign * 0.12f, 0.75f, 0));
			}
			return out;
		}
		Matrix4f base = stance(e, true);
		float wd = e.getBbWidth(), h = e.getBbHeight();
		if (shape(e) == Shape.FOUR_LEGS && e.getPose() == Pose.STANDING) {
			float hs = Math.min(wd * 0.34f, h * 0.24f);
			float headTurn = -Mth.wrapDegrees(e.getYHeadRot() - e.yBodyRot) * Mth.DEG_TO_RAD;
			add(out, HEAD, -1, new float[] {-hs, -hs, -hs * 1.3f, hs, hs, hs}, new Matrix4f(base).translate(0, Math.min(e.getEyeHeight(), h - hs * 0.9f), -wd * 0.72f).rotateY(headTurn * 0.6f));
			add(out, BODY, -1, new float[] {-wd * 0.36f, h * 0.38f, -wd * 0.62f, wd * 0.36f, h * 0.99f, wd * 0.72f}, base);
			for (int k = 0; k < 4; k++) {
				float x = (k % 2 == 0 ? -1 : 1) * wd * 0.22f, z = k < 2 ? -wd * 0.42f : wd * 0.5f;
				add(out, new int[] {ARM_L, ARM_R, HIND_L, HIND_R}[k], -1, new float[] {x - wd * 0.12f, 0, z - wd * 0.12f, x + wd * 0.12f, h * 0.4f, z + wd * 0.12f}, base);
			}
			return out;
		}
		// Anything else: its box, the head the part round its eyes, the rest its body.
		AABB b = e.getBoundingBox().move(e.position().scale(-1));
		Matrix4f flat = new Matrix4f();
		float eye = Mth.clamp(e.getEyeHeight() / h, 0.3f, 0.95f), neck = h * Math.max(0.25f, eye - 0.16f);
		add(out, HEAD, -1, new float[] {(float) b.minX, neck, (float) b.minZ, (float) b.maxX, h, (float) b.maxZ}, flat);
		add(out, BODY, -1, new float[] {(float) b.minX, 0, (float) b.minZ, (float) b.maxX, neck, (float) b.maxZ}, flat);
		return out;
	}

	/** The skull (or the trunk) itself, without hair, horns or collar: the biggest single box of the head's mesh (each box is 12 triangles). */
	public static float[] skull(Rig rig, int node) {
		Rig.Mesh m = rig.mesh[rig.meshOf[node]];
		float[] best = m.box();
		double size = 0;
		for (int t = 0; t + 36 <= m.idx().length; t += 36) {
			float[] b = {9, 9, 9, -9, -9, -9};
			for (int i = t; i < t + 36; i++) for (int k = 0; k < 3; k++) {
				float v = m.pos()[(m.idx()[i] & 0xFFFF) * 3 + k];
				b[k] = Math.min(b[k], v);
				b[3 + k] = Math.max(b[3 + k], v);
			}
			double v = (b[3] - b[0]) * (b[4] - b[1]) * (double) (b[5] - b[2]);
			if (v > size) {
				size = v;
				best = b;
			}
		}
		return best;
	}

	/** Where along a limb its lower half and its end begin (0 at the top, 1 at the end). */
	public static final float ELBOW = 0.46f, WRIST = 0.78f;

	/** How much of a limb is left (0..1 from the top). */
	public static float left(Wounds w, int limb) {
		return switch (limb) {
			case ARM_L -> w.off(BodyPart.LOWER_ARM_LEFT) ? ELBOW : w.off(BodyPart.HAND_LEFT) ? WRIST : 1;
			case ARM_R -> w.off(BodyPart.LOWER_ARM_RIGHT) ? ELBOW : w.off(BodyPart.HAND_RIGHT) ? WRIST : 1;
			case LEG_L -> w.off(BodyPart.LOWER_LEG_LEFT) ? ELBOW : w.off(BodyPart.FOOT_LEFT) ? WRIST : 1;
			case LEG_R -> w.off(BodyPart.LOWER_LEG_RIGHT) ? ELBOW : w.off(BodyPart.FOOT_RIGHT) ? WRIST : 1;
			default -> 1;
		};
	}

	private static float[] cut(Wounds w, int limb, float[] box, boolean down) {
		float k = left(w, limb);
		if (k >= 1) return box;
		float[] b = box.clone();
		b[1] = b[4] - (b[4] - b[1]) * k;
		return b;
	}

	/** Everything of this body the line from {@code from} to {@code to} goes through, nearest first. */
	public static List<Hit> trace(LivingEntity e, Vec3 from, Vec3 to) {
		return trace(e, volumes(e), from, to);
	}

	/** The same with the boxes already worked out ({@link #volumes}), for many lines through one body. */
	public static List<Hit> trace(LivingEntity e, List<Vol> boxes, Vec3 from, Vec3 to) {
		Vec3 feet = e.position();
		Vector3f a = from.subtract(feet).toVector3f(), b = to.subtract(feet).toVector3f();
		Wounds w = Wounds.of(e);
		List<Hit> out = new ArrayList<>();
		for (Vol v : boxes) {
			Vector3f la = v.from.transformPosition(new Vector3f(a)), lb = v.from.transformPosition(new Vector3f(b)), d = new Vector3f(lb).sub(la);
			float t0 = 0, t1 = 1;
			int face = -1;
			boolean miss = false;
			for (int k = 0; k < 3 && !miss; k++) {
				float o = la.get(k), dk = d.get(k), lo = v.box[k] - 0.004f, hi = v.box[3 + k] + 0.004f;
				if (Math.abs(dk) < 1e-7f) {
					miss = o < lo || o > hi;
					continue;
				}
				float n = (lo - o) / dk, f = (hi - o) / dk;
				int side = k * 2;
				if (n > f) {
					float s = n;
					n = f;
					f = s;
					side++;
				}
				if (n > t0) {
					t0 = n;
					face = side;
				}
				t1 = Math.min(t1, f);
				miss = t0 > t1;
			}
			if (miss) continue;
			Vector3f in = new Vector3f(d).mul(t0).add(la), end = new Vector3f(d).mul(t1).add(la);
			if (v.limb == HEAD && w.head != 0) {
				// Through the hole an earlier shot left: it goes on, or meets what is still there further in.
				Vector3f ni = unit(v.box, in), no = unit(v.box, end);
				double s = HeadGrid.firstSolid(w.head, ni.x, ni.y, ni.z, no.x - ni.x, no.y - ni.y, no.z - ni.z);
				if (Double.isNaN(s)) continue;
				t0 += (t1 - t0) * (float) s;
				in = new Vector3f(d).mul(t0).add(la);
			}
			BodyPart part = part(e, v, in, d, face);
			Vec3 span = to.subtract(from);
			out.add(new Hit(v, part, from.add(span.scale(t0)), from.add(span.scale(t1)), in, end, face, t0));
		}
		out.sort(java.util.Comparator.comparingDouble(Hit::t));
		return out;
	}

	/** A point of a box as 0..1 on each axis. */
	public static Vector3f unit(float[] b, Vector3f p) {
		return new Vector3f(Mth.clamp((p.x - b[0]) / (b[3] - b[0]), 0, 1), Mth.clamp((p.y - b[1]) / (b[4] - b[1]), 0, 1), Mth.clamp((p.z - b[2]) / (b[5] - b[2]), 0, 1));
	}

	private static BodyPart part(LivingEntity e, Vol v, Vector3f in, Vector3f d, int face) {
		Vector3f u = unit(v.box, in), dir = new Vector3f(d).normalize();
		boolean left = u.x < 0.5f;
		switch (v.limb) {
			case HEAD -> {
				BodyPart p = HeadGrid.part(u.x, u.y, u.z, dir.x, dir.y, dir.z);
				// A Rotwalker's jaw is its own box under the skull: the skull's bottom row is still its sides.
				if (p == BodyPart.JAW && v.node >= 0 && u.y > 0.12f) return left ? BodyPart.HEAD_LEFT : BodyPart.HEAD_RIGHT;
				return p;
			}
			case JAW -> {
				return BodyPart.JAW;
			}
			case BODY -> {
				if (shape(e) == Shape.FOUR_LEGS) {
					if (u.y < 0.22f) return BodyPart.BELLY;
					if (u.z < 0.4f) return BodyPart.CHEST;
					return face == 0 || face == 1 ? left ? BodyPart.SIDE_LEFT : BodyPart.SIDE_RIGHT : u.z > 0.7f ? BodyPart.BELLY : BodyPart.CHEST;
				}
				if (shape(e) == Shape.OTHER) return u.y > 0.5f ? BodyPart.CHEST : BodyPart.BELLY;
				if (u.y > 0.94f && Math.abs(u.x - 0.5f) < 0.3f) return BodyPart.NECK;
				if (u.y > 0.52f) return BodyPart.CHEST;
				return face == 0 || face == 1 || Math.abs(u.x - 0.5f) > 0.24f ? left ? BodyPart.SIDE_LEFT : BodyPart.SIDE_RIGHT : BodyPart.BELLY;
			}
			default -> {
				float down = 1 - (in.y - v.box[1]) / (v.box[4] - v.box[1]);
				down *= left(Wounds.of(e), v.limb);
				int k = down < ELBOW ? 0 : down < WRIST ? 1 : 2;
				boolean l = v.limb == ARM_L || v.limb == LEG_L || v.limb == HIND_L;
				BodyPart first = v.limb == ARM_L || v.limb == ARM_R ? BodyPart.UPPER_ARM_LEFT : BodyPart.UPPER_LEG_LEFT;
				return BodyPart.ALL[first.ordinal() + k * 2 + (l ? 0 : 1)];
			}
		}
	}

	/** The middle of a part as it stands now, in the world (a test's aim, the screen's marks). */
	public static Vec3 middle(LivingEntity e, BodyPart p) {
		for (Vol v : volumes(e)) {
			Vector3f u = spot(v, p);
			if (u == null) continue;
			Vector3f at = new Vector3f(v.box[0] + (v.box[3] - v.box[0]) * u.x, v.box[1] + (v.box[4] - v.box[1]) * u.y, v.box[2] + (v.box[5] - v.box[2]) * u.z);
			v.to.transformPosition(at);
			return e.position().add(at.x, at.y, at.z);
		}
		return e.getBoundingBox().getCenter();
	}

	private static Vector3f spot(Vol v, BodyPart p) {
		boolean l = p.left();
		return switch (p) {
			case HEAD_LEFT, HEAD_RIGHT -> v.limb == HEAD ? new Vector3f(l ? 0.2f : 0.8f, 0.5f, 0.02f) : null;
			case FOREHEAD -> v.limb == HEAD ? new Vector3f(0.5f, 0.86f, 0.02f) : null;
			case CROWN -> v.limb == HEAD ? new Vector3f(0.5f, 0.99f, 0.5f) : null;
			case HEAD_BACK -> v.limb == HEAD ? new Vector3f(0.5f, 0.5f, 0.98f) : null;
			case JAW -> v.limb == JAW ? new Vector3f(0.5f, 0.5f, 0.3f) : v.limb == HEAD && v.node < 0 ? new Vector3f(0.5f, 0.1f, 0.05f) : null;
			case NECK -> v.limb == BODY ? new Vector3f(0.5f, 0.97f, 0.1f) : null;
			case CHEST -> v.limb == BODY ? new Vector3f(0.5f, 0.75f, 0.1f) : null;
			case BELLY -> v.limb == BODY ? new Vector3f(0.5f, 0.25f, 0.1f) : null;
			case SIDE_LEFT, SIDE_RIGHT -> v.limb == BODY ? new Vector3f(l ? 0.1f : 0.9f, 0.3f, 0.3f) : null;
			default -> {
				int k = (p.ordinal() - (p.arm() ? BodyPart.UPPER_ARM_LEFT : BodyPart.UPPER_LEG_LEFT).ordinal()) / 2;
				int limb = p.arm() ? l ? ARM_L : ARM_R : l ? LEG_L : LEG_R;
				yield v.limb == limb ? new Vector3f(0.5f, 1 - new float[] {0.25f, 0.62f, 0.9f}[k], 0.5f) : null;
			}
		};
	}
}
