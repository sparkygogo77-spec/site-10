package com.sparky.lanternring.test;

import com.sparky.lanternring.net.WebLinePayload;
import com.sparky.lanternring.web.RopeSim;
import com.sparky.lanternring.web.WebCrater;
import com.sparky.lanternring.web.WebPoses;
import com.sparky.lanternring.web.WebShooters;
import com.sparky.lanternring.web.WebSplat;
import com.sparky.lanternring.web.WebState;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * WEB5 on a server with no window: the slam crater (cracks in a ring sized by the fall, gone in 3 s, chunks thrown
 * out), the glob's splat lying flat on the face it hit, other players' wrist turn passed on in the line message,
 * WEBPOSES' takes packed for the web states, and a dropped line hanging from its anchor.
 */
public class WebFiveServerTest {
	private static void near(GameTestHelper h, double got, double want, double tol, String what) {
		h.assertTrue(Math.abs(got - want) <= tol, what + ": " + got + " (want " + want + ")");
	}

	/** Job 1: a slam after a 10-block fall cracks a 3.5-block ring of the floor, deepest in the middle, gone in 3 s. */
	@GameTest(maxTicks = 200)
	public void slamCraterRing(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		// High in open air (WEB4's lesson: the test box has walls), on a stone floor built for it.
		Vec3 feet = h.absoluteVec(new Vec3(1.5, 41, 1.5));
		int floorY = (int) Math.floor(feet.y) - 1;
		for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++)
			level.setBlock(new BlockPos((int) Math.floor(feet.x) + x, floorY, (int) Math.floor(feet.z) + z), Blocks.STONE.defaultBlockState(), 2);
		ServerPlayer player = h.makeMockServerPlayerInLevel();
		player.snapTo(feet.x, feet.y, feet.z, 0f, 0f);
		near(h, WebCrater.radius(0), WebCrater.MIN_RADIUS, 1e-9, "a hop's crater");
		near(h, WebCrater.radius(10), 3.5, 1e-9, "a 10-block fall's crater");
		near(h, WebCrater.radius(200), WebCrater.MAX_RADIUS, 1e-9, "the biggest crater");
		WebShooters.slam(player, 10, false);
		WebCrater.Crater c = WebCrater.last(player);
		h.assertTrue(c != null, "the slam made no crater");
		near(h, c.radius, 3.5, 1e-9, "crater radius");
		near(h, c.top, floorY + 1, 1e-9, "the crater's top is the floor's");
		h.assertTrue(c.ground.is(Blocks.STONE), "the crater's ground is the stone floor");
		// pi x 3.5 x 3.5 = 38 blocks, give or take the edge.
		h.assertTrue(c.cracks.size() >= 30 && c.cracks.size() <= 50, "cracked blocks: " + c.cracks.size());
		int deepest = 0, rim = 9;
		for (WebCrater.Crack k : c.cracks) {
			h.assertTrue(k.pos.getY() == floorY, "a crack off the floor at " + k.pos);
			double d = Math.sqrt(Math.pow(k.pos.getX() + 0.5 - feet.x, 2) + Math.pow(k.pos.getZ() + 0.5 - feet.z, 2));
			h.assertTrue(d <= c.radius + 1e-9, "a crack outside the ring");
			if (d < 0.5) deepest = Math.max(deepest, k.start);
			if (d > 2.8) rim = Math.min(rim, k.start);
		}
		h.assertTrue(deepest == 9, "the middle cracks deepest: " + deepest);
		h.assertTrue(rim <= 3, "the rim cracks lightly: " + rim);
		// The fade: held, then lighter, then gone at 3 s.
		h.assertTrue(WebCrater.stageAt(9, 0) == 9 && WebCrater.stageAt(9, WebCrater.HOLD - 1) == 9, "held at first");
		int mid = WebCrater.stageAt(9, 35);
		h.assertTrue(mid > 0 && mid < 9, "half faded: " + mid);
		h.assertTrue(WebCrater.stageAt(9, WebCrater.FADE) == -1 && WebCrater.FADE == 60, "gone at 3 s");
		// Chunks: thrown out and up, harder from the middle and from a bigger crater.
		Vec3 away = new Vec3(1, 0, 0);
		Vec3 mid1 = WebCrater.chunk(away, 1, 3.5, 0.5), edge = WebCrater.chunk(away, 0, 3.5, 0.5), big = WebCrater.chunk(away, 1, 5, 0.5);
		h.assertTrue(mid1.x > 0 && mid1.y > 0 && Math.abs(mid1.z) < 1e-9, "a chunk flies out and up");
		h.assertTrue(mid1.x > edge.x && mid1.y > edge.y, "the middle throws harder");
		h.assertTrue(big.length() > mid1.length(), "a bigger crater throws harder");
		h.assertTrue(WebCrater.chunks(5) > WebCrater.chunks(1.5), "a bigger crater throws more");
		h.runAfterDelay(WebCrater.FADE + 2, () -> {
			h.assertTrue(!c.alive(), "the crater outlived 3 s");
			for (WebCrater.Crack k : c.cracks) h.assertTrue(k.sent() == -1, "a crack left on the floor");
			h.succeed();
		});
	}

	/** Job 2: a glob on a block splats flat on the face it hit, back toward the shooter. */
	@GameTest
	public void globSplatsOnTheFace(GameTestHelper h) {
		h.assertTrue(WebSplat.face(new Vec3(5.0, 64.3, 2.7), new Vec3(1, 0.1, 0.2)) == Direction.WEST, "shot east into a wall: its west face");
		h.assertTrue(WebSplat.face(new Vec3(3.4, 70.0, 1.2), new Vec3(0.1, -1, 0)) == Direction.UP, "shot down onto the ground: its top");
		h.assertTrue(WebSplat.face(new Vec3(3.4, 72.0, 1.2), new Vec3(0.1, 1, 0)) == Direction.DOWN, "shot up into a ceiling: its underside");
		// On a block's edge: the axis it flew along most wins.
		h.assertTrue(WebSplat.face(new Vec3(3.4, 70.0, 2.0), new Vec3(0.2, -0.3, -0.9)) == Direction.SOUTH, "at an edge, flying north: the south face");
		for (Direction face : Direction.values()) {
			Vec3 hit = new Vec3(10.0 + face.getStepX() * 0.5, 64.5 + face.getStepY() * 0.5, -3.5 + face.getStepZ() * 0.5);
			Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
			List<Vec3[]> strands = WebSplat.strands(hit, face, 0.6, 7);
			h.assertTrue(strands.size() == WebSplat.SPOKES * 3, "spokes and two rings");
			for (Vec3[] s : strands) {
				for (Vec3 p : s) {
					Vec3 d = p.subtract(hit);
					near(h, d.dot(n), WebSplat.LIFT, 1e-9, "laid on the " + face + " face");
					Vec3 flat = d.subtract(n.scale(d.dot(n)));
					h.assertTrue(flat.length() <= 0.6 + 1e-9, "inside the splat on " + face);
				}
			}
		}
		h.assertTrue(!WebSplat.strands(Vec3.ZERO, Direction.UP, 0.5, 1).get(0)[2].equals(WebSplat.strands(Vec3.ZERO, Direction.UP, 0.5, 2).get(0)[2]),
				"two globs do not splat alike");
		h.succeed();
	}

	/** Job 3: a hand's state and wrist turn go in the line message and the server keeps and passes on only sane ones. */
	@GameTest
	public void othersSeeTheWristTurn(GameTestHelper h) {
		WebLinePayload sent = new WebLinePayload(42, 1, WebLinePayload.STATE, 137.5, 0, 0, WebState.ARMED.ordinal());
		ByteBuf buf = Unpooled.buffer();
		WebLinePayload.CODEC.encode(buf, sent);
		WebLinePayload got = WebLinePayload.CODEC.decode(buf);
		h.assertTrue(got.equals(sent), "the state byte goes through the wire: " + got);
		h.assertTrue(new WebLinePayload(1, 0, WebLinePayload.STICK, 0, 0, 0).state() == -1, "a line message with no state");
		ServerPlayer player = h.makeMockServerPlayerInLevel();
		h.assertTrue(WebShooters.state(player, 1) == -1, "no state before one is sent");
		WebShooters.handle(player, new WebLinePayload(player.getId(), 1, WebLinePayload.STATE, 140, 0, 0, WebState.PULLING.ordinal()));
		h.assertTrue(WebShooters.state(player, 1) == WebState.PULLING.ordinal(), "the off hand's state is kept");
		near(h, WebShooters.roll(player, 1), 140, 1e-9, "the off hand's turn is kept");
		h.assertTrue(WebShooters.state(player, 0) == -1, "the main hand is untouched");
		WebShooters.handle(player, new WebLinePayload(player.getId(), 1, WebLinePayload.STATE, 30, 0, 0, 99));
		WebShooters.handle(player, new WebLinePayload(player.getId(), 1, WebLinePayload.STATE, 999, 0, 0, WebState.FIRED.ordinal()));
		WebShooters.handle(player, new WebLinePayload(player.getId(), 1, WebLinePayload.STATE, Double.NaN, 0, 0, WebState.FIRED.ordinal()));
		h.assertTrue(WebShooters.state(player, 1) == WebState.PULLING.ordinal(), "a state that does not exist is refused");
		near(h, WebShooters.roll(player, 1), 140, 1e-9, "a turn no wrist can make is refused");
		h.succeed();
	}

	/** Job 4: WEBPOSES' takes are packed, and every web state with a whole-body move has its take. */
	@GameTest
	public void webPosesPacked(GameTestHelper h) {
		h.assertTrue(WebPoses.all().size() == 18, "six moves x three takes: " + WebPoses.all().size());
		int with = 0;
		for (WebState s : WebState.values()) {
			WebPoses.Take t = WebPoses.forState(s);
			if (s.poseMove() == null) {
				h.assertTrue(t == null, s + " has no move but a take");
				continue;
			}
			with++;
			h.assertTrue(t != null, s + "'s take " + s.poseTake() + " is not packed");
			h.assertTrue(t.move().equals(s.poseMove()), s + " plays a take of another move");
			h.assertTrue(t.ticks() >= 5, s + "'s take is " + t.ticks() + " ticks");
			for (float[][] tick : t.parts()) {
				h.assertTrue(tick.length == 6, "six parts a tick");
				for (float[] part : tick) for (float v : part) h.assertTrue(Float.isFinite(v) && Math.abs(v) < 400, s + ": a part turned " + v);
			}
		}
		h.assertTrue(with == 7, "states with a take: " + with);
		h.assertTrue(WebPoses.forState(WebState.IDLE) == null && WebPoses.forState(WebState.SWINGING) == null, "the swing is the line's own aim");
		h.succeed();
	}

	/** Job 5: a dropped line hangs from its anchor at its own length, falling below it, and settles. */
	@GameTest
	public void droppedLineHangs(GameTestHelper h) {
		RopeSim rope = new RopeSim();
		Vec3 hand = new Vec3(0, 0, 0), anchor = new Vec3(3, 0, 0);
		for (int i = 0; i < 10; i++) rope.step(hand, anchor, 4);
		h.assertTrue(!rope.loose(), "held at both ends");
		for (int i = 0; i < RopeSimLength.HANG; i++) rope.hang(anchor);
		h.assertTrue(rope.loose(), "let go at the hand");
		Vec3 end = rope.point(0, 1), stuck = rope.point(rope.segments(), 1);
		near(h, stuck.distanceTo(anchor), 0, 1e-9, "still stuck at the anchor");
		h.assertTrue(end.y < anchor.y - 1.5, "the free end fell below the anchor: " + end.y);
		h.assertTrue(end.distanceTo(anchor) <= 4 * 1.03, "no longer than the rope: " + end.distanceTo(anchor));
		near(h, rope.drawnLength(), 4, 4 * 0.03, "the rope keeps its length hanging");
		double before = rope.energy();
		for (int i = 0; i < 60; i++) rope.hang(anchor);
		h.assertTrue(rope.energy() < before, "it settles: " + rope.energy() + " after " + before);
		Vec3 low = rope.point(0, 1);
		// Measured in plain Java: 3 s on it still swings ~0.6 either side of straight down.
		near(h, low.x, anchor.x, 1.0, "hanging nearly straight down: x");
		h.assertTrue(low.y < anchor.y - 3.3, "hanging nearly straight down: " + low.y);
		h.succeed();
	}

	/** The client's hang time (WebRopes.HANG), here so the server test needs no client class. */
	private static final class RopeSimLength {
		static final int HANG = 20;
	}
}
