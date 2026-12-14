package com.sparky.lanternring.client.gunbench;

import com.sparky.lanternring.client.wound.HitClient;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** 🔧 GUNBENCH: this client's word on what a gun's numbers are: the stack's build on top of the settings the server sent. */
public final class GunClient {
	/** A gun as someone fired or holds it. */
	public record Held(GunSpec spec, GunBuild build) {
	}

	private GunClient() {
	}

	/** The numbers of the gun in this stack, or null when it is none. */
	public static GunSpec spec(ItemStack stack) {
		return GunTuner.of(stack, HitClient.settings);
	}

	public static Held of(ItemStack stack) {
		GunSpec s = spec(stack);
		return s == null ? null : new Held(s, GunBuild.of(stack));
	}

	/** The gun of this id in someone's hand; as it comes out of the box when he holds another by now. */
	public static Held of(Entity e, String gun) {
		if (e instanceof LivingEntity l) {
			Held h = of(l.getMainHandItem());
			if (h != null && h.spec.id.equals(gun)) return h;
		}
		GunSpec s = Guns.byId(gun);
		return s == null ? null : new Held(GunTuner.of(s, GunBuild.NONE, HitClient.settings), GunBuild.NONE);
	}
}
