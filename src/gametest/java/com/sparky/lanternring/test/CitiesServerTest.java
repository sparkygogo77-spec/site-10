package com.sparky.lanternring.test;

import com.sparky.lanternring.cities.Builds;
import com.sparky.lanternring.cities.Cathedral;
import com.sparky.lanternring.cities.CityLife;
import com.sparky.lanternring.cities.CityPlan;
import com.sparky.lanternring.cities.Plot;
import com.sparky.lanternring.cities.Plot.Pen;
import com.sparky.lanternring.cities.Smithies;
import com.sparky.lanternring.corps.CorpsMobs;
import com.sparky.lanternring.corps.CorpsVillager;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;

/** CITIES: every block the designs name is real, every building can be used, no cathedral is like another, no skill is stated. */
public class CitiesServerTest {
	@GameTest
	public void everyDesignIsMadeOfRealBlocks(GameTestHelper h) {
		Plot p = new Plot();
		int at = 0;
		for (Builds.Look k : List.of(Builds.DARK, Builds.COLD, Builds.HOT)) {
			for (int i = 0; i < 3; i++) Smithies.build(new Pen(p, new Random(i), at += 20, 0, 0, i), k, i);
			String[] jobs = {"", "farmer", "fisherman", "shepherd", "fletcher", "librarian", "cartographer", "cleric", "butcher", "leatherworker", "mason"};
			for (int i = 0; i < jobs.length; i++) Builds.house(new Pen(p, new Random(i), i * 20, 0, at + 60, i), k, 7 + i % 4, 9, i % 4, jobs[i]);
			for (int i = 0; i < Builds.GOODS.length; i++) Builds.stall(new Pen(p, new Random(i), i * 12, 0, -40 - at, i), k, i % 3, Builds.GOODS[i][0], Builds.GOODS[i][1]);
			Builds.hall(new Pen(p, new Random(1), 0, 0, -90 - at, 0), k);
			Builds.well(new Pen(p, new Random(1), 40, 0, -90 - at, 0), k);
		}
		Plot c = new Plot();
		for (int i = 0; i < 4; i++) Cathedral.build(new Pen(c, new Random(i), i * 60, 0, 0, i), i, i % 3, List.of("blue", "cyan", "purple", "blue").get(i), i % 2 == 0);
		for (int i = 0; i < 3; i++) c.blocks.putAll(new CityPlan(20 + i, i, i != 1, List.of(Builds.DARK, Builds.COLD, Builds.HOT).get(i)).plot.blocks);
		p.join();
		c.join();
		var blocks = h.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
		Set<String> all = new HashSet<>(p.blocks.values()), bad = new TreeSet<>();
		all.addAll(c.blocks.values());
		for (String s : all) {
			try {
				BlockStateParser.parseForBlock(blocks, s, false);
			} catch (Exception e) {
				bad.add(s);
			}
		}
		h.assertTrue(bad.isEmpty(), all.size() + " states, not real: " + bad);
		h.succeed();
	}

	/** CITIES2: every rank on every kind of land: real blocks, no step over one block in the ground, towers and bridges as the rank says. */
	@GameTest
	public void everyRankOnEveryLand(GameTestHelper h) {
		var blocks = h.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
		StringBuilder bad = new StringBuilder();
		Set<String> states = new HashSet<>();
		for (int land = 0; land < 3; land++) for (int rank = 0; rank < 4; rank++) {
			int[] lift = new int[CityPlan.GRID * CityPlan.GRID];
			for (int i = 0; i < CityPlan.GRID; i++) for (int j = 0; j < CityPlan.GRID; j++) {
				double x = -64 + i * 8, z = -64 + j * 8;
				lift[i * CityPlan.GRID + j] = (int) Math.round(land == 0 ? 0 : land == 1 ? (x * 0.6 - z) * 0.16 : Math.abs(z) * 0.22 - 3);
			}
			int plan = (land + rank) % 3;
			CityPlan c = new CityPlan(30 + rank, plan, rank >= 2, Builds.DARK, rank, lift);
			states.addAll(c.plot.blocks.values());
			for (int x = -CityPlan.R; x < CityPlan.R; x++) for (int z = -CityPlan.R; z < CityPlan.R; z++) {
				if (Math.abs(c.level(x + 1, z) - c.level(x, z)) > 1 || Math.abs(c.level(x, z + 1) - c.level(x, z)) > 1) {
					bad.append(" land ").append(land).append(" rank ").append(rank).append(" steps at ").append(x).append(',').append(z);
					break;
				}
			}
			if (rank == 3 && c.towers < 8) bad.append(" rank 3 has ").append(c.towers).append(" towers");
			if (rank == 2 && c.towers < 4) bad.append(" rank 2 has ").append(c.towers).append(" towers");
			if (rank < 2 && c.towers > 0) bad.append(" rank ").append(rank).append(" has towers");
			if (rank == 0 && c.bridges > 0) bad.append(" rank 0 has bridges");
			if (rank == 3 && c.bridges < 3) bad.append(" rank 3 on land ").append(land).append(" has only ").append(c.bridges).append(" bridges");
			if (land > 0 && rank == 1) {
				int lo = 99, hi = -99;
				for (int x = -60; x <= 60; x += 4) for (int z = -60; z <= 60; z += 4) {
					lo = Math.min(lo, c.level(x, z));
					hi = Math.max(hi, c.level(x, z));
				}
				if (hi - lo < 6) bad.append(" land ").append(land).append(" is flattened: ").append(lo).append("..").append(hi);
			}
		}
		Set<String> unreal = new TreeSet<>();
		for (String s : states) {
			try {
				BlockStateParser.parseForBlock(blocks, s, false);
			} catch (Exception e) {
				unreal.add(s);
			}
		}
		if (!unreal.isEmpty()) bad.append(" not real: ").append(unreal);
		h.assertTrue(bad.isEmpty(), "Cities:" + bad);
		h.succeed();
	}

