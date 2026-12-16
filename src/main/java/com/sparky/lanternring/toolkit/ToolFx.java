package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.LanternRing;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT: the moments of a tool that everyone who can see you must see the same way: the axe bitten into wood or a body, the
 * wrench out, the swing that fells, a chainsaw's cord pulled. The server sends one to the player and to everyone tracking them;
 * each client turns it into the first-person motion (your own) or the arm pose (someone else's). The game itself never waits
 * on these: they only draw.
 */
public final class ToolFx {
	public static final int AXE_STICK = 1, AXE_PULL = 2, AXE_SWING = 3, AXE_STICK_BODY = 4, SAW_PULL = 5, SAW_START = 6, SAW_KICK = 7;

	public record Payload(int entity, int kind, int ticks, float x, float y, float z) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(LanternRing.id("tool_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Payload::entity, ByteBufCodecs.VAR_INT, Payload::kind, ByteBufCodecs.VAR_INT, Payload::ticks,
				ByteBufCodecs.FLOAT, Payload::x, ByteBufCodecs.FLOAT, Payload::y, ByteBufCodecs.FLOAT, Payload::z, Payload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** The last moment of each player's tool as this client heard it: entity id → (kind, game time, ticks, where). */
	public record Moment(int kind, long at, int ticks, Vec3 where) {
	}

	public static final Map<Integer, Moment> SEEN = new HashMap<>();
	/** The local player's last chop asked for (game time), for the swing's own timing in first person. */
	public static long localChop = -100;

	private ToolFx() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE, Payload.CODEC);
	}

	/** To {@code p} and everyone who can see {@code p}. */
	public static void send(ServerPlayer p, int kind, int ticks, Vec3 at) {
		Payload m = new Payload(p.getId(), kind, ticks, (float) at.x, (float) at.y, (float) at.z);
		if (ServerPlayNetworking.canSend(p, Payload.TYPE)) ServerPlayNetworking.send(p, m);
		for (ServerPlayer o : PlayerLookup.tracking(p)) if (o != p && ServerPlayNetworking.canSend(o, Payload.TYPE)) ServerPlayNetworking.send(o, m);
	}

	/** Client: the local player swung a chop. */
	public static void clientChop(Player p) {
		localChop = p.level().getGameTime();
	}

	/** Client: is this player's axe still in the wood (as last heard)? */
	public static boolean clientStuck(Player p) {
		Moment m = SEEN.get(p.getId());
		return m != null && (m.kind == AXE_STICK || m.kind == AXE_STICK_BODY) && p.level().getGameTime() < m.at + m.ticks;
	}
}
