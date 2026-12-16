package com.sparky.lanternring.moon;

import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the server and the clients tell each other about the flight. */
public final class MoonNet {
	private MoonNet() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(TripPayload.TYPE, TripPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MapPayload.TYPE, MapPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SettingsPayload.TYPE, SettingsPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SettingsPayload.TYPE, SettingsPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PacePayload.TYPE, PacePayload.CODEC);
	}

	/** 🌙 MOONFLIGHT2: which pace keys he holds on the way (1 sprint, 2 sneak), sent when it changes. */
	public record PacePayload(int keys) implements CustomPacketPayload {
		public static final Type<PacePayload> TYPE = new Type<>(LanternRing.id("moon_pace"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PacePayload> CODEC = StreamCodec.ofMember((v, b) -> b.writeVarInt(v.keys), b -> new PacePayload(b.readVarInt()));

		public boolean sprint() {
			return (keys & 1) != 0;
		}

		public boolean sneak() {
			return (keys & 2) != 0;
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Your trip: where it has got to and everything needed to fly it. {@code active} false: it is over. */
	public record TripPayload(boolean active, boolean out, int ticks, double p, double x, double y, double z, double ground, float yaw,
			BlockPos spot, double voidX, double voidZ, boolean ready) implements CustomPacketPayload {
		public static final Type<TripPayload> TYPE = new Type<>(LanternRing.id("moon_trip"));
		public static final StreamCodec<RegistryFriendlyByteBuf, TripPayload> CODEC = StreamCodec.ofMember(TripPayload::write, TripPayload::new);

		static TripPayload of(MoonSave.Trip t, boolean active) {
			return new TripPayload(active, t.out, t.ticks, t.p, t.x, t.y, t.z, t.ground, t.yaw, t.spot, t.voidX, t.voidZ, t.ready);
		}

		private TripPayload(RegistryFriendlyByteBuf b) {
			this(b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(),
					b.readFloat(), b.readBlockPos(), b.readDouble(), b.readDouble(), b.readBoolean());
		}

		private void write(RegistryFriendlyByteBuf b) {
			b.writeBoolean(active);
			b.writeBoolean(out);
			b.writeVarInt(ticks);
			b.writeDouble(p);
			b.writeDouble(x);
			b.writeDouble(y);
			b.writeDouble(z);
			b.writeDouble(ground);
			b.writeFloat(yaw);
			b.writeBlockPos(spot);
			b.writeDouble(voidX);
			b.writeDouble(voidZ);
			b.writeBoolean(ready);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** One ring of the map of the world he left: biome names and one byte a cell, squeezed (see {@link EarthMap}). */
	public record MapPayload(int ring, int x, int z, List<String> biomes, byte[] cells) implements CustomPacketPayload {
		public static final Type<MapPayload> TYPE = new Type<>(LanternRing.id("moon_map"));
		public static final StreamCodec<RegistryFriendlyByteBuf, MapPayload> CODEC = StreamCodec.ofMember(MapPayload::write, MapPayload::read);

		private static MapPayload read(RegistryFriendlyByteBuf b) {
			int ring = b.readVarInt(), x = b.readInt(), z = b.readInt(), n = b.readVarInt();
			List<String> names = new ArrayList<>();
			for (int i = 0; i < n; i++) names.add(b.readUtf());
			return new MapPayload(ring, x, z, names, b.readByteArray(900000));
		}

		private void write(RegistryFriendlyByteBuf b) {
			b.writeVarInt(ring);
			b.writeInt(x);
			b.writeInt(z);
			b.writeVarInt(biomes.size());
			for (String s : biomes) b.writeUtf(s);
			b.writeByteArray(cells);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** The world's own moon settings, both ways. {@code open}: show the settings screen. */
	public record SettingsPayload(boolean open, List<Double> values) implements CustomPacketPayload {
		public static final Type<SettingsPayload> TYPE = new Type<>(LanternRing.id("moon_settings"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SettingsPayload> CODEC = StreamCodec.ofMember(SettingsPayload::write, SettingsPayload::read);

		public static SettingsPayload now(boolean open) {
			return new SettingsPayload(open, MoonSettings.ALL.values().stream().filter(v -> v.world).map(MoonSettings.Value::get).toList());
		}

		public void apply() {
			int i = 0;
			for (MoonSettings.Value v : MoonSettings.ALL.values()) if (v.world && i < values.size()) v.set(values.get(i++));
		}

		private static SettingsPayload read(RegistryFriendlyByteBuf b) {
			boolean open = b.readBoolean();
			int n = Math.min(64, b.readVarInt());
			List<Double> values = new ArrayList<>();
			for (int i = 0; i < n; i++) values.add(b.readDouble());
			return new SettingsPayload(open, values);
		}

		private void write(RegistryFriendlyByteBuf b) {
			b.writeBoolean(open);
			b.writeVarInt(values.size());
			for (double d : values) b.writeDouble(d);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
