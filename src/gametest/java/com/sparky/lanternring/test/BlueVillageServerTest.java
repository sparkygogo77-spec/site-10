package com.sparky.lanternring.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sparky.lanternring.Corps;
import com.sparky.lanternring.carriage.CarriageMaths;
import com.sparky.lanternring.carriage.Carriages;
import com.sparky.lanternring.carriage.HopeCarriage;
import com.sparky.lanternring.carriage.RoadPlan;
import com.sparky.lanternring.corps.CorpsMobs;
import com.sparky.lanternring.corps.CorpsVillager;
import com.sparky.lanternring.corps.VillagerMoves;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** BLUEVILLAGE: every job has clothes, a move and something to sell; the carriage trails its horse, finds the road, and goes. */
public class BlueVillageServerTest {
	private static JsonObject rig(String name) throws Exception {
		try (var in = VillagerMoves.class.getResourceAsStream("/assets/lanternring/cuberig/" + name + ".json")) {
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	/** Each state the villager, horse and carriage can be in has its clip, and each job its boxes. */
	@GameTest
	public void everyStateHasItsMove(GameTestHelper h) throws Exception {
		List<String> missing = new ArrayList<>();
		JsonObject v = rig("bluevillager"), clips = v.getAsJsonObject("clips");
		for (String c : List.of("idle", "idle_ring", "idle_stretch", "walk", "run", "talk", "trade", "wave", "cheer", "sit", "sit_wave", "board", "drive", "drive_fast",
				"drive_start", "drive_stop", "swim", "fall", "sleep", "hurt", "death")) if (!clips.has(c)) missing.add(c);
		Set<String> groups = new HashSet<>();
		v.getAsJsonArray("quads").forEach(q -> groups.add(q.getAsJsonArray().get(1).getAsString()));
		for (String job : VillagerMoves.JOBS) {
			if (!groups.contains(job)) missing.add("clothes of " + job);
			String work = VillagerMoves.workClip(job);
			if (!clips.has(work)) missing.add(work);
			else if (!job.equals("coachman") && !clips.getAsJsonObject(work).get("prop").getAsBoolean()) missing.add("tool in " + work);
		}
		JsonObject horse = rig("carriage_horse").getAsJsonObject("clips");
		for (String c : List.of("stand", "graze", "neigh", "walk", "trot", "canter", "pull", "halt", "swim", "hurt", "death")) if (!horse.has(c)) missing.add("horse " + c);
		h.assertTrue(missing.isEmpty(), "Missing: " + missing);
		h.succeed();
	}

	/** Every job sells something of its own at level 1 and one thing more at level 3; the coachman sells a carriage. */
	@GameTest
	public void everyJobTrades(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		var jobs = level.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION);
		List<String> bad = new ArrayList<>();
		for (ResourceKey<VillagerProfession> key : List.of(VillagerProfession.FARMER, VillagerProfession.FISHERMAN, VillagerProfession.SHEPHERD, VillagerProfession.FLETCHER,
				VillagerProfession.LIBRARIAN, VillagerProfession.CARTOGRAPHER, VillagerProfession.CLERIC, VillagerProfession.ARMORER, VillagerProfession.WEAPONSMITH,
				VillagerProfession.TOOLSMITH, VillagerProfession.BUTCHER, VillagerProfession.LEATHERWORKER, VillagerProfession.MASON)) {
			CorpsVillager v = CorpsMobs.CORPS_VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
			v.setCorps(Corps.BLUE);
			v.setVillagerData(v.getVillagerData().withProfession(jobs.getOrThrow(key)).withLevel(1));
			if (VillagerMoves.outfit(v).isEmpty()) bad.add("no clothes: " + key);
			int before = v.getOffers().size();
			v.addJobTrades();
			int first = v.getOffers().size();
			v.setVillagerData(v.getVillagerData().withLevel(3));
			v.addJobTrades();
			int third = v.getOffers().size();
			v.addJobTrades();
			if (first != before + 1 || third != first + 1 || v.getOffers().size() != third) bad.add(key.identifier().getPath() + " " + before + "/" + first + "/" + third);
			v.discard();
		}
		CorpsVillager c = CorpsMobs.CORPS_VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
		c.setCorps(Corps.BLUE);
		c.becomeCoachman(h.absolutePos(BlockPos.ZERO));
		c.addJobTrades();
		if (c.getOffers().stream().noneMatch(o -> o.getResult().is(Carriages.CARRIAGE_ITEM) && o.getBaseCostA().is(Items.EMERALD))) bad.add("the coachman has no carriage to sell");
		c.discard();
		h.assertTrue(bad.isEmpty(), "Trades: " + bad);
		h.succeed();
	}

	/** Round a tight bend the axles keep their distance and the rear wheels roll, never slide. */
	@GameTest
	public void axlesTrail(GameTestHelper h) {
		Vec3 horse = new Vec3(0, 0, 0), front = CarriageMaths.frontAxle(horse, 0), rear = front.add(0, 0, -CarriageMaths.BASE);
		float yaw = 0, speed = 0;
		double worstLength = 0, worstSlide = 0;
		for (int t = 0; t < 400; t++) {
			speed = CarriageMaths.ease(speed, CarriageMaths.TROT);
			yaw += t > 100 && t < 160 ? Math.min(1.5f, CarriageMaths.turnRate(speed)) : 0;
			horse = horse.add(CarriageMaths.forward(yaw).scale(speed));
			Vec3 f = CarriageMaths.frontAxle(horse, yaw), r = CarriageMaths.rearAxle(f, rear), step = r.subtract(rear);
			worstLength = Math.max(worstLength, Math.abs(f.distanceTo(r) - CarriageMaths.BASE));
			Vec3 along = f.subtract(r).normalize();
			worstSlide = Math.max(worstSlide, Math.abs(step.dot(new Vec3(-along.z, 0, along.x))));
			front = f;
			rear = r;
		}
		float end = CarriageMaths.yawOf(front.subtract(rear));
		h.assertTrue(worstLength < 1e-6, "the axles moved apart by " + worstLength);
		h.assertTrue(worstSlide < 0.02, "the rear wheels slid " + worstSlide + " blocks in a tick");
		h.assertTrue(Math.abs(Mth.wrapDegrees(end - yaw)) < 1, "after the bend it points " + end + ", the horse " + yaw);
		h.succeed();
	}

	/** A walled lane with a dog-leg: the plan stays three wide of the walls, and the carriage drives to its end on its own. */
	@GameTest(maxTicks = 700)
	public void drivesTheRoad(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = h.absolutePos(new BlockPos(0, 90, 0));
		for (int cx = -1; cx <= 4; cx++) for (int cz = -1; cz <= 2; cz++) level.setChunkForced((o.getX() >> 4) + cx, (o.getZ() >> 4) + cz, true);
		// A grass field with a gravel road: along x, then a bend, then along x again.
		for (int x = -8; x <= 48; x++) {
			for (int z = -8; z <= 20; z++) {
				int road = x < 20 ? 0 : x > 30 ? 10 : x - 20;
				boolean on = Math.abs(z - road) <= 2;
				level.setBlockAndUpdate(o.offset(x, -1, z), on ? Blocks.GRAVEL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(o.offset(x, -2, z), Blocks.STONE.defaultBlockState());
			}
		}
		Vec3 start = Vec3.atBottomCenterOf(o), end = Vec3.atBottomCenterOf(o.offset(42, 0, 10));
		List<Vec3> way = RoadPlan.plan(level, start.add(3, 0, 0), end);
		long on = way.stream().filter(p -> RoadPlan.isRoad(level.getBlockState(BlockPos.containing(p).below()))).count();
		h.assertTrue(!way.isEmpty() && way.getLast().distanceTo(end) < 2, "the plan stops at " + (way.isEmpty() ? "nothing" : way.getLast().subtract(start)));
		h.assertTrue(on >= way.size() * 0.95, "only " + on + " of " + way.size() + " steps are on the road");
		HopeCarriage c = Carriages.place(level, start, -90, true);
		double[] worst = {0};
		h.runAfterDelay(5, () -> {
			h.assertTrue(c.horse() != null, "no horse in the shafts");
			h.assertTrue(c.sitter(HopeCarriage.DRIVER) instanceof CorpsVillager v && v.isCoachman(), "no coachman on the box");
			c.route().sendTo(BlockPos.containing(end));
		});
		h.onEachTick(() -> {
			if (c.horse() == null) return;
			double far = c.position().distanceTo(c.horse().position());
			worst[0] = Math.max(worst[0], Math.abs(far - (CarriageMaths.FRONT + CarriageMaths.HITCH)));
		});
		h.succeedWhen(() -> {
			h.assertTrue(c.route().stops() > 0, "still on the road at " + c.position().subtract(start) + ", " + c.speed() + " a tick");
			h.assertTrue(c.horse().position().distanceTo(end) < 9, "stopped short, at " + c.position().subtract(start));
			h.assertTrue(worst[0] < 1.2, "horse and carriage came " + worst[0] + " apart");
			c.getPassengers().forEach(e -> e.discard());
			c.horse().discard();
			c.discard();
		});
	}
}
