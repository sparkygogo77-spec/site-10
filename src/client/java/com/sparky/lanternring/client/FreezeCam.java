package com.sparky.lanternring.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Freeze (J, 2026-12-06): "freeze the game ... markup from my pov or 3d camera view ... free camera style". In
 * single player the integrated server's tick rate manager is frozen (the same freeze as {@code /tick freeze}): the
 * world stands still while the screen keeps drawing. The free camera then flies from the player's own eye while the
 * body stays put (CameraMixin reads {@link #active}, {@link #pos}, {@link #yaw}, {@link #pitch}). In a server world
 * the client cannot stop the world, so only the still markup works there.
 */
public final class FreezeCam {
	/** What a freeze did to the world; a test replaces it to see the call without a server. */
	public interface Ticker {
		boolean freeze(Minecraft mc, boolean on);
	}

	public static volatile Ticker ticker = FreezeCam::freezeServer;
	/** True while the world is frozen by us. */
	public static boolean frozen;
	/** True while the free camera is the view. */
	public static boolean active;
	public static Vec3 pos = Vec3.ZERO;
	public static float yaw, pitch;
	/** Blocks per second; the wheel changes it. */
	public static double speed = 6;
	/** Set while the screen is hidden for a picture, so closing it does not unfreeze. */
	public static boolean capturing;

	private FreezeCam() {
	}

	private static boolean freezeServer(Minecraft mc, boolean on) {
		var server = mc.getSingleplayerServer();
		if (server == null) return false;
		server.tickRateManager().setFrozen(on);
		return true;
	}

	/** Freezes the world if it can be frozen here. Returns whether the world really stopped. */
	public static boolean freeze(Minecraft mc) {
		boolean stopped = ticker.freeze(mc, true);
		frozen = stopped;
		return stopped;
	}

	public static void thaw(Minecraft mc) {
		if (frozen) ticker.freeze(mc, false);
		frozen = false;
		active = false;
	}

	/** Starts the free camera at the player's eye, looking where the player looks. */
	public static void enter(Minecraft mc) {
		if (mc.player == null) return;
		pos = mc.player.getEyePosition();
		yaw = mc.player.getYRot();
		pitch = mc.player.getXRot();
		active = true;
	}

	public static void leave() {
		active = false;
	}

	public static void look(double dx, double dy) {
		yaw += (float) dx * 0.3f;
		pitch = Math.max(-90f, Math.min(90f, pitch + (float) dy * 0.3f));
	}

	/** Moves along the view: forward/back, left/right, up/down in the range -1..1. */
	public static void fly(double forward, double strafe, double up, double seconds, boolean fast) {
		double rad = Math.toRadians(yaw), pr = Math.toRadians(pitch);
		Vec3 fwd = new Vec3(-Math.sin(rad) * Math.cos(pr), -Math.sin(pr), Math.cos(rad) * Math.cos(pr));
		Vec3 right = new Vec3(-Math.cos(rad), 0, -Math.sin(rad));
		double v = speed * (fast ? 3 : 1) * seconds;
		pos = pos.add(fwd.scale(forward * v)).add(right.scale(strafe * v)).add(0, up * v, 0);
	}
}
