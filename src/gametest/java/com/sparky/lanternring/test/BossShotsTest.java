package com.sparky.lanternring.test;

import com.sparky.lanternring.boss.BossFight;
import com.sparky.lanternring.boss.BossPlan;
import com.sparky.lanternring.boss.Bosses;
import com.sparky.lanternring.player.Downed;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * ⚔ BOSSCOOP2: a picture of each boss's every tell, half-way through its wind-up (the pose, the light, the coloured
 * glow and marks, the lines under its bar), then the downed player crawling with his bleed above the hotbar. Named
 * boss_&lt;boss&gt;_&lt;move&gt;.png and boss_downed.png in the client game test's screenshots folder.
 */
public class BossShotsTest implements FabricClientGameTest {
	private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			var s = world.getServer();
			s.runCommand("gamerule doMobSpawning false");
			s.runCommand("gamerule doDaylightCycle false");
			s.runCommand("gamerule doWeatherCycle false");
			s.runCommand("weather clear");
			s.runCommand("time set 6000");
			s.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			BlockPos[] origin = new BlockPos[1];
			s.runOnServer(server -> origin[0] = player(server).blockPosition());
			BlockPos o = origin[0];
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.options.renderDistance().set(16);
				mc.options.broadcastOptions();
			});
			int n = 0;
			for (BossPlan plan : Bosses.PLANS) {
				if (System.getenv("LR_BOSS") != null && !System.getenv("LR_BOSS").equals(plan.key())) continue;
				int cx = o.getX() + 500 * ++n, cz = o.getZ(), fy = o.getY();
				int r = (int) Math.min(70, plan.radius() + 6);
				s.runCommand("forceload add " + (cx - r) + " " + (cz - r) + " " + (cx + r) + " " + (cz + r));
				for (int x0 = cx - r; x0 <= cx + r; x0 += 48) {
					int x1 = Math.min(cx + r, x0 + 47);
					s.runCommand("fill " + x0 + " " + (fy - 1) + " " + (cz - r) + " " + x1 + " " + (fy - 1) + " " + (cz + r) + " grass_block");
					for (int y = fy; y < fy + 30; y++) s.runCommand("fill " + x0 + " " + y + " " + (cz - r) + " " + x1 + " " + y + " " + (cz + r) + " air");
				}
				ctx.waitTicks(20);
				boolean big = plan.key().equals("cthulhu");
				double back = big ? 60 : plan.key().equals("dragon") ? 16 : 9;
				double up = plan.key().equals("dragon") ? 5 : 0;
				LivingEntity[] boss = new LivingEntity[1];
				s.runOnServer(server -> {
					ServerPlayer p = player(server);
					ServerLevel level = (ServerLevel) p.level();
					p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20 * 600, 4));
					p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20 * 600, 4));
					p.teleportTo(cx + 0.5, fy, cz + 0.5 + back);
					boss[0] = Bosses.make(level, plan);
					boss[0].snapTo(cx + 0.5, fy + up, cz + 0.5, 0, 0);
					level.addFreshEntity(boss[0]);
					Bosses.drive(boss[0], level);
				});
				ctx.waitTicks(40);
				for (BossPlan.Move m : plan.moves()) {
					s.runOnServer(server -> {
						ServerPlayer p = player(server);
						ServerLevel level = (ServerLevel) p.level();
						BossFight f = Bosses.fight(boss[0]);
						if (f == null) return;
						if (f.grabbed != null) f.release(level, p, false);
						// hold it still, facing the camera, for the picture
						boss[0].teleportTo(cx + 0.5, fy + up, cz + 0.5);
						boss[0].setYRot(0);
						boss[0].setYBodyRot(0);
						boss[0].setYHeadRot(0);
						if (boss[0] instanceof Mob mob) mob.getNavigation().stop();
						p.teleportTo(cx + 0.5, fy, cz + 0.5 + back);
						f.stagger = 0;
						f.start(level, m);
					});
					ctx.getInput().lookAt(180f, big ? -25f : up > 0 ? -18f : -8f);
					ctx.waitTicks(Math.max(4, m.windup() / 2));
					ctx.takeScreenshot(TestScreenshotOptions.of("boss_" + plan.key() + "_" + m.id()).withSize(960, 540));
					ctx.waitTicks(m.windup() / 2 + 10);
				}
				// the last boss's arena is where the downed picture is taken
				if (n == Bosses.PLANS.size() || System.getenv("LR_BOSS") != null) {
					s.runOnServer(server -> {
						ServerPlayer p = player(server);
						BossFight f = Bosses.fight(boss[0]);
						if (f != null && f.grabbed != null) f.release((ServerLevel) p.level(), p, false);
						p.teleportTo(cx + 0.5, fy, cz + 0.5 + back);
						Downed.down(p);
					});
					ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
					ctx.waitTicks(30);
					ctx.takeScreenshot(TestScreenshotOptions.of("boss_downed").withSize(960, 540));
					ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
					s.runOnServer(server -> Downed.lift(player(server), null));
				}
				s.runOnServer(server -> boss[0].discard());
				ctx.waitTicks(20);
				s.runCommand("forceload remove " + (cx - r) + " " + (cz - r) + " " + (cx + r) + " " + (cz + r));
			}
		}
	}
}
