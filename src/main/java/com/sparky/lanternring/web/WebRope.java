package com.sparky.lanternring.web;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * One web-shooter line (Pass 440): the Builder's web swing (playtest/physics.ts step()) ported to the
 * game's 20 ticks a second, plus the corner wrap J asked for on 6 Dec ("physics that helps you swing
 * around corners a little away from whatever you attach to and go around").
 * <p>
 * The line flies from the hand at {@link #LINE_SPEED}; once it sticks it is a rope that only pulls,
 * takes up its own slack and never pays out. When something comes between the hand and the point the
 * rope hangs from, the rope bends round that block's nearest edge, {@link #WRAP_OUT} out from it, and
 * swings on from there with what is left of its length; when the swing comes back round the bend
 * straightens and the rope unwraps. Pure maths plus block ray casts, so the client (the player's own
 * swing) and the game tests run the very same code.
 */
public final class WebRope {
	/** The line flies at this speed, blocks/s (the Builder: 160). */
	public static final double LINE_SPEED = 160;
	/** The farthest a line reaches, blocks. */
	public static final double RANGE = 50;
	/** Nearer than this no rope is made, blocks. */
	public static final double SHORTEST = 3;
	/** Shift reels the rope in, blocks/s. */
	public static final double REEL = 1.5;
	/** The rope is never shorter than this, blocks. */
	public static final double MIN_LENGTH = 1.5;
	/** Speed kept each tick in the air on a line (the game's own air keeps 0.91 sideways). */
	public static final double DRAG = 0.99;
	/** The self-slingshot: the pull along the line, blocks/s², its top speed, and how much of gravity is left. */
	public static final double ZIP_PULL = 80, ZIP_TOP = 36, ZIP_WEIGHT = 0.1;
	/** The slingshot lets go this near its anchor, blocks. */
	public static final double ZIP_ARRIVE = 1.5;
	/** How far out from a block's edge the rope bends round it, blocks. */
	public static final double WRAP_OUT = 0.5;
	/** The hand held up: where the line pulls on the body, blocks above the feet, and out to the side. */
	public static final double HAND_UP = 1.9, HAND_SIDE = 0.35;
	/** At most this many bends at once. */
	public static final int MAX_WRAPS = 8;
	/**
	 * Pass 441: the line you shot last pulls you along it on its own, blocks/s² (J, 6 Dec: "i dont like having to
	 * hold space ... the pull/boost should be automatically ... toward the most recently shot webshooter hand").
	 * More than gravity (32), so you are drawn in along an arc and let go at the anchor; gravity stays whole.
	 */
	public static final double AUTO_PULL = 40;
	/** A second press of the same hand within this many ticks is a double-click: a zip, or a mob pulled. */
	public static final int DOUBLE_CLICK = 6;
	/** A zip that arrives holds you on the surface this many ticks. */
	public static final int PERCH = 10;
	/** The ground slam: the pull down, blocks/s², and its top speed, blocks/s. */
	public static final double SLAM_PULL = 80, SLAM_TOP = 40;
	/** A slam line is shot down at least this steep, degrees, and at ground at least this far below the eyes. */
	public static final double SLAM_PITCH = 35, SLAM_DEPTH = 3;
	/**
	 * The stretch slingshot (J, 6 Dec: "if i pull back on two anchored webs or even one ... you can slowly move away
	 * from the anchor and cause tension that should launch me over walls"): holding back (S) on a line lets it
	 * stretch up to this share of its length, at most {@link #STRETCH_MOST} blocks; moving away gets slower the
	 * tighter it is. Letting go of S flings you over the anchor; at full stretch it just holds.
	 */
	public static final double STRETCH = 0.5, STRETCH_MOST = 8;
	/** Less tension than this lets go without a fling. */
	public static final double STRETCH_MIN = 0.15;
	/** The fling clears the wall top by this, blocks, plus up to {@link #FLING_EXTRA} more at full tension (×1.5 with two lines). */
	public static final double FLING_CLEAR = 3, FLING_EXTRA = 6;
	/** The arc clears the wall until this far past the anchor, and is never faster sideways than this, blocks/tick (80 b/s). */
	public static final double FLING_PAST = 1.5, FLING_FASTEST = 4;
	/** Where it comes down, blocks past the anchor: {@link #FLING_FAR_MIN} plus up to {@link #FLING_FAR} more at full tension (×1.25 with two lines). */
	public static final double FLING_FAR_MIN = 45, FLING_FAR = 40;
	/** Space mid-swing: the boost up, blocks/tick (a jump), plus this much of the swing's speed, up to {@link #BOOST_MOST}. */
	public static final double BOOST_UP = 0.42, BOOST_PER_SPEED = 0.25, BOOST_MOST = 2.0;
	/**
	 * WEBSWING2, the jump-swing (J, 15 Dec: "as soon as i jump i want the space button to not just jump me normally but
	 * ... swing me off the ground arced from, boosted from where ever i attached ... when i jump i go pretty high to clear
	 * whatevers on the average level near me"): Space on the ground with a swing line out goes up at least
	 * {@link #JUMP_MIN}, {@link #JUMP_OVER} over the average height of what stands near you, at most {@link #JUMP_MOST};
	 * toward the anchor at {@link #JUMP_SIDE} blocks/tick.
	 */
	public static final double JUMP_MIN = 4, JUMP_OVER = 2.5, JUMP_MOST = 14, JUMP_SIDE = 0.6;
	/** After a jump-swing, this many ticks with only {@link #JUMP_WEIGHT} of gravity, so the swing clears the ground. */
	public static final int JUMP_FLOAT = 16;
	public static final double JUMP_WEIGHT = 0.5;
	/** A move along an axis counts as stopped when less than this share of it was made (walls, ceilings, floors). */
	public static final double BLOCKED = 0.5;

	public enum State { FLYING, HELD }

	public State state;
	/** The anchor first, then each bend the rope is wrapped round, in order; the last is where it hangs from. */
	public final List<Vec3> points = new ArrayList<>();
	/** Each bend's turn (the sign it unwraps on), one per point after the anchor. */
	private final List<Vec3> turns = new ArrayList<>();
	/** The rope left between the last point and the hand, blocks. */
	public double free;
	/** While flying: how far it has to go and how far it has gone. */
	public double distance, flown;
	/** The face the anchor stuck to. */
	public Direction face = Direction.UP;

	private WebRope(Vec3 anchor) {
		points.add(anchor);
	}

	/** A rope already stuck at {@code anchor}, {@code length} long (tests). */
	public static WebRope held(Vec3 anchor, double length) {
		WebRope r = new WebRope(anchor);
		r.state = State.HELD;
		r.free = length;
		return r;
	}

	/** Shoots a line from {@code eye} along {@code look}: null when nothing is in range or it is too close. */
	public static WebRope shoot(Level level, Vec3 eye, Vec3 look, Vec3 hand) {
		// WEB4 line 8 (J: "water being shot in to water does nothing unless your pulling something out"): a line that
		// meets water before a block sticks to nothing. Something loose in the water is grabbed and reeled out instead.
		if (water(level, eye, look) != null) return null;
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.normalize().scale(RANGE)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (hit.getType() != HitResult.Type.BLOCK) return null;
		if (hit.getLocation().distanceTo(eye) < SHORTEST) return null;
		// A hair off the face, so the anchor's own block never counts as being in the way.
		Vec3 anchor = hit.getLocation().add(new Vec3(hit.getDirection().getStepX(), hit.getDirection().getStepY(), hit.getDirection().getStepZ()).scale(0.05));
		WebRope r = new WebRope(anchor);
		r.face = hit.getDirection();
		r.state = State.FLYING;
		r.distance = anchor.distanceTo(hand);
		r.flown = 0;
		r.free = r.distance;
		return r;
	}

	/**
	 * Where a line shot from {@code eye} along {@code look} goes into water (or lava) before it meets a block within
	 * range, or null. From under water the line goes on through it as before.
	 */
	public static Vec3 water(Level level, Vec3 eye, Vec3 look) {
		if (!level.getFluidState(BlockPos.containing(eye)).isEmpty()) return null;
		Vec3 end = eye.add(look.normalize().scale(RANGE));
		BlockHitResult wet = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
		if (wet.getType() != HitResult.Type.BLOCK || level.getFluidState(wet.getBlockPos()).isEmpty()) return null;
		BlockHitResult solid = clip(level, eye, end);
		if (solid.getType() == HitResult.Type.BLOCK && solid.getLocation().distanceToSqr(eye) <= wet.getLocation().distanceToSqr(eye) + 1e-6) return null;
		return wet.getLocation();
	}

	public Vec3 anchor() {
		return points.get(0);
	}

	/** The point the rope hangs from: the last bend, or the anchor. */
	public Vec3 pivot() {
		return points.get(points.size() - 1);
	}

	/** The rope's whole length, bends included. */
	public double total() {
		double t = free;
		for (int i = 1; i < points.size(); i++) t += points.get(i).distanceTo(points.get(i - 1));
		return t;
	}

	/** The line's flight for one tick; true on the tick it sticks. */
	public boolean fly(Vec3 hand) {
		if (state != State.FLYING) return false;
		flown += LINE_SPEED / 20.0;
		if (flown < distance) return false;
		state = State.HELD;
		free = Math.max(MIN_LENGTH, anchor().distanceTo(hand));
		return true;
	}

	/** Where the flying line's tip is now. */
	public Vec3 tip(Vec3 hand) {
		if (state == State.HELD || distance <= 0) return anchor();
		return hand.lerp(anchor(), Math.min(1, flown / distance));
	}

	/** The rope winds in its own slack: never longer than the hand is from the pivot now. */
	public void takeUpSlack(Vec3 hand) {
		free = Math.max(MIN_LENGTH, Math.min(free, hand.distanceTo(pivot())));
	}

	public void reel(double blocks) {
		free = Math.max(MIN_LENGTH, free - blocks);
	}

	/**
	 * Past its length the hand is put back on the circle: the move that does it (zero when the rope is
	 * slack). The caller also takes away the speed along {@link #outward}.
	 */
	public Vec3 pull(Vec3 hand) {
		Vec3 d = hand.subtract(pivot());
		double dl = d.length();
		if (dl <= free || dl < 1e-6) return Vec3.ZERO;
		return d.scale(-(dl - free) / dl);
	}

	/** From the pivot out to the hand, unit length. */
	public Vec3 outward(Vec3 hand) {
		Vec3 d = hand.subtract(pivot());
		double dl = d.length();
		return dl < 1e-6 ? Vec3.ZERO : d.scale(1 / dl);
	}

	/**
	 * Bends and unbends the rope for the hand's move from {@code before} to {@code after} this tick.
	 * Returns +1 when it wrapped, -1 when it unwrapped, 0 otherwise.
	 */
	public int wrap(Level level, Vec3 before, Vec3 after) {
		if (state != State.HELD) return 0;
		int changed = 0;
		// Unwrap: the bend has straightened (the hand came back past the line through the last two points).
		while (points.size() > 1) {
			Vec3 w = pivot(), prev = points.get(points.size() - 2);
			Vec3 turn = turns.get(turns.size() - 1);
			Vec3 now = w.subtract(prev).cross(after.subtract(w));
			if (now.dot(turn) < 0 && clear(level, prev, after)) {
				free += w.distanceTo(prev);
				points.remove(points.size() - 1);
				turns.remove(turns.size() - 1);
				changed = -1;
			} else break;
		}
		Vec3 pivot = pivot();
		BlockHitResult hit = clip(level, pivot, after);
		if (hit.getType() != HitResult.Type.BLOCK || points.size() > MAX_WRAPS) return changed;
		// The last hand position (between before and after) the pivot could still see.
		Vec3 lo = before, hi = after;
		if (clear(level, pivot, before)) {
			for (int i = 0; i < 10; i++) {
				Vec3 mid = lo.lerp(hi, 0.5);
				if (clear(level, pivot, mid)) lo = mid;
				else hi = mid;
			}
		}
		BlockPos bp = hit.getBlockPos();
		AABB box = new AABB(bp);
		// The edge of that block the rope grazes: the nearest of its 12 edges to the rope as it was.
		Vec3 bestPoint = null, bestDir = null;
		double best = Double.MAX_VALUE;
		double[] xs = {box.minX, box.maxX}, ys = {box.minY, box.maxY}, zs = {box.minZ, box.maxZ};
		for (double y : ys) for (double z : zs) {
			Vec3[] e = closest(new Vec3(box.minX, y, z), new Vec3(box.maxX, y, z), pivot, lo);
			double d = e[0].distanceToSqr(e[1]);
			if (d < best) { best = d; bestPoint = e[0]; bestDir = new Vec3(1, 0, 0); }
		}
		for (double x : xs) for (double z : zs) {
			Vec3[] e = closest(new Vec3(x, box.minY, z), new Vec3(x, box.maxY, z), pivot, lo);
			double d = e[0].distanceToSqr(e[1]);
			if (d < best) { best = d; bestPoint = e[0]; bestDir = new Vec3(0, 1, 0); }
		}
		for (double x : xs) for (double y : ys) {
			Vec3[] e = closest(new Vec3(x, y, box.minZ), new Vec3(x, y, box.maxZ), pivot, lo);
			double d = e[0].distanceToSqr(e[1]);
			if (d < best) { best = d; bestPoint = e[0]; bestDir = new Vec3(0, 0, 1); }
		}
		if (bestPoint == null) return changed;
		// Out from the block, square to that edge, so the rope rounds it a little away.
		Vec3 out = bestPoint.subtract(box.getCenter());
		out = out.subtract(bestDir.scale(out.dot(bestDir)));
		if (out.lengthSqr() < 1e-9) return changed;
		out = out.normalize();
		Vec3 w = bestPoint.add(out.scale(WRAP_OUT));
		if (!clear(level, pivot, w)) {
			w = bestPoint.add(out.scale(0.05));
			if (!clear(level, pivot, w)) return changed;
		}
		double seg = pivot.distanceTo(w);
		if (seg < 0.25 || seg >= free) return changed;
		Vec3 turn = w.subtract(pivot).cross(after.subtract(w));
		if (turn.lengthSqr() < 1e-9) return changed;
		points.add(w);
		turns.add(turn.normalize());
		// The rope's length is kept: what is wrapped is taken off what hangs free.
		free = Math.max(MIN_LENGTH, free - seg);
		return 1;
	}

	/** Takes off the last bend, its length back onto the free rope (the pull reached it). */
	public void unbend() {
		if (points.size() < 2) return;
		free += pivot().distanceTo(points.get(points.size() - 2));
		points.remove(points.size() - 1);
		turns.remove(turns.size() - 1);
	}

	/**
	 * The swing's exit boost (J, 6 Dec: "a small double jump like boost ... it should give you height depending on
	 * your swing like an exit upward"): any fall is stopped, then a jump's lift plus a share of the swing's speed.
	 * {@code v} in blocks/tick.
	 */
	public static Vec3 boost(Vec3 v) {
		double lift = BOOST_UP + BOOST_PER_SPEED * Math.min(BOOST_MOST, v.length());
		return new Vec3(v.x, Math.max(0, v.y) + lift, v.z);
	}

	/**
	 * The top of the wall {@code anchor} is stuck to: the first open block above the one behind its face, up to 8
	 * up; past that (a ceiling) a block above the anchor.
	 */
	public static double wallTop(Level level, Vec3 anchor, Direction face) {
		BlockPos behind = BlockPos.containing(anchor.x - face.getStepX() * 0.2, anchor.y - face.getStepY() * 0.2, anchor.z - face.getStepZ() * 0.2);
		for (int k = 1; k <= 8; k++) {
			BlockPos up = behind.above(k);
			if (level.getBlockState(up).getCollisionShape(level, up).isEmpty()) return up.getY();
		}
		return anchor.y + 1;
	}

	/**
	 * The fling's speed, blocks/tick (J, 6 Dec ~03:50: "fling me forward as an arc all the way past the wall with a
	 * huge momentum boost over and past it atleast 50+ blocks ... should always just launch you over"): an arc from
	 * {@code feet} that is at least {@code clearY} high all the way across the wall ({@code over}, the anchor, and
	 * {@link #FLING_PAST} beyond it) and comes back down to the feet's height {@code past} blocks beyond the anchor.
	 * Worked out in the air the fling keeps: the game's fall (0.08 down, 0.98 kept), {@link #DRAG} sideways.
	 */
	public static Vec3 slingshot(Vec3 feet, Vec3 over, double clearY, double past) {
		Vec3 flat = new Vec3(over.x - feet.x, 0, over.z - feet.z);
		double wall = flat.length();
		Vec3 dir = wall < 1e-4 ? Vec3.ZERO : flat.scale(1 / wall);
		double need = Math.max(1, clearY - feet.y), far = wall + past;
		double vy = Math.sqrt(2 * 0.08 * need), side = 0;
		for (int i = 0; i < 120; i++, vy *= 1.03) {
			// Ticks till it is back down at the feet's height.
			int land = 0;
			double y = 0;
			for (double v = vy; land < 400 && (land == 0 || y > 0); v = (v - 0.08) * 0.98, land++) y += v;
			side = far * (1 - DRAG) / (1 - Math.pow(DRAG, land));
			if (side > FLING_FASTEST) continue;
			// High enough from just before the wall to just past it?
			boolean clears = true;
			double x = 0, h = 0, vh = side, v = vy;
			for (int t = 0; t < land && x < wall + FLING_PAST; t++) {
				x += vh;
				h += v;
				vh *= DRAG;
				v = (v - 0.08) * 0.98;
				if (x > wall - 0.6 && h < need) clears = false;
			}
			if (clears) break;
		}
		return dir.scale(Math.min(side, FLING_FASTEST)).add(0, vy, 0);
	}

	/** The height a fling clears: the wall's {@code top} (or the anchor's {@code overY}) plus {@link #FLING_CLEAR}, more the tighter, x1.5 more with two lines. */
	public static double flingClear(double top, double overY, double tension, int lines) {
		return Math.max(top, overY) + FLING_CLEAR + FLING_EXTRA * tension * (lines > 1 ? 1.5 : 1);
	}

	/** How far past the anchor a fling comes down: {@link #FLING_FAR_MIN} plus up to {@link #FLING_FAR} with the tension, x1.25 with two lines. */
	public static double flingPast(double tension, int lines) {
		return (FLING_FAR_MIN + FLING_FAR * tension) * (lines > 1 ? 1.25 : 1);
	}

	/**
	 * Flies a fling from {@code go} (blocks/tick) the way the client does (sideways x{@link #DRAG} a tick, the game's
	 * fall up and down) until it is back at its start height: {distance sideways, highest point, height at {@code wall}
	 * blocks out, ticks}. Tests and the Builder's table.
	 */
	public static double[] flyFling(Vec3 go, double wall) {
		double side = Math.sqrt(go.x * go.x + go.z * go.z), up = go.y, x = 0, y = 0, top = 0, atWall = Double.NaN;
		int t = 0;
		while (t < 600 && (t == 0 || y > 0)) {
			double x0 = x, y0 = y;
			x += side;
			y += up;
			side *= DRAG;
			up = (up - 0.08) * 0.98;
			top = Math.max(top, y);
			if (Double.isNaN(atWall) && x >= wall) atWall = y0 + (y - y0) * (wall - x0) / Math.max(1e-9, x - x0);
			t++;
		}
		return new double[] {x, top, atWall, t};
	}

	/**
	 * WEBSWING2: how high the jump-swing goes: {@link #JUMP_OVER} over the usual height of {@code heights} (what stands
	 * near you, blocks above your feet: the three-quarter mark, so a few gaps between houses or trees do not pull it
	 * down), at least {@link #JUMP_MIN}, at most {@link #JUMP_MOST}, and never more than 3 over the anchor
	 * ({@code pivotUp} above your feet) so the line stays taut.
	 */
	public static double jumpHeight(double[] heights, double pivotUp) {
		double[] s = heights.clone();
		java.util.Arrays.sort(s);
		double usual = s.length == 0 ? 0 : s[(int) Math.floor(0.75 * (s.length - 1))];
		double h = Math.max(JUMP_MIN, Math.min(JUMP_MOST, usual + JUMP_OVER));
		return Math.max(JUMP_MIN, Math.min(h, pivotUp + 3));
	}

	/**
	 * WEBSWING2: the jump-swing's speed, blocks/tick: up enough for its top to be {@code height} over the feet in the
	 * air it flies (the game's fall with {@link #JUMP_WEIGHT} of gravity for {@link #JUMP_FLOAT} ticks), and toward the
	 * anchor at {@link #JUMP_SIDE} (less when the anchor is nearly overhead).
	 */
	public static Vec3 jumpSwing(Vec3 feet, Vec3 pivot, double height) {
		double vy = 0.42;
		while (vy < 4 && floatApex(vy) < height) vy += 0.02;
		Vec3 flat = new Vec3(pivot.x - feet.x, 0, pivot.z - feet.z);
		double far = flat.length();
		Vec3 side = far < 1e-4 ? Vec3.ZERO : flat.scale(JUMP_SIDE * Math.min(1, far / 4) / far);
		return side.add(0, vy, 0);
	}

	/** How high a jump at {@code vy} goes with the jump-swing's lighter gravity for its first ticks. */
	public static double floatApex(double vy) {
		double y = 0;
		int t = 0;
		for (double v = vy; v > 0 && t < 400; t++) {
			y += v;
			double g = t < JUMP_FLOAT ? 0.08 * JUMP_WEIGHT : 0.08;
			v = (v - g) * 0.98;
		}
		return y;
	}

	/**
	 * WEBSWING2 (J, 15 Dec: "the momentum keeps going even if it hit something itll just kind of glitch me through"):
	 * the speed {@code v} with every axis taken away that the body was stopped on: it meant to move {@code meant} this
	 * tick and moved {@code moved}; an axis it got less than {@link #BLOCKED} of the way along (or went back on) is a hit.
	 * Floors are left to the game (it needs the small fall each tick to know you stand); a ceiling stops the rise.
	 */
	public static Vec3 stopBlocked(Vec3 meant, Vec3 moved, Vec3 v) {
		boolean ceiling = meant.y > 0 && blocked(meant.y, moved.y);
		return new Vec3(blocked(meant.x, moved.x) ? 0 : v.x, ceiling ? Math.min(0, v.y) : v.y, blocked(meant.z, moved.z) ? 0 : v.z);
	}

	/** Whether a move of {@code meant} along one axis that came to {@code moved} was stopped. */
	public static boolean blocked(double meant, double moved) {
		if (Math.abs(meant) < 0.05) return false;
		return moved * Math.signum(meant) < Math.abs(meant) * BLOCKED;
	}

	/**
	 * WEBSWING2: what stands near {@code feet} toward {@code toward} (any way when it is overhead): for columns 3-9
	 * blocks out across a 140° fan, how many solid blocks rise from the feet's level (up to 16). The jump-swing clears
	 * their average.
	 */
	public static double[] nearbyHeights(Level level, Vec3 feet, Vec3 toward) {
		Vec3 flat = new Vec3(toward.x - feet.x, 0, toward.z - feet.z);
		boolean around = flat.lengthSqr() < 4;
		double base = around ? 0 : Math.atan2(flat.z, flat.x);
		List<Double> out = new ArrayList<>();
		int base0 = (int) Math.floor(feet.y + 0.01);
		for (int a = 0; a < (around ? 12 : 8); a++) {
			double turn = around ? a * Math.PI / 6 : base + Math.toRadians(-70 + a * 20);
			for (int r = 3; r <= 9; r += 2) {
				int x = (int) Math.floor(feet.x + Math.cos(turn) * r), z = (int) Math.floor(feet.z + Math.sin(turn) * r);
				int h = 0;
				while (h < 16) {
					BlockPos p = new BlockPos(x, base0 + h, z);
					if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()) break;
					h++;
				}
				out.add((double) h);
			}
		}
		double[] hs = new double[out.size()];
		for (int i = 0; i < hs.length; i++) hs[i] = out.get(i);
		return hs;
	}

	/** How high a fall-air jump at {@code vy} blocks/tick goes. */
	static double apex(double vy) {
		double y = 0;
		for (double v = vy; v > 0; v = (v - 0.08) * 0.98) y += v;
		return y;
	}

	/** Whether nothing solid lies between {@code a} and {@code b}. */
	public static boolean clear(Level level, Vec3 a, Vec3 b) {
		return clip(level, a, b).getType() != HitResult.Type.BLOCK;
	}

	private static BlockHitResult clip(Level level, Vec3 a, Vec3 b) {
		return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
	}

	/** The closest points between segment p0-p1 and segment q0-q1: {on p, on q}. */
	static Vec3[] closest(Vec3 p0, Vec3 p1, Vec3 q0, Vec3 q1) {
		Vec3 d1 = p1.subtract(p0), d2 = q1.subtract(q0), r = p0.subtract(q0);
		double a = d1.dot(d1), e = d2.dot(d2), f = d2.dot(r);
		double s, t;
		if (e < 1e-12) {
			t = 0;
			s = a < 1e-12 ? 0 : clamp(-d1.dot(r) / a);
		} else {
			double c = d1.dot(r), b = d1.dot(d2), denom = a * e - b * b;
			s = denom > 1e-12 ? clamp((b * f - c * e) / denom) : 0;
			t = (b * s + f) / e;
			if (t < 0) { t = 0; s = clamp(-c / a); }
			else if (t > 1) { t = 1; s = clamp((b - c) / a); }
		}
		return new Vec3[] {p0.add(d1.scale(s)), q0.add(d2.scale(t))};
	}

	private static double clamp(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	/** Where a hand is: held up {@link #HAND_UP} above the feet, out to its side ({@code side} +1 right, -1 left). */
	public static Vec3 hand(Vec3 feet, float yawDeg, int side) {
		double yaw = Math.toRadians(yawDeg);
		// The body's right, for a yaw where 0 faces +z.
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		return feet.add(rx * HAND_SIDE * side, HAND_UP, rz * HAND_SIDE * side);
	}
}
