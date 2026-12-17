package com.sparky.lanternring.melee;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sparky.lanternring.LanternRing;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 🗡 SWORDARMS (J: "every value a setting"): every number of swords and knives, kept by the server in
 * {@code config/lanternring_melee.json} and sent to every player as they join and whenever it changes, so everyone on it plays
 * by the same ones. Changed in game with {@code /melee <name> <value>} (operators); {@code /melee} lists them.
 */
public final class MeleeSettings {
	/** Name, start value, least, most, what it does. In the order {@code /melee} lists them. */
	public static final String[] KEYS = {"swing_speed", "reach", "knife_damage", "knife_back", "knife_reach", "knife_cooldown", "guard_window", "guard_block", "stagger", "trail", "quick_knife"};
	public static final double[] START = {1, 3, 6, 2.5, 2.5, 12, 6, 0.6, 30, 1, 1};
	public static final double[] LEAST = {0.25, 2, 0, 1, 1, 2, 0, 0, 0, 0, 0};
	public static final double[] MOST = {3, 6, 40, 10, 5, 60, 20, 1, 100, 1, 1};
	public static final String[] SAYS = {
			"how fast a sword swings and comes back (1 the game's own)",
			"how far a sword reaches, in blocks",
			"the quick knife's damage from the front",
			"times as much from behind",
			"how far the quick knife reaches, in blocks",
			"ticks between quick knife stabs",
			"ticks after raising a guard in which a hit is parried",
			"how much of a hit a late guard takes off (0 none, 1 all)",
			"ticks a parried attacker reels",
			"swing trails (0 off, 1 full)",
			"quick knife key on (1) or off (0)"};
	public static final int SWING_SPEED = 0, REACH = 1, KNIFE_DAMAGE = 2, KNIFE_BACK = 3, KNIFE_REACH = 4, KNIFE_COOLDOWN = 5, GUARD_WINDOW = 6,
			GUARD_BLOCK = 7, STAGGER = 8, TRAIL = 9, QUICK_KNIFE = 10;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** The server's (also single player's). */
	public static final MeleeSettings SERVER = new MeleeSettings();
	/** What this client was last sent (only drawn from, never decides a hit). */
	public static final MeleeSettings CLIENT = new MeleeSettings();

	private final double[] v = START.clone();

	public double get(int i) {
		return v[i];
	}

	public void set(int i, double value) {
		v[i] = Math.clamp(Double.isFinite(value) ? value : START[i], LEAST[i], MOST[i]);
	}

	public static int index(String key) {
		for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
		return -1;
	}

	public String json() {
		JsonObject o = new JsonObject();
		for (int i = 0; i < KEYS.length; i++) o.addProperty(KEYS[i], v[i]);
		return GSON.toJson(o);
	}

	public void read(String text) {
		try {
			JsonObject o = GSON.fromJson(text, JsonObject.class);
			if (o == null) return;
			for (int i = 0; i < KEYS.length; i++) if (o.has(KEYS[i])) set(i, o.get(KEYS[i]).getAsDouble());
		} catch (RuntimeException e) {
			LanternRing.LOGGER.warn("Melee settings not read: {}", e.toString());
		}
	}

	public void reset() {
		System.arraycopy(START, 0, v, 0, START.length);
	}

	/* ---------------- kept and sent ---------------- */

	public record Payload(String json) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(LanternRing.id("melee_settings"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Payload::json, Payload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring_melee.json");
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE, Payload.CODEC);
	}

	static void load() {
		SERVER.reset();
		try {
			if (Files.exists(file())) SERVER.read(Files.readString(file()));
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Melee settings not loaded: {}", e.toString());
		}
	}

	static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), SERVER.json());
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Melee settings not saved: {}", e.toString());
		}
	}

	static void send(ServerPlayer p) {
		if (ServerPlayNetworking.canSend(p, Payload.TYPE)) ServerPlayNetworking.send(p, new Payload(SERVER.json()));
	}

	static void sendAll(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p);
	}

	/** Sets one on the server, keeps it and tells everyone. False for an unknown name. */
	public static boolean change(MinecraftServer server, String key, double value) {
		int i = index(key);
		if (i < 0) return false;
		SERVER.set(i, value);
		save();
		if (server != null) sendAll(server);
		return true;
	}
}
