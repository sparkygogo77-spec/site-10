package com.sparky.lanternring.zombies;

import com.google.gson.Gson;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.ModRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

/** 🧟 KINO: J's guns as items: the 1911 he had and the seven he rated 7 or more, with their numbers (guns.json). */
public final class Guns {
	public static final String M1911 = "pistol_1911";
	private static final String PATH = "/assets/lanternring/guns.json";

	public static final class Upgrade {
		public double cost = 5000, damage_x = 2.5, magazine_x = 1.5, reserve_x = 1.5;
	}

	private static final class File {
		List<GunSpec> guns;
		Upgrade upgrade;
	}

	private static final Map<String, GunSpec> SPECS = new LinkedHashMap<>();
	private static final Map<String, Item> ITEMS = new LinkedHashMap<>();
	private static Upgrade upgrade = new Upgrade();

	private Guns() {
	}

	static void init() {
		load();
		for (GunSpec s : SPECS.values()) {
			if (s.id.equals(M1911)) continue;
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(s.id));
			ITEMS.put(s.id, Registry.register(BuiltInRegistries.ITEM, key, new GunItem(s.id, new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE)
					.component(ModComponents.ROUNDS, (int) s.magazine))));
		}
	}

	/** Reads the numbers again ({@code /lrzombies reload}). */
	public static void load() {
		SPECS.clear();
		com.sparky.lanternring.gunbench.GunTuner.forget();
		ZombieNumbers.StartGun a = ZombieNumbers.get().start_gun;
		GunSpec m = new GunSpec();
		m.id = M1911;
		m.model = "gun_m1911";
		m.magazine = a.magazine;
		m.reserve = a.reserve;
		m.damage = a.damage;
		m.damage_min = a.damage_min;
		m.falloff_start_blocks = a.falloff_start_blocks;
		m.falloff_end_blocks = a.falloff_end_blocks;
		m.headshot_x = a.headshot_x;
		m.sound_range_blocks = a.sound_range_blocks;
		m.rpm_max = a.rpm_max;
		m.reload_s = m.reload_empty_s = a.reload_s;
		// 🔧 GUNBENCH: a .45's slow shove: up, a moment past level, still in 0.42 s.
		m.kick_deg = 5;
		m.push = 0.07;
		m.settle = 0.42;
		m.bounce = 0.18;
		m.view = 0.9;
		m.climb = 0.3;
		m.spread_hip = 0.95;
		m.spread_aim = 0.13;
		m.spread_grow = 0.4;
		m.aim_s = 0.19;
		m.sway = 0.5;
		SPECS.put(M1911, m);
		try (InputStream in = Guns.class.getResourceAsStream(PATH)) {
			if (in == null) throw new IllegalStateException("missing " + PATH);
			File f = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), File.class);
			for (GunSpec s : f.guns) SPECS.put(s.id, s);
			if (f.upgrade != null) upgrade = f.upgrade;
		} catch (IOException e) {
			throw new IllegalStateException("Couldn't read " + PATH, e);
		}
	}

	public static Upgrade upgrade() {
		return upgrade;
	}

	public static Iterable<GunSpec> all() {
		return SPECS.values();
	}

	public static GunSpec byId(String id) {
		return SPECS.get(id);
	}

	/** The gun a stack is, or null. */
	public static GunSpec of(ItemStack stack) {
		if (stack.isEmpty()) return null;
		if (stack.is(ModRegistry.PISTOL_1911)) return SPECS.get(M1911);
		return stack.getItem() instanceof GunItem g ? SPECS.get(g.id) : null;
	}

	public static Item item(String id) {
		return id.equals(M1911) ? ModRegistry.PISTOL_1911 : ITEMS.get(id);
	}

	public static Iterable<Item> items() {
		return ITEMS.values();
	}

	/** A fresh, full gun. */
	public static ItemStack stack(String id) {
		ItemStack s = new ItemStack(item(id));
		GunSpec g = byId(id);
		s.set(ModComponents.ROUNDS, com.sparky.lanternring.gunbench.GunTuner.of(s).magazine(false));
		s.set(ModComponents.RESERVE, g.reserve(false));
		return s;
	}

	/** What the box gives: one of J's guns the player does not hold yet (the start 1911 is never in the box). */
	public static GunSpec roll(DoubleSupplier rand, java.util.Set<String> held) {
		List<GunSpec> in = new ArrayList<>();
		double sum = 0;
		for (GunSpec s : SPECS.values()) if (!s.id.equals(M1911) && !held.contains(s.id) && s.box_weight > 0) {
			in.add(s);
			sum += s.box_weight;
		}
		double r = rand.getAsDouble() * sum;
		for (GunSpec s : in) if ((r -= s.box_weight) < 0) return s;
		return in.get(in.size() - 1);
	}
}
