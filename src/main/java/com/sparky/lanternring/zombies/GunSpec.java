package com.sparky.lanternring.zombies;

/** 🧟 KINO: one gun's numbers (guns.json; the 1911's come from zombies.json {@code start_gun}) and which of J's models it is. */
public final class GunSpec extends ZombieNumbers.Weapon implements Cloneable {
	public String id, model, sound = "pistol";
	public double reload_s = 1.6, reload_empty_s = 1.6, kick_deg = 4, push = 0.06, zoom = 1.25, sound_volume = 1, box_weight = 1;
	public boolean auto;
	public int pierce = 1;
	/** 🩸 BULLETWOUND: the round: blocks (metres) a second out of the barrel, its fall against a real one's, its push through things (1911 0.5), rounds in a burst. */
	public double speed = 253, drop = 1, punch = 0.5;
	public int burst = 3;
	/** 🔧 GUNBENCH, the kick: seconds until it is still again, how far it swings past level (a share of the kick), how much it goes aside, degrees the view goes along, degrees each shot lifts the aim. */
	public double settle = 0.36, bounce = 0.16, side = 1, view = 0.7, climb = 0.24;
	/** Degrees a round may miss the crosshair by: from the hip, down the sights, and what each shot adds until it settles. Seconds to bring the sights up; how much they swim. */
	public double spread_hip = 1, spread_aim = 0.1, spread_grow = 0.3, aim_s = 0.2, sway = 0.5;
	/** The sound's pitch, the size of its flash and smoke; its lamp and laser, when it has them. */
	public double pitch = 1, flash = 1, smoke = 1, light_reach = 24, light_wide = 40, laser_reach = 48;
	/** How it fires now: HitSettings.SINGLE, BURST or AUTO (only set on a gun as {@link com.sparky.lanternring.gunbench.GunTuner} works it out). */
	public int mode;
	/** 🎯 GUNPLAY: how it fires when J has set nothing ("single", "burst", "auto"; empty: by {@code auto}), and what a special
	 * gun does instead of sending a round ({@link com.sparky.lanternring.gunplay.SpecialGuns}: lift, pup, vacuum, rift). */
	public String start_mode = "", special;
	/** 🎯 GUNPLAY: points it costs on a chalk wall (0: worked out from its numbers, {@link com.sparky.lanternring.gunplay.WallChalk#cost}). */
	public int wall_cost;
	/** 🔍 VIEWMODEL: when its spent cases come out: "fire" (thrown out each shot) or "reload" (a revolver: they stay in the cylinder until it is opened). */
	public String ejects = "fire";

	public GunSpec copy() {
		try {
			return (GunSpec) clone();
		} catch (CloneNotSupportedException e) {
			throw new AssertionError(e);
		}
	}

	public int magazine(boolean upgraded) {
		return (int) Math.round(magazine * (upgraded ? Guns.upgrade().magazine_x : 1));
	}

	public int reserve(boolean upgraded) {
		return (int) Math.round(reserve * (upgraded ? Guns.upgrade().reserve_x : 1));
	}

	/** Ticks between two shots. */
	public int refireTicks() {
		return Math.max(1, (int) Math.ceil(1200.0 / Math.max(1, rpm_max)));
	}
}
