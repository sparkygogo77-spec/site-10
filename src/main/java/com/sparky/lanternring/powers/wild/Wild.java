package com.sparky.lanternring.powers.wild;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.guns.wild.ChainHarpoonItem;
import com.sparky.lanternring.guns.wild.GravityGrenade;
import com.sparky.lanternring.guns.wild.GravityGrenadeItem;
import com.sparky.lanternring.guns.wild.Harpoon;
import com.sparky.lanternring.guns.wild.RailRifleItem;
import com.sparky.lanternring.guns.wild.RailSpike;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * ⚡ WILDPOWERS (J, 16 Dec 2026: "give me another few new guns or super powers you think would be exceptional in minecraft"):
 * the rail spike rifle (pins a mob to the wall behind it), the chain harpoon (reel them in, reel yourself to a wall, swing a
 * hooked mob as a flail), the meteor drop (dive from height, crater, shockwave) and the gravity well grenade (a spinning ball
 * of everything near, then flung). One entry point: {@link #register()} from LanternRing. All of it runs on the server; every
 * client draws what the server says ({@link WildFx}, synced entities), so a friend sees the same thing you do.
 */
public final class Wild {
	public static final EntityType<RailSpike> RAIL_SPIKE_ENTITY = entity("rail_spike",
			EntityType.Builder.<RailSpike>of(RailSpike::new, MobCategory.MISC).sized(0.3f, 0.3f).noLootTable().noSummon().fireImmune()
					.clientTrackingRange(10).updateInterval(20));
	public static final EntityType<Harpoon> HARPOON = entity("harpoon",
			EntityType.Builder.<Harpoon>of(Harpoon::new, MobCategory.MISC).sized(0.4f, 0.4f).noLootTable().noSummon().clientTrackingRange(10).updateInterval(1));
	public static final EntityType<GravityGrenade> GRAVITY_GRENADE = entity("gravity_grenade",
			EntityType.Builder.<GravityGrenade>of(GravityGrenade::new, MobCategory.MISC).sized(0.3f, 0.3f).noLootTable().clientTrackingRange(10).updateInterval(1));

	public static final Item RAIL_RIFLE = item("rail_rifle", RailRifleItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
	public static final Item RAIL_SPIKE = item("rail_spike", Item::new, new Item.Properties().stacksTo(16));
	public static final Item CHAIN_HARPOON = item("chain_harpoon", ChainHarpoonItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
	public static final Item METEOR_CORE = item("meteor_core", MeteorCoreItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
	public static final Item GRAVITY_GRENADE_ITEM = item("gravity_grenade", GravityGrenadeItem::new, new Item.Properties().stacksTo(8).rarity(Rarity.UNCOMMON));
	/** Parts drawn on their own (never in a tab): the harpoon head in flight and one link of its chain. */
	public static final Item HARPOON_HEAD = item("harpoon_head", Item::new, new Item.Properties().stacksTo(1));
	public static final Item CHAIN_LINK = item("chain_link", Item::new, new Item.Properties().stacksTo(1));
	public static final Item RAIL_SPIKE_HOT = item("rail_spike_hot", Item::new, new Item.Properties().stacksTo(1));
	public static final Item HOT_RIM = item("hot_rim", Item::new, new Item.Properties().stacksTo(1));

	private Wild() {
	}

	private static <T extends Entity> EntityType<T> entity(String name, EntityType.Builder<T> b) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, b.build(key));
	}

	private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	/** The things J picks up: every one of them lies at spawn in a test world. */
	public static List<ItemStack> kit() {
		List<ItemStack> out = new ArrayList<>();
		out.add(new ItemStack(RAIL_RIFLE));
		out.add(new ItemStack(RAIL_SPIKE, 16));
		out.add(new ItemStack(CHAIN_HARPOON));
		out.add(new ItemStack(METEOR_CORE));
		out.add(new ItemStack(GRAVITY_GRENADE_ITEM, 8));
		// The other new things of these days (🪚 TOOLKIT's), so a test world has them too.
		for (String id : List.of("lanternring:chainsaw", "lanternring:fuel_can")) {
			BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.parse(id)).ifPresent(i -> out.add(new ItemStack(i)));
		}
		return out;
	}

	public static void register() {
		WildSounds.register();
		WildFx.register();
		WildSettings.load();
		MeteorDrop.register();
		ChainHarpoonItem.registerTicks();
		RailSpike.registerTicks();
		ServerLifecycleEvents.SERVER_STARTED.register(Wild::layInTestWorld);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> {
			out.accept(RAIL_RIFLE);
			out.accept(RAIL_SPIKE);
			out.accept(CHAIN_HARPOON);
			out.accept(METEOR_CORE);
			out.accept(GRAVITY_GRENADE_ITEM);
		});
		CommandRegistrationCallback.EVENT.register((d, r, env) -> d.register(Commands.literal("wild").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("settings").executes(c -> list(c.getSource())))
				.then(Commands.literal("reset").executes(c -> {
					WildSettings.reset();
					c.getSource().sendSuccess(() -> Component.literal("⚡ Wild powers: every number back to its default"), true);
					return 1;
				}))
				.then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word())
						.suggests((c, b) -> {
							for (Field f : WildSettings.fields()) b.suggest(f.getName());
							return b.buildFuture();
						})
						.then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
							String n = StringArgumentType.getString(c, "name");
							double v = DoubleArgumentType.getDouble(c, "value");
							if (!WildSettings.set(n, v)) {
								c.getSource().sendFailure(Component.literal("No wild setting called " + n + " (see /wild settings)"));
								return 0;
							}
							c.getSource().sendSuccess(() -> Component.literal("⚡ " + n + " = " + v), true);
							return 1;
						}))))
				.then(Commands.literal("lay").executes(c -> {
					ServerLevel level = c.getSource().getLevel();
					int n = lay(level, BlockPos.containing(c.getSource().getPosition()));
					c.getSource().sendSuccess(() -> Component.literal("⚡ " + n + " new things laid on the ground here"), false);
					return n;
				}))));
	}

	private static int list(CommandSourceStack s) {
		for (Field f : WildSettings.fields()) {
			try {
				double v = f.getDouble(null);
				s.sendSuccess(() -> Component.literal(f.getName() + " = ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(String.valueOf(v)).withStyle(ChatFormatting.GOLD)), false);
			} catch (IllegalAccessException ignored) {
				// Never: they are public.
			}
		}
		return 1;
	}

	/** Is this a test world: "test" in its name, or a flat world. */
	public static boolean testWorld(MinecraftServer server) {
		String name = server.getWorldData().getLevelName();
		return name != null && name.toLowerCase(java.util.Locale.ROOT).contains("test") || server.getWorldData().isFlatWorld();
	}

	/** Once per test world: every new thing lies on the ground by the spawn point, in a row, never despawning. */
	private static void layInTestWorld(MinecraftServer server) {
		if (WildSettings.layInTestWorlds < 0.5 || !testWorld(server)) return;
		try {
			Path mark = server.getWorldPath(LevelResource.ROOT).resolve("lanternring_wild_laid.txt");
			if (Files.exists(mark)) return;
			ServerLevel level = server.overworld();
			BlockPos spawn = level.getRespawnData().pos();
			lay(level, spawn.offset(2, 0, 0));
			Files.writeString(mark, "⚡ WILDPOWERS laid its things at spawn once; delete this file to lay them again.");
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Wild powers: could not lay the new things at spawn: {}", e.toString());
		}
	}

	/** Lays the kit in a row from {@code from} along +x, each on the ground there. Returns how many. */
	public static int lay(ServerLevel level, BlockPos from) {
		List<ItemStack> kit = kit();
		for (int i = 0; i < kit.size(); i++) {
			BlockPos col = from.offset(i, 0, 0);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
			if (y <= level.getMinY()) y = from.getY();
			Vec3 at = new Vec3(col.getX() + 0.5, y + 0.1, col.getZ() + 0.5);
			ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, kit.get(i), 0, 0, 0);
			e.setUnlimitedLifetime();
			e.setNoPickUpDelay();
			level.addFreshEntity(e);
		}
		return kit.size();
	}

	/** Sends a body's new motion to every client (a player's only reaches them when sent to them). */
	public static void push(Entity e, Vec3 v) {
		e.setDeltaMovement(v);
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) sp.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(sp));
	}

	/** Puts a body at a place on every client (a player is moved by their own client, so they are teleported). */
	public static void place(Entity e, Vec3 at) {
		if (e instanceof ServerPlayer sp) sp.connection.teleport(at.x, at.y, at.z, sp.getYRot(), sp.getXRot());
		else {
			e.setPos(at);
			e.needsSync = true;
		}
	}
}
