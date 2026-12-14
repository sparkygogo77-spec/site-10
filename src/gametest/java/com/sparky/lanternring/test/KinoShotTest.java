package com.sparky.lanternring.test;

import com.sparky.lanternring.client.zombies.ZombieHud;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.Perk;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.ZombieGame;
import com.sparky.lanternring.zombies.kino.KinoGame;
import com.sparky.lanternring.zombies.kino.KinoPlan;
import com.sparky.lanternring.zombies.kino.KinoProp;
import java.util.ArrayList;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * 🧟 ZOMBIEFINISH: the theatre as J meets it. The real {@code /kino} command in a real world with the real keys: the round
 * begins, zombies come to a window, F buys from the box and takes the gun, the box flies off; then a walk through every room,
 * one picture each. Fails when the command does not lead into a game or the box does not give its gun by the use key.
 */
public class KinoShotTest implements FabricClientGameTest {
	private ClientGameTestContext ctx;
	private TestSingleplayerContext world;

	private void server(BiConsumer<ServerPlayer, KinoGame> what) {
		world.getServer().runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			ZombieGame g = ZombieGame.of(p);
			if (g == null || g.kino == null) throw new AssertionError("no game in the theatre");
			what.accept(p, g.kino);
		});
	}

	/** Stands at a spot of the plan, looking: yaw 180 the stage, 0 the street, 90 west, -90 east. */
	/** Nobody goes down while posing for pictures. */
	private void safe() {
		server((p, k) -> {
			k.g.killAll(0);
			k.g.gamer(p).ps.maxHp = k.g.gamer(p).ps.hp = 1e6;
		});
	}

	private void stand(double x, double y, double z, float yaw, float pitch) {
		server((p, k) -> p.teleportTo(k.level, k.o.getX() + x + 0.5, k.o.getY() + y, k.o.getZ() + z + 0.5, Set.of(), yaw, pitch, true));
	}

	private void shot(String name, double x, double y, double z, float yaw, float pitch) {
		stand(x, y, z, yaw, pitch);
		ctx.waitTicks(14);
		ctx.takeScreenshot(name);
	}

	/** In front of a box or a machine, facing it. */
	private void before(String spot, double back, float pitch) {
		server((p, k) -> {
			KinoPlan.Spot s = k.spot(spot);
			Direction f = s.face(), l = f.getCounterClockWise();
			double side = s.type().equals("box") ? 0.5 : 0;
			Vec3 at = k.world(s.at()).add(f.getStepX() * back + l.getStepX() * side, s.type().equals("gun") ? -1 : 0, f.getStepZ() * back + l.getStepZ() * side);
			p.teleportTo(k.level, at.x, at.y, at.z, Set.of(), f.getOpposite().toYRot(), pitch, true);
		});
	}

	@Override
	public void runTest(ClientGameTestContext c) {
		ctx = c;
		try (TestSingleplayerContext w = ctx.worldBuilder().create()) {
			world = w;
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(12);
				mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
				com.sparky.lanternring.client.PanelSettings.get().shown = false;
			});
			ctx.waitTicks(20);
			w.getServer().runCommand("gamemode survival @a");
			w.getServer().runCommand("clear @a");
			w.getServer().runCommand("time set 18000");
			w.getServer().runCommand("execute as @p at @s run kino");
			boolean[] in = {false};
			for (int i = 0; i < 60 && !in[0]; i++) {
				ctx.waitTicks(10);
				w.getServer().runOnServer(s -> {
					ZombieGame g = ZombieGame.of(s.getPlayerList().getPlayers().get(0));
					in[0] = g != null && g.kino != null && g.running();
				});
			}
			if (!in[0]) throw new AssertionError("/kino did not lead into a game");
			ctx.waitTicks(30);
			ctx.takeScreenshot("01_start");
			if (ctx.computeOnClient(mc -> ZombieHud.now().round()) != 1) throw new AssertionError("the zombies screen does not show round 1");

			// A window being broken into: the first zombie at its boards, seen from inside.
			Vec3[] look = new Vec3[2];
			for (int i = 0; i < 80 && look[0] == null; i++) {
				ctx.waitTicks(5);
				server((p, k) -> {
					k.g.gamer(p).ps.hp = k.g.gamer(p).ps.maxHp;
					for (Rotwalker z : k.g.zombies()) if (z.state() == Rotwalker.TEAR) {
						look[0] = z.position();
						Vec3 in2 = z.getLookAngle().multiply(1, 0, 1).normalize();
						look[1] = z.position().add(in2.scale(2.8));
					}
				});
			}
			if (look[0] == null) throw new AssertionError("no zombie came to a window in 20 s");
			for (int i = 0; i < 2; i++) {
				server((p, k) -> {
					double dx = look[0].x - look[1].x, dz = look[0].z - look[1].z;
					p.teleportTo(k.level, look[1].x, look[1].y, look[1].z, Set.of(), (float) Math.toDegrees(Math.atan2(dz, dx)) - 90, 8, true);
				});
				ctx.waitTicks(i == 0 ? 12 : 40);
				ctx.takeScreenshot(i == 0 ? "02_window_tear" : "03_window_later");
			}

			// The box, by the use key: guns flying by, the offer, the gun in hand.
			server((p, k) -> {
				k.g.killAll(0);
				p.setGameMode(GameType.ADVENTURE);
				k.g.gamer(p).points = 20000;
				k.moveBox("box_lobby");
			});
			safe();
			before("box_lobby", 2.3, 12);
			ctx.waitTicks(30);
			ctx.takeScreenshot("04_box_shut");
			ctx.getInput().pressKey(o -> o.keySwapOffhand);
			ctx.waitTicks(7);
			ctx.takeScreenshot("05_box_opens");
			ctx.waitTicks(28);
			ctx.takeScreenshot("06_box_floats");
			ctx.waitTicks(34);
			ctx.takeScreenshot("07_box_floats_late");
			ctx.waitTicks(45);
			ctx.takeScreenshot("08_box_offers");
			String[] gives = {""};
			server((p, k) -> {
				gives[0] = k.boxGives();
				if (k.boxProp().state() != KinoProp.OFFER) throw new AssertionError("F did not buy a spin: the box is in state " + k.boxProp().state());
			});
			ctx.getInput().pressKey(o -> o.keySwapOffhand);
			ctx.waitTicks(16);
			ctx.takeScreenshot("09_box_gun_in_hand");
			server((p, k) -> {
				var held = Guns.of(p.getMainHandItem());
				if (held == null || !held.id.equals(gives[0])) throw new AssertionError("the box offered " + gives[0] + ", in hand " + p.getMainHandItem());
			});
			ctx.waitTicks(20);
			// The doll, and the box flies away.
			server((p, k) -> {
				k.nextSpinLeaves = true;
				k.useNamed(p, "box_lobby");
			});
			ctx.waitTicks(KinoGame.ROLL_TICKS + 12);
			ctx.takeScreenshot("10_box_doll");
			ctx.waitTicks(50 + 42);
			ctx.takeScreenshot("11_box_flies");

			safe();
			// Power, the machines, the screen with every perk.
			server((p, k) -> {
				k.g.killAll(0);
				for (KinoPlan.Door d : k.plan.doors) if (!d.power()) k.openDoor(d);
				k.powerOn();
			});
			ctx.waitTicks(90);
			for (Perk perk : Perk.values()) {
				before("perk_" + perk.id, 2.4, 2);
				server((p, k) -> k.g.killAll(0));
				ctx.waitTicks(12);
				ctx.takeScreenshot("2" + perk.ordinal() + "_" + perk.id);
				server((p, k) -> k.useNamed(p, "perk_" + perk.id));
			}
			before("upgrade", 2.6, 2);
			ctx.waitTicks(16);
			ctx.takeScreenshot("25_forge");
			for (String s : new String[] {"wall_balcony", "wall_foyer_west", "wall_alley"}) {
				before(s, 2, 2);
				server((p, k) -> k.g.killAll(0));
				ctx.waitTicks(14);
				ctx.takeScreenshot("26_" + s);
			}
			server((p, k) -> k.useNamed(p, "turret_foyer"));
			shot("27_turret", 35, -2, -38, -135, 10);

			// The walk through every room, nobody home.
			server((p, k) -> p.setGameMode(GameType.SPECTATOR));
			ctx.getInput().pressKey(290); // F1: no screen over the rooms
			shot("30_lobby", 0, 0.3, 8, 180, -8);
			shot("31_lobby_from_balcony", 0, 5.2, -13, 0, 18);
			shot("32_lower_hall", -17, 0.5, -7, 118, 4);
			shot("33_alley", -33, 0.5, -25, 140, -4);
			shot("34_alley_south", -42, 0.5, -43, 0, -2);
			shot("35_back_room", -31, 5.2, -64, 125, 2);
			shot("36_back_stairs", -32, 5.2, -70, -80, 18);
			shot("37_upper_hall", 17, 5.2, -13, -90, 2);
			shot("38_portrait_room", 43, 5.2, -8, 128, 4);
			shot("39_foyer_landing", 37, 5.2, -31, 180, 22);
			shot("40_foyer_floor", 45, -1.8, -47, 50, -8);
			shot("41_dressing_room", 37, -1.8, -62, 60, 4);
			shot("42_dressing_corridor", 37, -1.8, -68, 90, 2);
			shot("43_stage", 15, -1.6, -63, 130, -6);
			shot("44_stage_screen", 1, -1.6, -78, 0, -12);
			shot("45_theatre_from_doors", 0, 0.5, -31, 180, -4);
			shot("46_theatre_from_stage", 2, -0.5, -57, 0, -10);
			shot("47_booth", 0, 5.2, -30, 0, 4);
			shot("48_teleport_rooms", -5, -15.8, 0, 180, 6);
			w.getServer().runCommand("time set 6000");
			shot("50_from_above", 46, 44, 18, 135, 42);
			shot("51_from_above_west", -52, 42, 0, -125, 42);
		}
	}
}
