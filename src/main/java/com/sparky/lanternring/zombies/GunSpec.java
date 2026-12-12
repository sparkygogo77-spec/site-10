package com.sparky.lanternring.zombies;

/** 🧟 KINO: one gun's numbers (guns.json; the 1911's come from zombies.json {@code start_gun}) and which of J's models it is. */
public final class GunSpec extends ZombieNumbers.Weapon {
	public String id, model, sound = "pistol";
	public double reload_s = 1.6, reload_empty_s = 1.6, kick_deg = 4, push = 0.06, zoom = 1.25, sound_volume = 1, box_weight = 1;
	public boolean auto;
	public int pierce = 1;
	/** 🩸 BULLETWOUND: the round: blocks (metres) a second out of the barrel, its fall against a real one's, its push through things (1911 0.5), rounds in a burst. */
	public double speed = 253, drop = 1, punch = 0.5;
	public int burst = 3;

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
