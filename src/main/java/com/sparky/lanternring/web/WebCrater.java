package com.sparky.lanternring.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * WEB5: the web slam's crater. Where a web slam lands, the ground cracks in a ring sized by the fall (the game's
 * own block-breaking cracks, deepest in the middle, lighter toward the rim), held a moment, then fading out over
 * about three seconds; the client throws chunks of the ground out of it ({@link #chunk}, sent by WebShooters as a
 * CRATER line message). No block is changed: the cracks are only drawn.
 */
public final class WebCrater {
	/** The crater's radius: this at the least, growing this much a block fallen, never past the most. */
	public static final double MIN_RADIUS = 1.5, PER_BLOCK = 0.2, MAX_RADIUS = 5;
	/** Ticks the cracks hold at full, and ticks until they are gone (~3 s). */
	public static final int HOLD = 10, FADE = 60;

	/** One cracked block: the id the cracks are sent under, its place, its deepest stage (1..9) and the last one sent. */
	public static final class Crack {
		public final int id;
		public final BlockPos pos;
		public final int start;
		int sent;

		Crack(int id, BlockPos pos, int start) {
			this.id = id;
			this.pos = pos;
			this.start = start;
			this.sent = start;
		}

		/** The stage last sent (-1 once cleared). */
		public int sent() {
			return sent;
		}
	}

	/** A crater: its level, middle, radius, the ground's block and top, its cracks and its age in ticks. */
	public static final class Crater {
		public final ServerLevel level;
		public final Vec3 middle;
		public final double radius, top;
		public final BlockState ground;
		public final List<Crack> cracks = new ArrayList<>();
		int age;

		Crater(ServerLevel level, Vec3 middle, double radius, BlockState ground, double top) {
			this.level = level;
			this.middle = middle;
			this.radius = radius;
			this.ground = ground;
			this.top = top;
		}

		public int age() {
			return age;
		}

		/** Whether its cracks are still drawn. */
		public boolean alive() {
			return age < FADE;
		}
	}

	private static final List<Crater> LIVE = new ArrayList<>();
	private static final Map<UUID, Crater> LAST = new HashMap<>();
	/** Crack ids count down from here: no entity has them, so nobody's own breaking is mixed up with a crater's. */
	private static int nextId = -0x4000_0000;

	private WebCrater() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WebCrater::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
			LIVE.clear();
			LAST.clear();
		});
	}

	/** The crater's radius after a fall of {@code fell} blocks. */
	public static double radius(double fell) {
		return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, MIN_RADIUS + Math.max(0, fell) * PER_BLOCK));
	}

	/** How deep a block {@code dist} from the middle of a crater of {@code radius} cracks at first: 9 in the middle, 1 at the rim. */
	public static int stage(double dist, double radius) {
		double near = 1 - dist / (radius + 0.5);
		return Math.max(1, Math.min(9, (int) Math.round(1 + 8 * near)));
	}

	/** The stage a crack that started at {@code start} shows at {@code age} ticks: held, then fading; -1 once gone. */
	public static int stageAt(int start, int age) {
		if (age >= FADE) return -1;
		if (age < HOLD) return start;
		int s = (int) Math.ceil(start * (1 - (age - HOLD) / (double) (FADE - HOLD)));
		return s <= 0 ? -1 : s;
	}

	/** How many chunks a crater of {@code radius} throws. */
	public static int chunks(double radius) {
		return (int) Math.round(6 + 4 * radius);
	}

	/**
	 * A thrown chunk's speed, blocks/tick: out along {@code away} (flat, length 1) and up, harder from near the middle
	 * ({@code near} 1) and from a bigger crater; {@code jitter} 0..1 varies it.
	 */
	public static Vec3 chunk(Vec3 away, double near, double radius, double jitter) {
		double size = radius / MAX_RADIUS;
		double out = (0.12 + 0.22 * near) * (0.6 + 0.4 * size) * (0.8 + 0.4 * jitter);
		double up = (0.3 + 0.25 * near) * (0.7 + 0.3 * size) * (0.85 + 0.3 * jitter);
		return new Vec3(away.x * out, up, away.z * out);
	}

	/** The last crater {@code player}'s slam made (tests), or null. */
	public static Crater last(ServerPlayer player) {
		return LAST.get(player.getUUID());
	}

	/** A web slam by {@code player} landed at {@code feet} after falling {@code fell} blocks: crack the ground round it. */
	public static Crater start(ServerPlayer player, Vec3 feet, double fell) {
		ServerLevel level = player.level();
		double r = radius(fell);
		BlockPos under = BlockPos.containing(feet.x, feet.y - 0.2, feet.z);
		BlockPos middle = surface(level, under);
		if (middle == null) return null;
		Crater c = new Crater(level, feet, r, level.getBlockState(middle), middle.getY() + 1);
		int reach = (int) Math.ceil(r);
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				double dist = Math.sqrt((middle.getX() + 0.5 + dx - feet.x) * (middle.getX() + 0.5 + dx - feet.x)
						+ (middle.getZ() + 0.5 + dz - feet.z) * (middle.getZ() + 0.5 + dz - feet.z));
				if (dist > r) continue;
				BlockPos top = surface(level, middle.offset(dx, 0, dz));
				if (top == null) continue;
				Crack k = new Crack(nextId--, top, stage(dist, r));
				if (nextId > -0x1000) nextId = -0x4000_0000;
				c.cracks.add(k);
				level.destroyBlockProgress(k.id, k.pos, k.start);
			}
		}
		LIVE.add(c);
		LAST.put(player.getUUID(), c);
		return c;
	}

	/** The top solid block of the column at {@code at}, looking one up and two down, or null. */
	static BlockPos surface(ServerLevel level, BlockPos at) {
		for (int dy = 1; dy >= -2; dy--) {
			BlockPos p = at.offset(0, dy, 0);
			BlockState s = level.getBlockState(p);
			if (s.isAir() || !s.isFaceSturdy(level, p, Direction.UP)) continue;
			BlockPos above = p.above();
			if (level.getBlockState(above).getCollisionShape(level, above).isEmpty()) return p;
		}
		return null;
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Crater> it = LIVE.iterator(); it.hasNext(); ) {
			Crater c = it.next();
			c.age++;
			for (Crack k : c.cracks) {
				int s = stageAt(k.start, c.age);
				if (s != k.sent) {
					k.sent = s;
					c.level.destroyBlockProgress(k.id, k.pos, s);
				}
			}
			if (!c.alive()) it.remove();
		}
	}
}
