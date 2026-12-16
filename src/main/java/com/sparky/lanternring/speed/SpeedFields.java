package com.sparky.lanternring.speed;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * ⚡ SUPERSPEED's time-slow: round each runner at the top of a run, the world ticks once in {@code period} ticks (mobs,
 * arrows, dropped things, falling blocks). The server's list slows the real game (ServerLevelSpeedMixin); the client's
 * list slows what the client moves by itself (arrows, items) and stretches their drawing between ticks so it stays
 * smooth (ClientLevelSpeedMixin, EntityRenderDispatcherSpeedMixin). Players, and anything carrying one, never slow.
 * In singleplayer both sides share this class, so each side has its own list.
 */
public final class SpeedFields {
	/** A slowed patch of world round a runner. */
	public record Field(int owner, double x, double y, double z, double radius, int period) {
	}

	private static volatile List<Field> server = List.of(), client = List.of();
	/** The local player may stand on water this tick (client only: the run's own move). */
	private static volatile Entity waterRunner;

	private SpeedFields() {
	}

	public static void setServer(List<Field> fields) {
		server = List.copyOf(fields);
	}

	public static void setClient(List<Field> fields) {
		client = List.copyOf(fields);
	}

	public static List<Field> client() {
		return client;
	}

	public static List<Field> server() {
		return server;
	}

	/** How many ticks per world tick for this entity (1 = normal): the slowest field it stands in. */
	public static int period(Entity e, boolean clientSide) {
		List<Field> fields = clientSide ? client : server;
		if (fields.isEmpty() || e instanceof Player) return 1;
		int best = 1;
		for (Field f : fields) {
			if (f.period <= best || f.owner == e.getId()) continue;
			double dx = e.getX() - f.x, dy = e.getY() - f.y, dz = e.getZ() - f.z;
			if (dx * dx + dy * dy + dz * dz <= f.radius * f.radius) best = f.period;
		}
		if (best > 1 && e.isVehicle() && e.getPassengersAndSelf().anyMatch(p -> p instanceof Player)) return 1;
		return best;
	}

	public static void setWaterRunner(Entity e) {
		waterRunner = e;
	}

	/** The local player while running fast (client): its steps patter instead of sounding every block. */
	private static volatile Entity fastRunner;

	public static void setFastRunner(Entity e) {
		fastRunner = e;
	}

	public static boolean isFastRunner(Entity e) {
		return e != null && e == fastRunner;
	}

	/** Whether this entity runs on water now (only the local player, on the client: the server takes the client's word). */
	public static boolean walksOnWater(Entity e) {
		return e != null && e == waterRunner;
	}
}
