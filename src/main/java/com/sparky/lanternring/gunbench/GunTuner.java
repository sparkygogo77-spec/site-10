package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.wound.HitSettings;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 🔧 GUNBENCH: what a gun's numbers really are: its start numbers, then what J set for every gun of its kind (or for this one
 * alone), then what its parts do to them. Both sides work it out the same way from the stack and the settings.
 */
public final class GunTuner {
	private record Key(String gun, GunBuild build, int settings, int version) {
	}

	private static final int KEEP = 256;
	private static final Map<Key, GunSpec> KNOWN = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Key, GunSpec> e) {
			return size() > KEEP;
		}
	};
	/** The settings words on an item go by: the server's; a client puts its own copy here. */
	public static HitSettings view = HitSettings.SERVER;

	private GunTuner() {
	}

	/** The numbers of the gun in this stack by the server's settings, or null when it is no gun. */
	public static GunSpec of(ItemStack stack) {
		return of(stack, HitSettings.SERVER);
	}

	public static GunSpec of(ItemStack stack, HitSettings settings) {
		GunSpec s = Guns.of(stack);
		return s == null ? null : of(s, GunBuild.of(stack), settings);
	}

	public static GunSpec of(GunSpec base, GunBuild b, HitSettings settings) {
		GunBuild plain = b.name().isEmpty() && !b.dark() ? b : new GunBuild(b.parts(), b.alone(), b.nums(), "", false);
		Key k = new Key(base.id, plain, System.identityHashCode(settings), settings.version);
		synchronized (KNOWN) {
			GunSpec s = KNOWN.get(k);
			if (s == null) KNOWN.put(k, s = parts(bare(base, b, settings), b));
			return s;
		}
	}

	/** After guns.json was read again. */
	public static void forget() {
		synchronized (KNOWN) {
			KNOWN.clear();
		}
	}

	/** A gun as it comes out of the box. */
	public static GunSpec fresh(GunSpec base) {
		GunSpec s = Guns.byId(base.id).copy();
		s.mode = HitSettings.freshRate(s).mode;
		return s;
	}

	/** Its numbers without its parts: what the sliders show. */
	public static GunSpec bare(GunSpec base, GunBuild b, HitSettings settings) {
		GunSpec s = fresh(base);
		Map<String, Double> set = b.alone() ? b.nums() : settings.feel(s.id);
		if (!b.alone()) {
			HitSettings.Rate r = settings.rate(s);
			s.rpm_max = r.rpm;
			s.mode = r.mode;
		}
		set.forEach((k, v) -> {
			GunNum n = GunNum.byKey(k);
			if (n != null) n.set(s, v);
		});
		if (!HitSettings.allows(s, s.mode)) s.mode = HitSettings.SINGLE;
		return s;
	}

	/** Puts the parts' changes on top. */
	public static GunSpec parts(GunSpec bare, GunBuild b) {
		GunSpec s = bare.copy();
		// 🧪 GUNLAB: the model version picked in the B lab.
		s.model = GunLooks.model(s.id, b, s.model);
		for (String slot : GunParts.SLOTS) {
			if (GunParts.asCame(b, slot)) continue;
			// Its own part came off, whatever goes on instead.
			GunParts.Part own = GunParts.own(s.id, slot), now = GunParts.byId(b.parts().get(slot));
			if (own != null) change(s, own);
			if (now != null) change(s, now);
		}
		return s;
	}

	private static void change(GunSpec s, GunParts.Part p) {
		p.change.forEach((k, how) -> {
			if (k.equals("sound")) {
				String to = how.substring(1);
				s.sound = to.equals("muffled") ? GunParts.rifle(s.id) ? "silenced_heavy" : "silenced" : to;
				return;
			}
			GunNum n = GunNum.byKey(k);
			if (n == null) throw new IllegalStateException(p.id + " changes no number called " + k);
			double v = Double.parseDouble(how.substring(1)), was = n.get(s);
			n.set(s, switch (how.charAt(0)) {
				case 'x' -> was * v;
				case '+' -> was + v;
				default -> v;
			});
		});
	}

	/** Ticks between two shots, fractions and all. */
	public static double refire(GunSpec s) {
		return 1200 / Math.max(1, s.rpm_max);
	}

	/* ---------------- where a round goes ---------------- */

	/** How far the sights of this body are up, 0 to 1. */
	public static float aimed(LivingEntity e, GunSpec s) {
		// 🎯 GUNFEEL (J, 16 Dec): no sights while sprinting.
		if (e.isSprinting()) return 0;
		return e.isUsingItem() ? Mth.clamp((float) (e.getTicksUsingItem() / Math.max(1, s.aim_s * 20)), 0, 1) : 0;
	}

	/** Degrees a round may miss by now. {@code heat}: shots still felt from just before (see {@link #cool}). */
	public static double spread(LivingEntity e, GunSpec s, float aim, double heat) {
		double still = Mth.lerp(aim * aim * (3 - 2 * aim), s.spread_hip, s.spread_aim);
		double moves = e.getDeltaMovement().horizontalDistance();
		// 🎯 GUNFEEL (J, 16 Dec: "the laser dot im holding up is that accurate"): a lit laser keeps running, sliding and
		// jumping from opening the spread much.
		GunBuild b = GunBuild.of(e.getMainHandItem());
		double move = b.parts().containsKey("laser") && !b.dark() ? 0.25 : 1;
		if (!e.onGround() && !e.isInWater() && !e.isPassenger()) still *= 1 + 0.6 * move;
		else if (moves > 0.08) still *= 1 + (e.isSprinting() ? 0.5 : 0.2) * move;
		else if (e.isCrouching()) still *= 0.75;
		return still + heat * s.spread_grow * Mth.lerp(aim, 1, 0.6);
	}

	/** The most shots that add up. */
	public static final double HOT = 6;

	/** What is left of the heat a tick later: gone about when the gun is still again. */
	public static double cool(GunSpec s, double heat) {
		return heat < 0.02 ? 0 : heat * Math.exp(-0.2 / Math.max(0.08, s.settle));
	}
}
