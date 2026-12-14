package com.sparky.lanternring.sea;

import java.util.List;
import net.minecraft.world.entity.MobCategory;

/**
 * The animals of the deep seas, one row each: box, size, strength, speeds in blocks a second, and the heights they keep to.
 * Megalodon, kraken, the two big crabs and the lion's mane are J's own Builder creatures; the packed models are in
 * assets/lanternring/vox (tools/deeplife_mobs.py).
 */
public enum SeaKind {
	// name, box w, h, length in front of the middle, size, category, health, cruise, fast, turn (degrees a tick), crawls, lowest, highest, model
	MANTA("manta", 3.0f, 0.8f, 1.6f, 1f, MobCategory.WATER_CREATURE, 30, 2.2, 6.5, 3.2f, false, 22, 60, "manta"),
	HATCHETFISH("hatchetfish", 0.5f, 0.6f, 0.4f, 1f, MobCategory.WATER_AMBIENT, 3, 1.6, 5.5, 14f, false, -18, 38, "hatchetfish"),
	LIONS_MANE("lions_mane", 4.4f, 7.6f, 1f, 0.45f, MobCategory.WATER_CREATURE, 40, 0.5, 0.9, 1.2f, false, 6, 46, "lions_mane"),
	GLOW_MOSASAUR("glow_mosasaur", 3.0f, 2.8f, 8.0f, 1f, MobCategory.WATER_CREATURE, 260, 2.6, 9, 1.9f, false, 4, 46, "glow_mosasaur"),
	MEGALODON("megalodon", 4.2f, 4.6f, 6.2f, 1f, MobCategory.MONSTER, 300, 2.8, 13, 3.0f, false, 4, 54, "megalodon"),
	ANGLER("angler", 1.7f, 1.6f, 1.1f, 1f, MobCategory.MONSTER, 34, 0.9, 8.5, 5f, false, -50, 14, "angler"),
	GULPER("gulper", 1.1f, 1.0f, 1.4f, 1f, MobCategory.MONSTER, 28, 1.5, 4.6, 5f, false, -50, 8, "gulper"),
	ISOPOD("isopod", 1.1f, 0.75f, 0.8f, 1f, MobCategory.UNDERGROUND_WATER_CREATURE, 18, 0.5, 1.1, 6f, true, -60, 40, "isopod"),
	VENT_CRAB("vent_crab", 0.9f, 0.7f, 0.5f, 0.058f, MobCategory.UNDERGROUND_WATER_CREATURE, 12, 0.6, 1.8, 10f, true, -60, 20, "reef_crab"),
	REEF_CRAB("reef_crab", 3.0f, 3.9f, 3.0f, 0.32f, MobCategory.WATER_CREATURE, 90, 0.9, 1.7, 2.2f, true, -10, 56, "reef_crab"),
	WRECK_CRAB("wreck_crab", 8.0f, 5.4f, 6.0f, 0.5f, MobCategory.MONSTER, 220, 1.2, 2.2, 1.4f, true, -60, 40, "wreck_crab"),
	KRAKEN("kraken", 6.0f, 9.0f, 5.0f, 0.85f, MobCategory.MONSTER, 500, 1.2, 7, 1.8f, true, -60, 20, "kraken");

	public final String id, model;
	public final float width, height, reach, size, turn;
	public final MobCategory category;
	public final double health, cruise, fast;
	public final boolean crawls;
	public final int low, high;

	SeaKind(String id, float width, float height, float reach, float size, MobCategory category, double health, double cruise, double fast, float turn,
			boolean crawls, int low, int high, String model) {
		this.id = id;
		this.width = width;
		this.height = height;
		this.reach = reach;
		this.size = size;
		this.category = category;
		this.health = health;
		this.cruise = cruise;
		this.fast = fast;
		this.turn = turn;
		this.crawls = crawls;
		this.low = low;
		this.high = high;
		this.model = model;
	}

	/** One-shot moves. {@code ticks} is the clip's own length; {@code hit} the tick its blow lands (measured on the clip). */
	public enum Act {
		BITE("bite", 18, 9), SNAP("bite", 30, 13), JAWS("bite", 34, 17), LUNGE("lunge", 64, 32), SHAKE("shake", 124, 48), BUMP("bump", 110, 88),
		GRAB("grab", 150, 56), SLAM("slam", 88, 35), THREAT("threat", 120, -1), INK("ink", 92, 16), CURL("curl", 80, -1),
		CRUSH("crush", 72, 33), FIGHT("fight", 84, 39), SETTLE("settle", 190, -1), STING("threat", 130, -1), HURT("hurt", 14, -1);

		public final String clip;
		public final int ticks, hit;

		Act(String clip, int ticks, int hit) {
			this.clip = clip;
			this.ticks = ticks;
			this.hit = hit;
		}
	}

	public static final List<SeaKind> GLOWING = List.of(LIONS_MANE, GLOW_MOSASAUR, ANGLER, GULPER);

	/** Light it gives off round itself, 0 for none. */
	public int glow() {
		return switch (this) {
			case ANGLER -> 11;
			case GLOW_MOSASAUR -> 11;
			case LIONS_MANE -> 10;
			case GULPER -> 6;
			default -> 0;
		};
	}

	public int deathTicks() {
		return switch (this) {
			case MEGALODON -> 130;
			case KRAKEN -> 110;
			case GLOW_MOSASAUR -> 95;
			case REEF_CRAB -> 80;
			case WRECK_CRAB -> 70;
			case HATCHETFISH -> 20;
			default -> 45;
		};
	}

	/** How many blocks a second the model's own swim or walk clip covers at normal speed. */
	public float clipSpeed(boolean fastClip) {
		return switch (this) {
			case MEGALODON -> fastClip ? 8.7f : 2.25f;
			case KRAKEN -> 1.2f;
			case REEF_CRAB -> 0.6f;
			case VENT_CRAB -> 0.32f;
			case WRECK_CRAB -> 0.83f;
			case GLOW_MOSASAUR -> fastClip ? 8f : 2.6f;
			default -> (float) (fastClip ? fast : cruise);
		};
	}
}
