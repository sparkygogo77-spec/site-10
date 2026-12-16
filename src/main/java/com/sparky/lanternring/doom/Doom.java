package com.sparky.lanternring.doom;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.Vec3;

/**
 * 🎭 DOOMGAME (J, 16 Dec: "i want doom done"): Doom in the game. The mask (DoomMaskItem) spreads the suit (DoomSuit);
 * in the suit Shift and the use button fire his powers (DoomPowers), whose beams cut ravines (DoomCut); Doom himself is
 * a three-phase boss (DoomBoss). Every number is DoomTuning's, held by the server (DoomNet).
 * <p>
 * Commands: /doom (the numbers), /doom set &lt;key&gt; &lt;value&gt;, /doom reset, /doom mask, /doom boss.
 */
public final class Doom {
	public static final Item MASK;
	public static final EntityType<DoomBoss> BOSS;

	static {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id("doom_mask"));
		MASK = Registry.register(BuiltInRegistries.ITEM, key,
				new DoomMaskItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()
						// An equipment asset with no layers: the suit layer draws him, never the flat item on his head.
						.component(net.minecraft.core.component.DataComponents.EQUIPPABLE, net.minecraft.world.item.equipment.Equippable.builder(EquipmentSlot.HEAD)
								.setAsset(ResourceKey.create(net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID, LanternRing.id("doom_mask")))
								.setEquipSound(net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_NETHERITE).build())
						.setId(key)));
		ResourceKey<EntityType<?>> bossKey = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id("doom_boss"));
		BOSS = Registry.register(BuiltInRegistries.ENTITY_TYPE, bossKey,
				EntityType.Builder.<DoomBoss>of(DoomBoss::new, MobCategory.MONSTER).sized(0.7f, 2.1f).eyeHeight(1.85f).fireImmune()
						.clientTrackingRange(16).build(bossKey));
	}

	private Doom() {
	}

	public static void init() {
		DoomTuning.load();
		FabricDefaultAttributeRegistry.register(BOSS, DoomBoss.createAttributes());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> out.accept(MASK));
		DoomNet.register();
		DoomSuit.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			DoomSuit.tick(server);
			DoomPowers.tick(server);
			DoomCut.tick(server);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> DoomPowers.stop(handler.player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			DoomPowers.clear();
			DoomCut.clear();
			DoomSuit.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> command(dispatcher));
	}

	private static void command(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("doom")
				.executes(c -> {
					StringBuilder b = new StringBuilder("Doom settings:");
					for (DoomTuning.Num n : DoomTuning.all()) b.append("\n ").append(n.key).append(" = ").append(DoomTuning.format(n.get()))
							.append(n.isDefault() ? "" : " (default " + DoomTuning.format(n.def) + ")");
					c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
					return 1;
				})
				.then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("key", StringArgumentType.word())
								.suggests((c, s) -> {
									for (DoomTuning.Num n : DoomTuning.all()) s.suggest(n.key);
									return s.buildFuture();
								})
								.then(Commands.argument("value", DoubleArgumentType.doubleArg()).executes(c -> {
									DoomTuning.Num n = DoomTuning.byKey(StringArgumentType.getString(c, "key"));
									if (n == null) {
										c.getSource().sendFailure(Component.literal("No Doom setting by that name"));
										return 0;
									}
									n.set(DoubleArgumentType.getDouble(c, "value"));
									DoomTuning.save();
									DoomNet.sendTuningAll(c.getSource().getServer());
									c.getSource().sendSuccess(() -> Component.literal(n.key + " = " + DoomTuning.format(n.get())), true);
									return 1;
								}))))
				.then(Commands.literal("reset").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					DoomTuning.resetAll();
					DoomTuning.save();
					DoomNet.sendTuningAll(c.getSource().getServer());
					c.getSource().sendSuccess(() -> Component.literal("Doom settings back to their defaults"), true);
					return 1;
				}))
				.then(Commands.literal("mask").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					ItemStack mask = new ItemStack(MASK);
					if (!p.getInventory().add(mask)) p.spawnAtLocation(p.level(), mask);
					return 1;
				}))
				.then(Commands.literal("boss").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
					ServerLevel level = c.getSource().getLevel();
					Vec3 at = c.getSource().getPosition();
					Vec3 look = c.getSource().getRotation() == null ? new Vec3(0, 0, 1) : Vec3.directionFromRotation(0, c.getSource().getRotation().y);
					spawnBoss(level, at.add(look.scale(14)));
					return 1;
				})));
	}

	/** Doom, at full health for the players near; the bar shows to everyone in the arena. */
	public static DoomBoss spawnBoss(ServerLevel level, Vec3 at) {
		DoomBoss b = BOSS.create(level, EntitySpawnReason.COMMAND);
		if (b == null) return null;
		b.snapTo(at.x, at.y, at.z, 180f, 0f);
		int n = 0;
		double r = DoomTuning.BOSS_ARENA.get();
		for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.distanceToSqr(at) < r * r) n++;
		b.scale(Math.max(1, n));
		b.setHealth(b.getMaxHealth());
		level.addFreshEntity(b);
		return b;
	}
}
