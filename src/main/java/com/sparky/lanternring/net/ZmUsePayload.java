package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 🧟 ZOMBIEFINISH, client to server: the use key (F, the swap key) was pressed at whatever the zombies screen names. */
public record ZmUsePayload() implements CustomPacketPayload {
	public static final ZmUsePayload USE = new ZmUsePayload();
	public static final CustomPacketPayload.Type<ZmUsePayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("zm_use"));
	public static final StreamCodec<ByteBuf, ZmUsePayload> CODEC = StreamCodec.unit(USE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
