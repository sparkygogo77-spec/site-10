package com.sparky.lanternring.test;

import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.BodyTable;
import com.sparky.lanternring.wound.Creatures;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

/** 🧲 MODMERGE: the moon's five creatures have bodies of their own, measured from their models, with the limbs each one has. */
public class MoonWoundsTest {
	private static void has(GameTestHelper h, String id, int... limbs) {
		BodyTable t = BodyTable.of("lanternring:" + id, false);
		if (t == null) throw h.assertionException(Component.literal(id + " has no body"));
		Set<Integer> got = new TreeSet<>();
		t.pieces.forEach(p -> got.add(p.limb()));
		for (int l : limbs) if (!got.contains(l)) throw h.assertionException(Component.literal(id + " has no limb " + l + ", only " + got));
	}

	@GameTest
	public void moonCreaturesHaveBodies(GameTestHelper h) {
		has(h, "dust_hopper", BodyMap.HEAD, BodyMap.BODY, BodyMap.LEG_L, BodyMap.LEG_R, BodyMap.ARM_L, BodyMap.ARM_R, BodyMap.TAIL);
		has(h, "shellback", BodyMap.HEAD, BodyMap.JAW, BodyMap.SHELL, BodyMap.LEG_L, BodyMap.LEG_R, BodyMap.ARM_L, BodyMap.ARM_R);
		has(h, "rille_stalker", BodyMap.HEAD, BodyMap.JAW, BodyMap.SHELL, BodyMap.LEG_L, BodyMap.LEG_R, BodyMap.ARM_L, BodyMap.ARM_R, BodyMap.TAIL);
		has(h, "moon_sentinel", BodyMap.HEAD, BodyMap.BODY, BodyMap.LEG_L, BodyMap.LEG_R, BodyMap.ARM_L, BodyMap.ARM_R);
		has(h, "tube_borer", BodyMap.HEAD, BodyMap.JAW);
		if (Creatures.of("lanternring:moon_sentinel").stuff() != Creatures.Stuff.STONE) throw h.assertionException(Component.literal("the sentinel is not stone"));
		h.succeed();
	}
}
