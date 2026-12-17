package com.sparky.lanternring.siege;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 🏰 SIEGENIGHT, server to every player at a besieged city, twice a second: how red its sky is (0 to 1), the siege's phase
 * ({@link Siege.Phase} ordinal, -1 when there is none for this player), the wave of how many, and the city's name. A
 * player who walks away gets {@link #NONE} and the sky clears.
 */
public record SiegePayload(int phase, float red, int wave, int waves, String city, float shake) implements CustomPacketPayload {
	public static final SiegePayload NONE = new SiegePayload(-1, 0, 0, 0, "", 0);
	public static final CustomPacketPayload.Type<SiegePayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("siege"));
	public static final StreamCodec<ByteBuf, SiegePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SiegePayload::phase, ByteBufCodecs.FLOAT, SiegePayload::red, ByteBufCodecs.VAR_INT, SiegePayload::wave,
			ByteBufCodecs.VAR_INT, SiegePayload::waves, ByteBufCodecs.STRING_UTF8, SiegePayload::city, ByteBufCodecs.FLOAT, SiegePayload::shake,
			SiegePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
