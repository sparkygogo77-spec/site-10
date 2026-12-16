package com.sparky.lanternring.wound;

import com.sparky.lanternring.LanternRing;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** 🩸 BULLETWOUND: what the server tells the players about shots, hits, holes and J's settings, and the one thing they send back (a changed setting). */
public final class WoundNet {
	private WoundNet() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> make(String id) {
		return new CustomPacketPayload.Type<>(LanternRing.id(id));
	}

	/** A gun went off: the round leaves {@code from} at {@code vel} blocks a tick and falls by {@code drop} more each tick. */
	public record Shot(int id, int shooter, String gun, Vec3 from, Vec3 vel, float drop, boolean upgraded) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Shot> TYPE = make("gun_shot");
		public static final StreamCodec<ByteBuf, Shot> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shot::id, ByteBufCodecs.VAR_INT, Shot::shooter,
				ByteBufCodecs.STRING_UTF8, Shot::gun, Vec3.STREAM_CODEC, Shot::from, Vec3.STREAM_CODEC, Shot::vel, ByteBufCodecs.FLOAT, Shot::drop,
				ByteBufCodecs.BOOL, Shot::upgraded, Shot::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** The round stopped here. */
	public record Stop(int id, Vec3 at) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Stop> TYPE = make("gun_stop");
		public static final StreamCodec<ByteBuf, Stop> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Stop::id, Vec3.STREAM_CODEC, Stop::at, Stop::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** A block took a round: {@code face} is the side (Direction's number), {@code dir} the way it flew, {@code what} a {@link BlockKind}; {@code exit} where it came out again. */
	public record Hole(BlockPos pos, int face, Vec3 at, Vec3 dir, int what, float power, boolean exit) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Hole> TYPE = make("bullet_hole");
		public static final StreamCodec<ByteBuf, Hole> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Hole::pos, ByteBufCodecs.VAR_INT, Hole::face,
				Vec3.STREAM_CODEC, Hole::at, Vec3.STREAM_CODEC, Hole::dir, ByteBufCodecs.VAR_INT, Hole::what, ByteBufCodecs.FLOAT, Hole::power,
				ByteBufCodecs.BOOL, Hole::exit, Hole::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static final int BLEEDS = 1, KILLED = 2, BRAIN = 4, HELMET = 8,
			/** The round did not get through the hide. */
			STOPPED = 16;

	/** A body took a round: the part, where and which way, the head's blocks before and after, the limbs that just came off. */
	public record BodyHit(int entity, int part, Vec3 at, Vec3 dir, long headWas, long headNow, int cameOff, int flags, float power, int matter) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<BodyHit> TYPE = make("body_hit");
		public static final StreamCodec<ByteBuf, BodyHit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, BodyHit::entity, ByteBufCodecs.VAR_INT, BodyHit::part,
				Vec3.STREAM_CODEC, BodyHit::at, Vec3.STREAM_CODEC, BodyHit::dir, ByteBufCodecs.LONG, BodyHit::headWas, ByteBufCodecs.LONG, BodyHit::headNow,
				ByteBufCodecs.INT, BodyHit::cameOff, ByteBufCodecs.VAR_INT, BodyHit::flags, ByteBufCodecs.FLOAT, BodyHit::power, ByteBufCodecs.INT, BodyHit::matter, BodyHit::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** All of J's settings as text, and whether this player may change them. */
	public record Settings(String json, boolean mayEdit) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Settings> TYPE = make("hit_settings");
		public static final StreamCodec<ByteBuf, Settings> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(400_000), Settings::json,
				ByteBufCodecs.BOOL, Settings::mayEdit, Settings::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client to server: the changed bodies and guns as a text; {@code reset} is a body's key or {@code gun:id} to put back first, {@code *} everything. */
	public record Edit(String json, String reset) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Edit> TYPE = make("hit_edit");
		public static final StreamCodec<ByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(24_000), Edit::json,
				ByteBufCodecs.stringUtf8(200), Edit::reset, Edit::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Stop.TYPE, Stop.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Hole.TYPE, Hole.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BodyHit.TYPE, BodyHit.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Settings.TYPE, Settings.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, Edit.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (p, ctx) -> edit(ctx.player(), p));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.player));
	}

	/** The world's owner and the server's operators set the numbers; everyone plays by them. */
	public static boolean mayEdit(ServerPlayer p) {
		MinecraftServer s = p.level().getServer();
		return s.isSingleplayerOwner(p.nameAndId()) || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(p.createCommandSourceStack());
	}

	public static void edit(ServerPlayer p, Edit e) {
		if (!mayEdit(p)) {
			send(p);
			return;
		}
		HitSettings all = HitSettings.SERVER;
		if (e.reset.equals("*")) all.read("{}");
		else if (e.reset.equals("physics")) all.physics = new HitSettings.Physics();
		else if (e.reset.equals("holes")) all.holes = new HitSettings.Holes();
		else if (e.reset.startsWith("gun:")) all.put(e.reset.substring(4), (HitSettings.Rate) null);
		else if (!e.reset.isEmpty()) all.put(e.reset, (HitProfile) null);
		if (!e.json.isEmpty()) all.merge(e.json);
		all.save();
		sendAll(p.level().getServer());
	}

	/** Everyone gets the numbers as they are now. */
	public static void sendAll(MinecraftServer server) {
		for (ServerPlayer o : server.getPlayerList().getPlayers()) send(o);
	}

	public static void send(ServerPlayer p) {
		if (ServerPlayNetworking.canSend(p, Settings.TYPE)) ServerPlayNetworking.send(p, new Settings(HitSettings.SERVER.write(), mayEdit(p)));
	}

	public static void around(ServerLevel level, Vec3 at, double range, CustomPacketPayload payload) {
		for (ServerPlayer p : PlayerLookup.around(level, at, range)) if (ServerPlayNetworking.canSend(p, payload.type())) ServerPlayNetworking.send(p, payload);
	}
}
