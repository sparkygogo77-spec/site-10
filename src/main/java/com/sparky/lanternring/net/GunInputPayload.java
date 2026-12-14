package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 🧟 KINO, client to server: the trigger went up or down, a reload, or an inspect (ZombieGun.UP, DOWN, RELOAD, INSPECT). */
public record GunInputPayload(int what) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<GunInputPayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("gun_input"));
	public static final StreamCodec<ByteBuf, GunInputPayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, GunInputPayload::what, GunInputPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
