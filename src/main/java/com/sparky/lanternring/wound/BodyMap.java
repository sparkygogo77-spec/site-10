package com.sparky.lanternring.wound;

import com.sparky.lanternring.zombies.Rotwalker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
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

	public static final int BODY = 0, HEAD = 1, JAW = 2, ARM_L = 3, ARM_R = 4, LEG_L = 5, LEG_R = 6, TAIL = 9, WING_L = 10, WING_R = 11, TRUNK = 12, HORN = 13, NECK = 14, SHELL = 15;

	/** One box: its limb, its skeleton node (-1 none) and its place in the world (relative to the body's feet). */
	public record Vol(int limb, int node, float[] box, Matrix4f to, Matrix4f from, @Nullable BodyTable.Piece piece) {
		public Vol(int limb, int node, float[] box, Matrix4f to, Matrix4f from) {
			this(limb, node, box, to, from, null);
		}

		/** The skull itself, the one that comes apart in blocks. */
		boolean skull() {
			return limb == HEAD && (piece == null || piece.main());
		}
	}

	/**
	 * A line meeting a body: the part, the points in and out (in the world), the same in the box's own space, which face of the
	 * box it went in by (0 left 1 right 2 bottom 3 top 4 front 5 back) and how far along the line (0..1).
	 */
	public record Hit(Vol vol, BodyPart part, Vec3 in, Vec3 out, Vector3f localIn, Vector3f localOut, int face, double t) {
	}

	private BodyMap() {
	}

	public static Shape shape(Entity e) {
		if (e instanceof Rotwalker || e instanceof Zombie || e instanceof Player || e instanceof AbstractVillager || e instanceof AbstractSkeleton
				|| e instanceof AbstractPiglin || e instanceof AbstractIllager || e instanceof Witch) return Shape.PERSON;
		return Creatures.of(e).plan().four() ? Shape.FOUR_LEGS : Shape.OTHER;
	}

	/** From box space (feet at 0) to the world's directions: the body turned as it stands, and laid down when it drags itself. */
	public static Matrix4f stance(Entity e, boolean ownCrawl) {
		// A dragon is drawn the way it flew a moment ago, and the wrong way round.
		if (e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon d) return new Matrix4f().rotateY(-d.flightHistory.get(7).yRot() * Mth.DEG_TO_RAD);
		Matrix4f m = new Matrix4f().rotateY((180 - (e instanceof LivingEntity l && !(e instanceof com.sparky.lanternring.ally.DragonConstruct) ? l.yBodyRot : e.getYRot())) * Mth.DEG_TO_RAD);
		// 🩸 BODIES: a body that stays lies as it fell, on both sides alike.
		com.sparky.lanternring.body.CorpseState dead = e instanceof LivingEntity l && l.isDeadOrDying() ? com.sparky.lanternring.body.CorpseState.of(e) : null;
		if (dead != null && !(e instanceof Rotwalker)) return com.sparky.lanternring.body.CorpseState.lying(m, dead, e.getType().getDimensions().width() * (e instanceof LivingEntity l2 ? l2.getScale() : 1), 1);
		// 🤸 BODIES2: a living body leans, stumbles and goes over as its balance has it, on both sides alike.
		com.sparky.lanternring.body.SwayState sway = e instanceof LivingEntity l3 && !l3.isDeadOrDying() ? com.sparky.lanternring.body.SwayState.of(e) : null;
		if (sway != null && sway.angle() > 1e-3f) m = com.sparky.lanternring.body.SwayState.tip(m, sway.x(), sway.z(), e.getBbWidth());
		if (!ownCrawl && Wounds.of(e).drags() && shape(e) == Shape.PERSON) lieDown(m);
		return m;
	}

	/** Face down on the ground, head first: how a person whose knee is gone is drawn and hit. */
	public static Matrix4f lieDown(Matrix4f m) {
		return m.translate(0, 0.14f, 0.75f).rotateX(-84 * Mth.DEG_TO_RAD);
	}

	private static void add(List<Vol> out, int limb, int node, float[] box, Matrix4f to) {
		out.add(new Vol(limb, node, box, to, new Matrix4f(to).invert()));
	}

	/** Its measured body ({@link BodyTable}), or null: people and zombies have their own boxes, and a stranger has none. */
	public static @Nullable BodyTable table(Entity e) {
		if (shape(e) == Shape.PERSON) return null;
		return BodyTable.of(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(), e instanceof LivingEntity l && l.isBaby());
	}

	/** How many times its measured size it is now. */
	public static float size(Entity e, BodyTable t) {
		return e.getBbHeight() / t.h;
	}

	private static List<Vol> measured(Entity e, BodyTable t) {
		List<Vol> out = new ArrayList<>(t.pieces.size());
		Matrix4f base = stance(e, true).scale(size(e, t));
		if (Wounds.of(e).drags()) base.translate(0, -t.sink(), 0);
		float look = 0, nod = 0;
		if (e instanceof LivingEntity l) {
			look = Mth.clamp(-Mth.wrapDegrees(l.getYHeadRot() - l.yBodyRot), -75, 75) * Mth.DEG_TO_RAD;
			nod = -l.getXRot() * Mth.DEG_TO_RAD;
		}
		boolean turns = Math.abs(look) + Math.abs(nod) > 0.01f;
		for (BodyTable.Piece p : t.pieces) {
			Matrix4f m = new Matrix4f(base);
			Vector3f n = p.neck();
			if (turns && n != null) m.translate(n.x, n.y, n.z).rotateY(look).rotateX(nod).translate(-n.x, -n.y, -n.z);
			// A shulker's lid goes up as it peeps out, and then its head can be met.
			if (e instanceof net.minecraft.world.entity.monster.Shulker s && p.name().startsWith("lid")) m.translate(0, s.getClientPeekAmount(1) * 0.5f, 0);
			m.mul(p.at());
			out.add(new Vol(p.limb(), -1, p.box(), m, new Matrix4f(m).invert(), p));
		}
		return out;
	}

	public static List<Vol> volumes(Entity any) {
		BodyTable table = table(any);
		if (table != null) return measured(any, table);
		if (!(any instanceof LivingEntity e)) return List.of();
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
		if (shape(e) == Shape.FOUR_LEGS) {
			float hs = Math.min(wd * 0.34f, h * 0.24f);
			float headTurn = -Mth.wrapDegrees(e.getYHeadRot() - e.yBodyRot) * Mth.DEG_TO_RAD;
			add(out, HEAD, -1, new float[] {-hs, -hs, -hs * 1.3f, hs, hs, hs}, new Matrix4f(base).translate(0, Math.min(e.getEyeHeight(), h - hs * 0.9f), -wd * 0.72f).rotateY(headTurn * 0.6f));
			add(out, BODY, -1, new float[] {-wd * 0.36f, h * 0.38f, -wd * 0.62f, wd * 0.36f, h * 0.99f, wd * 0.72f}, base);
			for (int k = 0; k < 4; k++) {
				float x = (k % 2 == 0 ? -1 : 1) * wd * 0.22f, z = k < 2 ? -wd * 0.42f : wd * 0.5f;
				add(out, new int[] {ARM_L, ARM_R, LEG_L, LEG_R}[k], -1, new float[] {x - wd * 0.12f, 0, z - wd * 0.12f, x + wd * 0.12f, h * 0.4f, z + wd * 0.12f}, base);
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
	public static final float ELBOW = 0.46f, WRIST = 0.78f, SHOULDER = 0.07f;

	/** How much of a limb is left (0..1 from the top). */
	public static float left(Wounds w, int limb) {
		return switch (limb) {
			case ARM_L -> w.off(BodyPart.UPPER_ARM_LEFT) ? SHOULDER : w.off(BodyPart.LOWER_ARM_LEFT) ? ELBOW : w.off(BodyPart.HAND_LEFT) ? WRIST : 1;
			case ARM_R -> w.off(BodyPart.UPPER_ARM_RIGHT) ? SHOULDER : w.off(BodyPart.LOWER_ARM_RIGHT) ? ELBOW : w.off(BodyPart.HAND_RIGHT) ? WRIST : 1;
			case LEG_L -> w.off(BodyPart.UPPER_LEG_LEFT) ? SHOULDER : w.off(BodyPart.LOWER_LEG_LEFT) ? ELBOW : w.off(BodyPart.FOOT_LEFT) ? WRIST : 1;
			case LEG_R -> w.off(BodyPart.UPPER_LEG_RIGHT) ? SHOULDER : w.off(BodyPart.LOWER_LEG_RIGHT) ? ELBOW : w.off(BodyPart.FOOT_RIGHT) ? WRIST : 1;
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
	public static List<Hit> trace(Entity e, Vec3 from, Vec3 to) {
		return trace(e, volumes(e), from, to);
	}

	/** The same with the boxes already worked out ({@link #volumes}), for many lines through one body. */
	public static List<Hit> trace(Entity e, List<Vol> boxes, Vec3 from, Vec3 to) {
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
			if (v.skull() && w.head != 0) {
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

	private static BodyPart part(Entity e, Vol v, Vector3f in, Vector3f d, int face) {
		Vector3f u = unit(v.box, in), dir = new Vector3f(d).normalize();
		boolean left = u.x < 0.5f;
		if (v.piece != null) {
			// Where on the whole standing body, however many boxes its trunk and its head are made of.
			BodyTable t = table(e);
			if (t != null && (v.limb == BODY || v.limb == HEAD && !v.piece.main() && t.skull != null)) {
				u = unit(v.limb == BODY ? t.trunk : t.skull, v.piece.at().transformPosition(new Vector3f(in)));
				left = u.x < 0.5f;
				if (v.limb == BODY) return trunk(t.upright, u, face, left);
			}
		}
		switch (v.limb) {
			case TAIL -> {
				return BodyPart.TAIL;
			}
			case WING_L -> {
				return BodyPart.WING_LEFT;
			}
			case WING_R -> {
				return BodyPart.WING_RIGHT;
			}
			case TRUNK -> {
				return BodyPart.TRUNK;
			}
			case HORN -> {
				return BodyPart.HORN;
			}
			case NECK -> {
				return BodyPart.NECK;
			}
			case SHELL -> {
				return BodyPart.SHELL;
			}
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
				if (shape(e) == Shape.FOUR_LEGS) return trunk(false, u, face, left);
				if (shape(e) == Shape.OTHER) return u.y > 0.5f ? BodyPart.CHEST : BodyPart.BELLY;
				return trunk(true, u, face, left);
			}
			default -> {
				float down = 1 - (in.y - v.box[1]) / (v.box[4] - v.box[1]);
				down *= left(Wounds.of(e), v.limb);
				int k = v.piece != null && v.piece.seg() >= 0 ? v.piece.seg() : down < ELBOW ? 0 : down < WRIST ? 1 : 2;
				boolean l = v.limb == ARM_L || v.limb == LEG_L;
				BodyPart first = v.limb == ARM_L || v.limb == ARM_R ? BodyPart.UPPER_ARM_LEFT : BodyPart.UPPER_LEG_LEFT;
				return BodyPart.ALL[first.ordinal() + k * 2 + (l ? 0 : 1)];
			}
		}
	}

	private static BodyPart trunk(boolean upright, Vector3f u, int face, boolean left) {
		if (upright) {
			if (u.y > 0.94f && Math.abs(u.x - 0.5f) < 0.3f) return BodyPart.NECK;
			if (u.y > 0.52f) return BodyPart.CHEST;
			return face == 0 || face == 1 || Math.abs(u.x - 0.5f) > 0.24f ? left ? BodyPart.SIDE_LEFT : BodyPart.SIDE_RIGHT : BodyPart.BELLY;
		}
		if (u.y < 0.22f) return BodyPart.BELLY;
		if (u.z < 0.4f) return BodyPart.CHEST;
		return face == 0 || face == 1 ? left ? BodyPart.SIDE_LEFT : BodyPart.SIDE_RIGHT : u.z > 0.7f ? BodyPart.BELLY : BodyPart.CHEST;
	}

	/** A place on its skin where a part can be hit, and the way straight in there. */
	public record Aim(Vec3 at, Vec3 in) {
	}

	/** Every part a round can meet first on this body as it stands, each with a good place to hit it (well inside the part, nothing before it). */
	public static java.util.Map<BodyPart, Aim> parts(Entity e) {
		List<Vol> boxes = volumes(e);
		java.util.Map<BodyPart, List<Aim>> seen = new java.util.EnumMap<>(BodyPart.class);
		float far = e.getBbWidth() * 3 + e.getBbHeight() * 2 + 2;
		for (Vol v : boxes) for (int face = 0; face < 6; face++) for (int i = 0; i < 25; i++) {
			int k = face / 2, a = (k + 1) % 3, b = (k + 2) % 3;
			Vector3f p = new Vector3f(), in = new Vector3f();
			p.setComponent(k, v.box[face % 2 * 3 + k]);
			p.setComponent(a, Mth.lerp((i % 5 + 0.5f) / 5, v.box[a], v.box[3 + a]));
			p.setComponent(b, Mth.lerp((i / 5 + 0.5f) / 5, v.box[b], v.box[3 + b]));
			in.setComponent(k, face % 2 == 0 ? 1 : -1);
			v.to.transformPosition(p);
			v.to.transformDirection(in).normalize();
			Vec3 at = e.position().add(p.x, p.y, p.z), way = new Vec3(in.x, in.y, in.z);
			List<Hit> h = trace(e, boxes, at.subtract(way.scale(far)), at.add(way.scale(0.02)));
			// Two parts flush with each other: either may take it, so that is no place to aim.
			if (!h.isEmpty() && h.get(0).in.distanceTo(at) < 0.02 && h.stream().allMatch(x -> x.part == h.get(0).part)) seen.computeIfAbsent(h.get(0).part, x -> new ArrayList<>()).add(new Aim(at, way));
		}
		java.util.Map<BodyPart, Aim> out = new java.util.EnumMap<>(BodyPart.class);
		seen.forEach((part, l) -> {
			// From the side or the front before from above or below, and in the middle of what can be seen that way.
			Aim best = null;
			double least = 1e9;
			for (Aim o : l) {
				Vec3 mid = Vec3.ZERO;
				int n = 0;
				for (Aim q : l) if (q.in.dot(o.in) > 0.9) {
					mid = mid.add(q.at);
					n++;
				}
				double d = o.at.distanceTo(mid.scale(1.0 / n)) + Math.abs(o.in.y) * 4 + 1.0 / n;
				if (d < least) {
					least = d;
					best = o;
				}
			}
			out.put(part, best);
		});
		return out;
	}

	/** The middle of a part as it stands now, in the world (a test's aim, the screen's marks). */
	public static Vec3 middle(LivingEntity e, BodyPart p) {
		if (table(e) != null) {
			Aim a = parts(e).get(p);
			return a == null ? e.getBoundingBox().getCenter() : a.at;
		}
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
			case TAIL, WING_LEFT, WING_RIGHT, TRUNK, HORN, SHELL -> null;
			default -> {
				int k = (p.ordinal() - (p.arm() ? BodyPart.UPPER_ARM_LEFT : BodyPart.UPPER_LEG_LEFT).ordinal()) / 2;
				int limb = p.arm() ? l ? ARM_L : ARM_R : l ? LEG_L : LEG_R;
				yield v.limb == limb ? new Vector3f(0.5f, 1 - new float[] {0.25f, 0.62f, 0.9f}[k], 0.5f) : null;
			}
		};
	}
}
