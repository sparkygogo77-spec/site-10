package com.sparky.lanternring.wound;

import java.util.Arrays;

/**
 * 🩸 BULLETWOUND: what a bullet does to one kind of body, every number J's to set on the hitbox screen: which piece of the
 * head holds the brain (one shot there kills), how many hearts a 1911 round takes anywhere else, and what else a part's
 * wound adds. Plain numbers, no Minecraft classes.
 */
public final class HitProfile {
	/** What a wound adds. */
	public static final int SLOW = 1, STAGGER = 2, LIMP = 4, ARM_DROP = 8;
	public static final int[] EFFECTS = {SLOW, STAGGER, LIMP, ARM_DROP};
	public static final String[] EFFECT_KEYS = {"slow", "stagger", "limp", "arm_drop"};

	/** The kinds of body, each with its own numbers. */
	public enum Kind {
		ZOMBIE, PLAYER, VILLAGER, PEOPLE, ANIMAL, OTHER;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** The brain's piece, or null for none. */
	public BodyPart brain;
	public boolean bleeds, comesApart;
	public final float[] hearts = new float[BodyPart.ALL.length];
	public final int[] effects = new int[BodyPart.ALL.length];

	public float hearts(BodyPart p) {
		return hearts[p.ordinal()];
	}

	public boolean has(BodyPart p, int effect) {
		return (effects[p.ordinal()] & effect) != 0;
	}

	public HitProfile copy() {
		HitProfile c = new HitProfile();
		c.set(this);
		return c;
	}

	public void set(HitProfile o) {
		brain = o.brain;
		bleeds = o.bleeds;
		comesApart = o.comesApart;
		System.arraycopy(o.hearts, 0, hearts, 0, hearts.length);
		System.arraycopy(o.effects, 0, effects, 0, effects.length);
	}

	public boolean same(HitProfile o) {
		return brain == o.brain && bleeds == o.bleeds && comesApart == o.comesApart && Arrays.equals(hearts, o.hearts) && Arrays.equals(effects, o.effects);
	}

	private HitProfile put(float h, int e, BodyPart... parts) {
		for (BodyPart p : parts) {
			hearts[p.ordinal()] = h;
			effects[p.ordinal()] = e;
		}
		return this;
	}

	/** The numbers a kind starts with (Reset goes back to these). A 1911 round in the chest takes 4 hearts, as it always did. */
	public static HitProfile fresh(Kind kind) {
		HitProfile p = new HitProfile();
		p.put(8, STAGGER, BodyPart.HEAD_LEFT, BodyPart.HEAD_RIGHT, BodyPart.FOREHEAD, BodyPart.CROWN, BodyPart.HEAD_BACK);
		p.put(5, STAGGER, BodyPart.JAW).put(6, STAGGER, BodyPart.NECK).put(4, 0, BodyPart.CHEST).put(3, STAGGER | SLOW, BodyPart.BELLY);
		p.put(3, LIMP | ARM_DROP | STAGGER, BodyPart.SIDE_LEFT, BodyPart.SIDE_RIGHT);
		p.put(2, ARM_DROP, BodyPart.UPPER_ARM_LEFT, BodyPart.UPPER_ARM_RIGHT, BodyPart.LOWER_ARM_LEFT, BodyPart.LOWER_ARM_RIGHT);
		p.put(1, ARM_DROP, BodyPart.HAND_LEFT, BodyPart.HAND_RIGHT);
		p.put(2.5f, LIMP, BodyPart.UPPER_LEG_LEFT, BodyPart.UPPER_LEG_RIGHT, BodyPart.LOWER_LEG_LEFT, BodyPart.LOWER_LEG_RIGHT);
		p.put(1.5f, LIMP, BodyPart.FOOT_LEFT, BodyPart.FOOT_RIGHT);
		p.brain = BodyPart.HEAD_LEFT;
		p.comesApart = kind == Kind.ZOMBIE;
		p.bleeds = kind == Kind.PLAYER || kind == Kind.VILLAGER;
		if (kind == Kind.PLAYER) {
			// A player keeps his legs: hurt and bleeding, not crippled, unless J turns it on.
			Arrays.fill(p.effects, 0);
			p.brain = null;
		}
		return p;
	}
}
