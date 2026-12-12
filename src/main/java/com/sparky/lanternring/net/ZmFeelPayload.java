package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 🧟 KINO, server to client: something happened that the view should feel (a line of feel.json: zm_power, zm_door, zm_swipe...). */
public record ZmFeelPayload(String kind, float strength) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<ZmFeelPayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("zm_feel"));
	public static final StreamCodec<ByteBuf, ZmFeelPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, ZmFeelPayload::kind, ByteBufCodecs.FLOAT, ZmFeelPayload::strength, ZmFeelPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
