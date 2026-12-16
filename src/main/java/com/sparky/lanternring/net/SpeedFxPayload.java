package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * ⚡ SUPERSPEED, server to clients: {@link #STATE} a runner near you (its looks and the slowed world around it), or
 * {@link #HIT} a runner sent a mob flying (at x, y, z; value = the run's speed, b/s).
 */
public record SpeedFxPayload(int kind, int entity, int flags, int feel, int period, float value, float radius, double x, double y, double z)
		implements CustomPacketPayload {
	public static final int STATE = 0, HIT = 1;
	public static final Type<SpeedFxPayload> TYPE = new Type<>(LanternRing.id("super_speed_fx"));
	public static final StreamCodec<FriendlyByteBuf, SpeedFxPayload> CODEC = CustomPacketPayload.codec(SpeedFxPayload::write, SpeedFxPayload::read);

	private static SpeedFxPayload read(FriendlyByteBuf buf) {
		return new SpeedFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(),
				buf.readFloat(), buf.readDouble(), buf.readDouble(), buf.readDouble());
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeVarInt(kind);
		buf.writeVarInt(entity);
		buf.writeVarInt(flags);
		buf.writeVarInt(feel);
		buf.writeVarInt(period);
		buf.writeFloat(value);
		buf.writeFloat(radius);
		buf.writeDouble(x);
		buf.writeDouble(y);
		buf.writeDouble(z);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
