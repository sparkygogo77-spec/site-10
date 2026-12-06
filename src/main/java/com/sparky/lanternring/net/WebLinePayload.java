package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A web-shooter line (WebShooters), both ways. Client to server: the local player's line {@code hand}
 * (0 = main hand / right click, 1 = off hand / left click) stuck at (x, y, z) or let go ({@code entity}
 * ignored); a double-click PULL of mob {@code entity} toward the player; a SLAM line anchored to the
 * ground below while in the air ({@code entity} 1 when the Ring Lab lets it break blocks). Server to the
 * players watching: STICK and DROP for player {@code entity}, so they see the line and the arm aimed at it.
 */
public record WebLinePayload(int entity, int hand, int action, double x, double y, double z) implements CustomPacketPayload {
	public static final int DROP = 0, STICK = 1, PULL = 3, SLAM = 4;
	/** 2 was the safety net (Pass 440), gone in Pass 441 (J, 6 Dec: "i dont like the looking downward cushion web bed"). */
	public static final CustomPacketPayload.Type<WebLinePayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("web_line"));
	public static final StreamCodec<ByteBuf, WebLinePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, WebLinePayload::entity,
			ByteBufCodecs.VAR_INT, WebLinePayload::hand,
			ByteBufCodecs.VAR_INT, WebLinePayload::action,
			ByteBufCodecs.DOUBLE, WebLinePayload::x,
			ByteBufCodecs.DOUBLE, WebLinePayload::y,
			ByteBufCodecs.DOUBLE, WebLinePayload::z,
			WebLinePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
