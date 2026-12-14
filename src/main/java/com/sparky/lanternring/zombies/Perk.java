package com.sparky.lanternring.zombies;

/** 🧟 KINO: the five machines' perks, our own names for what each old spot sold. */
public enum Perk {
	/** Solo: gets you up again by itself, three times; with others, you raise them twice as fast. */
	SECOND_WIND("second_wind"),
	/** 250 health instead of 100. */
	THICK_HIDE("thick_hide"),
	/** Reloads in half the time. */
	QUICK_HANDS("quick_hands"),
	/** Fires a third faster and hits half again as hard. */
	TWIN_SHOT("twin_shot"),
	/** Carry three guns instead of two. */
	THIRD_ARM("third_arm");

	public final String id;

	Perk(String id) {
		this.id = id;
	}

	public static Perk byId(String id) {
		for (Perk p : values()) if (p.id.equals(id)) return p;
		throw new IllegalArgumentException("no perk " + id);
	}
}
