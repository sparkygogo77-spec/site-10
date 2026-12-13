package com.sparky.lanternring.wound;

/**
 * 🩸 BULLETWOUND: the parts of a body a bullet can hit. Left and right are the body's own. The head is in pieces: what a
 * bullet goes into is one of them, and one of them holds the brain (J picks which, see {@link HitProfile}).
 */
public enum BodyPart {
	HEAD_LEFT, HEAD_RIGHT, FOREHEAD, CROWN, JAW, HEAD_BACK, NECK, CHEST, SIDE_LEFT, SIDE_RIGHT, BELLY,
	UPPER_ARM_LEFT, UPPER_ARM_RIGHT, LOWER_ARM_LEFT, LOWER_ARM_RIGHT, HAND_LEFT, HAND_RIGHT,
	UPPER_LEG_LEFT, UPPER_LEG_RIGHT, LOWER_LEG_LEFT, LOWER_LEG_RIGHT, FOOT_LEFT, FOOT_RIGHT,
	// 🩹 WOUNDSALL: what people do not have (a fish's side fins are its wings).
	TAIL, WING_LEFT, WING_RIGHT, TRUNK, HORN, SHELL;

	public static final BodyPart[] ALL = values();

	public String key() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}

	/** Part of the skull (the neck is not). */
	public boolean head() {
		return ordinal() <= HEAD_BACK.ordinal();
	}

	public boolean side() {
		return this == SIDE_LEFT || this == SIDE_RIGHT;
	}

	public boolean arm() {
		return ordinal() >= UPPER_ARM_LEFT.ordinal() && ordinal() <= HAND_RIGHT.ordinal();
	}

	public boolean leg() {
		return ordinal() >= UPPER_LEG_LEFT.ordinal() && ordinal() <= FOOT_RIGHT.ordinal();
	}

	public boolean wing() {
		return this == WING_LEFT || this == WING_RIGHT;
	}

	/** On the body's own left. */
	public boolean left() {
		return this != HEAD_BACK && name().endsWith("LEFT");
	}

	public static BodyPart byKey(String key) {
		for (BodyPart p : ALL) if (p.key().equals(key)) return p;
		return null;
	}

	/** The same part on the other side (itself when it has none). */
	public BodyPart mirror() {
		String n = name();
		return n.endsWith("LEFT") ? valueOf(n.substring(0, n.length() - 4) + "RIGHT") : n.endsWith("RIGHT") ? valueOf(n.substring(0, n.length() - 5) + "LEFT") : this;
	}
}
