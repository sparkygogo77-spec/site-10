package com.sparky.lanternring.test;

import com.sparky.lanternring.cities.Builds;
import com.sparky.lanternring.cities.Cathedral;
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

	@GameTest
	public void skillIsNeverStated(GameTestHelper h) {
		CorpsVillager blue = CorpsMobs.CORPS_VILLAGER.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		var plain = EntityTypes.VILLAGER.create(h.getLevel(), EntitySpawnReason.MOB_SUMMONED);
		h.assertTrue(!blue.showProgressBar() && !plain.showProgressBar(), "a villager's trade screen still shows his level");
		h.succeed();
	}
}
