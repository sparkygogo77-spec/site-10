package com.sparky.lanternring.net;

import com.sparky.lanternring.LanternRing;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * ⚡ SUPERSPEED, client to server: the runner's state and the numbers the server needs (the run itself is the client's,
 * like every move). Sent while super speed is on and once when it goes off.
 *
 * @param flags  {@link #ON}, {@link #WALL}, {@link #WATER}, {@link #SKID}
 * @param bps    the run's speed, blocks a second
 * @param share  the speed as a share of the top (0..1)
 * @param feel   SpeedNumbers.Feel ordinal
 * @param period the world near you ticks once in this many ticks (1 = normal)
 * @param nums   radius of the slowed world, hit from (b/s), launch (1 = normal), hearts at top, top (b/s), step up,
 *               safe fall, chunk ahead (s)
 */
public record SpeedPayload(int flags, float bps, float share, int feel, int period, float[] nums) implements CustomPacketPayload {
	public static final int ON = 1, WALL = 2, WATER = 4, SKID = 8;
	public static final int RADIUS = 0, HIT_FROM = 1, LAUNCH = 2, HEARTS = 3, TOP = 4, STEP = 5, SAFE_FALL = 6, AHEAD = 7, COUNT = 8;
	public static final Type<SpeedPayload> TYPE = new Type<>(LanternRing.id("super_speed"));
	public static final StreamCodec<FriendlyByteBuf, SpeedPayload> CODEC = CustomPacketPayload.codec(SpeedPayload::write, SpeedPayload::read);

	private static SpeedPayload read(FriendlyByteBuf buf) {
		int flags = buf.readVarInt();
		float bps = buf.readFloat(), share = buf.readFloat();
		int feel = buf.readVarInt(), period = buf.readVarInt();
		float[] nums = new float[COUNT];
		for (int i = 0; i < COUNT; i++) nums[i] = buf.readFloat();
		return new SpeedPayload(flags, bps, share, feel, period, nums);
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeVarInt(flags);
		buf.writeFloat(bps);
		buf.writeFloat(share);
		buf.writeVarInt(feel);
		buf.writeVarInt(period);
		for (int i = 0; i < COUNT; i++) buf.writeFloat(i < nums.length ? nums[i] : 0f);
	}

	public boolean has(int flag) {
		return (flags & flag) != 0;
	}

	public float num(int i) {
		return i < nums.length ? nums[i] : 0f;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
