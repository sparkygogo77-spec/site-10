package com.sparky.lanternring.doom;

import com.sparky.lanternring.LanternRing;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 🎭 DOOMGAME (J, 16 Dec: "the mask means the whole suit, nano-spreading at once: its either all or none"): the suit is
 * on while the mask is on the head, however it got there (the mask key, the inventory, a right click). The server sees
 * the change, gives the suit's armour, and tells every player who can see the wearer; they draw the green front
 * running out from the mask over hood, armour, cape and gauntlets (or back into it).
 */
public final class DoomSuit {
	private static final Identifier ARMOR_ID = LanternRing.id("doom_suit_armor");
	private static final Identifier TOUGH_ID = LanternRing.id("doom_suit_toughness");

	private record State(boolean on, long since) {
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private DoomSuit() {
	}

	static void register() {
		// A player who starts seeing a wearer learns the suit; a joining player learns their own.
		EntityTrackingEvents.START_TRACKING.register((entity, watcher) -> {
			if (entity instanceof Player p) {
				State s = STATES.get(p.getUUID());
				if (s != null && s.on) DoomNet.to(watcher, new DoomNet.Suit(p.getId(), true, s.since, DoomPowers.power(p)));
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
	}

	public static boolean wearsMask(Player p) {
		return p.getItemBySlot(EquipmentSlot.HEAD).is(Doom.MASK);
	}

	/** The suit is on (it may still be spreading). */
	public static boolean on(Player p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.on;
	}

	/** On and fully spread: the powers work. */
	public static boolean ready(Player p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.on && p.level().getGameTime() - s.since >= DoomTuning.SPREAD.ticks();
	}

	static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) update(p);
	}

	/** One player's tick: the suit follows the mask. Public for the game test's mock players. */
	public static void update(ServerPlayer p) {
		boolean worn = wearsMask(p);
		State s = STATES.get(p.getUUID());
		if (s == null ? worn : s.on != worn) change(p, worn);
		else if (worn) spreading(p, s);
		flight(p, worn && ready(p) && DoomTuning.FLIGHT.get() > 0.5);
	}

	/** Players the suit gave flight to (so taking it off takes back only what the suit gave). */
	private static final java.util.Set<UUID> FLIERS = new java.util.HashSet<>();

	/** The suit's thrusters: he may fly while it is on and whole; he hovers upright and casts while he does. */
	private static void flight(ServerPlayer p, boolean want) {
		var ab = p.getAbilities();
		if (want && !ab.mayfly) {
			ab.mayfly = true;
			FLIERS.add(p.getUUID());
			p.onUpdateAbilities();
		} else if (!want && FLIERS.remove(p.getUUID()) && !p.isCreative() && !p.isSpectator()) {
			ab.mayfly = false;
			ab.flying = false;
			p.onUpdateAbilities();
		}
	}

	private static void change(ServerPlayer p, boolean on) {
		ServerLevel level = p.level();
		long now = level.getGameTime();
		STATES.put(p.getUUID(), new State(on, now));
		armour(p, on);
		if (!on) DoomPowers.stop(p);
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), on ? SoundEvents.ARMOR_EQUIP_NETHERITE.value() : SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 1.2f, on ? 0.7f : 1.1f);
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8f, on ? 1.6f : 0.8f);
		DoomNet.around(level, p.position(), new DoomNet.Suit(p.getId(), on, now, DoomPowers.power(p)));
		if (on) com.sparky.lanternring.WhatsNew.done(p, "doom.suit");
	}

	/** The green motes at the spreading front, sent by the server so everyone sees the same suit forming. */
	private static void spreading(ServerPlayer p, State s) {
		long age = p.level().getGameTime() - s.since;
		int total = DoomTuning.SPREAD.ticks();
		if (age > total) return;
		double f = age / (double) total;
		double y = p.getY() + p.getBbHeight() * (0.95 - 0.95 * f);
		p.level().sendParticles(new DustParticleOptions(0x5CFF8A, 0.9f), p.getX(), y, p.getZ(), 10, 0.32, 0.12, 0.32, 0.01);
		if (age % 4 == 0) p.level().playSound(null, p.getX(), y, p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5f, 1.6f + (float) f * 0.4f);
	}

	private static void armour(ServerPlayer p, boolean on) {
		set(p.getAttribute(Attributes.ARMOR), ARMOR_ID, on ? DoomTuning.ARMOR.get() : 0);
		set(p.getAttribute(Attributes.ARMOR_TOUGHNESS), TOUGH_ID, on ? DoomTuning.TOUGHNESS.get() : 0);
	}

	private static void set(AttributeInstance a, Identifier id, double v) {
		if (a == null) return;
		a.removeModifier(id);
		if (v > 0) a.addTransientModifier(new AttributeModifier(id, v, AttributeModifier.Operation.ADD_VALUE));
	}

	/**
	 * The mask key: on goes the mask from the inventory (what was on the head takes its place), or off it comes into
	 * the inventory (dropped if there is no room). The suit follows on the next tick.
	 */
	static void toggle(ServerPlayer p) {
		ItemStack head = p.getItemBySlot(EquipmentSlot.HEAD);
		if (head.is(Doom.MASK)) {
			ItemStack mask = head.copy();
			p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			if (!p.getInventory().add(mask)) p.spawnAtLocation(p.level(), mask);
			return;
		}
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (!s.is(Doom.MASK)) continue;
			inv.setItem(i, head.copy());
			p.setItemSlot(EquipmentSlot.HEAD, s.copy());
			return;
		}
		p.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("doom.lanternring.no_mask"));
	}

	/** Puts the mask straight on (tests, the boss's reward). */
	public static void wear(Player p) {
		p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Doom.MASK));
	}

	static void clear() {
		STATES.clear();
	}
}
