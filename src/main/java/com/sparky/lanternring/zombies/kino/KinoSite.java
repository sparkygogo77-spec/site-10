package com.sparky.lanternring.zombies.kino;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** 🧟 KINO: where the theatre stands in this world, which build of it, and where each visitor came from. */
final class KinoSite extends SavedData {
	/** Where a player was, which way they looked and their game mode, to put them back. */
	record Visitor(String id, double x, double y, double z, float yaw, float pitch, String mode) {
		static final Codec<Visitor> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Visitor::id), Codec.DOUBLE.fieldOf("x").forGetter(Visitor::x),
				Codec.DOUBLE.fieldOf("y").forGetter(Visitor::y), Codec.DOUBLE.fieldOf("z").forGetter(Visitor::z),
				Codec.FLOAT.fieldOf("yaw").forGetter(Visitor::yaw), Codec.FLOAT.fieldOf("pitch").forGetter(Visitor::pitch),
				Codec.STRING.fieldOf("mode").forGetter(Visitor::mode)).apply(i, Visitor::new));
	}

	BlockPos origin;
	int version;
	final Map<String, Visitor> visitors = new HashMap<>();

	private static final Codec<KinoSite> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.listOf().optionalFieldOf("origin", List.of()).forGetter(s -> s.origin == null ? List.of() : List.of(s.origin)),
			Codec.INT.optionalFieldOf("version", 0).forGetter(s -> s.version),
			Visitor.CODEC.listOf().optionalFieldOf("visitors", List.of()).forGetter(s -> List.copyOf(s.visitors.values()))
	).apply(i, (o, v, who) -> {
		KinoSite s = new KinoSite();
		s.origin = o.isEmpty() ? null : o.get(0);
		s.version = v;
		for (Visitor w : who) s.visitors.put(w.id(), w);
		return s;
	}));

	private static final Map<String, SavedDataType<KinoSite>> TYPES = new java.util.concurrent.ConcurrentHashMap<>();

	/** The theatre's. */
	static KinoSite get(ServerLevel level) {
		return get(level, KinoMap.plan());
	}

	/** A place's own: where it stands (the one built by command, or the last one a game was played in) and who came in. */
	static KinoSite get(ServerLevel level, ZmPlan plan) {
		SavedDataType<KinoSite> t = TYPES.computeIfAbsent(plan.id, id -> new SavedDataType<>(LanternRing.id(id.equals("kino") ? "kino" : "zm_place_" + id), KinoSite::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE));
		return level.getDataStorage().computeIfAbsent(t);
	}
}
