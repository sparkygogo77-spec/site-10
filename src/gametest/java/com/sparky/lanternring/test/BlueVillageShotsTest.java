package com.sparky.lanternring.test;

import com.sparky.lanternring.Corps;
import com.sparky.lanternring.carriage.Carriages;
import com.sparky.lanternring.carriage.HopeCarriage;
import com.sparky.lanternring.corps.CorpsMobs;
import com.sparky.lanternring.corps.CorpsVillager;
import com.sparky.lanternring.corps.VillagerMoves;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** BLUEVILLAGE pictures: the jobs side by side, at work, the carriage on its road, boarding, and the player driving. */
public class BlueVillageShotsTest implements FabricClientGameTest {
	private static CorpsVillager spawn(ServerLevel level, Vec3 at, float yaw, String job, boolean ai) {
		CorpsVillager v = CorpsMobs.CORPS_VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
		v.setCorps(Corps.BLUE);
		if (job.equals("coachman")) v.becomeCoachman(BlockPos.containing(at));
		else if (!job.isEmpty()) {
			var jobs = level.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION);
			v.setVillagerData(v.getVillagerData().withProfession(jobs.getOrThrow(ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.withDefaultNamespace(job)))).withLevel(3));
		}
		v.setCustomName(null);
		v.snapTo(at.x, at.y, at.z, yaw, 0f);
		v.setYHeadRot(yaw);
		v.setYBodyRot(yaw);
		v.yBodyRotO = v.yHeadRotO = yaw;
		v.setNoAi(!ai);
		level.addFreshEntity(v);
		return v;
	}

	private static void look(ServerPlayer p, Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		p.teleportTo(p.level(), from.x, from.y - 1.62, from.z, java.util.Set.of(), yaw, pitch, true);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("gamerule advance_time false");
			world.getServer().runCommand("gamerule spawn_mobs false");
			world.getServer().runCommand("gamerule send_command_feedback false");
			world.getServer().runCommand("time set 3000");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.gui.hud.toggle());
			BlockPos[] b = new BlockPos[1];
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				ServerLevel level = p.level();
				BlockPos o = b[0] = p.blockPosition().atY(140);
				for (int x = -12; x <= 64; x++) {
					for (int z = -22; z <= 26; z++) {
						int road = x < 22 ? 0 : x > 34 ? 12 : x - 22;
						int hill = x > 46 ? Math.min(3, (x - 46) / 3) : 0;
						BlockState top = Math.abs(z - road) <= 2 ? ((x * 7 + z * 13) % 5 == 0 ? Blocks.GRAVEL : Blocks.DIRT_PATH).defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
						for (int y = -3; y < hill; y++) level.setBlock(o.offset(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
						level.setBlock(o.offset(x, hill - 1, z), top, 2);
					}
				}
				// A few houses' worth of village: lamps and a bell by the road.
				for (int x = 2; x < 44; x += 10) {
					int road = x < 22 ? 0 : x > 34 ? 12 : x - 22;
					level.setBlock(o.offset(x, 0, road - 4), Blocks.OAK_FENCE.defaultBlockState(), 2);
					level.setBlock(o.offset(x, 1, road - 4), Blocks.OAK_FENCE.defaultBlockState(), 2);
					level.setBlock(o.offset(x, 2, road - 4), com.sparky.lanternring.city.CityBlocks.HOPE_LAMP.defaultBlockState(), 2);
				}
				int i = 0;
				for (String job : VillagerMoves.JOBS) {
					spawn(level, Vec3.atBottomCenterOf(o).add(i % 7 * 1.7 - 5.1, 0, -12 - (i / 7) * 2.4), 0, job, false);
					i++;
				}
				look(p, Vec3.atBottomCenterOf(o).add(0, 2.9, -7.6), Vec3.atBottomCenterOf(o).add(0, 1.1, -13));
			});
			ctx.waitTicks(30);
			ctx.takeScreenshot("jobs_front");
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				for (CorpsVillager v : p.level().getEntitiesOfClass(CorpsVillager.class, p.getBoundingBox().inflate(40))) {
					v.setYRot(180);
					v.setYBodyRot(180);
					v.setYHeadRot(180);
				}
			});
			ctx.waitTicks(20);
			ctx.takeScreenshot("jobs_back");
			world.getServer().runCommand("time set 18000");
			ctx.waitTicks(20);
			ctx.takeScreenshot("jobs_night");
			world.getServer().runCommand("time set 3000");

			// At work: each one shown its trade.
			for (List<String> row : List.of(List.of("farmer", "fisherman", "librarian", "cartographer", "cleric"), List.of("weaponsmith", "butcher", "shepherd", "fletcher", "mason"))) {
				world.getServer().runOnServer(server -> {
					ServerPlayer p = server.getPlayerList().getPlayers().get(0);
					p.level().getEntitiesOfClass(CorpsVillager.class, p.getBoundingBox().inflate(60)).forEach(v -> v.discard());
					int i = 0;
					for (String job : row) spawn(p.level(), Vec3.atBottomCenterOf(b[0]).add(i++ * 1.9 - 3.8, 0, -12), 20, job, false).show(VillagerMoves.Act.WORK);
					look(p, Vec3.atBottomCenterOf(b[0]).add(0, 2, -8.2), Vec3.atBottomCenterOf(b[0]).add(0, 1.1, -12));
				});
				ctx.waitTicks(21);
				ctx.takeScreenshot("work_" + row.get(0) + "_a");
				ctx.waitTicks(9);
				ctx.takeScreenshot("work_" + row.get(0) + "_b");
			}
			// With people: wave, trade, talk, cheer; then swim, fall and sleep are states of the body.
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				p.level().getEntitiesOfClass(CorpsVillager.class, p.getBoundingBox().inflate(60)).forEach(v -> v.discard());
				int i = 0;
				for (VillagerMoves.Act act : List.of(VillagerMoves.Act.WAVE, VillagerMoves.Act.TALK, VillagerMoves.Act.TRADE, VillagerMoves.Act.CHEER, VillagerMoves.Act.NONE)) {
					spawn(p.level(), Vec3.atBottomCenterOf(b[0]).add(i * 1.9 - 3.8, 0, -12), 10, List.of("coachman", "farmer", "librarian", "armorer", "").get(i), false).show(act);
					i++;
				}
			});
			ctx.waitTicks(16);
			ctx.takeScreenshot("people");

			// The carriage, standing: two passengers get in.
			HopeCarriage[] c = new HopeCarriage[1];
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				p.level().getEntitiesOfClass(CorpsVillager.class, p.getBoundingBox().inflate(60)).forEach(v -> v.discard());
				c[0] = Carriages.place(p.level(), Vec3.atBottomCenterOf(b[0]).add(-4, 0, 0), -90, true);
				look(p, Vec3.atBottomCenterOf(b[0]).add(0, 3.6, 7), Vec3.atBottomCenterOf(b[0]).add(-2.5, 1.6, 0));
			});
			ctx.waitTicks(30);
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				Vec3 at = c[0].position().add(0, 0, 2.6);
				spawn(p.level(), at, 180, "cartographer", true).startRiding(c[0], true, true);
				spawn(p.level(), at.add(0.5, 0, 0.5), 180, "farmer", true).startRiding(c[0], true, true);
			});
			ctx.waitTicks(7);
			ctx.takeScreenshot("carriage_board");
			ctx.waitTicks(25);
			ctx.takeScreenshot("carriage_stand");

			// Off down the road, round the bend and up the hill.
			world.getServer().runOnServer(server -> c[0].route().sendTo(b[0].offset(60, 3, 12)));
			String[] names = {"carriage_road_side", "carriage_road_front", "carriage_road_bend", "carriage_road_behind", "carriage_road_hill"};
			int[] waits = {45, 40, 55, 45, 95};
			Vec3[] from = {new Vec3(1, 1.6, 6.4), new Vec3(8, 1.6, 3.4), new Vec3(6, 4, -4.4), new Vec3(-7, 3, 3), new Vec3(3, 1.8, 6.4)};
			for (int i = 0; i < names.length; i++) {
				ctx.waitTicks(waits[i]);
				int k = i;
				world.getServer().runOnServer(server -> {
					Vec3 at = c[0].position().add(1.5, 1.6, 0);
					look(server.getPlayerList().getPlayers().get(0), at.add(from[k]).add(1, 0, 0), at.add(1, 0, 0));
				});
				ctx.waitTicks(3);
				ctx.takeScreenshot(names[i]);
			}
			double[] went = new double[2];
			world.getServer().runOnServer(server -> went[0] = c[0].getX() - b[0].getX());
			if (went[0] < 30) throw new AssertionError("the carriage only got " + went[0] + " blocks down the road");

			// A carriage of your own: you on the box, reins in hand, first person and third.
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				c[0].getPassengers().forEach(e -> e.discard());
				c[0].horse().discard();
				c[0].discard();
				c[0] = Carriages.place(p.level(), Vec3.atBottomCenterOf(b[0]).add(-4, 0, 0), -90, false);
				look(p, Vec3.atBottomCenterOf(b[0]).add(-2, 1.62, 2.4), Vec3.atBottomCenterOf(b[0]).add(-2, 1.6, 0));
			});
			ctx.waitTicks(10);
			world.getServer().runOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().get(0);
				c[0].seat(p, HopeCarriage.DRIVER);
				went[0] = c[0].getX();
			});
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> {
				mc.player.setYRot(-90);
				mc.player.setXRot(8);
			});
			ctx.getInput().holdKey(o -> o.keyUp);
			ctx.waitTicks(50);
			ctx.takeScreenshot("drive_first_person");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(10);
			ctx.takeScreenshot("drive_third_person");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			world.getServer().runOnServer(server -> went[1] = c[0].getX() - went[0]);
			ctx.getInput().holdKey(o -> o.keyLeft);
			ctx.waitTicks(30);
			float[] turned = new float[1];
			world.getServer().runOnServer(server -> turned[0] = net.minecraft.util.Mth.wrapDegrees(c[0].getYRot() + 90));
			ctx.getInput().releaseKey(o -> o.keyLeft);
			ctx.getInput().releaseKey(o -> o.keyUp);
			if (went[1] < 6) throw new AssertionError("holding W moved the carriage " + went[1] + " blocks in 3 seconds");
			if (turned[0] > -15) throw new AssertionError("holding A turned it " + turned[0] + " degrees");
		}
	}
}
