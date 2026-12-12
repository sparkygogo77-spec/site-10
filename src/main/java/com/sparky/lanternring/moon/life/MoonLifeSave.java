package com.sparky.lanternring.moon.life;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What the moon remembers with the world: who has landed, what each has found, which dwellers are out, where the base stands. */
public final class MoonLifeSave extends SavedData {
	/** One player who has been here. */
	public static final class Crew {
		public String name;
		/** Their flag's colour (dye id) and their place in the ring of flags. */
		public final int color, flag;
		public int landings;
		/** The moon day of the first landing. */
		public final long day;
		public final List<String> found;
		/** The middle of their landing pad, once it is laid. */
		public Optional<BlockPos> pad;

		Crew(String name, int color, int flag, int landings, long day, List<String> found, Optional<BlockPos> pad) {
			this.name = name;
			this.color = color;
			this.flag = flag;
			this.landings = landings;
			this.day = day;
			this.found = new ArrayList<>(found);
			this.pad = pad;
		}

		static final Codec<Crew> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(c -> c.name),
				Codec.INT.fieldOf("color").forGetter(c -> c.color),
				Codec.INT.fieldOf("flag").forGetter(c -> c.flag),
				Codec.INT.fieldOf("landings").forGetter(c -> c.landings),
				Codec.LONG.fieldOf("day").forGetter(c -> c.day),
				Codec.STRING.listOf().optionalFieldOf("found", List.of()).forGetter(c -> c.found),
				BlockPos.CODEC.optionalFieldOf("pad").forGetter(c -> c.pad)).apply(i, Crew::new));
	}

	public final Map<UUID, Crew> crew = new LinkedHashMap<>();
	/** Place id -> the world time from which its dwellers may come (again). */
	final Map<String, Long> stirred = new HashMap<>();
	public Optional<BlockPos> base = Optional.empty();

	private static final Codec<MoonLifeSave> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Crew.CODEC).optionalFieldOf("crew", Map.of()).forGetter(s -> s.crew),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("stirred", Map.of()).forGetter(s -> s.stirred),
			BlockPos.CODEC.optionalFieldOf("base").forGetter(s -> s.base)).apply(i, MoonLifeSave::new));

	private static final SavedDataType<MoonLifeSave> TYPE = new SavedDataType<>(LanternRing.id("moon_life"), MoonLifeSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	MoonLifeSave() {
	}

	private MoonLifeSave(Map<UUID, Crew> crew, Map<String, Long> stirred, Optional<BlockPos> base) {
		this.crew.putAll(crew);
		this.stirred.putAll(stirred);
		this.base = base;
	}

	public static MoonLifeSave get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	/** Every place any of them has found. */
	List<String> foundByAll() {
		return crew.values().stream().flatMap(c -> c.found.stream()).distinct().toList();
	}
}
