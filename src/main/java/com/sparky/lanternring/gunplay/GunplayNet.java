package com.sparky.lanternring.gunplay;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.zombies.GunSpec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * 🎯 GUNPLAY, server to one client: what only that player feels. {@link #KICK}: a special gun of yours went off (the bullet guns'
 * kick rides on their shot, these send no round), {@code what} its gun id. {@link #FLASH}: a flashbang went off in your sight,
 * {@code strength} 0-1 is how white and how long.
 */
public final class GunplayNet {
	public static final int KICK = 0, FLASH = 1;

	public record Fx(int kind, String what, float strength) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Fx> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("gunplay_fx"));
		public static final StreamCodec<ByteBuf, Fx> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Fx::kind, ByteBufCodecs.STRING_UTF8, Fx::what, ByteBufCodecs.FLOAT, Fx::strength, Fx::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private GunplayNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Fx.TYPE, Fx.CODEC);
	}

	public static void kick(ServerPlayer p, GunSpec s) {
		send(p, new Fx(KICK, s.id, 1));
	}

	public static void flash(ServerPlayer p, float strength) {
		send(p, new Fx(FLASH, "", strength));
	}

	private static void send(ServerPlayer p, Fx fx) {
		if (p.connection != null && ServerPlayNetworking.canSend(p, Fx.TYPE)) ServerPlayNetworking.send(p, fx);
	}
}
