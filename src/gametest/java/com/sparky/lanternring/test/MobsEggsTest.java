package com.sparky.lanternring.test;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;

/**
 * MODMOBS2: every Lantern Ring entity type can be made with /summon (the command, not a spawn egg), and every
 * Lantern Ring mob has a spawn egg that shows in the creative Spawn Eggs tab.
 */
public class MobsEggsTest implements FabricClientGameTest {
	private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("gamerule doMobSpawning false");
			ctx.waitTicks(40);
			BlockPos[] origin = new BlockPos[1];
			world.getServer().runOnServer(server -> origin[0] = player(server).blockPosition());
			BlockPos o = origin[0];
			world.getServer().runCommand("fill " + (o.getX() - 60) + " " + (o.getY() - 1) + " " + (o.getZ() - 60) + " " + (o.getX() + 60) + " " + (o.getY() - 1) + " " + (o.getZ() + 60) + " grass_block");

			// 1. /summon for every Lantern Ring entity type.
			List<String> missing = new ArrayList<>();
			List<String> ids = new ArrayList<>();
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
				if (!id.getNamespace().equals("lanternring") || !type.canSummon()) continue;
				ids.add(id.toString());
			}
			for (String id : ids) {
				world.getServer().runCommand("kill @e[type=!player]");
				world.getServer().runCommand("summon " + id + " " + (o.getX() + 0.5) + " " + o.getY() + " " + (o.getZ() + 6.5));
				boolean found = world.getServer().computeOnServer(server -> {
					var level = player(server).level();
					EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(id));
					return !level.getEntities(type, new AABB(o).inflate(40), e -> true).isEmpty();
				});
				System.out.println("[mobs] summon " + id + " -> " + (found ? "ok" : "MISSING"));
				if (!found) missing.add(id);
			}
			if (!missing.isEmpty()) throw new AssertionError("/summon made no entity for: " + missing);

			// 1b. The mammoth lives on: still there and ticking after three seconds, a survival player near it or not.
			world.getServer().runCommand("kill @e[type=!player]");
			world.getServer().runCommand("summon lanternring:mammoth " + (o.getX() + 0.5) + " " + o.getY() + " " + (o.getZ() + 14.5));
			ctx.waitTicks(60);
			int[] alive = new int[2];
			world.getServer().runOnServer(server -> {
				var level = player(server).level();
				for (var m : level.getEntities(com.sparky.lanternring.mob.ModMobs.MAMMOTH, new AABB(o).inflate(60), e -> true)) {
					alive[0]++;
					if (m.isAlive() && m.tickCount > 40) alive[1]++;
				}
			});
			System.out.println("[mobs] mammoth after 60 ticks: found " + alive[0] + ", alive and ticking " + alive[1]);
			if (alive[1] != 1) throw new AssertionError("the summoned mammoth did not stay alive and ticking: " + alive[0] + "/" + alive[1]);

			// 2. An egg for every Mob type of ours, in the Spawn Eggs tab.
			world.getServer().runCommand("kill @e[type=!player]");
			List<String> noEgg = new ArrayList<>();
			List<String> notInTab = new ArrayList<>();
			ctx.runOnClient(mc -> {
				var screen = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), false);
				mc.setScreenAndShow(screen);
				try {
					var select = screen.getClass().getDeclaredMethod("selectTab", CreativeModeTab.class);
					select.setAccessible(true);
					select.invoke(screen, BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(CreativeModeTabs.SPAWN_EGGS));
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
				try {
					// Scroll the grid to its end, where the modded eggs sit after the vanilla ones.
					var f = screen.getClass().getDeclaredField("scrollOffs");
					f.setAccessible(true);
					f.setFloat(screen, 1f);
					screen.getMenu().scrollTo(1f);
				} catch (ReflectiveOperationException e) {
					System.out.println("[mobs] could not scroll the tab: " + e);
				}
				CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(CreativeModeTabs.SPAWN_EGGS);
				List<Item> shown = new ArrayList<>();
				tab.getDisplayItems().forEach(s -> shown.add(s.getItem()));
				for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
					Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
					if (!id.getNamespace().equals("lanternring") || !type.canSummon()) continue;
					Item egg = null;
					Identifier eggId = Identifier.fromNamespaceAndPath("lanternring", id.getPath() + "_spawn_egg");
					if (BuiltInRegistries.ITEM.containsKey(eggId)) egg = BuiltInRegistries.ITEM.getValue(eggId);
					if (egg == null) {
						// corps eggs use the type's short name (corps_villager -> corps_villager_spawn_egg): same rule; others by hand.
						noEgg.add(id.toString());
					} else if (!shown.contains(egg)) {
						notInTab.add(id.toString());
					}
				}
				System.out.println("[mobs] spawn egg tab shows " + shown.size() + " items; no egg: " + noEgg + "; egg not in tab: " + notInTab);
			});
			ctx.waitTicks(10);
			ctx.takeScreenshot("mobs_spawn_egg_tab");
			ctx.runOnClient(mc -> mc.setScreenAndShow(null));
			if (!noEgg.isEmpty()) throw new AssertionError("no spawn egg for: " + noEgg);
			if (!notInTab.isEmpty()) throw new AssertionError("spawn egg not in the creative Spawn Eggs tab: " + notInTab);
		}
	}
}
