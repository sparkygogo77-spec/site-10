package com.sparky.lanternring.body;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;

/**
 * 🤸 BODIES2: how a living body stands right now, worked out on the server ({@link Balance}) and sent to everyone who sees
 * it: how far it leans and which way in the world ({@code x}, {@code z}: the top of it is that many radians over toward that
 * way; a half turn of pi/2 is lying flat), how shaken it is by the rounds it has taken ({@code heat}, 0 calm, about 1 a round,
 * up to {@link Balance#MOST_HEAT}), and what it is doing about it ({@code phase}). Both sides draw and aim at it the same way
 * ({@link #tip}). Not saved: a body loaded again stands up straight.
 */
public record SwayState(float x, float z, float heat, int phase) {
	public static final int STANDS = 0, STUMBLES = 1, FALLS = 2, DOWN = 3, GETS_UP = 4;

	public static final StreamCodec<io.netty.buffer.ByteBuf, SwayState> STREAM = StreamCodec.composite(
			ByteBufCodecs.FLOAT, SwayState::x,
			ByteBufCodecs.FLOAT, SwayState::z,
			ByteBufCodecs.FLOAT, SwayState::heat,
			ByteBufCodecs.VAR_INT, SwayState::phase,
			SwayState::new);

	public static final AttachmentType<SwayState> TYPE = AttachmentRegistry.create(LanternRing.id("sway"), b -> b
			.syncWith(STREAM.cast(), AttachmentSyncPredicate.all()));

	public static void init() {
	}

	public static SwayState of(Entity e) {
		return e.getAttached(TYPE);
	}

	/** How far over, in radians. */
	public float angle() {
		return Mth.sqrt(x * x + z * z);
	}

	/** On the ground, or on its way down or up. */
	public boolean over() {
		return phase >= FALLS;
	}

	/**
	 * Tips {@code m} (a stance in the world's directions, feet at 0) over by a lean of {@code x, z}: turned about its feet so
	 * its top goes that way, and lifted by half its width as it nears lying flat, so it rests on its side and not half in the
	 * ground. Pre-multiplied: the lean is in the world, whatever way the body faces.
	 */
	public static Matrix4f tip(Matrix4f m, float x, float z, float width) {
		float a = Mth.sqrt(x * x + z * z);
		if (a < 1e-4f) return m;
		float lift = width * 0.5f * Mth.sin(Math.min(a, Mth.HALF_PI)) * Math.min(1, a / Mth.HALF_PI);
		// The top goes toward (x, z): about the line (z, 0, -x).
		Matrix4f t = new Matrix4f().translate(0, lift, 0).rotate(a, z / a, 0, -x / a);
		return t.mul(m);
	}
}
