package com.sparky.lanternring.test;

import com.sparky.lanternring.ModComponents;
import com.sparky.lanternring.zombies.GunAnim;
import com.sparky.lanternring.zombies.Guns;
import com.sparky.lanternring.zombies.ZombieGun;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

/**
 * 🔍 VIEWMODEL with two players on one server: the look-over (I) and the magnum's reload are the server's, on the gun's own
 * clip, so every client near sees the gun turn, hears it and sees the cases fall; one player's look-over never moves the
 * other's gun, and a busy gun is not looked over.
 */
public class ViewModelServerTest {
	private static GunAnim anim(ServerPlayer p) {
		return p.getMainHandItem().getOrDefault(ModComponents.GUN_ANIM, GunAnim.NONE);
	}

	@GameTest(maxTicks = 40)
	public void viewInspectIsPerPlayer(GameTestHelper h) {
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("deagle"));
		b.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("an94"));
		ZombieGun.input(a, ZombieGun.INSPECT);
		h.assertTrue(anim(a).clip() == GunAnim.INSPECT && anim(a).ticks() > 0, "player one's look-over did not start: " + anim(a));
		h.assertTrue(anim(b).clip() != GunAnim.INSPECT, "player one's look-over moved player two's gun");
		ZombieGun.input(b, ZombieGun.INSPECT);
		h.assertTrue(anim(b).clip() == GunAnim.INSPECT, "player two's look-over did not start: " + anim(b));
		h.succeed();
	}

	@GameTest(maxTicks = 60)
	public void viewMagnumReloadIsSeen(GameTestHelper h) {
		ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
		a.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("magnum"));
		b.setItemInHand(InteractionHand.MAIN_HAND, Guns.stack("magnum"));
		h.assertTrue("reload".equals(Guns.byId("magnum").ejects), "guns.json: the magnum does not keep its cases until the reload");
		h.assertTrue(!"reload".equals(Guns.byId("deagle").ejects), "guns.json: the deagle keeps its cases like a revolver");
		a.getMainHandItem().set(ModComponents.ROUNDS, 2);
		ZombieGun.reloadHeld(a);
		GunAnim r = anim(a);
		h.assertTrue(r.clip() == GunAnim.RELOAD || r.clip() == GunAnim.RELOAD_EMPTY, "the magnum's reload is not on its clip (what clients read to drop the cases): " + r);
		h.assertTrue(anim(b).clip() != GunAnim.RELOAD && anim(b).clip() != GunAnim.RELOAD_EMPTY, "player one's reload moved player two's gun");
		// Busy reloading, a look-over waits.
		ZombieGun.input(a, ZombieGun.INSPECT);
		h.assertTrue(anim(a).clip() != GunAnim.INSPECT, "a look-over cut into the reload");
		h.succeed();
	}
}
