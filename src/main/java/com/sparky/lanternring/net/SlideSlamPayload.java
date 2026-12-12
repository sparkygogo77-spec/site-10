package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Slide, speed slam and feet-first landings (Pass 442, SlideSlam). To the server: LAND (entity = the mob landed on or
 * -1, surface, x = speed b/tick, y = blocks fallen, z = 1 if past the slam speed), IMPACT (entity, x/y/z = your
 * velocity), SLIDE (a slide started). To clients: POSE (entity = the player, surface), REACT (entity = the mob,
 * surface = reaction, x = pinned ticks, y = dizzy ticks, z = surface pinned to), SHAKE (x = strength).
 */
public record SlideSlamPayload(int action, int entity, int surface, double x, double y, double z) implements CustomPacketPayload {
	public static final int LAND = 1, IMPACT = 2, SLIDE = 3, SLIDE_END = 4, POSE = 10, REACT = 11, SHAKE = 12;
	public static final int FLOOR = 0, WALL = 1, CEILING = 2;
	/** Pass 444: POSE surfaces for a player's slide starting and ending, so everyone sees the slide pose. */
	public static final int SLIDE_ON = 3, SLIDE_OFF = 4;
	/** Reactions drawn on the mob: none, humanoid fold, quadruped buckle and roll, big body rock back, flatten. */
	public static final int R_NONE = 0, R_FOLD = 1, R_ROLL = 2, R_ROCK = 3, R_FLAT = 4;
	public static final CustomPacketPayload.Type<SlideSlamPayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("slide_slam"));
	public static final StreamCodec<ByteBuf, SlideSlamPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SlideSlamPayload::action,
			ByteBufCodecs.VAR_INT, SlideSlamPayload::entity,
			ByteBufCodecs.VAR_INT, SlideSlamPayload::surface,
			ByteBufCodecs.DOUBLE, SlideSlamPayload::x,
			ByteBufCodecs.DOUBLE, SlideSlamPayload::y,
			ByteBufCodecs.DOUBLE, SlideSlamPayload::z,
			SlideSlamPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
