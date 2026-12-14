package com.sparky.lanternring.sea;

import com.sparky.lanternring.LanternRing;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Something big happened under water: a blow on the sea floor (the camera shakes), or the sleeper turning over. */
public record SeaFxPayload(int what, Vec3 at, float strength, float range) implements CustomPacketPayload {
	public static final int QUAKE = 0, STIR = 1;
	public static final Type<SeaFxPayload> TYPE = new Type<>(LanternRing.id("sea_fx"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SeaFxPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SeaFxPayload::what, Vec3.STREAM_CODEC, SeaFxPayload::at,
			ByteBufCodecs.FLOAT, SeaFxPayload::strength, ByteBufCodecs.FLOAT, SeaFxPayload::range, SeaFxPayload::new);

	@Override
	public Type<SeaFxPayload> type() {
		return TYPE;
	}
}
