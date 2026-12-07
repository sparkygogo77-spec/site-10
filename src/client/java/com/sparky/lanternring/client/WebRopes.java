package com.sparky.lanternring.client;

import com.sparky.lanternring.web.RopeSim;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Iterator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * WEB4 line 9: every web line on screen is a real rope ({@link RopeSim}), the shooter's swing line, a mob pulled in,
 * a thing grabbed and swung, the line to a glob, yours and every other player's. A renderer asks for a line by its
 * key each frame with where its ends are drawn; the ropes are stepped once per game tick from those ends, and a rope
 * nobody drew for two ticks is dropped. Every player's client runs the same rope from the same ends, so others see
 * the same rope you do.
 */
public final class WebRopes {
	/** Kinds of line, the high bits of a key. */
	public static final int OWN = 1, REMOTE = 2, PULLED = 3, GRABBED = 4, GLOB = 5;

	private static final class Entry {
		final RopeSim sim = new RopeSim();
		Vec3 a, b;
		double length, floor, reel;
		long seen;
	}

	private static final Long2ObjectMap<Entry> ROPES = new Long2ObjectOpenHashMap<>();
	private static long clock;

	private WebRopes() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(WebRopes::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ROPES.clear());
	}

	/** A line's key: its kind, the entity it belongs to and the hand. */
	public static long key(int kind, int entity, int hand) {
		return ((long) kind << 40) | ((long) (entity & 0xFFFFFFFFL) << 1) | (hand & 1);
	}

	/** A rope {@code length} long between {@code a} and {@code b}, drawn this frame. */
	public static Vec3[] fixed(long key, Vec3 a, Vec3 b, double length, float partial) {
		Entry e = entry(key, a, b, length);
		e.length = length;
		e.reel = 0;
		return e.sim.path(a, b, partial);
	}

	/**
	 * A rope that starts as long as its ends are apart and is wound in {@code reel} blocks a tick down to {@code floor}
	 * (a grabbed thing reeled to the hold, a mob pulled in): when the far end comes in faster than that, it goes slack.
	 */
	public static Vec3[] reeled(long key, Vec3 a, Vec3 b, double floor, double reel, float partial) {
		Entry e = entry(key, a, b, a.distanceTo(b));
		e.floor = floor;
		e.reel = reel;
		return e.sim.path(a, b, partial);
	}

	private static Entry entry(long key, Vec3 a, Vec3 b, double length) {
		Entry e = ROPES.get(key);
		if (e == null) {
			e = new Entry();
			e.length = length;
			ROPES.put(key, e);
		}
		e.a = a;
		e.b = b;
		e.seen = clock;
		if (!e.sim.started()) e.sim.step(a, b, e.length);
		return e;
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.isPaused()) return;
		clock++;
		for (Iterator<Entry> it = ROPES.values().iterator(); it.hasNext(); ) {
			Entry e = it.next();
			if (clock - e.seen > 2) {
				it.remove();
				continue;
			}
			if (e.reel > 0) e.length = Math.max(e.floor, e.length - e.reel);
			e.sim.step(e.a, e.b, e.length);
		}
	}

	/** Ropes alive now (tests). */
	public static int count() {
		return ROPES.size();
	}
}
