package com.sparky.lanternring.test;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.client.gunbench.BenchClient;
import com.sparky.lanternring.client.gunbench.ViewModel;
import com.sparky.lanternring.client.wound.ShotFx;
import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGun;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 🔍 VIEWMODEL: every gun in first person at each place (centre, right corner, low) and aimed; the View settings saved and read
 * back; the gun's own field of view kept when the world's is Quake Pro; the look-over (I) played and heard; the magnum keeping
 * its cases on a shot and dropping them on a reload. Pictures go to the run's screenshots as viewmodel_*.
 */
public class ViewModelTest implements FabricClientGameTest {
	private static BlockPos o;

	private static ServerPlayer me(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of("viewmodel_" + name));
	}

	private static void hold(TestSingleplayerContext world, String gun) {
		world.getServer().runOnServer(s -> {
			ServerPlayer p = me(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack(gun));
			Vec3 from = Vec3.atBottomCenterOf(o).add(0, 0, 3);
			p.teleportTo(p.level(), from.x, from.y, from.z, Set.of(), 180, 4, true);
		});
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError("VIEWMODEL " + what);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		Path was = ViewModel.file;
		ViewModel.file = Path.of("config", "lanternring-viewmodel-test.json");
		ViewModel.forget();
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var server = world.getServer();
			for (String c : List.of("gamemode survival @a", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "time set 6000",
					"weather clear", "effect give @a resistance infinite 10 true"))
				server.runCommand(c);
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerLevel level = me(s).level();
				o = me(s).blockPosition().atY(150);
				for (int x = -8; x <= 8; x++) for (int z = -24; z <= 8; z++) {
					level.setBlock(o.offset(x, -1, z), (x + z & 1) == 0 ? Blocks.STONE.defaultBlockState() : Blocks.ANDESITE.defaultBlockState(), 2);
					for (int y = 0; y < 6; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
				}
				for (int x = -4; x <= 4; x++) for (int y = 0; y < 4; y++) level.setBlock(o.offset(x, y, -12), Blocks.OAK_PLANKS.defaultBlockState(), 2);
			});
			ctx.runOnClient(mc -> com.sparky.lanternring.client.PanelSettings.get().shown = false);

			// 1. The View settings: set, saved, forgotten, read back from the file.
			ctx.runOnClient(mc -> {
				ViewModel.Settings s = ViewModel.get("deagle");
				s.size = 1.35f;
				s.hand = 0.6f;
				s.fov = 85;
				s.place = "low";
				ViewModel.save();
				ViewModel.forget();
				ViewModel.Settings back = ViewModel.get("deagle");
				check(back.size == 1.35f && back.hand == 0.6f && back.fov == 85 && back.place.equals("low"),
						"settings did not come back from the file: " + back.size + " " + back.hand + " " + back.fov + " " + back.place);
				check(ViewModel.get("an94").place.equals("right") && ViewModel.get("an94").hand == ViewModel.DEFAULT_HAND, "another gun took the deagle's settings");
				ViewModel.reset("deagle");
				ViewModel.forget();
				check(ViewModel.get("deagle").same(new ViewModel.Settings()), "reset did not save the defaults");
			});

			// 2. The gun's own field of view: the world at Quake Pro (110) does not change it.
			hold(world, "five_seven");
			ctx.runOnClient(mc -> mc.options.fov().set(110));
			ctx.waitTicks(10);
			float[] fov = new float[2];
			ctx.runOnClient(mc -> fov[0] = ViewModel.drawnFov);
			ctx.runOnClient(mc -> {
				ViewModel.get("five_seven").fov = 50;
				ViewModel.save();
			});
			ctx.waitTicks(4);
			ctx.runOnClient(mc -> fov[1] = ViewModel.drawnFov);
			check(Math.abs(fov[0] - 70) < 0.5f, "with the world at 110 the gun was drawn at " + fov[0] + ", not its own 70");
			check(Math.abs(fov[1] - 50) < 0.5f, "the gun's own field of view 50 was drawn at " + fov[1]);
			shot(ctx, "fov50_world110");
			ctx.runOnClient(mc -> ViewModel.reset("five_seven"));

			// 3. Every gun at every place, and aimed.
			List<String> guns = new ArrayList<>();
			for (GunSpec g : Guns.all()) guns.add(g.id);
			for (String gun : guns) {
				hold(world, gun);
				ctx.waitTicks(12);
				for (String place : ViewModel.places()) {
					ctx.runOnClient(mc -> ViewModel.get(gun).place = place);
					ctx.waitTicks(8);
					shot(ctx, gun + "_" + place);
				}
				ctx.runOnClient(mc -> ViewModel.get(gun).place = "right");
				ctx.getInput().holdKey(o -> o.keyUse);
				ctx.waitTicks(20);
				shot(ctx, gun + "_aim");
				ctx.getInput().releaseKey(o -> o.keyUse);
				ctx.waitTicks(8);
			}

			// 4. The sliders change what is drawn: a big gun in a small hand, a small gun in a big hand.
			hold(world, "deagle");
			ctx.runOnClient(mc -> {
				ViewModel.Settings s = ViewModel.get("deagle");
				s.size = 1.6f;
				s.hand = 0.5f;
			});
			ctx.waitTicks(8);
			shot(ctx, "deagle_big_gun_small_hand");
			ctx.runOnClient(mc -> {
				ViewModel.Settings s = ViewModel.get("deagle");
				s.size = 0.7f;
				s.hand = 1.2f;
			});
			ctx.waitTicks(8);
			shot(ctx, "deagle_small_gun_big_hand");
			ctx.runOnClient(mc -> ViewModel.reset("deagle"));

			// 5. The look-over: I starts it on the server, the gun turns, it is heard.
			for (String gun : List.of("deagle", "an94")) {
				hold(world, gun);
				ctx.waitTicks(12);
				int heard0 = ShotFx.inspectSounds;
				ctx.runOnClient(BenchClient::inspect);
				ctx.waitTicks(16);
				AtomicReference<GunAnim> anim = new AtomicReference<>();
				ctx.runOnClient(mc -> anim.set(mc.player.getMainHandItem().getOrDefault(ModComponents.GUN_ANIM, GunAnim.NONE)));
				check(anim.get().clip() == GunAnim.INSPECT, gun + " look-over did not start (clip " + anim.get().clip() + ")");
				shot(ctx, gun + "_inspect_side");
				ctx.waitTicks(20);
				shot(ctx, gun + "_inspect_over");
				ctx.waitTicks(40);
				check(ShotFx.inspectSounds - heard0 >= 4, gun + " look-over was heard " + (ShotFx.inspectSounds - heard0) + " times, not 5");
			}

			// 6. The magnum: no case flies on a shot; they fall out on the reload.
			hold(world, "magnum");
			ctx.waitTicks(12);
			int thrown0 = ShotFx.thrown, dropped0 = ShotFx.dropped;
			ctx.getInput().pressKey(o -> o.keyAttack);
			ctx.waitTicks(12);
			AtomicInteger rounds = new AtomicInteger();
			server.runOnServer(s -> rounds.set(me(s).getMainHandItem().getOrDefault(ModComponents.ROUNDS, -1)));
			check(rounds.get() >= 0 && rounds.get() < 6, "the magnum did not fire (" + rounds.get() + " rounds)");
			check(ShotFx.thrown == thrown0, "the magnum threw a case on the shot");
			server.runOnServer(s -> ZombieGun.reloadHeld(me(s)));
			ctx.waitTicks(16);
			shot(ctx, "magnum_cases_fall");
			ctx.waitTicks(30);
			check(ShotFx.dropped - dropped0 == 6 - rounds.get(), "the magnum dropped " + (ShotFx.dropped - dropped0) + " cases on the reload, not its " + (6 - rounds.get()) + " spent");
			ctx.waitTicks(20);
			shot(ctx, "magnum_cases_on_floor");
			ctx.runOnClient(mc -> mc.options.fov().set(70));
		} finally {
			ViewModel.file = was;
			ViewModel.forget();
		}
	}
}
