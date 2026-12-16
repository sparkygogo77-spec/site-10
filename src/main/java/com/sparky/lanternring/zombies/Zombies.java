package com.sparky.lanternring.zombies;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * 🧟 ZOMBIEMOD: the round mode's pieces (the zombie, the boarded window, its egg) and {@code /lrzombies}:
 * <ul>
 * <li>{@code /lrzombies start [round]}: a game for you and every player within 48 blocks, from round 1 (or that round);
 * the windows within 32 blocks are found and a spawn spot made outside each; no windows and they rise 16 to 22 blocks out.
 * Everyone gets a 1911 if they have none.</li>
 * <li>{@code /lrzombies stop}, {@code /lrzombies round <n>} (jump to a round), {@code /lrzombies status}.</li>
 * </ul>
 */
public final class Zombies {
	public static final EntityType<Rotwalker> ROTWALKER = entity("rotwalker",
			EntityType.Builder.<Rotwalker>of(Rotwalker::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).noLootTable().clientTrackingRange(10));

	/** 🧟 KINO: the box, wall guns, machines and turrets of the theatre. */
	public static final EntityType<com.sparky.lanternring.zombies.kino.KinoProp> KINO_PROP = entity("kino_prop",
			EntityType.Builder.<com.sparky.lanternring.zombies.kino.KinoProp>of(com.sparky.lanternring.zombies.kino.KinoProp::new, MobCategory.MISC).sized(0.1f, 0.1f).noLootTable().fireImmune().clientTrackingRange(8).updateInterval(2));

	public static final Block ZM_WINDOW = block("zm_window", ZmWindowBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(2.0f, 3.0f).sound(SoundType.WOOD).noOcclusion());
	public static final Item ZM_WINDOW_ITEM = item("zm_window", p -> new BlockItem(ZM_WINDOW, p.useBlockDescriptionPrefix()), new Item.Properties());
	public static final Item ROTWALKER_EGG = item("rotwalker_spawn_egg", p -> new SpawnEggItem(p.spawnEgg(ROTWALKER)), new Item.Properties());

	private Zombies() {
	}

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Block block(String name, java.util.function.Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	public static void init() {
		Guns.init();
		com.sparky.lanternring.gunplay.Gunplay.init();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> Guns.items().forEach(out::accept));
		ServerTickEvents.START_SERVER_TICK.register(ZombieGun::tickServer);
		com.sparky.lanternring.zombies.kino.Kino.init();
		// 🧟 ZOMBIEPOI: the Ember Bow, the places that grow in the world, and /zm <place>.
		com.sparky.lanternring.zombies.kino.ZmQuest.init();
		com.sparky.lanternring.zombies.kino.ZmStructure.register();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> out.accept(com.sparky.lanternring.zombies.kino.ZmQuest.EMBER_BOW));
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(com.sparky.lanternring.zombies.kino.Kino.places()));
		FabricDefaultAttributeRegistry.register(ROTWALKER, Rotwalker.createAttributes());
		ServerTickEvents.END_SERVER_TICK.register(server -> { for (ServerLevel l : server.getAllLevels()) ZombieGame.tickAll(l); });
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> new ArrayList<>(ZombieGame.GAMES).forEach(ZombieGame::stop));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> out.accept(ROTWALKER_EGG));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> out.accept(ZM_WINDOW_ITEM));
		// The one command J needs: /kino (the same as /lrzombies kino).
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(com.sparky.lanternring.zombies.kino.Kino.command()));
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("lrzombies")
				.executes(c -> status(c.getSource()))
				.then(Commands.literal("start").executes(c -> start(c.getSource(), 1))
						.then(Commands.argument("round", IntegerArgumentType.integer(1, 255)).executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "round")))))
				.then(Commands.literal("stop").executes(c -> stop(c.getSource())))
				.then(Commands.literal("reload").executes(c -> {
					ZombieNumbers.forget();
					Guns.load();
					c.getSource().sendSuccess(() -> Component.translatable("message.lanternring.zm_reloaded"), false);
					return 1;
				}))
				.then(com.sparky.lanternring.zombies.kino.Kino.command())
				.then(Commands.literal("status").executes(c -> status(c.getSource())))
				.then(Commands.literal("round").then(Commands.argument("n", IntegerArgumentType.integer(1, 255))
						.executes(c -> jump(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))));
	}

	private static int start(CommandSourceStack src, int round) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer me = src.getPlayerOrException();
		ServerLevel level = src.getLevel();
		List<ServerPlayer> who = new ArrayList<>();
		for (ServerPlayer p : level.players()) if (p == me || p.distanceTo(me) <= 48 && !p.isSpectator()) who.add(p);
		ZombieGame g = ZombieGame.create(level, who, level.getRandom().nextLong() & 0xffffL, false);
		g.scanWindows(32);
		for (ServerPlayer p : who) {
			boolean has = false;
			for (ItemStack s : p.getInventory()) has |= s.is(ModRegistry.PISTOL_1911);
			if (!has) p.getInventory().add(new ItemStack(ModRegistry.PISTOL_1911));
		}
		g.roundStart(round, who.size(), level.getRandom().nextLong() & 0xffffL);
		src.sendSuccess(() -> Component.translatable("message.lanternring.zm_started", who.size(), g.windows().size()), false);
		return 1;
	}

	private static int stop(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ZombieGame g = ZombieGame.of(src.getPlayerOrException());
		if (g == null) {
			src.sendFailure(Component.translatable("message.lanternring.zm_none"));
			return 0;
		}
		g.stop();
		src.sendSuccess(() -> Component.translatable("message.lanternring.zm_stopped"), false);
		return 1;
	}

	private static int jump(CommandSourceStack src, int round) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ZombieGame g = ZombieGame.of(src.getPlayerOrException());
		if (g == null) return start(src, round);
		g.killAll(0);
		g.roundStart(round, g.d.players, src.getLevel().getRandom().nextLong() & 0xffffL);
		return 1;
	}

	private static int status(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ZombieGame g = ZombieGame.of(src.getPlayerOrException());
		src.sendSuccess(() -> g == null ? Component.translatable("message.lanternring.zm_none") : Component.literal(g.status()), false);
		return 1;
	}
}