	@GameTest
	public void everyBuildingCanBeUsed(GameTestHelper h) {
		StringBuilder bad = new StringBuilder();
		for (int i = 0; i < 3; i++) for (int turn = 0; turn < 4; turn++) {
			Plot p = new Plot();
			Smithies.build(new Pen(p, new Random(i), 100, 0, 100, turn), Builds.DARK, i);
			p.join();
			Set<String> kinds = new HashSet<>();
			for (Plot.Spot s : p.spots) {
				kinds.add(s.kind());
				String head = p.at(s.x(), s.y() + 1, s.z());
				if (!s.kind().equals("bed") && head != null && !head.endsWith("air")) bad.append(" smithy ").append(i).append(" turn ").append(turn).append(": ").append(s).append(" has ").append(head);
			}
			if (!kinds.containsAll(List.of("bed", "work", "counter", "customer"))) bad.append(" smithy ").append(i).append(" only ").append(kinds);
		}
		h.assertTrue(bad.isEmpty(), "Not usable:" + bad);
		h.succeed();
	}

	@GameTest
	public void noTwoCathedralsAlike(GameTestHelper h) {
		Set<Object> seen = new HashSet<>();
		for (int i = 0; i < 4; i++) {
			Plot p = new Plot();
			Cathedral.build(new Pen(p, new Random(5), 0, 0, 0, 0), i, i % 3, "blue", true);
			seen.add(p.blocks.hashCode());
		}
		h.assertTrue(seen.size() == 4, "only " + seen.size() + " different cathedrals");
		h.succeed();
	}

	/** The only tell is the goods: an ordinary smith's blade is worn and plain, a great one's is not, and he sells held light. No name or note says why. */
	@GameTest
	public void skillShowsOnlyInTheGoods(GameTestHelper h) {
		StringBuilder bad = new StringBuilder();
		for (String trade : List.of("smith", "wizard", "butcher", "farmer", "librarian", "mason", "fletcher", "shepherd", "leatherworker", "cartographer", "fisherman")) {
			int was = -1;
			for (int s = 0; s < 4; s++) {
				var o = CityLife.goods(h.getLevel(), trade, s, 5);
				int worth = 0;
				for (var x : o) {
					worth += x.getCostA().getCount();
					if (x.getResult().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || x.getResult().has(net.minecraft.core.component.DataComponents.LORE) && !x.getResult().get(net.minecraft.core.component.DataComponents.LORE).lines().isEmpty()) bad.append(' ').append(trade).append(s).append(" says something on ").append(x.getResult());
				}
				if (o.isEmpty() || worth < was) bad.append(' ').append(trade).append(s).append(" sells ").append(worth).append(" after ").append(was);
				was = worth;
			}
		}
		var poor = CityLife.goods(h.getLevel(), "smith", 0, 5);
		var great = CityLife.goods(h.getLevel(), "smith", 3, 5);
		if (poor.stream().noneMatch(x -> x.getResult().isDamaged())) bad.append(" the ordinary smith's tools are new");
		if (great.stream().anyMatch(x -> x.getResult().isDamaged()) || great.size() < 6) bad.append(" the great smith sells ").append(great.size());
		h.assertTrue(bad.isEmpty(), "Goods:" + bad);
		h.succeed();
	}

	/** All five carriages answer to the same bones in the same order, so the one renderer drives them all. */
	@GameTest
	public void carriagesShareTheirBones(GameTestHelper h) throws Exception {
		Set<String> orders = new HashSet<>();
		for (String k : List.of("mail", "wagon", "dray", "omnibus", "cabin")) {
			try (var in = CityLife.class.getResourceAsStream("/assets/lanternring/cuberig/city_" + k + ".json")) {
				StringBuilder b = new StringBuilder();
				com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonArray("bones").forEach(x -> b.append(x.getAsJsonObject().get("n").getAsString()).append(' '));
				orders.add(b.toString());
			}
		}
		h.assertTrue(orders.size() == 1, "bones differ: " + orders);
		h.succeed();
	}

	@GameTest
	public void skillIsNeverStated(GameTestHelper h) {
		CorpsVillager blue = CorpsMobs.CORPS_VILLAGER.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		var plain = EntityTypes.VILLAGER.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		h.assertTrue(!blue.showProgressBar() && !plain.showProgressBar(), "a villager's trade screen still shows his level");
		h.succeed();
	}
}
