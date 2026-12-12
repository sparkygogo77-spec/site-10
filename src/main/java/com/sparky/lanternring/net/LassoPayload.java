package com.sparky.lanternring.net;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client, every tick a lasso bubble exists: draw the bubble around the target, and a
 * string to the holder's ring. A holder of -1 means it was thrown and flies free; a radius of 0
 * means the bubble let go, and holder then names whose ring its light goes back into. The corps is
 * the bearer's ring colour, which the bubble and rope take. Hold is how far from the bearer's eyes the catch is held
 * (ROPELASSO: the rope's length, LassoRope.lengthFor), so every client runs the same rope.
 */
public record LassoPayload(int target, int holder, float radius, boolean holding, Corps corps, float hold) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<LassoPayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("lasso"));
	public static final StreamCodec<ByteBuf, LassoPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, LassoPayload::target,
			ByteBufCodecs.VAR_INT, LassoPayload::holder,
			ByteBufCodecs.FLOAT, LassoPayload::radius,
			ByteBufCodecs.BOOL, LassoPayload::holding,
			Corps.STREAM_CODEC, LassoPayload::corps,
			ByteBufCodecs.FLOAT, LassoPayload::hold,
			LassoPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
