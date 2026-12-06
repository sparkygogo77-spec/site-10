package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Web grab and web glob (Pass 443, WebGrab / WebGlob), both ways.
 * <p>
 * Client to server: GRAB entity {@code target} on line {@code hand}; LET_GO (thrown if it was swung long enough);
 * SLAM the held thing overhead into the ground; GLOB at {@code target} (or -1 for a block) hitting (x, y, z).
 * <p>
 * Server to clients: GRABBED / DROPPED for player {@code player} (others see the line and the arm); a GLOB
 * flying from {@code player} to {@code target}, stuck at (x, y, z) in the target's own frame (x right, y up,
 * z ahead), {@code part} the body part and {@code ticks} how long it holds; BLIND the receiving player's own
 * view on side {@code part} (-1 left, 1 right, 0 both) for {@code ticks}.
 */
public record WebGrabPayload(int action, int player, int hand, int target, int part, int ticks, double x, double y, double z)
		implements CustomPacketPayload {
	public static final int GRAB = 0, LET_GO = 1, SLAM = 2, GLOB = 3, GRABBED = 4, DROPPED = 5, BLIND = 6;
	public static final CustomPacketPayload.Type<WebGrabPayload> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("web_grab"));
	public static final StreamCodec<ByteBuf, WebGrabPayload> CODEC = new StreamCodec<>() {
		@Override
		public WebGrabPayload decode(ByteBuf buf) {
			return new WebGrabPayload(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
					ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
					buf.readDouble(), buf.readDouble(), buf.readDouble());
		}

		@Override
		public void encode(ByteBuf buf, WebGrabPayload p) {
			ByteBufCodecs.VAR_INT.encode(buf, p.action);
			ByteBufCodecs.VAR_INT.encode(buf, p.player);
			ByteBufCodecs.VAR_INT.encode(buf, p.hand);
			ByteBufCodecs.VAR_INT.encode(buf, p.target);
			ByteBufCodecs.VAR_INT.encode(buf, p.part);
			ByteBufCodecs.VAR_INT.encode(buf, p.ticks);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
		}
	};

	public static WebGrabPayload of(int action, int hand, int target, double x, double y, double z) {
		return new WebGrabPayload(action, 0, hand, target, 0, 0, x, y, z);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
