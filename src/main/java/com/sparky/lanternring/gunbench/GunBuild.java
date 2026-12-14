package com.sparky.lanternring.gunbench;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.ModComponents;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * 🔧 GUNBENCH: what J made of one gun, carried on the gun itself. {@code parts}: slot to part, only what differs from how the gun
 * came ({@link #OFF}: its own part is taken off). {@code alone}: it plays by its own numbers ({@code nums}, what differs from the
 * start numbers) and not by the ones every gun of its kind has. {@code name}: the preset it was made from. {@code dark}: its lamp
 * and laser are switched off.
 */
public record GunBuild(Map<String, String> parts, boolean alone, Map<String, Double> nums, String name, boolean dark) {
	public static final String OFF = "off";
	public static final GunBuild NONE = new GunBuild(Map.of(), false, Map.of(), "", false);

	public static final Codec<GunBuild> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("parts", Map.of()).forGetter(GunBuild::parts),
			Codec.BOOL.optionalFieldOf("alone", false).forGetter(GunBuild::alone),
			Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("nums", Map.of()).forGetter(GunBuild::nums),
			Codec.STRING.optionalFieldOf("name", "").forGetter(GunBuild::name),
			Codec.BOOL.optionalFieldOf("dark", false).forGetter(GunBuild::dark)).apply(i, GunBuild::new));
	public static final StreamCodec<ByteBuf, GunBuild> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8, 32), GunBuild::hashParts, ByteBufCodecs.BOOL, GunBuild::alone,
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.DOUBLE, 128), GunBuild::hashNums, ByteBufCodecs.STRING_UTF8, GunBuild::name,
			ByteBufCodecs.BOOL, GunBuild::dark, GunBuild::new);

	public GunBuild {
		parts = Map.copyOf(parts);
		nums = Map.copyOf(nums);
	}

	private HashMap<String, String> hashParts() {
		return new HashMap<>(parts);
	}

	private HashMap<String, Double> hashNums() {
		return new HashMap<>(nums);
	}

	public static GunBuild of(ItemStack stack) {
		return stack.getOrDefault(ModComponents.GUN_BUILD, NONE);
	}

	public void put(ItemStack stack) {
		if (equals(NONE)) stack.remove(ModComponents.GUN_BUILD);
		else stack.set(ModComponents.GUN_BUILD, this);
	}

	/** The same with one slot changed; null puts back what the gun came with. */
	public GunBuild with(String slot, String part) {
		Map<String, String> m = new HashMap<>(parts);
		if (part == null) m.remove(slot);
		else m.put(slot, part);
		return new GunBuild(m, alone, nums, "", dark);
	}

	public GunBuild numbers(boolean alone, Map<String, Double> nums) {
		return new GunBuild(parts, alone, alone ? nums : Map.of(), "", dark);
	}

	public GunBuild dark(boolean dark) {
		return new GunBuild(parts, alone, nums, name, dark);
	}

	public GunBuild named(String name) {
		return new GunBuild(parts, alone, nums, name, dark);
	}
}
