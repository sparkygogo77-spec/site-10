package com.sparky.lanternring.net;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingTuning;
import io.netty.buffer.ByteBuf;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 🌐 MPSYNC: the ring's durations ({@link RingTuning}) are the server's, like the hitbox numbers. The server sends every
 * value to each player when they join and whenever one changes; the Ring Lab sends its changes here instead of saving
 * them on the player's own PC. The world's owner (singleplayer, LAN host) and a dedicated server's operators may change
 * them; everyone else plays by them. {@code /lrmod reload} reads every tuning file from disk again and sends it out.
 */
public final class TuningNet {
	private static final Gson GSON = new Gson();

	private TuningNet() {
	}

	/** Server to client: every duration ({@code key -> seconds}) as text, and whether this player may change them. */
	public record Sync(String json, boolean mayEdit) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Sync> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("tuning_sync"));
		public static final StreamCodec<ByteBuf, Sync> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64_000), Sync::json,
				ByteBufCodecs.BOOL, Sync::mayEdit, Sync::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client to server: the durations this player changed ({@code key -> seconds}); {@code resetAll} puts every one back first. */
	public record Edit(String json, boolean resetAll) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Edit> TYPE = new CustomPacketPayload.Type<>(LanternRing.id("tuning_edit"));
		public static final StreamCodec<ByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64_000), Edit::json,
				ByteBufCodecs.BOOL, Edit::resetAll, Edit::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, Edit.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (p, ctx) -> edit(ctx.player(), p));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.player));
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> command(dispatcher));
	}

	/** Every duration as {@code {"key": seconds}}. */
	public static String write() {
		Map<String, Double> all = new LinkedHashMap<>();
		for (RingTuning.Entry e : RingTuning.entries()) all.put(e.key, e.seconds());
		return GSON.toJson(all);
	}

	/** Sets each named duration; unknown keys and bad numbers are skipped. Returns how many it set. */
	public static int read(String json) {
		if (json == null || json.isBlank()) return 0;
		JsonObject o;
		try {
			JsonElement el = JsonParser.parseString(json);
			if (!el.isJsonObject()) return 0;
			o = el.getAsJsonObject();
		} catch (RuntimeException ex) {
			return 0;
		}
		int n = 0;
		for (RingTuning.Entry e : RingTuning.entries()) {
			JsonElement v = o.get(e.key);
			if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) continue;
			double d = v.getAsDouble();
			if (!Double.isFinite(d)) continue;
			// The same number is left alone: set() rounds to whole ticks, and a few defaults (arm lead 0.08 s) are not.
			if (Math.abs(d - e.seconds()) > 1.0e-9) e.set(d);
			n++;
		}
		return n;
	}

	/** The world's owner and the server's operators set the durations, the same rule as the hitbox numbers. */
	public static boolean mayEdit(ServerPlayer p) {
		MinecraftServer s = p.level().getServer();
		return s.isSingleplayerOwner(p.nameAndId()) || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(p.createCommandSourceStack());
	}

	public static void edit(ServerPlayer p, Edit e) {
		if (!mayEdit(p)) {
			// Put this player's screen back to the server's numbers.
			send(p);
			return;
		}
		if (e.resetAll()) RingTuning.resetAll();
		read(e.json());
		RingTuning.save();
		sendAll(p.level().getServer());
	}

	public static void sendAll(MinecraftServer server) {
		for (ServerPlayer o : server.getPlayerList().getPlayers()) send(o);
	}

	public static void send(ServerPlayer p) {
		if (ServerPlayNetworking.canSend(p, Sync.TYPE)) ServerPlayNetworking.send(p, new Sync(write(), mayEdit(p)));
	}

	/** {@code /lrmod reload}: every tuning file read again from disk, and sent to every player. */
	private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("lrmod")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("reload").executes(c -> {
					String said = reload(c.getSource().getServer());
					c.getSource().sendSuccess(() -> Component.literal(said), true);
					return 1;
				})));
	}

	/** Reads the ring durations, the hitbox numbers and the moon trip again from the config folder and tells everyone. */
	public static String reload(MinecraftServer server) {
		RingTuning.resetAll();
		RingTuning.reload();
		sendAll(server);
		com.sparky.lanternring.wound.HitSettings.SERVER.load();
		com.sparky.lanternring.wound.WoundNet.sendAll(server);
		com.sparky.lanternring.moon.MoonSettings.load();
		for (ServerPlayer o : server.getPlayerList().getPlayers()) {
			var moon = com.sparky.lanternring.moon.MoonNet.SettingsPayload.now(false);
			if (ServerPlayNetworking.canSend(o, moon.type())) ServerPlayNetworking.send(o, moon);
		}
		String changed = RingTuning.report();
		int n = changed.isEmpty() ? 0 : changed.split("\n").length;
		return "Lantern Ring: reloaded durations (" + n + " changed from default), hitboxes and moon trip for "
				+ server.getPlayerList().getPlayerCount() + " player(s)";
	}
}
