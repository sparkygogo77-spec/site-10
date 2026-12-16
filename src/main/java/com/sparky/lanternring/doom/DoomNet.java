package com.sparky.lanternring.doom;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.net.TuningNet;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** 🎭 DOOMGAME: every Doom message between the server and the players. The server holds the state; clients only draw it. */
public final class DoomNet {
	/** How far other players see a cast, a suit and the boss's moves (blocks). */
	public static final double VIEW = 160;

	private DoomNet() {
	}

	static final StreamCodec<ByteBuf, Vec3> VEC = StreamCodec.of((b, v) -> {
		b.writeDouble(v.x);
		b.writeDouble(v.y);
		b.writeDouble(v.z);
	}, b -> new Vec3(b.readDouble(), b.readDouble(), b.readDouble()));

	/** Client to server: Doom's keys. */
	public record Input(int action, int power) implements CustomPacketPayload {
		/** BEAM: the right click with mobs in the aim, always the gauntlet's beam whatever power is chosen. */
		public static final int RELEASE = 0, PRESS = 1, NEXT = 2, MASK = 3, BEAM = 4;
		public static final Type<Input> TYPE = new Type<>(LanternRing.id("doom_input"));
		public static final StreamCodec<ByteBuf, Input> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Input::action,
				ByteBufCodecs.VAR_INT, Input::power, Input::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to clients: who wears the suit, and since which game tick (the spread or the run back is drawn from it). */
	public record Suit(int entity, boolean on, long since, int power) implements CustomPacketPayload {
		public static final Type<Suit> TYPE = new Type<>(LanternRing.id("doom_suit"));
		public static final StreamCodec<ByteBuf, Suit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Suit::entity,
				ByteBufCodecs.BOOL, Suit::on, ByteBufCodecs.VAR_LONG, Suit::since, ByteBufCodecs.VAR_INT, Suit::power, Suit::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * Server to clients, every tick a power is held: the caster, the power, its phase (0 stopped, 1 charging or held,
	 * 2 firing), the charge 0-1 and where the beams land (a, and b for the twin's second beam).
	 */
	public record Cast(int entity, int power, int phase, float charge, Vec3 a, Vec3 b) implements CustomPacketPayload {
		public static final Type<Cast> TYPE = new Type<>(LanternRing.id("doom_cast"));
		public static final StreamCodec<ByteBuf, Cast> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Cast::entity,
				ByteBufCodecs.VAR_INT, Cast::power, ByteBufCodecs.VAR_INT, Cast::phase, ByteBufCodecs.FLOAT, Cast::charge,
				VEC, Cast::a, VEC, Cast::b, Cast::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to clients: one-off effects (a bolt, a sphere in flight or bursting, a nova, a boss tell). */
	public record Fx(int kind, int entity, Vec3 from, Vec3 to, float value) implements CustomPacketPayload {
		public static final int BOLT = 0, SPHERE = 1, SPHERE_BURST = 2, NOVA = 3, TELL = 4, PHASE = 5, CUT = 6, TUMBLE = 7, SLICE = 8;
		public static final Type<Fx> TYPE = new Type<>(LanternRing.id("doom_fx"));
		public static final StreamCodec<ByteBuf, Fx> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Fx::kind,
				ByteBufCodecs.VAR_INT, Fx::entity, VEC, Fx::from, VEC, Fx::to, ByteBufCodecs.FLOAT, Fx::value, Fx::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to a player: every Doom number, and whether that player may change them. */
	public record TuningSync(String json, boolean mayEdit) implements CustomPacketPayload {
		public static final Type<TuningSync> TYPE = new Type<>(LanternRing.id("doom_tuning_sync"));
		public static final StreamCodec<ByteBuf, TuningSync> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, TuningSync::json,
				ByteBufCodecs.BOOL, TuningSync::mayEdit, TuningSync::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** A player to the server: the numbers they changed on the Doom page (or reset all). */
	public record TuningEdit(String json, boolean reset) implements CustomPacketPayload {
		public static final Type<TuningEdit> TYPE = new Type<>(LanternRing.id("doom_tuning_edit"));
		public static final StreamCodec<ByteBuf, TuningEdit> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, TuningEdit::json,
				ByteBufCodecs.BOOL, TuningEdit::reset, TuningEdit::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Input.TYPE, Input.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TuningEdit.TYPE, TuningEdit.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Suit.TYPE, Suit.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Cast.TYPE, Cast.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Fx.TYPE, Fx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TuningSync.TYPE, TuningSync.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Input.TYPE, (p, ctx) -> DoomPowers.input(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(TuningEdit.TYPE, (p, ctx) -> edit(ctx.player(), p));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendTuning(handler.player));
	}

	public static void edit(ServerPlayer p, TuningEdit e) {
		if (!TuningNet.mayEdit(p)) {
			sendTuning(p);
			return;
		}
		if (e.reset()) DoomTuning.resetAll();
		DoomTuning.read(e.json());
		DoomTuning.save();
		sendTuningAll(p.level().getServer());
	}

	public static void sendTuning(ServerPlayer p) {
		if (ServerPlayNetworking.canSend(p, TuningSync.TYPE)) ServerPlayNetworking.send(p, new TuningSync(DoomTuning.write(), TuningNet.mayEdit(p)));
	}

	public static void sendTuningAll(MinecraftServer server) {
		for (ServerPlayer o : server.getPlayerList().getPlayers()) sendTuning(o);
	}

	/** Sends to every player near a point (the caster included). */
	public static void around(ServerLevel level, Vec3 at, CustomPacketPayload payload) {
		for (ServerPlayer p : PlayerLookup.around(level, at, VIEW)) if (ServerPlayNetworking.canSend(p, payload.type())) ServerPlayNetworking.send(p, payload);
	}

	public static void to(ServerPlayer p, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(p, payload.type())) ServerPlayNetworking.send(p, payload);
	}
}
