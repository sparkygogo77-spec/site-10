package com.sparky.lanternring.moon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What the moon flight keeps with the world: trips under way, where each player left from, whose spot is whose, the beacon. */
public final class MoonSave extends SavedData {
	/** One player's trip. Saved as it goes, so leaving the game half way picks up at the same place in the dark. */
	public static final class Trip {
		/** True: up to the moon. False: home. */
		public final boolean out;
		public final int ticks;
		public double p;
		/** Where he started (feet), which way he faced, and how far above the ground that was. */
		public final double x, y, z, ground;
		public final float yaw;
		/** The landing spot: the block his feet end in. {@code ready}: its ground is loaded and checked. */
		public BlockPos spot;
		/** The column he flies the far half of the void in, beside the others. */
		public double voidX, voidZ;
		transient boolean ready, swapSent;
		/** Trips that left together keep together: the one that started first. */
		transient UUID leader;
		transient int waited;

		Trip(boolean out, int ticks, double p, double x, double y, double z, double ground, float yaw, BlockPos spot, double voidX, double voidZ) {
			this.out = out;
			this.ticks = ticks;
			this.p = p;
			this.x = x;
			this.y = y;
			this.z = z;
			this.ground = ground;
			this.yaw = yaw;
			this.spot = spot;
			this.voidX = voidX;
			this.voidZ = voidZ;
		}

		static final Codec<Trip> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("out").forGetter(t -> t.out),
				Codec.INT.fieldOf("ticks").forGetter(t -> t.ticks),
				Codec.DOUBLE.fieldOf("p").forGetter(t -> t.p),
				Codec.DOUBLE.fieldOf("x").forGetter(t -> t.x),
				Codec.DOUBLE.fieldOf("y").forGetter(t -> t.y),
				Codec.DOUBLE.fieldOf("z").forGetter(t -> t.z),
				Codec.DOUBLE.fieldOf("ground").forGetter(t -> t.ground),
				Codec.FLOAT.fieldOf("yaw").forGetter(t -> t.yaw),
				BlockPos.CODEC.fieldOf("spot").forGetter(t -> t.spot),
				Codec.DOUBLE.fieldOf("void_x").forGetter(t -> t.voidX),
				Codec.DOUBLE.fieldOf("void_z").forGetter(t -> t.voidZ)).apply(i, Trip::new));
	}

	final Map<UUID, Trip> trips = new HashMap<>();
	/** Where each player last left the earth from. */
	final Map<UUID, BlockPos> homes = new HashMap<>();
	/** Each player's own landing spot number. */
	final Map<UUID, Integer> spots = new HashMap<>();
	/** The middle of the landing ground, once the beacon stands there. */
	Optional<BlockPos> beacon = Optional.empty();

	private static final Codec<MoonSave> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Trip.CODEC).optionalFieldOf("trips", Map.of()).forGetter(s -> s.trips),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, BlockPos.CODEC).optionalFieldOf("homes", Map.of()).forGetter(s -> s.homes),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).optionalFieldOf("spots", Map.of()).forGetter(s -> s.spots),
			BlockPos.CODEC.optionalFieldOf("beacon").forGetter(s -> s.beacon)).apply(i, MoonSave::new));

	static final SavedDataType<MoonSave> TYPE = new SavedDataType<>(LanternRing.id("moon_flight"), MoonSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	MoonSave() {
	}

	private MoonSave(Map<UUID, Trip> trips, Map<UUID, BlockPos> homes, Map<UUID, Integer> spots, Optional<BlockPos> beacon) {
		this.trips.putAll(trips);
		this.homes.putAll(homes);
		this.spots.putAll(spots);
		this.beacon = beacon;
	}

	public static MoonSave get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	int spotOf(UUID id) {
		Integer had = spots.get(id);
		if (had != null) return had;
		int next = spots.size();
		spots.put(id, next);
		setDirty();
		return next;
	}
}
