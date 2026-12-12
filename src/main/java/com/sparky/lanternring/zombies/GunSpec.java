package com.sparky.lanternring.zombies;

/** 🧟 KINO: one gun's numbers (guns.json; the 1911's come from zombies.json {@code start_gun}) and which of J's models it is. */
public final class GunSpec extends ZombieNumbers.Weapon {
	public String id, model, sound = "pistol";
	public double reload_s = 1.6, reload_empty_s = 1.6, kick_deg = 4, push = 0.06, zoom = 1.25, sound_volume = 1, box_weight = 1;
	public boolean auto;
	public int pierce = 1;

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
