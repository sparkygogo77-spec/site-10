package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.Wounds;
import net.minecraft.resources.Identifier;

/** 🩸 BULLETWOUND: the one picture every wound, hole and chip is cut from: 32 tiles of 16 x 16 pixels, four across ({@code tools/wound_textures.py} draws them). */
public final class WoundTex {
	public static final Identifier ID = LanternRing.id("textures/entity/wounds.png");
	public static final int FLESH = 0, FRESH = 1, BONE = 2, BRAIN = 3, HOLE_DRY = 4, HOLE_BLOOD = 5, HOLE_HARD = 6, SPLAT = 7,
			WOOD = 8, STONE = 9, GLASS = 10, DIRT = 11, METAL = 12, CLOTH = 13, BRASS = 14, WHITE = 15,
			PALE_FRESH = 16, PALE_HOLE = 17, PALE_SPLAT = 18, GRAZE = 19, HOLE_LIGHT = 20, HOLE_SLIME = 21, HOLE_SHELL = 22, HOLE_BONE = 23, SHELL = 24, SPARK = 25,
			LUNG = 26, HEART = 27, GUT = 28, TEETH = 29, EXIT = 30, EXIT_WET = 31;
	private static final int RED = 0x9C1410;

	/** 🩹 WOUNDSALL: which hole a round leaves in this body. */
	static int hole(int look, Creatures.Creature made) {
		if (look >= Wounds.EXIT) return (look & Wounds.WET) == 0 ? EXIT : red(made) ? EXIT_WET : PALE_HOLE;
		if (look == Wounds.GRAZE) return GRAZE;
		if (look == Wounds.BLOOD) return red(made) ? HOLE_BLOOD : PALE_HOLE;
		if (look == Wounds.DRY || made == null) return look == Wounds.HARD ? HOLE_HARD : HOLE_DRY;
		return switch (made.stuff()) {
			case LIGHT -> HOLE_LIGHT;
			case SLIME -> HOLE_SLIME;
			case CHITIN -> HOLE_SHELL;
			case BONE -> HOLE_BONE;
			case WOOD -> WOOD;
			case METAL -> METAL;
			case DRY -> HOLE_DRY;
			default -> HOLE_HARD;
		};
	}

	/** 🧲 MODMERGE: the picture of what is inside. {@code wet}: of a living body, not an old dry one. */
	static int matter(com.sparky.lanternring.wound.Matter m, boolean wet) {
		return switch (m) {
			case BONE -> BONE;
			case TEETH, EYE -> TEETH;
			case BRAIN -> BRAIN;
			case MEAT -> wet ? FRESH : FLESH;
			case LUNG -> LUNG;
			case HEART -> HEART;
			case GUT -> GUT;
		};
	}

	static boolean red(Creatures.Creature made) {
		return made == null || made.blood() == 0 || made.blood() == RED;
	}

	/** The colour over a hole: a blood that is not red is grey in the picture and inked here. */
	static int ink(int look, Creatures.Creature made) {
		return (look == Wounds.BLOOD || look >= Wounds.EXIT && (look & Wounds.WET) != 0) && !red(made) ? bright(made.blood()) : 0xFFFFFFFF;
	}

	/** A little brighter than written: the grey under it takes some away. */
	static int bright(int rgb) {
		int r = Math.min(255, (rgb >> 16 & 255) * 5 / 4), g = Math.min(255, (rgb >> 8 & 255) * 5 / 4), b = Math.min(255, (rgb & 255) * 5 / 4);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** What flies off a body where it is hit. */
	static int chip(Creatures.Creature made, boolean bleeds) {
		if (made == null) return bleeds ? FRESH : FLESH;
		return switch (made.stuff()) {
			case FLESH -> bleeds ? red(made) ? FRESH : PALE_FRESH : CLOTH;
			case DRY -> FLESH;
			case BONE -> BONE;
			case STONE -> STONE;
			case METAL -> METAL;
			case WOOD -> WOOD;
			case LIGHT -> SPARK;
			case SLIME -> PALE_FRESH;
			case CHITIN -> SHELL;
		};
	}

	private WoundTex() {
	}

	/** A tile's corners in the picture {u0 v0 u1 v1}. */
	static float[] tile(int t) {
		float u = t % 4 / 4f, v = t / 4 / 8f, e = 0.0004f;
		return new float[] {u + e, v + e, u + 0.25f - e, v + 0.125f - e};
	}

	/** The middle of one pixel of a tile. */
	static float[] pixel(int t, int x, int y) {
		return new float[] {(t % 4 * 16 + Math.floorMod(x, 16) + 0.5f) / 64f, (t / 4 * 16 + Math.floorMod(y, 16) + 0.5f) / 128f};
	}
}
