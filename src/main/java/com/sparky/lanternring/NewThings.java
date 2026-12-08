package com.sparky.lanternring;

import com.google.gson.Gson;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * New things (J, 2026-12-07: "every new item that is updated that is an item be in my inventory already, with the cpanel
 * displaying a task list that autohides completed tasks and explains how to complete the tasks succinctly").
 * lanternring/new_things.json lists them per jar. On join each item is given once, to the world's owner (anyone else
 * only where the world has /whatsnew gifts on). Each has one task line, ticked by a {@link WhatsNew#done} trigger or by
 * using the item; the player's state is synced to their client, where the panel's New tab lists what is left.
 */
public final class NewThings {
	public record Thing(String id, String item, int count, String task, List<String> done, boolean use) {
	}

	private record Release(String version, List<Thing> things) {
	}

	private record Data(List<Release> releases) {
	}

	/** Items handed over, tasks finished, and each use-task item's "used" count when it arrived. */
	public record State(List<String> given, List<String> done, Map<String, Integer> base) {
		public static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().fieldOf("given").forGetter(State::given),
				Codec.STRING.listOf().fieldOf("done").forGetter(State::done),
				Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("base").forGetter(State::base)
		).apply(i, State::new));
		static final State EMPTY = new State(List.of(), List.of(), Map.of());
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(LanternRing.id("new_things"),
			b -> b.persistent(State.CODEC).copyOnDeath()
					.syncWith(ByteBufCodecs.fromCodecWithRegistries(State.CODEC), AttachmentSyncPredicate.targetOnly()));
	/** The world setting: give new items to players who don't own this world too. Kept on the overworld. */
	public static final AttachmentType<Boolean> GIFTS_FOR_ALL = AttachmentRegistry.create(LanternRing.id("new_things_gifts"),
			b -> b.persistent(Codec.BOOL));

	private static Data data;

	private NewThings() {
	}

	private static Data data() {
		if (data == null) {
			try (InputStream in = NewThings.class.getResourceAsStream("/lanternring/new_things.json")) {
				data = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Data.class);
			} catch (Exception e) {
				LanternRing.LOGGER.warn("Couldn't read the new things list", e);
				data = new Data(List.of());
			}
		}
		return data;
	}

	/** Every thing, newest jar first. */
	public static List<Thing> things() {
		return data().releases().stream().flatMap(r -> r.things().stream()).toList();
	}

	/** The newest block's version, or "". */
	public static String latest() {
		return data().releases().isEmpty() ? "" : data().releases().getFirst().version();
	}

	public static State state(Player player) {
		State s = player.getAttached(STATE);
		return s == null ? State.EMPTY : s;
	}

	/** The tasks still to do, newest first. */
	public static List<Thing> open(Player player) {
		Set<String> done = Set.copyOf(state(player).done());
		return things().stream().filter(t -> !done.contains(t.id())).toList();
	}

	static void register() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			join(player, allowed(player));
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0) return;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) checkUses(player);
		});
	}

	/** Whether this player gets items here: it is their world, or the world says everyone does. */
	public static boolean allowed(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		return server.isSingleplayerOwner(player.nameAndId()) || giftsForAll(server);
	}

	public static boolean giftsForAll(MinecraftServer server) {
		return Boolean.TRUE.equals(server.overworld().getAttached(GIFTS_FOR_ALL));
	}

	public static void setGiftsForAll(MinecraftServer server, boolean on) {
		server.overworld().setAttached(GIFTS_FOR_ALL, on);
	}

	/** A player arrived: hand over what they haven't had (if allowed) and start counting the use tasks. */
	public static void join(ServerPlayer player, boolean give) {
		State s = state(player);
		Set<String> given = new LinkedHashSet<>(s.given());
		Map<String, Integer> base = new HashMap<>(s.base());
		int handed = 0;
		for (Thing t : things()) {
			Item item = item(t);
			if (item == null) continue;
			if (t.use()) base.putIfAbsent(t.id(), used(player, item));
			if (give && given.add(t.id())) {
				player.getInventory().placeItemBackInInventory(new ItemStack(item, Math.max(1, t.count())), net.minecraft.util.Prediction.SERVER_ONLY);
				handed++;
			}
		}
		player.setAttached(STATE, new State(List.copyOf(given), s.done(), Map.copyOf(base)));
		if (handed > 0) {
			player.sendSystemMessage(Component.literal(handed + " new things are in your inventory. The panel's New tab says what to try.")
					.withStyle(ChatFormatting.GREEN));
		}
	}

	/** The player just did something (called by {@link WhatsNew#done}): ticks every task waiting for it. */
	static void done(ServerPlayer player, String trigger) {
		List<String> ids = new ArrayList<>();
		for (Thing t : open(player)) if (t.done() != null && t.done().contains(trigger)) ids.add(t.id());
		tick(player, ids);
	}

	/** Ticks the use tasks whose item has been used since it arrived. */
	public static void checkUses(ServerPlayer player) {
		Map<String, Integer> base = state(player).base();
		List<String> ids = new ArrayList<>();
		for (Thing t : open(player)) {
			Item item = item(t);
			if (t.use() && item != null && base.containsKey(t.id()) && used(player, item) > base.get(t.id())) ids.add(t.id());
		}
		tick(player, ids);
	}

	private static void tick(ServerPlayer player, List<String> ids) {
		if (ids.isEmpty()) return;
		State s = state(player);
		List<String> done = new ArrayList<>(s.done());
		done.addAll(ids);
		player.setAttached(STATE, new State(s.given(), List.copyOf(done), s.base()));
	}

	private static int used(ServerPlayer player, Item item) {
		return player.getStats().getValue(Stats.ITEM_USED.get(item));
	}

	public static Item item(Thing t) {
		if (t.item() == null) return null;
		return BuiltInRegistries.ITEM.stream().filter(i -> BuiltInRegistries.ITEM.getKey(i).toString().equals(t.item())).findFirst().orElse(null);
	}

	/** /whatsnew gifts on|off (operators). */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("gifts").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("on").executes(c -> set(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> set(c.getSource(), false)));
	}

	private static int set(CommandSourceStack source, boolean on) {
		setGiftsForAll(source.getServer(), on);
		if (on) for (ServerPlayer p : source.getServer().getPlayerList().getPlayers()) join(p, true);
		source.sendSuccess(() -> Component.literal("New items for other players in this world: " + (on ? "on" : "off")), true);
		return 1;
	}
}
