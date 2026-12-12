package com.sparky.lanternring.zombies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** 🧟 KINO: the clip a gun is playing (an index into {@link #CLIPS}), the game tick it began and how many ticks it is played over. */
public record GunAnim(int clip, long start, int ticks) {
	public static final int IDLE = 0, FIRE = 1, FIRE_LAST = 2, EMPTY = 3, DRY = 4, RELOAD = 5, RELOAD_EMPTY = 6, INSPECT = 7;
	public static final String[] CLIPS = {"g_idle", "g_fire", "g_fire_last", "g_empty", "g_dry", "g_reload", "g_reload_empty", "g_inspect"};
	public static final GunAnim NONE = new GunAnim(IDLE, 0, 0);

	public static final Codec<GunAnim> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("clip").forGetter(GunAnim::clip), Codec.LONG.fieldOf("start").forGetter(GunAnim::start),
			Codec.INT.fieldOf("ticks").forGetter(GunAnim::ticks)).apply(i, GunAnim::new));
	public static final StreamCodec<ByteBuf, GunAnim> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, GunAnim::clip, ByteBufCodecs.VAR_LONG, GunAnim::start, ByteBufCodecs.VAR_INT, GunAnim::ticks, GunAnim::new);
}
