package com.sparky.lanternring.powers.wild;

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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS: the moments everyone who can see them must see the same way. The server sends one to the player it is about and
 * to everyone tracking them (or to everyone near a place); each client turns it into the first-person motion (your own), the
 * arm pose (someone else's), the camera feel and a tumble of a thrown body. The game never waits on these: they only draw.
 */
public final class WildFx {
	public static final int RAIL_CHARGE = 1, RAIL_FIRE = 2, RAIL_FIZZLE = 3, HARPOON_FIRE = 4, HARPOON_HOOK = 5, HARPOON_REEL = 6,
			HARPOON_FLAIL = 7, METEOR_DIVE = 8, METEOR_LAND = 9, WELL_PULL = 10, WELL_BURST = 11, TUMBLE = 12, PINNED = 13, NEAR_MISS = 14;

	/** entity: who it is about; kind; ticks: how long it lasts; x y z: a place or a direction; k: how strong (0-1+). */
	public record Payload(int entity, int kind, int ticks, float x, float y, float z, float k) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(LanternRing.id("wild_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Payload::entity, ByteBufCodecs.VAR_INT, Payload::kind, ByteBufCodecs.VAR_INT, Payload::ticks,
				ByteBufCodecs.FLOAT, Payload::x, ByteBufCodecs.FLOAT, Payload::y, ByteBufCodecs.FLOAT, Payload::z, ByteBufCodecs.FLOAT, Payload::k,
				Payload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** The last moment of each entity as this client heard it, by kind group (a tumble does not wipe a charge). */
	public record Moment(int kind, long at, int ticks, Vec3 where, float k) {
		public float since(long now, float partial) {
			return now + partial - at;
		}

		public boolean live(long now, float partial) {
			return since(now, partial) < ticks;
		}
	}

	/** Client: entity id → its last hand moment (rail, harpoon, meteor). */
	public static final Map<Integer, Moment> HANDS = new HashMap<>();
	/** Client: entity id → its last tumble (thrown, flipped, spun). */
	public static final Map<Integer, Moment> TUMBLES = new HashMap<>();
	/** Server, for tests: how many moments of each kind were sent. */
	public static final Map<Integer, Integer> SENT = new HashMap<>();

	private WildFx() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE, Payload.CODEC);
	}

	private static void to(ServerPlayer p, Payload m) {
		if (ServerPlayNetworking.canSend(p, Payload.TYPE)) ServerPlayNetworking.send(p, m);
	}

	/** To {@code e} (when a player) and everyone who can see {@code e}. */
	public static void send(Entity e, int kind, int ticks, Vec3 at, float k) {
		SENT.merge(kind, 1, Integer::sum);
		Payload m = new Payload(e.getId(), kind, ticks, (float) at.x, (float) at.y, (float) at.z, k);
		if (e instanceof ServerPlayer p) to(p, m);
		for (ServerPlayer o : PlayerLookup.tracking(e)) if (o != e) to(o, m);
	}

	/** To everyone within {@code reach} of a place (an impact, a burst): entity -1. */
	public static void near(ServerLevel level, int kind, int ticks, Vec3 at, double reach, float k) {
		SENT.merge(kind, 1, Integer::sum);
		Payload m = new Payload(-1, kind, ticks, (float) at.x, (float) at.y, (float) at.z, k);
		for (ServerPlayer o : level.players()) if (o.position().distanceToSqr(at) < reach * reach) to(o, m);
	}

	/** A body thrown end over end: spins about {@code axis} at {@code degPerTick}, slowing over {@code ticks}. */
	public static void tumble(Entity e, Vec3 axis, float degPerTick, int ticks) {
		if (axis.lengthSqr() < 1e-6) axis = new Vec3(1, 0, 0);
		send(e, TUMBLE, ticks, axis.normalize(), degPerTick);
	}
}
