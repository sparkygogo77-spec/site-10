package com.sparky.lanternring.trees.rip;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.net.TuningNet;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 🌳 TREERIP: what goes between the players and the server for ripping trees (the server decides everything). */
public final class RipNet {
	/** A player to the server: a click meant for the trees (RIP: the use button; THROW: the attack button; DROP: let them all go). */
	public record Input(int action) implements CustomPacketPayload {
		public static final int RIP = 1, THROW = 2, DROP = 3;
		public static final Type<Input> TYPE = new Type<>(LanternRing.id("tree_rip_input"));
		public static final StreamCodec<ByteBuf, Input> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Input::action, Input::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to the player and everyone who can see him: a moment of the power (the arm poses, his own camera and sounds). */
	public record Fx(int entity, int kind, float strength, float x, float y, float z) implements CustomPacketPayload {
		public static final int RIP = 1, THROW = 2, SWING = 3, PIERCE = 4, STICK = 5, SPLINTER = 6, DROP = 7;
		public static final Type<Fx> TYPE = new Type<>(LanternRing.id("tree_rip_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Fx::entity,
				ByteBufCodecs.VAR_INT, Fx::kind, ByteBufCodecs.FLOAT, Fx::strength, ByteBufCodecs.FLOAT, Fx::x, ByteBufCodecs.FLOAT, Fx::y,
				ByteBufCodecs.FLOAT, Fx::z, Fx::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to a player: every tree number, and whether he may change them. */
	public record TuningSync(String json, boolean mayEdit) implements CustomPacketPayload {
		public static final Type<TuningSync> TYPE = new Type<>(LanternRing.id("tree_rip_tuning"));
		public static final StreamCodec<ByteBuf, TuningSync> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, TuningSync::json,
				ByteBufCodecs.BOOL, TuningSync::mayEdit, TuningSync::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** A player to the server: the tree numbers he changed (or all back to default). */
	public record TuningEdit(String json, boolean reset) implements CustomPacketPayload {
		public static final Type<TuningEdit> TYPE = new Type<>(LanternRing.id("tree_rip_tuning_edit"));
		public static final StreamCodec<ByteBuf, TuningEdit> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, TuningEdit::json,
				ByteBufCodecs.BOOL, TuningEdit::reset, TuningEdit::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private RipNet() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Input.TYPE, Input.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TuningEdit.TYPE, TuningEdit.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Fx.TYPE, Fx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TuningSync.TYPE, TuningSync.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Input.TYPE, (m, ctx) -> TreeRip.input(ctx.player(), m.action()));
		ServerPlayNetworking.registerGlobalReceiver(TuningEdit.TYPE, (m, ctx) -> edit(ctx.player(), m));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendTuning(handler.player));
	}

	public static void edit(ServerPlayer p, TuningEdit e) {
		if (!TuningNet.mayEdit(p)) {
			sendTuning(p);
			return;
		}
		if (e.reset()) RipTuning.resetAll();
		RipTuning.read(e.json());
		RipTuning.save();
		sendTuningAll(p.level().getServer());
	}

	public static void sendTuning(ServerPlayer p) {
		if (ServerPlayNetworking.canSend(p, TuningSync.TYPE)) ServerPlayNetworking.send(p, new TuningSync(RipTuning.write(), TuningNet.mayEdit(p)));
	}

	public static void sendTuningAll(MinecraftServer server) {
		for (ServerPlayer o : server.getPlayerList().getPlayers()) sendTuning(o);
	}

	/** To {@code p} and everyone who can see {@code p}. */
	public static void around(ServerPlayer p, Fx m) {
		if (ServerPlayNetworking.canSend(p, Fx.TYPE)) ServerPlayNetworking.send(p, m);
		for (ServerPlayer o : PlayerLookup.tracking(p)) if (o != p && ServerPlayNetworking.canSend(o, Fx.TYPE)) ServerPlayNetworking.send(o, m);
	}
}
