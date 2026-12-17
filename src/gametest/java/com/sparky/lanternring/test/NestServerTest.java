package com.sparky.lanternring.test;

import com.sparky.lanternring.nest.BroodQueen;
import com.sparky.lanternring.nest.EggSac;
import com.sparky.lanternring.nest.Nest;
import com.sparky.lanternring.nest.NestCommand;
import com.sparky.lanternring.nest.NestFights;
import com.sparky.lanternring.nest.NestPlan;
import com.sparky.lanternring.nest.NestSettings;
import com.sparky.lanternring.nest.SilkCocoon;
import com.sparky.lanternring.nest.Venom;
import com.sparky.lanternring.nest.WebWrap;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * 🕷 SPIDERNEST with two players on one server: a nest builds whole with its Queen, sacs and cocoons; the Queen's web holds a
 * player until a friend cuts them out; the egg chambers burned together clear the brood, one left late hatches; a cocoon
 * cut open frees its villager; the Queen's health grows with the second player and she runs every move; venom coats a blade.
 */
public class NestServerTest {
	private static int far = 0;

	/** A nest far from the test's own plot, each test its own (they run side by side). */
	private static NestPlan nest(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos at = h.absolutePos(BlockPos.ZERO).offset(3000 + 400 * (far++ % 6), -20, 3000);
		for (int cx = (at.getX() - 60) >> 4; cx <= (at.getX() + 60) >> 4; cx++) for (int cz = (at.getZ() - 60) >> 4; cz <= (at.getZ() + 60) >> 4; cz++) level.setChunkForced(cx, cz, true);
		// Solid rock to carve, so the hollow is the nest's own.
		for (int x = -52; x <= 18; x++) for (int z = -34; z <= 34; z++) for (int y = -3; y <= 22; y++) level.setBlock(at.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
		return NestCommand.build(level, at, 0, 20261216L + far, 20, false);
	}

	private static void stand(ServerPlayer p, BlockPos at) {
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
	}

	@GameTest(maxTicks = 200)
	public void nestBuildsWhole(GameTestHelper h) {
		NestSettings.reset();
		NestPlan p = nest(h);
		ServerLevel level = h.getLevel();
		AABB all = AABB.of(p.box());
		h.assertTrue(level.getEntitiesOfClass(BroodQueen.class, all).size() == 1, "the nest has no Queen, or more than one");
		List<EggSac> sacs = level.getEntitiesOfClass(EggSac.class, all);
		h.assertTrue(sacs.size() == 6 && sacs.stream().filter(s -> s.chamber() == 0).count() == 3, "sacs: " + sacs.size() + ", three a chamber wanted");
		h.assertTrue(level.getEntitiesOfClass(SilkCocoon.class, all).size() == 3, "cocoons: three alcoves, one each");
		h.assertTrue(level.getBlockState(p.hall().above(2)).isAir() || level.getBlockState(p.hall().above(2)).is(Blocks.COBWEB), "the hall is not hollow");
		h.assertTrue(level.getBlockState(p.shaftFoot()).is(Blocks.COBWEB), "no web drift at the foot of the shaft to break the fall");
		h.assertTrue(p.chamber(0).distManhattan(p.chamber(1)) >= 40, "the chambers are close enough for one player to burn both");
		h.assertTrue(!p.wayBack().isEmpty(), "no way back to close");
		h.succeed();
	}

	@GameTest(maxTicks = 300)
	public void webbedPlayerNeedsAFriend(GameTestHelper h) {
		NestSettings.reset();
		ServerLevel level = h.getLevel();
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		stand(a, h.absolutePos(new BlockPos(1, 1, 1)));
		stand(b, h.absolutePos(new BlockPos(2, 1, 1)));
		WebWrap w = WebWrap.wrap(level, a);
		h.assertTrue(WebWrap.webbed(a) && !WebWrap.webbed(b), "the web caught the wrong player");
		h.assertTrue(a.getAttributeValue(Attributes.MOVEMENT_SPEED) <= 1e-6, "a webbed player can still walk");
		w.cutBy(a);
		h.assertTrue(WebWrap.webbed(a), "struggling once tore the web off alone");
		for (int i = 0; i < NestSettings.CUT.i(); i++) w.cutBy(b);
		h.runAfterDelay(2, () -> {
			h.assertTrue(!WebWrap.webbed(a), "the friend's cuts did not free them");
			h.assertTrue(a.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.05, "freed but still cannot walk");
			// Alone it gives in the end: the setting's seconds.
			NestSettings.WEBBED.set(1);
			WebWrap.wrap(level, b);
			h.runAfterDelay(30, () -> {
				h.assertTrue(!WebWrap.webbed(b), "alone, the web never let go");
				NestSettings.reset();
				h.succeed();
			});
		});
	}

	@GameTest(maxTicks = 600)
	public void chambersBurnTogetherOrHatch(GameTestHelper h) {
		NestSettings.reset();
		NestPlan p = nest(h);
		ServerLevel level = h.getLevel();
		AABB all = AABB.of(p.box());
		List<EggSac> sacs = level.getEntitiesOfClass(EggSac.class, all);
		EggSac left = sacs.stream().filter(s -> s.chamber() == 0).findFirst().orElseThrow(), right = sacs.stream().filter(s -> s.chamber() == 1).findFirst().orElseThrow();
		// Both players light one chamber each, a second apart: the brood is cleared.
		left.ignite();
		h.runAfterDelay(20, () -> {
			right.ignite();
			h.assertTrue(NestFights.cleared(p.origin.asLong()), "both chambers lit a second apart did not clear the brood");
			h.assertTrue(level.getEntitiesOfClass(EggSac.class, all).stream().allMatch(s -> s.state() == EggSac.BURNING), "a sac did not catch from its chamber");
			// A second nest: one player alone lights one chamber and the other hatches once the window runs out.
			NestPlan q = nest(h);
			AABB all2 = AABB.of(q.box());
			level.getEntitiesOfClass(EggSac.class, all2).stream().filter(s -> s.chamber() == 0).findFirst().orElseThrow().ignite();
			boolean[] hatched = new boolean[1];
			h.succeedWhen(() -> {
				if (level.getEntitiesOfClass(EggSac.class, all2).stream().anyMatch(s -> s.chamber() == 1 && s.state() == EggSac.HATCHING)) hatched[0] = true;
				h.assertTrue(hatched[0], "the chamber left too late did not hatch");
				h.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.monster.spider.CaveSpider.class, all2).size() >= NestSettings.SAC_HATCH.i(), "no spiderlings came out");
			});
		});
	}

	@GameTest(maxTicks = 200)
	public void cocoonCutFreesVillager(GameTestHelper h) {
		NestSettings.reset();
		ServerLevel level = h.getLevel();
		ServerPlayer a = h.makeMockServerPlayerInLevel();
		SilkCocoon c = Nest.COCOON.create(level, EntitySpawnReason.MOB_SUMMONED);
		BlockPos at = h.absolutePos(new BlockPos(2, 1, 2));
		c.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		level.addFreshEntity(c);
		for (int i = 0; i < NestSettings.COCOON_CUTS.i(); i++) c.cut(a);
		h.succeedWhen(() -> h.assertTrue(c.freed() != null && c.freed().isAlive(), "cut open, the cocoon let no villager out"));
	}

	@GameTest(maxTicks = 900)
	public void queenScalesAndRunsEveryMove(GameTestHelper h) {
		NestSettings.reset();
		NestPlan p = nest(h);
		ServerLevel level = h.getLevel();
		BroodQueen q = level.getEntitiesOfClass(BroodQueen.class, AABB.of(p.box())).get(0);
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		a.getAbilities().instabuild = false;
		b.getAbilities().instabuild = false;
		stand(a, p.hall().offset(-6, 0, 2));
		stand(b, p.hall().offset(-6, 0, -2));
		float one = (float) NestSettings.HEALTH.get();
		q.setTarget(a);
		int[] seen = new int[8];
		boolean[] moved = new boolean[1];
		h.onEachTick(() -> {
			if (q.isAlive()) seen[q.state()]++;
			a.setHealth(a.getMaxHealth());
			b.setHealth(b.getMaxHealth());
			if (WebWrap.webbed(a)) WebWrap.of(a).cutBy(b);
			if (WebWrap.webbed(b)) WebWrap.of(b).cutBy(a);
			if (q.isAlive() && q.getTarget() == null) q.setTarget(a);
		});
		h.runAfterDelay(25, () -> {
			h.assertTrue(q.fighters() == 2 && q.getMaxHealth() > one * 1.3f, "her health did not grow for the second player: " + q.getMaxHealth());
			// Phase 1 moves: a web spit.
			q.ready();
			q.force(BroodQueen.REAR, BroodQueen.WEB);
			h.runAfterDelay(60, () -> {
				// Phase 2: acid and the brood.
				q.setHealth(q.getMaxHealth() * 0.5f);
				q.ready();
				q.force(BroodQueen.SHRIEK, 0);
				h.runAfterDelay(45, () -> {
					q.ready();
					q.force(BroodQueen.REAR, BroodQueen.ACID);
					h.runAfterDelay(60, () -> {
						// Phase 3: up to the roof and the drop.
						q.setHealth(q.getMaxHealth() * 0.2f);
						q.ready();
						q.force(BroodQueen.HANG, 0);
						h.runAfterDelay(260, () -> {
							for (int s : new int[] {BroodQueen.REAR, BroodQueen.SPIT, BroodQueen.SHRIEK, BroodQueen.HANG, BroodQueen.DROP, BroodQueen.STUNNED})
								h.assertTrue(seen[s] > 0, "she never went into state " + s + " (seen " + java.util.Arrays.toString(seen) + ")");
							h.assertTrue(q.phase() == 3, "at a fifth of her health she is not in phase 3");
							q.discard();
							h.succeed();
						});
					});
				});
			});
		});
	}

	@GameTest(maxTicks = 40)
	public void venomCoatsABlade(GameTestHelper h) {
		NestSettings.reset();
		ServerLevel level = h.getLevel();
		ServerPlayer a = h.makeMockServerPlayerInLevel();
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		Venom.coat(sword);
		h.assertTrue(Venom.hits(sword) == NestSettings.VENOM_HITS.i(), "the coat has the wrong number of hits");
		a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
		Villager v = EntityTypes.VILLAGER.create(level, EntitySpawnReason.MOB_SUMMONED);
		BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
		v.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		level.addFreshEntity(v);
		h.runAfterDelay(3, () -> {
			double bonus = sword.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY)
					.compute(Attributes.ATTACK_DAMAGE, 0, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
			h.assertTrue(bonus >= 5 + NestSettings.VENOM_DAMAGE.get() - 0.01, "the coat adds no damage: " + bonus);
			v.hurtServer(level, level.damageSources().playerAttack(a), 2);
			h.assertTrue(v.hasEffect(MobEffects.POISON), "a coated blade's hit did not poison");
			h.assertTrue(Venom.hits(a.getMainHandItem()) == NestSettings.VENOM_HITS.i() - 1, "the hit did not use the venom");
			v.discard();
			h.succeed();
		});
	}
}
