package com.sparky.lanternring.body;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
 * 🩸 BODIES: a body that stays. Which way it went down (about its own side-to-side line, {@code axis} 0, or its front-to-back
 * line, 1, by {@code angle} radians: about 0 negative is face down, about 1 negative is onto its right side), how hard it
 * tumbled on the way ({@code spin}, radians a tick), how fast it was slammed over ({@code kick}), the yaw it died facing, when, and how much of its hide is off.
 * Saved with the body and sent to everyone who sees it; both sides lie it down the same way ({@link #lying}).
 */
public record CorpseState(int axis, float angle, float spin, float yaw, long diedAt, int skinned, float kick) {
	public static final Codec<CorpseState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("axis").forGetter(CorpseState::axis),
			Codec.FLOAT.fieldOf("angle").forGetter(CorpseState::angle),
			Codec.FLOAT.fieldOf("spin").forGetter(CorpseState::spin),
			Codec.FLOAT.fieldOf("yaw").forGetter(CorpseState::yaw),
			Codec.LONG.fieldOf("died").forGetter(CorpseState::diedAt),
			Codec.INT.fieldOf("skinned").forGetter(CorpseState::skinned),
			Codec.FLOAT.optionalFieldOf("kick", 0f).forGetter(CorpseState::kick)).apply(i, CorpseState::new));

	public static final StreamCodec<io.netty.buffer.ByteBuf, CorpseState> STREAM = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, CorpseState::axis,
			ByteBufCodecs.FLOAT, CorpseState::angle,
			ByteBufCodecs.FLOAT, CorpseState::spin,
			ByteBufCodecs.FLOAT, CorpseState::yaw,
			ByteBufCodecs.VAR_LONG, CorpseState::diedAt,
			ByteBufCodecs.VAR_INT, CorpseState::skinned,
			ByteBufCodecs.FLOAT, CorpseState::kick,
			CorpseState::new);

	public static final AttachmentType<CorpseState> TYPE = AttachmentRegistry.create(LanternRing.id("corpse"), b -> b
			.persistent(CODEC)
			.syncWith(STREAM.cast(), AttachmentSyncPredicate.all()));

	/** Loads the class (and with it the attachment) at start. */
	public static void init() {
	}

	public static CorpseState of(Entity e) {
		return e.getAttached(TYPE);
	}

	public CorpseState withSkinned(int n) {
		return new CorpseState(axis, angle, spin, yaw, diedAt, n, kick);
	}

	public CorpseState thrown(int axis, float angle, float spin) {
		return new CorpseState(axis, angle, spin, yaw, diedAt, skinned, kick);
	}

	/** 🤸 BODIES2: how fast it starts going over (share of the way a tick): a body hit hard is slammed down. */
	public CorpseState kicked(float kick) {
		return new CorpseState(axis, angle, spin, yaw, diedAt, skinned, kick);
	}

	/** 🤸 BODIES2: turned as it slides. */
	public CorpseState turned(float yaw) {
		return new CorpseState(axis, angle, spin, yaw, diedAt, skinned, kick);
	}

	/**
	 * The body {@code share} of the way down (0 standing, 1 lying), in the space its stance is in (right, up, back after its
	 * yaw): turned about its feet and lifted so its side or back rests on the ground instead of half in it.
	 */
	public static Matrix4f lying(Matrix4f m, CorpseState s, float width, float share) {
		float a = s.angle * share, lift = width * 0.5f * Math.abs(Mth.sin(a));
		m.translate(0, lift, 0);
		return s.axis == 0 ? m.rotateX(a) : m.rotateZ(a);
	}

	/**
	 * Which way a body goes down when pushed along {@code bx, bz} (in its own space: +x its right, +z its back). Four legs
	 * always go over on a side; a person goes over the way it was pushed most. Returns {axis, angle}.
	 */
	public static float[] fall(boolean four, double bx, double bz, boolean coin) {
		if (four || Math.abs(bx) > Math.abs(bz) * 1.3) {
			boolean right = Math.abs(bx) < 1e-3 ? coin : bx > 0;
			return new float[] {1, right ? -Mth.HALF_PI : Mth.HALF_PI};
		}
		boolean back = Math.abs(bz) < 1e-3 ? coin : bz > 0;
		return new float[] {0, back ? Mth.HALF_PI : -Mth.HALF_PI};
	}
}
