package com.sparky.lanternring.siege;

import com.mojang.serialization.Codec;
import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 🏰 SIEGENIGHT: what the world remembers of its sieges, per city: the day it was last besieged (one siege a night at most,
 * and a few quiet nights after), and, for one that fell, the day it fell and the nights its people take to rebuild it.
 */
public final class SiegeData extends SavedData {
	/** Flat: key, last siege day, fallen day (-1 if standing), nights to rebuild; four longs a city. */
	private static final Codec<SiegeData> CODEC = Codec.LONG.listOf().xmap(l -> {
		SiegeData d = new SiegeData();
		for (int i = 0; i + 3 < l.size(); i += 4) d.cities.put(l.get(i), new long[] {l.get(i + 1), l.get(i + 2), l.get(i + 3)});
		return d;
	}, d -> {
		List<Long> l = new ArrayList<>();
		d.cities.forEach((k, v) -> {
			l.add(k);
			for (long x : v) l.add(x);
		});
		return l;
	});
	static final SavedDataType<SiegeData> TYPE = new SavedDataType<>(LanternRing.id("sieges"), SiegeData::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Map<Long, long[]> cities = new HashMap<>();

	public static SiegeData get(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	private long[] of(long key) {
		return cities.computeIfAbsent(key, k -> new long[] {-99, -1, 0});
	}

	void sieged(long key, long day) {
		of(key)[0] = day;
		setDirty();
	}

	public long lastSiege(long key) {
		long[] v = cities.get(key);
		return v == null ? -99 : v[0];
	}

	void fell(long key, long day, int nights) {
		long[] v = of(key);
		v[1] = day;
		v[2] = nights;
		setDirty();
	}

	/** Fallen and not yet rebuilt. */
	public boolean fallen(long key) {
		long[] v = cities.get(key);
		return v != null && v[1] >= 0;
	}

	/** Nights since it fell, and how many the rebuilding takes. */
	public long[] ruin(long key) {
		long[] v = cities.get(key);
		return v == null ? new long[] {-1, 0} : new long[] {v[1], v[2]};
	}

	void rebuilt(long key) {
		long[] v = of(key);
		v[1] = -1;
		setDirty();
	}
}
