package com.sparky.lanternring.test;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.LabSettings;
import com.sparky.lanternring.client.PowerFeels;
import com.sparky.lanternring.client.PowerLabScreen;
import com.sparky.lanternring.corps.CorpsMobs;
import com.sparky.lanternring.corps.CorpsVillager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 💚 RINGLAB: pictures of the remade ring lab. The Ring Powers lab open over the world with the Shield's three feels
 * playing beside it; then every power's three feels side by side (F1 left, F2 middle, F3 right) at the moment each is
 * building and at its peak; the ring charge grooves filling; and a Blue villager wearing the ring on its finger.
 * RINGLAB_ONLY=blast,dome plays just those powers.
 */
public class RingLabTest implements FabricClientGameTest {
	private ClientGameTestContext ctx;
	private TestSingleplayerContext world;
	private Vec3 home;

	@Override
	public void runTest(ClientGameTestContext c) {
		ctx = c;
		try (TestSingleplayerContext w = ctx.worldBuilder().create()) {
			world = w;
			for (String cmd : java.util.List.of("gamemode creative @a", "gamerule doDaylightCycle false", "gamerule advance_time false",
					"gamerule doMobSpawning false", "gamerule spawn_mobs false", "time set 13500")) world.getServer().runCommand(cmd);
			ctx.waitTicks(40);
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				BlockPos b = p.blockPosition().above(4);
				for (BlockPos pos : BlockPos.betweenClosed(b.offset(-40, -3, -40), b.offset(40, 24, 40))) {
					p.level().setBlock(pos, pos.getY() < b.getY() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
				}
				home = Vec3.atBottomCenterOf(b);
				p.teleportTo(home.x, home.y, home.z);
				p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModRegistry.POWER_RING));
			});
			ctx.runOnClient(mc -> {
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			ctx.getInput().lookAt(0f, 8f);
			ctx.waitTicks(30);

			// The lab itself, with the Shield's three feels playing beside it.
			ctx.runOnClient(mc -> {
				LabSettings.get().feels.put("shield", LabSettings.PowerFeel.F1);
				PowerLabScreen.open(mc);
			});
			ctx.waitTicks(4);
			ctx.runOnClient(mc -> PowerFeels.preview("power:shield", true));
			ctx.waitTicks(10);
			ctx.takeScreenshot("ringlab_lab_open");
			ctx.runOnClient(mc -> mc.setScreenAndShow(null));
			ctx.waitTicks(30);

			String only = System.getenv().getOrDefault("RINGLAB_ONLY", "");
			for (PowerFeels.Power power : PowerFeels.Power.values()) {
				if (!only.isEmpty() && !java.util.Arrays.asList(only.split(",")).contains(power.key)) continue;
				float pitch = switch (power) {
					case DOME, HAMMER, WALL, BLACK_HOLE, PORTAL -> 4f;
					case DRILL, SAW -> 18f;
					default -> 2f;
				};
				ctx.getInput().lookAt(0f, pitch);
				ctx.waitTicks(3);
				ctx.runOnClient(mc -> PowerFeels.preview("power:" + power.key, true));
				int a = Math.max(3, power.ticks / 4);
				int b = Math.max(a + 2, power.ticks * 3 / 5);
				ctx.waitTicks(a);
				ctx.takeScreenshot("ringlab_" + power.key + "_a");
				ctx.waitTicks(b - a);
				ctx.takeScreenshot("ringlab_" + power.key + "_b");
				ctx.waitTicks(power.ticks + 10);
			}

			// The ring charge, drawn big in the air: half way, then full.
			if (only.isEmpty() || only.contains("charge")) {
				ctx.getInput().lookAt(0f, 0f);
				ctx.runOnClient(mc -> PowerFeels.preview("power:charge", false));
				ctx.waitTicks(28);
				ctx.takeScreenshot("ringlab_charge_half");
				ctx.waitTicks(28);
				ctx.takeScreenshot("ringlab_charge_full");
				ctx.waitTicks(20);
			}

			// A Blue villager with its ring on the finger (FINGER, as the player's).
			if (only.isEmpty() || only.contains("villager")) {
				world.getServer().runOnServer(server -> {
					ServerPlayer p = server.getPlayerList().getPlayers().get(0);
					CorpsVillager cv = CorpsMobs.CORPS_VILLAGER.create(p.level(), EntitySpawnReason.MOB_SUMMONED);
					cv.setCorps(Corps.BLUE);
					cv.snapTo(home.x, home.y, home.z + 4, 180f, 0f);
					cv.setNoAi(true);
					p.level().addFreshEntity(cv);
					cv.suitUp(p.level());
					cv.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModRegistry.POWER_RING));
					p.teleportTo(home.x - 2.6, home.y, home.z + 1.4);
				});
				ctx.getInput().lookAt(-47f, 14f);
				ctx.waitTicks(30);
				ctx.takeScreenshot("ringlab_villager_ring");
			}
		}
	}
}
