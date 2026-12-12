package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 🧟 KINO, server to client: what the zombies screen shows: the round (0: no game, hide it), the points, the perks (a bit
 * each), seconds left of double points and one-shot, and what a right click here would do (the prompt's kind, its name, its
 * price; "" for nothing). Rounds in the gun come with the gun itself.
 */
public record ZmHudPayload(int round, int points, int perks, int doubles, int oneShot, String prompt, String what, int cost) implements CustomPacketPayload {
	public static final ZmHudPayload NONE = new ZmHudPayload(0, 0, 0, 0, 0, "", "", 0);
	public static final CustomPacketPayload.Type<ZmHudPayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("zm_hud"));
	public static final StreamCodec<ByteBuf, ZmHudPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ZmHudPayload::round, ByteBufCodecs.VAR_INT, ZmHudPayload::points, ByteBufCodecs.VAR_INT, ZmHudPayload::perks,
			ByteBufCodecs.VAR_INT, ZmHudPayload::doubles, ByteBufCodecs.VAR_INT, ZmHudPayload::oneShot, ByteBufCodecs.STRING_UTF8, ZmHudPayload::prompt,
			ByteBufCodecs.STRING_UTF8, ZmHudPayload::what, ByteBufCodecs.VAR_INT, ZmHudPayload::cost, ZmHudPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
