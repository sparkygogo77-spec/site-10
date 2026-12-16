package com.sparky.lanternring.test;

import com.sparky.lanternring.doom.Doom;
import com.sparky.lanternring.doom.DoomBoss;
import com.sparky.lanternring.doom.DoomPowers;
import com.sparky.lanternring.doom.DoomSuit;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🎭 DOOMGAME: pictures of Doom in the game. The suit spreading and whole (front, third person), each power cast
 * (gauntlet cutting a ravine, twin beams side by side, the sphere, the nova), the ravine afterwards, first person with
 * the gauntlet and rune circles, and the boss telling a move.
 */
public class DoomPicturesTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode survival @a");
			for (String c : new String[] {"gamerule advance_time false", "gamerule spawn_mobs false", "gamerule advance_weather false", "gamerule send_command_feedback false",
					"gamerule announce_advancements false", "weather clear", "clear @a", "time set 6000", "kill @e[type=!player]"}) world.getServer().runCommand(c);
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);
			world.getServer().runCommand("effect give @a minecraft:resistance infinite 255 true");
			ctx.waitTicks(40);
			BlockPos[] at = new BlockPos[1];
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				var level = p.level();
				BlockPos o = p.blockPosition().offset(0, 0, 0);
				at[0] = o;
				for (int x = -14; x <= 14; x++)
					for (int z = -10; z <= 30; z++)
						for (int y = -36; y <= 10; y++)
							level.setBlock(o.offset(x, y, z), y < 0 ? (y == -1 ? Blocks.GRASS_BLOCK : y > -4 ? Blocks.DIRT : Blocks.STONE).defaultBlockState()
									: Blocks.AIR.defaultBlockState(), 2);
				p.teleportTo(level, o.getX() + 0.5, o.getY(), o.getZ() + 0.5, java.util.Set.of(), 0f, 0f, true);
				DoomSuit.wear(p);
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.getInput().lookAt(0f, 10f);
			ctx.waitTicks(8);
			shot(ctx, "doom_suit_spreading");
			ctx.waitTicks(40);
			shot(ctx, "doom_suit_front");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);
			shot(ctx, "doom_suit_back");

			BlockPos o = at[0];
			sweep(world, Vec3.atCenterOf(o.offset(0, -1, 5)), 0.3); // the aim walks away from him, so the cut is a ravine
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.getInput().lookAt(20f, 15f);
			ctx.waitTicks(30);
			shot(ctx, "doom_gauntlet_beam");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(20);
			shot(ctx, "doom_gauntlet_first_person");
			stop(world);
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().lookAt(0f, 38f);
			ctx.waitTicks(5);
			shot(ctx, "doom_ravine");

			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().lookAt(0f, 25f);
			cast(ctx, world, DoomPowers.Power.TWIN, Vec3.atCenterOf(o.offset(5, -1, 12)));
			ctx.waitTicks(30);
			shot(ctx, "doom_twin_beams");
			stop(world);

			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.getInput().lookAt(0f, 0f);
			cast(ctx, world, DoomPowers.Power.SPHERE, Vec3.atCenterOf(o.offset(-6, 0, 16)));
			ctx.waitTicks(28);
			shot(ctx, "doom_sphere_charging");
			world.getServer().runOnServer(server -> DoomPowers.release(server.getPlayerList().getPlayers().get(0)));
			ctx.waitTicks(10);
			shot(ctx, "doom_sphere_thrown");

			cast(ctx, world, DoomPowers.Power.NOVA, null);
			ctx.waitTicks(36);
			shot(ctx, "doom_nova_gathering");
			world.getServer().runOnServer(server -> DoomPowers.release(server.getPlayerList().getPlayers().get(0)));
			ctx.waitTicks(4);
			shot(ctx, "doom_nova");

			// J, 16 Dec: he flies on foot thrusters, upright, and casts while he hovers.
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				p.teleportTo(p.level(), o.getX() + 8.5, o.getY() + 3, o.getZ() + 2.5, java.util.Set.of(), 0f, 10f, true);
				p.getAbilities().flying = true;
				p.onUpdateAbilities();
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.getInput().lookAt(0f, -12f);
			ctx.waitTicks(20);
			shot(ctx, "doom_thrusters");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().lookAt(0f, 30f);
			sweep(world, Vec3.atCenterOf(o.offset(8, -1, 8)), 0.2);
			ctx.waitTicks(30);
			shot(ctx, "doom_hover_cast");
			stop(world);

			// The looks J rates (A-F): his reference legs, his reference gauntlets, both, and three whole steel skins.
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				p.getAbilities().flying = false;
				p.onUpdateAbilities();
				p.teleportTo(p.level(), o.getX() - 8.5, o.getY(), o.getZ() - 6.5, java.util.Set.of(), 0f, 10f, true);
			});
			for (int n = 1; n <= 6; n++) {
				int look = n;
				ctx.runOnClient(mc -> com.sparky.lanternring.doom.DoomTuning.STYLE.set(look));
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
				ctx.getInput().lookAt(0f, 10f);
				ctx.waitTicks(6);
				shot(ctx, "doom_look_" + "ABCDEF".charAt(n - 1) + "_front");
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(4);
				shot(ctx, "doom_look_" + "ABCDEF".charAt(n - 1) + "_back");
			}
			ctx.runOnClient(mc -> com.sparky.lanternring.doom.DoomTuning.STYLE.set(0));

			// The boss, telling a move.
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				DoomBoss b = Doom.spawnBoss(p.level(), Vec3.atBottomCenterOf(o.offset(-4, 0, 8)));
				b.setYRot(180f);
				b.setYHeadRot(180f);
				b.setYBodyRot(180f);
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().lookAt(-20f, 5f);
			ctx.waitTicks(60);
			shot(ctx, "doom_boss");
			ctx.waitTicks(40);
			shot(ctx, "doom_boss_later");
		}
	}

	private static void cast(ClientGameTestContext ctx, TestSingleplayerContext world, DoomPowers.Power power, Vec3 aim) {
		world.getServer().runOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			DoomPowers.begin(p, power, true, aim == null ? null : () -> aim);
		});
	}

	/** Clears chat and toasts so the picture shows the game, then takes it. */
	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> {
			com.sparky.lanternring.client.PanelSettings.get().shown = false;
			mc.gui.hud.getChat().clearMessages(false);
			mc.gui.toastManager().clear();
		});
		ctx.waitTick();
		ctx.takeScreenshot(name);
	}

	/** Casts the gauntlet with an aim that walks forward each tick, the way a player drags the beam. */
	private static void sweep(TestSingleplayerContext world, Vec3 from, double perTick) {
		world.getServer().runOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			long start = p.level().getGameTime();
			DoomPowers.begin(p, DoomPowers.Power.GAUNTLET, true, () -> from.add(0, 0, Math.min(16, (p.level().getGameTime() - start) * perTick)));
		});
	}

	private static void stop(TestSingleplayerContext world) {
		world.getServer().runOnServer(server -> DoomPowers.stop(server.getPlayerList().getPlayers().get(0)));
	}
}
